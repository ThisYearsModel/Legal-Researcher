package com.example.ai

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

private const val TAG = "OpenAiCompatClient"

class OpenAiCompatibleRestClient {

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .callTimeout(150, TimeUnit.SECONDS)
        .build()

    data class OpenAiCompatResponse(
        val jsonText: String,
        val modelUsed: String
    )

    suspend fun generateStructuredJson(
        baseUrl: String,
        modelName: String,
        apiKey: String,
        systemInstruction: String,
        prompt: String
    ): OpenAiCompatResponse = withContext(Dispatchers.IO) {
        val cleanModel = modelName.trim()
        if (cleanModel.isEmpty()) {
            throw IOException("Please specify a Model ID (for example, gpt-4.1-mini, claude-sonnet-5-5, mistral-small-latest, or llama3.1:8b).")
        }

        val isAnthropic = isAnthropicEndpoint(baseUrl)
        val endpoint = if (isAnthropic) resolveAnthropicMessagesUrl(baseUrl) else resolveChatCompletionsUrl(baseUrl)
        val systemWithSchema = buildString {
            appendLine(systemInstruction.trim())
            appendLine()
            appendLine("OUTPUT FORMAT: Return ONLY a single valid JSON object (no markdown fences) with keys:")
            appendLine(
                """{"framing":{"chronologicalMaterialFacts":[""],"legalDoctrinesAndIssues":[""],"causesOfActionAndProtections":[""],"limitationAlerts":[""],"statutorySearchQueries":["",""],"commonLawSearchQueries":["",""],"statuteTitleKeywords":[""]},"executiveSummary":"","analysisFrameworkLabel":"","analysisSections":[{"heading":"","body":""}],"proceduralAndLimitationNotes":"","cases":[{"caseName":"","oscolaCitation":"*Party v Party* [Year] Report","url":"","tier":1,"tierLabel":"Tier 1: UKSC — Binding","courtName":"","decisionYear":"","authorityStatus":"STRONG_AUTHORITY|CONTEXT_DEPENDENT|CAUTION_VERIFY","currencyExplanation":"","subsequentTreatment":"","materialFacts":"","ratioDecidendi":"","notableObiter":""}],"statutes":[{"title":"","oscolaCitation":"","legislationType":"","inForceStatus":"","relevantProvisions":"","url":""}],"commentary":[{"title":"","oscolaCitation":"","sourceType":"","keyTakeaways":"","url":""}],"oscolaFootnotes":[""],"tableOfCases":[""],"tableOfLegislation":[""]}"""
            )
        }

        fun executeCall(targetModel: String, includeResponseFormat: Boolean): Pair<Int, String> {
            val trimmedKey = apiKey.trim()
            val reqBuilder = Request.Builder().header("Content-Type", "application/json")

            val payload = if (isAnthropic) {
                if (trimmedKey.isEmpty()) {
                    throw IOException("Anthropic Claude API requires your API key (sk-ant-...).")
                }
                reqBuilder
                    .url(endpoint)
                    .header("x-api-key", trimmedKey)
                    .header("anthropic-version", "2023-06-01")
                JSONObject().apply {
                    put("model", targetModel)
                    put("max_tokens", 4096)
                    put("temperature", 0.2)
                    put("system", systemWithSchema)
                    put(
                        "messages",
                        JSONArray().put(JSONObject().put("role", "user").put("content", prompt))
                    )
                }
            } else {
                reqBuilder.url(endpoint)
                if (trimmedKey.isNotEmpty()) {
                    reqBuilder.header("Authorization", "Bearer $trimmedKey")
                }
                JSONObject().apply {
                    put("model", targetModel)
                    put("temperature", 0.2)
                    put("max_tokens", 3200)
                    put(
                        "messages",
                        JSONArray().apply {
                            put(JSONObject().put("role", "system").put("content", systemWithSchema))
                            put(JSONObject().put("role", "user").put("content", prompt))
                        }
                    )
                    if (includeResponseFormat) {
                        put("response_format", JSONObject().put("type", "json_object"))
                    }
                }
            }

            reqBuilder.post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))

