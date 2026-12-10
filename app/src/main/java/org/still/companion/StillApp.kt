// SPDX-License-Identifier: AGPL-3.0-or-later
package org.still.companion

import android.Manifest
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import nodomain.freeyourgadget.gadgetbridge.model.weather.GenericWeatherStatus
import nodomain.freeyourgadget.gadgetbridge.GBApplication
import nodomain.freeyourgadget.gadgetbridge.util.permissions.GBPermission
import java.time.*
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

internal val Forest = Color(0xFF151F19)
internal val SurfaceGreen = Color(0xFF202D24)
internal val TextGreen = Color(0xFFDBE6D9)
internal val Sage = Color(0xFF91B69A)
internal val ChartGreen = Color(0xFF92B69C)
internal val Gold = Color(0xFFD8B855)
internal val Secondary = Color(0xFFA1B5A5)
internal val Muted = Color(0xFF91A698)
internal val Line = Color(0xFF34473B)
private val Awake = Color(0xFFCDD2BC)
private val Rem = Color(0xFF9BBCAD)
private val Light = Color(0xFF628F80)
private val Deep = Color(0xFF436E61)
private val scheme = darkColorScheme(primary = Sage, onPrimary = Forest, background = Forest, onBackground = TextGreen, surface = SurfaceGreen, onSurface = TextGreen, onSurfaceVariant = Secondary, outline = Line, secondary = Secondary, secondaryContainer = SurfaceGreen, onSecondaryContainer = TextGreen, surfaceVariant = SurfaceGreen)
internal val valueStyle = TextStyle(fontSize = 33.sp, lineHeight = 36.sp, fontWeight = FontWeight.Medium, fontFeatureSettings = "tnum")
private val dateFormat = DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL)
private val clockFormat = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)
private fun time(at: Long, zone: ZoneId) = Instant.ofEpochMilli(at).atZone(zone).format(clockFormat)
private fun stageColor(stage: SleepStage) = when(stage){SleepStage.AWAKE -> Awake; SleepStage.REM -> Rem; SleepStage.LIGHT -> Light; SleepStage.DEEP -> Deep; SleepStage.UNCLASSIFIED -> Muted}
private enum class ActivityPeriod(val trendPeriod: Period?) {
    DAY(null), WEEK(Period.WEEK), MONTH(Period.MONTH), YEAR(Period.YEAR);

