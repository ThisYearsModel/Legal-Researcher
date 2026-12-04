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
import androidx.compose.material3.Switch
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
    var enableGeminiSearchGrounding by rememberSaveable(currentSettings) {
        mutableStateOf(currentSettings.enableGeminiSearchGrounding)
    }
    var autoFailoverEnabled by rememberSaveable(currentSettings) { mutableStateOf(currentSettings.autoFailoverEnabled) }
    var mistralApiKey by rememberSaveable(currentSettings) { mutableStateOf(currentSettings.mistralApiKey) }
    var openRouterApiKey by rememberSaveable(currentSettings) { mutableStateOf(currentSettings.openRouterApiKey) }
    var cerebrasApiKey by rememberSaveable(currentSettings) { mutableStateOf(currentSettings.cerebrasApiKey) }
    var groqApiKey by rememberSaveable(currentSettings) { mutableStateOf(currentSettings.groqApiKey) }
    var githubModelsToken by rememberSaveable(currentSettings) { mutableStateOf(currentSettings.githubModelsToken) }
    var openAiPaidKey by rememberSaveable(currentSettings) { mutableStateOf(currentSettings.openAiPaidKey) }
    var anthropicApiKey by rememberSaveable(currentSettings) { mutableStateOf(currentSettings.anthropicApiKey) }
    var tavilyApiKey by rememberSaveable(currentSettings) { mutableStateOf(currentSettings.tavilyApiKey) }
    var showVaultTab by rememberSaveable { mutableStateOf(false) }
    var showKey by rememberSaveable { mutableStateOf(false) }
    var discoveredModels by remember { mutableStateOf<List<String>>(emptyList()) }
    var isFetchingModels by remember { mutableStateOf(false) }
    var fetchModelsError by remember { mutableStateOf<String?>(null) }
    val modalScope = rememberCoroutineScope()
    val modelClient = remember { OpenAiCompatibleRestClient() }

    val draftSettings = ByokSettings(
        provider = provider,
        apiKey = apiKey.trim(),
        corsProxyUrl = proxyUrl.trim(),
        openAiBaseUrl = openAiBaseUrl.trim(),
        openAiModel = openAiModel.trim(),
        openAiApiKey = openAiApiKey.trim(),
        enableGeminiSearchGrounding = enableGeminiSearchGrounding,
        autoFailoverEnabled = autoFailoverEnabled,
        mistralApiKey = mistralApiKey.trim(),
        openRouterApiKey = openRouterApiKey.trim(),
        cerebrasApiKey = cerebrasApiKey.trim(),
        groqApiKey = groqApiKey.trim(),
        githubModelsToken = githubModelsToken.trim(),
        openAiPaidKey = openAiPaidKey.trim(),
        anthropicApiKey = anthropicApiKey.trim(),
        tavilyApiKey = tavilyApiKey.trim()
    )
    val draftChain = draftSettings.buildEfficiencyFailoverChain()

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
                    text = "AI Engine & Failover Vault",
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
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Auto-Failover (Most Efficient → Least)",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = if (draftChain.isEmpty()) {
                                    "Add 2+ keys in the Vault to auto-switch if tokens run out."
                                } else {
                                    "Active order (${draftChain.size}): ${draftChain.joinToString(" → ") { it.label }}"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Switch(
                            checked = autoFailoverEnabled,
                            onCheckedChange = { autoFailoverEnabled = it },
                            modifier = Modifier.testTag("auto_failover_switch")
                        )
                    }
                }

                Text(
                    text = "AI RESEARCH ENGINE & KEY VAULT",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    FilterChip(
                        selected = !showVaultTab && provider == AiEngineProvider.GEMINI,
                        onClick = {
                            showVaultTab = false
                            provider = AiEngineProvider.GEMINI
                        },
                        label = { Text("Google Gemini API") },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("provider_gemini_chip")
                    )
                    FilterChip(
                        selected = !showVaultTab && provider == AiEngineProvider.OPENAI_COMPATIBLE,
                        onClick = {
                            showVaultTab = false
                            provider = AiEngineProvider.OPENAI_COMPATIBLE
                        },
                        label = { Text("ChatGPT / Claude / Ollama") },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("provider_local_chip")
                    )
                    FilterChip(
                        selected = showVaultTab,
                        onClick = { showVaultTab = true },
                        label = { Text("Failover Vault (${draftSettings.configuredVaultCount})") },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("provider_vault_chip")
                    )
                }

                if (showVaultTab) {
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
                                text = "Seamless Efficiency Failover Order",
                                style = MaterialTheme.typography.titleSmall,
                                color = StrongAuthorityFg
                            )
                            Text(
                                text = "1. Google Gemini (Free + Grounding) → 2. Mistral (High Free Cap) → 3. OpenRouter (:free) → 4. Cerebras → 5. Groq (Short-Query Cap) → 6. GitHub Models → 7. OpenAI Paid → 8. Claude Paid.",
                                style = MaterialTheme.typography.bodySmall,
                                color = StrongAuthorityFg
                            )
                            Text(
                                text = "When any provider hits quota/429/TPM or times out, the next saved key takes over automatically.",
                                style = MaterialTheme.typography.bodySmall,
                                color = StrongAuthorityFg
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        TextButton(
                            onClick = { showKey = !showKey },
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Icon(
                                imageVector = if (showKey) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (showKey) "Hide All Keys" else "Show All Keys")
                        }
                    }

                    VaultSecretField(
                        label = "1. Google Gemini API Key (Best: Grounding + Free)",
                        value = apiKey,
                        placeholder = "AIza...",
                        showKey = showKey,
                        onValueChange = { apiKey = it },
                        testTag = "vault_gemini_key_input"
                    )
                    VaultSecretField(
                        label = "2. Mistral AI Key (Requires free Experiment plan in Billing)",
                        value = mistralApiKey,
                        placeholder = "console.mistral.ai key",
                        showKey = showKey,
                        onValueChange = { mistralApiKey = it },
                        testTag = "vault_mistral_key_input"
                    )
                    VaultSecretField(
                        label = "3. OpenRouter Key (openrouter/free + live :free fallback)",
                        value = openRouterApiKey,
                        placeholder = "sk-or-v1-...",
                        showKey = showKey,
                        onValueChange = { openRouterApiKey = it },
                        testTag = "vault_openrouter_key_input"
                    )
                    VaultSecretField(
                        label = "4. Cerebras Free API Key (llama-3.3-70b)",
                        value = cerebrasApiKey,
                        placeholder = "csk-...",
                        showKey = showKey,
                        onValueChange = { cerebrasApiKey = it },
                        testTag = "vault_cerebras_key_input"
                    )
                    VaultSecretField(
                        label = "5. Groq Cloud Key (Short-Query Fast Backup)",
                        value = groqApiKey,
                        placeholder = "gsk_...",
                        showKey = showKey,
                        onValueChange = { groqApiKey = it },
                        testTag = "vault_groq_key_input"
                    )
                    VaultSecretField(
                        label = "6. GitHub Models PAT (Free Prototyping Backup)",
                        value = githubModelsToken,
                        placeholder = "github_pat_...",
                        showKey = showKey,
                        onValueChange = { githubModelsToken = it },
                        testTag = "vault_github_key_input"
                    )
                    VaultSecretField(
                        label = "7. OpenAI Paid Key (Last-Resort ChatGPT)",
                        value = openAiPaidKey,
                        placeholder = "sk-...",
                        showKey = showKey,
                        onValueChange = { openAiPaidKey = it },
                        testTag = "vault_openai_paid_key_input"
                    )
                    VaultSecretField(
                        label = "8. Anthropic Paid Key (Last-Resort Claude)",
                        value = anthropicApiKey,
                        placeholder = "sk-ant-...",
                        showKey = showKey,
                        onValueChange = { anthropicApiKey = it },
                        testTag = "vault_anthropic_paid_key_input"
                    )
                } else if (provider == AiEngineProvider.GEMINI) {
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

                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Gemini Live Web Grounding",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = "Turn off on free AI Studio keys if Google Search Grounding reports separate 429 quota limits while text tokens are available. Use Free Tavily Grounding below for zero-charge BAILII search.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Switch(
                                checked = enableGeminiSearchGrounding,
                                onCheckedChange = { enableGeminiSearchGrounding = it },
                                modifier = Modifier.testTag("gemini_grounding_switch")
                            )
                        }
                    }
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
                                openAiModel = "openrouter/free"
                                discoveredModels = emptyList()
                                fetchModelsError = null
                            },
                            label = { Text("OpenRouter (Free/All)") },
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
                            text = "Free BAILII & Web Grounding (Never Charged)",
                            style = MaterialTheme.typography.titleSmall,
                            color = StrongAuthorityFg
                        )
                        Text(
                            text = "• Tavily (No Card Required): Get a free key at app.tavily.com (1,000 searches/month — hard-stops instead of charging). Grounds bailii.org, TNA, legislation.gov.uk & ukscblog.com for Gemini, OpenRouter, Mistral, Cerebras, Groq & Claude.",
                            style = MaterialTheme.typography.bodySmall,
                            color = StrongAuthorityFg
                        )
                        Text(
                            text = "• Google Search Grounding Safety: Google's 5,000/mo free grounding tier requires a linked Cloud Billing account, and Budget Alerts only notify. To never be charged by Google, leave billing unlinked (use Tavily + BAILII query chips) or set hard daily quota caps in Google Cloud Quotas (Generative Language API).",
                            style = MaterialTheme.typography.bodySmall,
                            color = StrongAuthorityFg
                        )
                    }
                }

                OutlinedTextField(
                    value = tavilyApiKey,
                    onValueChange = { tavilyApiKey = it },
                    label = { Text("Tavily Free Grounding Key (BAILII + UK Law)") },
                    placeholder = { Text("tvly-...") },
                    singleLine = true,
                    visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        Row {
                            IconButton(onClick = { showKey = !showKey }) {
                                Icon(
                                    imageVector = if (showKey) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                    contentDescription = if (showKey) "Hide Tavily key" else "Show Tavily key"
                                )
                            }
                            if (tavilyApiKey.isNotEmpty()) {
                                IconButton(onClick = { tavilyApiKey = "" }) {
                                    Icon(
                                        imageVector = Icons.Default.Clear,
                                        contentDescription = "Clear Tavily key"
                                    )
                                }
                            }
                        }
                    },
                    supportingText = {
                        Text("Optional · 1,000 free searches/mo at app.tavily.com (no credit card).")
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("tavily_api_key_input")
                )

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
                    onSave(draftSettings)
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

@Composable
private fun VaultSecretField(
    label: String,
    value: String,
    placeholder: String,
    showKey: Boolean,
    onValueChange: (String) -> Unit,
    testTag: String
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        placeholder = { Text(placeholder) },
        singleLine = true,
        visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
        trailingIcon = {
            if (value.isNotEmpty()) {
                IconButton(onClick = { onValueChange("") }) {
                    Icon(
                        imageVector = Icons.Default.Clear,
                        contentDescription = "Clear key"
                    )
                }
            }
        },
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag)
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
