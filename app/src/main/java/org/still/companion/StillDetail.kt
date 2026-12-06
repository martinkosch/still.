// SPDX-License-Identifier: AGPL-3.0-or-later
package org.still.companion

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

@Composable
internal fun StillDetail(
    title: String, subtitle: String?, backLabel: String, back: () -> Unit,
    icon: Int = 0, actions: @Composable RowScope.() -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    Dialog(onDismissRequest = back, properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false)) {
        Surface(Modifier.fillMaxSize(), color = Forest, contentColor = TextGreen) {
            Column {
                Row(Modifier.fillMaxWidth().padding(end = 8.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = back) { Icon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, backLabel) }
                    if (icon != 0) {
                        Icon(painterResource(icon), null, Modifier.padding(end = 8.dp).size(24.dp), tint = Sage)
                    }
                    Column(Modifier.weight(1f)) {
                        Text(title, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        if (subtitle != null) Text(subtitle, color = Secondary, style = MaterialTheme.typography.bodySmall)
                    }
                    actions()
                }
                HorizontalDivider(color = Line)
                content()
            }
        }
    }
}

@Composable
internal fun TimelineReading(
    title: String?, value: String?, unit: String?, caption: String, actions: @Composable ColumnScope.() -> Unit,
) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            if (title != null) Text(title, color = Secondary, style = MaterialTheme.typography.titleSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(value ?: "—", Modifier.alignByBaseline(), style = valueStyle, color = TextGreen)
                if (!unit.isNullOrBlank()) {
                    Text(unit, Modifier.alignByBaseline(), color = Secondary, style = MaterialTheme.typography.labelMedium)
                }
            }
            if (caption.isNotEmpty()) Text(caption, color = Secondary, style = MaterialTheme.typography.bodySmall)
        }
        Column(horizontalAlignment = Alignment.End, content = actions)
    }
}

@Composable
internal fun TimelineLabels(labels: List<String>, equalWidth: Boolean = false) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        labels.forEach { label ->
            Text(label, modifier = if (equalWidth) Modifier.weight(1f) else Modifier,
                textAlign = TextAlign.Center, color = Muted, style = MaterialTheme.typography.labelSmall)
        }
    }
}
