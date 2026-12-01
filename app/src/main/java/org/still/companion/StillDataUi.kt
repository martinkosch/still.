// SPDX-License-Identifier: AGPL-3.0-or-later
package org.still.companion

import android.content.ContentResolver
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.ZoneId

@Composable
internal fun DashboardDialog(layout: DashboardLayout, save: (DashboardLayout) -> Unit, close: () -> Unit) {
    AlertDialog(onDismissRequest = close, title = { Text("Your dashboard.") }, text = {
        Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Choose and reorder the optional Today cards. Heart rate and resting heart rate stay at the top. History is unchanged.", style = MaterialTheme.typography.bodySmall)
            layout.order.forEachIndexed { index, metric ->
                HorizontalDivider()
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(metric.title, Modifier.weight(1f))
                    Switch(checked = metric !in layout.hidden, onCheckedChange = { save(layout.toggle(metric)) }, modifier = Modifier.semantics { contentDescription = "Show ${metric.title}" })
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = { save(layout.move(metric, -1)) }, enabled = index > 0, modifier = Modifier.semantics { contentDescription = "Move ${metric.title} up" }) { Text("Move up") }
                    TextButton(onClick = { save(layout.move(metric, 1)) }, enabled = index < layout.order.lastIndex, modifier = Modifier.semantics { contentDescription = "Move ${metric.title} down" }) { Text("Move down") }
                }
            }
            HorizontalDivider()
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Last night timeline", Modifier.weight(1f))
                Switch(checked = layout.showNight, onCheckedChange = { save(layout.night(it)) }, modifier = Modifier.semantics { contentDescription = "Show last night timeline" })
            }
            TextButton(onClick = { save(DashboardLayout.decode()) }) { Text("Restore default layout") }
            Text("Changes are saved on this phone as you make them. Hiding a card does not disable tracking or delete readings.", style = MaterialTheme.typography.bodySmall)
        }
    }, confirmButton = { TextButton(onClick = close) { Text("Done") } })
}

@Composable
internal fun PrivacyDialog(screenProtected: Boolean, setProtected: (Boolean) -> Unit, openPermissions: () -> Unit,
                           openNotificationAccess: () -> Unit, openData: () -> Unit, openLegacy: (() -> Unit)?, close: () -> Unit) {
    AlertDialog(onDismissRequest = close, title = { Text("Your privacy.") }, text = {
        Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Local by design", style = MaterialTheme.typography.titleSmall)
            Text("The private mainline build removes direct internet and Internet Helper permissions and disables automatic cloud backup in the source manifest. Verify the compiled APK before release. Watch provisioning and external integrations are separate.", style = MaterialTheme.typography.bodySmall)
            HorizontalDivider()
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Protect still. screens", Modifier.weight(1f))
                Switch(checked = screenProtected, onCheckedChange = setProtected, modifier = Modifier.semantics { contentDescription = "Protect still. screens" })
            }
            Text("Asks Android to block screenshots and recent-app previews of the new still. activity. This does not protect legacy screens, system dialogs, exports, or other apps.", style = MaterialTheme.typography.bodySmall)
            HorizontalDivider()
            TextButton(onClick = openPermissions) { Text("Android app permissions and storage") }
            TextButton(onClick = openNotificationAccess) { Text("Android notification access") }
            Text("Review notification forwarding and optional health-data sharing in the existing settings. Revoking a permission can disable the corresponding feature.", style = MaterialTheme.typography.bodySmall)
            HorizontalDivider()
            Text("Data ownership", style = MaterialTheme.typography.titleSmall)
            Text("Daily CSV/JSON exports exclude Bluetooth addresses, authentication keys and preferences. They are unencrypted. Full upstream backups include preferences and may contain credentials; keep them private and encrypted at rest.", style = MaterialTheme.typography.bodySmall)
            TextButton(onClick = openData) { Text("Existing backup and restore") }
            if (openLegacy != null) {
                Text("Disconnect from the Device screen. To forget a watch, use Device > Advanced. Deleting a device removes its local records and preferences and unpairs it; you may need to provision it again through Zepp. Clearing Android app storage removes all local app data. Neither action removes external copies; this is not a factory-reset control.", style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = openLegacy) { Text("Existing device controls") }
            }
        }
    }, confirmButton = { TextButton(onClick = close) { Text("Done") } })
}