    val label: String get() = trendPeriod?.label ?: "Day"
}
private data class InventoryState(val watches: List<Watch>? = null, val loading: Boolean = true, val error: Boolean = false)
private data class LoadState(val request: Request? = null, val snapshot: Snapshot? = null, val loading: Boolean = true, val error: Boolean = false)
private data class ActivityPage(
    val range: Range,
    val swipe: Int,
    val charts: List<Trend>,
    val day: Daily?,
    val sleepOnlyRespiration: Boolean,
    val watch: Watch?,
    val inventory: InventoryState,
    val phoneSteps: Boolean,
    val hasData: Boolean,
    val loading: Boolean,
    val dataError: Boolean,
    val stopped: Boolean,
    val cursors: MutableMap<Metric, Long>,
    val sleepCursors: MutableMap<Long, Long>,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StillApp(repository: StillRepository, openLegacy: (() -> Unit)?, changes: StateFlow<Int>, dataChanges: StateFlow<Int>, todayOpenRequests: StateFlow<Int>, weatherUpdates: StateFlow<Long>,
             weatherStatus: StateFlow<GenericWeatherStatus>,
             openPair: () -> Unit, refreshDeviceList: () -> Unit, openSettings: (String, DeviceShortcut?) -> Unit, openPhoneSettings: (PhoneSettingsAction) -> Unit, openData: () -> Unit,
             openAppSettings: () -> Unit, editWatchProfile: () -> Unit, openChannel: () -> Unit, openWatchAction: (String, WatchAction) -> Unit,
             openFullWorkout: (String, Long) -> Unit,
             preferences: StillUiPreferences,
             openPermissions: () -> Unit, openNotificationAccess: () -> Unit, openBreezy: () -> Unit, forgetWatch: (Watch, Boolean) -> Unit) {
    MaterialTheme(colorScheme = scheme) {
        val context = LocalContext.current
        val phoneStepRevision by PhoneSteps.changes.collectAsStateWithLifecycle()
        var layout by remember { mutableStateOf(preferences.dashboard()) }
        var showPlotGuides by remember { mutableStateOf(preferences.showPlotGuides()) }
        var acceptsWeather by remember { mutableStateOf(preferences.acceptsWeather()) }
        var fahrenheit by remember { mutableStateOf(preferences.fahrenheit()) }
        var dashboardOpen by rememberSaveable { mutableStateOf(false) }
        var notificationLayoutOpen by rememberSaveable { mutableStateOf(false) }
        var profileOpen by rememberSaveable { mutableStateOf(false) }
        var profileRevision by remember { mutableIntStateOf(0) }
        var exportWatch by remember { mutableStateOf<Watch?>(null) }
        var forgetTarget by remember { mutableStateOf<Watch?>(null) }
        var backupWarning by remember { mutableStateOf(false) }
        var deviceOpen by rememberSaveable { mutableStateOf(false) }
        var deviceSectionName by rememberSaveable { mutableStateOf<String?>(null) }
        val deviceSection = deviceSectionName?.let { DeviceSection.valueOf(it) }
        // Null anchors follow the local current day/period, including midnight and zone changes.
        var dateText by rememberSaveable { mutableStateOf<String?>(null) }
        var calendarClock by remember { mutableStateOf(ZoneId.systemDefault().let { LocalDate.now(it) to it }) }
        var periodText by rememberSaveable { mutableStateOf(ActivityPeriod.DAY.name) }
        var dateSwipe by remember { mutableIntStateOf(0) }
        // Selection is stored in private preferences, never in saved-state bundles.
        var selection by remember { mutableStateOf(preferences.selection()) }
        val selectedId = selection.id
        var firstRun by remember { mutableStateOf(preferences.firstRun()) }
        var inventory by remember(repository) { mutableStateOf(InventoryState()) }
        var deviceRevision by remember { mutableIntStateOf(0) }
        var healthRevision by remember { mutableIntStateOf(0) }
        var pendingConnection by remember { mutableStateOf<PendingConnection?>(null) }
        fun choose(next: WatchSelection) {
            selection = next
            preferences.saveSelection(next)
        }
        fun finishSetup() { firstRun = false; preferences.finishFirstRun() }
        var revision by remember { mutableIntStateOf(0) }
        var stoppedHistory by remember(repository) { mutableStateOf<Request?>(null) }
        var pullRefreshing by remember { mutableStateOf(false) }
        var detail by remember { mutableStateOf<Metric?>(null) }
        var workoutsOpen by remember { mutableStateOf(false) }
        var message by remember { mutableStateOf<String?>(null) }
        var actionRunning by remember { mutableStateOf(false) }
        var pendingSetting by remember { mutableStateOf<Pair<String,WatchPreference>?>(null) }
        val (today, zone) = calendarClock
        val profile = remember(today,revision,profileRevision) { preferences.referenceProfile(today) }
        var stepGoal by remember(revision, deviceRevision) { mutableIntStateOf(preferences.stepGoal()) }
        val guides = remember(showPlotGuides, profile, stepGoal) {
            if (showPlotGuides) PlotGuides(profile, stepGoal) else null
        }
        val day = dateText?.let(LocalDate::parse)?.coerceAtMost(today) ?: today
        val activityPeriod = ActivityPeriod.valueOf(periodText)
        val period = activityPeriod.trendPeriod ?: Period.WEEK
        val history = !deviceOpen && activityPeriod.trendPeriod != null
        val historyRange = periodRange(day, period, zone)
        val activityRange = if (history) historyRange else dayRange(day, zone)
        val activityDate = if (history) periodLabel(day, period) else day.format(dateFormat)
        val currentActivity = if (history) periodStart(day, period) == periodStart(today, period) else day == today
        val req = Request(selectedId, if (history) periodStart(day, period) else if (deviceOpen) today else day,
            period, zone, activityHistory = history, deviceOnly = deviceOpen, allowDefaultSelection = false)
        val historyStopped = history && stoppedHistory == req
        val phoneEnabled = remember(context, phoneStepRevision) { PhoneSteps.enabled(context) }
        val hasPhoneSteps = remember(context, phoneStepRevision) { PhoneSteps.hasData(context) }
        val historyCache = remember(repository, selectedId, healthRevision, revision) { linkedMapOf<Request, Snapshot>() }
        // One cursor per metric in the current watch/date/period, shared by compact and detail views.
        val cursors = remember(selectedId, deviceOpen, activityRange, zone) { mutableStateMapOf<Metric, Long>() }
        val sleepCursors = remember(selectedId, day, zone) { mutableStateMapOf<Long,Long>() }
        val flow = remember(repository) { MutableStateFlow(LoadState()) }
        val loaded by flow.collectAsStateWithLifecycle()
        val owner = LocalLifecycleOwner.current
        val scope = rememberCoroutineScope()
        DisposableEffect(owner) {
            val observer = LifecycleEventObserver { _, event -> if(event == Lifecycle.Event.ON_RESUME) { calendarClock=ZoneId.systemDefault().let { LocalDate.now(it) to it }; revision++ } }
            owner.lifecycle.addObserver(observer)
            onDispose { owner.lifecycle.removeObserver(observer) }
        }
        LaunchedEffect(Unit) {
            while (true) {
                calendarClock = ZoneId.systemDefault().let { LocalDate.now(it) to it }
                delay(30_000)
            }
        }
        // Connection/battery events refresh the lightweight inventory, not the health database.
        // Conflation during the delay bounds the refresh rate without starving a busy transfer.
        LaunchedEffect(todayOpenRequests) {
            todayOpenRequests.collect { count ->
                if (count > 0) {
                    deviceOpen = false
                    periodText = ActivityPeriod.DAY.name
                    dateText = null
                    detail = null
                    workoutsOpen = false
                    deviceSectionName = null
                    dashboardOpen = false
                    notificationLayoutOpen = false
                    profileOpen = false
                    pendingSetting = null
                    forgetTarget = null
                    exportWatch = null
                    backupWarning = false
                    message = null
                }
            }
        }
        LaunchedEffect(changes) { changes.collect { deviceRevision++; delay(350) } }
        LaunchedEffect(dataChanges) { dataChanges.collect { healthRevision++; delay(600) } }
        LaunchedEffect(weatherUpdates, deviceOpen) {
            if (deviceOpen) weatherUpdates.collectLatest { delay(250); deviceRevision++ }
        }
        LaunchedEffect(repository, deviceRevision, revision) {
            inventory = inventory.copy(loading=true, error=false)
            try {
                val watches = repository.loadWatches(selection.id)
                val next = reconcileWatchSelection(selection, watches)
                if (next != selection) choose(next)
                inventory = InventoryState(watches, loading=false)
                if (firstRun && watches.isNotEmpty()) finishSetup()
            } catch (e: CancellationException) { throw e }
              catch (_: Exception) { inventory = inventory.copy(loading=false, error=true) }
        }
        val knownWatches = inventory.watches
        val watch = knownWatches?.firstOrNull { it.id == selectedId }
        val setup = firstRun && knownWatches?.isEmpty() == true && !inventory.error
        val initialSetupPending = firstRun && knownWatches == null && !inventory.error
        val statusReady = knownWatches != null && !inventory.loading && !inventory.error
        val allowLoad = watch != null || (req.deviceOnly && knownWatches != null)
        val dataRevision = if (req.deviceOnly) deviceRevision else healthRevision
        LaunchedEffect(repository, req, revision, dataRevision, allowLoad, historyStopped) {
            if (!allowLoad) {
                flow.value = LoadState(req, loading=false)
                return@LaunchedEffect
            }
            if (historyStopped) {
                flow.value = LoadState(req, flow.value.snapshot?.takeIf { flow.value.request == req }, loading = false)
                return@LaunchedEffect
            }
            historyCache[req]?.let {
                flow.value = LoadState(req, it, loading = false)
                return@LaunchedEffect
            }
            flow.value = LoadState(req,flow.value.snapshot?.takeIf { flow.value.request == req },loading=true)
            try {
                val result = withContext(Dispatchers.IO) { repository.load(req) }
                if (history && result.selected?.id == req.deviceId && result.trends.none { it.availability == Availability.ERROR }) {
                    historyCache[req] = result
                    if (historyCache.size > 3) historyCache.remove(historyCache.keys.first())
                }
                flow.value = LoadState(req,result,false)
            } catch (e: CancellationException) { throw e }
              catch (_: Exception) { flow.value = LoadState(req,flow.value.snapshot?.takeIf { flow.value.request == req && !req.deviceOnly },loading=false,error=true) }
        }
        val snapshot = loaded.snapshot?.takeIf { loaded.request == req && it.selected?.id == watch?.id }
        // Only current-request data is displayed. The inventory survives screen and date changes.
        // Refresh timeout state only while a pending configuration is visible; reports also trigger a local event.
        val configWaiting = req.deviceOnly && snapshot?.settings.orEmpty().any { it.waiting }
        LaunchedEffect(configWaiting, selectedId) {
            if (configWaiting) while (true) { delay(2_000); deviceRevision++ }
        }
        val watchDaily = snapshot?.daily ?: Daily(req.day, dayRange(req.day, zone))
        val watchTrends = snapshot?.trends.orEmpty()
        val phoneStepsAvailable = phoneEnabled || hasPhoneSteps
        val combineSteps = phoneStepsAvailable && watch?.supportsStepWearHistory == true
        val showPhoneSteps = phoneStepsAvailable && !combineSteps
        val phoneRange = if (history) historyRange else watchDaily.range
        val offWristPeriods = snapshot?.offWristPeriods.orEmpty()
        val watchSteps = remember(history, watchDaily, watchTrends) {
            if (history) watchTrends.firstOrNull { it.metric == Metric.STEPS } else watchDaily.readings[Metric.STEPS]?.let { reading ->
                Trend(Metric.STEPS, watchDaily.range, watchDaily.series[Metric.STEPS].orEmpty(), reading.availability, reading.source)
            }
        }
        val fallbackSteps = key(req, offWristPeriods, phoneStepRevision, combineSteps, historyStopped) {
            produceState<Trend?>(null, watchSteps) {
                if (combineSteps && !req.deviceOnly && !historyStopped && watchSteps != null && offWristPeriods.isNotEmpty()) {
                    val period = activityPeriod.trendPeriod
                    val phone = PhoneSteps.fallback(context, offWristPeriods, zone, period)
                    value = withContext(Dispatchers.Default) { watchSteps.withPhoneStepFallback(phone, zone, period) }
                        .takeIf { it.source == WATCH_AND_PHONE_STEPS_SOURCE }
                }
            }
        }.value
        val combinedDaySteps = fallbackSteps.takeUnless { history }
        val phoneChart = key(phoneRange, activityPeriod, zone) {
            produceState<Trend?>(null, phoneStepRevision, today, historyStopped, req.deviceOnly, showPhoneSteps) {
                if (!showPhoneSteps || req.deviceOnly || historyStopped) return@produceState
                value = try {
                    PhoneSteps.chart(context, phoneRange, zone, today, activityPeriod.trendPeriod)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: RuntimeException) {
                    Trend(Metric.PHONE_STEPS, phoneRange, availability = Availability.ERROR)
                }
            }
        }.value
        val phoneTotal = remember(context, day, phoneStepRevision, history, showPhoneSteps) {
            if (!history && showPhoneSteps) PhoneSteps.total(context, day) else null
        }
        val daily = remember(watchDaily, phoneTotal, history, showPhoneSteps, combinedDaySteps) {
            if (history) watchDaily else {
                val phone = when {
                    !showPhoneSteps -> Reading(Availability.UNSUPPORTED)
                    phoneTotal != null -> Reading(Availability.AVAILABLE, phoneTotal.toDouble(), source = PHONE_STEP_SOURCE)
                    else -> Reading(Availability.MISSING)
                }
                val readings = watchDaily.readings + (Metric.PHONE_STEPS to phone)
                if (combinedDaySteps == null) watchDaily.copy(readings = readings)
                else watchDaily.copy(readings = readings + (Metric.STEPS to Reading(
                    Availability.AVAILABLE, combinedDaySteps.plot.sumOf { it.total },
                    combinedDaySteps.plot.lastOrNull()?.lastAt, combinedDaySteps.source,
                )))
            }
        }
        val activityCharts = remember(history, historyRange, watchTrends, daily, phoneChart, showPhoneSteps,
            fallbackSteps, combinedDaySteps) {
            if (history) {
                val trends = watchTrends.map { chart ->
                    if (chart.metric == Metric.STEPS) fallbackSteps ?: chart else chart
                }
                if (showPhoneSteps) trends + (phoneChart ?: Trend(Metric.PHONE_STEPS, historyRange)) else trends
            } else daily.readings.map { (metric, reading) ->
                if (metric == Metric.STEPS && combinedDaySteps != null) return@map combinedDaySteps
                if (metric == Metric.PHONE_STEPS && reading.availability == Availability.AVAILABLE && phoneChart != null) {
                    return@map phoneChart
                }
                val points = if (metric == Metric.HEART) daily.heart else daily.series[metric].orEmpty()
                Trend(metric, daily.range, points, reading.availability, reading.source)
            }
        }
        val loading = allowLoad && !historyStopped && (loaded.request != req || loaded.loading)
        val dataError = !historyStopped && loaded.request == req && loaded.error
        val refreshing = loading || (inventory.loading && knownWatches == null)
        LaunchedEffect(refreshing) { if (!refreshing) pullRefreshing = false }
        fun refreshLocal(fromPull: Boolean = false) {
            if (refreshing) return
            pullRefreshing = fromPull
            stoppedHistory = null
            refreshDeviceList()
            revision++
        }
        val deviceSnapshot = knownWatches?.let { watches ->
            (snapshot ?: Snapshot(daily = daily)).copy(watches=watches, selected=watch)
        }
        LaunchedEffect(watch, pendingConnection, statusReady) {
            if (statusReady) pendingConnection?.let { pending ->
                when (pending.outcome(watch)) {
                    ConnectionObservation.WAITING -> Unit
                    ConnectionObservation.OBSERVED -> pendingConnection = null
                    ConnectionObservation.INTERRUPTED -> {
                        pendingConnection = null
                        if (selection.id == pending.watchId || watch == null) message = "Request interrupted. Check the watch before retrying."
                    }
                }
            }
        }
        LaunchedEffect(pendingConnection) {
            val pending = pendingConnection ?: return@LaunchedEffect
            // Some watch fetches report progress only after the backend has finished.
            delay(if (pending.action == ConnectionRequest.SYNC) 90_000 else 15_000)
            if (pendingConnection == pending) {
                pendingConnection = null
                deviceRevision++
                if (selection.id == pending.watchId) message = "No status change was reported yet. Check the watch before retrying."
            }
        }
        val connectionPending = pendingConnection?.takeIf { it.watchId == watch?.id }
        fun connectionCommand(kind: ConnectionRequest, action: suspend (String) -> RequestResult) {
            val target = watch ?: return
            if (!statusReady || actionRunning || pendingConnection != null) return
            actionRunning = true
            scope.launch {
                try {
                    val result = action(target.id)
                    if (result.accepted) pendingConnection = PendingConnection(target.id,kind,target.lastFetchEnd)
                    else message = result.message
                    deviceRevision++
                } catch (e: CancellationException) { throw e }
                  catch (_: Exception) { message = "Request could not be sent. Check the original device controls." }
                finally { actionRunning = false }
            }
        }
        fun command(action: suspend (String) -> String) {
            val id = watch?.id ?: return
            if (!statusReady || actionRunning || pendingConnection != null) return
            actionRunning = true
            scope.launch {
                try {
                    message = action(id)
                    revision++
                } catch (e: CancellationException) { throw e }
                  catch (_: Exception) { message = "Request could not be sent. Check the original device controls." }
                finally { actionRunning = false }
            }
        }
        fun backFromDevice() {
            pendingSetting = null
            if (deviceSection != null) deviceSectionName = null else deviceOpen = false
        }
        BackHandler(deviceOpen && !setup) { backFromDevice() }
        fun openDevice() {
            deviceOpen = true
            deviceSectionName = null
        }
        fun shiftDate(delta: Long) {
            if (delta > 0 && currentActivity) return
            stoppedHistory = null
            val date = if (history) historyDate(shiftPeriod(day, period, delta), period, today)
                else day.plusDays(delta).takeIf { it < today }
            dateText = date?.toString()
        }
        val syncOnRefresh = (!deviceOpen || deviceSection == null) && watch?.canSync == true
        fun refreshVisible(fromPull: Boolean = false) {
            if (syncOnRefresh) connectionCommand(ConnectionRequest.SYNC, repository::sync)
            // Finish the local refresh independently of the watch transfer.
            refreshLocal(fromPull)
        }
        Scaffold(containerColor = Forest, topBar = {
            StillToolbar(
                showActions = !setup && !initialSetupPending,
                showWatchStatus = !deviceOpen && !setup && !initialSetupPending,
                watch = watch,
                inventory = inventory,
                pending = connectionPending?.action,
                refreshing = refreshing,
                stop = if (history && loading) ({ stoppedHistory = req }) else null,
                refresh = { refreshVisible() },
                refreshLabel = if (syncOnRefresh) "Sync watch" else "Refresh local data",
                refreshEnabled = if (syncOnRefresh) statusReady && !actionRunning && pendingConnection == null else !refreshing,
                customize = { dashboardOpen = true },
                openDevice = ::openDevice,
                back = if (deviceOpen) ::backFromDevice else null,
                backLabel = if (deviceSection == null) "Back to Activity" else "Back to Device settings",
            )
        }) { inset ->
            key(deviceOpen, deviceSectionName, selectedId) {
                val body = Modifier.fillMaxSize().padding(inset)
                if (initialSetupPending || setup || deviceOpen) {
                    PullToRefreshBox(
                        isRefreshing = pullRefreshing && refreshing, modifier = body,
                        onRefresh = { if (deviceOpen) refreshVisible(fromPull = true) },
                    ) {
                        Column(
                            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            when {
                                initialSetupPending -> Notice("Loading watch…")
                                setup -> SetupPanel(openPair, { backupWarning = true }, { finishSetup(); deviceOpen = false })
                                else -> {
                                    ReadErrors(inventory.error, dataError, snapshot != null) { refreshLocal() }
                                    val notificationAccess = remember(context, revision) { GBPermission.NOTIFICATION_ACCESS.isGranted(context) }
                                    Device(deviceSnapshot,selectedId,deviceSection,{deviceSectionName=it.name},loading,statusReady,inventory.error,connectionPending?.action,zone,
                                        {choose(WatchSelection(it)); detail=null; pendingSetting=null; deviceSectionName=null},
                                        {connectionCommand(ConnectionRequest.RECONNECT,repository::reconnect)},openLegacy,actionRunning||pendingConnection!=null,openPair,openSettings,openPhoneSettings,
                                        {backupWarning=true},openAppSettings,{profileOpen=true},openChannel,openWatchAction,{dashboardOpen=true},openPermissions,openNotificationAccess,
                                        notificationAccess,
                                        {exportWatch=it},{connectionCommand(ConnectionRequest.DISCONNECT,repository::disconnect)},{forgetTarget=it},acceptsWeather,{acceptsWeather=it;preferences.saveAcceptsWeather(it)},
                                        fahrenheit,{fahrenheit=it;preferences.saveFahrenheit(it)},weatherStatus,openBreezy,{command(repository::sendCachedWeather)},
                                        { notificationLayoutOpen = true }) { item -> watch?.id?.let { pendingSetting=it to item } }
                                }
                            }
                        }
                    }
                } else {
                    Column(body) {
                        Column(Modifier.fillMaxWidth().padding(start = 16.dp, top = 8.dp, end = 16.dp)) {
                            StillChoices("Activity period", ActivityPeriod.entries, activityPeriod, { it.label }) { next ->
                                if (next != activityPeriod) stoppedHistory = null
                                periodText = next.name
                            }
                            DateNavigator(activityDate, activityPeriod.label.lowercase(), currentActivity, if (history) "Current" else "Today",
                                previous = { shiftDate(-1) }, next = { shiftDate(1) },
                                goCurrent = { stoppedHistory = null; dateText = null })
                        }
                        HorizontalDivider(color = Line)
                        PullToRefreshBox(
                            isRefreshing = pullRefreshing && refreshing,
                            onRefresh = { refreshVisible(fromPull = true) },
                            modifier = Modifier.fillMaxWidth().weight(1f),
                        ) {
                            val page = ActivityPage(activityRange, dateSwipe, activityCharts, daily.takeUnless { history },
                                daily.sleepOnlyRespiration, watch, inventory, showPhoneSteps, snapshot != null, loading, dataError,
                                historyStopped, cursors, sleepCursors)
                            AnimatedContent(
                                targetState = page,
                                modifier = Modifier.fillMaxSize().clipToBounds().swipePeriod { delta ->
                                    if (delta < 0 || !currentActivity) {
                                        dateSwipe++
                                        shiftDate(delta)
                                    }
                                },
                                transitionSpec = {
                                    if (initialState.swipe == targetState.swipe) EnterTransition.None togetherWith ExitTransition.None
                                    else {
                                        val direction = if (targetState.range.from > initialState.range.from)
                                            AnimatedContentTransitionScope.SlideDirection.Left else AnimatedContentTransitionScope.SlideDirection.Right
                                        slideIntoContainer(direction, tween(180)) togetherWith slideOutOfContainer(direction, tween(180))
                                    }
                                },
                                contentKey = { it.range },
                                label = "Activity date",
                            ) { shown ->
                                LazyColumn(
                                    Modifier.fillMaxSize(),
                                    contentPadding = PaddingValues(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 20.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    if (shown.inventory.error || shown.dataError) item("errors") {
                                        ReadErrors(shown.inventory.error, shown.dataError, shown.hasData) { refreshLocal() }
                                    }
                                    if (shown.stopped) item("stopped") { Notice("Loading stopped. Use Refresh to try again.") }
                                    if (shown.watch == null && !shown.phoneSteps) item("watch") {
                                        val watches = shown.inventory.watches
                                        when {
                                            shown.inventory.error -> Notice("Watch status unavailable.")
                                            watches == null || shown.inventory.loading -> Notice("Loading watch…")
                                            else -> Panel(Modifier.fillMaxWidth()) {
                                                Text(if (watches.isEmpty()) "No watch paired" else "Choose a watch", style = MaterialTheme.typography.titleMedium)
                                                Button(onClick = ::openDevice, modifier = Modifier.fillMaxWidth()) { Text("Open Device settings") }
                                            }
                                        }
                                    } else if (shown.loading && !shown.hasData) {
                                        item("loading") { Notice("Reading local data…") }
                                    } else {
                                        activityCards(
                                            shown.charts, shown.day, zone, today, layout, shown.cursors, shown.sleepCursors,
                                            shown.sleepOnlyRespiration, shown.loading, guides,
                                            shown.watch?.let { { if (shown.range == activityRange) workoutsOpen = true } },
                                        ) { if (shown.range == activityRange) detail = it }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        if (profileOpen) {
            key(revision,profileRevision) {
                ProfileReviewDialog(preferences,today,profile,editWatchProfile, { profileOpen=false }) { profileRevision++ }
            }
        }
        if (dashboardOpen) {
            val supported = supportedHealthMetrics(notificationDevice(selection), showPhoneSteps)
            val recorded = activityCharts.filter { it.availability == Availability.AVAILABLE }.map { it.metric }
            DashboardDialog(layout, supported + recorded, { next ->
                layout = next
                preferences.saveDashboard(next)
            }, { dashboardOpen = false }, daily.sleepOnlyRespiration, showPlotGuides, { show ->
                showPlotGuides = show
                preferences.saveShowPlotGuides(show)
            }, stepGoal, { goal ->
                preferences.saveStepGoal(goal)
                stepGoal = goal
                refreshDeviceList()
            })
        }
        if (notificationLayoutOpen) {
            val device = notificationDevice(selection)
            DailyNotificationDialog(preferences, device?.address, watch?.name, notificationMetrics(device, phoneStepsAvailable)) {
                notificationLayoutOpen = false
            }
        }
        if (backupWarning) BackupWarningDialog({ backupWarning = false; openData() }, { backupWarning = false })
        forgetTarget?.let { target -> ForgetWatchDialog(target, { forgetTarget = null }) { deleteFiles ->
            forgetTarget = null
            // The inventory removes the saved identifier only after the backend confirms removal.
            forgetWatch(target, deleteFiles)
            revision++
        } }
        HealthExportFlow(repository, exportWatch, zone, day) { exportWatch = null }
        pendingSetting?.let { (id, item) ->
            // The original device identity is captured when the dialog is opened.
            AlertDialog(onDismissRequest={pendingSetting=null},title={Text(item.setting.title)},text={Column(verticalArrangement=Arrangement.spacedBy(4.dp)){
                Text("${if (item.reported) "Last reported" else "Saved on phone"}: ${item.displayValue}",color=Secondary,style=MaterialTheme.typography.bodySmall)
                item.options.forEach { option ->
                    Row(Modifier.fillMaxWidth().heightIn(min=48.dp).clickable(enabled=!actionRunning&&item.permits(option.value)) {
                        pendingSetting=null
                        if(!actionRunning) {
                            actionRunning=true
                            scope.launch {
                                try {
                                    val result = repository.changeSetting(id,item.setting,item.cached,option.value)
                                    if (!result.accepted) message = result.message
                                    deviceRevision++
                                }
                                catch(e:CancellationException){throw e}
                                catch(_:Exception){message="Could not submit configuration. Check the watch before retrying.";revision++}
                                finally {actionRunning=false}
                            }
                        }
                    },verticalAlignment=Alignment.CenterVertically){
                        RadioButton(selected=option.value==item.cached,onClick=null,enabled=item.editable)
                        Text(option.label,Modifier.padding(start=10.dp))
                    }
                }
            }},confirmButton={TextButton(onClick={pendingSetting=null}){Text("Cancel")}})
        }
        LaunchedEffect(selectedId) { detail = null; workoutsOpen=false; pendingSetting = null; forgetTarget = null }
        if (workoutsOpen && watch != null && !setup && !deviceOpen) {
            WorkoutBrowser(repository, watch.id, activityRange, activityDate, zone, openFullWorkout) { workoutsOpen = false }
        }
        detail?.takeIf { !setup && !deviceOpen }?.let { metric ->
            activityCharts.firstOrNull { it.metric == metric }?.let { chart ->
                val selectedDay = daily.takeUnless { history }
                val overnightVitals: (@Composable () -> Unit)? = if (
                    metric == Metric.SLEEP && watch != null && selectedDay != null &&
                    (selectedDay.sleep?.asleepMillis ?: 0L) >= VITALS_MIN_SLEEP_MS
                ) {
                    { OvernightVitalsPanel(repository, watch.id, selectedDay.day, zone, healthRevision) }
                } else null
                MetricDetail(chart, selectedDay, zone, activityDate, today, loading,
                    daily.sleepOnlyRespiration, cursors, sleepCursors, guides, overnightVitals) { detail = null }
            }
        }
        message?.let { msg -> AlertDialog(onDismissRequest={message=null},title={Text("Device request")},text={Text(msg)},confirmButton={TextButton(onClick={message=null}){Text("OK")}}) }
    }
}

@Composable
private fun ReadErrors(inventoryError: Boolean, dataError: Boolean, hasData: Boolean, retry: () -> Unit) {
    if (inventoryError) Notice("Watch status could not be read.")
    if (dataError) Notice(if (hasData) "Refresh failed. Showing previously read values." else "Local data could not be read.")
    if (inventoryError || dataError) TextButton(onClick = retry) { Text("Retry") }
}

@Composable
private fun StillToolbar(
    showActions: Boolean,
    showWatchStatus: Boolean,
    watch: Watch?,
    inventory: InventoryState,
    pending: ConnectionRequest?,
    refreshing: Boolean,
    stop: (() -> Unit)?,
    refresh: () -> Unit,
    refreshLabel: String,
    refreshEnabled: Boolean,
    customize: () -> Unit,
    openDevice: () -> Unit,
    back: (() -> Unit)?,
    backLabel: String,
) {
    Column(Modifier.fillMaxWidth().background(Forest).statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(start = if (back == null) 16.dp else 0.dp, end = 4.dp).heightIn(min = 52.dp),
            verticalAlignment = Alignment.CenterVertically) {
            if (back != null) IconButton(onClick = back) { Icon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, backLabel) }
            Text("still.", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
            Box(Modifier.weight(1f).padding(horizontal = 8.dp), contentAlignment = Alignment.CenterEnd) {
                if (showWatchStatus) {
                    val status = when {
                        inventory.error -> "Status unavailable"
                        watch != null -> listOfNotNull(
                            pending?.label ?: watch.busyTask?.takeIf { watch.busy && it.isNotBlank() } ?: watch.connection.label,
                            watch.battery?.let { "$it%" },
                        ).joinToString(" · ")
                        inventory.watches == null -> "Loading watch…"
                        inventory.watches.isEmpty() -> "No watch"
                        else -> "Choose watch"
                    }
                    Text(status, style = MaterialTheme.typography.labelMedium, maxLines = 1,
                        overflow = TextOverflow.Ellipsis, color = if (!inventory.error && watch?.connection == Connection.CONNECTED) Sage else Secondary)
                }
            }
            if (showActions) {
                if (stop != null) TextButton(onClick = stop) { Text("Stop") }
                else IconButton(onClick = refresh, enabled = refreshEnabled) { Icon(Icons.Outlined.Refresh, refreshLabel) }
                if (back == null) {
                    var menuOpen by remember { mutableStateOf(false) }
                    Box {
                        IconButton(onClick = { menuOpen = true }) { Icon(Icons.Outlined.Settings, "Settings") }
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            DropdownMenuItem(text = { Text("View settings") }, onClick = { menuOpen = false; customize() })
                            DropdownMenuItem(text = { Text("Device & app settings") }, onClick = { menuOpen = false; openDevice() })
                        }
                    }
                }
            }
        }
        Box(Modifier.fillMaxWidth().height(4.dp)) {
            if (refreshing) LinearProgressIndicator(Modifier.fillMaxSize(), color = Gold, trackColor = Line)
        }
    }
}
@Composable private fun SetupPanel(pair: () -> Unit, restore: () -> Unit, browse: () -> Unit) {
    Heading("Set up your watch.")
    Panel(Modifier.fillMaxWidth()) {
        WatchGlyph(Sage)
        Text("Pair your watch",style=MaterialTheme.typography.titleLarge)
        Text("For Amazfit Active 2, initial setup in Zepp and a Bluetooth authentication key may be required.",color=Secondary,style=MaterialTheme.typography.bodyMedium)
        Button(onClick=pair,modifier=Modifier.fillMaxWidth()) { Text("Pair a watch") }
        OutlinedButton(onClick=restore,modifier=Modifier.fillMaxWidth()) { Text("Restore a backup") }
    }
    TextButton(onClick=browse,modifier=Modifier.fillMaxWidth()) { Text("Browse app") }
}
@Composable private fun WatchGlyph(color: Color = TextGreen){ Canvas(Modifier.size(24.dp)) { val c=color; val w=size.width; val h=size.height; drawRoundRect(c,Offset(w*.23f,h*.24f),Size(w*.54f,h*.52f),androidx.compose.ui.geometry.CornerRadius(w*.15f),style=Stroke(1.7.dp.toPx())); drawLine(c,Offset(w*.40f,0f),Offset(w*.40f,h*.24f),1.7.dp.toPx()); drawLine(c,Offset(w*.60f,0f),Offset(w*.60f,h*.24f),1.7.dp.toPx()); drawLine(c,Offset(w*.40f,h*.76f),Offset(w*.40f,h),1.7.dp.toPx()); drawLine(c,Offset(w*.60f,h*.76f),Offset(w*.60f,h),1.7.dp.toPx()) } }
@Composable private fun Heading(title:String) = Text(title,style=MaterialTheme.typography.headlineLarge,color=TextGreen,fontWeight=FontWeight.Medium)
private fun chartTitle(chart: Trend, sleepOnlyRespiration: Boolean) =
    if (chart.source == WATCH_AND_PHONE_STEPS_SOURCE) "Steps" else metricTitle(chart.metric, sleepOnlyRespiration)
@Composable internal fun Notice(text:String) { Surface(color=SurfaceGreen,shape=RoundedCornerShape(12.dp)){Text(text,Modifier.fillMaxWidth().padding(12.dp),color=Secondary,style=MaterialTheme.typography.bodySmall)} }
@Composable internal fun Panel(modifier:Modifier=Modifier, onClick:(()->Unit)?=null, content:@Composable ColumnScope.()->Unit){
    val shape=RoundedCornerShape(16.dp)
    val m=modifier.then(if(onClick!=null) Modifier.clickable(onClick=onClick) else Modifier)
    Surface(modifier=m,shape=shape,color=SurfaceGreen,contentColor=TextGreen){Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp),content=content)}
}
@Composable
private fun DateNavigator(label: String, unit: String, current: Boolean, currentLabel: String,
                          previous: () -> Unit, next: () -> Unit, goCurrent: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = previous) { Icon(Icons.Outlined.KeyboardArrowLeft, "Previous $unit", tint = Secondary) }
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = TextGreen,
            maxLines = 2, overflow = TextOverflow.Ellipsis)
        IconButton(onClick = next, enabled = !current) {
            Icon(Icons.Outlined.KeyboardArrowRight, "Next $unit", tint = if (current) Line else Secondary)
        }
        if (!current) TextButton(onClick = goCurrent) { Text(currentLabel) }
    }
}
private fun readingCaption(metric:Metric,r:Reading?,zone:ZoneId,loading:Boolean):String {
    if(loading && r==null) return "Reading local data…"
    if (metric == Metric.PHONE_STEPS && r?.availability == Availability.AVAILABLE) return "Day total"
    val at=r?.at
    if(r?.availability!=Availability.AVAILABLE || at==null) return r?.availability?.label ?: Availability.UNVERIFIED.label
    return when(metric){
        Metric.STEPS -> "Day total · through ${selectedTime(at,zone)}"
        Metric.SLEEP -> "Last session ended ${selectedTime(at,zone)}"
        else -> "Recorded ${selectedTime(at,zone)}"
    }
}
@Composable
private fun ActivityCardContent(
    chart: Trend, daily: Daily?, zone: ZoneId, today: LocalDate, loading: Boolean,
    cursors: MutableMap<Metric, Long>, sleepCursors: MutableMap<Long, Long>, guides: PlotGuides?,
    showSleepStages: Boolean, expanded: Boolean = false,
    title: String? = null, onDetails: (() -> Unit)? = null,
) {
    InteractiveTimeline(
        chart, zone, cursors, calendar = daily == null, loading = loading, expanded = expanded,
        today = today, dayReading = daily?.readings?.get(chart.metric), guides = guides, title = title, onDetails = onDetails,
    )
    if (showSleepStages && chart.metric == Metric.SLEEP && daily?.sleep != null) {
        HorizontalDivider(color = Line)
        SleepDayContent(daily, zone, sleepCursors, expanded)
    }
}

private fun metricValueWithUnit(metric:Metric,value:Double):String = formatValue(metric,value) +
    if(metric==Metric.SLEEP || metric.unit.isBlank()) "" else " ${metric.unit}"

@Composable
private fun OvernightVitalsPanel(repository: StillRepository, deviceId: String, day: LocalDate, zone: ZoneId, revision: Int) {
    key(repository, deviceId, day, zone) {
        var retry by remember { mutableIntStateOf(0) }
        val result by produceState<VitalsSummary?>(null, revision, retry) {
            value = try {
                repository.loadVitals(deviceId, day, zone)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                VitalsSummary(day, null, status = Availability.ERROR)
            }
        }
        val summary = result
        // The sleep timeline already shows today's duration. Include it here when there is a comparison.
        val metrics = summary?.values.orEmpty().filter { it.metric != Metric.SLEEP || it.priorNights > 0 }
        if (summary != null && (metrics.isNotEmpty() || summary.status == Availability.ERROR)) {
            Panel(Modifier.fillMaxWidth()) {
                Text("Overnight vitals", style = MaterialTheme.typography.titleMedium)
                if (summary.status == Availability.ERROR) {
                    Text("Could not read overnight measurements.", color = Secondary, style = MaterialTheme.typography.bodySmall)
                    TextButton(onClick = { retry++ }) { Text("Retry") }
                    return@Panel
                }
                var expandedMetric by rememberSaveable { mutableStateOf<String?>(null) }
                val cursors = remember { mutableStateMapOf<Metric, Long>() }
                metrics.forEachIndexed { index, vital -> key(vital.metric) {
                    if (index > 0) HorizontalDivider(color = Line)
                    val hasHistory = vital.priorNights > 0
                    val expanded = hasHistory && expandedMetric == vital.metric.name
                    OvernightVitalRow(vital, expanded) {
                        cursors.remove(vital.metric)
                        expandedMetric = if (expanded) null else vital.metric.name
                    }
                    if (expanded) {
                        val range = Range(dayRange(day.minusDays(VITALS_BASELINE_DAYS), zone).from, dayRange(day, zone).until)
                        val points = remember(summary, vital.metric, zone) { vitalHistory(summary, vital.metric, zone) }
                        InteractiveTimeline(Trend(vital.metric, range, points, Availability.AVAILABLE), zone, cursors,
                            calendar = true, referenceBand = vital.typical)
                        if (vital.metric == Metric.WRIST_TEMPERATURE && vital.typical != null) {
                            Text("%+.1f °C from usual median".format(vital.current.value - vital.typical.median),
                                color = Secondary, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                } }
                ReferenceMethod("Sensor values are medians of readings taken while asleep. Each usual range shows the middle 80% of your values from the previous $VITALS_BASELINE_DAYS days and needs at least $VITALS_MIN_NIGHTS recorded nights.")
            }
        }
    }
}

@Composable
private fun OvernightVitalRow(vital: Vital, expanded: Boolean, toggle: () -> Unit) {
    val metric = vital.metric
    val typical = vital.typical
    val outside = typical != null && vital.current.value !in typical.low..typical.high
    val reference = if (typical != null) {
        val low = formatValue(metric, typical.low)
        val high = metricValueWithUnit(metric, typical.high)
        if (low == formatValue(metric, typical.high)) "Usual $high" else "Usual $low–$high"
    } else if (vital.priorNights > 0) "${vital.priorNights}/$VITALS_MIN_NIGHTS nights for usual range" else null
    val caption = listOfNotNull(
        typical?.takeIf { outside }?.relation(vital.current.value),
        reference,
        "1 reading".takeIf { vital.current.samples == 1 },
    ).joinToString(" · ")
    val trend = if (vital.priorNights > 0) {
        Modifier.clickable(role = Role.Button, onClickLabel = if (expanded) "Hide trend" else "Show trend", onClick = toggle)
            .semantics { stateDescription = if (expanded) "Expanded" else "Collapsed" }
    } else Modifier
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).then(trend).padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(vitalTitle(metric), style = MaterialTheme.typography.bodyMedium)
            if (caption.isNotEmpty()) {
                Text(caption, color = if (outside) Gold else Secondary, style = MaterialTheme.typography.bodySmall)
            }
        }
        Text(metricValueWithUnit(metric, vital.current.value), textAlign = TextAlign.End, style = MaterialTheme.typography.titleMedium)
        if (vital.priorNights > 0) {
            Icon(if (expanded) Icons.Outlined.KeyboardArrowUp else Icons.Outlined.KeyboardArrowDown, null, tint = Sage)
        }
    }
}

private fun selectedTime(at: Long, zone: ZoneId, seconds: Boolean = false): String {
    val dateTime = Instant.ofEpochMilli(at).atZone(zone)
    val repeated = zone.rules.getValidOffsets(dateTime.toLocalDateTime()).size > 1
    if (!seconds && !repeated) return time(at, zone)
    val clock = if (seconds) "HH:mm:ss" else "HH:mm"
    return dateTime.format(DateTimeFormatter.ofPattern(if (repeated) "$clock xxx" else clock))
}
internal fun sleepTime(at:Long,zone:ZoneId) = Instant.ofEpochMilli(at).atZone(zone).format(DateTimeFormatter.ofPattern("d MMM HH:mm")) + if(zone.rules.getValidOffsets(Instant.ofEpochMilli(at).atZone(zone).toLocalDateTime()).size>1) " ${Instant.ofEpochMilli(at).atZone(zone).offset}" else ""
@Composable
private fun InteractiveTimeline(
    chart: Trend, zone: ZoneId, cursors: MutableMap<Metric, Long>, calendar: Boolean = false,
    loading: Boolean = false, expanded: Boolean = false, today: LocalDate? = null,
    referenceBand: TypicalRange? = null, dayReading: Reading? = null, guides: PlotGuides? = null,
    title: String? = null, onDetails: (() -> Unit)? = null,
) {
    val (metric, range, points) = chart
    val steps = metric.isSteps
    val daySteps = steps && !calendar
    val calendarSlots = !steps && calendar && chart.plot.isEmpty()
    val bars = steps || calendar && (metric == Metric.SLEEP || metric == Metric.INTENSITY)
    val base = remember(points, chart.plot, range, zone, calendarSlots, steps, calendar) {
        if (chart.plot.isNotEmpty()) chart.plot else {
            val samples = timelinePoints(points, range)
            when {
                calendarSlots || steps && calendar -> plotBuckets(samples, zone, PLOT_DAY_MS)
                steps -> plotBuckets(samples, zone, STEP_MINUTE_MS)
                else -> samples.map(Point::asPlotBucket)
            }
        }
    }
    val fit = remember(base, range, bars, calendarSlots) { recordedPlotRange(base, range, bars || calendarSlots) }
    val fullAxis = remember(range, calendarSlots, zone) { TimelineAxis(range, zone.takeIf { calendarSlots }) }
    var zoom by remember(fullAxis) { mutableStateOf(PlotWindow()) }
    val viewport = remember(fullAxis, zoom) { fullAxis.crop(zoom) }
    val axis = remember(viewport, fullAxis) { TimelineAxis(viewport, fullAxis.calendarZone) }
    var columns by remember { mutableIntStateOf(200) }
    val duration = viewport.until - viewport.from
    val stepInterval = remember(base, viewport, columns, steps, calendar) {
        when {
            !steps -> null
            calendar && duration > 3 * PLOT_DAY_MS -> PLOT_DAY_MS
            daySteps && base.singleOrNull()?.range == range -> PLOT_DAY_MS
            else -> {
                val minimum = stepResolution(visiblePlotBuckets(base, viewport))
                    .coerceAtMost(if (daySteps) STEP_HOUR_MS else PLOT_DAY_MS)
                stepPlotInterval(maxOf(minimum, duration / (columns / 6).coerceAtLeast(1)))
            }
        }
    }
    val stepDays = if (steps && calendar && stepInterval != PLOT_DAY_MS) localDaysCovering(viewport, zone) else range
    val buckets = remember(base, points, zone, stepInterval, stepDays, calendar, chart.source) {
        when {
            stepInterval == null -> base
            calendar && stepInterval == PLOT_DAY_MS && chart.source != WATCH_AND_PHONE_STEPS_SOURCE ->
                plotBuckets(points, zone, PLOT_DAY_MS)
            else -> stepPlotBuckets(visiblePlotBuckets(base, stepDays), zone, stepInterval)
        }
    }
    val visible = remember(buckets, viewport) { visiblePlotBuckets(buckets, viewport) }
    val gapMs = remember(metric, buckets) { plotConnectionGap(metric, buckets) }
    val elapsed = if (daySteps) rangeThrough(range, System.currentTimeMillis()) else range
    val cumulative = remember(daySteps, buckets, stepInterval, elapsed) {
        if (daySteps && stepInterval != PLOT_DAY_MS) stepRunningTotal(buckets, elapsed) else emptyList()
    }
    val target = cursors[metric]?.takeIf { it in viewport }
    fun setTarget(at: Long?) {
        if (at == null) cursors.remove(metric) else cursors[metric] = at
    }
    fun resetZoom() {
        zoom = PlotWindow()
        setTarget(null)
    }

    val selected = if (target == null) visible.lastOrNull() else selectPlotBucket(visible, target, snap = !bars && !calendarSlots, gapMs = gapMs)
    val at = selected?.let { if (bars) it.range.from else it.center } ?: target
    val useDayReading = dayReading != null && target == null && (daySteps || viewport == range)
    val value = if (useDayReading) dayReading?.value else selected?.let { if (bars) it.total else it.mean }
    val stamp = at?.let { Instant.ofEpochMilli(it).atZone(zone) }
    val date = stamp?.toLocalDate()
    val dateLabel = stamp?.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)).orEmpty()
    val caption = when {
        useDayReading -> readingCaption(metric, dayReading, zone, loading)
        at == null -> when {
            loading -> "Reading local data…"
            chart.availability != Availability.AVAILABLE -> chart.availability.label
            else -> "No readings in view"
        }
        calendar && today != null && date != null && date > today -> "$dateLabel · Future date"
        selected == null -> (if (calendarSlots || calendar && stepInterval == PLOT_DAY_MS) dateLabel else selectedTime(at, zone)) + " · No reading"
        calendarSlots || calendar && stepInterval == PLOT_DAY_MS -> dateLabel + if (date == today) " · Today" else ""
        steps && stepInterval == PLOT_DAY_MS -> "Day total"
        steps -> {
            val times = "${selectedTime(selected.range.from, zone)} – ${selectedTime(selected.range.until, zone)}"
            if (calendar) "$dateLabel · $times" else times
        }
        else -> {
            val timeLabel = selectedTime(at, zone, seconds = duration <= STEP_HOUR_MS && at % STEP_MINUTE_MS != 0L)
            val label = if (calendar) "$dateLabel · $timeLabel" else timeLabel
            label + if (selected.count > 1) " · Avg." else ""
        }
    } + if (!useDayReading && selected != null && selected.fallbackSteps > 0) {
        " · ${formatValue(Metric.STEPS, selected.fallbackSteps)} from phone"
    } else ""

    TimelineReading(title, value?.let { formatValue(metric, it) }, metric.unit.takeIf { metric != Metric.SLEEP && !steps }, caption) {
        if (onDetails != null) TextButton(onClick = onDetails) { Text("Details") }
        when {
            viewport != range -> TextButton(onClick = ::resetZoom) { Text("Reset zoom") }
            target != null -> TextButton(onClick = { setTarget(null) }) { Text(if (daySteps) "Day total" else "Latest") }
            expanded && fit != range -> TextButton(onClick = { zoom = fullAxis.window(fit) }) { Text("Fit data") }
        }
    }
    if (base.isEmpty()) return
    if (expanded && stepInterval != null) {
        val label = when {
            stepInterval == PLOT_DAY_MS -> "Steps per day"
            visible.any { it.range.until - it.range.from > stepInterval } -> "Steps per recorded interval"
            stepInterval == STEP_MINUTE_MS -> "Steps per minute"
            stepInterval == STEP_HOUR_MS -> "Steps per hour"
            stepInterval % STEP_HOUR_MS == 0L -> "Steps per ${stepInterval / STEP_HOUR_MS} h"
            else -> "Steps per ${stepInterval / STEP_MINUTE_MS} min"
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            if (cumulative.isNotEmpty()) {
                val timedOnly = metric == Metric.PHONE_STEPS && (dayReading?.value ?: 0.0) > cumulative.last().value
                Text(if (timedOnly) "Timed running total" else "Running total", color = Gold, style = MaterialTheme.typography.labelSmall)
            }
            Text(label, color = Secondary, style = MaterialTheme.typography.labelSmall)
        }
    }

    val lastDay = Instant.ofEpochMilli(range.until - 1).atZone(zone).toLocalDate()
    val showDailyGuide = if (steps) daySteps || stepInterval == PLOT_DAY_MS else calendar
    val guide = guides?.forMetric(metric, minOf(lastDay, today ?: lastDay), showDailyGuide)
    val bandLow = guide?.low?.takeIf { cumulative.isEmpty() } ?: referenceBand?.low
    val bandHigh = guide?.high?.takeIf { cumulative.isEmpty() } ?: referenceBand?.high
    val cumulativeTicks = remember(cumulative, guide) {
        cumulative.lastOrNull()?.let { plotTicks(0.0, maxOf(it.value, guide?.low ?: 0.0), wholeNumbers = true) }.orEmpty()
    }
    val scaleBuckets = if (steps) visible.ifEmpty { buckets } else buckets
    val ticks = remember(scaleBuckets, metric, bars, bandLow, bandHigh) {
        val low = minOf(scaleBuckets.minOfOrNull { if (bars) it.total else it.mean } ?: 0.0, bandLow ?: Double.POSITIVE_INFINITY)
        val high = maxOf(scaleBuckets.maxOfOrNull { if (bars) it.total else it.mean } ?: 0.0, bandHigh ?: Double.NEGATIVE_INFINITY)
        val minimumPadding = when (metric) {
            Metric.HRV, Metric.RESPIRATION, Metric.WRIST_TEMPERATURE, Metric.VO2 -> .1
            else -> 1.0
        }
        val pad = ((high - low) * .10).coerceAtLeast(minimumPadding)
        val boundedScore = metric == Metric.STRESS || metric == Metric.SLEEP_SCORE
        plotTicks(if (bars || boundedScore) 0.0 else low - pad, if (boundedScore) 100.0 else high + pad,
            wholeNumbers = bars || boundedScore || metric == Metric.HEART || metric == Metric.OXYGEN,
            nonNegative = metric != Metric.TEMPERATURE)
    }
    val density = LocalDensity.current
    val marks = remember(buckets, axis, columns, bars, gapMs) {
        if (bars) emptyList()
        else plotMarks(visiblePlotBuckets(buckets, viewport, includeNeighbors = true), axis, columns, gapMs)
    }
    fun move(delta: Int): Boolean {
        val current = selected?.center ?: target ?: viewport.from
        val next = if (delta < 0) visible.lastOrNull { it.center < current } else visible.firstOrNull { it.center > current }
        if (next == null) return false
        setTarget(next.center.coerceIn(viewport.from, viewport.until - 1))
        return true
    }
    PlotWithAxis(ticks, if (expanded) 170.dp else 112.dp,
        labels = { PlotTimeLabels(axis, calendar, range, zone, showSeconds = !bars) }, leadingTicks = cumulativeTicks) { modifier, inset ->
        Canvas(modifier.onSizeChanged {
            columns = (with(density) { it.width.toDp().value } / 1.5f).toInt().coerceAtLeast(1)
        }.semantics {
            val selection = if (expanded) "swipe" else "tap"
            contentDescription = "${metric.title} timeline. Pinch to zoom or $selection to select a time."
            val reading = value?.let { metricValueWithUnit(metric, it) } ?: "No recorded value"
            stateDescription = "$reading, $caption"
            customActions = listOf(
                CustomAccessibilityAction("Previous measurement") { move(-1) },
                CustomAccessibilityAction("Next measurement") { move(1) },
                CustomAccessibilityAction("Reset zoom") { resetZoom(); true },
            )
        }.scrub(axis, dragToSelect = expanded, onPinch = { focus, pan, scale ->
            val fullDuration = range.until - range.from
            val minimum = if (calendarSlots) 1.0 / fullAxis.days else
                ((if (steps) STEP_MINUTE_MS else MIN_LINE_WINDOW_MS).toDouble() / fullDuration).coerceAtMost(1.0)
            val next = zoom.transform(focus, pan, scale, minimum)
            zoom = if (!calendarSlots && scale > 1 && next.width * fullDuration < PLOT_DAY_MS) {
                val local = visiblePlotBuckets(base, fullAxis.crop(next), includeNeighbors = !steps)
                val resolution = if (steps) stepResolution(local) else linePlotResolution(local)
                zoom.transform(focus, pan, scale, (resolution.toDouble() / fullDuration).coerceAtMost(zoom.width))
            } else next
        }, onTarget = ::setTarget)) {
            drawTimeline(axis, ticks, inset, target) { plot ->
                val x = plot::x
                fun y(value: Double) = plot.y(value)
                if (bandLow != null && bandHigh != null && bandLow < bandHigh) {
                    val color = if (guide == null) Sage else Gold
                    drawRect(color.copy(alpha = .16f), Offset(0f, y(bandHigh)), Size(size.width, y(bandLow) - y(bandHigh)))
                }
                if (bars) {
                    for (bucket in visible) {
                        val span = if (calendarSlots) size.width / axis.days else x(bucket.range.until) - x(bucket.range.from)
                        val center = if (calendarSlots) x(bucket.range.from) else x(bucket.range.from) + span / 2
                        val barWidth = (span * .66f).coerceAtLeast(.5f)
                        val barHeight = (plot.bottom - y(bucket.total)).coerceAtLeast(1.dp.toPx())
                        val top = Offset(center - barWidth / 2, plot.bottom - barHeight)
                        drawRect(ChartGreen, top, Size(barWidth, barHeight))
                        if (bucket.fallbackSteps > 0) {
                            val phoneHeight = barHeight * (bucket.fallbackSteps / bucket.total).toFloat()
                            drawRect(Muted, top, Size(barWidth, phoneHeight))
                        }
                    }
                } else {
                    drawTimelineMarks(plot, marks)
                }
                if (cumulativeTicks.isNotEmpty()) {
                    val path = Path()
                    cumulative.forEachIndexed { index, point ->
                        val height = plot.y(point.value, cumulativeTicks)
                        if (index == 0) path.moveTo(x(point.at), height) else path.lineTo(x(point.at), height)
                    }
                    drawPath(path, Gold, style = Stroke(plot.weight))
                }
                if (guide != null && guide.low == guide.high) {
                    val level = plot.y(guide.low, cumulativeTicks.ifEmpty { ticks })
                    drawLine(Gold, Offset(0f, level), Offset(size.width, level), 1.dp.toPx(), pathEffect =
                        androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx())))
                }
                if (referenceBand != null && referenceBand.low == referenceBand.high) {
                    val level = y(referenceBand.low)
                    drawLine(Sage.copy(alpha = .7f), Offset(0f, level), Offset(size.width, level), 1.dp.toPx())
                }
            }
        }
    }
    if (guide != null) {
        val label = when {
            steps -> "${guide.label} · ${metricValueWithUnit(metric, guide.low)}"
            metric == Metric.VO2 -> "${guide.label} · ${formatValue(metric, guide.low)}–${metricValueWithUnit(metric, guide.high)}"
            else -> guide.label
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(Modifier.size(width = 12.dp, height = if (guide.low == guide.high) 2.dp else 8.dp)
                .background(Gold, RoundedCornerShape(2.dp)))
            Text(label, color = Secondary, style = MaterialTheme.typography.labelSmall)
        }
    } else if (referenceBand != null) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            val flat = referenceBand.low == referenceBand.high
            Box(Modifier.size(width = 12.dp, height = if (flat) 2.dp else 8.dp)
                .background(Sage.copy(alpha = if (flat) .7f else .3f), RoundedCornerShape(2.dp)))
            Text("Usual range for the selected night", color = Secondary, style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
internal fun PlotWithAxis(ticks: List<Double>, height: Dp, labels: @Composable () -> Unit, leadingTicks: List<Double> = emptyList(),
                          formatTick: ((Double) -> String)? = null, plot: @Composable (Modifier, Dp) -> Unit) {
    val style = MaterialTheme.typography.labelSmall
    val inset = with(LocalDensity.current) { style.lineHeight.toDp() / 2 }
    val chartHeight = maxOf(height, inset * (2 * maxOf(ticks.size, leadingTicks.size)))
    val format = remember { java.text.NumberFormat.getNumberInstance().apply { maximumFractionDigits = 3 } }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        if (leadingTicks.isNotEmpty()) {
            Column(Modifier.height(chartHeight), verticalArrangement = Arrangement.SpaceBetween, horizontalAlignment = Alignment.End) {
                leadingTicks.forEach { Text(format.format(it), color = Gold, style = style, maxLines = 1) }
            }
        }
        Column(Modifier.weight(1f)) {
            plot(Modifier.fillMaxWidth().height(chartHeight), inset)
            labels()
        }
        Column(Modifier.height(chartHeight), verticalArrangement = Arrangement.SpaceBetween, horizontalAlignment = Alignment.End) {
            ticks.forEach { Text(formatTick?.invoke(it) ?: format.format(it), color = Muted, style = style, maxLines = 1) }
        }
    }
}

