// SPDX-License-Identifier: AGPL-3.0-or-later
package org.still.companion

import java.io.File
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Base64
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class DashboardTransferTest {
    private val now = 1_796_125_800_000L
    private val id = 0xfedc_ba98L
    private class Link(var answer: (DashboardWire.Frame) -> ByteArray?) : DashboardTransferLink {
        override var deviceId = "test-selected-watch"
        override var appId = DashboardWire.APP_ID
        val requests = mutableListOf<DashboardWire.Frame>()
        override suspend fun exchange(request: ByteArray, timeoutMs: Long): ByteArray? {
            assertTrue(timeoutMs in 1..5_000)
            return DashboardWire.decode(request).let { requests += it; answer(it) }
        }
    }
    private fun ack(f: DashboardWire.Frame, offset: Int = when (f.type) {
        DashboardWire.BEGIN -> 0
        DashboardWire.DATA -> f.offset + f.payload.size
        else -> f.offset
    }) = DashboardWire.encode(f.copy(type = DashboardWire.ACK, offset = offset,
        argument = f.type.toLong(), payload = byteArrayOf()))
    private fun sender(chunk: Int = 37) = DashboardSnapshotSender({ now }, { id }, chunk)

    private fun appMessage(type: Int, body: ByteArray, port: Int = 32, app: Int = DashboardWire.APP_ID): ByteArray =
        ByteBuffer.allocate(16 + body.size).order(ByteOrder.LITTLE_ENDIAN)
            .put(1).put(1).putShort(type.toShort()).putShort(20).putShort(port.toShort())
            .putInt(app).putInt(0).put(body).array()

    private fun appMarker() = byteArrayOf(0x16)

    private fun weatherRequest(): ByteArray = ByteBuffer.allocate(12).order(ByteOrder.LITTLE_ENDIAN)
        .put("STLW".encodeToByteArray()).putInt(DashboardWire.APP_ID).putInt(id.toInt()).array()

    private fun forecastReply(replies: LinkedBlockingQueue<ByteArray>): DashboardWire.Frame {
        val reply = checkNotNull(replies.poll(2, TimeUnit.SECONDS))
        assertArrayEquals(appMessage(4, byteArrayOf()), reply.copyOfRange(0, 16))
        return DashboardWire.decode(reply.copyOfRange(16, reply.size))
    }

    @Test fun unsignedFieldsMatchIndependentLittleEndianVector() {
        val hex = "53544c3101000000efcdab890c00000098badcfe0706050403020100"
        val frame = DashboardWire.Frame(DashboardWire.BEGIN, 0x89abcdefL, 12, 0xfedcba98L, 0x01020304050607L)
        assertEquals(hex, DashboardWire.encode(frame).joinToString("") { "%02x".format(it) })
        val decoded = DashboardWire.decode(hex.chunked(2).map { it.toInt(16).toByte() }.toByteArray())
        assertEquals(frame.type, decoded.type); assertEquals(frame.transferId, decoded.transferId)
        assertEquals(frame.revisionMs, decoded.revisionMs); assertEquals(frame.argument, decoded.argument)
        assertEquals(0xcbf43926L, DashboardWire.crc("123456789".toByteArray()))
    }

    @Test fun malformedAndOversizedFramesAreRejected() {
        val original = DashboardWire.encode(DashboardWire.Frame(DashboardWire.BEGIN, id, 12, 0, now))
        for (bad in listOf(original.copyOf(27), original + byteArrayOf(0),
            original.copyOf().also { it[0] = 0 }, original.copyOf().also { it[5] = 1 },
            original.copyOf().also { it[4] = 7 }, original.copyOf().also { it[27] = 127 })) {
            assertThrows(IllegalArgumentException::class.java) { DashboardWire.decode(bad) }
        }
        assertThrows(IllegalArgumentException::class.java) {
            DashboardWire.encode(DashboardWire.Frame(DashboardWire.DATA, id, 0, 0, now, ByteArray(1025)))
        }
    }

    @Test fun completeSnapshotRequiresCommitAcknowledgement() = runBlocking {
        val bytes = ByteArray(103) { it.toByte() }
        val link = Link { ack(it) }
        val result = sender().send(bytes, link.deviceId, link)
        assertEquals(listOf(1, 2, 2, 2, 3), link.requests.map { it.type })
        assertArrayEquals(bytes, link.requests.filter { it.type == 2 }.flatMap { it.payload.toList() }.toByteArray())
        assertEquals(bytes.size, result.bytes); assertEquals(DashboardWire.crc(bytes), result.crc32)
        assertEquals(now, result.revisionMs)
    }

    @Test fun lostAcknowledgementRetriesTheIdenticalPacket() = runBlocking {
        var lost = false
        val link = Link { f -> if (f.type == 2 && !lost) { lost = true; null } else ack(f) }
        sender().send(ByteArray(50), link.deviceId, link)
        val data = link.requests.filter { it.type == 2 }
        assertEquals(3, data.size)
        assertArrayEquals(DashboardWire.encode(data[0]), DashboardWire.encode(data[1]))
    }

    @Test fun callerMutationCannotChangeAnInFlightSnapshot() = runBlocking {
        val source = ByteArray(100) { it.toByte() }
        val expected = source.copyOf()
        val link = Link { source.fill(0); ack(it) }
        sender().send(source, link.deviceId, link)
        assertArrayEquals(expected, link.requests.filter { it.type == 2 }.flatMap { it.payload.toList() }.toByteArray())
    }

    @Test fun timeoutAndClockChangesCannotReportSuccess() {
        val link = Link { null }
        val e = assertThrows(DashboardTransferException::class.java) {
            runBlocking { sender().send(byteArrayOf(1), link.deviceId, link) }
        }
        assertEquals(DashboardWire.EXPIRED, e.reason); assertEquals(3, link.requests.size)
        var clock = now
        val late = Link { clock += DashboardWire.LIFETIME_MS; ack(it) }
        assertThrows(IllegalStateException::class.java) {
            runBlocking { DashboardSnapshotSender({ clock }, { id }).send(byteArrayOf(1), late.deviceId, late) }
        }
        assertEquals(1, late.requests.size)
    }

    @Test fun senderEnforcesItsOwnTimeoutOnASuspendedLink() = runTest {
        var calls = 0
        val link = object : DashboardTransferLink {
            override val deviceId = "test-selected-watch"
            override val appId = DashboardWire.APP_ID
            override suspend fun exchange(request: ByteArray, timeoutMs: Long): ByteArray? {
                calls++
                delay(timeoutMs + 1)
                return ack(DashboardWire.decode(request))
            }
        }
        try {
            DashboardSnapshotSender({ now + testScheduler.currentTime }, { id }).send(byteArrayOf(1), link.deviceId, link)
            fail("A suspended link cannot report success")
        } catch (e: DashboardTransferException) {
            assertEquals(DashboardWire.EXPIRED, e.reason)
        }
        assertEquals(3, calls)
        assertEquals(15_000L, testScheduler.currentTime)
    }

    @Test fun wrongPeerAndChangedSelectionStopDelivery() {
        for (wrongApp in listOf(false, true)) {
            val link = Link { ack(it) }
            if (wrongApp) link.appId++ else link.deviceId = "another-watch"
            assertThrows(IllegalStateException::class.java) {
                runBlocking { sender().send(byteArrayOf(1), "test-selected-watch", link) }
            }
            assertTrue(link.requests.isEmpty())
        }
        val link = Link { ack(it) }
        var selected = true
        link.answer = { selected = false; ack(it) }
        assertThrows(IllegalStateException::class.java) {
            runBlocking { sender().send(ByteArray(100), link.deviceId, link) { check(selected) } }
        }
        assertEquals(1, link.requests.size)
    }

    @Test fun corruptWrongAndRejectedRepliesCannotCommit() {
        val replies: List<(DashboardWire.Frame) -> ByteArray?> = listOf(
            { byteArrayOf(1, 2, 3) },
            { ack(it.copy(transferId = it.transferId - 1)) },
            { ack(it.copy(revisionMs = it.revisionMs + 1)) },
            { DashboardWire.encode(it.copy(type = DashboardWire.ACK, offset = 0, argument = 3)) },
            { f -> ack(f, if (f.type == 2) 0 else if (f.type == 1) 0 else f.offset) },
            { f -> if (f.type == 3) DashboardWire.encode(f.copy(type = 6, offset = DashboardWire.STORAGE, argument = 0)) else ack(f) },
        )
        for (reply in replies) {
            val link = Link(reply)
            assertThrows(Exception::class.java) { runBlocking { sender().send(byteArrayOf(1), link.deviceId, link) } }
        }
    }

    @Test fun cancellationPropagatesWithoutRetries() {
        val link = Link { throw CancellationException("cancelled") }
        assertThrows(CancellationException::class.java) {
            runBlocking { sender().send(byteArrayOf(1), link.deviceId, link) }
        }
        assertEquals(1, link.requests.size)
    }

    @Test fun committedTransferCanResumeAfterLostReply() = runBlocking {
        val bytes = ByteArray(10)
        val link = Link { ack(it, bytes.size) }
        sender().send(bytes, link.deviceId, link)
        assertEquals(listOf(DashboardWire.BEGIN, DashboardWire.COMMIT), link.requests.map { it.type })
    }

    @Test fun weatherRequestWaitsForCacheRestoreAndWatchAcknowledgements() {
        val seconds = System.currentTimeMillis() / 1000
        val zone = ZoneId.systemDefault()
        val weather = DashboardWeatherInput(seconds - 60, 281, 278, 277, 283, 0, 0.0, 801,
            null, null, listOf(DashboardHour(seconds + 1800, 282, 279, 0, 12.0)),
            Instant.ofEpochSecond(seconds).atZone(zone).toLocalDate(), zone.id)
        val replies = LinkedBlockingQueue<ByteArray>()
        val restoring = CompletableDeferred<Unit>()
        val firstRead = CountDownLatch(1)
        val link = DashboardWeatherLink({ "paired-active-2" }, {
            if (restoring.isCompleted) weather else {
                firstRead.countDown()
                null
            }
        }, { replies.add(it) }, { restoring })
        val content = ByteArrayOutputStream()
        try {
            assertTrue(link.handle(appMessage(1, appMarker(), port = 0)))
            assertArrayEquals(appMessage(1, byteArrayOf(1)), replies.remove())
            assertTrue(link.handle(appMessage(4, weatherRequest())))
            assertTrue(firstRead.await(2, TimeUnit.SECONDS))
            restoring.complete(Unit)
            val begin = forecastReply(replies)
            assertEquals(DashboardWire.BEGIN, begin.type)
            assertEquals(id, begin.transferId)
            assertTrue(link.handle(appMessage(4, ack(begin.copy(transferId = id - 1)))))
            assertTrue(replies.isEmpty())
            assertTrue(link.handle(appMessage(4, ack(begin))))
            while (true) {
                val frame = forecastReply(replies)
                assertEquals(id, frame.transferId)
                if (frame.type == DashboardWire.COMMIT) {
                    assertEquals(frame.offset, content.size())
                    assertEquals(frame.argument, DashboardWire.crc(content.toByteArray()))
                    assertTrue(link.handle(appMessage(4, ack(frame))))
                    break
                }
                assertEquals(DashboardWire.DATA, frame.type)
                assertEquals(content.size(), frame.offset)
                content.write(frame.payload)
                assertTrue(link.handle(appMessage(4, ack(frame))))
            }
            assertArrayEquals(encodeDashboardSnapshot(weather, emptyList(), seconds, zone), content.toByteArray())
        } finally {
            restoring.cancel()
            link.reset()
        }
    }

    @Test fun onlyAnOpenDashboardAppChannelCanReceiveWeatherReplies() {
        var ready = false
        val replies = LinkedBlockingQueue<ByteArray>()
        val link = DashboardWeatherLink({ if (ready) "paired-active-2" else null }, { null }, { replies.add(it) })
        val hello = appMessage(1, appMarker(), port = 0)
        val request = appMessage(4, weatherRequest())
        try {
            assertTrue(link.handle(hello))
            assertTrue(replies.isEmpty())
            ready = true
            assertFalse(link.handle(appMessage(1, appMarker(), port = 0, app = 1)))
            assertFalse(link.handle(weatherRequest()))
            assertTrue(link.handle(request))
            assertNull(replies.poll(100, TimeUnit.MILLISECONDS))

            assertTrue(link.handle(hello))
            assertEquals("0101010014002000162b23010000000001", replies.remove().joinToString("") { "%02x".format(it) })
            assertTrue(link.handle(appMessage(4, weatherRequest(), port = 33)))
            assertNull(replies.poll(100, TimeUnit.MILLISECONDS))
            assertTrue(link.handle(request))
            val error = forecastReply(replies)
            assertEquals(DashboardWire.ERROR, error.type)
            assertEquals(DashboardWire.INVALID_SNAPSHOT, error.offset)
            assertEquals(id, error.transferId)

            assertTrue(link.handle(appMessage(2, appMarker())))
            assertTrue(link.handle(request))
            assertNull(replies.poll(100, TimeUnit.MILLISECONDS))
        } finally {
            link.reset()
        }
    }

    @Test fun emitRealEncoderPacketsAndExpectedRepliesForWatchInterop() {
        val zone = ZoneId.of("Europe/Berlin")
        val date = LocalDate.of(2026, 12, 1)
        val seconds = now / 1000
        val weather = DashboardWeatherInput(seconds - 60, 281, 278, 277, 283, 0, 0.0, 801,
            null, null, listOf(DashboardHour(seconds + 1800, 282, 279, 0, 12.0)), date, zone.id)
        val night = DashboardNight(date, seconds - 4 * 3600, 450, 54, 56, 14.2)
        val directory = File("build/still-verification/dashboard-transfer").apply { mkdirs() }
        for ((name, w, nights) in listOf(Triple("weather", weather, emptyList()),
            Triple("full", weather, listOf(night)), Triple("empty", null, emptyList()))) {
            val snapshot = encodeDashboardSnapshot(w, nights, seconds, zone)
            val link = Link { ack(it) }
            runBlocking { sender().send(snapshot, link.deviceId, link) }
            val packets = link.requests
            val b64 = Base64.getEncoder()
            val rows = packets.joinToString(",") { f ->
                "{\"request\":" + jsonString(b64.encodeToString(DashboardWire.encode(f))) +
                    ",\"ack\":" + jsonString(b64.encodeToString(ack(f))) + "}"
            }
            File(directory, "$name.json").writeText("{\"revisionMs\":$now,\"snapshot\":" +
                jsonString(snapshot.toString(Charsets.UTF_8)) + ",\"frames\":[$rows]}")
            assertTrue(snapshot.size <= DashboardWire.MAX_SNAPSHOT)
        }
        println("Kotlin/JS transfer fixtures: ${directory.absolutePath}")
    }
}
