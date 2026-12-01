// SPDX-License-Identifier: AGPL-3.0-or-later
package org.still.companion

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.DateRange
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.KeyboardArrowLeft
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import java.time.*
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

private val Forest = Color(0xFF151F19)
private val SurfaceGreen = Color(0xFF202D24)
private val TextGreen = Color(0xFFDBE6D9)
private val Sage = Color(0xFF91B69A)
private val ChartGreen = Color(0xFF92B69C)
private val Secondary = Color(0xFFA1B5A5)
private val Muted = Color(0xFF91A698)
private val NavMuted = Color(0xFF70877A)
private val Line = Color(0xFF34473B)
private val Awake = Color(0xFFCDD2BC)
private val Rem = Color(0xFF9BBCAD)
private val Light = Color(0xFF628F80)
private val Deep = Color(0xFF436E61)
private val scheme = darkColorScheme(primary = Sage, onPrimary = Forest, background = Forest, onBackground = TextGreen, surface = SurfaceGreen, onSurface = TextGreen, onSurfaceVariant = Secondary, outline = Line, secondary = Secondary, secondaryContainer = SurfaceGreen, onSecondaryContainer = TextGreen, surfaceVariant = SurfaceGreen)
private val valueStyle = TextStyle(fontSize = 34.sp, lineHeight = 40.sp, fontWeight = FontWeight.Medium, fontFeatureSettings = "tnum")
private val largeValueStyle = valueStyle.copy(fontSize = 49.sp,lineHeight = 55.sp)
private val dateFormat = DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL)
private val clockFormat = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)
private fun time(at: Long, zone: ZoneId) = Instant.ofEpochMilli(at).atZone(zone).format(clockFormat)
private fun stageColor(stage: SleepStage) = when(stage){SleepStage.AWAKE -> Awake; SleepStage.REM -> Rem; SleepStage.LIGHT -> Light; SleepStage.DEEP -> Deep; SleepStage.UNCLASSIFIED -> Muted}
private enum class Tab(val title: String) { TODAY("Today"), HISTORY("History"), DEVICE("Device") }
private data class InventoryState(val watches: List<Watch>? = null, val loading: Boolean = true, val error: Boolean = false)
private data class LoadState(val request: Request? = null, val snapshot: Snapshot? = null, val loading: Boolean = true, val error: Boolean = false)

