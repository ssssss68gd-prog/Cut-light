package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.model.TextOverlay
import com.example.data.model.TimelineClip
import com.example.data.model.TransitionType
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun CutToolPanel(
    clip: TimelineClip,
    onSplitAtPlayhead: () -> Unit,
    onTrimStartToPlayhead: () -> Unit,
    onTrimEndToPlayhead: () -> Unit,
    onTrimRangeChange: (Long, Long) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (!clip.isImage) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onSplitAtPlayhead,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("split_clip_button")
                ) {
                    Icon(Icons.Default.ContentCut, contentDescription = "Split clip", modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Split")
                }
                OutlinedButton(
                    onClick = onTrimStartToPlayhead,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("trim_in_button")
                ) {
                    Text("Trim In")
                }
                OutlinedButton(
                    onClick = onTrimEndToPlayhead,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("trim_out_button")
                ) {
                    Text("Trim Out")
                }
            }
        }

        val maxDur = clip.sourceDurationMs.toFloat().coerceAtLeast(1000f)
        val safeEnd = clip.trimEndMs.toFloat().coerceIn(300f, maxDur)
        val safeStart = if (clip.isImage) 0f else clip.trimStartMs.toFloat().coerceIn(0f, (safeEnd - 300f).coerceAtLeast(0f))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                if (clip.isImage) "Photo Display" else "In: ${formatTimecode(clip.trimStartMs)}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text("Duration: ${formatDurationShort(clip.effectiveDurationMs)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
            Text(
                if (clip.isImage) "Max 10s" else "Out: ${formatTimecode(clip.trimEndMs)}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        RangeSlider(
            value = safeStart..safeEnd,
            onValueChange = { range ->
                val start = if (clip.isImage) 0L else range.start.toLong()
                val end = range.endInclusive.toLong().coerceAtLeast(start + 300L)
                onTrimRangeChange(start, end)
            },
            valueRange = 0f..maxDur,
            colors = SliderDefaults.colors(
                thumbColor = MaterialTheme.colorScheme.primary,
                activeTrackColor = MaterialTheme.colorScheme.primary
            )
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AudioAndSpeedToolPanel(
    clip: TimelineClip,
    onVolumeChanged: (Float) -> Unit,
    onSpeedSelected: (Float) -> Unit
) {
    val presets = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (clip.isImage) {
            Text(
                text = "Photo clips are silent. Adjust display duration in the Cut tab.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = { onVolumeChanged(if (clip.volume <= 0.02f) 1.0f else 0f) },
                    modifier = Modifier.testTag("mute_clip_button")
                ) {
                    Icon(
                        if (clip.volume <= 0.02f) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                        contentDescription = "Toggle mute",
                        tint = if (clip.volume <= 0.02f) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                    )
                }
                Text("Volume", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.width(64.dp))
                Slider(
                    value = clip.volume.coerceIn(0f, 2f),
                    onValueChange = onVolumeChanged,
                    valueRange = 0f..2f,
                    modifier = Modifier.weight(1f),
                    colors = SliderDefaults.colors(
                        thumbColor = MaterialTheme.colorScheme.primary,
                        activeTrackColor = MaterialTheme.colorScheme.primary
                    )
                )
                Text(
                    text = "${(clip.volume * 100).roundToInt()}%",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.width(48.dp)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Playback Speed", style = MaterialTheme.typography.titleSmall)
                Text(
                    text = String.format(Locale.US, "%.2fx · %s", clip.speed, formatDurationShort(clip.effectiveDurationMs)),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                presets.forEach { preset ->
                    val selected = kotlin.math.abs(clip.speed - preset) < 0.05f
                    FilterChip(
                        selected = selected,
                        onClick = { onSpeedSelected(preset) },
                        label = { Text("${preset}x") },
                        modifier = Modifier.height(48.dp),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.primary
                        )
                    )
                }
            }
        }
    }
}

@Composable
fun EnhanceAndColorToolPanel(
    clip: TimelineClip,
    onEnhanceChanged: (brightness: Float, contrast: Float, saturation: Float, exposure: Float, sharpness: Float, denoise: Float) -> Unit,
    onReset: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Quality & Color Correction", style = MaterialTheme.typography.titleSmall)
            TextButton(onClick = onReset, modifier = Modifier.testTag("reset_color_button")) {
                Icon(Icons.Default.Refresh, contentDescription = "Reset enhance", modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Reset")
            }
        }
        EnhanceSliderRow("Sharpness", clip.sharpness, 0f..1f) {
            onEnhanceChanged(clip.brightness, clip.contrast, clip.saturation, clip.exposure, it, clip.denoise)
        }
        EnhanceSliderRow("Denoise", clip.denoise, 0f..1f) {
            onEnhanceChanged(clip.brightness, clip.contrast, clip.saturation, clip.exposure, clip.sharpness, it)
        }
        EnhanceSliderRow("Brightness", clip.brightness, -0.6f..0.6f) {
            onEnhanceChanged(it, clip.contrast, clip.saturation, clip.exposure, clip.sharpness, clip.denoise)
        }
        EnhanceSliderRow("Contrast", clip.contrast, -0.6f..0.6f) {
            onEnhanceChanged(clip.brightness, it, clip.saturation, clip.exposure, clip.sharpness, clip.denoise)
        }
        EnhanceSliderRow("Saturation", clip.saturation, -1f..1f) {
            onEnhanceChanged(clip.brightness, clip.contrast, it, clip.exposure, clip.sharpness, clip.denoise)
        }
        EnhanceSliderRow("Exposure", clip.exposure, -0.8f..0.8f) {
            onEnhanceChanged(clip.brightness, clip.contrast, clip.saturation, it, clip.sharpness, clip.denoise)
        }
    }
}