private data class PreparedExport(val filename: String, val format: ExportFormat, val text: String, val rows: Int, val recorded: Int, val errors: Int)

/** Always composed at the root; the document picker's callbacks do not depend on the selected tab. */
@Composable
internal fun HealthExportFlow(repository: StillRepository, watch: Watch?, zone: ZoneId, endDay: LocalDate, close: () -> Unit) {
    val resolver = LocalContext.current.applicationContext.contentResolver
    val scope = rememberCoroutineScope()
    var ready by remember { mutableStateOf<PreparedExport?>(null) }
    var pending by remember { mutableStateOf<PreparedExport?>(null) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }

    fun complete(uri: Uri?, format: ExportFormat) {
        val document = pending
        pending = null
        if (uri == null) { close(); return }
        // Do not write after a process/activity recreation or mismatched callback. No health payload is saved in state bundles.
        if (document == null || document.format != format || uri.scheme != ContentResolver.SCHEME_CONTENT) {
            message = "No export was written. The export request was no longer available. A document may have been created; check its contents."
            close()
            return
        }
        busy = true
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    val out = resolver.openOutputStream(uri, "wt") ?: error("Document is not writable")
                    out.use { it.write(document.text.toByteArray(Charsets.UTF_8)); it.flush() }
                }
                message = "Export written: ${document.rows} daily metric rows, ${document.recorded} with recorded values. Check the chosen document."
            } catch (e: CancellationException) { throw e }
              catch (_: Exception) { message = "The export could not be completed. The chosen document may be empty or incomplete; check it before using it." }
            finally { busy = false; close() }
        }
    }
    val csv = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { complete(it, ExportFormat.CSV) }
    val json = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { complete(it, ExportFormat.JSON) }

    if (busy) {
        AlertDialog(onDismissRequest = {}, properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false),
            title = { Text("Preparing your export") }, text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    Text("Reading or writing locally. Keep this screen open; no network fetch is required.")
                }
            }, confirmButton = {})
    } else if (ready != null) {
        val document = ready!!
        AlertDialog(onDismissRequest = { ready = null; close() }, title = { Text("Save ${document.format.label} export") }, text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("${document.rows} daily metric rows; ${document.recorded} with recorded values. Missing and unsupported readings remain empty.")
                if (document.errors > 0) Text("${document.errors} rows could not be read. They are marked ERROR, not replaced with numbers.", color = MaterialTheme.colorScheme.error)
                Text("This file contains private, unencrypted health summaries. Choose a local folder in the Android file picker, not a cloud provider, if you want to keep it on this device.", style = MaterialTheme.typography.bodySmall)
            }
        }, confirmButton = {
            TextButton(onClick = {
                ready = null; pending = document
                try {
                    when (document.format) { ExportFormat.CSV -> csv.launch(document.filename); ExportFormat.JSON -> json.launch(document.filename) }
                } catch (_: Exception) {
                    pending = null; message = "The Android document picker is unavailable. No export was written."; close()
                }
            }) { Text("Choose location") }
        }, dismissButton = { TextButton(onClick = { ready = null; close() }) { Text("Cancel") } })
    } else if (watch != null && pending == null) {
        key(watch.id) {
            ExportConfigDialog(watch, zone, endDay, close) { selection, format ->
                busy = true
                scope.launch {
                    try {
                        val dataset = repository.prepareExport(watch.id, selection)
                        check(dataset.model == watch.modelCode)
                        val text = withContext(Dispatchers.Default) { dataset.serialize(format) }
                        ready = PreparedExport(selection.filename(format), format, text, dataset.rowCount, dataset.recordedCount, dataset.errorCount)
                    } catch (e: CancellationException) { throw e }
                      catch (_: Exception) { message = "Could not prepare the selected watch's export. No file was written. Refresh device status and try again."; close() }
                    finally { busy = false }
                }
            }
        }
    }
    message?.let { text -> AlertDialog(onDismissRequest = { message = null }, title = { Text("Health export") }, text = { Text(text) }, confirmButton = { TextButton(onClick = { message = null }) { Text("OK") } }) }
}

