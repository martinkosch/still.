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
class DashboardWeatherLink @JvmOverloads constructor(
    private val readyDevice: Supplier<String?>,
    private val weatherSource: Supplier<DashboardWeatherInput?>,
    private val send: Consumer<ByteArray>,
    private val cacheLoad: Supplier<Job?> = Supplier { null },
) {
    private val lock = Any()
    private var sessionDevice: String? = null
    private var active: Transfer? = null

    private class Transfer(val deviceId: String, val id: Long) {
        val job = Job()
        var pending: Pending? = null
    }

    private class Pending(val request: DashboardWire.Frame) {
        val reply = CompletableDeferred<ByteArray>()
    }

    fun handle(data: ByteArray): Boolean {
        if (data.size < APP_HEADER_BYTES) return false
        val message = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
        if (message.short.toInt() != APP_FLAG_VERSION) return false
        val type = message.short.toInt()
        val watchPort = message.short.toInt()
        val phonePort = message.short.toInt()
        if (watchPort != WATCH_PORT || message.int != DashboardWire.APP_ID || message.int != 0) return false
        val deviceId = readyDevice.get() ?: return true

        when (type) {
            APP_SHAKE -> if (phonePort == 0 && hasAppMarker(message)) {
                synchronized(lock) {
                    resetSession(deviceId)
                    send.accept(appMessage(APP_SHAKE, byteArrayOf(1)))
                }
                LOG.debug("Dashboards app handshake replied")
            }
            APP_CLOSE -> if (phonePort == PHONE_PORT && hasAppMarker(message)) {
                synchronized(lock) { if (sessionDevice == deviceId) resetSession(null) }
            }
            APP_DATA -> if (phonePort == PHONE_PORT) handleData(message, deviceId)
        }
        return true
    }

    private fun hasAppMarker(message: ByteBuffer): Boolean =
        message.remaining() == 1 && message.get() == DashboardWire.APP_ID.toByte()

    private fun handleData(message: ByteBuffer, deviceId: String) {
        when (message.remaining()) {
            REQUEST_BYTES -> {
                if (message.int != REQUEST_MAGIC || message.int != DashboardWire.APP_ID) return
                val id = message.int.toLong() and 0xffff_ffffL
                if (id != 0L) start(deviceId, id)
            }
            DashboardWire.HEADER -> handleReply(ByteArray(DashboardWire.HEADER).also(message::get), deviceId)
        }
    }

    private fun start(deviceId: String, id: Long) {
        val transfer = synchronized(lock) {
            if (sessionDevice != deviceId || active?.id == id) return
            active?.job?.cancel()
            Transfer(deviceId, id).also { active = it }
        }
        CoroutineScope(transfer.job + Dispatchers.IO).launch {
            try {
                // A request can arrive while the phone is still restoring its cache after startup.
                val weather = weatherSource.get() ?: cacheLoad.get()?.let { load ->
                    withTimeoutOrNull(2_000) { load.join() }
                    weatherSource.get()
                }
                val now = System.currentTimeMillis()
                val snapshot = encodeDashboardSnapshot(weather, emptyList(), now / 1000, ZoneId.systemDefault())
                if (snapshot.contentEquals(EMPTY)) {
                    LOG.debug("No usable Dashboards forecast in the provider cache")
                    sendIfCurrent(transfer, DashboardWire.encode(DashboardWire.Frame(
                        DashboardWire.ERROR, id, DashboardWire.INVALID_SNAPSHOT, 0, now,
                    )))
                    return@launch
                }
                val sender = DashboardSnapshotSender(nextId = { id }, chunkSize = 192)
                sender.send(snapshot, deviceId, link(transfer)) {
                    check(synchronized(lock) { isCurrent(transfer) } && weatherSource.get() != null) { "Weather link closed" }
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

    private fun handleReply(data: ByteArray, deviceId: String) {
        val reply = try { DashboardWire.decode(data) } catch (_: IllegalArgumentException) { return }
        synchronized(lock) {
            if (sessionDevice != deviceId) return
            val pending = active?.pending ?: return
            val request = pending.request
            if (reply.transferId != request.transferId || reply.revisionMs != request.revisionMs) return
            val accepted = reply.type == DashboardWire.ACK && reply.argument == request.type.toLong() &&
                when (request.type) {
                    DashboardWire.DATA -> reply.offset == request.offset + request.payload.size
                    DashboardWire.COMMIT -> reply.offset == request.offset
                    else -> true
                }
            if (accepted || reply.type == DashboardWire.ERROR) pending.reply.complete(data.copyOf())
        }
    }

    private fun isCurrent(transfer: Transfer): Boolean =
        active === transfer && readyDevice.get() == transfer.deviceId

    private fun sendIfCurrent(transfer: Transfer, packet: ByteArray): Boolean = synchronized(lock) {
        if (!isCurrent(transfer)) return false
        send.accept(appMessage(APP_DATA, packet))
        true
    }

    fun reset() = synchronized(lock) { resetSession(null) }

    // Called with lock held so a closed session cannot enqueue more replies.
    private fun resetSession(deviceId: String?) {
        sessionDevice = deviceId
        active?.job?.cancel()
        active = null
    }

    companion object {
        private val LOG = LoggerFactory.getLogger(DashboardWeatherLink::class.java)
        private val EMPTY = "{\"schema\":1}".encodeToByteArray()
        private const val REQUEST_MAGIC = 0x574c5453 // STLW, little endian
        private const val REQUEST_BYTES = 12

        // App routing header from Zepp's ZML MessageBuilder, carried on endpoint 0x00a0.
        private const val APP_HEADER_BYTES = 16
        private const val APP_FLAG_VERSION = 0x0101
        private const val APP_SHAKE = 1
        private const val APP_CLOSE = 2
        private const val APP_DATA = 4
        private const val WATCH_PORT = 20
        private const val PHONE_PORT = 32

        private fun appMessage(type: Int, payload: ByteArray): ByteArray =
            ByteBuffer.allocate(APP_HEADER_BYTES + payload.size).order(ByteOrder.LITTLE_ENDIAN)
                .putShort(APP_FLAG_VERSION.toShort()).putShort(type.toShort())
                .putShort(WATCH_PORT.toShort()).putShort(PHONE_PORT.toShort())
                .putInt(DashboardWire.APP_ID).putInt(0).put(payload).array()
    }
}
