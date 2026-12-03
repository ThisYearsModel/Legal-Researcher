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
            throw IOException("Please specify a Local AI / OpenAI-compatible Model ID (for example, openai/gpt-oss-120b or llama3.1:8b).")
        }

        val endpoint = resolveChatCompletionsUrl(baseUrl)
        val systemWithSchema = buildString {
            appendLine(systemInstruction.trim())
            appendLine()
            appendLine("OUTPUT FORMAT REQUIREMENT:")
            appendLine("Return ONLY a single valid JSON object (no markdown fences, no commentary outside JSON) matching this exact structure:")
            appendLine(
                """
                {
                  "framing": {
                    "chronologicalMaterialFacts": ["fact 1", "fact 2", "fact 3"],
                    "legalDoctrinesAndIssues": ["doctrine 1", "doctrine 2"],
                    "causesOfActionAndProtections": ["cause or protection 1"],
                    "limitationAlerts": ["Limitation Act 1980 or CPR flag"],
                    "statutorySearchQueries": ["statutory query 1", "statutory query 2"],
                    "commonLawSearchQueries": ["common law query 1", "common law query 2"],
                    "statuteTitleKeywords": ["keyword 1", "keyword 2"]
                  },
                  "executiveSummary": "Concise synthesis with OSCOLA citations.",
                  "analysisFrameworkLabel": "CLEO / IRAC Analysis or Practitioner Merits",
                  "analysisSections": [{"heading": "Issue 1", "body": "Detailed legal analysis with *Case Name* citations."}],
                  "proceduralAndLimitationNotes": "Limitation Act 1980, CPR flags, or counter-argument caveats.",
                  "cases": [{
                    "caseName": "Party v Party",
                    "oscolaCitation": "*Party v Party* [Year] Neutral/Report (Court)",
                    "url": "https://www.bailii.org/...",
                    "tier": 1,
                    "tierLabel": "Tier 1: UKSC — Binding",
                    "courtName": "UKSC",
                    "decisionYear": "2015",
                    "authorityStatus": "STRONG_AUTHORITY",
                    "currencyExplanation": "Court rank, age, subsequent treatment, statutory impact.",
                    "subsequentTreatment": "Followed / Distinguished / Applied",
                    "materialFacts": "1-2 sentence summary of key facts.",
                    "ratioDecidendi": "1-3 sentence binding legal principle.",
                    "notableObiter": "Notable obiter or 'None material'."
                  }],
                  "statutes": [{
                    "title": "Short Title Year",
                    "oscolaCitation": "Short Title Year, s X",
                    "legislationType": "UK Act of Parliament",
                    "inForceStatus": "In force",
                    "relevantProvisions": "Summary of key sections.",
                    "url": "https://www.legislation.gov.uk/..."
                  }],
                  "commentary": [{
                    "title": "Commentary Title",
                    "oscolaCitation": "Author, 'Title' (*Site*, Date)",
                    "sourceType": "Law Commission Report or Chambers Briefing",
                    "keyTakeaways": "Key analytical takeaways.",
                    "url": "https://..."
                  }],
                  "oscolaFootnotes": ["1-sentence footnote ending with a full stop."],
                  "tableOfCases": ["*Party v Party* [Year] Report (no trailing full stop)"],
                  "tableOfLegislation": ["Act Title Year (no trailing full stop)"]
                }
                """.trimIndent()
            )
        }

        fun executeCall(targetModel: String, includeResponseFormat: Boolean): Pair<Int, String> {
            val payload = JSONObject().apply {
                put("model", targetModel)
                put("temperature", 0.2)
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

            val reqBuilder = Request.Builder()
                .url(endpoint)
                .header("Content-Type", "application/json")
                .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))

            val trimmedKey = apiKey.trim()
            if (trimmedKey.isNotEmpty()) {
                reqBuilder.header("Authorization", "Bearer $trimmedKey")
            }

            return httpClient.newCall(reqBuilder.build()).execute().use { response ->
                response.code to response.body?.string().orEmpty()
            }
        }

        fun invokeWithResponseFormatFallback(targetModel: String): Pair<Int, String> {
            var (code, body) = executeCall(targetModel, includeResponseFormat = true)
            val looksLikeModelMissing = body.contains("does not exist", ignoreCase = true) ||
                body.contains("model_not_found", ignoreCase = true)
            if ((code == 400 || code == 422) && !looksLikeModelMissing) {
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
            throw IOException("Local/OpenAI API error ($code): $detail")
        }

        val root = JSONObject(rawBody)
        val content = root.optJSONArray("choices")
            ?.optJSONObject(0)
            ?.optJSONObject("message")
            ?.optString("content")
            .orEmpty()

        if (content.isBlank()) {
            throw IOException("Local AI / OpenAI-compatible server returned an empty response.")
        }

        val extractedJson = extractJsonObjectString(content)
        val modelLabel = if (activeModel == cleanModel) {
            "Local/OpenAI · $activeModel"
        } else {
            "Local/OpenAI · $activeModel (Auto)"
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
        val modelsEndpoint = resolveModelsUrl(baseUrl)
        val reqBuilder = Request.Builder()
            .url(modelsEndpoint)
            .get()
        val trimmedKey = apiKey.trim()
        if (trimmedKey.isNotEmpty()) {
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
            "embed", "rerank", "moderation", "dall-e", "transcribe"
        )
        val filtered = rawIds.distinct().filter { id ->
            val lower = id.lowercase()
            blockedHints.none { hint -> hint in lower }
        }
        return filtered.sortedBy { id ->
            val lower = id.lowercase()
            when {
                "gpt-oss-120b" in lower -> 0
                "qwen" in lower -> 1
                "llama-4" in lower || "llama-3.3" in lower -> 2
                "gpt-oss-20b" in lower -> 3
                "llama" in lower -> 4
                "deepseek" in lower || "gemma" in lower || "mistral" in lower -> 5
                else -> 10
            }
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
        val withoutCompletions = if (trimmed.endsWith("/chat/completions")) {
            trimmed.removeSuffix("/chat/completions")
        } else {
            trimmed
        }
        return when {
            withoutCompletions.endsWith("/models") -> withoutCompletions
            withoutCompletions.endsWith("/v1") -> "$withoutCompletions/models"
            else -> "$withoutCompletions/v1/models"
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
