// SPDX-License-Identifier: AGPL-3.0-or-later
package org.still.companion

import android.content.ContentResolver
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.zIndex
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
internal fun DashboardDialog(
    layout: DashboardLayout, supported: Set<Metric>, save: (DashboardLayout) -> Unit, close: () -> Unit,
    sleepOnlyRespiration: Boolean,
    showGuides: Boolean, setShowGuides: (Boolean) -> Unit,
    stepGoal: Int, saveStepGoal: (Int) -> Unit,
) {
    var editingGoal by remember { mutableStateOf(false) }
    if (editingGoal) {
        StepGoalDialog(stepGoal, { editingGoal = false }) { goal ->
            saveStepGoal(goal)
            editingGoal = false
        }
        return
    }
    val order = layout.order.filter { it in supported }
    AlertDialog(onDismissRequest = close, title = { Text("View settings") },
        containerColor = MaterialTheme.colorScheme.surface, text = {
            OrderableMetrics(
                order = order,
                title = { metricTitle(it, sleepOnlyRespiration) },
                shown = { it !in layout.hidden },
                move = { metric, index -> save(layout.moveTo(metric, layout.order.indexOf(order[index]))) },
                toggle = { save(layout.toggle(it)) },
                header = {
                    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Plot goals and ranges", Modifier.weight(1f))
                        Switch(checked = showGuides, onCheckedChange = setShowGuides,
                            modifier = Modifier.semantics { contentDescription = "Show plot goals and ranges" })
                    }
                    if (order.any { it.isSteps }) {
                        DataActionRow("Daily step goal", value = "${formatValue(Metric.STEPS, stepGoal.toDouble())} steps") { editingGoal = true }
                    }
                    if (order.size > 1) Text("Drag a handle to reorder the cards.", style = MaterialTheme.typography.bodySmall)
                },
                footer = {
                    if (Metric.SLEEP in supported) {
                        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("Sleep stages in Day", Modifier.weight(1f))
                            Switch(checked = layout.showNight, onCheckedChange = { save(layout.night(it)) },
                                modifier = Modifier.semantics { contentDescription = "Show sleep stages in Day" })
                        }
                    }
                    TextButton(onClick = { save(DashboardLayout.decode()) }) { Text("Restore default layout") }
                },
            )
        }, confirmButton = { TextButton(onClick = close) { Text("Done") } })
}