@Composable
private fun ExportConfigDialog(watch: Watch, zone: ZoneId, endDay: LocalDate, close: () -> Unit, prepare: (ExportSelection, ExportFormat) -> Unit) {
    val today = LocalDate.now(zone)
    val end = minOf(endDay, today)
    var firstText by remember { mutableStateOf(end.minusDays(6).toString()) }
    var lastText by remember { mutableStateOf(end.toString()) }
    var format by remember { mutableStateOf(ExportFormat.CSV) }
    val selection = parseExportSelection(firstText, lastText, zone, today)
    AlertDialog(onDismissRequest = close, title = { Text("Export daily summaries") }, text = {
        Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(watch.name, style = MaterialTheme.typography.titleSmall)
            Text("One watch. Up to 31 consecutive local dates. All eight daily metric statuses, independent of dashboard visibility. No raw samples, sleep stages or workout routes. Use the existing full backup for restoring data.", style = MaterialTheme.typography.bodySmall)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(1L, 7L, 30L).forEach { days ->
                    FilterChip(selected = selection != null && selection.days == days && selection.last == end,
                        onClick = { firstText = end.minusDays(days - 1).toString(); lastText = end.toString() }, label = { Text("${days}d") })
                }
            }
            OutlinedTextField(value = firstText, onValueChange = { firstText = it.take(10) }, label = { Text("First date · YYYY-MM-DD") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = lastText, onValueChange = { lastText = it.take(10) }, label = { Text("Last date · YYYY-MM-DD") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Text(selection?.let { "${it.days} local days · ${zone.id}" } ?: "Enter a valid range of 1–31 dates, no later than today.", style = MaterialTheme.typography.bodySmall,
                color = if (selection == null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ExportFormat.entries.forEach { option -> FilterChip(selected = format == option, onClick = { format = option }, label = { Text(option.label) }) }
            }
        }
    }, confirmButton = { TextButton(enabled = selection != null, onClick = { selection?.let { prepare(it, format) } }) { Text("Review export") } }, dismissButton = { TextButton(onClick = close) { Text("Cancel") } })
}

@Composable
internal fun BackupWarningDialog(proceed: () -> Unit, close: () -> Unit) {
    AlertDialog(onDismissRequest = close, title = { Text("Existing backup and restore") },
        text = { Text("The upstream backup includes the database, preferences and files. It may include authentication keys in plaintext. Keep backups private and encrypted at rest; do not share them. Restoring can replace local data. Use the daily CSV/JSON export if you only need health summaries.") },
        confirmButton = { TextButton(onClick = proceed) { Text("Open backup controls") } },
        dismissButton = { TextButton(onClick = close) { Text("Cancel") } })
}

@Composable
internal fun ForgetWatchDialog(watch: Watch, close: () -> Unit, forget: (Boolean) -> Unit) {
    var acknowledged by remember(watch.id) { mutableStateOf(false) }
    var deleteFiles by remember(watch.id) { mutableStateOf(false) }
    AlertDialog(onDismissRequest = close, title = { Text("Forget ${watch.name}?") }, text = {
        Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("The existing device deletion process removes this watch's local records, device preferences (including cached credentials where stored there) and cache, and unpairs it from Android. Provisioning through Zepp may be needed again. This is not a factory-reset control. External copies are not erased.")
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = deleteFiles, onCheckedChange = { deleteFiles = it }, modifier = Modifier.semantics { contentDescription = "Also delete the upstream device export folder" })
                Text("Also delete the upstream device export folder", Modifier.weight(1f))
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = acknowledged, onCheckedChange = { acknowledged = it }, modifier = Modifier.semantics { contentDescription = "I understand the local data loss and unpairing" })
                Text("I understand the local data loss and unpairing.", Modifier.weight(1f))
            }
        }
    }, confirmButton = { TextButton(enabled = acknowledged, onClick = { if (acknowledged) forget(deleteFiles) }) { Text("Forget and delete") } },
        dismissButton = { TextButton(onClick = close) { Text("Cancel") } })
}