@Composable
private fun PlotTimeLabels(axis: TimelineAxis, calendar: Boolean, fullRange: Range, zone: ZoneId, showSeconds: Boolean) {
    val view = axis.range
    if (axis.calendarZone != null) {
        val ticks = if (axis.days == 7) (0 until 7).toList() else listOf(0, axis.days / 2, axis.days - 1).distinct()
        val format = DateTimeFormatter.ofPattern(if (axis.days == 7) "EEE" else "d MMM")
        TimelineLabels(ticks.map { axis.dayAt(it).format(format) }, equalWidth = axis.days == 7 || axis.days == 1)
    } else {
        val dates = calendar && view.until - view.from > PLOT_DAY_MS
        val seconds = showSeconds && view.until - view.from < 4 * STEP_MINUTE_MS
        val count = if (dates || seconds) 2 else ((view.until - view.from) / STEP_MINUTE_MS).coerceIn(1, 4).toInt()
        val format = DateTimeFormatter.ofPattern(when {
            dates -> "d MMM"
            seconds -> "HH:mm:ss"
            else -> "HH:mm"
        })
        TimelineLabels((0..count).map { index ->
            val at = view.from + (view.until - view.from) * index / count
            if (!calendar && index == count && view.until == fullRange.until) "24:00"
            else Instant.ofEpochMilli(if (dates && at == view.until) at - 1 else at).atZone(zone).format(format)
        })
    }
}