            return httpClient.newCall(reqBuilder.build()).execute().use { response ->
                response.code to response.body?.string().orEmpty()
            }
        }

        fun invokeWithResponseFormatFallback(targetModel: String): Pair<Int, String> {
            var (code, body) = executeCall(targetModel, includeResponseFormat = !isAnthropic)
            val looksLikeModelMissing = body.contains("does not exist", ignoreCase = true) ||
                body.contains("model_not_found", ignoreCase = true) ||
                body.contains("not_found_error", ignoreCase = true)
            if (!isAnthropic && (code == 400 || code == 422) && !looksLikeModelMissing) {
                Log.w(TAG, "Server rejected response_format=json_object (HTTP $code); retrying plain JSON prompt")
                val retry = executeCall(targetModel, includeResponseFormat = false)
                code = retry.first
                body = retry.second
            }
            return code to body
        }

        var activeModel = cleanModel
        var (code, rawBody) = invokeWithResponseFormatFallback(activeModel)

        val isModelNotFound = code == 404 ||
            (code == 400 && (rawBody.contains("does not exist", ignoreCase = true) ||
                rawBody.contains("model_not_found", ignoreCase = true)))

        if (isModelNotFound) {
            val liveModels = runCatching { fetchAvailableModelsInternal(baseUrl, apiKey) }.getOrDefault(emptyList())
            val fallbackModel = liveModels.firstOrNull { !it.equals(cleanModel, ignoreCase = true) }
            if (fallbackModel != null) {
                Log.w(TAG, "Model '$cleanModel' unavailable (HTTP $code); auto-switching to '$fallbackModel'")
                activeModel = fallbackModel
                val retry = invokeWithResponseFormatFallback(activeModel)
                code = retry.first
                rawBody = retry.second
            } else if (liveModels.isNotEmpty()) {
                throw IOException(
                    "Model '$cleanModel' is unavailable on your account. Available models: ${liveModels.take(6).joinToString(", ")}"
                )
            }
        }

        if (code !in 200..299) {
            val apiMsg = runCatching {
                JSONObject(rawBody).optJSONObject("error")?.optString("message").orEmpty()
            }.getOrDefault("")
            val detail = apiMsg.ifBlank {
                rawBody.take(240).ifBlank { "HTTP $code from $endpoint" }
            }
            if (code == 413 || detail.contains("tokens per minute", ignoreCase = true) || detail.contains("TPM", ignoreCase = true)) {
                throw IOException("Provider token-per-minute limit reached ($code): $detail. Consider switching to OpenAI (ChatGPT), OpenRouter, Mistral, or Anthropic Claude in Settings.")
            }
            throw IOException("API error ($code): $detail")
        }

        val root = JSONObject(rawBody)
        val content = if (isAnthropic) {
            val blocks = root.optJSONArray("content")
            buildString {
                if (blocks != null) {
                    for (i in 0 until blocks.length()) {
                        val text = blocks.optJSONObject(i)?.optString("text").orEmpty()
                        if (text.isNotEmpty()) append(text)
                    }
                }
            }
        } else {
            root.optJSONArray("choices")
                ?.optJSONObject(0)
                ?.optJSONObject("message")
                ?.optString("content")
                .orEmpty()
        }

        if (content.isBlank()) {
            throw IOException("AI server returned an empty response.")
        }

        val extractedJson = extractJsonObjectString(content)
        val prefix = if (isAnthropic) "Claude" else "OpenAI-Compat"
        val modelLabel = if (activeModel == cleanModel) {
            "$prefix · $activeModel"
        } else {
            "$prefix · $activeModel (Auto)"
        }
        OpenAiCompatResponse(
            jsonText = extractedJson,
            modelUsed = modelLabel
        )
    }

    suspend fun fetchAvailableModels(
        baseUrl: String,
        apiKey: String
    ): List<String> = withContext(Dispatchers.IO) {
        fetchAvailableModelsInternal(baseUrl, apiKey)
    }

    private fun fetchAvailableModelsInternal(
        baseUrl: String,
        apiKey: String
    ): List<String> {
        val isAnthropic = isAnthropicEndpoint(baseUrl)
        val modelsEndpoint = resolveModelsUrl(baseUrl)
        val reqBuilder = Request.Builder()
            .url(modelsEndpoint)
            .get()
        val trimmedKey = apiKey.trim()
        if (isAnthropic) {
            if (trimmedKey.isNotEmpty()) reqBuilder.header("x-api-key", trimmedKey)
            reqBuilder.header("anthropic-version", "2023-06-01")
        } else if (trimmedKey.isNotEmpty()) {
            reqBuilder.header("Authorization", "Bearer $trimmedKey")
        }
        val (code, rawBody) = httpClient.newCall(reqBuilder.build()).execute().use { response ->
            response.code to response.body?.string().orEmpty()
        }
        if (code !in 200..299) {
            val apiMsg = runCatching {
                JSONObject(rawBody).optJSONObject("error")?.optString("message").orEmpty()
            }.getOrDefault("")
            throw IOException(apiMsg.ifBlank { "HTTP $code from $modelsEndpoint" })
        }
        val data = JSONObject(rawBody).optJSONArray("data") ?: return emptyList()
        val rawIds = (0 until data.length()).mapNotNull { i ->
            data.optJSONObject(i)?.optString("id")?.trim()?.takeIf { it.isNotBlank() }
        }
        return filterAndRankChatModels(rawIds)
    }

    internal fun filterAndRankChatModels(rawIds: List<String>): List<String> {
        val blockedHints = listOf(
            "whisper", "tts", "prompt-guard", "safeguard", "llama-guard",
            "embed", "rerank", "moderation", "dall-e", "transcribe", "realtime", "audio"
        )
        val filtered = rawIds.distinct().filter { id ->
            val lower = id.lowercase()
            blockedHints.none { hint -> hint in lower }
        }
        return filtered.sortedBy { id ->
            val lower = id.lowercase()
            when {
                "gpt-4.1-mini" in lower || "gpt-5-mini" in lower || "gpt-4o-mini" in lower -> 0
                "claude-sonnet" in lower -> 0
                "mistral-small" in lower -> 0
                "gpt-oss-120b" in lower -> 0
                "claude-haiku" in lower || "gpt-4.1" in lower -> 1
                "qwen" in lower -> 1
                "llama-4" in lower || "llama-3.3" in lower -> 2
                "gpt-oss-20b" in lower -> 3
                "llama" in lower -> 4
                "deepseek" in lower || "gemma" in lower || "mistral" in lower -> 5
                else -> 10
            }
        }
    }

    internal fun isAnthropicEndpoint(rawBaseUrl: String): Boolean =
        rawBaseUrl.contains("anthropic.com", ignoreCase = true)

    internal fun resolveAnthropicMessagesUrl(rawBaseUrl: String): String {
        val trimmed = rawBaseUrl.trim().trimEnd('/')
        if (!trimmed.startsWith("http://", ignoreCase = true) &&
            !trimmed.startsWith("https://", ignoreCase = true)
        ) {
            throw IOException("Invalid Base URL '$rawBaseUrl'. It must start with http:// or https://.")
        }
        return when {
            trimmed.endsWith("/messages") -> trimmed
            trimmed.endsWith("/v1") -> "$trimmed/messages"
            else -> "$trimmed/v1/messages"
        }
    }

    internal fun resolveChatCompletionsUrl(rawBaseUrl: String): String {
        val trimmed = rawBaseUrl.trim().trimEnd('/')
        if (!trimmed.startsWith("http://", ignoreCase = true) &&
            !trimmed.startsWith("https://", ignoreCase = true)
        ) {
            throw IOException("Invalid Base URL '$rawBaseUrl'. It must start with http:// or https://.")
        }
        return when {
            trimmed.endsWith("/chat/completions") -> trimmed
            trimmed.endsWith("/v1") -> "$trimmed/chat/completions"
            else -> "$trimmed/v1/chat/completions"
        }
    }

    internal fun resolveModelsUrl(rawBaseUrl: String): String {
        val trimmed = rawBaseUrl.trim().trimEnd('/')
        if (!trimmed.startsWith("http://", ignoreCase = true) &&
            !trimmed.startsWith("https://", ignoreCase = true)
        ) {
            throw IOException("Invalid Base URL '$rawBaseUrl'. It must start with http:// or https://.")
        }
        val withoutEndpoint = when {
            trimmed.endsWith("/chat/completions") -> trimmed.removeSuffix("/chat/completions")
            trimmed.endsWith("/messages") -> trimmed.removeSuffix("/messages")
            else -> trimmed
        }
        return when {
            withoutEndpoint.endsWith("/models") -> withoutEndpoint
            withoutEndpoint.endsWith("/v1") -> "$withoutEndpoint/models"
            else -> "$withoutEndpoint/v1/models"
        }
    }

    internal fun extractJsonObjectString(rawContent: String): String {
        val trimmed = rawContent.trim()
        val fenceRegex = Regex("```(?:json)?\\s*([\\s\\S]*?)```", RegexOption.IGNORE_CASE)
        val unfenced = fenceRegex.find(trimmed)?.groupValues?.get(1)?.trim() ?: trimmed
        val firstBrace = unfenced.indexOf('{')
        val lastBrace = unfenced.lastIndexOf('}')
        return if (firstBrace >= 0 && lastBrace > firstBrace) {
            unfenced.substring(firstBrace, lastBrace + 1)
        } else {
            unfenced
        }
    }
}
