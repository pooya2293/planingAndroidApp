package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.example.data.model.QuickLogKind
import com.example.ui.theme.CardWhite
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkNavy
import com.example.ui.theme.SoftBorderBlue
import com.example.ui.theme.SurfaceContainer
import com.example.ui.theme.WaterBlueAccent
import com.example.ui.theme.OnInkNavy

@Composable
fun QuickLogStrip(
    activeQuickLogs: List<QuickLogKind>,
    onQuickLog: (QuickLogKind) -> Unit,
    onSaveQuickLogs: (List<QuickLogKind>) -> Unit,
    modifier: Modifier = Modifier
) {
    var showCustomize by remember { mutableStateOf(false) }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally)
    ) {
        activeQuickLogs.forEach { kind ->
            val tint = when (kind) {
                QuickLogKind.WATER -> WaterBlueAccent
                else -> InkNavy
            }
            Surface(
                modifier = Modifier
                    .size(48.dp)
                    .testTag("quick_log_${kind.id}")
                    .clip(CircleShape)
                    .clickable { onQuickLog(kind) }
                    .semantics { contentDescription = kind.description },
                shape = CircleShape,
                color = CardWhite,
                border = BorderStroke(1.dp, SoftBorderBlue),
                shadowElevation = 5.dp
            ) {
                Box(contentAlignment = Alignment.Center) {
                    SketchQuickLogIconView(kind = kind, size = 22.dp, tint = tint)
                }
            }
        }

        // Trailing Customize (+) circle button
        Surface(
            modifier = Modifier
                .size(48.dp)
                .testTag("customize_quick_logs_button")
                .clip(CircleShape)
                .clickable { showCustomize = true }
                .semantics { contentDescription = "Customize quick-log icons" },
            shape = CircleShape,
            color = CardWhite,
            border = BorderStroke(1.dp, SoftBorderBlue),
            shadowElevation = 5.dp
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = "Customize quick logs",
                    tint = InkNavy,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }

    if (showCustomize) {
        QuickLogCustomizeDialog(
            initialSelected = activeQuickLogs,
            onSave = { selected ->
                onSaveQuickLogs(selected)
                showCustomize = false
            },
            onDismiss = { showCustomize = false }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun QuickLogCustomizeDialog(
    initialSelected: List<QuickLogKind>,
    onSave: (List<QuickLogKind>) -> Unit,
    onDismiss: () -> Unit
) {
    var selected by remember { mutableStateOf(initialSelected.toSet()) }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = CardWhite,
            border = BorderStroke(1.dp, SoftBorderBlue),
            shadowElevation = 10.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Customize Quick-Log Strip",
                    style = MaterialTheme.typography.headlineMedium,
                    color = InkNavy
                )
                Text(
                    text = "Pick up to 5 habits. Both the quick-log strip and habit pills update together.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = InkMuted
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    QuickLogKind.entries.forEach { kind ->
                        val isChosen = kind in selected
                        Surface(
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .clickable {
                                    selected = if (isChosen) {
                                        if (selected.size > 1) selected - kind else selected
                                    } else {
                                        if (selected.size < 5) selected + kind else selected
                                    }
                                },
                            shape = RoundedCornerShape(14.dp),
                            color = if (isChosen) SurfaceContainer else CardWhite,
                            border = BorderStroke(
                                width = if (isChosen) 1.5.dp else 1.dp,
                                color = if (isChosen) InkNavy else SoftBorderBlue
                            )
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                SketchQuickLogIconView(kind = kind, size = 18.dp, tint = InkNavy)
                                Text(
                                    text = "${kind.label} (${kind.unitLabel})",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = InkNavy
                                )
                                if (isChosen) {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = "Selected",
                                        tint = InkNavy,
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable(onClick = onDismiss),
                        shape = CircleShape,
                        color = SurfaceContainer,
                        border = BorderStroke(1.dp, SoftBorderBlue)
                    ) {
                        Text(
                            text = "Cancel",
                            style = MaterialTheme.typography.labelLarge,
                            color = InkNavy,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                        )
                    }
                    Box(modifier = Modifier.width(8.dp))
                    Surface(
                        modifier = Modifier
                            .testTag("save_quick_logs_button")
                            .clip(CircleShape)
                            .clickable { onSave(QuickLogKind.entries.filter { it in selected }) },
                        shape = CircleShape,
                        color = InkNavy
                    ) {
                        Text(
                            text = "Save",
                            style = MaterialTheme.typography.labelLarge,
                            color = OnInkNavy,
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp)
                        )
                    }
                }
            }
        }
    }
}