/** Main sleep is the longest recorded session, not necessarily overnight or a scheduled bedtime. */
@Composable private fun SleepDayContent(daily:Daily,zone:ZoneId,cursors:MutableMap<Long,Long>,showAdditionalTimelines:Boolean){
    val main = daily.sleep ?: return
    Text("Main sleep stages", style = MaterialTheme.typography.titleSmall)
    SleepTimeline(main, zone, cursors, dragToSelect = showAdditionalTimelines)
    if(showAdditionalTimelines){
        recordedSleepEfficiency(main)?.let{Text("Recorded sleep efficiency · ${"%.0f".format(it)}% of session",color=Secondary,style=MaterialTheme.typography.bodySmall)}
        stageMillis(main,SleepStage.AWAKE)?.let{Text("Recorded awake time · ${formatValue(Metric.SLEEP,it/60_000.0)}",color=Secondary,style=MaterialTheme.typography.bodySmall)}
        recordedAwakenings(main)?.let{Text("Recorded awakenings · $it",color=Secondary,style=MaterialTheme.typography.bodySmall)}
    }
    val additional=daily.additionalSleep
    if(additional.isNotEmpty()){
        HorizontalDivider(color=Line)
        Text("Additional sleep · ${formatValue(Metric.SLEEP,additional.sumOf{it.asleepMillis}/60_000.0)}",style=MaterialTheme.typography.titleSmall)
        additional.forEachIndexed{index,session ->
            Text("${sleepTime(session.from,zone)} – ${sleepTime(session.until,zone)} · ${formatValue(Metric.SLEEP,session.asleepMillis/60_000.0)}",color=Secondary,style=MaterialTheme.typography.bodySmall)
            if(showAdditionalTimelines){key(session.from,session.until,index){SleepTimeline(session,zone,cursors,dragToSelect=true)}}
        }
    }
}
@Composable private fun SleepTimeline(sleep:SleepSummary,zone:ZoneId,cursors:MutableMap<Long,Long>,dragToSelect:Boolean){
    val fullAxis = remember(sleep.from, sleep.until) { TimelineAxis(Range(sleep.from, sleep.until)) }
    var zoom by remember(fullAxis) { mutableStateOf(PlotWindow()) }
    val axis = remember(fullAxis, zoom) { TimelineAxis(fullAxis.crop(zoom)) }
    val target = cursors[sleep.from]?.takeIf { it in axis.range }
    fun setTarget(value:Long?) { if(value==null) cursors.remove(sleep.from) else cursors[sleep.from]=value }
    val segment=target?.let{sleepSegmentAt(sleep,it)}
    Text(if(target==null) "${sleepTime(sleep.from,zone)} – ${sleepTime(sleep.until,zone)}" else segment?.let{"${it.stage.label} · ${sleepTime(it.from,zone)}–${sleepTime(it.until,zone)} · ${(it.until-it.from)/60_000} min"} ?: "Unrecorded stage · ${time(target!!,zone)}",color=TextGreen,style=MaterialTheme.typography.bodyMedium)
    Canvas(Modifier.fillMaxWidth().height(80.dp).semantics{
        contentDescription="Sleep-stage timeline, ${time(sleep.from,zone)} to ${time(sleep.until,zone)}. Watch estimates."
        stateDescription=segment?.let{"${it.stage.label}, ${time(it.from,zone)} to ${time(it.until,zone)}"} ?: "No stage selected"
        customActions=listOf(CustomAccessibilityAction("Previous stage"){
            val p=sleep.segments.filter{it.from < (segment?.from ?: target ?: sleep.until)}.maxByOrNull{it.from};if(p==null)false else{setTarget(p.from);true}
        },CustomAccessibilityAction("Next stage"){
            val p=sleep.segments.filter{it.from > (segment?.from ?: target ?: (sleep.from-1))}.minByOrNull{it.from};if(p==null)false else{setTarget(p.from);true}
        },CustomAccessibilityAction("Clear selection"){setTarget(null);true})
    }.scrub(axis, dragToSelect = dragToSelect, onPinch = { focus, pan, scale ->
        val minimum = (5 * STEP_MINUTE_MS.toDouble() / (sleep.until - sleep.from)).coerceAtMost(1.0)
        zoom = zoom.transform(focus, pan, scale, minimum)
    }) { setTarget(it) }){
        val row=size.height/(if(sleep.segments.any{it.stage==SleepStage.UNCLASSIFIED})5f else 4f)
        clipRect {
            sleep.segments.forEach{seg->val x=(axis.fraction(seg.from)*size.width).toFloat();val end=(axis.fraction(seg.until)*size.width).toFloat();drawRect(stageColor(seg.stage),Offset(x,seg.stage.ordinal*row),Size((end-x).coerceAtLeast(0f),row-2.dp.toPx()))}
        }
        target?.let{val x=(axis.fraction(it)*size.width).toFloat();drawLine(TextGreen,Offset(x,0f),Offset(x,size.height),1.dp.toPx())}
    }
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){Text(time(axis.range.from,zone),color=Muted);Text(time(axis.range.until,zone),color=Muted)}
    if (zoom.width < 1.0) TextButton(onClick = { zoom = PlotWindow(); setTarget(null) }) { Text("Reset zoom") }
    else if(target!=null)TextButton(onClick={setTarget(null)}){Text("Clear selection")}
    SleepStage.entries.filter{it!=SleepStage.UNCLASSIFIED || sleep.segments.any{seg->seg.stage==it}}.forEach{stage ->
        val ms=stageMillis(sleep,stage)
        val duration=when{ms==null->"Not reported";ms in 1L..59_999L->"Less than 1 min";else->"${ms/60_000} min"}
        Row(verticalAlignment=Alignment.CenterVertically){Box(Modifier.size(10.dp).background(stageColor(stage),RoundedCornerShape(3.dp)));Spacer(Modifier.width(8.dp));Text("${stage.label} · $duration",style=MaterialTheme.typography.bodySmall,color=Secondary)}
    }
    Text("Provider estimates · gaps are not counted as sleep.",color=Secondary,style=MaterialTheme.typography.labelSmall)
}
private fun periodLabel(day:LocalDate,period:Period):String {
    val start=periodStart(day,period);val end=shiftPeriod(day,period,1).minusDays(1)
    return when(period){Period.WEEK->"${start.format(DateTimeFormatter.ofPattern("d MMM"))} – ${end.format(DateTimeFormatter.ofPattern("d MMM yyyy"))}";Period.MONTH->start.format(DateTimeFormatter.ofPattern("MMMM yyyy"));Period.YEAR->start.year.toString()}
}
private fun LazyListScope.activityCards(
    charts: List<Trend>, daily: Daily?, zone: ZoneId, today: LocalDate, layout: DashboardLayout,
    cursors: MutableMap<Metric, Long>, sleepCursors: MutableMap<Long, Long>, sleepOnlyRespiration: Boolean,
    loading: Boolean, guides: PlotGuides?, onWorkouts: (() -> Unit)?,
    onMetric: (Metric) -> Unit,
) {
    val recorded = charts.filter { it.availability != Availability.UNSUPPORTED }.associateBy { it.metric }
    val sections = cardSections(layout.visible)
    val fitness = sections.indexOfFirst { cardCategory(it.first()) == CardCategory.FITNESS }

    for ((index, section) in sections.withIndex()) {
        val category = cardCategory(section.first())
        val metrics = section.mapNotNull(recorded::get)
        val workouts = onWorkouts.takeIf { index == fitness }
        if (metrics.isEmpty() && workouts == null) continue
        item("section.${section.first().name}") {
            Text(category.heading, color = Secondary, style = MaterialTheme.typography.titleMedium)
        }
        for (chart in metrics) item(chart.metric.name) {
            Panel(Modifier.fillMaxWidth()) {
                ActivityCardContent(chart, daily, zone, today, loading, cursors, sleepCursors, guides, layout.showNight,
                    title = chartTitle(chart, sleepOnlyRespiration), onDetails = { onMetric(chart.metric) })
            }
        }
        if (workouts != null) item("workouts") { WorkoutsCard(workouts) }
    }
    if (fitness < 0 && onWorkouts != null) item("workouts") { WorkoutsCard(onWorkouts) }
}