@Composable
fun StillApp(repository: StillRepository, openLegacy: (() -> Unit)?, changes: StateFlow<Int>, dataChanges: StateFlow<Int>, todayOpenRequests: StateFlow<Int>, weatherUpdates: StateFlow<Long>,
             openPair: () -> Unit, refreshDeviceList: () -> Unit, openSettings: (String, DeviceShortcut?) -> Unit, openPhoneSettings: (PhoneSettingsAction) -> Unit, openData: () -> Unit,
             openAppSettings: () -> Unit, editWatchProfile: () -> Unit, openChannel: () -> Unit, openWatchAction: (String, WatchAction) -> Unit,
             openFullWorkout: (String, Long) -> Unit,
             preferences: StillUiPreferences,
             openPermissions: () -> Unit, openNotificationAccess: () -> Unit, forgetWatch: (Watch, Boolean) -> Unit) {
    MaterialTheme(colorScheme = scheme) {
        var layout by remember { mutableStateOf(preferences.dashboard()) }
        var acceptsWeather by remember { mutableStateOf(preferences.acceptsWeather()) }
        var fahrenheit by remember { mutableStateOf(preferences.fahrenheit()) }
        var dashboardOpen by remember { mutableStateOf(false) }
        var profileOpen by rememberSaveable { mutableStateOf(false) }
        var profileRevision by remember { mutableIntStateOf(0) }
        var exportWatch by remember { mutableStateOf<Watch?>(null) }
        var forgetTarget by remember { mutableStateOf<Watch?>(null) }
        var backupWarning by remember { mutableStateOf(false) }
        var tab by rememberSaveable { mutableStateOf(Tab.TODAY.name) }
        var deviceSectionName by rememberSaveable { mutableStateOf<String?>(null) }
        val deviceSection = deviceSectionName?.let { DeviceSection.valueOf(it) }
        // Null anchors follow the local current day/period, including midnight and zone changes.
        var dayText by rememberSaveable { mutableStateOf<String?>(null) }
        var historyText by rememberSaveable { mutableStateOf<String?>(null) }
        var calendarClock by remember { mutableStateOf(ZoneId.systemDefault().let { LocalDate.now(it) to it }) }
        var periodText by rememberSaveable { mutableStateOf(Period.WEEK.name) }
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
        var detail by remember { mutableStateOf<Metric?>(null) }
        var workoutsOpen by remember { mutableStateOf(false) }
        var message by remember { mutableStateOf<String?>(null) }
        var actionRunning by remember { mutableStateOf(false) }
        var pendingSetting by remember { mutableStateOf<Pair<String,WatchPreference>?>(null) }
        val (today, zone) = calendarClock
        val profile = remember(today,revision,profileRevision) { preferences.referenceProfile(today) }
        val day = dayText?.let(LocalDate::parse)?.coerceAtMost(today) ?: today
        val period = Period.valueOf(periodText)
        val historyDay = historyText?.let(LocalDate::parse)?.coerceAtMost(today) ?: today
        val req = Request(selectedId,if(tab==Tab.HISTORY.name) historyDay else day,period,zone,activityHistory=tab==Tab.HISTORY.name,deviceOnly=tab==Tab.DEVICE.name,allowDefaultSelection=false)
        // One cursor per metric in the current watch/date/period, shared by compact and detail views.
        val cursors = remember(selectedId, tab, if (req.activityHistory) periodRange(historyDay,period,zone) else dayRange(day,zone), zone) { mutableStateMapOf<Metric,Long>() }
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
                    tab = Tab.TODAY.name
                    dayText = null
                    detail = null
                    workoutsOpen = false
                    deviceSectionName = null
                    dashboardOpen = false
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
        LaunchedEffect(weatherUpdates, tab) {
            if (tab == Tab.DEVICE.name) weatherUpdates.collectLatest { delay(250); deviceRevision++ }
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
        LaunchedEffect(repository,req,revision,dataRevision,allowLoad) {
            if (!allowLoad) {
                flow.value = LoadState(req, loading=false)
                return@LaunchedEffect
            }
            flow.value = LoadState(req,flow.value.snapshot?.takeIf { flow.value.request == req },loading=true)
            try {
                val result = withContext(Dispatchers.IO) { repository.load(req) }
                flow.value = LoadState(req,result,false)
            } catch (e: CancellationException) { throw e }
              catch (_: Exception) { flow.value = LoadState(req,flow.value.snapshot?.takeIf { flow.value.request == req && !req.deviceOnly },loading=false,error=true) }
        }
        val snapshot = loaded.snapshot?.takeIf { loaded.request == req && it.selected?.id == watch?.id }
        // Only current-request data is displayed. The separate inventory survives tab/date changes.
        // Refresh timeout state only while a pending configuration is visible; reports also trigger a local event.
        val configWaiting = req.deviceOnly && snapshot?.settings.orEmpty().any { it.waiting }
        LaunchedEffect(configWaiting, selectedId) {
            if (configWaiting) while (true) { delay(2_000); deviceRevision++ }
        }
        val daily = snapshot?.daily ?: Daily(req.day,dayRange(req.day,zone))
        val loading = allowLoad && (loaded.request != req || loaded.loading)
        val dataError = loaded.request == req && loaded.error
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
            delay(15_000)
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
        BackHandler(!setup && tab != Tab.TODAY.name && detail == null && !workoutsOpen) {
            if (tab == Tab.DEVICE.name && deviceSection != null) deviceSectionName = null
            else { tab = Tab.TODAY.name; deviceSectionName = null }
        }
        Scaffold(containerColor = Forest, bottomBar = {
            if (!setup && !initialSetupPending) NavigationBar(containerColor = Forest, tonalElevation = 0.dp) {
                Tab.entries.forEach { item ->
                    val isSelected = tab == item.name
                    NavigationBarItem(selected = isSelected, onClick = {tab = item.name; detail = null; workoutsOpen=false; pendingSetting=null; deviceSectionName=null},
                        icon = { when(item){
                            Tab.TODAY -> Icon(Icons.Outlined.Home,null)
                            Tab.HISTORY -> Icon(Icons.Outlined.DateRange,null)
                            Tab.DEVICE -> WatchGlyph(if (isSelected) TextGreen else NavMuted)
                        } }, label = {Text(item.title)},
                        colors = NavigationBarItemDefaults.colors(selectedIconColor=TextGreen, selectedTextColor=TextGreen, indicatorColor=SurfaceGreen, unselectedIconColor=NavMuted, unselectedTextColor=Muted))
                }
            }
        }) { inset ->
            key(tab, selectedId, if (tab == Tab.DEVICE.name) deviceSectionName else null) {
                Column(Modifier.fillMaxSize().padding(inset).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp,vertical = 12.dp),verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("still.",style=MaterialTheme.typography.headlineSmall,fontWeight=FontWeight.SemiBold,color=TextGreen)
                        Spacer(Modifier.weight(1f))
                        if (tab != Tab.DEVICE.name) {
                            if (!setup && !initialSetupPending) Text(when {
                                inventory.error -> "Status unavailable"
                                watch != null -> watch.connection.label
                                knownWatches == null || inventory.loading -> "Loading…"
                                knownWatches.isEmpty() -> "No watch"
                                else -> "Choose watch"
                            },color=if(!inventory.error && watch?.connection==Connection.CONNECTED) Sage else Secondary,style=MaterialTheme.typography.labelMedium)
                            watch?.battery?.takeUnless { inventory.error }?.let { Text("  $it%",color=Secondary,style=MaterialTheme.typography.labelMedium) }
                        }
                    }
                    if (initialSetupPending) {
                        LinearProgressIndicator(Modifier.fillMaxWidth(),color=Sage,trackColor=Line)
                        Notice("Loading watch…")
                    } else if (setup) {
                        SetupPanel(openPair, {backupWarning=true}, { finishSetup(); tab=Tab.TODAY.name })
                    } else {
                        if (inventory.error) {
                            Notice("Watch status could not be read.")
                            TextButton(onClick={refreshDeviceList(); revision++}) { Text("Retry") }
                        }
                        if (loading || (inventory.loading && knownWatches == null)) LinearProgressIndicator(Modifier.fillMaxWidth(),color=Sage,trackColor=Line)
                        if (dataError) {
                            Notice(if (snapshot != null) "Refresh failed. Showing previously read values." else "Local data could not be read.")
                            TextButton(onClick={revision++}) { Text("Retry") }
                        }
                        if (tab != Tab.DEVICE.name && watch == null) {
                            Heading(if (tab == Tab.TODAY.name) "Your day." else "Your trends.")
                            if (knownWatches == null || inventory.loading || inventory.error) {
                                Notice(if (inventory.error) "Watch status unavailable." else "Loading watch…")
                            } else Panel(Modifier.fillMaxWidth()) {
                                Text(if (knownWatches.isEmpty()) "No watch paired" else "Choose a watch",style=MaterialTheme.typography.titleMedium)
                                Button(onClick={tab=Tab.DEVICE.name; deviceSectionName=null},modifier=Modifier.fillMaxWidth()) { Text("Go to Device") }
                            }
                        } else {
                            if (tab == Tab.TODAY.name) {
                                DaySelector(day, today, {dayText=day.minusDays(1).toString()}, {dayText=day.plusDays(1).takeIf { it < today }?.toString()}, {dayText=null})
                            }
                            if (tab != Tab.DEVICE.name && snapshot == null) {
                                Heading(if(tab == Tab.TODAY.name) "Your day." else "Your trends.")
                                if (!dataError) Notice("Reading local data…")
                            } else when (Tab.valueOf(tab)) {
                                Tab.TODAY -> Today(daily,zone,loading,layout,cursors,sleepCursors,repository,watch?.id,healthRevision,{dashboardOpen=true}){detail=it}
                                Tab.HISTORY -> History(snapshot?.trends.orEmpty(),historyDay,today,period,{ next ->
                                    historyText=historyDate(historyDay,next,today)?.toString(); periodText=next.name
                                },{ delta -> historyText=historyDate(shiftPeriod(historyDay,period,delta),period,today)?.toString() },{historyText=null},zone,loading,daily.sleepOnlyRespiration,cursors,{workoutsOpen=true}){detail=it}
                                Tab.DEVICE -> Device(deviceSnapshot,selectedId,deviceSection,{deviceSectionName=it?.name},loading,statusReady,inventory.error,connectionPending?.action,zone,
                                    {choose(WatchSelection(it)); detail=null; pendingSetting=null; deviceSectionName=null},{refreshDeviceList(); revision++},
                                    {connectionCommand(ConnectionRequest.SYNC,repository::sync)},{connectionCommand(ConnectionRequest.RECONNECT,repository::reconnect)},openLegacy,actionRunning||pendingConnection!=null,openPair,openSettings,openPhoneSettings,
                                    {backupWarning=true},openAppSettings,{profileOpen=true},openChannel,openWatchAction,{dashboardOpen=true},openPermissions,openNotificationAccess,
                                    {exportWatch=it},{connectionCommand(ConnectionRequest.DISCONNECT,repository::disconnect)},{forgetTarget=it},acceptsWeather,{acceptsWeather=it;preferences.saveAcceptsWeather(it)},
                                    fahrenheit,{fahrenheit=it;preferences.saveFahrenheit(it)},{command(repository::sendCachedWeather)}) { item -> watch?.id?.let { pendingSetting=it to item } }
                            }
                            if (tab != Tab.DEVICE.name) TextButton(onClick={revision++},enabled=!loading,modifier=Modifier.align(Alignment.CenterHorizontally)){Text("Refresh local data")}
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                }
            }
        }
        if (profileOpen) {
            key(revision,profileRevision) {
                ProfileReviewDialog(preferences,today,profile,editWatchProfile, { profileOpen=false }) { profileRevision++ }
            }
        }
        if (dashboardOpen) DashboardDialog(layout, { layout = it; preferences.saveDashboard(it) }, { dashboardOpen = false }, daily.sleepOnlyRespiration)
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
        if (workoutsOpen && watch != null && !setup && tab == Tab.HISTORY.name) {
            WorkoutBrowser(repository, watch.id, periodRange(historyDay,period,zone), periodLabel(historyDay,period), zone, openFullWorkout) { workoutsOpen=false }
        }
        detail?.takeIf { watch != null && !setup && snapshot != null }?.let { metric -> MetricDetail(metric,daily,snapshot?.trends.orEmpty(),zone,tab==Tab.HISTORY.name,periodRange(historyDay,period,zone),today,loading,cursors,sleepCursors,profile,{detail=null;profileOpen=true}){detail=null} }
        message?.let { msg -> AlertDialog(onDismissRequest={message=null},title={Text("Device request")},text={Text(msg)},confirmButton={TextButton(onClick={message=null}){Text("OK")}}) }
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
@Composable private fun Notice(text:String) { Surface(color=SurfaceGreen,shape=RoundedCornerShape(12.dp)){Text(text,Modifier.fillMaxWidth().padding(12.dp),color=Secondary,style=MaterialTheme.typography.bodySmall)} }
@Composable private fun Panel(modifier:Modifier=Modifier, onClick:(()->Unit)?=null, content:@Composable ColumnScope.()->Unit){
    val shape=RoundedCornerShape(16.dp)
    val m=modifier.then(if(onClick!=null) Modifier.clickable(onClick=onClick) else Modifier)
    Surface(modifier=m,shape=shape,color=SurfaceGreen,contentColor=TextGreen){Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp),content=content)}
}
@Composable private fun DaySelector(day:LocalDate,currentDay:LocalDate,prev:()->Unit,next:()->Unit,today:()->Unit){
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
        IconButton(onClick=prev){Icon(Icons.Outlined.KeyboardArrowLeft,"Previous day",tint=Secondary)}
        Text(day.format(dateFormat),Modifier.weight(1f),style=MaterialTheme.typography.bodyMedium,color=Muted)
        IconButton(onClick=next,enabled=day<currentDay){Icon(Icons.Outlined.KeyboardArrowRight,"Next day",tint=if(day<currentDay) Secondary else Line)}
        if(day!=currentDay) TextButton(onClick=today){Text("Today")}
    }
}
private fun readingCaption(metric:Metric,r:Reading?,zone:ZoneId,loading:Boolean):String {
    if(loading) return "Reading local data…"
    val at=r?.at
    if(r?.availability!=Availability.AVAILABLE || at==null) return r?.availability?.label ?: Availability.UNVERIFIED.label
    return when(metric){
        Metric.STEPS -> "Through ${selectedTime(at,zone)}"
        Metric.SLEEP -> "Last session ended ${selectedTime(at,zone)}"
        else -> "Recorded ${selectedTime(at,zone)}"
    }
}
@Composable private fun ReadingText(metric:Metric,r:Reading?,loading:Boolean,zone:ZoneId,large:Boolean=false){
    Row(verticalAlignment=Alignment.Bottom,horizontalArrangement=Arrangement.spacedBy(5.dp)){
        Text(r?.value?.let{formatValue(metric,it)} ?: "—",style=if(large)largeValueStyle else valueStyle,color=TextGreen)
        if(metric!=Metric.SLEEP && metric!=Metric.STEPS && metric.unit.isNotBlank()) Text(metric.unit,Modifier.padding(bottom=5.dp),color=Secondary,style=MaterialTheme.typography.labelMedium)
    }
    Text(readingCaption(metric,r,zone,loading),color=Secondary,style=MaterialTheme.typography.labelSmall)
}
@Composable private fun Today(d:Daily,zone:ZoneId,loading:Boolean,layout:DashboardLayout,cursors:MutableMap<Metric,Long>,sleepCursors:MutableMap<Long,Long>,repository:StillRepository,deviceId:String?,healthRevision:Int,customize:()->Unit,onMetric:(Metric)->Unit){
    Heading(if(d.day==LocalDate.now(zone))"Your day." else "Your day.")
    Panel(Modifier.fillMaxWidth()){
        Text("Heart rate",color=Secondary,style=MaterialTheme.typography.titleSmall)
        InteractiveTimeline(Metric.HEART,d.heart,d.range,zone,cursors,loading=loading,availability=d.readings[Metric.HEART]?.availability,large=true)
        val resting=d.readings[Metric.RESTING]
        if(resting?.availability!=Availability.UNSUPPORTED) {
            Text("Resting · ${resting?.value?.let{formatValue(Metric.RESTING,it)+" bpm"} ?: "—"}${resting?.at?.let{" · ${selectedTime(it,zone)}"} ?: ""}",color=Secondary,style=MaterialTheme.typography.bodySmall)
        }
        TextButton(onClick={onMetric(Metric.HEART)}){Text("Details")}
    }
    val metrics=layout.visible.filter { d.readings[it]?.availability != Availability.UNSUPPORTED }
    metrics.chunked(2).forEach { pair -> Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){
        pair.forEach{metric -> Panel(Modifier.weight(1f).heightIn(min=126.dp),{onMetric(metric)}){
            Text(metricTitle(metric,d.sleepOnlyRespiration),color=Secondary,style=MaterialTheme.typography.labelLarge)
            ReadingText(metric,d.readings[metric],loading,zone)
        }}
        if(pair.size==1) Spacer(Modifier.weight(1f))
    }}
    if(layout.showNight && d.readings[Metric.SLEEP]?.availability != Availability.UNSUPPORTED) Panel(Modifier.fillMaxWidth()){
        Text("Main sleep",style=MaterialTheme.typography.titleMedium)
        SleepDayContent(d,zone,sleepCursors,showAdditionalTimelines=false)
        TextButton(onClick={onMetric(Metric.SLEEP)}){Text("Details")}
    }
    if(deviceId!=null && d.readings[Metric.SLEEP]?.availability!=Availability.UNSUPPORTED)
        VitalsPanel(repository,deviceId,d.day,zone,healthRevision)
    val extra = listOf(Metric.WRIST_TEMPERATURE,Metric.PAI,Metric.INTENSITY,Metric.VO2).filter { d.readings[it]?.availability==Availability.AVAILABLE }
    if(extra.isNotEmpty()) ExpandableMeasurements("More measurements", "Recorded health and activity data") {
        extra.forEach { metric ->
            val reading=d.readings.getValue(metric)
            DataActionRow(extraMetricTitle(metric),readingCaption(metric,reading,zone,loading),value=metricValueWithUnit(metric,reading.value!!)){onMetric(metric)}
        }
    }
    TextButton(onClick=customize,modifier=Modifier.fillMaxWidth()){Text("Customize dashboard")}
}
private fun metricValueWithUnit(metric:Metric,value:Double):String = formatValue(metric,value) +
    if(metric==Metric.SLEEP || metric.unit.isBlank()) "" else " ${metric.unit}"
