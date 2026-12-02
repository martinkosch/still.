// SPDX-License-Identifier: AGPL-3.0-or-later
package org.still.companion

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.SecureRandom
import java.util.zip.CRC32
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeoutOrNull

/** Application protocol only. These packets are NOT Zepp service/BLE envelopes. */
object DashboardWire {
    const val APP_ID = 19082006
    const val MAX_SNAPSHOT = 16 * 1024
    const val MAX_CHUNK = 1024
    const val HEADER = 28
    const val LIFETIME_MS = 120_000L
    const val BEGIN = 1
    const val DATA = 2
    const val COMMIT = 3
    const val ABORT = 4
    const val ACK = 5
    const val ERROR = 6
    const val INVALID_FRAME = 1
    const val BUSY = 2
    const val EXPIRED = 3
    const val OUT_OF_ORDER = 4
    const val INTEGRITY = 5
    const val INVALID_SNAPSHOT = 6
    const val STORAGE = 7
    const val STALE = 8
    const val UNKNOWN_TRANSFER = 9

    data class Frame(val type: Int, val transferId: Long, val offset: Int, val argument: Long,
        val revisionMs: Long, val payload: ByteArray = byteArrayOf())

    fun crc(bytes: ByteArray): Long = CRC32().apply { update(bytes) }.value

    fun encode(frame: Frame): ByteArray {
        require(frame.type in BEGIN..ERROR && frame.transferId in 1..0xffff_ffffL)
        require(frame.offset in 0..MAX_SNAPSHOT && frame.argument in 0..0xffff_ffffL)
        require(frame.revisionMs in 1..9_007_199_254_740_991L)
        require(frame.payload.size <= MAX_CHUNK)
        require(if (frame.type == DATA) frame.payload.isNotEmpty() else frame.payload.isEmpty())
        return ByteBuffer.allocate(HEADER + frame.payload.size).order(ByteOrder.LITTLE_ENDIAN).apply {
            put(byteArrayOf(0x53, 0x54, 0x4c, 0x31)) // STL1
            put(frame.type.toByte()); put(0.toByte()); putShort(frame.payload.size.toShort())
            putInt(frame.transferId.toInt()); putInt(frame.offset); putInt(frame.argument.toInt())
            putLong(frame.revisionMs); put(frame.payload)
        }.array()
    }

    fun decode(bytes: ByteArray): Frame {
        require(bytes.size in HEADER..HEADER + MAX_CHUNK) { "Invalid dashboard frame size" }
        val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        require(b.int == 0x314c5453) { "Invalid dashboard protocol/version" }
        val type = b.get().toInt() and 0xff
        require(b.get().toInt() == 0) { "Reserved dashboard flags" }
        val size = b.short.toInt() and 0xffff
        require(bytes.size == HEADER + size) { "Truncated dashboard frame" }
        val frame = Frame(type, b.int.toLong() and 0xffff_ffffL, b.int,
            b.int.toLong() and 0xffff_ffffL, b.long, ByteArray(size).also(b::get))
        // The same limits apply in both directions, including unsigned fields.
        encode(frame)
        return frame
    }
}

/** A future adapter must bind this link to the authenticated selected watch AND Dashboards app.
 * It must impose timeoutMs on each exchange and propagate coroutine cancellation.
 * No production implementation or guessed Zepp endpoint is provided.
 */
interface DashboardTransferLink {
    val deviceId: String
    val appId: Int
    suspend fun exchange(request: ByteArray, timeoutMs: Long): ByteArray?
}

class DashboardTransferException(val reason: Int, message: String) : Exception(message)
data class DashboardTransferReceipt(val revisionMs: Long, val bytes: Int, val crc32: Long)

/** Stop-and-wait sender with bounded retries; success requires the watch's COMMIT acknowledgement. */
class DashboardSnapshotSender(
    private val now: () -> Long = System::currentTimeMillis,
    private val nextId: () -> Long = { SecureRandom().nextInt().toLong() and 0xffff_ffffL },
    private val chunkSize: Int = 256,
) {
    init { require(chunkSize in 1..DashboardWire.MAX_CHUNK) }

    suspend fun send(snapshot: ByteArray, selectedDeviceId: String, link: DashboardTransferLink,
        ensureAllowed: suspend () -> Unit = {}): DashboardTransferReceipt {
        require(selectedDeviceId.isNotBlank())
        require(snapshot.size in 1..DashboardWire.MAX_SNAPSHOT)
        val bytes = snapshot.copyOf()
        val revision = now()
        val id = nextId().let { if (it == 0L) 1L else it }
        val checksum = DashboardWire.crc(bytes)
        fun peer() {
            check(link.deviceId == selectedDeviceId && link.appId == DashboardWire.APP_ID) {
                "Dashboard link does not match the selected watch/app"
            }
        }
        suspend fun exchange(type: Int, offset: Int, argument: Long = 0, payload: ByteArray = byteArrayOf()): DashboardWire.Frame {
            val request = DashboardWire.encode(DashboardWire.Frame(type, id, offset, argument, revision, payload))
            repeat(3) {
                currentCoroutineContext().ensureActive()
                ensureAllowed()
                peer()
                val remaining = DashboardWire.LIFETIME_MS - (now() - revision)
                check(remaining in 1..DashboardWire.LIFETIME_MS) { "Dashboard transfer expired or clock changed" }
                val timeout = minOf(5_000L, remaining)
                val raw = withTimeoutOrNull(timeout) { link.exchange(request.copyOf(), timeout) } ?: return@repeat
                currentCoroutineContext().ensureActive()
                ensureAllowed()
                peer()
                check(now() - revision in 0 until DashboardWire.LIFETIME_MS) { "Dashboard acknowledgement expired" }
                val reply = DashboardWire.decode(raw)
                check(reply.transferId == id && reply.revisionMs == revision) { "Unrelated dashboard acknowledgement" }
                if (reply.type == DashboardWire.ERROR) {
                    throw DashboardTransferException(reply.offset, "Watch rejected dashboard transfer (${reply.offset})")
                }
                check(reply.type == DashboardWire.ACK && reply.argument == type.toLong()) { "Unexpected dashboard acknowledgement" }
                return reply
            }
            throw DashboardTransferException(DashboardWire.EXPIRED, "Dashboard acknowledgement timed out")
        }
        peer()
        var offset = exchange(DashboardWire.BEGIN, bytes.size, checksum).offset
        check(offset in 0..bytes.size) { "Invalid dashboard resume offset" }
        while (offset < bytes.size) {
            val end = minOf(offset + chunkSize, bytes.size)
            val reply = exchange(DashboardWire.DATA, offset, payload = bytes.copyOfRange(offset, end))
            check(reply.offset == end) { "Dashboard chunk was not acknowledged" }
            offset = end
        }
        check(exchange(DashboardWire.COMMIT, bytes.size, checksum).offset == bytes.size) {
            "Dashboard snapshot was not committed"
        }
        return DashboardTransferReceipt(revision, bytes.size, checksum)
    }
}
