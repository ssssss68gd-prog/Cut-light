package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AddComment
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SecondaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.data.model.AiProvider
import com.example.data.model.AiQuickAction
import com.example.ui.viewmodel.AiAssistantUiState

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AiAssistantSheet(
    uiState: AiAssistantUiState,
    timelineContext: String,
    startInSettingsTab: Boolean = false,
    allowInsertOverlay: Boolean = true,
    onPromptChange: (String) -> Unit,
    onQuickAction: (AiQuickAction) -> Unit,
    onSendPrompt: () -> Unit,
    onSaveSettings: (AiProvider, String, String) -> Unit,
    onClearApiKey: () -> Unit,
    onInsertAsOverlay: ((String) -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val clipboard = LocalClipboardManager.current

    var selectedTab by remember(startInSettingsTab) {
        mutableIntStateOf(if (startInSettingsTab || !uiState.settings.isConfigured) 1 else 0)
    }

    var draftProvider by remember(uiState.settings.provider) { mutableStateOf(uiState.settings.provider) }
    var draftKey by remember(uiState.settings.apiKey) { mutableStateOf(uiState.settings.apiKey) }
    var draftModel by remember(uiState.settings.modelOverride) { mutableStateOf(uiState.settings.modelOverride) }
    var showKey by remember { mutableStateOf(false) }
    var copiedNotice by remember { mutableStateOf(false) }

    LaunchedEffect(copiedNotice) {
        if (copiedNotice) {
            kotlinx.coroutines.delay(1800)
            copiedNotice = false
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Default.AutoAwesome,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(Modifier.width(8.dp))
                    Column {
                        Text("Optional BYOK AI Assistant", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = if (uiState.settings.isConfigured) {
                                "${uiState.settings.provider.displayName} · ${uiState.settings.activeModel}"
                            } else {
                                "Offline editing works anytime · Add a key to enable AI"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.Close, contentDescription = "Close AI drawer")
                }
            }

            SecondaryTabRow(
                selectedTabIndex = selectedTab,
                containerColor = MaterialTheme.colorScheme.surfaceVariant,
                divider = { StudioHairlineDivider() }
            ) {
                Tab(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    text = { Text("Assistant") },
                    modifier = Modifier.testTag("ai_tab_assistant")
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    text = { Text("Provider & Key") },
                    modifier = Modifier.testTag("ai_tab_settings")
                )
            }

            AnimatedContent(
                targetState = selectedTab,
                transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(130)) },
                label = "ai_sheet_tab"
            ) { tabIdx ->
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (tabIdx == 0) {
                if (!uiState.settings.isConfigured) {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant
                        ),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary)
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Bring Your Own API Key",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.secondary
                            )
                            Text(
                                text = "Choose Gemini, OpenAI, Claude, or Grok in Provider & Key to generate hooks, scripts, or captions. Basic video editing stays 100% offline.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Button(
                                onClick = { selectedTab = 1 },
                                modifier = Modifier.height(48.dp)
                            ) {
                                Icon(Icons.Default.Key, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Configure API Key")
                            }
                        }
                    }
                } else {
                    if (timelineContext.isNotBlank()) {
                        Text(
                            text = timelineContext,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    OutlinedTextField(
                        value = uiState.promptInput,
                        onValueChange = onPromptChange,
                        label = { Text("Topic or prompt (optional for quick chips)") },
                        placeholder = { Text("e.g. Budget desk setup tour under 30s") },
                        maxLines = 3,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("ai_prompt_input")
                    )

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AiQuickAction.entries.forEach { action ->
                            FilterChip(
                                selected = false,
                                onClick = { onQuickAction(action) },
                                label = { Text(action.label) },
                                enabled = !uiState.isGenerating,
                                modifier = Modifier.height(44.dp)
                            )
                        }
                    }

                    Button(
                        onClick = onSendPrompt,
                        enabled = !uiState.isGenerating,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("ai_send_button")
                    ) {
                        if (uiState.isGenerating) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("Thinking…")
                        } else {
                            Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Ask ${uiState.settings.provider.displayName}")
                        }
                    }

                    if (uiState.errorMessage != null) {
                        Text(
                            text = uiState.errorMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }

                    if (uiState.generatedText.isNotBlank()) {
                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.background
                            ),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                            modifier = Modifier.animateContentSize()
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = uiState.generatedByLabel,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = uiState.generatedText,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = {
                                            clipboard.setText(AnnotatedString(uiState.generatedText))
                                            copiedNotice = true
                                        },
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(44.dp)
                                    ) {
                                        Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(if (copiedNotice) "Copied" else "Copy")
                                    }
                                    if (allowInsertOverlay && onInsertAsOverlay != null) {
                                        Button(
                                            onClick = {
                                                val firstLine = uiState.generatedText
                                                    .lineSequence()
                                                    .firstOrNull { it.isNotBlank() }
                                                    ?.replace(Regex("^[0-9.\\-*•\\s]+"), "")
                                                    ?.take(90)
                                                    ?: uiState.generatedText.take(90)
                                                onInsertAsOverlay(firstLine)
                                            },
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(44.dp)
                                                .testTag("ai_insert_overlay_button")
                                        ) {
                                            Icon(Icons.Default.AddComment, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("Add Overlay")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                Text("Select AI Provider", style = MaterialTheme.typography.titleSmall)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AiProvider.entries.forEach { provider ->
                        FilterChip(
                            selected = draftProvider == provider,
                            onClick = { draftProvider = provider },
                            label = { Text(provider.displayName) },
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("provider_${provider.name}"),
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primary,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                            )
                        )
                    }
                }

                OutlinedTextField(
                    value = draftKey,
                    onValueChange = { draftKey = it },
                    label = { Text("${draftProvider.displayName} API Key") },
                    placeholder = { Text(draftProvider.keyHint) },
                    singleLine = true,
                    visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showKey = !showKey }) {
                            Icon(
                                if (showKey) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                contentDescription = if (showKey) "Hide API key" else "Show API key"
                            )
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("ai_api_key_input")
                )

                OutlinedTextField(
                    value = draftModel,
                    onValueChange = { draftModel = it },
                    label = { Text("Model ID (Optional)") },
                    placeholder = { Text("Default: ${draftProvider.defaultModel}") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("ai_model_input")
                )

                Text(
                    text = "Stored locally on this device only. Requests go straight to your selected provider when you ask for suggestions.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (uiState.settingsSavedBanner) {
                    Text(
                        text = "Provider settings saved locally.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.tertiary
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = {
                            onSaveSettings(draftProvider, draftKey, draftModel)
                            if (draftKey.trim().isNotEmpty()) {
                                selectedTab = 0
                            }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("save_ai_settings_button")
                    ) {
                        Text("Save Settings")
                    }
                    if (uiState.settings.isConfigured || draftKey.isNotBlank()) {
                        TextButton(
                            onClick = {
                                draftKey = ""
                                onClearApiKey()
                            },
                            modifier = Modifier.height(48.dp)
                        ) {
                            Text("Clear Key", color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
                }
            }
            Spacer(Modifier.height(10.dp))
        }
    }
}