private fun extraMetricTitle(metric:Metric):String = if(metric==Metric.VO2) "VO₂ max estimate" else metric.title

@Composable private fun ExpandableMeasurements(title:String,subtitle:String,content:@Composable ColumnScope.()->Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    Panel(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().heightIn(min=48.dp).clickable(role=Role.Button){open=!open}.semantics{stateDescription=if(open)"Expanded" else "Collapsed"},verticalAlignment=Alignment.CenterVertically){
            Column(Modifier.weight(1f)){Text(title,style=MaterialTheme.typography.titleMedium);Text(subtitle,color=Secondary,style=MaterialTheme.typography.bodySmall)}
            Text(if(open)"Hide" else "Show",color=Sage,style=MaterialTheme.typography.labelLarge)
        }
        if(open) { HorizontalDivider(color=Line);content() }
    }
}
@Composable private fun VitalsPanel(repository:StillRepository,deviceId:String,day:LocalDate,zone:ZoneId,revision:Int) {
    key(deviceId,day,zone) { ExpandableMeasurements("Vitals","Compare your main sleep with your usual values") {
        val result by produceState<VitalsSummary?>(null,repository,deviceId,day,zone,revision) {
            value=null
            value=try { repository.loadVitals(deviceId,day,zone) } catch(e:CancellationException) { throw e } catch(_:Exception) { VitalsSummary(day,null,status=Availability.ERROR) }
        }
        // Never show a prior date's summary while a new query is starting.
        val data=result?.takeIf{it.day==day}
        if(data==null) Text("Reading recorded nights…",color=Secondary)
        else if(data.values.isEmpty()) Text(if(data.status==Availability.ERROR)"Could not read overnight data" else "No overnight measurements available for this date",color=Secondary)
        else {
            data.session?.let { Text("${sleepTime(it.from,zone)} – ${sleepTime(it.until,zone)}",color=Secondary,style=MaterialTheme.typography.bodySmall) }
            var expandedMetric by rememberSaveable { mutableStateOf<String?>(null) }
            val vitalCursors = remember(deviceId,day,zone) { mutableStateMapOf<Metric,Long>() }
            data.values.forEachIndexed { index,vital ->
                if(index>0)HorizontalDivider(color=Line)
                val expanded = expandedMetric==vital.metric.name
                Row(Modifier.fillMaxWidth().heightIn(min=48.dp).clickable(role=Role.Button) { expandedMetric=if(expanded)null else vital.metric.name }
                    .semantics { stateDescription=if(expanded)"Trend expanded" else "Trend collapsed" },verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
                    Text(vitalTitle(vital.metric),Modifier.weight(1f),style=MaterialTheme.typography.bodyMedium)
                    Text(metricValueWithUnit(vital.metric,vital.current.value),style=MaterialTheme.typography.titleMedium)
                    Icon(Icons.Outlined.KeyboardArrowRight,if(expanded)"Hide trend" else "Show trend",tint=Sage)
                }
                val typical=vital.typical
                if(typical==null) Text("Building reference · ${vital.priorNights} of $VITALS_MIN_NIGHTS required nights",color=Secondary,style=MaterialTheme.typography.bodySmall)
                else {
                    val lo=formatValue(vital.metric,typical.low);val hi=metricValueWithUnit(vital.metric,typical.high)
                    Text("${typical.relation(vital.current.value)} · Usual $lo–$hi",color=Secondary,style=MaterialTheme.typography.bodySmall)
                    if(vital.metric==Metric.WRIST_TEMPERATURE) Text("%+.1f °C vs usual median".format(vital.current.value-typical.median),color=Secondary,style=MaterialTheme.typography.bodySmall)
                    Text("${typical.nights} prior nights",color=Muted,style=MaterialTheme.typography.labelSmall)
                }
                if(vital.current.samples>0) Text("Median of ${vital.current.samples} recorded sleep samples",color=Muted,style=MaterialTheme.typography.labelSmall)
                if(expanded) {
                    val historyRange=Range(dayRange(day.minusDays(VITALS_BASELINE_DAYS),zone).from,dayRange(day,zone).until)
                    val points=remember(data,vital.metric,zone) { vitalHistory(data,vital.metric,zone) }
                    Text("Recorded nights · previous 28 days and selected day",color=Secondary,style=MaterialTheme.typography.labelSmall)
                    InteractiveTimeline(vital.metric,points,historyRange,zone,vitalCursors,calendar=true,referenceBand=typical)
                    if(typical!=null) Text("Shading: usual range for ${day.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))}; not a separate range for each earlier date.",color=Muted,style=MaterialTheme.typography.labelSmall)
                }
            }
            ReferenceMethod("Previous 28 days; at least 14 recorded nights per metric. Usual range = 10th–90th percentile. Main sleep must contain at least 3 hours asleep. The range describes past readings, not medical limits; about 20% can fall outside by construction. Sparse sensor readings may not represent a full night.")
        }
    } }
}

