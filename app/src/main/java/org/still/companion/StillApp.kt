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
import androidx.compose.material.icons.outlined.KeyboardArrowDown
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
private data class LoadState(val request: Request? = null, val snapshot: Snapshot? = null, val loading: Boolean = true, val error: Boolean = false)

@Composable
fun StillApp(repository: StillRepository, openLegacy: (() -> Unit)?, changes: StateFlow<Int>, weatherUpdates: StateFlow<Long>,
             openPair: () -> Unit, openSettings: (String) -> Unit, openData: () -> Unit,
             openAppSettings: () -> Unit, openChannel: () -> Unit, openWatchAction: (String, WatchAction) -> Unit,
             preferences: StillUiPreferences,
             openPermissions: () -> Unit, openNotificationAccess: () -> Unit, forgetWatch: (Watch, Boolean) -> Unit) {
    MaterialTheme(colorScheme = scheme) {
        var layout by remember { mutableStateOf(preferences.dashboard()) }
        var acceptsWeather by remember { mutableStateOf(preferences.acceptsWeather()) }
        var fahrenheit by remember { mutableStateOf(preferences.fahrenheit()) }
        var dashboardOpen by remember { mutableStateOf(false) }
        var exportWatch by remember { mutableStateOf<Watch?>(null) }
        var forgetTarget by remember { mutableStateOf<Watch?>(null) }
        var backupWarning by remember { mutableStateOf(false) }
        var tab by rememberSaveable { mutableStateOf(Tab.TODAY.name) }
        // Null anchors follow the local current day/period, including midnight and zone changes.
        var dayText by rememberSaveable { mutableStateOf<String?>(null) }
        var historyText by rememberSaveable { mutableStateOf<String?>(null) }
        var calendarClock by remember { mutableStateOf(ZoneId.systemDefault().let { LocalDate.now(it) to it }) }
        var periodText by rememberSaveable { mutableStateOf(Period.WEEK.name) }
        // Device identifiers stay only in this activity's memory, not in saved-state bundles.
        var selectedId by remember { mutableStateOf<String?>(null) }
        var revision by remember { mutableIntStateOf(0) }
        var detail by remember { mutableStateOf<Metric?>(null) }
        var message by remember { mutableStateOf<String?>(null) }
        var actionRunning by remember { mutableStateOf(false) }
        var pendingSetting by remember { mutableStateOf<Pair<String,WatchPreference>?>(null) }
        val (today, zone) = calendarClock
        val day = dayText?.let(LocalDate::parse)?.coerceAtMost(today) ?: today
        val period = Period.valueOf(periodText)
        val historyDay = historyText?.let(LocalDate::parse)?.coerceAtMost(today) ?: today
        val req = Request(selectedId,if(tab==Tab.HISTORY.name) historyDay else day,period,zone,activityHistory=tab==Tab.HISTORY.name,deviceOnly=tab==Tab.DEVICE.name)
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
        // Coalesce bursts of backend broadcasts; reload from the local database, never from a network.
        LaunchedEffect(changes) {
            changes.collectLatest { delay(600); revision++ }
        }
        // Weather is a separate local cache; only the Device view needs to reload when it changes.
        LaunchedEffect(weatherUpdates, tab) {
            if (tab == Tab.DEVICE.name) weatherUpdates.collectLatest { delay(250); revision++ }
        }
        LaunchedEffect(repository,req,revision) {
            flow.value = LoadState(req,flow.value.snapshot?.takeIf { flow.value.request == req },loading=true)
            try {
                val result = withContext(Dispatchers.IO) { repository.load(req) }
                flow.value = LoadState(req,result,false)
            } catch (e: CancellationException) { throw e }
              catch (_: Exception) { flow.value = LoadState(req,loading=false,error=true) }
        }
        val snapshot = loaded.snapshot?.takeIf { loaded.request == req }
        val watch = snapshot?.selected
        // Lock the initial default for this activity session; subsequent refreshes must stay on that watch.
        LaunchedEffect(watch?.id, selectedId) {
            if (selectedId == null && watch != null) selectedId = watch.id
        }
        val daily = snapshot?.daily ?: Daily(req.day,dayRange(req.day,zone))
        val loading = loaded.request != req || loaded.loading
        fun command(action: suspend (String) -> String) {
            val id = watch?.id ?: return
            if (actionRunning) return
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
        BackHandler(tab != Tab.TODAY.name && detail == null) { tab = Tab.TODAY.name }
        Scaffold(containerColor = Forest, bottomBar = {
            NavigationBar(containerColor = Forest, tonalElevation = 0.dp) {
                Tab.entries.forEach { item ->
                    val isSelected = tab == item.name
                    NavigationBarItem(selected = isSelected, onClick = {tab = item.name; detail = null; pendingSetting=null},
                        icon = { when(item){
                            Tab.TODAY -> Icon(Icons.Outlined.Home,null)
                            Tab.HISTORY -> Icon(Icons.Outlined.DateRange,null)
                            Tab.DEVICE -> WatchGlyph()
                        } }, label = {Text(item.title)},
                        colors = NavigationBarItemDefaults.colors(selectedIconColor=TextGreen, selectedTextColor=TextGreen, indicatorColor=SurfaceGreen, unselectedIconColor=NavMuted, unselectedTextColor=Muted))
                }
            }
        }) { inset ->
            key(tab, selectedId) {
                Column(Modifier.fillMaxSize().padding(inset).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp,vertical = 12.dp),verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("still.",style=MaterialTheme.typography.headlineSmall,fontWeight=FontWeight.SemiBold,color=TextGreen)
                        Spacer(Modifier.weight(1f))
                        Text(watch?.connection?.label ?: "No watch",color=if(watch?.connection==Connection.CONNECTED) Sage else Secondary,style=MaterialTheme.typography.labelMedium)
                        watch?.battery?.let { Text("  $it%",color=Secondary,style=MaterialTheme.typography.labelMedium) }
                    }
                    if (snapshot?.backendNote != null) Notice(snapshot.backendNote)
                    if (loading) LinearProgressIndicator(Modifier.fillMaxWidth(),color=Sage,trackColor=Line)
                    if (loaded.error && loaded.request == req) Notice("Local data could not be read. Use Refresh to retry; no values have been substituted.")
                    if (tab == Tab.TODAY.name) {
                        DaySelector(day, today, {dayText=day.minusDays(1).toString()}, {dayText=day.plusDays(1).takeIf { it < today }?.toString()}, {dayText=null})
                    }
                    when (Tab.valueOf(tab)) {
                        Tab.TODAY -> Today(daily,zone,loading,layout,{dashboardOpen=true}){detail=it}
                        Tab.HISTORY -> History(snapshot?.trends.orEmpty(),historyDay,today,period,{ next ->
                            historyText=historyDate(historyDay,next,today)?.toString(); periodText=next.name
                        },{ delta -> historyText=historyDate(shiftPeriod(historyDay,period,delta),period,today)?.toString() },{historyText=null},zone,loading,daily.sleepOnlyRespiration){detail=it}
                        Tab.DEVICE -> Device(snapshot,selectedId,{selectedId=it},{revision++},{command(repository::sync)},{command(repository::reconnect)},openLegacy,actionRunning,openPair,openSettings,{backupWarning=true},openAppSettings,openChannel,openWatchAction,{dashboardOpen=true},openPermissions,openNotificationAccess,{exportWatch=it},{command(repository::disconnect)},{forgetTarget=it},acceptsWeather,{acceptsWeather=it;preferences.saveAcceptsWeather(it)},fahrenheit,{fahrenheit=it;preferences.saveFahrenheit(it)},{command(repository::sendCachedWeather)}){ item -> watch?.id?.let { pendingSetting=it to item } }
                    }
                    if (tab != Tab.DEVICE.name) TextButton(onClick={revision++},enabled=!loading,modifier=Modifier.align(Alignment.CenterHorizontally)){Text("Refresh local data")}
                    Spacer(Modifier.height(8.dp))
                }
            }
        }
        if (dashboardOpen) DashboardDialog(layout, { layout = it; preferences.saveDashboard(it) }, { dashboardOpen = false }, daily.sleepOnlyRespiration)
        if (backupWarning) BackupWarningDialog({ backupWarning = false; openData() }, { backupWarning = false })
        forgetTarget?.let { target -> ForgetWatchDialog(target, { forgetTarget = null }) { deleteFiles ->
            forgetTarget = null
            selectedId = target.id // Do not automatically switch to another watch after deletion.
            forgetWatch(target, deleteFiles)
            revision++
        } }
        HealthExportFlow(repository, exportWatch, zone, day) { exportWatch = null }
        pendingSetting?.let { (id, item) ->
            // The original device identity is captured when the dialog is opened.
            AlertDialog(onDismissRequest={pendingSetting=null},title={Text(item.setting.title)},text={Column(verticalArrangement=Arrangement.spacedBy(4.dp)){
                Text("Cached value: ${item.displayValue}. Changes are sent through the existing watch service; verify the result on the watch.",color=Secondary,style=MaterialTheme.typography.bodySmall)
                item.options.forEach { option ->
                    Row(Modifier.fillMaxWidth().heightIn(min=48.dp).clickable(enabled=!actionRunning&&item.permits(option.value)) {
                        pendingSetting=null
                        if(!actionRunning) {
                            actionRunning=true
                            scope.launch {
                                try { message=repository.changeSetting(id,item.setting,item.cached,option.value); revision++ }
                                catch(e:CancellationException){throw e}
                                catch(_:Exception){message="Could not send configuration. Check the original watch settings; a local value may already have changed.";revision++}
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
        detail?.let { metric -> MetricDetail(metric,daily,snapshot?.trends.orEmpty(),zone,tab==Tab.HISTORY.name,periodRange(historyDay,period,zone),today,loading){detail=null} }
        message?.let { msg -> AlertDialog(onDismissRequest={message=null},title={Text("Device request")},text={Text(msg)},confirmButton={TextButton(onClick={message=null}){Text("OK")}}) }
    }
}
@Composable private fun WatchGlyph(){ Canvas(Modifier.size(24.dp)) { val c=TextGreen; val w=size.width; val h=size.height; drawRoundRect(c,Offset(w*.23f,h*.24f),Size(w*.54f,h*.52f),androidx.compose.ui.geometry.CornerRadius(w*.15f),style=Stroke(1.7.dp.toPx())); drawLine(c,Offset(w*.40f,0f),Offset(w*.40f,h*.24f),1.7.dp.toPx()); drawLine(c,Offset(w*.60f,0f),Offset(w*.60f,h*.24f),1.7.dp.toPx()); drawLine(c,Offset(w*.40f,h*.76f),Offset(w*.40f,h),1.7.dp.toPx()); drawLine(c,Offset(w*.60f,h*.76f),Offset(w*.60f,h),1.7.dp.toPx()) } }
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
        if(metric!=Metric.SLEEP && metric!=Metric.STEPS) Text(metric.unit,Modifier.padding(bottom=5.dp),color=Secondary,style=MaterialTheme.typography.labelMedium)
    }
    Text(readingCaption(metric,r,zone,loading),color=Secondary,style=MaterialTheme.typography.labelSmall)
}
@Composable private fun Today(d:Daily,zone:ZoneId,loading:Boolean,layout:DashboardLayout,customize:()->Unit,onMetric:(Metric)->Unit){
    Heading(if(d.day==LocalDate.now(zone))"Your day." else "Your day.")
    Panel(Modifier.fillMaxWidth()){
        Text("Heart rate",color=Secondary,style=MaterialTheme.typography.titleSmall)
        InteractiveTimeline(Metric.HEART,d.heart,d.range,zone,loading=loading,availability=d.readings[Metric.HEART]?.availability,large=true)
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
        SleepDayContent(d,zone,showAdditionalTimelines=false)
        TextButton(onClick={onMetric(Metric.SLEEP)}){Text("Details")}
    }
    TextButton(onClick=customize,modifier=Modifier.fillMaxWidth()){Text("Customize dashboard")}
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
private fun historyTitle(metric:Metric,sleepOnlyRespiration:Boolean=false)=when(metric){Metric.HEART->"Average heart rate";else->metricTitle(metric,sleepOnlyRespiration)}
@Composable private fun InteractiveTimeline(metric:Metric,points:List<Point>,range:Range,zone:ZoneId,
    calendar:Boolean=false,loading:Boolean=false,availability:Availability?=null,large:Boolean=false,expanded:Boolean=false,historyToday:LocalDate?=null){
    val axis=remember(range,calendar,zone){TimelineAxis(range,if(calendar)zone else null)}
    val samples=remember(points,range){timelinePoints(points,range)}
    var target by remember(axis,metric){mutableStateOf<Long?>(null)}
    val selected=target?.let{selectTimelinePoint(samples,axis,it,if(metric==Metric.HEART)10*60_000L else 30*60_000L)}
    val point=if(selected==null)samples.lastOrNull() else selected.point
    val at=selected?.at ?: point?.at
    val selectedDate=at?.let{Instant.ofEpochMilli(it).atZone(zone).toLocalDate()}
    val future=calendar && selectedDate!=null && historyToday!=null && selectedDate>historyToday
    val dateCaption=when{
        future -> "${selectedDate!!.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))} · Future date"
        at==null -> if(loading)"Reading local data…" else availability?.label ?: "No recorded values"
        calendar -> selectedDate!!.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)) + if(selectedDate==historyToday)" · Today" else ""
        else -> selectedTime(at,zone) + if(selected==null)" · Latest recorded" else if(point!=null)" · Recorded" else ""
    }
    val caption=if(at!=null && point==null && !future) "$dateCaption · ${availability?.takeIf{it!=Availability.AVAILABLE}?.label ?: "No recorded value"}" else dateCaption
    Row(Modifier.fillMaxWidth().heightIn(min=48.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(5.dp)){
        Text(point?.value?.let{formatValue(metric,it)} ?: "—",style=if(large)largeValueStyle else valueStyle,color=TextGreen)
        if(metric!=Metric.SLEEP && metric!=Metric.STEPS)Text(metric.unit,color=Secondary,style=MaterialTheme.typography.labelMedium)
        if(target!=null){Spacer(Modifier.weight(1f));TextButton(onClick={target=null}){Text("Latest")}}
    }
    Text(caption,color=Secondary,style=MaterialTheme.typography.bodySmall)
    if(samples.isEmpty() && !calendar){Box(Modifier.fillMaxWidth().height(80.dp).background(Forest,RoundedCornerShape(10.dp)),contentAlignment=Alignment.Center){Text("No recorded values",color=Secondary)};return}
    val bars=calendar && metric in listOf(Metric.STEPS,Metric.SLEEP)
    val segments=remember(samples,axis,bars){if(calendar)calendarSegments(samples,axis) else chartSegments(samples,range,5*60_000L)}
    val low=samples.minOfOrNull{it.value} ?: 0.0;val high=samples.maxOfOrNull{it.value} ?: 1.0
    val pad=((high-low)*.12).coerceAtLeast(1.0);val ymin=if(bars)0.0 else low-pad;val ymax=if(bars)high.coerceAtLeast(1.0)*1.08 else high+pad
    fun move(delta:Int):Boolean {
        if(calendar){val index=at?.let(axis::index) ?: (axis.days-1);val next=(index+delta).coerceIn(0,axis.days-1);if(next==index)return false;target=dayRange(axis.dayAt(next),zone).from;return true}
        val next=if(delta<0)samples.lastOrNull{it.at < (at ?: Long.MAX_VALUE)} else samples.firstOrNull{it.at > (at ?: Long.MIN_VALUE)}
        if(next==null)return false;target=next.at;return true
    }
    Canvas(Modifier.fillMaxWidth().height(if(expanded)170.dp else if(calendar)100.dp else 112.dp)
        .semantics{
            contentDescription="${metric.title} timeline. Swipe horizontally or use previous and next measurement actions."
            stateDescription="${point?.value?.let{formatValue(metric,it)} ?: "No recorded value"} ${metric.unit}, $caption"
            customActions=listOf(CustomAccessibilityAction("Previous measurement"){move(-1)},CustomAccessibilityAction("Next measurement"){move(1)},CustomAccessibilityAction("Latest recorded"){target=null;true})
        }.scrub(axis){target=selectTimelinePoint(samples,axis,it,if(metric==Metric.HEART)10*60_000L else 30*60_000L).at}){
        val w=size.width;val h=size.height
        fun pos(p:Point)=Offset((axis.fraction(p.at)*w).toFloat().coerceIn(0f,w),((ymax-p.value)/(ymax-ymin)*h).toFloat().coerceIn(0f,h))
        for(i in 0..3){val y=h*i/3f;drawLine(Line,Offset(0f,y),Offset(w,y),1.dp.toPx())}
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
    if(expanded && samples.isNotEmpty())Text("Min ${formatValue(metric,low)} · Max ${formatValue(metric,high)} · ${samples.size} ${if(calendar)"recorded days" else "samples"}",color=Secondary,style=MaterialTheme.typography.labelSmall)
}
/** Main sleep is the longest recorded session, not necessarily overnight or a scheduled bedtime. */
@Composable private fun SleepDayContent(daily:Daily,zone:ZoneId,showAdditionalTimelines:Boolean){
    val main=daily.sleep
    if(main==null){Text(daily.readings[Metric.SLEEP]?.availability?.label ?: "No recorded sleep",color=Secondary,style=MaterialTheme.typography.bodySmall);return}
    Text(formatValue(Metric.SLEEP,main.asleepMillis/60_000.0),style=valueStyle,color=TextGreen)
    SleepTimeline(main,zone)
    val additional=daily.additionalSleep
    if(additional.isNotEmpty()){
        HorizontalDivider(color=Line)
        Text("Additional sleep · ${formatValue(Metric.SLEEP,additional.sumOf{it.asleepMillis}/60_000.0)}",style=MaterialTheme.typography.titleSmall)
        additional.forEachIndexed{index,session ->
            Text("${sleepTime(session.from,zone)} – ${sleepTime(session.until,zone)} · ${formatValue(Metric.SLEEP,session.asleepMillis/60_000.0)}",color=Secondary,style=MaterialTheme.typography.bodySmall)
            if(showAdditionalTimelines){key(session.from,session.until,index){SleepTimeline(session,zone)}}
        }
    }
}
@Composable private fun SleepTimeline(sleep:SleepSummary,zone:ZoneId){
    val axis=remember(sleep.from,sleep.until){TimelineAxis(Range(sleep.from,sleep.until))}
    var target by remember(sleep){mutableStateOf<Long?>(null)}
    val segment=target?.let{sleepSegmentAt(sleep,it)}
    Text(if(target==null) "${sleepTime(sleep.from,zone)} – ${sleepTime(sleep.until,zone)}" else segment?.let{"${it.stage.label} · ${sleepTime(it.from,zone)}–${sleepTime(it.until,zone)} · ${(it.until-it.from)/60_000} min"} ?: "Unrecorded stage · ${time(target!!,zone)}",color=TextGreen,style=MaterialTheme.typography.bodyMedium)
    Canvas(Modifier.fillMaxWidth().height(80.dp).semantics{
        contentDescription="Sleep-stage timeline, ${time(sleep.from,zone)} to ${time(sleep.until,zone)}. Watch estimates."
        stateDescription=segment?.let{"${it.stage.label}, ${time(it.from,zone)} to ${time(it.until,zone)}"} ?: "No stage selected"
        customActions=listOf(CustomAccessibilityAction("Previous stage"){
            val p=sleep.segments.filter{it.from < (segment?.from ?: target ?: sleep.until)}.maxByOrNull{it.from};if(p==null)false else{target=p.from;true}
        },CustomAccessibilityAction("Next stage"){
            val p=sleep.segments.filter{it.from > (segment?.from ?: target ?: (sleep.from-1))}.minByOrNull{it.from};if(p==null)false else{target=p.from;true}
        },CustomAccessibilityAction("Clear selection"){target=null;true})
    }.scrub(axis){target=it}){
        val row=size.height/(if(sleep.segments.any{it.stage==SleepStage.UNCLASSIFIED})5f else 4f)
        sleep.segments.forEach{seg->val x=(axis.fraction(seg.from)*size.width).toFloat();val end=(axis.fraction(seg.until)*size.width).toFloat();drawRect(stageColor(seg.stage),Offset(x,seg.stage.ordinal*row),Size((end-x).coerceAtLeast(0f),row-2.dp.toPx()))}
        target?.let{val x=(axis.fraction(it)*size.width).toFloat();drawLine(TextGreen,Offset(x,0f),Offset(x,size.height),1.dp.toPx())}
    }
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){Text(time(sleep.from,zone),color=Muted);Text(time(sleep.until,zone),color=Muted)}
    if(target!=null)TextButton(onClick={target=null}){Text("Clear selection")}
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
@Composable private fun History(trends:List<Trend>,day:LocalDate,today:LocalDate,period:Period,onPeriod:(Period)->Unit,onShift:(Long)->Unit,onCurrent:()->Unit,zone:ZoneId,loading:Boolean,sleepOnlyRespiration:Boolean,onMetric:(Metric)->Unit){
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
    listOf(Metric.RESTING,Metric.HRV,Metric.SLEEP,Metric.HEART,Metric.STEPS,Metric.OXYGEN,Metric.RESPIRATION).filter{metric->trends.find{it.metric==metric}?.availability!=Availability.UNSUPPORTED}.forEach{metric->
        val trend=trends.find{it.metric==metric}
        Panel(Modifier.fillMaxWidth()){
            Text(historyTitle(metric,sleepOnlyRespiration),color=Secondary,style=MaterialTheme.typography.titleSmall)
            InteractiveTimeline(metric,trend?.readings.orEmpty(),periodRange(day,period,zone),zone,calendar=true,loading=loading,availability=trend?.availability,historyToday=today)
            TextButton(onClick={onMetric(metric)}){Text("Details")}
        }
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
                Text("Accept local weather broadcasts")
                Text("Breezy Weather / compatible providers", color=Secondary, style=MaterialTheme.typography.labelSmall)
            }
            Switch(checked=acceptsWeather, onCheckedChange=setAcceptsWeather)
        }
        if (weather == null) {
            Text("No cached weather yet.", color=Secondary)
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
            Text("Provider not authenticated. Timestamp may use receipt time when omitted.", color=Muted, style=MaterialTheme.typography.labelSmall)
        }
        Row(verticalAlignment=Alignment.CenterVertically) {
            Text("Display units",Modifier.weight(1f),color=Secondary)
            FilterChip(selected=!fahrenheit,onClick={setFahrenheit(false)},label={Text("°C")})
            Spacer(Modifier.width(8.dp))
            FilterChip(selected=fahrenheit,onClick={setFahrenheit(true)},label={Text("°F")})
        }
        OutlinedButton(onClick=sendWeather,enabled=watch?.canSendWeather==true && !busy && freshness==WeatherFreshness.CURRENT && weather?.celsius!=null,modifier=Modifier.fillMaxWidth()){Text("Send cached weather to watch")}
        TextButton(onClick={help=true}){Text("Set up Breezy Weather")}
        Text("This app does not fetch forecasts. Turning intake off blocks new generic broadcasts; existing cache and other legacy weather integrations remain.",color=Muted,style=MaterialTheme.typography.labelSmall)
    }
    if(help) AlertDialog(onDismissRequest={help=false},title={Text("Local weather setup")},text={Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)) {
        Text("1. Enable Accept local weather broadcasts here.")
        Text("2. In Breezy Weather, enable Gadgetbridge data sharing (usually Settings → External modules, or Data sharing). Refresh your forecast.")
        Text("3. Choose still. or org.still.companion if your provider offers a target selector. Check that the cache timestamp changes, then check the watch.")
        Text("If the provider only targets the original Gadgetbridge package, it must be updated to discover compatible receivers or target this app explicitly. An installed app cannot intercept intents addressed to another package.")
        Text("The generic receiver accepts compatible broadcasts from local apps; the sender is not authenticated. Breezy Weather may use internet/location access separately. No health data is sent back by this receiver.", color=Secondary)
    }},confirmButton={TextButton(onClick={help=false}){Text("Done")}})
}

private val groups=linkedMapOf(
    "Watch" to "Watchfaces, apps, brightness, display, buttons, sound, vibration, units",
    "Health monitoring" to "Heart rate intervals, sleep, SpO₂, stress, workouts, sensor options",
    "Everyday features" to "Alarms, reminders, calendar, media, find device",
    "Notifications" to "App forwarding, calls, quiet hours, privacy, test notifications",
    "Integrations" to "Breezy Weather, Health Connect, Sleep as Android, automation",
    "Advanced" to "Firmware, routes, logs, pairing and reset",
    "App settings" to "Theme, visibility, permissions, storage, licensing and version"
)
@Composable private fun Device(snapshot:Snapshot?,selectedId:String?,select:(String)->Unit,refresh:()->Unit,sync:()->Unit,reconnect:()->Unit,legacy:(()->Unit)?,busy:Boolean,openPair:()->Unit,openSettings:(String)->Unit,openData:()->Unit,openAppSettings:()->Unit,openChannel:()->Unit,openWatchAction:(String,WatchAction)->Unit,customize:()->Unit,openPermissions:()->Unit,openNotificationAccess:()->Unit,export:(Watch)->Unit,disconnect:()->Unit,forget:(Watch)->Unit,acceptsWeather:Boolean,setAcceptsWeather:(Boolean)->Unit, fahrenheit:Boolean,setFahrenheit:(Boolean)->Unit,sendWeather:()->Unit,onSetting:(WatchPreference)->Unit){
    Heading("Your watch.")
    val watch=snapshot?.selected
    Panel(Modifier.fillMaxWidth()){
        Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){WatchGlyph();Column(Modifier.weight(1f)){Text(watch?.name ?: "No watch selected",style=MaterialTheme.typography.titleLarge);Text(watch?.connection?.label ?: "Pair through the backend",color=Secondary)}}
        if(snapshot!=null && (snapshot.watches.size>1 || (watch==null && snapshot.watches.isNotEmpty()))){Text("Select a device",color=Secondary);snapshot.watches.forEach{w->Row(Modifier.fillMaxWidth().clickable{select(w.id)}.heightIn(min=48.dp),verticalAlignment=Alignment.CenterVertically){RadioButton(selected=w.id==(watch?.id ?: selectedId),onClick={select(w.id)});Text(w.name,Modifier.weight(1f))}}}
        val battery=watch?.battery
        if(battery!=null){Text("Battery · $battery%",color=Secondary);LinearProgressIndicator(progress={battery/100f},modifier=Modifier.fillMaxWidth(),color=Sage,trackColor=Line)} else Text("Battery · not reported",color=Secondary)
        Text("Last successful sync · not yet verified",color=Secondary,style=MaterialTheme.typography.bodySmall)
        if(watch==null) Button(onClick=openPair,modifier=Modifier.fillMaxWidth()){Text("Pair a watch")}
        else OutlinedButton(onClick={openSettings(watch.id)},modifier=Modifier.fillMaxWidth()){Text("Watch settings")}
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){
            Button(onClick=sync,enabled=watch?.canSync==true&&!busy,modifier=Modifier.weight(1f)){Text("Sync")}
            OutlinedButton(onClick=reconnect,enabled=watch?.canReconnect==true&&!busy,modifier=Modifier.weight(1f)){Text("Reconnect")}
        }
        if (watch?.canDisconnect == true) OutlinedButton(onClick=disconnect,enabled=!busy,modifier=Modifier.fillMaxWidth()){Text("Disconnect")}
        OutlinedButton(onClick=refresh,modifier=Modifier.fillMaxWidth()){Text("Refresh local status")}
    }
    WeatherPanel(snapshot?.weather, watch, busy, acceptsWeather, setAcceptsWeather, fahrenheit, setFahrenheit, sendWeather)
    val settings=snapshot?.settings.orEmpty()
    if(watch!=null && settings.isNotEmpty()) Panel(Modifier.fillMaxWidth()) {
        Text("Quick settings",style=MaterialTheme.typography.titleMedium)
        Text("Values are from the existing local settings cache. Only reported capabilities are shown. Changes require a ready watch. Check the result on the watch.",color=Secondary,style=MaterialTheme.typography.bodySmall)
        settings.forEachIndexed { index,item ->
            if(index>0) HorizontalDivider(color=Line)
            Row(Modifier.fillMaxWidth().heightIn(min=48.dp).clickable(enabled=item.editable&&!busy){onSetting(item)},verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f)) { Text(item.setting.title); if(!item.editable) Text("Use full settings or reconnect",color=Muted,style=MaterialTheme.typography.labelSmall) }
                Text(item.displayValue,color=Secondary,style=MaterialTheme.typography.bodyMedium)
                Icon(Icons.Outlined.KeyboardArrowRight,null,tint=Muted)
            }
        }
    }
    if(legacy!=null) Panel(Modifier.fillMaxWidth()){
        Text("More watch controls",style=MaterialTheme.typography.titleMedium)
        Text("Use the existing controls for features not yet redesigned, including pairing and authorization.",color=Secondary,style=MaterialTheme.typography.bodySmall)
        Button(onClick=legacy,modifier=Modifier.fillMaxWidth()){Text("Open existing controls")}
    }
    Panel(Modifier.fillMaxWidth()) {
        Text("Your data.",style=MaterialTheme.typography.titleMedium)
        DataActionRow("Export health data", "CSV / JSON", enabled=watch!=null&&!busy) { watch?.let(export) }
        HorizontalDivider(color=Line)
        DataActionRow("Backup & restore", "Local backup files") { openData() }
        HorizontalDivider(color=Line)
        DataActionRow("Permissions", "Android app settings") { openPermissions() }
        if(watch!=null) {
            HorizontalDivider(color=Line)
            DataActionRow("Forget watch and delete local data", enabled=watch.canForget&&!busy, destructive=true) { forget(watch) }
        }
    }
    groups.forEach{(title,description)->var expanded by rememberSaveable(title){mutableStateOf(false)};Panel(Modifier.fillMaxWidth()){
        Row(Modifier.fillMaxWidth().heightIn(min=48.dp).clickable{expanded=!expanded},verticalAlignment=Alignment.CenterVertically){Text(title,Modifier.weight(1f),style=MaterialTheme.typography.titleMedium);Icon(if(expanded) Icons.Outlined.KeyboardArrowDown else Icons.Outlined.KeyboardArrowRight,if(expanded)"Collapse $title" else "Expand $title",tint=Secondary)}
        if(expanded){
            HorizontalDivider(color=Line);Text(description,color=Secondary,style=MaterialTheme.typography.bodySmall)
            if(watch!=null) watch.actions.filter{it.group==title}.forEach{ action ->
                TextButton(onClick={openWatchAction(watch.id,action)}){Text(action.title)}
            }
            if(title in listOf("Watch", "Health monitoring", "Everyday features", "Notifications", "Integrations") && watch!=null)
                TextButton(onClick={openSettings(watch.id)}){Text("Open watch settings")}
            if(title=="Notifications") {
                TextButton(onClick=openChannel){Text("Connection notification settings")}
                TextButton(onClick=openNotificationAccess){Text("Notification access")}
            }
            if(title=="Advanced") TextButton(onClick=openPair){Text("Pair another device")}
            if(title=="App settings") TextButton(onClick=customize){Text("Customize dashboard")}
            if(title in listOf("App settings", "Notifications", "Integrations")) TextButton(onClick=openAppSettings){Text("Open app settings")}
            if(legacy!=null) TextButton(onClick=legacy){Text("All existing controls")}
        }
    }}
}
@Composable private fun DataActionRow(title:String, subtitle:String?=null, enabled:Boolean=true, destructive:Boolean=false, action:()->Unit) {
    val color=if(!enabled) Muted else if(destructive) MaterialTheme.colorScheme.error else TextGreen
    Row(Modifier.fillMaxWidth().heightIn(min=48.dp).clickable(enabled=enabled,onClick=action),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
        Column(Modifier.weight(1f)) {
            Text(title,color=color)
            if(subtitle!=null) Text(subtitle,color=if(enabled) Secondary else Muted,style=MaterialTheme.typography.labelSmall)
        }
        Icon(Icons.Outlined.KeyboardArrowRight,null,tint=color)
    }
}
@Composable private fun MetricDetail(metric:Metric,daily:Daily,trends:List<Trend>,zone:ZoneId,history:Boolean,historyRange:Range,today:LocalDate,loading:Boolean,dismiss:()->Unit){
    val reading=daily.readings[metric]; val trend=trends.find{it.metric==metric}
    AlertDialog(onDismissRequest=dismiss,title={Text(if(history)historyTitle(metric,daily.sleepOnlyRespiration) else metricTitle(metric,daily.sleepOnlyRespiration))},text={Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(10.dp)){
        if(history){
            InteractiveTimeline(metric,trend?.readings.orEmpty(),historyRange,zone,calendar=true,loading=loading,availability=trend?.availability,expanded=true,historyToday=today)
            trend?.source?.let{Text(it,color=Secondary)}
        }else{
            val samples=if(metric==Metric.HEART)daily.heart else daily.series[metric].orEmpty()
            if(samples.isNotEmpty())InteractiveTimeline(metric,samples,daily.range,zone,loading=loading,availability=reading?.availability,expanded=true)
            else{ReadingText(metric,reading,loading,zone)}
            reading?.source?.let{Text("Source: $it",color=Secondary)}
            if(metric==Metric.SLEEP){Text("Main sleep",style=MaterialTheme.typography.titleMedium);SleepDayContent(daily,zone,showAdditionalTimelines=true)}
        }
    }},confirmButton={TextButton(onClick=dismiss){Text("Close")}})
}