@Composable
private fun EnhanceSliderRow(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.width(86.dp)
        )
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onValueChange,
            valueRange = range,
            modifier = Modifier.weight(1f),
            colors = SliderDefaults.colors(
                thumbColor = MaterialTheme.colorScheme.primary,
                activeTrackColor = MaterialTheme.colorScheme.primary
            )
        )
        Text(
            text = String.format(Locale.US, "%+.2f", value),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(48.dp)
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TextToolPanel(
    overlays: List<TextOverlay>,
    selectedOverlay: TextOverlay?,
    totalDurationMs: Long,
    onAddOverlay: () -> Unit,
    onSelectOverlay: (String) -> Unit,
    onUpdateOverlay: (TextOverlay) -> Unit,
    onDeleteOverlay: (String) -> Unit
) {
    val palette = listOf(0xFFECEFF4L, 0xFF7CC6D4L, 0xFFD4A974L, 0xFF52B788L, 0xFFE06C75L)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Text Overlays (${overlays.size})", style = MaterialTheme.typography.titleSmall)
            Button(
                onClick = onAddOverlay,
                modifier = Modifier
                    .height(48.dp)
                    .testTag("add_text_overlay_button")
            ) {
                Icon(Icons.Default.Add, contentDescription = "Add text", modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("Add Text")
            }
        }

        if (overlays.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                overlays.forEach { item ->
                    FilterChip(
                        selected = item.id == selectedOverlay?.id,
                        onClick = { onSelectOverlay(item.id) },
                        label = { Text(item.text.take(16).ifEmpty { "Text" }) },
                        modifier = Modifier.height(48.dp),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.primary
                        )
                    )
                }
            }
        }

        if (selectedOverlay != null) {
            OutlinedTextField(
                value = selectedOverlay.text,
                onValueChange = { onUpdateOverlay(selectedOverlay.copy(text = it.take(120))) },
                label = { Text("Overlay Text") },
                singleLine = false,
                maxLines = 2,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("overlay_text_input")
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    palette.forEach { hex ->
                        val isChosen = selectedOverlay.colorHex == hex
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(Color(hex))
                                .border(
                                    width = if (isChosen) 3.dp else 1.dp,
                                    color = if (isChosen) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.35f),
                                    shape = CircleShape
                                )
                                .clickable { onUpdateOverlay(selectedOverlay.copy(colorHex = hex)) }
                        )
                    }
                }
                IconButton(onClick = { onDeleteOverlay(selectedOverlay.id) }) {
                    Icon(
                        Icons.Default.DeleteOutline,
                        contentDescription = "Delete text overlay",
                        tint = MaterialTheme.colorScheme.error
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Size", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.width(68.dp))
                Slider(
                    value = selectedOverlay.fontSizeSp,
                    onValueChange = { onUpdateOverlay(selectedOverlay.copy(fontSizeSp = it)) },
                    valueRange = 14f..42f,
                    modifier = Modifier.weight(1f)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Vertical", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.width(68.dp))
                Slider(
                    value = selectedOverlay.yFraction,
                    onValueChange = { onUpdateOverlay(selectedOverlay.copy(yFraction = it)) },
                    valueRange = 0.12f..0.88f,
                    modifier = Modifier.weight(1f)
                )
            }

            val maxRange = totalDurationMs.toFloat().coerceAtLeast(1000f)
            val safeOverlayEnd = selectedOverlay.endMs.toFloat().coerceIn(300f, maxRange)
            val safeOverlayStart = selectedOverlay.startMs.toFloat().coerceIn(0f, (safeOverlayEnd - 300f).coerceAtLeast(0f))
            Text(
                text = "Visible: ${formatTimecode(selectedOverlay.startMs)} → ${formatTimecode(selectedOverlay.endMs)}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            RangeSlider(
                value = safeOverlayStart..safeOverlayEnd,
                onValueChange = { range ->
                    val start = range.start.toLong()
                    val end = range.endInclusive.toLong().coerceAtLeast(start + 300L)
                    onUpdateOverlay(selectedOverlay.copy(startMs = start, endMs = end))
                },
                valueRange = 0f..maxRange
            )
        } else {
            Text(
                text = "Tap Add Text or insert hooks directly from AI Assist.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TransitionToolPanel(
    clip: TimelineClip,
    onTransitionSelected: (TransitionType) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("Clip Entry Transition", style = MaterialTheme.typography.titleSmall)
        Text(
            text = "Smooth GPU fade/dissolve envelopes for crisp cuts on modest hardware.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            TransitionType.entries.forEach { transition ->
                FilterChip(
                    selected = clip.transitionType == transition,
                    onClick = { onTransitionSelected(transition) },
                    label = { Text(transition.label) },
                    modifier = Modifier.height(48.dp),
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                        selectedLabelColor = MaterialTheme.colorScheme.primary
                    )
                )
            }
        }
    }
}

@Composable
fun ReorderToolPanel(
    clipIndex: Int,
    clipCount: Int,
    onMoveLeft: () -> Unit,
    onMoveRight: () -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = "Clip ${clipIndex + 1} of $clipCount",
            style = MaterialTheme.typography.titleSmall
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = onMoveLeft,
                enabled = clipIndex > 0,
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("move_clip_left_button")
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Move earlier", modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("Earlier")
            }
            OutlinedButton(
                onClick = onMoveRight,
                enabled = clipIndex < clipCount - 1,
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("move_clip_right_button")
            ) {
                Text("Later")
                Spacer(Modifier.width(4.dp))
                Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = "Move later", modifier = Modifier.size(18.dp))
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = onDuplicate,
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("duplicate_clip_button")
            ) {
                Icon(Icons.Default.ContentCopy, contentDescription = "Duplicate clip", modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Duplicate")
            }
            Button(
                onClick = onDelete,
                enabled = clipCount > 1,
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("delete_clip_button")
            ) {
                Icon(Icons.Default.DeleteOutline, contentDescription = "Delete clip", modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Delete")
            }
        }
    }
}