/** Shared touch input for time-series and sleep stage timelines. Horizontal scrubbing
 * wins horizontal drags; vertical drags still scroll the surrounding dashboard. */
@Composable private fun Modifier.scrub(axis:TimelineAxis, onTarget:(Long)->Unit):Modifier {
    val target by rememberUpdatedState(onTarget)
    return this.pointerInput(axis) {
        detectTapGestures { position -> target(axis.atFraction(position.x.toDouble()/size.width.coerceAtLeast(1))) }
    }.pointerInput(axis) {
        detectHorizontalDragGestures(onDragStart={ position -> target(axis.atFraction(position.x.toDouble()/size.width.coerceAtLeast(1))) }) { change, _ ->
            target(axis.atFraction(change.position.x.toDouble()/size.width.coerceAtLeast(1)))
            change.consume()
        }
    }
}
private fun selectedTime(at:Long,zone:ZoneId):String {
    val dateTime=Instant.ofEpochMilli(at).atZone(zone)
    return if(zone.rules.getValidOffsets(dateTime.toLocalDateTime()).size>1)
        dateTime.format(DateTimeFormatter.ofPattern("HH:mm xxx")) else time(at,zone)
}
private fun sleepTime(at:Long,zone:ZoneId) = Instant.ofEpochMilli(at).atZone(zone).format(DateTimeFormatter.ofPattern("d MMM HH:mm")) + if(zone.rules.getValidOffsets(Instant.ofEpochMilli(at).atZone(zone).toLocalDateTime()).size>1) " ${Instant.ofEpochMilli(at).atZone(zone).offset}" else ""
private fun historyTitle(metric:Metric,sleepOnlyRespiration:Boolean=false)=when(metric){Metric.VO2->"VO₂ max estimate";Metric.HEART->"Average heart rate";Metric.STRESS->"Stress · latest daily";else->metricTitle(metric,sleepOnlyRespiration)}
@Composable private fun InteractiveTimeline(metric:Metric,points:List<Point>,range:Range,zone:ZoneId,cursors:MutableMap<Metric,Long>,
    calendar:Boolean=false,loading:Boolean=false,availability:Availability?=null,large:Boolean=false,expanded:Boolean=false,historyToday:LocalDate?=null, referenceBand:TypicalRange?=null){
    val axis=remember(range,calendar,zone){TimelineAxis(range,if(calendar)zone else null)}
    val samples=remember(points,range){timelinePoints(points,range)}
    val target=cursors[metric]?.takeIf { it in range }
    fun setTarget(value:Long?) { if(value==null) cursors.remove(metric) else cursors[metric]=value }
    val selected=target?.let{selectTimelinePoint(samples,axis,it,if(metric==Metric.HEART)10*60_000L else 30*60_000L)}
    val point=if(selected==null)samples.lastOrNull() else selected.point
    val at=selected?.at ?: point?.at
    val selectedDate=at?.let{Instant.ofEpochMilli(it).atZone(zone).toLocalDate()}
    val future=calendar && selectedDate!=null && historyToday!=null && selectedDate>historyToday
    val dateCaption=when{
        future -> "${selectedDate!!.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))} · Future date"
        at==null -> if(loading)"Reading local data…" else availability?.label ?: "No recorded values"
        calendar -> selectedDate!!.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)) + if(selectedDate==historyToday)" · Today (partial)" else ""
        else -> selectedTime(at,zone) + if(selected==null)" · Latest recorded" else if(point!=null)" · Recorded" else ""
    }
    val caption=if(at!=null && point==null && !future) "$dateCaption · ${availability?.takeIf{it!=Availability.AVAILABLE}?.label ?: "No recorded value"}" else dateCaption
    Row(Modifier.fillMaxWidth().heightIn(min=48.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(5.dp)){
        Text(point?.value?.let{formatValue(metric,it)} ?: "—",style=if(large)largeValueStyle else valueStyle,color=TextGreen)
        if(metric!=Metric.SLEEP && metric!=Metric.STEPS && metric.unit.isNotBlank())Text(metric.unit,color=Secondary,style=MaterialTheme.typography.labelMedium)
        if(target!=null){Spacer(Modifier.weight(1f));TextButton(onClick={setTarget(null)}){Text("Latest")}}
    }
    Text(caption,color=Secondary,style=MaterialTheme.typography.bodySmall)
    if(samples.isEmpty() && !calendar){Box(Modifier.fillMaxWidth().height(80.dp).background(Forest,RoundedCornerShape(10.dp)),contentAlignment=Alignment.Center){Text(if(loading) "Reading local data…" else availability?.takeIf { it!=Availability.AVAILABLE }?.label ?: "No recorded values",color=Secondary)};return}
    val bars=calendar && metric in listOf(Metric.STEPS,Metric.SLEEP,Metric.INTENSITY)
    val segments=remember(samples,axis,bars){if(calendar)calendarSegments(samples,axis) else chartSegments(samples,range,5*60_000L)}
    val low=minOf(samples.minOfOrNull{it.value} ?: 0.0,referenceBand?.low ?: Double.POSITIVE_INFINITY);val high=maxOf(samples.maxOfOrNull{it.value} ?: 1.0,referenceBand?.high ?: Double.NEGATIVE_INFINITY)
    val pad=((high-low)*.12).coerceAtLeast(1.0);val ymin=if(bars||metric in listOf(Metric.STRESS,Metric.SLEEP_SCORE))0.0 else low-pad;val ymax=if(metric in listOf(Metric.STRESS,Metric.SLEEP_SCORE))100.0 else if(bars)high.coerceAtLeast(1.0)*1.08 else high+pad
    fun move(delta:Int):Boolean {
        if(calendar){val index=at?.let(axis::index) ?: (axis.days-1);val next=(index+delta).coerceIn(0,axis.days-1);if(next==index)return false;setTarget(dayRange(axis.dayAt(next),zone).from);return true}
        val next=if(delta<0)samples.lastOrNull{it.at < (at ?: Long.MAX_VALUE)} else samples.firstOrNull{it.at > (at ?: Long.MIN_VALUE)}
        if(next==null)return false;setTarget(next.at);return true
    }
    Canvas(Modifier.fillMaxWidth().height(if(expanded)170.dp else if(calendar)100.dp else 112.dp)
        .semantics{
            contentDescription="${metric.title} timeline. Swipe horizontally or use previous and next measurement actions."
            stateDescription="${point?.value?.let{formatValue(metric,it)} ?: "No recorded value"} ${metric.unit}, $caption"
            customActions=listOf(CustomAccessibilityAction("Previous measurement"){move(-1)},CustomAccessibilityAction("Next measurement"){move(1)},CustomAccessibilityAction("Latest recorded"){setTarget(null);true})
        }.scrub(axis){setTarget(selectTimelinePoint(samples,axis,it,if(metric==Metric.HEART)10*60_000L else 30*60_000L).at)}){
        val w=size.width;val h=size.height
        fun pos(p:Point)=Offset((axis.fraction(p.at)*w).toFloat().coerceIn(0f,w),((ymax-p.value)/(ymax-ymin)*h).toFloat().coerceIn(0f,h))
        for(i in 0..3){val y=h*i/3f;drawLine(Line,Offset(0f,y),Offset(w,y),1.dp.toPx())}
        referenceBand?.let { band ->
            val top=((ymax-band.high)/(ymax-ymin)*h).toFloat().coerceIn(0f,h)
            val bottom=((ymax-band.low)/(ymax-ymin)*h).toFloat().coerceIn(0f,h)
            if(bottom>top) drawRect(Sage.copy(alpha=.16f),Offset(0f,top),Size(w,bottom-top))
            else drawLine(Sage.copy(alpha=.45f),Offset(0f,top),Offset(w,top),1.dp.toPx())
        }
        if(bars){val width=(w/axis.days*.66f).coerceAtLeast(.5f);samples.forEach{p->val q=pos(p);val barHeight=(h-q.y).coerceAtLeast(1.dp.toPx());drawRect(if(p==point)TextGreen else ChartGreen,Offset(q.x-width/2,h-barHeight),Size(width,barHeight))}}
        else segments.forEach{segment->
            if(segment.size>1){val path=Path();val p=pos(segment.first());path.moveTo(p.x,p.y);segment.drop(1).forEach{val q=pos(it);path.lineTo(q.x,q.y)};drawPath(path,ChartGreen,style=Stroke(1.7.dp.toPx()))}
            else drawCircle(ChartGreen,2.4.dp.toPx(),pos(segment.first()))
        }
        if(at!=null){val x=(axis.fraction(at)*w).toFloat().coerceIn(0f,w);drawLine(TextGreen.copy(alpha=.65f),Offset(x,0f),Offset(x,h),1.dp.toPx());if(point!=null&&!bars){drawCircle(ChartGreen.copy(alpha=.3f),6.dp.toPx(),pos(point));drawCircle(TextGreen,3.dp.toPx(),pos(point))}}
    }
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){
        if(calendar){
            val ticks=if(axis.days==7)(0 until 7).toList() else listOf(0,axis.days/2,axis.days-1)
            ticks.forEach{ i -> Text(axis.dayAt(i).format(DateTimeFormatter.ofPattern(if(axis.days==7)"EEE" else "d MMM")),modifier=if(axis.days==7)Modifier.weight(1f) else Modifier,textAlign=TextAlign.Center,color=Muted,style=MaterialTheme.typography.labelSmall) }
        }else (0..4).forEach{i->Text(if(i==4)"24:00" else Instant.ofEpochMilli(range.from+(range.until-range.from)*i/4).atZone(zone).format(DateTimeFormatter.ofPattern("HH:mm")),color=Muted,style=MaterialTheme.typography.labelSmall)}
    }
    if(expanded) {
        val stats=if(calendar && historyToday!=null) samples.filter { Instant.ofEpochMilli(it.at).atZone(zone).toLocalDate()<historyToday } else samples
        if(stats.isNotEmpty()) Text("Min ${formatValue(metric,stats.minOf{it.value})} · Max ${formatValue(metric,stats.maxOf{it.value})} · ${stats.size} ${if(calendar)"recorded complete days" else "samples"}",color=Secondary,style=MaterialTheme.typography.labelSmall)
    }
}
/** Main sleep is the longest recorded session, not necessarily overnight or a scheduled bedtime. */
@Composable private fun SleepDayContent(daily:Daily,zone:ZoneId,cursors:MutableMap<Long,Long>,showAdditionalTimelines:Boolean){
    val main=daily.sleep
    if(main==null){Text(when(daily.readings[Metric.SLEEP]?.availability) {
        Availability.ERROR -> "Could not read sleep data"
        Availability.UNSUPPORTED -> "Sleep not supported"
        Availability.UNVERIFIED -> "Sleep availability not verified"
        else -> "No sleep recorded"
    },color=Secondary,style=MaterialTheme.typography.bodySmall);return}
    Text(formatValue(Metric.SLEEP,main.asleepMillis/60_000.0),style=valueStyle,color=TextGreen)
    SleepTimeline(main,zone,cursors)
    daily.readings[Metric.SLEEP_SCORE]?.takeIf{it.availability==Availability.AVAILABLE}?.let { reading ->
        Text("Sleep score · ${formatValue(Metric.SLEEP_SCORE,reading.value!!)} /100 · Watch estimate",color=Secondary,style=MaterialTheme.typography.bodySmall)
    }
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
            if(showAdditionalTimelines){key(session.from,session.until,index){SleepTimeline(session,zone,cursors)}}
        }
    }
}
@Composable private fun SleepTimeline(sleep:SleepSummary,zone:ZoneId,cursors:MutableMap<Long,Long>){
    val axis=remember(sleep.from,sleep.until){TimelineAxis(Range(sleep.from,sleep.until))}
    val target=cursors[sleep.from]?.takeIf { it >= sleep.from && it < sleep.until }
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
    }.scrub(axis){setTarget(it)}){
        val row=size.height/(if(sleep.segments.any{it.stage==SleepStage.UNCLASSIFIED})5f else 4f)
        sleep.segments.forEach{seg->val x=(axis.fraction(seg.from)*size.width).toFloat();val end=(axis.fraction(seg.until)*size.width).toFloat();drawRect(stageColor(seg.stage),Offset(x,seg.stage.ordinal*row),Size((end-x).coerceAtLeast(0f),row-2.dp.toPx()))}
        target?.let{val x=(axis.fraction(it)*size.width).toFloat();drawLine(TextGreen,Offset(x,0f),Offset(x,size.height),1.dp.toPx())}
    }
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){Text(time(sleep.from,zone),color=Muted);Text(time(sleep.until,zone),color=Muted)}
    if(target!=null)TextButton(onClick={setTarget(null)}){Text("Clear selection")}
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
@Composable private fun History(trends:List<Trend>,day:LocalDate,today:LocalDate,period:Period,onPeriod:(Period)->Unit,onShift:(Long)->Unit,onCurrent:()->Unit,zone:ZoneId,loading:Boolean,sleepOnlyRespiration:Boolean,cursors:MutableMap<Metric,Long>,onWorkouts:()->Unit,onMetric:(Metric)->Unit){
    Heading("Your trends.")
    Row(Modifier.fillMaxWidth().background(SurfaceGreen,RoundedCornerShape(16.dp)).padding(4.dp),horizontalArrangement=Arrangement.spacedBy(4.dp)){
        Period.entries.forEach{p-> FilterChip(selected=p==period,onClick={onPeriod(p)},label={Text(p.label)},modifier=Modifier.weight(1f),border=null,colors=FilterChipDefaults.filterChipColors(containerColor=SurfaceGreen,labelColor=Secondary,selectedContainerColor=Line,selectedLabelColor=TextGreen))}
    }
    val current=periodStart(day,period)==periodStart(today,period)
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
        IconButton(onClick={onShift(-1)}){Icon(Icons.Outlined.KeyboardArrowLeft,"Previous ${period.label.lowercase()}",tint=Secondary)}
        Text(periodLabel(day,period),Modifier.weight(1f),color=TextGreen,style=MaterialTheme.typography.bodyMedium)
        IconButton(onClick={onShift(1)},enabled=!current){Icon(Icons.Outlined.KeyboardArrowRight,"Next ${period.label.lowercase()}",tint=if(current)Line else Secondary)}
        if(!current)TextButton(onClick=onCurrent){Text("Current")}
    }
    Panel(Modifier.fillMaxWidth(),onClick=onWorkouts){
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
            Column(Modifier.weight(1f)){Text("Workouts",style=MaterialTheme.typography.titleMedium);Text("Recorded sessions in this period",color=Secondary,style=MaterialTheme.typography.bodySmall)}
            Icon(Icons.Outlined.KeyboardArrowRight,"Open workout history",tint=Sage)
        }
    }
    listOf(Metric.RESTING,Metric.HRV,Metric.SLEEP,Metric.HEART,Metric.STEPS,Metric.OXYGEN,Metric.RESPIRATION,Metric.STRESS).filter{metric->trends.find{it.metric==metric}?.availability!=Availability.UNSUPPORTED}.forEach{metric->
        val trend=trends.find{it.metric==metric}
        Panel(Modifier.fillMaxWidth()){
            Text(historyTitle(metric,sleepOnlyRespiration),color=Secondary,style=MaterialTheme.typography.titleSmall)
            InteractiveTimeline(metric,trend?.readings.orEmpty(),periodRange(day,period,zone),zone,cursors,calendar=true,loading=loading,availability=trend?.availability,historyToday=today)
            TextButton(onClick={onMetric(metric)}){Text("Details")}
        }
    }
    val categories=listOf("Sleep & temperature" to listOf(Metric.SLEEP_SCORE,Metric.WRIST_TEMPERATURE),
        "Fitness & activity" to listOf(Metric.VO2,Metric.PAI,Metric.INTENSITY))
    categories.forEach { (title,metrics) ->
        val recorded=metrics.mapNotNull { metric -> trends.find{it.metric==metric && it.availability==Availability.AVAILABLE && it.readings.isNotEmpty()} }
        if(recorded.isNotEmpty()) key(title){ ExpandableMeasurements(title,"${recorded.size} recorded metrics") {
            recorded.forEachIndexed { index,trend ->
                if(index>0)HorizontalDivider(color=Line)
                Text(extraMetricTitle(trend.metric),color=Secondary,style=MaterialTheme.typography.titleSmall)
                InteractiveTimeline(trend.metric,trend.readings,periodRange(day,period,zone),zone,cursors,calendar=true,loading=loading,availability=trend.availability,historyToday=today)
                TextButton(onClick={onMetric(trend.metric)}){Text("Details")}
            }
        } }
    }

}
@Composable private fun WeatherPanel(weather: LocalWeather?, watch: Watch?, busy: Boolean,
    acceptsWeather: Boolean, setAcceptsWeather: (Boolean) -> Unit, fahrenheit: Boolean,
    setFahrenheit: (Boolean) -> Unit, sendWeather: () -> Unit) {
    var help by rememberSaveable { mutableStateOf(false) }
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
            Text("No forecast received yet.", color=Secondary)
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
        Row(verticalAlignment=Alignment.CenterVertically) {
            Text("Display units",Modifier.weight(1f),color=Secondary)
            FilterChip(selected=!fahrenheit,onClick={setFahrenheit(false)},label={Text("°C")})
            Spacer(Modifier.width(8.dp))
            FilterChip(selected=fahrenheit,onClick={setFahrenheit(true)},label={Text("°F")})
        }
        OutlinedButton(onClick=sendWeather,enabled=watch?.canSendWeather==true && !busy && freshness==WeatherFreshness.CURRENT && weather?.celsius!=null,modifier=Modifier.fillMaxWidth()){Text("Send cached weather to watch")}
        TextButton(onClick={help=true}){Text("Set up Breezy Weather")}
    }
    if(help) AlertDialog(onDismissRequest={help=false},title={Text("Local weather setup")},text={Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)) {
        Text("1. Enable Receive local weather here.")
        Text("2. In Breezy Weather, enable Gadgetbridge data sharing (usually Settings → External modules, or Data sharing). Refresh your forecast.")
        Text("3. Choose still. or org.still.companion if your provider offers a target selector. Check that the cache timestamp changes, then check the watch.")
        Text("If the provider only targets the original Gadgetbridge package, it must be updated to discover compatible receivers or target this app explicitly. An installed app cannot intercept intents addressed to another package.")
        Text("The generic receiver accepts compatible broadcasts from local apps; the sender is not authenticated. Breezy Weather may use internet/location access separately. No health data is sent back by this receiver. Turning intake off blocks new generic broadcasts; existing cache and other legacy weather integrations remain. The timestamp may be receipt time if the provider omitted it.", color=Secondary)
    }},confirmButton={TextButton(onClick={help=false}){Text("Done")}})
}

