package com.example.ai

import android.util.Log
import com.example.model.GroundingSource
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

private const val TAG = "GeminiByokRest"
private const val GEMINI_BASE_URL = "https://generativelanguage.googleapis.com/v1beta/models"

class ByokApiException(
    val httpCode: Int,
    message: String
) : IOException(message)

class GeminiByokRestClient {

    private val httpClient = OkHttpClient.Builder()
        .dns(ResilientDns)
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(105, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .callTimeout(120, TimeUnit.SECONDS)
        .build()

    data class ByokResponse(
        val jsonText: String,
        val webSearchQueries: List<String>,
        val groundingSources: List<GroundingSource>,
        val modelUsed: String
    )

    suspend fun generateStructuredJson(
        apiKey: String,
        modelName: String,
        systemInstruction: String,
        prompt: String,
        responseSchemaJson: JSONObject,
        maxOutputTokens: Int,
        enableGoogleSearch: Boolean
    ): ByokResponse = withContext(Dispatchers.IO) {
        val bodyJson = JSONObject().apply {
            put("system_instruction", JSONObject().apply {
                put("parts", JSONArray().put(JSONObject().put("text", systemInstruction)))
            })
            put("contents", JSONArray().put(JSONObject().apply {
                put("role", "user")
                put("parts", JSONArray().put(JSONObject().put("text", prompt)))
            }))
            if (enableGoogleSearch) {
                put("tools", JSONArray().put(JSONObject().apply {
                    put("google_search", JSONObject())
                }))
            }
            put("generationConfig", JSONObject().apply {
                put("responseMimeType", "application/json")
                put("responseSchema", responseSchemaJson)
                put("maxOutputTokens", maxOutputTokens)
            })
        }

        val url = "$GEMINI_BASE_URL/$modelName:generateContent"
        val request = Request.Builder()
            .url(url)
            .header("Content-Type", "application/json")
            .header("x-goog-api-key", apiKey.trim())
            .post(bodyJson.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()

        httpClient.newCall(request).execute().use { response ->
            val rawBody = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                val apiMsg = runCatching {
                    JSONObject(rawBody).optJSONObject("error")?.optString("message").orEmpty()
                }.getOrDefault("")
                val detail = apiMsg.ifBlank { "HTTP ${response.code} from Google AI Studio API" }
                Log.w(TAG, "BYOK Gemini error (${response.code}): $detail")
                throw ByokApiException(response.code, detail)
            }

            val root = JSONObject(rawBody)
            val candidate = root.optJSONArray("candidates")?.optJSONObject(0)
                ?: throw IOException("Gemini API returned no candidate response.")

            val parts = candidate.optJSONObject("content")?.optJSONArray("parts")
            val textBuilder = StringBuilder()
            if (parts != null) {
                for (i in 0 until parts.length()) {
                    val text = parts.optJSONObject(i)?.optString("text").orEmpty()
                    if (text.isNotEmpty()) textBuilder.append(text)
                }
            }

            val groundingMeta = candidate.optJSONObject("groundingMetadata")
            val searchQueries = mutableListOf<String>()
            val webQueriesArr = groundingMeta?.optJSONArray("webSearchQueries")
            if (webQueriesArr != null) {
                for (i in 0 until webQueriesArr.length()) {
                    val q = webQueriesArr.optString(i, "").trim()
                    if (q.isNotEmpty()) searchQueries += q
                }
            }

            val sources = mutableListOf<GroundingSource>()
            val chunksArr = groundingMeta?.optJSONArray("groundingChunks")
            if (chunksArr != null) {
                for (i in 0 until chunksArr.length()) {
                    val web = chunksArr.optJSONObject(i)?.optJSONObject("web") ?: continue
                    val uri = web.optString("uri", "").trim()
                    if (uri.isNotEmpty()) {
                        val title = web.optString("title", "").trim().ifBlank { uri }
                        sources += GroundingSource(title = title, url = uri)
                    }
                }
            }

            ByokResponse(
                jsonText = textBuilder.toString(),
                webSearchQueries = searchQueries.distinct(),
                groundingSources = sources.distinctBy { it.url },
                modelUsed = "BYOK · $modelName"
            )
        }
    }
}
