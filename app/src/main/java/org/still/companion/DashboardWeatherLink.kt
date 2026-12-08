// SPDX-License-Identifier: AGPL-3.0-or-later
package org.still.companion

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.time.ZoneId
import java.util.function.Consumer
import java.util.function.Supplier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.slf4j.LoggerFactory

/** Serves the allowlisted weather snapshot on the paired watch's app endpoint. */
class DashboardWeatherLink(
    private val readyDevice: Supplier<String?>,
    private val weatherSource: Supplier<DashboardWeatherInput?>,
    private val send: Consumer<ByteArray>,
) {
    private val lock = Any()
    private var active: Transfer? = null

    private class Transfer(val deviceId: String, val id: Long) {
        val job = Job()
        var pending: Pending? = null
    }

    private class Pending(val request: DashboardWire.Frame) {
        val reply = CompletableDeferred<ByteArray>()
    }

    fun handle(data: ByteArray): Boolean {
        if (data.contentEquals(PROBE)) {
            if (readyDevice.get() != null) send.accept(PROBE_REPLY.copyOf())
            return true
        }
        if (data.size != REQUEST_BYTES) return handleReply(data)
        val request = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
        if (request.int != REQUEST_MAGIC) return false
        val appId = request.int
        val id = request.int.toLong() and 0xffff_ffffL
        if (appId == DashboardWire.APP_ID && id != 0L) start(id)
        return true
    }

    private fun start(id: Long) {
        val deviceId = readyDevice.get() ?: return
        val transfer = synchronized(lock) {
            if (active?.id == id) return
            active?.job?.cancel()
            Transfer(deviceId, id).also { active = it }
        }
        CoroutineScope(transfer.job + Dispatchers.IO).launch {
            try {
                val now = System.currentTimeMillis()
                val weather = weatherSource.get()
                val snapshot = encodeDashboardSnapshot(weather, emptyList(), now / 1000, ZoneId.systemDefault())
                if (snapshot.contentEquals(EMPTY)) {
                    sendIfCurrent(transfer, DashboardWire.encode(DashboardWire.Frame(
                        DashboardWire.ERROR, id, DashboardWire.INVALID_SNAPSHOT, 0, now,
                    )))
                    return@launch
                }
                val sender = DashboardSnapshotSender(nextId = { id }, chunkSize = 192)
                sender.send(snapshot, deviceId, link(transfer)) {
                    check(isCurrent(transfer) && weatherSource.get() != null) { "Weather link closed" }
                }
                LOG.info("Dashboard weather committed")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                LOG.debug("Dashboard weather transfer ended: {}", e.message)
            } finally {
                synchronized(lock) { if (active === transfer) active = null }
                transfer.job.complete()
            }
        }
    }

    private fun link(transfer: Transfer) = object : DashboardTransferLink {
        override val deviceId = transfer.deviceId
        override val appId = DashboardWire.APP_ID

        override suspend fun exchange(request: ByteArray, timeoutMs: Long): ByteArray? {
            val pending = Pending(DashboardWire.decode(request))
            synchronized(lock) {
                if (active !== transfer) return null
                transfer.pending = pending
            }
            try {
                if (!sendIfCurrent(transfer, request)) return null
                return withTimeoutOrNull(timeoutMs) { pending.reply.await() }
            } finally {
                synchronized(lock) { if (transfer.pending === pending) transfer.pending = null }
            }
        }
    }

    private fun handleReply(data: ByteArray): Boolean {
        if (data.size != DashboardWire.HEADER || FRAME_PREFIX.indices.any { data[it] != FRAME_PREFIX[it] }) return false
        val reply = try { DashboardWire.decode(data) } catch (_: IllegalArgumentException) { return true }
        synchronized(lock) {
            val pending = active?.pending ?: return true
            val request = pending.request
            if (reply.transferId != request.transferId || reply.revisionMs != request.revisionMs) return true
            val accepted = reply.type == DashboardWire.ACK && reply.argument == request.type.toLong() &&
                when (request.type) {
                    DashboardWire.DATA -> reply.offset == request.offset + request.payload.size
                    DashboardWire.COMMIT -> reply.offset == request.offset
                    else -> true
                }
            if (accepted || reply.type == DashboardWire.ERROR) pending.reply.complete(data.copyOf())
        }
        return true
    }

    private fun isCurrent(transfer: Transfer): Boolean =
        synchronized(lock) { active === transfer } && readyDevice.get() == transfer.deviceId

    private fun sendIfCurrent(transfer: Transfer, packet: ByteArray): Boolean {
        if (!isCurrent(transfer)) return false
        send.accept(packet)
        return true
    }

    fun reset() {
        synchronized(lock) {
            active?.job?.cancel()
            active = null
        }
    }

    companion object {
        private val LOG = LoggerFactory.getLogger(DashboardWeatherLink::class.java)
        private val PROBE = "STL-WX-PROBE".encodeToByteArray()
        private val PROBE_REPLY = "STL-WX-READY".encodeToByteArray()
        private val EMPTY = "{\"schema\":1}".encodeToByteArray()
        private val FRAME_PREFIX = "STL1".encodeToByteArray()
        private const val REQUEST_MAGIC = 0x574c5453 // STLW, little endian
        private const val REQUEST_BYTES = 12
    }
}