@Composable private fun Device(
    snapshot: Snapshot?, selectedId: String?, section: DeviceSection?, navigate: (DeviceSection?) -> Unit,
    loading: Boolean, statusReady: Boolean, statusError: Boolean, pending: ConnectionRequest?, zone: ZoneId,
    select: (String) -> Unit, refresh: () -> Unit, sync: () -> Unit, reconnect: () -> Unit,
    legacy: (() -> Unit)?, busy: Boolean, openPair: () -> Unit, openSettings: (String, DeviceShortcut?) -> Unit,
    openPhoneSettings: (PhoneSettingsAction) -> Unit, openData: () -> Unit, openAppSettings: () -> Unit, openProfile: () -> Unit,
    openChannel: () -> Unit, openWatchAction: (String, WatchAction) -> Unit, customize: () -> Unit,
    openPermissions: () -> Unit, openNotificationAccess: () -> Unit, export: (Watch) -> Unit,
    disconnect: () -> Unit, forget: (Watch) -> Unit, acceptsWeather: Boolean, setAcceptsWeather: (Boolean) -> Unit,
    fahrenheit: Boolean, setFahrenheit: (Boolean) -> Unit, sendWeather: () -> Unit, onSetting: (WatchPreference) -> Unit
) {
    val watch = snapshot?.selected
    val connectionReady = statusReady && !busy
    val ready = connectionReady && !loading
    if (section == null) {
        Heading("Your watch.")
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
                DevicePrimary.SYNC -> Button(onClick = sync, enabled = connectionReady, modifier = Modifier.fillMaxWidth()) { Text("Sync now") }
                DevicePrimary.RECONNECT -> Button(onClick = reconnect, enabled = connectionReady, modifier = Modifier.fillMaxWidth()) { Text("Reconnect") }
                DevicePrimary.NONE -> Unit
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
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { navigate(null) }) { Icon(Icons.Outlined.KeyboardArrowLeft, "Back to Device", tint = Sage) }
        Text(section.title, Modifier.weight(1f), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Medium)
    }
    if (section == DeviceSection.INTEGRATIONS) {
        WeatherPanel(snapshot?.weather, watch, !ready, acceptsWeather, setAcceptsWeather, fahrenheit, setFahrenheit, sendWeather)
    }
    val settings = snapshot?.settings.orEmpty().filter { it.setting.group == section.title }
    val rows = buildList<DeviceRow> {
        settings.forEach { item ->
            add(DeviceRow(item.setting.title, item.requestState ?: if (item.editable) null else "Not editable now", enabled = item.editable && ready, value = item.displayValue) { onSetting(item) })
        }
        WatchAction.entries.filter { it.group == section.title && it in watch?.actions.orEmpty() }.forEach { action ->
            add(DeviceRow(action.title, enabled = ready) { watch?.let { openWatchAction(it.id, action) } })
        }
        DeviceShortcut.entries.filter { it.section == section && it in snapshot?.shortcuts.orEmpty() }.forEach { shortcut ->
            add(DeviceRow(shortcut.title, enabled = ready) { watch?.let { openSettings(it.id, shortcut) } })
        }
        PhoneSettingsAction.entries.filter { it.section == section }.forEach { action ->
            add(DeviceRow(action.title) { openPhoneSettings(action) })
        }
        when (section) {
            DeviceSection.WATCH -> add(DeviceRow("All watch settings", enabled = watch != null && ready) { watch?.let { openSettings(it.id, null) } })
            DeviceSection.HEALTH, DeviceSection.EVERYDAY, DeviceSection.INTEGRATIONS -> Unit
            DeviceSection.NOTIFICATIONS -> {
                add(DeviceRow("Notification access") { openNotificationAccess() })
                add(DeviceRow("Connection notification") { openChannel() })
            }
            DeviceSection.DATA -> {
                add(DeviceRow("Export health data", "CSV / JSON", enabled = watch != null && ready) { watch?.let(export) })
                add(DeviceRow("Backup & restore", "Local backup files") { openData() })
            }
            DeviceSection.APP -> {
                add(DeviceRow("Profile", "Optional fitness and sleep references") { openProfile() })
                add(DeviceRow("Customize dashboard") { customize() })
                add(DeviceRow("Permissions", "Android app settings") { openPermissions() })
                add(DeviceRow("All app settings") { openAppSettings() })
            }
            DeviceSection.ADVANCED -> {
                add(DeviceRow("Pair another device", enabled = !busy) { openPair() })
                add(DeviceRow("Refresh local status", enabled = !loading && !busy) { refresh() })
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
            else if (snapshot?.shortcuts.orEmpty().none { it.section == section }) Text("More options are in Watch → All watch settings.", color = Secondary, style = MaterialTheme.typography.bodySmall)
        }
    }
}
@Composable private fun SettingsPanel(content: @Composable ColumnScope.() -> Unit) {
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), color = SurfaceGreen, contentColor = TextGreen) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), content = content)
    }
}
private data class DeviceRow(val title: String, val subtitle: String? = null, val enabled: Boolean = true,
    val destructive: Boolean = false, val value: String? = null, val action: () -> Unit)
