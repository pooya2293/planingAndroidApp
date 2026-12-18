package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.example.ui.theme.CardWhite
import com.example.ui.theme.InkNavy
import com.example.ui.theme.SoftBorderBlue
import com.example.ui.theme.SurfaceLow
import com.example.ui.theme.OnInkNavy

sealed interface ActiveMetricDialog {
    data object Calories : ActiveMetricDialog
    data object Protein : ActiveMetricDialog
    data object QuickMeal : ActiveMetricDialog
    data class Habit(val kind: com.example.data.model.QuickLogKind) : ActiveMetricDialog
}

@Composable
fun NumericMetricEditDialog(
    title: String,
    unitLabel: String,
    initialValue: String,
    isDecimal: Boolean = false,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var value by remember { mutableStateOf(initialValue) }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(26.dp),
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
                    text = title,
                    style = MaterialTheme.typography.headlineSmall,
                    color = InkNavy
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(SurfaceLow)
                            .border(1.dp, SoftBorderBlue, RoundedCornerShape(12.dp))
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                    ) {
                        BasicTextField(
                            value = value,
                            onValueChange = { value = it },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = if (isDecimal) KeyboardType.Decimal else KeyboardType.Number
                            ),
                            textStyle = MaterialTheme.typography.titleMedium.copy(color = InkNavy),
                            cursorBrush = SolidColor(InkNavy),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    Text(
                        text = unitLabel,
                        style = MaterialTheme.typography.titleMedium,
                        color = InkNavy
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(onClick = onDismiss),
                        shape = RoundedCornerShape(12.dp),
                        color = SurfaceLow,
                        border = BorderStroke(1.dp, SoftBorderBlue)
                    ) {
                        Text(
                            text = "Cancel",
                            style = MaterialTheme.typography.labelLarge,
                            color = InkNavy,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                        )
                    }
                    Box(modifier = Modifier.padding(horizontal = 4.dp))
                    Surface(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onSave(value) },
                        shape = RoundedCornerShape(12.dp),
                        color = InkNavy
                    ) {
                        Text(
                            text = "Save",
                            style = MaterialTheme.typography.labelLarge,
                            color = OnInkNavy,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 7.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun QuickMealPresetDialog(
    onAddPreset: (calories: Int, protein: Int) -> Unit,
    onDismiss: () -> Unit
) {
    val presets = listOf(
        Triple("Light Snack", 180, 8),
        Triple("Protein Shake", 220, 26),
        Triple("Balanced Meal", 520, 34)
    )

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(26.dp),
            color = CardWhite,
            border = BorderStroke(1.dp, SoftBorderBlue),
            shadowElevation = 10.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Quick Meal Log",
                    style = MaterialTheme.typography.headlineSmall,
                    color = InkNavy
                )
                presets.forEach { (name, kcal, prot) ->
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .clickable {
                                onAddPreset(kcal, prot)
                                onDismiss()
                            },
                        shape = RoundedCornerShape(16.dp),
                        color = SurfaceLow,
                        border = BorderStroke(1.dp, SoftBorderBlue)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(name, style = MaterialTheme.typography.bodyLarge, color = InkNavy)
                            Text("+$kcal kcal • +${prot}g", style = MaterialTheme.typography.labelSmall, color = InkNavy)
                        }
                    }
                }
                Surface(
                    modifier = Modifier
                        .align(Alignment.End)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(onClick = onDismiss),
                    shape = RoundedCornerShape(10.dp),
                    color = InkNavy
                ) {
                    Text(
                        text = "Close",
                        style = MaterialTheme.typography.labelLarge,
                        color = OnInkNavy,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                    )
                }
            }
        }
    }
}
