// SPDX-License-Identifier: AGPL-3.0-or-later
package org.still.companion

import android.net.Uri
import android.widget.ImageView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.doOnLayout
import kotlinx.coroutines.CancellationException
import nodomain.freeyourgadget.gadgetbridge.activities.workouts.WorkoutTab
import nodomain.freeyourgadget.gadgetbridge.model.GPSCoordinate
import nodomain.freeyourgadget.gadgetbridge.util.maps.MapsManager
import org.mapsforge.map.android.graphics.AndroidGraphicFactory
import org.mapsforge.map.android.view.MapView
import java.io.File
import java.time.ZoneId

/** Track files are read only after a workout is opened. */
@Composable
internal fun WorkoutBrowser(
    repository: StillRepository, deviceId: String, range: Range, label: String, zone: ZoneId,
    openTools: (String, Long) -> Unit, dismiss: () -> Unit,
) {
    key(deviceId, range) {
        var page by rememberSaveable { mutableIntStateOf(0) }
        var opened by rememberSaveable { mutableStateOf<Long?>(null) }
        var retry by remember { mutableIntStateOf(0) }
        val listState = rememberLazyListState()
        val result by key(page, retry) {
            produceState<WorkoutPage?>(null, repository, deviceId, range, page) {
                value = try {
                    repository.loadWorkoutPage(deviceId, range, page)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    WorkoutPage(emptyList(), false, Availability.ERROR)
                }
            }
        }
        val id = opened
        if (id != null) {
            key(id) {
                OpenWorkout(repository, deviceId, id, range, zone,
                    back = { opened = null }, tools = { dismiss(); openTools(deviceId, id) })
            }
        } else {
            StillDetail("Workouts", label, "Back to Activity", dismiss) {
                LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    val records = result
                    when {
                        records == null -> item { Notice("Reading workout history…") }
                        records.availability == Availability.ERROR -> item {
                            Panel {
                                Text("Could not read workout history.", color = Secondary)
                                TextButton(onClick = { retry++ }) { Text("Retry") }
                            }
                        }
                        records.records.isEmpty() -> item { Notice("No recorded workouts in this period.") }
                    }
                    items(records?.records.orEmpty(), key = { it.id }) { record ->
                        Panel(Modifier.fillMaxWidth()) {
                            DataActionRow(record.title, "${sleepTime(record.start, zone)} · ${workoutElapsed(record.elapsedMs)}") {
                                opened = record.id
                            }
                        }
                    }
                    if (records != null && (page > 0 || records.more)) item {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween) {
                            TextButton(onClick = { page-- }, enabled = page > 0) { Text("Previous page") }
                            TextButton(onClick = { page++ }, enabled = records.more && page < 10_000) { Text("Next page") }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OpenWorkout(
    repository: StillRepository, deviceId: String, id: Long, range: Range, zone: ZoneId,
    back: () -> Unit, tools: () -> Unit,
) {
    var retry by remember { mutableIntStateOf(0) }
    val result by key(retry) {
        produceState<Result<WorkoutDetail?>?>(null, repository, deviceId, id, range) {
            value = try {
                Result.success(repository.loadWorkout(deviceId, id)?.takeIf { it.record.start in range })
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
    }
    val detail = result?.getOrNull()
    val record = detail?.record
    StillDetail(record?.title ?: "Workout",
        record?.let { "${sleepTime(it.start, zone)} · ${workoutElapsed(it.elapsedMs)} elapsed" },
        "Back to workouts", back, icon = detail?.activityIcon ?: 0, actions = {
            if (record != null) {
                var menu by remember { mutableStateOf(false) }
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Outlined.MoreVert, "Workout options") }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text("Workout tools") }, onClick = { menu = false; tools() })
                    }
                }
            }
        }) {
        if (detail != null) WorkoutTabs(detail)
        else Column(Modifier.fillMaxWidth().padding(16.dp)) {
            if (result == null) Notice("Reading recorded workout…")
            else Panel(Modifier.fillMaxWidth()) {
                Text("This workout is unavailable.", color = Secondary)
                TextButton(onClick = { retry++ }) { Text("Retry") }
            }
        }
    }
}

@Composable
private fun WorkoutTabs(detail: WorkoutDetail) {
    val context = LocalContext.current
    val tabs = WorkoutTab.entries.filter {
        when (it) {
            WorkoutTab.OVERVIEW, WorkoutTab.DETAILS -> true
            WorkoutTab.LAPS -> detail.laps.isNotEmpty()
            WorkoutTab.CHARTS -> detail.charts.isNotEmpty() || detail.zones != null ||
                detail.chartStatus == Availability.ERROR || detail.chartStatus == Availability.UNVERIFIED
        }
    }
    var tabName by rememberSaveable { mutableStateOf(WorkoutTab.OVERVIEW.name) }
    val tab = tabs.firstOrNull { it.name == tabName } ?: WorkoutTab.OVERVIEW
    val tabsState = rememberSaveableStateHolder()
    val sharedPlot = remember(detail.record) { WorkoutPlotState(detail.record.elapsedRange) }
    Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
        StillChoices("Workout tab", tabs, tab, { context.getString(it.labelRes) }) { tabName = it.name }
    }
    tabsState.SaveableStateProvider(tab.name) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            when (tab) {
                WorkoutTab.OVERVIEW -> {
                    detail.photoPath?.let { path -> item { WorkoutPhoto(path) } }
                    items(detail.overview) { group -> WorkoutGroupCard(group, tiles = group.table.isEmpty()) }
                    if (detail.overview.isEmpty()) item {
                        Panel(Modifier.fillMaxWidth()) { TimelineReading("Elapsed time", workoutElapsed(detail.record.elapsedMs), null, "") {} }
                    }
                    if (detail.route.isNotEmpty()) item { WorkoutMap(detail.route) }
                }
                WorkoutTab.LAPS, WorkoutTab.DETAILS -> {
                    val groups = if (tab == WorkoutTab.LAPS) detail.laps else detail.details
                    if (groups.isEmpty()) item { Notice("No additional workout statistics recorded.") }
                    items(groups) { WorkoutGroupCard(it) }
                }
                WorkoutTab.CHARTS -> {
                    if (detail.charts.isEmpty() && detail.chartStatus != Availability.MISSING) item {
                        Notice(if (detail.chartStatus == Availability.UNVERIFIED) "This recording is too large to chart."
                            else "Could not read the recorded track.")
                    }
                    itemsIndexed(detail.charts, key = { index, chart -> "$index:${chart.id}" }) { _, chart ->
                        val state = if (chart.recovery) remember(chart.range) { WorkoutPlotState(chart.range) } else sharedPlot
                        WorkoutPlotCard(chart, state, if (chart.recovery) emptyList() else detail.intervals)
                    }
                    detail.zones?.let { zones -> item { WorkoutGroupCard(zones) } }
                }
            }
        }
    }
}