@Composable private fun DataActionRow(title:String, subtitle:String?=null, enabled:Boolean=true, destructive:Boolean=false, value:String?=null, action:()->Unit) {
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
@Composable private fun MetricDetail(metric:Metric,daily:Daily,trends:List<Trend>,zone:ZoneId,history:Boolean,historyRange:Range,today:LocalDate,loading:Boolean,cursors:MutableMap<Metric,Long>,sleepCursors:MutableMap<Long,Long>,profile:ReferenceProfile,openProfile:()->Unit,dismiss:()->Unit){
    val reading=daily.readings[metric]; val trend=trends.find{it.metric==metric}
    AlertDialog(onDismissRequest=dismiss,title={Text(if(history)historyTitle(metric,daily.sleepOnlyRespiration) else metricTitle(metric,daily.sleepOnlyRespiration))},text={Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(10.dp)){
        if(history){
            InteractiveTimeline(metric,trend?.readings.orEmpty(),historyRange,zone,cursors,calendar=true,loading=loading,availability=trend?.availability,expanded=true,historyToday=today)
            trend?.source?.let{Text(it,color=Secondary)}
        }else{
            val samples=if(metric==Metric.HEART)daily.heart else daily.series[metric].orEmpty()
            if(samples.isNotEmpty())InteractiveTimeline(metric,samples,daily.range,zone,cursors,loading=loading,availability=reading?.availability,expanded=true)
            else{ReadingText(metric,reading,loading,zone)}
            reading?.source?.let{Text("Source: $it",color=Secondary)}
            if(metric==Metric.SLEEP){Text("Main sleep",style=MaterialTheme.typography.titleMedium);SleepDayContent(daily,zone,sleepCursors,showAdditionalTimelines=true)}
        }
        val referenceRange=if(history)historyRange else daily.range
        val referencePoints=if(history)trend?.readings.orEmpty() else daily.series[metric].orEmpty()
        val clean=timelinePoints(referencePoints,referenceRange)
        val selected=cursors[metric]?.takeIf{it in referenceRange}?.let { selectTimelinePoint(clean,TimelineAxis(referenceRange,if(history)zone else null),it,30*60_000L) }
        val observed=if(selected==null)clean.lastOrNull() else selected.point
        val referenceDate=(selected?.at ?: observed?.at ?: if(!history)reading?.at else null)?.let{Instant.ofEpochMilli(it).atZone(zone).toLocalDate()} ?: if(history)null else daily.day
        val hasValue=if(selected!=null||history||clean.isNotEmpty())observed!=null else reading?.availability==Availability.AVAILABLE
        EvidenceContext(metric,profile,referenceDate?.takeIf{it<=today},hasValue,openProfile)
    }},confirmButton={TextButton(onClick=dismiss){Text("Close")}})
}

