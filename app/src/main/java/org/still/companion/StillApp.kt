// SPDX-License-Identifier: AGPL-3.0-or-later
package org.still.companion

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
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
private fun stageColor(stage: SleepStage) = when(stage){SleepStage.AWAKE -> Awake; SleepStage.REM -> Rem; SleepStage.LIGHT -> Light; SleepStage.DEEP -> Deep}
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
        var dayText by rememberSaveable { mutableStateOf(LocalDate.now().toString()) }
        var periodText by rememberSaveable { mutableStateOf(Period.WEEK.name) }
        // Device identifiers stay only in this activity's memory, not in saved-state bundles.
        var selectedId by remember { mutableStateOf<String?>(null) }
        var revision by remember { mutableIntStateOf(0) }
        var detail by remember { mutableStateOf<Metric?>(null) }
        var message by remember { mutableStateOf<String?>(null) }
        var actionRunning by remember { mutableStateOf(false) }
        var pendingSetting by remember { mutableStateOf<Pair<String,WatchPreference>?>(null) }
        val day = LocalDate.parse(dayText)
        val period = Period.valueOf(periodText)
        val zone = ZoneId.systemDefault()
        val req = Request(selectedId,day,period,zone,activityHistory=tab==Tab.HISTORY.name,deviceOnly=tab==Tab.DEVICE.name)
        val flow = remember(repository) { MutableStateFlow(LoadState()) }
        val loaded by flow.collectAsStateWithLifecycle()
        val owner = LocalLifecycleOwner.current
        val scope = rememberCoroutineScope()
        DisposableEffect(owner) {
            val observer = LifecycleEventObserver { _, event -> if(event == Lifecycle.Event.ON_RESUME) revision++ }
            owner.lifecycle.addObserver(observer)
            onDispose { owner.lifecycle.removeObserver(observer) }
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
        val daily = snapshot?.daily ?: Daily(day,dayRange(day,zone))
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
            key(tab) {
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
                    if (tab != Tab.DEVICE.name) {
                        DaySelector(day, {dayText=day.minusDays(1).toString()}, {dayText=day.plusDays(1).toString()}, {dayText=LocalDate.now().toString()})
                    }
                    when (Tab.valueOf(tab)) {
                        Tab.TODAY -> Today(daily,zone,loading,layout,{dashboardOpen=true}){detail=it}
                        Tab.HISTORY -> History(daily,snapshot?.trends.orEmpty(),period,{periodText=it.name},zone,loading){detail=it}
                        Tab.DEVICE -> Device(snapshot,selectedId,{selectedId=it},{revision++},{command(repository::sync)},{command(repository::reconnect)},openLegacy,actionRunning,openPair,openSettings,{backupWarning=true},openAppSettings,openChannel,openWatchAction,{dashboardOpen=true},openPermissions,openNotificationAccess,{exportWatch=it},{command(repository::disconnect)},{forgetTarget=it},acceptsWeather,{acceptsWeather=it;preferences.saveAcceptsWeather(it)},fahrenheit,{fahrenheit=it;preferences.saveFahrenheit(it)},{command(repository::sendCachedWeather)}){ item -> watch?.id?.let { pendingSetting=it to item } }
                    }
                    if (tab != Tab.DEVICE.name) TextButton(onClick={revision++},enabled=!loading,modifier=Modifier.align(Alignment.CenterHorizontally)){Text("Refresh local data")}
                    Spacer(Modifier.height(8.dp))
                }
            }
        }
        if (dashboardOpen) DashboardDialog(layout, { layout = it; preferences.saveDashboard(it) }, { dashboardOpen = false })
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
        detail?.let { metric -> MetricDetail(metric,daily,snapshot?.trends.orEmpty(),zone){detail=null} }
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
@Composable private fun DaySelector(day:LocalDate,prev:()->Unit,next:()->Unit,today:()->Unit){
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
        IconButton(onClick=prev){Icon(Icons.Outlined.KeyboardArrowLeft,"Previous day",tint=Secondary)}
        Text(day.format(dateFormat),Modifier.weight(1f),style=MaterialTheme.typography.bodyMedium,color=Muted)
        IconButton(onClick=next,enabled=day<LocalDate.now()){Icon(Icons.Outlined.KeyboardArrowRight,"Next day",tint=if(day<LocalDate.now()) Secondary else Line)}
        if(day!=LocalDate.now()) TextButton(onClick=today){Text("Today")}
    }
}
@Composable private fun ReadingText(metric:Metric,r:Reading?,loading:Boolean,large:Boolean=false){
    Row(verticalAlignment=Alignment.Bottom,horizontalArrangement=Arrangement.spacedBy(5.dp)){
        Text(r?.value?.let{formatValue(metric,it)} ?: "—",style=if(large)largeValueStyle else valueStyle,color=TextGreen)
        if(metric!=Metric.SLEEP && metric!=Metric.STEPS) Text(metric.unit,Modifier.padding(bottom=5.dp),color=Secondary,style=MaterialTheme.typography.labelMedium)
    }
    Text(if(loading)"Reading local data…" else r?.availability?.label ?: Availability.UNVERIFIED.label,color=Secondary,style=MaterialTheme.typography.labelSmall)
}
@Composable private fun Today(d:Daily,zone:ZoneId,loading:Boolean,layout:DashboardLayout,customize:()->Unit,onMetric:(Metric)->Unit){
    Heading(if(d.day==LocalDate.now(zone))"Your day." else "Your day.")
    Panel(Modifier.fillMaxWidth(),{onMetric(Metric.HEART)}){
        Text("Heart rate",color=Secondary,style=MaterialTheme.typography.titleSmall)
        ReadingText(Metric.HEART,d.readings[Metric.HEART],loading,true)
        d.readings[Metric.HEART]?.at?.let{Text("Latest recorded · ${time(it,zone)}",color=Muted,style=MaterialTheme.typography.labelSmall)}
        val resting=d.readings[Metric.RESTING]
        Text("Resting · ${resting?.value?.let{formatValue(Metric.RESTING,it)+" bpm"} ?: "—"}",color=Secondary,style=MaterialTheme.typography.bodySmall)
        TimeChart(d.heart,d.range,5*60_000L,Modifier.fillMaxWidth().height(104.dp),"Heart rate, recorded samples")
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){(0..4).forEach { i ->
            val elapsed = d.range.from + (d.range.until - d.range.from) * i / 4
            val tick = if(i==4) "24:00" else Instant.ofEpochMilli(elapsed).atZone(zone).format(DateTimeFormatter.ofPattern("HH:mm"))
            Text(tick,color=Muted,style=MaterialTheme.typography.labelSmall)
        }}
        if(d.range.until-d.range.from!=86_400_000L) Text("Local clock change: chart spans ${ (d.range.until-d.range.from)/3_600_000 } hours; time positions follow elapsed time.",color=Secondary,style=MaterialTheme.typography.labelSmall)
    }
    val metrics=layout.visible
    metrics.chunked(2).forEach { pair -> Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){
        pair.forEach{metric -> Panel(Modifier.weight(1f).heightIn(min=126.dp),{onMetric(metric)}){
            Text(metric.title,color=Secondary,style=MaterialTheme.typography.labelLarge)
            ReadingText(metric,d.readings[metric],loading)
        }}
        if(pair.size==1) Spacer(Modifier.weight(1f))
    }}
    if(layout.showNight) Panel(Modifier.fillMaxWidth(),{onMetric(Metric.SLEEP)}){
        Text("Last night",style=MaterialTheme.typography.titleMedium)
        if(d.sleep==null){Text("No verified sleep timeline available.",color=Secondary,style=MaterialTheme.typography.bodySmall)} else SleepTimeline(d.sleep,zone)
    }
    TextButton(onClick=customize,modifier=Modifier.fillMaxWidth()){Text("Customize dashboard")}
}
@Composable private fun TimeChart(points:List<Point>,range:Range,gap:Long,modifier:Modifier,description:String){
    val segments=remember(points,range,gap){chartSegments(points,range,gap)}
    val values=segments.flatten()
    if(values.isEmpty()) { Box(modifier.background(Forest,RoundedCornerShape(10.dp)),contentAlignment=Alignment.Center){Text("No recorded values",color=Secondary,style=MaterialTheme.typography.labelMedium)}; return }
    val low=values.minOf{it.value};val high=values.maxOf{it.value};val pad=((high-low)*.12).coerceAtLeast(1.0); val ymin=low-pad; val ymax=high+pad
    Canvas(modifier.semantics{contentDescription="$description. ${points.size} readings; range $low to $high. Gaps are not interpolated."}){
        val h=size.height;val w=size.width
        fun pos(p:Point)=Offset(((p.at-range.from).toDouble()/(range.until-range.from)*w).toFloat().coerceIn(0f,w),((ymax-p.value)/(ymax-ymin)*h).toFloat())
        for(i in 0..4){val y=h*i/4f;drawLine(Line,Offset(0f,y),Offset(w,y),1.dp.toPx())}
        segments.forEach{segment->
            if(segment.size>1){val path=Path(); val p=pos(segment.first());path.moveTo(p.x,p.y); segment.drop(1).forEach{val q=pos(it);path.lineTo(q.x,q.y)};drawPath(path,ChartGreen,style=Stroke(1.7.dp.toPx()))}
            else drawCircle(ChartGreen,2.4.dp.toPx(),pos(segment.first()))
        }
    }
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){Text("Min ${"%.0f".format(low)}",color=Muted,style=MaterialTheme.typography.labelSmall);Text("Max ${"%.0f".format(high)}",color=Muted,style=MaterialTheme.typography.labelSmall)}
}
@Composable private fun SleepTimeline(sleep:SleepSummary,zone:ZoneId){
    val span=(sleep.until-sleep.from).coerceAtLeast(1L)
    Canvas(Modifier.fillMaxWidth().height(72.dp).semantics{contentDescription="Sleep-stage timeline, ${time(sleep.from,zone)} to ${time(sleep.until,zone)}. Watch estimates."}){
        val row=size.height/4f
        sleep.segments.forEach{seg->val x=((seg.from-sleep.from).toDouble()/span*size.width).toFloat();val end=((seg.until-sleep.from).toDouble()/span*size.width).toFloat();drawRect(stageColor(seg.stage),Offset(x,seg.stage.ordinal*row),Size((end-x).coerceAtLeast(0f),row-2.dp.toPx()))}
    }
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){Text(time(sleep.from,zone),color=Muted);Text(time(sleep.until,zone),color=Muted)}
    SleepStage.entries.forEach{stage -> val min=sleep.segments.filter{it.stage==stage}.sumOf{it.until-it.from}/60_000; Row(verticalAlignment=Alignment.CenterVertically){Box(Modifier.size(10.dp).background(stageColor(stage),RoundedCornerShape(3.dp)));Spacer(Modifier.width(8.dp));Text("${stage.label} · ${if(min==0L) "—" else "$min min"}",style=MaterialTheme.typography.bodySmall,color=Secondary)}}
    Text("Upstream sleep-stage estimates; unknown stages are left blank.",color=Secondary,style=MaterialTheme.typography.labelSmall)
}
@Composable private fun History(daily:Daily,trends:List<Trend>,period:Period,onPeriod:(Period)->Unit,zone:ZoneId,loading:Boolean,onMetric:(Metric)->Unit){
    Heading("Your trends.")
    Row(Modifier.fillMaxWidth().background(SurfaceGreen,RoundedCornerShape(16.dp)).padding(4.dp),horizontalArrangement=Arrangement.spacedBy(4.dp)){
        Period.entries.forEach{p-> FilterChip(selected=p==period,onClick={onPeriod(p)},label={Text(p.label)},modifier=Modifier.weight(1f),border=null,colors=FilterChipDefaults.filterChipColors(containerColor=SurfaceGreen,labelColor=Secondary,selectedContainerColor=Line,selectedLabelColor=TextGreen))}
    }
    Text("Rolling ${period.days} days ending ${daily.day}",color=Muted,style=MaterialTheme.typography.bodySmall)
    listOf(Metric.RESTING,Metric.HRV,Metric.SLEEP,Metric.HEART,Metric.STEPS,Metric.OXYGEN,Metric.RESPIRATION,Metric.TEMPERATURE).forEach{metric->
        val trend=trends.find{it.metric==metric}
        Panel(Modifier.fillMaxWidth(),{onMetric(metric)}){
            Text(metric.title,color=Secondary,style=MaterialTheme.typography.titleSmall)
            val average=trend?.readings?.takeIf{it.isNotEmpty()}?.map{it.value}?.average()
            if(average!=null) { Text("${formatValue(metric,average)} ${if(metric==Metric.SLEEP)"" else metric.unit}",style=valueStyle);Text("Mean of recorded daily summaries · ${trend!!.readings.size} days",color=Secondary,style=MaterialTheme.typography.labelSmall) }
            else Text(if(loading)"Reading local data…" else trend?.availability?.label ?: "Not yet verified",color=Secondary,style=MaterialTheme.typography.bodySmall)
            TimeChart(trend?.readings.orEmpty(),trend?.range ?: periodRange(daily.day,period,zone),36*3_600_000L,Modifier.fillMaxWidth().height(75.dp),metric.title)
            trend?.source?.let{Text(it,color=Muted,style=MaterialTheme.typography.labelSmall)}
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
@Composable private fun MetricDetail(metric:Metric,daily:Daily,trends:List<Trend>,zone:ZoneId,dismiss:()->Unit){
    val reading=daily.readings[metric]; val trend=trends.find{it.metric==metric}
    AlertDialog(onDismissRequest=dismiss,title={Text(metric.title)},text={Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(10.dp)){
        ReadingText(metric,reading,false)
        reading?.at?.let{Text("Recorded ${Instant.ofEpochMilli(it).atZone(zone).format(DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM))}",color=Secondary)}
        reading?.source?.let{Text("Source: $it",color=Secondary)}
        if(metric==Metric.HEART)TimeChart(daily.heart,daily.range,5*60_000L,Modifier.fillMaxWidth().height(120.dp),metric.title)
        if(metric==Metric.SLEEP)daily.sleep?.let{SleepTimeline(it,zone)}
        trend?.let{TimeChart(it.readings,it.range,36*3_600_000L,Modifier.fillMaxWidth().height(110.dp),"History: ${metric.title}")}
        Text("Recorded values only. Missing measurements are never replaced with estimated readings.",color=Secondary,style=MaterialTheme.typography.bodySmall)
    }},confirmButton={TextButton(onClick=dismiss){Text("Close")}})
}