@Composable
private fun WorkoutsCard(onOpen: () -> Unit) {
    Panel(Modifier.fillMaxWidth(), onClick = onOpen) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Workouts", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            Icon(Icons.Outlined.KeyboardArrowRight, "Open workout history", tint = Sage)
        }
    }
}

@Composable private fun WeatherPanel(weather: LocalWeather?, watch: Watch?, busy: Boolean,
    acceptsWeather: Boolean, setAcceptsWeather: (Boolean) -> Unit, fahrenheit: Boolean,
    setFahrenheit: (Boolean) -> Unit, weatherStatus: StateFlow<GenericWeatherStatus>, openBreezy: () -> Unit, sendWeather: () -> Unit) {
    var help by rememberSaveable { mutableStateOf(false) }
    val intake by weatherStatus.collectAsStateWithLifecycle()
    val unit = if (fahrenheit) "°F" else "°C"
    fun temp(value: Double) = "${"%.0f".format(weatherTemperature(value, fahrenheit))} $unit"
    val freshness = weatherFreshness(weather?.at ?: 0L, System.currentTimeMillis())
    Panel(Modifier.fillMaxWidth()) {
        Text("Weather", style=MaterialTheme.typography.titleMedium)
        Row(verticalAlignment=Alignment.CenterVertically, horizontalArrangement=Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f)) {
                Text("Receive local weather")
                Text("Breezy Weather / compatible providers", color=Secondary, style=MaterialTheme.typography.labelSmall)
            }
            Switch(checked=acceptsWeather, onCheckedChange=setAcceptsWeather)
        }
        if (weather == null) {
            Text(when {
                !acceptsWeather -> "Turn on weather intake to receive forecasts."
                intake == GenericWeatherStatus.REJECTED -> "A weather update arrived, but could not be read."
                intake == GenericWeatherStatus.STALE -> "The received forecast is out of date. Refresh it in Breezy Weather."
                else -> "Waiting for a forecast from your weather provider."
            }, color=Secondary)
        } else {
            weather.location?.takeIf { it.isNotBlank() }?.let { Text(it,color=Secondary) }
            Text(weather.celsius?.let(::temp) ?: "Temperature unavailable", style=if(weather.celsius!=null)valueStyle else MaterialTheme.typography.bodyMedium)
            weather.condition?.takeIf { it.isNotBlank() }?.let { Text(it,color=Secondary) }
            val low=weather.lowCelsius; val high=weather.highCelsius
            if(low!=null && high!=null && low<=high) Text("Low ${temp(low)} · High ${temp(high)}", color=Secondary)
            if(weather.locationCount>1) Text("First of ${weather.locationCount} cached locations", color=Muted, style=MaterialTheme.typography.labelSmall)
            if(weather.at>0) Text("Cache timestamp · ${Instant.ofEpochMilli(weather.at).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM))}", color=Muted, style=MaterialTheme.typography.labelSmall)
            Text(when(freshness) {
                WeatherFreshness.CURRENT -> "Recent cache · delivery not confirmed"
                WeatherFreshness.STALE -> "Stale cache · refresh your weather app"
                WeatherFreshness.FUTURE -> "Timestamp is ahead of this phone's clock"
                WeatherFreshness.UNKNOWN -> "Cache timestamp unavailable"
            }, color=Secondary, style=MaterialTheme.typography.labelSmall)
        }
        Text("Display units", color = Secondary, style = MaterialTheme.typography.labelLarge)
        StillChoices("Temperature units", listOf(false, true), fahrenheit, { if (it) "°F" else "°C" }, setFahrenheit)
        OutlinedButton(onClick=sendWeather,enabled=watch?.canSendWeather==true && !busy && freshness==WeatherFreshness.CURRENT && weather?.celsius!=null,modifier=Modifier.fillMaxWidth()){Text("Send cached weather to watch")}
        if (acceptsWeather && (weather == null || freshness != WeatherFreshness.CURRENT)) {
            OutlinedButton(onClick = openBreezy, modifier = Modifier.fillMaxWidth()) { Text("Open Breezy Weather") }
        }
        TextButton(onClick={help=true}){Text("Set up Breezy Weather")}
    }
    if(help) AlertDialog(onDismissRequest={help=false},title={Text("Local weather setup")},text={Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)) {
        Text("1. Enable Receive local weather here.")
        Text("2. In Breezy Weather, open Settings → Widgets & Live Wallpaper → Data sharing and enable weather broadcasts. Older versions list this under External modules.")
        Text("3. Pull down to refresh the forecast in Breezy. Return here and check the cache timestamp.")
    }},confirmButton={TextButton(onClick={help=false}){Text("Done")}})
}

