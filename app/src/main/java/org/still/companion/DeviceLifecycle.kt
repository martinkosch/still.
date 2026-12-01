// SPDX-License-Identifier: AGPL-3.0-or-later
package org.still.companion

/** Persist only the selected identifier; a removed device requires an explicit new choice. */
data class WatchSelection(val id: String? = null, val needsChoice: Boolean = false)
fun reconcileWatchSelection(selection: WatchSelection, watches: List<Watch>): WatchSelection = when {
    selection.id != null -> if (watches.any { it.id == selection.id }) selection else WatchSelection(needsChoice = true)
    selection.needsChoice -> selection
    else -> WatchSelection(selectDevice(watches, null, { it.id }, { it.connection == Connection.CONNECTED })?.id)
}

/** A device fetch finishing does not certify that each underlying transfer succeeded. */
fun reportedFetchEnd(at: Long, now: Long): Long? = at.takeIf { it > 0 && it <= now }

enum class ConnectionRequest(val label: String) {
    SYNC("Sync requested"), RECONNECT("Connection requested"), DISCONNECT("Disconnection requested")
}
data class RequestResult(val accepted: Boolean, val message: String)
data class PendingConnection(val watchId: String, val action: ConnectionRequest, val previousFetchEnd: Long?) {
    fun observed(watch: Watch?): Boolean = watch == null || watch.id != watchId || when (action) {
        ConnectionRequest.SYNC -> watch.busy || watch.lastFetchEnd != previousFetchEnd || watch.connection != Connection.CONNECTED
        ConnectionRequest.RECONNECT -> watch.connection != Connection.DISCONNECTED
        ConnectionRequest.DISCONNECT -> watch.connection == Connection.DISCONNECTED
    }
}
