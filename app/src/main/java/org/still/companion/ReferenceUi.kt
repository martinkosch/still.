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
