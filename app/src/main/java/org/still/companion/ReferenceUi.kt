// SPDX-License-Identifier: AGPL-3.0-or-later
package org.still.companion

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

@Composable internal fun ReferenceMethod(text: String) {
    var expanded by remember { mutableStateOf(false) }
    TextButton(onClick={expanded=!expanded}) { Text(if(expanded) "Hide source & method" else "Source & method") }
    if(expanded) Text(text,color=MaterialTheme.colorScheme.onSurfaceVariant,style=MaterialTheme.typography.bodySmall)
}

@Composable internal fun ProfileReviewDialog(prefs: StillUiPreferences,today:LocalDate,profile:ReferenceProfile,edit:()->Unit,dismiss:()->Unit,changed:()->Unit) {
    val rawBirth=prefs.rawProfileBirth()
    val rawSex=prefs.rawProfileSex()
    val birth=parseProfileBirth(rawBirth,today)
    val sex=parseReferenceSex(rawSex)
    var error by remember { mutableStateOf(false) }
    AlertDialog(onDismissRequest=dismiss,title={Text("Profile")},text={
        Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(10.dp)) {
            Text("Review your existing watch profile before using age or sex for reference comparisons.",style=MaterialTheme.typography.bodySmall)
            ProfileRow("Date of birth",birth?.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)) ?: "Not set")
            ProfileRow("Reference sex",sex?.label ?: "Not specified")
            ProfileRow("Height",prefs.profileHeight()?.let{"$it cm"} ?: "Not set")
            ProfileRow("Weight",prefs.profileWeight()?.let{"$it kg"} ?: "Not set")
            ProfileRow("Step length",prefs.profileStepLength()?.let{"$it cm"} ?: "Automatic / not set")
            HorizontalDivider()
            Text(if(profile.birth!=null) "Reviewed age${if(profile.sex!=null) " and sex" else ""} used for references." else "References are not personalized until you confirm these values.",style=MaterialTheme.typography.bodySmall)
            Text("Height, weight and step length are watch-profile settings, not inputs to these reference tables. Edits use the original watch-profile editor and may be sent to paired watches. Only compare your own records.",color=MaterialTheme.colorScheme.onSurfaceVariant,style=MaterialTheme.typography.bodySmall)
            OutlinedButton(onClick=edit,modifier=Modifier.fillMaxWidth()) { Text("Edit watch profile") }
            if(profile.birth!=null || profile.sex!=null) TextButton(onClick={prefs.clearReferenceProfile();changed()}) { Text("Stop personalized comparisons") }
            if(error) Text("Profile changed. Review the current values before confirming.",color=MaterialTheme.colorScheme.error)
        }
    },confirmButton={TextButton(enabled=birth!=null,onClick={
        if(prefs.reviewProfile(rawBirth,rawSex,today)){changed();dismiss()}else{error=true;changed()}
    }) { Text("Use these details") }},dismissButton={TextButton(onClick=dismiss){Text("Close")}})
}
@Composable private fun ProfileRow(label:String,value:String) {
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
        Text(label,Modifier.weight(1f),color=MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value,style=MaterialTheme.typography.bodyMedium)
    }
}
@Composable internal fun EvidenceContext(metric:Metric,profile:ReferenceProfile,date:LocalDate?,hasReading:Boolean,openProfile:()->Unit) {
    if(metric !in listOf(Metric.VO2,Metric.SLEEP,Metric.STEPS,Metric.INTENSITY)) return
    val age=date?.let(profile::ageAt)
    HorizontalDivider()
    when(metric) {
        Metric.VO2 -> {
            Text("Laboratory reference",style=MaterialTheme.typography.titleMedium)
            val ref=date?.let{friendReference(profile,it)}
            when {
                !hasReading || date==null -> Text("Select a recorded estimate to see the reference.",style=MaterialTheme.typography.bodySmall)
                profile.birth==null || profile.sex==null -> { Text("Review age and reference sex to compare with the study group.",style=MaterialTheme.typography.bodySmall);TextButton(onClick=openProfile){Text("Profile")} }
                ref==null -> Text("The available FRIEND treadmill data cover ages 20–89 only.",style=MaterialTheme.typography.bodySmall)
                else -> {
                    val number={v:Double -> String.format(Locale.getDefault(),"%.1f",v)}
                    Text("${ref.sex.label} · ${ref.ageLabel} years",style=MaterialTheme.typography.bodySmall)
                    Text("Median ${number(ref.median)} mL/kg/min",style=MaterialTheme.typography.titleLarge)
                    Text("Middle 50%: ${number(ref.p25)}–${number(ref.p75)} mL/kg/min",style=MaterialTheme.typography.bodyMedium)
                }
            }
            Text("A watch estimate and laboratory oxygen uptake are not equivalent. No clinical category or individual percentile is assigned.",color=MaterialTheme.colorScheme.onSurfaceVariant,style=MaterialTheme.typography.bodySmall)
            ReferenceMethod(FRIEND_SOURCE)
        }
        Metric.SLEEP -> {
            Text("Sleep guidance",style=MaterialTheme.typography.titleMedium)
            val guidance=sleepGuidance(age)
            if(guidance!=null) {
                Text("${guidance.hours} daily",style=MaterialTheme.typography.titleLarge)
                Text("Adults · ${guidance.ageLabel}",style=MaterialTheme.typography.bodySmall)
            } else if(age!=null) Text("These bundled recommendations cover adults.",style=MaterialTheme.typography.bodySmall)
            else { Text("Review your age to see age-group guidance.",style=MaterialTheme.typography.bodySmall);TextButton(onClick=openProfile){Text("Profile")} }
            Text("Guidance for regular sleep, not a pass/fail score for one recorded day.",color=MaterialTheme.colorScheme.onSurfaceVariant,style=MaterialTheme.typography.bodySmall)
            ReferenceMethod(SLEEP_GUIDANCE_SOURCE)
        }
        Metric.STEPS -> {
            Text("Research context",style=MaterialTheme.typography.titleMedium)
            Text("Around 7,000 steps/day",style=MaterialTheme.typography.titleLarge)
            Text("Adult cohort research links this level with health benefits. Fewer steps may still be beneficial; it is not a mandatory target.",style=MaterialTheme.typography.bodySmall)
            ReferenceMethod(STEPS_SOURCE)
        }
        Metric.INTENSITY -> {
            Text("Activity guidance",style=MaterialTheme.typography.titleMedium)
            Text("150–300 min moderate or 75–150 min vigorous aerobic activity per week",style=MaterialTheme.typography.bodyMedium)
            Text("Adult WHO guidance. Watch intensity minutes are not verified to match these definitions, so no guideline progress score is calculated.",color=MaterialTheme.colorScheme.onSurfaceVariant,style=MaterialTheme.typography.bodySmall)
            ReferenceMethod(ACTIVITY_SOURCE)
        }
        else -> Unit
    }
}
