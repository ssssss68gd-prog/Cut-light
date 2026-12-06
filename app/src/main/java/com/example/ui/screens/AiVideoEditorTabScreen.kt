package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Refresh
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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import androidx.compose.material.icons.filled.AccountCircle
import com.example.data.model.AiProvider
import com.example.data.model.AiQuickAction
import com.example.data.model.AiSettings
import com.example.data.model.AiStylePreset
import com.example.perf.ThermalPolicy
import com.example.perf.ThermalScalingPolicy
import com.example.ui.components.AiAssistantSheet
import com.example.ui.components.StudioHairlineDivider
import com.example.ui.components.StudioStepBadge
import com.example.ui.components.ThermalNoticeBanner
import com.example.ui.components.formatDurationShort
import com.example.ui.components.rememberTactileInteraction
import com.example.ui.components.tactilePressScale
import com.example.ui.viewmodel.AiAssistantUiState
import com.example.ui.viewmodel.AiVideoEditorUiState
import java.io.File

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AiVideoEditorTabScreen(
    state: AiVideoEditorUiState,
    byokSettings: AiSettings,
    aiAssistantUiState: AiAssistantUiState,
    thermalPolicy: ThermalScalingPolicy = ThermalPolicy.NORMAL_POLICY,
    onImportMedia: (List<Uri>) -> Unit,
    onClearMedia: () -> Unit,
    onTopicChange: (String) -> Unit,
    onScriptChange: (String) -> Unit,
    onSelectStyle: (AiStylePreset) -> Unit,
    onGenerateDraft: () -> Unit,
    onOpenInVideoEditor: (String) -> Unit,
    onAiPromptChange: (String) -> Unit,
    onAiQuickAction: (AiQuickAction) -> Unit,
    onAiSendPrompt: () -> Unit,
    onSaveAiSettings: (AiProvider, String, String) -> Unit,
    onClearAiKey: () -> Unit,
    onSignInWithGoogle: () -> Unit,
    onSignOutGoogle: () -> Unit
) {
    var showByokSettings by remember { mutableStateOf(false) }

    val mixedMediaPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 15),
        onResult = { uris -> if (uris.isNotEmpty()) onImportMedia(uris) }
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("AI Script-to-Video Studio", style = MaterialTheme.typography.headlineSmall)
                    Text(
                        text = "Upload clips & photos, enter your script, and let AI sequence a playable draft.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = { showByokSettings = true }) {
                    Icon(Icons.Default.Key, contentDescription = "AI Key Settings", tint = MaterialTheme.colorScheme.primary)
                }
            }

            ThermalNoticeBanner(policy = thermalPolicy)

            // Step A: Upload Raw Video Clips & Photos
            val hasSourceMedia = state.sourceSnapshot?.clips?.isNotEmpty() == true
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        StudioStepBadge(
                            stepNumber = 1,
                            title = "Upload Videos & Photos",
                            isCompleted = hasSourceMedia
                        )
                        if (state.sourceSnapshot != null) {
                            TextButton(onClick = onClearMedia) {
                                Icon(Icons.Default.DeleteSweep, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Clear")
                            }
                        }
                    }

                    val clips = state.sourceSnapshot?.clips.orEmpty()
                    if (clips.isNotEmpty()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            clips.forEachIndexed { idx, clip ->
                                Column(
                                    modifier = Modifier.width(82.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(width = 82.dp, height = 58.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(MaterialTheme.colorScheme.surfaceVariant),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        val thumb = clip.thumbPaths.firstOrNull()?.let { File(it) }?.takeIf { it.exists() }
                                        if (thumb != null) {
                                            AsyncImage(
                                                model = thumb,
                                                contentDescription = clip.displayName,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.fillMaxSize()
                                            )
                                        } else {
                                            Icon(Icons.Default.Movie, contentDescription = null)
                                        }
                                        Surface(
                                            color = MaterialTheme.colorScheme.background.copy(alpha = 0.8f),
                                            shape = RoundedCornerShape(4.dp),
                                            modifier = Modifier
                                                .align(Alignment.TopStart)
                                                .padding(3.dp)
                                        ) {
                                            Text(
                                                text = if (clip.isImage) "IMG" else "VID",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                                            )
                                        }
                                    }
                                    Text(
                                        text = "#${idx + 1} ${clip.displayName}",
                                        style = MaterialTheme.typography.bodySmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }

                    OutlinedButton(
                        onClick = {
                            mixedMediaPicker.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
                            )
                        },
                        enabled = !state.isImportingMedia,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("ai_upload_media_button")
                    ) {
                        if (state.isImportingMedia) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                            Text("Importing Media…")
                        } else {
                            Icon(Icons.Default.AddPhotoAlternate, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text(if (clips.isEmpty()) "Select Raw Videos & Photos" else "Add More Clips / Photos (${clips.size} loaded)")
                        }
                    }
                }
            }

            // Step B: Topic, Script & Editing Vibe
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    StudioStepBadge(
                        stepNumber = 2,
                        title = "Topic, Script & Pacing Style",
                        isCompleted = state.topic.isNotBlank() || state.scriptNotes.isNotBlank()
                    )
                    OutlinedTextField(
                        value = state.topic,
                        onValueChange = onTopicChange,
                        label = { Text("Video Topic") },
                        placeholder = { Text("e.g. Morning coffee & desk productivity routine") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("ai_topic_input")
                    )
                    OutlinedTextField(
                        value = state.scriptNotes,
                        onValueChange = onScriptChange,
                        label = { Text("Script / Voiceover / Pacing Notes") },
                        placeholder = { Text("Hook: Start with wide desk shot. Beat 2: Quick close-up pour. End with clean call-to-action.") },
                        minLines = 3,
                        maxLines = 5,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("ai_script_input")
                    )

                    Text("Editing Style", style = MaterialTheme.typography.titleSmall)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AiStylePreset.entries.forEach { preset ->
                            FilterChip(
                                selected = state.stylePreset == preset,
                                onClick = { onSelectStyle(preset) },
                                label = { Text(preset.label) },
                                modifier = Modifier.height(48.dp),
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                    selectedLabelColor = MaterialTheme.colorScheme.primary
                                )
                            )
                        }
                    }
                    Text(
                        text = state.stylePreset.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Step C: User-Owned AI Account & Key
            val googleProfile = aiAssistantUiState.googleAccount
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    StudioStepBadge(
                        stepNumber = 3,
                        title = "Your AI Account & Key",
                        isCompleted = byokSettings.isConfigured
                    )

                    Text(
                        text = "AI Video runs directly on your own API key (and optional Google account). AS Editor never uses developer quotas.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                if (googleProfile?.isSignedIn == true) {
                                    showByokSettings = true
                                } else {
                                    onSignInWithGoogle()
                                }
                            },
                            enabled = !aiAssistantUiState.isSigningInWithGoogle,
                            modifier = Modifier
                                .height(46.dp)
                                .testTag("ai_video_google_button")
                        ) {
                            Icon(Icons.Default.AccountCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                when {
                                    aiAssistantUiState.isSigningInWithGoogle -> "Connecting Google…"
                                    googleProfile?.isSignedIn == true -> googleProfile.email
                                    else -> "Sign in with Google"
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        OutlinedButton(
                            onClick = { showByokSettings = true },
                            modifier = Modifier
                                .height(46.dp)
                                .testTag("ai_video_key_button")
                        ) {
                            Icon(Icons.Default.Key, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                if (byokSettings.isConfigured) {
                                    "${byokSettings.provider.displayName} Key Ready"
                                } else {
                                    "Add Your API Key"
                                }
                            )
                        }
                    }

                    if (state.errorMessage != null) {
                        Text(
                            text = state.errorMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }

                    val generateInteraction = rememberTactileInteraction()
                    Button(
                        onClick = {
                            if (!byokSettings.isConfigured) {
                                showByokSettings = true
                            } else {
                                onGenerateDraft()
                            }
                        },
                        enabled = !state.isGeneratingDraft && hasSourceMedia,
                        interactionSource = generateInteraction,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .tactilePressScale(generateInteraction)
                            .testTag("ai_generate_draft_button")
                    ) {
                        if (state.isGeneratingDraft) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                            Spacer(Modifier.width(10.dp))
                            Text("Sequencing Clips & Script…")
                        } else {
                            Icon(Icons.Default.AutoAwesome, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                when {
                                    !byokSettings.isConfigured -> "Connect API Key to Generate"
                                    state.generatedEdit == null -> "Generate Draft Video"
                                    else -> "Regenerate Draft"
                                }
                            )
                        }
                    }
                }
            }

            // Step D: Generated Scene-to-Script Draft Review & Handoff to Tab 1
            val generated = state.generatedEdit
            AnimatedVisibility(
                visible = generated != null,
                enter = fadeIn(tween(220)) + expandVertically(tween(220)),
                exit = fadeOut(tween(140))
            ) {
                if (generated != null) {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary)
                    ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(generated.projectTitle, style = MaterialTheme.typography.headlineSmall)
                                Text(
                                    text = "${generated.scenes.size} scenes · ${formatDurationShort(generated.snapshot.totalDurationMs)} · ${generated.modelUsedLabel}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            IconButton(onClick = onGenerateDraft, enabled = !state.isGeneratingDraft) {
                                Icon(Icons.Default.Refresh, contentDescription = "Regenerate")
                            }
                        }

                        Text(
                            text = generated.pacingSummary,
                            style = MaterialTheme.typography.bodyMedium
                        )

                        generated.scenes.forEach { scene ->
                            Surface(
                                color = MaterialTheme.colorScheme.surface,
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = "Scene ${scene.sceneOrder} · ${scene.mediaLabel}",
                                            style = MaterialTheme.typography.titleSmall
                                        )
                                        Text(
                                            text = "${formatDurationShort(scene.durationMs)} · ${scene.transitionType.label}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.secondary
                                        )
                                    }
                                    if (scene.captionText.isNotEmpty()) {
                                        Text(
                                            text = "Caption: \"${scene.captionText}\"",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    Text(
                                        text = scene.scriptBeatNote,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }

                        StudioHairlineDivider()

                        val openEditorInteraction = rememberTactileInteraction()
                        Button(
                            onClick = { onOpenInVideoEditor(generated.snapshot.project.id) },
                            interactionSource = openEditorInteraction,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .tactilePressScale(openEditorInteraction)
                                .testTag("open_ai_draft_in_editor_button")
                        ) {
                            Icon(Icons.Default.Edit, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Fine-Tune & Export in Video Editor")
                        }
                    }
                }
                }
            }
            Spacer(Modifier.height(12.dp))
        }
    }

    if (showByokSettings) {
        AiAssistantSheet(
            uiState = aiAssistantUiState,
            timelineContext = "",
            startInSettingsTab = true,
            allowInsertOverlay = false,
            onPromptChange = onAiPromptChange,
            onQuickAction = onAiQuickAction,
            onSendPrompt = onAiSendPrompt,
            onSaveSettings = onSaveAiSettings,
            onClearApiKey = onClearAiKey,
            onSignInWithGoogle = onSignInWithGoogle,
            onSignOutGoogle = onSignOutGoogle,
            onDismiss = { showByokSettings = false }
        )
    }
}
