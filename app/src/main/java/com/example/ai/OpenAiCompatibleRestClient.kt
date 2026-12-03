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
            throw IOException("Please specify a Local AI / OpenAI-compatible Model ID (for example, llama3.1:8b).")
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

        fun executeCall(includeResponseFormat: Boolean): Pair<Int, String> {
            val payload = JSONObject().apply {
                put("model", cleanModel)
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

        var (code, rawBody) = executeCall(includeResponseFormat = true)
        if (code == 400 || code == 422) {
            Log.w(TAG, "Server rejected response_format=json_object (HTTP $code); retrying plain JSON prompt")
            val retry = executeCall(includeResponseFormat = false)
            code = retry.first
            rawBody = retry.second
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
        OpenAiCompatResponse(
            jsonText = extractedJson,
            modelUsed = "Local/OpenAI · $cleanModel"
        )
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
