package com.example.ui.screens

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.RotateLeft
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.Flip
import androidx.compose.material.icons.filled.PhotoFilter
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.photo.PhotoCropAspect
import com.example.photo.PhotoEditorEngine
import com.example.photo.PhotoFilterPreset
import com.example.ui.components.StudioHairlineDivider
import com.example.ui.components.rememberTactileInteraction
import com.example.ui.components.tactilePressScale
import com.example.ui.theme.StudioStageBackdrop
import com.example.ui.viewmodel.PhotoEditorUiState
import com.example.ui.viewmodel.PhotoToolTab
import java.util.Locale

import com.example.perf.ThermalPolicy
import com.example.perf.ThermalScalingPolicy
import com.example.ui.components.ThermalNoticeBanner

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PhotoEditorTabScreen(
    state: PhotoEditorUiState,
    thermalPolicy: ThermalScalingPolicy = ThermalPolicy.NORMAL_POLICY,
    onPickPhoto: (android.net.Uri) -> Unit,
    onSelectTab: (PhotoToolTab) -> Unit,
    onRotateLeft: () -> Unit,
    onRotateRight: () -> Unit,
    onFlip: () -> Unit,
    onSelectAspect: (PhotoCropAspect) -> Unit,
    onSelectFilter: (PhotoFilterPreset) -> Unit,
    onAdjust: (brightness: Float, contrast: Float, saturation: Float, sharpness: Float, denoise: Float) -> Unit,
    onToggleAutoLighting: () -> Unit,
    onAddCleanupPatch: (Float, Float) -> Unit,
    onUndoCleanupPatch: () -> Unit,
    onClearCleanupPatches: () -> Unit,
    onResetAll: () -> Unit,
    onExportPhoto: () -> Unit
) {
    val context = LocalContext.current
    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
        onResult = { uri -> uri?.let(onPickPhoto) }
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // Header bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text("Photo Studio", style = MaterialTheme.typography.titleMedium)
                Text(
                    text = "Non-destructive filters · Sharpen & Denoise",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(
                    onClick = {
                        photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                    modifier = Modifier
                        .height(42.dp)
                        .testTag("photo_upload_button")
                ) {
                    Icon(Icons.Default.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (state.previewBitmap == null) "Upload" else "Change")
                }
                if (state.previewBitmap != null) {
                    val saveInteraction = rememberTactileInteraction()
                    Button(
                        onClick = onExportPhoto,
                        enabled = !state.isExporting,
                        interactionSource = saveInteraction,
                        modifier = Modifier
                            .height(42.dp)
                            .tactilePressScale(saveInteraction)
                            .testTag("photo_export_button")
                    ) {
                        if (state.isExporting) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                        } else {
                            Icon(Icons.Default.SaveAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Save")
                        }
                    }
                }
            }
        }
        StudioHairlineDivider()

        ThermalNoticeBanner(
            policy = thermalPolicy,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
        )

        if (state.previewBitmap == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            Icons.Default.PhotoFilter,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(44.dp)
                        )
                        Text("Photo Enhancement & Filters", style = MaterialTheme.typography.headlineSmall)
                        Text(
                            text = "Upload any photo to crop, rotate, apply studio filters, sharpen details, reduce grain, balance lighting, or tap to clean up unwanted clutter.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Button(
                            onClick = {
                                photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("photo_empty_pick_button")
                        ) {
                            Icon(Icons.Default.AddPhotoAlternate, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Select Photo")
                        }
                    }
                }
            }
            return
        }

        // Live Preview Stage
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(0.46f)
                .background(StudioStageBackdrop)
                .padding(10.dp),
            contentAlignment = Alignment.Center
        ) {
            val bmp = state.previewBitmap
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = "Edited photo preview",
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(state.activeTab, bmp.width, bmp.height) {
                        if (state.activeTab == PhotoToolTab.CLEANUP) {
                            detectTapGestures { offset ->
                                PhotoEditorEngine.mapFitTapToImageFraction(
                                    tapX = offset.x,
                                    tapY = offset.y,
                                    containerW = size.width.toFloat(),
                                    containerH = size.height.toFloat(),
                                    imageW = bmp.width,
                                    imageH = bmp.height
                                )?.let { (xf, yf) ->
                                    onAddCleanupPatch(xf, yf)
                                }
                            }
                        }
                    }
            )

            androidx.compose.animation.AnimatedVisibility(
                visible = state.isProcessing,
                enter = fadeIn(tween(150)),
                exit = fadeOut(tween(150)),
                modifier = Modifier.align(Alignment.TopEnd)
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(6.dp))
                        Text("Enhancing…", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }

            androidx.compose.animation.AnimatedVisibility(
                visible = state.activeTab == PhotoToolTab.CLEANUP,
                enter = fadeIn(tween(180)),
                exit = fadeOut(tween(140)),
                modifier = Modifier.align(Alignment.BottomCenter)
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary)
                ) {
                    Text(
                        text = "Tap any clutter or overlay spot on the photo to blend it away",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }
        }
        StudioHairlineDivider()

        // Export status banner
        if (state.exportMessage != null || state.errorMessage != null) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = state.exportMessage ?: state.errorMessage.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (state.errorMessage != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.weight(1f)
                    )
                    if (state.exportedUri != null) {
                        TextButton(onClick = {
                            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "image/jpeg"
                                putExtra(Intent.EXTRA_STREAM, state.exportedUri)
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            context.startActivity(Intent.createChooser(shareIntent, "Share Photo"))
                        }) {
                            Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Share")
                        }
                    }
                }
            }
        }

        // Controls Panel + Tool Rail
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(0.54f)
                .background(MaterialTheme.colorScheme.surface)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 10.dp)
            ) {
                AnimatedContent(
                    targetState = state.activeTab,
                    transitionSpec = { fadeIn(tween(160)) togetherWith fadeOut(tween(120)) },
                    label = "photo_tool_panel"
                ) { activeToolTab ->
                    when (activeToolTab) {
                        PhotoToolTab.CROP -> {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(onClick = onRotateLeft, modifier = Modifier.weight(1f).height(48.dp)) {
                                    Icon(Icons.AutoMirrored.Filled.RotateLeft, contentDescription = "Rotate left", modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("-90°")
                                }
                                OutlinedButton(onClick = onRotateRight, modifier = Modifier.weight(1f).height(48.dp)) {
                                    Icon(Icons.AutoMirrored.Filled.RotateRight, contentDescription = "Rotate right", modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("+90°")
                                }
                                OutlinedButton(onClick = onFlip, modifier = Modifier.weight(1f).height(48.dp)) {
                                    Icon(Icons.Default.Flip, contentDescription = "Flip", modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Flip")
                                }
                            }
                            Text("Aspect Ratio Crop", style = MaterialTheme.typography.titleSmall)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                PhotoCropAspect.entries.forEach { aspect ->
                                    FilterChip(
                                        selected = state.params.cropAspect == aspect,
                                        onClick = { onSelectAspect(aspect) },
                                        label = { Text(aspect.label) },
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

                    PhotoToolTab.FILTERS -> {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Studio Filters", style = MaterialTheme.typography.titleSmall)
                                TextButton(onClick = onResetAll) {
                                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Reset All")
                                }
                            }
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                PhotoFilterPreset.entries.forEach { preset ->
                                    FilterChip(
                                        selected = state.params.filterPreset == preset,
                                        onClick = { onSelectFilter(preset) },
                                        label = { Text(preset.label) },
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

                    PhotoToolTab.ENHANCE -> {
                        val p = state.params
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text("Auto Lighting & Contrast Balance", style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        "Stretches shadow/highlight clarity automatically",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Switch(
                                    checked = p.autoLightingBalance,
                                    onCheckedChange = { onToggleAutoLighting() }
                                )
                            }
                            PhotoSlider("Sharpness", p.sharpness, 0f..1f) { onAdjust(p.brightness, p.contrast, p.saturation, it, p.denoise) }
                            PhotoSlider("Denoise", p.denoise, 0f..1f) { onAdjust(p.brightness, p.contrast, p.saturation, p.sharpness, it) }
                            PhotoSlider("Brightness", p.brightness, -0.5f..0.5f) { onAdjust(it, p.contrast, p.saturation, p.sharpness, p.denoise) }
                            PhotoSlider("Contrast", p.contrast, -0.5f..0.5f) { onAdjust(p.brightness, it, p.saturation, p.sharpness, p.denoise) }
                            PhotoSlider("Saturation", p.saturation, -1f..1f) { onAdjust(p.brightness, p.contrast, it, p.sharpness, p.denoise) }
                        }
                    }

                    PhotoToolTab.CLEANUP -> {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text("Overlay & Clutter Cleanup", style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = "Tap directly on unwanted text, corner marks, or visual clutter in the preview above to smoothly blend it away using surrounding pixels. (${state.params.cleanupPatches.size} spots applied)",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = onUndoCleanupPatch,
                                    enabled = state.params.cleanupPatches.isNotEmpty(),
                                    modifier = Modifier.weight(1f).height(48.dp)
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Undo Spot")
                                }
                                OutlinedButton(
                                    onClick = onClearCleanupPatches,
                                    enabled = state.params.cleanupPatches.isNotEmpty(),
                                    modifier = Modifier.weight(1f).height(48.dp)
                                ) {
                                    Text("Clear All")
                                }
                            }
                        }
                    }
                    }
                }
            }

            // Photo Tool Rail
            StudioHairlineDivider()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.background)
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                PhotoToolTab.entries.forEach { tab ->
                    val selected = state.activeTab == tab
                    val icon = when (tab) {
                        PhotoToolTab.CROP -> Icons.Default.Crop
                        PhotoToolTab.FILTERS -> Icons.Default.AutoFixHigh
                        PhotoToolTab.ENHANCE -> Icons.Default.Tune
                        PhotoToolTab.CLEANUP -> Icons.Default.CleaningServices
                    }
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                        modifier = Modifier
                            .height(48.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                            .clickable { onSelectTab(tab) }
                            .padding(horizontal = 16.dp, vertical = 4.dp)
                    ) {
                        Icon(
                            icon,
                            contentDescription = tab.label,
                            tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = tab.label,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PhotoSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit
) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.width(84.dp))
        Slider(
            value = value,
            onValueChange = onChange,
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
            modifier = Modifier.width(46.dp)
        )
    }
}