@Composable
private fun WorkoutGroupCard(group: WorkoutGroup, tiles: Boolean = false) {
    Panel(Modifier.fillMaxWidth()) {
        Text(group.title, style = MaterialTheme.typography.titleMedium)
        if (tiles) {
            WorkoutStatTiles(group.stats)
        } else group.stats.forEachIndexed { index, stat ->
            if (index > 0) HorizontalDivider(color = Line)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stat.label, Modifier.weight(1f), color = Secondary, style = MaterialTheme.typography.bodyMedium)
                Text(stat.value, textAlign = TextAlign.End, style = MaterialTheme.typography.bodyMedium)
            }
            stat.progress?.let { progress ->
                LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth().height(4.dp),
                    color = Gold, trackColor = Line)
            }
        }
        if (group.table.isNotEmpty()) WorkoutTable(group.table)
    }
}

@Composable
private fun WorkoutStatTiles(stats: List<WorkoutStat>) {
    stats.chunked(2).forEach { row ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            row.forEach { stat ->
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(stat.value, style = MaterialTheme.typography.titleMedium)
                    Text(stat.label, color = Secondary, style = MaterialTheme.typography.bodySmall)
                }
            }
            if (row.size == 1) Spacer(Modifier.weight(1f))
        }
    }
}

@Composable
private fun WorkoutTable(rows: List<WorkoutTableRow>) {
    val count = rows.maxOf { it.cells.size }
    if (count == 0) return
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columnWidth = (maxWidth / count).coerceAtLeast(96.dp)
        Column(Modifier.horizontalScroll(rememberScrollState())) {
            rows.forEachIndexed { index, row ->
                if (index > 0) HorizontalDivider(color = Line, modifier = Modifier.width(columnWidth * count))
                Row {
                    repeat(count) { column ->
                        Text(row.cells.getOrNull(column).orEmpty(), Modifier.width(columnWidth).padding(horizontal = 6.dp, vertical = 8.dp),
                            textAlign = if (column == 0) TextAlign.Start else TextAlign.End,
                            color = if (row.header) Secondary else TextGreen,
                            style = if (row.header) MaterialTheme.typography.labelMedium else MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
}

private class WorkoutPlotState(range: Range) {
    val fullAxis = TimelineAxis(range)
    var zoom by mutableStateOf(PlotWindow())
    var cursor by mutableStateOf<Long?>(null)
}

@Composable
private fun WorkoutPlotCard(chart: WorkoutPlot, state: WorkoutPlotState, intervals: List<WorkoutInterval>) {
    val axis = remember(state.fullAxis, state.zoom) { TimelineAxis(state.fullAxis.crop(state.zoom)) }
    val view = axis.range
    val target = state.cursor?.takeIf { it in view }
    val available = remember(chart.samples, view) { visiblePlotBuckets(chart.samples, view) }
    val selected = if (target == null) available.lastOrNull() else selectPlotBucket(available, target, snap = false)
    val at = target ?: selected?.center
    val reading = selected?.mean?.let(chart.format)
    val phase = at?.let { time -> intervals.lastOrNull { it.at <= time }?.title }
    val caption = listOfNotNull(at?.let(::workoutElapsed), phase, "No reading".takeIf { reading == null }).joinToString(" · ")
    val density = LocalDensity.current
    var columns by remember { mutableIntStateOf(200) }
    val marks = remember(chart, axis, columns) {
        plotMarks(visiblePlotBuckets(chart.samples, view, includeNeighbors = true), axis, columns, chart.gapMs, chart.breaks)
    }
    fun move(delta: Int): Boolean {
        val time = at ?: view.from
        val next = if (delta < 0) available.lastOrNull { it.center < time } else available.firstOrNull { it.center > time }
        state.cursor = next?.center ?: return false
        return true
    }

    Panel(Modifier.fillMaxWidth()) {
        TimelineReading(chart.title, reading, chart.unit, caption) {
            when {
                view != state.fullAxis.range -> TextButton(onClick = { state.zoom = PlotWindow(); state.cursor = null }) { Text("Reset zoom") }
                target != null -> TextButton(onClick = { state.cursor = null }) { Text("Latest") }
            }
        }
        PlotWithAxis(chart.ticks, 170.dp, labels = {
            TimelineLabels((0..2).map { workoutElapsed(view.from + (view.until - view.from - 1) * it / 2) })
        }, formatTick = chart.format) { modifier, inset ->
            Canvas(modifier.onSizeChanged {
                columns = (with(density) { it.width.toDp().value } / 1.5f).toInt().coerceAtLeast(1)
            }.semantics {
                contentDescription = "${chart.title} timeline. Pinch to zoom or drag to select a time."
                stateDescription = listOfNotNull(reading, chart.unit.takeIf { reading != null && it.isNotBlank() }, caption).joinToString(" ")
                customActions = listOf(
                    CustomAccessibilityAction("Previous measurement") { move(-1) },
                    CustomAccessibilityAction("Next measurement") { move(1) },
                    CustomAccessibilityAction("Reset zoom") { state.zoom = PlotWindow(); state.cursor = null; true },
                )
            }.scrub(axis, onPinch = { focus, pan, scale ->
                val duration = state.fullAxis.range.until.toDouble()
                val proposed = state.zoom.transform(focus, pan, scale, (MIN_LINE_WINDOW_MS / duration).coerceAtMost(1.0))
                val local = visiblePlotBuckets(chart.samples, state.fullAxis.crop(proposed), includeNeighbors = true)
                val minimum = (linePlotResolution(local) / duration).coerceAtMost(state.zoom.width)
                state.zoom = state.zoom.transform(focus, pan, scale, minimum)
            }) { time ->
                val snapDistance = minOf(chart.gapMs, 2 * WORKOUT_SNAP_MS)
                state.cursor = selectPlotBucket(available, time, snap = true, gapMs = snapDistance)?.center ?: time
            }) {
                drawTimeline(axis, chart.ticks, inset, target) { plot ->
                    intervals.drop(1).filter { it.at in view }.forEach { interval ->
                        val x = plot.x(interval.at)
                        drawLine(Gold.copy(alpha = .4f), Offset(x, plot.top), Offset(x, plot.bottom), 1.dp.toPx())
                    }
                    drawTimelineMarks(plot, marks, chart.dots)
                }
            }
        }
        if (chart.stats.isNotEmpty()) WorkoutStatTiles(chart.stats)
    }
}

@Composable
private fun WorkoutPhoto(path: String) {
    AndroidView(factory = { context -> ImageView(context).apply { scaleType = ImageView.ScaleType.CENTER_CROP } },
        update = { it.setImageURI(Uri.fromFile(File(path))) },
        modifier = Modifier.fillMaxWidth().height(180.dp).clip(RoundedCornerShape(16.dp)))
}

@Composable
private fun WorkoutMap(route: List<WorkoutRoutePoint>) {
    val coordinates = remember(route) { route.map { GPSCoordinate(it.longitude, it.latitude) } }
    Panel(Modifier.fillMaxWidth()) {
        Text("Route", style = MaterialTheme.typography.titleMedium)
        AndroidView(
            factory = { context ->
                AndroidGraphicFactory.createInstance(context.applicationContext)
                MapView(context).apply {
                    setBuiltInZoomControls(false)
                    val manager = MapsManager(context, this)
                    tag = manager
                    manager.loadMaps()
                    model.displayModel.setBackgroundColor(Forest.toArgb())
                    doOnLayout { manager.setTrack(coordinates) }
                }
            },
            onRelease = { map ->
                (map.tag as MapsManager).onDestroy()
                map.destroyAll()
            },
            modifier = Modifier.fillMaxWidth().height(230.dp).clip(RoundedCornerShape(12.dp))
                .semantics { contentDescription = "Recorded workout route" },
        )
    }
}