@Composable
private fun StepGoalDialog(goal: Int, close: () -> Unit, save: (Int) -> Unit) {
    var draft by remember(goal) { mutableStateOf(goal.toString()) }
    val steps = draft.toIntOrNull()?.takeIf { it > 0 }
    AlertDialog(onDismissRequest = close, title = { Text("Daily step goal") },
        containerColor = MaterialTheme.colorScheme.surface,
        text = {
            OutlinedTextField(draft, { draft = it }, label = { Text("Steps per day") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
        },
        confirmButton = { TextButton(enabled = steps != null, onClick = { steps?.let(save) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = close) { Text("Cancel") } })
}

@Composable
internal fun DailyNotificationDialog(preferences: StillUiPreferences, deviceId: String?, watchName: String?,
                                     available: Set<NotificationMetric>, close: () -> Unit) {
    var layout by remember(preferences, deviceId) { mutableStateOf(preferences.notificationLayout(deviceId)) }
    fun save(next: NotificationLayout) {
        layout = next
        preferences.saveNotificationLayout(deviceId, next)
    }
    val order = layout.order.filter { it in available }
    AlertDialog(onDismissRequest = close, title = { Text("Daily notification") },
        containerColor = MaterialTheme.colorScheme.surface, text = {
            if (order.isEmpty()) {
                Text("Select a watch or enable phone step recording to choose metrics.")
            } else OrderableMetrics(
                order = order,
                title = { it.label },
                shown = { it !in layout.hidden },
                move = { metric, index -> save(layout.move(metric, order[index])) },
                toggle = { save(layout.withVisibility(it, it in layout.hidden)) },
                header = {
                    watchName?.let { Text(it, style = MaterialTheme.typography.titleSmall) }
                    Text("Drag to set the order. The first three selected metrics with readings show when collapsed. Watch battery appears when expanded.",
                        style = MaterialTheme.typography.bodySmall)
                },
                footer = { TextButton(onClick = { save(NotificationLayout.decode()) }) { Text("Restore defaults") } },
            )
        }, confirmButton = { TextButton(onClick = close) { Text("Done") } })
}

@Composable
internal fun <T : Any> OrderableMetrics(
    order: List<T>, title: (T) -> String, shown: (T) -> Boolean, move: (T, Int) -> Unit, toggle: (T) -> Unit,
    header: @Composable ColumnScope.() -> Unit, footer: @Composable ColumnScope.() -> Unit,
) {
    val centers = remember { mutableStateMapOf<T, Float>() }
    val currentOrder by rememberUpdatedState(order)
    val moveItem by rememberUpdatedState(move)
    var dragged by remember { mutableStateOf<T?>(null) }
    var offset by remember { mutableFloatStateOf(0f) }
    fun destination(item: T): T? {
        val y = (centers[item] ?: return null) + offset
        return currentOrder.minByOrNull { abs((centers[it] ?: Float.POSITIVE_INFINITY) - y) }
    }
    val target = dragged?.let(::destination)
    Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState(), enabled = dragged == null),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        header()
        Column {
            order.forEachIndexed { index, item -> key(item) {
                val moving = dragged == item
                val label = title(item)
                Box(Modifier.fillMaxWidth().zIndex(if (moving) 1f else 0f)
                    .onGloballyPositioned { centers[item] = it.positionInRoot().y + it.size.height / 2f }) {
                    Surface(
                        modifier = Modifier.offset { IntOffset(0, if (moving) offset.roundToInt() else 0) },
                        color = if (moving || target == item) MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.surface,
                        shadowElevation = if (moving) 6.dp else 0.dp,
                    ) {
                        Row(Modifier.fillMaxWidth().heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
                            val handleColor = MaterialTheme.colorScheme.primary
                            Canvas(Modifier.size(48.dp).semantics {
                                contentDescription = "Reorder $label"
                                customActions = buildList {
                                    if (index > 0) add(CustomAccessibilityAction("Move $label up") { move(item, index - 1); true })
                                    if (index < order.lastIndex) add(CustomAccessibilityAction("Move $label down") { move(item, index + 1); true })
                                }
                            }.pointerInput(item) {
                                detectVerticalDragGestures(
                                    onDragStart = { dragged = item; offset = 0f },
                                    onDragCancel = { dragged = null; offset = 0f },
                                    onDragEnd = {
                                        destination(item)?.let { moveItem(item, currentOrder.indexOf(it)) }
                                        dragged = null
                                        offset = 0f
                                    },
                                ) { change, amount ->
                                    change.consume()
                                    val start = centers[item] ?: 0f
                                    val lo = (centers[currentOrder.first()] ?: start) - start
                                    val hi = (centers[currentOrder.last()] ?: start) - start
                                    offset = (offset + amount).coerceIn(minOf(lo, hi), maxOf(lo, hi))
                                }
                            }) {
                                for (y in listOf(-3.dp.toPx(), 3.dp.toPx())) {
                                    drawLine(handleColor, Offset(center.x - 7.dp.toPx(), center.y + y),
                                        Offset(center.x + 7.dp.toPx(), center.y + y), 2.dp.toPx(), cap = StrokeCap.Round)
                                }
                            }
                            Text(label, Modifier.weight(1f))
                            Switch(checked = shown(item), onCheckedChange = { toggle(item) },
                                modifier = Modifier.semantics { contentDescription = "Show $label" })
                        }
                    }
                }
                HorizontalDivider()
            } }
        }
        footer()
    }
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
            Text("One watch. Up to 31 consecutive local dates. All daily metric statuses, independent of dashboard visibility. No raw samples, sleep stages or workout routes. Use the existing full backup for restoring data.", style = MaterialTheme.typography.bodySmall)
            StillChoices("Export date range", listOf(1L, 7L, 30L), selection?.takeIf { it.last == end }?.days, { "${it}d" }) { days ->
                firstText = end.minusDays(days - 1).toString()
                lastText = end.toString()
            }
            OutlinedTextField(value = firstText, onValueChange = { firstText = it.take(10) }, label = { Text("First date · YYYY-MM-DD") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = lastText, onValueChange = { lastText = it.take(10) }, label = { Text("Last date · YYYY-MM-DD") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Text(selection?.let { "${it.days} local days · ${zone.id}" } ?: "Enter a valid range of 1–31 dates, no later than today.", style = MaterialTheme.typography.bodySmall,
                color = if (selection == null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
            StillChoices("Export format", ExportFormat.entries, format, { it.label }) { format = it }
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