/** A bounded, period-scoped list. Track files are read only when a session is opened. */
@Composable private fun WorkoutBrowser(repository:StillRepository, deviceId:String, range:Range, label:String, zone:ZoneId, openFullWorkout:(String,Long)->Unit, dismiss:()->Unit) {
    key(deviceId,range) {
        var page by remember { mutableIntStateOf(0) }
        var opened by remember { mutableStateOf<Long?>(null) }
        var retry by remember { mutableIntStateOf(0) }
        val result = key(page,retry) {
            var value by remember { mutableStateOf<WorkoutPage?>(null) }
            LaunchedEffect(repository,deviceId,range,page,retry) {
                try { value=repository.loadWorkoutPage(deviceId,range,page) }
                catch(e:CancellationException){throw e}
                catch(_:Exception){value=WorkoutPage(emptyList(),false,Availability.ERROR)}
            }
            value
        }
        val id = opened
        if(id != null) {
            key(id,retry) {
                var detail by remember { mutableStateOf<WorkoutDetail?>(null) }
                var loading by remember { mutableStateOf(true) }
                LaunchedEffect(repository,deviceId,id,retry) {
                    try { detail=repository.loadWorkout(deviceId,id)?.takeIf{it.record.start in range} }
                    catch(e:CancellationException){throw e}
                    catch(_:Exception){detail=null}
                    finally {loading=false}
                }
                AlertDialog(onDismissRequest={opened=null},title={Text(detail?.record?.title ?: "Workout")},text={
                    Column(Modifier.heightIn(max=480.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(12.dp)) {
                        val d=detail
                        if(loading) { LinearProgressIndicator(Modifier.fillMaxWidth()); Text("Reading recorded workout…",color=Secondary) }
                        else if(d==null){Text("This workout is unavailable.",color=Secondary);TextButton(onClick={retry++}){Text("Retry")}}
                        else {
                            WorkoutDetailContent(d,zone)
                            TextButton(onClick={dismiss();openFullWorkout(deviceId,d.record.id)}){Text("Full workout details")}
                        }
                    }
                },confirmButton={TextButton(onClick={opened=null}){Text("Back to workouts")}},dismissButton={TextButton(onClick=dismiss){Text("Close")}})
            }
        } else AlertDialog(onDismissRequest=dismiss,title={Text("Workouts")},text={
            Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
                Text(label,color=Secondary,style=MaterialTheme.typography.titleSmall)
                when {
                    result==null -> { LinearProgressIndicator(Modifier.fillMaxWidth()); Text("Reading workout history…",color=Secondary) }
                    result.availability==Availability.ERROR -> {Text("Some workout records could not be read.",color=Secondary);TextButton(onClick={retry++}){Text("Retry")}}
                    result.records.isEmpty() -> Text(result.availability.label,color=Secondary)
                }
                if(result!=null) {
                    if(result.skipped>0 && result.availability!=Availability.ERROR)Text("${result.skipped} incomplete workout records omitted.",color=Secondary,style=MaterialTheme.typography.bodySmall)
                    key(page){Column(Modifier.heightIn(max=340.dp).verticalScroll(rememberScrollState())) {
                        result.records.forEach { record ->
                            Row(Modifier.fillMaxWidth().heightIn(min=64.dp).clickable { opened=record.id }.padding(vertical=10.dp),verticalAlignment=Alignment.CenterVertically){
                                Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(4.dp)) {
                                    Text(record.title,color=TextGreen,style=MaterialTheme.typography.titleSmall)
                                    Text("${sleepTime(record.start,zone)} · ${workoutElapsed(record.elapsedMs)} elapsed",color=Secondary,style=MaterialTheme.typography.bodySmall)
                                }
                                Icon(Icons.Outlined.KeyboardArrowRight,"Open workout",tint=Sage)
                            }
                            HorizontalDivider(color=Line)
                        }
                    }}
                    if(page>0 || result.more)Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.SpaceBetween){
                        TextButton(onClick={page--},enabled=page>0){Text("Previous")};Text("Page ${page+1}",color=Secondary);TextButton(onClick={page++},enabled=result.more&&page<10_000){Text("Next")}
                    }
                }
            }
        },confirmButton={TextButton(onClick=dismiss){Text("Close")}})
    }
}