@Composable private fun Device(
    snapshot: Snapshot?, selectedId: String?, section: DeviceSection?, navigate: (DeviceSection) -> Unit,
    loading: Boolean, statusReady: Boolean, statusError: Boolean, pending: ConnectionRequest?, zone: ZoneId,
    select: (String) -> Unit, reconnect: () -> Unit,
    legacy: (() -> Unit)?, busy: Boolean, openPair: () -> Unit, openSettings: (String, DeviceShortcut?) -> Unit,
    openPhoneSettings: (PhoneSettingsAction) -> Unit, openData: () -> Unit, openAppSettings: () -> Unit, openProfile: () -> Unit,
    openChannel: () -> Unit, openWatchAction: (String, WatchAction) -> Unit, customize: () -> Unit,
    openPermissions: () -> Unit, openNotificationAccess: () -> Unit, notificationAccess: Boolean, export: (Watch) -> Unit,
    disconnect: () -> Unit, forget: (Watch) -> Unit, acceptsWeather: Boolean, setAcceptsWeather: (Boolean) -> Unit,
    fahrenheit: Boolean, setFahrenheit: (Boolean) -> Unit, weatherStatus: StateFlow<GenericWeatherStatus>, openBreezy: () -> Unit,
    sendWeather: () -> Unit, customizeNotification: () -> Unit, onSetting: (WatchPreference) -> Unit
) {
    val watch = snapshot?.selected
    val shortcuts = snapshot?.shortcuts.orEmpty()
    val accessLabel = if (notificationAccess) "Allowed" else "Off"
    val connectionReady = statusReady && !busy
    val ready = connectionReady && !loading
    if (section == null) {
        Panel(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                WatchGlyph(Sage)
                Column(Modifier.weight(1f)) {
                    Text(watch?.name ?: if (statusError) "Watch unavailable" else if (snapshot == null || !statusReady) "Loading watch…" else "No watch selected", style = MaterialTheme.typography.titleLarge)
                    val status = when {
                        statusError -> "Status unavailable"
                        watch != null -> watch.connection.label
                        statusReady && snapshot?.watches?.isEmpty() == true -> "No watch paired"
                        statusReady -> "Choose a watch"
                        else -> null
                    }
                    status?.let { Text(it, color = if (!statusError && watch?.connection == Connection.CONNECTED) Sage else Secondary) }
                }
                watch?.battery?.takeUnless { statusError }?.let { Text("$it%", style = MaterialTheme.typography.titleLarge) }
            }
            watch?.battery?.takeUnless { statusError }?.let { battery ->
                LinearProgressIndicator(progress = { battery / 100f }, modifier = Modifier.fillMaxWidth(), color = Sage, trackColor = Line)
            }
            if (!statusError && watch != null) {
                pending?.let { Text(it.label, color = Secondary, style = MaterialTheme.typography.bodySmall) }
                if (watch.busy) Text(watch.busyTask?.takeIf { it.isNotBlank() } ?: "Watch busy",color=Secondary,style=MaterialTheme.typography.bodySmall)
                watch.lastFetchEnd?.let { at ->
                    val stamp = Instant.ofEpochMilli(at).atZone(zone).format(DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM,FormatStyle.SHORT))
                    Text("Last fetch ended · $stamp",color=Secondary,style=MaterialTheme.typography.labelSmall)
                }
            }
            if (snapshot != null && (snapshot.watches.size > 1 || (watch == null && snapshot.watches.isNotEmpty()))) {
                Text("Select a device", color = Secondary, style = MaterialTheme.typography.labelMedium)
                snapshot.watches.forEach { w ->
                    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(enabled = connectionReady) { select(w.id) }, verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = w.id == (watch?.id ?: selectedId), onClick = null, enabled = connectionReady)
                        Text(w.name, Modifier.weight(1f))
                    }
                }
            }
            when (devicePrimary(watch, snapshot != null && !statusError)) {
                DevicePrimary.PAIR -> if (snapshot?.watches?.isEmpty() == true) Button(onClick = openPair, enabled = connectionReady, modifier = Modifier.fillMaxWidth()) { Text("Pair a watch") }
                DevicePrimary.RECONNECT -> Button(onClick = reconnect, enabled = connectionReady, modifier = Modifier.fillMaxWidth()) { Text("Reconnect") }
                DevicePrimary.SYNC, DevicePrimary.NONE -> Unit
            }
        }
        SettingsPanel {
            DeviceSection.entries.forEachIndexed { index, item ->
                if (index > 0) HorizontalDivider(color = Line)
                DataActionRow(item.title) { navigate(item) }
            }
        }
        return
    }
    Heading(section.title)
    if (section == DeviceSection.INTEGRATIONS) {
        WeatherPanel(snapshot?.weather, watch, !ready, acceptsWeather, setAcceptsWeather, fahrenheit, setFahrenheit, weatherStatus, openBreezy, sendWeather)
        PhoneStepSettings()
    }
    val settings = snapshot?.settings.orEmpty().filter { it.setting.group == section.title }
    val rows = buildList<DeviceRow> {
        settings.forEach { item ->
            add(DeviceRow(item.setting.title, item.requestState ?: if (item.editable) null else "Not editable now", enabled = item.editable && ready, value = item.displayValue) { onSetting(item) })
        }
        WatchAction.entries.filter { it.group == section.title && it in watch?.actions.orEmpty() }.forEach { action ->
            val waitingForConnection = action == WatchAction.INSTALL && watch?.connection != Connection.CONNECTED
            add(DeviceRow(action.title, if (waitingForConnection) "Available when the watch is connected" else null,
                enabled = ready && !waitingForConnection) { watch?.let { openWatchAction(it.id, action) } })
        }
        DeviceShortcut.entries.filter { it.section == section && it in shortcuts }.forEach { shortcut ->
            add(DeviceRow(shortcut.title, enabled = ready) { watch?.let { openSettings(it.id, shortcut) } })
        }
        PhoneSettingsAction.entries.filter { it.section == section }.forEach { action ->
            add(DeviceRow(action.title) { openPhoneSettings(action) })
        }
        when (section) {
            DeviceSection.WATCH -> add(DeviceRow("All watch settings", enabled = watch != null && ready) { watch?.let { openSettings(it.id, null) } })
            DeviceSection.HEALTH, DeviceSection.INTEGRATIONS -> Unit
            DeviceSection.EVERYDAY -> {
                if (!loading && watch?.canForwardNotifications == true && DeviceShortcut.CALENDAR !in shortcuts) {
                    add(DeviceRow("Calendar reminders", "Through phone notifications") { openPhoneSettings(PhoneSettingsAction.NOTIFICATIONS) })
                }
                if (watch?.canControlMusic == true) {
                    add(DeviceRow("Phone music access", "Android notification access", value = accessLabel) { openNotificationAccess() })
                }
            }
            DeviceSection.NOTIFICATIONS -> {
                add(DeviceRow("Daily notification", "Choose and reorder activity metrics") { customizeNotification() })
                add(DeviceRow("Notification access", value = accessLabel) { openNotificationAccess() })
                add(DeviceRow("Connection notification") { openChannel() })
            }
            DeviceSection.DATA -> {
                add(DeviceRow("Export health data", "CSV / JSON", enabled = watch != null && ready) { watch?.let(export) })
                add(DeviceRow("Backup & restore", "Local backup files") { openData() })
            }
            DeviceSection.APP -> {
                add(DeviceRow("Profile", "Optional fitness and sleep references") { openProfile() })
                add(DeviceRow("Day view settings") { customize() })
                add(DeviceRow("Permissions", "Android app settings") { openPermissions() })
                add(DeviceRow("All app settings") { openAppSettings() })
            }
            DeviceSection.ADVANCED -> {
                add(DeviceRow("Pair another device", enabled = !busy) { openPair() })
                if (watch?.canDisconnect == true) add(DeviceRow("Disconnect", enabled = ready) { disconnect() })
                if (legacy != null) add(DeviceRow("All existing controls", "Original device and diagnostic screens") { legacy() })
                if (watch != null) add(DeviceRow("Forget watch and delete local data", enabled = watch.canForget && ready, destructive = true) { forget(watch) })
            }
        }
    }
    SettingsPanel {
        rows.forEachIndexed { index, row ->
            if (index > 0) HorizontalDivider(color = Line)
            DataActionRow(row.title, row.subtitle, row.enabled, row.destructive, row.value, row.action)
        }
        if (section == DeviceSection.HEALTH || section == DeviceSection.EVERYDAY) {
            if (watch == null) Text(if (loading) "Loading watch settings…" else "Select a watch to see its available settings.", color = Secondary)
            else if (shortcuts.none { it.section == section }) Text("More options are in Watch → All watch settings.", color = Secondary, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun PhoneStepSettings() {
    val context = LocalContext.current
    val revision by PhoneSteps.changes.collectAsStateWithLifecycle()
    val enabled = remember(context, revision) { PhoneSteps.enabled(context) }
    val hasData = remember(context, revision) { PhoneSteps.hasData(context) }
    val available = remember(context) { PhoneSteps.available(context) }
    var confirmClear by remember { mutableStateOf(false) }
    var permissionDenied by remember { mutableStateOf(false) }
    fun setEnabled(next: Boolean) {
        PhoneSteps.setEnabled(context, next)
        GBApplication.deviceService().requestDeviceInfo()
    }
    val requestPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        permissionDenied = !granted
        if (granted) setEnabled(true)
    }
    Panel(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Record phone steps", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            Switch(checked = enabled, enabled = available, onCheckedChange = { next ->
                permissionDenied = false
                if (next && !PhoneSteps.permitted(context)) requestPermission.launch(Manifest.permission.ACTIVITY_RECOGNITION)
                else setEnabled(next)
            }, modifier = Modifier.semantics { contentDescription = "Record phone steps" })
        }
        Text(when {
            !available -> "This phone has no step counter."
            permissionDenied || enabled && !PhoneSteps.permitted(context) -> "Allow Physical activity in Android app permissions."
            PhoneSteps.running -> "Recording with the phone’s step counter."
            enabled -> "Recording starts when the still. service is active."
            else -> "Track steps with the phone’s own counter."
        }, color = Secondary, style = MaterialTheme.typography.bodySmall)
        if (hasData) TextButton(onClick = { confirmClear = true }) { Text("Clear phone step history") }
    }
    if (confirmClear) AlertDialog(onDismissRequest = { confirmClear = false }, title = { Text("Clear phone step history?") },
        text = { Text("This deletes step records from the phone’s counter.") },
        confirmButton = { TextButton(onClick = { PhoneSteps.clear(context); confirmClear = false }) { Text("Clear") } },
        dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancel") } })
}
@Composable private fun SettingsPanel(content: @Composable ColumnScope.() -> Unit) {
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), color = SurfaceGreen, contentColor = TextGreen) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), content = content)
    }
}
private data class DeviceRow(val title: String, val subtitle: String? = null, val enabled: Boolean = true,
    val destructive: Boolean = false, val value: String? = null, val action: () -> Unit)
