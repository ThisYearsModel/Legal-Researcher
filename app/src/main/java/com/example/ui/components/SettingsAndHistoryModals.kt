package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.OfflinePin
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import com.example.ai.OpenAiCompatibleRestClient
import com.example.model.AiEngineProvider
import com.example.model.ByokSettings
import com.example.model.RecentSearchSummary
import com.example.ui.theme.StrongAuthorityBg
import com.example.ui.theme.StrongAuthorityBorder
import com.example.ui.theme.StrongAuthorityFg
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ByokSettingsDialog(
    currentSettings: ByokSettings,
    onDismiss: () -> Unit,
    onSave: (ByokSettings) -> Unit
) {
    var provider by rememberSaveable(currentSettings) { mutableStateOf(currentSettings.provider) }
    var apiKey by rememberSaveable(currentSettings) { mutableStateOf(currentSettings.apiKey) }
    var proxyUrl by rememberSaveable(currentSettings) { mutableStateOf(currentSettings.corsProxyUrl) }
    var openAiBaseUrl by rememberSaveable(currentSettings) {
        mutableStateOf(currentSettings.openAiBaseUrl.ifBlank { "http://127.0.0.1:11434/v1" })
    }
    var openAiModel by rememberSaveable(currentSettings) {
        mutableStateOf(currentSettings.openAiModel.ifBlank { "llama3.1:8b" })
    }
    var openAiApiKey by rememberSaveable(currentSettings) { mutableStateOf(currentSettings.openAiApiKey) }
    var showKey by rememberSaveable { mutableStateOf(false) }
    var discoveredModels by remember { mutableStateOf<List<String>>(emptyList()) }
    var isFetchingModels by remember { mutableStateOf(false) }
    var fetchModelsError by remember { mutableStateOf<String?>(null) }
    val modalScope = rememberCoroutineScope()
    val modelClient = remember { OpenAiCompatibleRestClient() }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Key,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = "AI Engine & Feed Settings",
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "AI RESEARCH ENGINE",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    FilterChip(
                        selected = provider == AiEngineProvider.GEMINI,
                        onClick = { provider = AiEngineProvider.GEMINI },
                        label = { Text("Google Gemini API") },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("provider_gemini_chip")
                    )
                    FilterChip(
                        selected = provider == AiEngineProvider.OPENAI_COMPATIBLE,
                        onClick = { provider = AiEngineProvider.OPENAI_COMPATIBLE },
                        label = { Text("ChatGPT / Claude / Ollama") },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("provider_local_chip")
                    )
                }

                if (provider == AiEngineProvider.GEMINI) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "How to get a Google AI Studio API Key (3 Steps):",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Text(
                                text = "1. Open aistudio.google.com and sign in with your Google account.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Text(
                                text = "2. Click 'Get API key' → 'Create API key' (1-Call Quota-Saver mode).",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Text(
                                text = "3. Paste your key below. Saved locally on your device only.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }

                    Text(
                        text = "Leave blank to use Firebase AI Logic if configured, or switch to ChatGPT / Claude / Ollama when Gemini runs out of quota.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    OutlinedTextField(
                        value = apiKey,
                        onValueChange = { apiKey = it },
                        label = { Text("Google AI Studio API Key (Optional)") },
                        placeholder = { Text("AIza...") },
                        singleLine = true,
                        visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            Row {
                                IconButton(onClick = { showKey = !showKey }) {
                                    Icon(
                                        imageVector = if (showKey) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                        contentDescription = if (showKey) "Hide API key" else "Show API key"
                                    )
                                }
                                if (apiKey.isNotEmpty()) {
                                    IconButton(onClick = { apiKey = "" }) {
                                        Icon(
                                            imageVector = Icons.Default.Clear,
                                            contentDescription = "Clear API key"
                                        )
                                    }
                                }
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("byok_api_key_input")
                    )
                } else {
                    Surface(
                        color = StrongAuthorityBg,
                        border = BorderStroke(1.dp, StrongAuthorityBorder),
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "Alternative Cloud & Local AI Engines",
                                style = MaterialTheme.typography.titleSmall,
                                color = StrongAuthorityFg
                            )
                            Text(
                                text = "• Best Reliability: OpenAI (ChatGPT gpt-4.1-mini), Anthropic Claude (claude-sonnet-5-5), or OpenRouter (access Claude, ChatGPT & free models with 1 key).",
                                style = MaterialTheme.typography.bodySmall,
                                color = StrongAuthorityFg
                            )
                            Text(
                                text = "• Generous Free Cloud Tier: Mistral AI (mistral-small-latest) or OpenRouter ':free' models avoid Groq's tight per-minute token caps.",
                                style = MaterialTheme.typography.bodySmall,
                                color = StrongAuthorityFg
                            )
                            Text(
                                text = "• Unlimited Offline: Local Ollama on port 11434 with blank API Key.",
                                style = MaterialTheme.typography.bodySmall,
                                color = StrongAuthorityFg
                            )
                        }
                    }

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        AssistChip(
                            onClick = {
                                openAiBaseUrl = "https://api.openai.com/v1"
                                openAiModel = "gpt-4.1-mini"
                                discoveredModels = emptyList()
                                fetchModelsError = null
                            },
                            label = { Text("ChatGPT (OpenAI)") },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("preset_openai_chatgpt")
                        )
                        AssistChip(
                            onClick = {
                                openAiBaseUrl = "https://api.anthropic.com/v1"
                                openAiModel = "claude-sonnet-5-5"
                                discoveredModels = emptyList()
                                fetchModelsError = null
                            },
                            label = { Text("Claude (Anthropic)") },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("preset_anthropic_claude")
                        )
                        AssistChip(
                            onClick = {
                                openAiBaseUrl = "https://openrouter.ai/api/v1"
                                openAiModel = "openai/gpt-4.1-mini"
                                discoveredModels = emptyList()
                                fetchModelsError = null
                            },
                            label = { Text("OpenRouter (All/Free)") },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("preset_openrouter")
                        )
                        AssistChip(
                            onClick = {
                                openAiBaseUrl = "https://api.mistral.ai/v1"
                                openAiModel = "mistral-small-latest"
                                discoveredModels = emptyList()
                                fetchModelsError = null
                            },
                            label = { Text("Mistral (Free Tier)") },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("preset_mistral")
                        )
                        AssistChip(
                            onClick = {
                                openAiBaseUrl = "https://api.groq.com/openai/v1"
                                openAiModel = "openai/gpt-oss-120b"
                                discoveredModels = emptyList()
                                fetchModelsError = null
                            },
                            label = { Text("Groq Cloud") },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("preset_groq_cloud")
                        )
                        AssistChip(
                            onClick = {
                                openAiBaseUrl = "http://127.0.0.1:11434/v1"
                                if (openAiModel.isBlank() || openAiModel.contains("gpt") || openAiModel.contains("claude") || openAiModel.contains("mistral")) {
                                    openAiModel = "llama3.1:8b"
                                }
                                openAiApiKey = ""
                                discoveredModels = emptyList()
                                fetchModelsError = null
                            },
                            label = { Text("Ollama on Phone") },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("preset_ollama_phone")
                        )
                        AssistChip(
                            onClick = {
                                openAiBaseUrl = "http://192.168.1.100:1234/v1"
                                if (openAiModel.isBlank()) {
                                    openAiModel = "local-model"
                                }
                                discoveredModels = emptyList()
                                fetchModelsError = null
                            },
                            label = { Text("LM Studio / LAN") },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("preset_lmstudio_lan")
                        )
                    }

                    OutlinedTextField(
                        value = openAiBaseUrl,
                        onValueChange = { openAiBaseUrl = it },
                        label = { Text("API Base URL (OpenAI / Claude / Ollama)") },
                        placeholder = { Text("https://api.openai.com/v1") },
                        singleLine = true,
                        supportingText = {
                            Text("Supports OpenAI, Anthropic Claude, OpenRouter, Mistral, Groq & localhost Ollama.")
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("openai_base_url_input")
                    )

                    OutlinedTextField(
                        value = openAiModel,
                        onValueChange = { openAiModel = it },
                        label = { Text("Model ID (exact name in Ollama/Groq)") },
                        placeholder = { Text("openai/gpt-oss-120b or llama3.1:8b") },
                        singleLine = true,
                        supportingText = {
                            Text("Unavailable models auto-switch to a live chat model when possible.")
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("openai_model_input")
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = {
                                isFetchingModels = true
                                fetchModelsError = null
                                modalScope.launch {
                                    val result = runCatching {
                                        modelClient.fetchAvailableModels(openAiBaseUrl, openAiApiKey)
                                    }
                                    isFetchingModels = false
                                    result.onSuccess { models ->
                                        discoveredModels = models
                                        if (models.isEmpty()) {
                                            fetchModelsError = "No chat models returned from /models."
                                        } else if (openAiModel.isBlank() || models.none { it.equals(openAiModel.trim(), ignoreCase = true) }) {
                                            openAiModel = models.first()
                                        }
                                    }.onFailure { err ->
                                        fetchModelsError = err.message ?: "Failed to load models."
                                    }
                                }
                            },
                            enabled = !isFetchingModels && openAiBaseUrl.isNotBlank(),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("load_live_models_button")
                        ) {
                            if (isFetchingModels) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Loading...")
                            } else {
                                Text("Load Live Models")
                            }
                        }
                    }

                    fetchModelsError?.let { errMsg ->
                        Text(
                            text = errMsg,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }

                    if (discoveredModels.isNotEmpty()) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            discoveredModels.take(8).forEach { modelId ->
                                FilterChip(
                                    selected = openAiModel.trim().equals(modelId, ignoreCase = true),
                                    onClick = { openAiModel = modelId },
                                    label = {
                                        Text(
                                            text = modelId,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    },
                                    modifier = Modifier.heightIn(min = 48.dp)
                                )
                            }
                        }
                    }

                    OutlinedTextField(
                        value = openAiApiKey,
                        onValueChange = { openAiApiKey = it },
                        label = { Text("Bearer API Key (Leave blank for local Ollama)") },
                        placeholder = { Text("Optional") },
                        singleLine = true,
                        visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            Row {
                                IconButton(onClick = { showKey = !showKey }) {
                                    Icon(
                                        imageVector = if (showKey) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                        contentDescription = if (showKey) "Hide API key" else "Show API key"
                                    )
                                }
                                if (openAiApiKey.isNotEmpty()) {
                                    IconButton(onClick = { openAiApiKey = "" }) {
                                        Icon(
                                            imageVector = Icons.Default.Clear,
                                            contentDescription = "Clear API key"
                                        )
                                    }
                                }
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("openai_api_key_input")
                    )
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                OutlinedTextField(
                    value = proxyUrl,
                    onValueChange = { proxyUrl = it },
                    label = { Text("Custom CORS / Feed Proxy URL (Optional)") },
                    placeholder = { Text("https://your-worker.example.com/?url=") },
                    singleLine = true,
                    supportingText = {
                        Text("Optional proxy prefix for The National Archives Atom & legislation.gov.uk requests.")
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("cors_proxy_url_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(
                        ByokSettings(
                            provider = provider,
                            apiKey = apiKey.trim(),
                            corsProxyUrl = proxyUrl.trim(),
                            openAiBaseUrl = openAiBaseUrl.trim(),
                            openAiModel = openAiModel.trim(),
                            openAiApiKey = openAiApiKey.trim()
                        )
                    )
                    onDismiss()
                },
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("save_byok_settings_button")
            ) {
                Text("Save Locally")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text("Cancel")
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecentSearchesBottomSheet(
    recentSearches: List<RecentSearchSummary>,
    onDismiss: () -> Unit,
    onSelectSearch: (String) -> Unit,
    onDeleteSearch: (String) -> Unit,
    onClearAll: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.History,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Column {
                        Text(
                            text = "Recent Searches (Offline Cache)",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "Revisit saved research packs & OSCOLA tables with 0 API tokens",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                if (recentSearches.isNotEmpty()) {
                    TextButton(onClick = onClearAll) {
                        Text("Clear All")
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            if (recentSearches.isEmpty()) {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.OfflinePin,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(28.dp)
                        )
                        Text(
                            text = "No Cached Research Packs Yet",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "Completed legal research packs are automatically stored locally for instant offline access.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(recentSearches, key = { it.cacheKey }) { item ->
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onSelectSearch(item.cacheKey)
                                    onDismiss()
                                },
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                            shape = MaterialTheme.shapes.small
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Surface(
                                            color = StrongAuthorityBg,
                                            border = BorderStroke(1.dp, StrongAuthorityBorder),
                                            shape = MaterialTheme.shapes.extraSmall
                                        ) {
                                            Text(
                                                text = "0 API Tokens",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = StrongAuthorityFg,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                        Text(
                                            text = formatTimestamp(item.createdAtMillis),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }

                                    Text(
                                        text = item.headline,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = item.queryText,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${item.modeLabel} · ${item.caseCount} cases · ${item.statuteCount} statutes",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.secondary
                                    )
                                }

                                Spacer(modifier = Modifier.width(6.dp))
                                IconButton(onClick = { onDeleteSearch(item.cacheKey) }) {
                                    Icon(
                                        imageVector = Icons.Default.Delete,
                                        contentDescription = "Delete cached search",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

private fun formatTimestamp(millis: Long): String {
    val fmt = SimpleDateFormat("dd MMM HH:mm", Locale.UK)
    return fmt.format(Date(millis))
}