@Composable private fun WorkoutDetailContent(detail:WorkoutDetail, zone:ZoneId) {
    val record=detail.record
    Text("${sleepTime(record.start,zone)} – ${sleepTime(record.end,zone)}",color=Secondary,style=MaterialTheme.typography.bodySmall)
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f)) { Text("Elapsed time",color=Secondary,style=MaterialTheme.typography.labelSmall);Text(workoutElapsed(record.elapsedMs),style=MaterialTheme.typography.headlineSmall) }
        detail.distanceMeters?.let { distance -> Column(Modifier.weight(1f)){Text("Recorded distance",color=Secondary,style=MaterialTheme.typography.labelSmall);Text("%.2f km".format(distance/1000),style=MaterialTheme.typography.headlineSmall)} }
    }
    detail.activeSeconds?.let { Text("Recorded active time · ${workoutElapsed((it*1000).toLong())}",color=Secondary,style=MaterialTheme.typography.bodySmall) }
    detail.averageHeartRate?.let { Text("Recorded average heart rate · ${WorkoutField.HEART.format(it)} bpm",color=Secondary,style=MaterialTheme.typography.bodySmall) }
    if(detail.extra.isNotEmpty()) ExpandableMeasurements("Workout statistics","Recorded estimates and totals") {
        detail.extra.forEach { (field,value) ->
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp),verticalAlignment=Alignment.CenterVertically){
                Text(field.title,Modifier.weight(1f),color=Secondary,style=MaterialTheme.typography.bodyMedium)
                Text(field.display(value),style=MaterialTheme.typography.bodyMedium)
            }
        }
        Text("Training effect, load and VO₂ max are watch estimates, not clinical measurements.",color=Muted,style=MaterialTheme.typography.labelSmall)
    }
    if(detail.frames.isEmpty()) {
        Text(when(detail.availability){Availability.ERROR->"Could not read the recorded track.";Availability.UNVERIFIED->"Track is too large for this view.";else->"No supported timeline samples recorded."},color=Secondary)
        Text("Open full workout details for additional recorded fields and original tools.",color=Secondary,style=MaterialTheme.typography.bodySmall)
        return
    }
    val frames=detail.frames
    val recordedFrames=remember(frames){frames.filter{it.values.isNotEmpty()}}
    val range=remember(record){record.range}
    val axis=remember(range){TimelineAxis(range)}
    val fields=detail.charts.keys
    var selection by remember(record,frames){mutableStateOf(WorkoutSelection(recordedFrames.last().at,recordedFrames.last()))}
    fun move(delta:Int):Boolean {
        val next=adjacentWorkoutFrame(recordedFrames,selection.at,delta)
        if(next==null)return false
        selection=WorkoutSelection(next.at,next);return true
    }
    HorizontalDivider(color=Line)
    Text("Inspect workout",style=MaterialTheme.typography.titleMedium)
    val stamp=Instant.ofEpochMilli(selection.at).atZone(zone).format(DateTimeFormatter.ofPattern("d MMM HH:mm:ss XXX"))
    Text("${workoutElapsed(selection.at-record.start)} elapsed · $stamp",color=Secondary,style=MaterialTheme.typography.bodySmall)
    if(selection.frame==null)Text("No recorded samples at this time",color=Secondary,style=MaterialTheme.typography.bodySmall)
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
        IconButton(onClick={move(-1)},enabled=selection.at>recordedFrames.first().at){Icon(Icons.Outlined.KeyboardArrowLeft,"Previous recorded point")}
        IconButton(onClick={move(1)},enabled=selection.at<recordedFrames.last().at){Icon(Icons.Outlined.KeyboardArrowRight,"Next recorded point")}
        Spacer(Modifier.weight(1f));TextButton(onClick={selection=WorkoutSelection(recordedFrames.last().at,recordedFrames.last())}){Text("Latest")}
    }
    fields.forEach { field ->
        val value=selection.frame?.values?.get(field)
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){Text(field.title,color=Secondary,style=MaterialTheme.typography.titleSmall);Text(workoutElapsed(selection.at-record.start),color=Secondary,style=MaterialTheme.typography.labelSmall)}
        Text(value?.let{"${field.format(it)} ${field.unit}"} ?: "— · No sample",style=MaterialTheme.typography.headlineSmall,color=TextGreen)
        val chart=detail.charts.getValue(field)
        val segments=chart.segments
        val limits=chart.min to chart.max
        val pad=((limits.second-limits.first)*.12).coerceAtLeast(if(field==WorkoutField.SPEED)0.1 else 1.0)
        val low=if(field==WorkoutField.SPEED)0.0 else limits.first-pad
        val high=limits.second+pad
        Canvas(Modifier.fillMaxWidth().height(104.dp).semantics {
            contentDescription="${field.title} workout timeline; selection shared across all charts"
            stateDescription="${value?.let{field.format(it)+" "+field.unit} ?: "No sample"}, $stamp"
            customActions=listOf(CustomAccessibilityAction("Previous recorded point"){move(-1)},CustomAccessibilityAction("Next recorded point"){move(1)},CustomAccessibilityAction("Latest recorded"){selection=WorkoutSelection(recordedFrames.last().at,recordedFrames.last());true})
        }.scrub(axis){selection=selectWorkoutFrame(frames,range,it)}) {
            val w=size.width;val h=size.height
            fun pos(at:Long,v:Double)=Offset((axis.fraction(at)*w).toFloat().coerceIn(0f,w),((high-v)/(high-low)*h).toFloat().coerceIn(0f,h))
            for(i in 0..3){val y=h*i/3f;drawLine(Line,Offset(0f,y),Offset(w,y),1.dp.toPx())}
            segments.forEach { segment ->
                if(segment.size==1)drawCircle(ChartGreen,2.4.dp.toPx(),pos(segment.first().at,segment.first().value))
                else {val path=Path();val first=pos(segment.first().at,segment.first().value);path.moveTo(first.x,first.y);segment.drop(1).forEach{val p=pos(it.at,it.value);path.lineTo(p.x,p.y)};drawPath(path,ChartGreen,style=Stroke(1.7.dp.toPx()))}
            }
            val x=(axis.fraction(selection.at)*w).toFloat().coerceIn(0f,w);drawLine(TextGreen.copy(alpha=.65f),Offset(x,0f),Offset(x,h),1.dp.toPx())
            value?.let{drawCircle(TextGreen,3.5.dp.toPx(),pos(selection.at,it))}
        }
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){(0..2).forEach{i->Text(workoutElapsed(record.elapsedMs*i/2),color=Muted,style=MaterialTheme.typography.labelSmall)}}
    }
    Text("Recorded track samples · same timestamp across charts; gaps and unavailable values are not estimated.",color=Secondary,style=MaterialTheme.typography.bodySmall)
}