@Composable internal fun DataActionRow(title:String, subtitle:String?=null, enabled:Boolean=true, destructive:Boolean=false, value:String?=null, action:()->Unit) {
    val color=if(!enabled) Muted else if(destructive) MaterialTheme.colorScheme.error else TextGreen
    Row(Modifier.fillMaxWidth().heightIn(min=48.dp).clickable(enabled=enabled,role=Role.Button,onClick=action).padding(vertical=4.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
        Column(Modifier.weight(1f)) {
            Text(title,color=color)
            if(subtitle!=null) Text(subtitle,color=if(enabled) Secondary else Muted,style=MaterialTheme.typography.labelSmall)
        }
        if (value != null) Text(value, color = if (enabled) Secondary else Muted, style = MaterialTheme.typography.bodyMedium)
        Icon(Icons.Outlined.KeyboardArrowRight,null,tint=color)
    }
}
@Composable
private fun MetricDetail(
    chart: Trend, daily: Daily?, zone: ZoneId, subtitle: String, today: LocalDate, loading: Boolean,
    sleepOnlyRespiration: Boolean, cursors: MutableMap<Metric, Long>, sleepCursors: MutableMap<Long, Long>,
    guides: PlotGuides?, overnightVitals: (@Composable () -> Unit)?, dismiss: () -> Unit,
) {
    val (metric, range, points) = chart
    val history = daily == null
    val samples = remember(points, range) { timelinePoints(points, range) }
    val first = Instant.ofEpochMilli(range.from).atZone(zone).toLocalDate()
    val last = Instant.ofEpochMilli(range.until - 1).atZone(zone).toLocalDate()
    val title = chartTitle(chart, sleepOnlyRespiration)
    StillDetail(title, subtitle, "Close details", dismiss) {
        Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Panel(Modifier.fillMaxWidth()) {
                ActivityCardContent(chart, daily, zone, today, loading, cursors, sleepCursors, guides,
                    showSleepStages = true, expanded = true)
            }
            overnightVitals?.invoke()
            if (samples.isNotEmpty() && (history || !metric.isSteps)) {
                val complete = if (history) samples.filter { it.at < dayRange(today, zone).from } else samples
                val count = if (history) {
                    val elapsed = java.time.temporal.ChronoUnit.DAYS.between(first, minOf(last.plusDays(1), today)).coerceAtLeast(0)
                    "${complete.size} of $elapsed completed days have readings"
                } else "${samples.size} recorded measurements"
                Panel(Modifier.fillMaxWidth()) {
                    Text("Summary", style = MaterialTheme.typography.titleMedium)
                    Text(count, color = Secondary, style = MaterialTheme.typography.bodySmall)
                    if (metric.isSteps) {
                        Text(metricValueWithUnit(metric, samples.sumOf { it.value }), style = MaterialTheme.typography.titleLarge)
                    } else if (complete.size > 1) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            val values = listOf("Low" to complete.minOf { it.value }, "Average" to complete.map { it.value }.average(), "High" to complete.maxOf { it.value })
                            for ((label, value) in values) Column(Modifier.weight(1f)) {
                                Text(label, color = Secondary, style = MaterialTheme.typography.labelMedium)
                                Text(metricValueWithUnit(metric, value), style = MaterialTheme.typography.titleMedium)
                            }
                        }
                    }
                    if (history && complete.size < samples.size) Text("Today is still in progress.", color = Secondary, style = MaterialTheme.typography.bodySmall)
                }
            }
            val description = when (metric) {
                Metric.STRESS -> "A 1–100 estimate from changes in the time between heartbeats. Higher scores indicate more strain. Compare readings taken while still."
                Metric.PAI -> "PAI summarizes recent activity using heart rate. This plot shows the rolling total recorded by the watch."
                Metric.STEPS -> if (chart.source == WATCH_AND_PHONE_STEPS_SOURCE) {
                    "Phone steps fill intervals the watch recorded as off-wrist."
                } else null
                Metric.PHONE_STEPS -> when {
                    !history && chart.plot.singleOrNull()?.range == range -> "Only the daily total is available for this date."
                    !history && chart.plot.isNotEmpty() -> "Phone batches are grouped by their last recorded minute."
                    else -> null
                }
                else -> chart.source
            }
            description?.let { Text(it, color = Secondary, style = MaterialTheme.typography.bodySmall) }
        }
    }
}
