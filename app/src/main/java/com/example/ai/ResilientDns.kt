package com.example.ai

import android.util.Log
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.InetAddress
import java.net.URLEncoder
import java.net.UnknownHostException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

private const val TAG = "ResilientDns"
private const val CACHE_TTL_MILLIS = 5 * 60 * 1_000L

/**
 * OkHttp [Dns] that uses Android's system DNS first and falls back to direct-IP
 * DNS-over-HTTPS (Cloudflare 1.1.1.1 / Google 8.8.8.8) when carrier, Wi-Fi, or
 * Private DNS fails with UnknownHostException ("No address associated with hostname").
 */
object ResilientDns : Dns {

    private val dohClient = OkHttpClient.Builder()
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(4, TimeUnit.SECONDS)
        .callTimeout(5, TimeUnit.SECONDS)
        .build()

    private val ipv4LiteralRegex = Regex("""^\d{1,3}(\.\d{1,3}){3}$""")
    private val cache = ConcurrentHashMap<String, Pair<Long, List<InetAddress>>>()

    override fun lookup(hostname: String): List<InetAddress> {
        val cleanHost = hostname.trim()
        try {
            val systemResult = Dns.SYSTEM.lookup(cleanHost)
            if (systemResult.isNotEmpty()) return systemResult
        } catch (primaryErr: UnknownHostException) {
            if (isLocalOrIpLiteral(cleanHost)) throw primaryErr

            val now = System.currentTimeMillis()
            val cached = cache[cleanHost.lowercase()]
            if (cached != null && now - cached.first <= CACHE_TTL_MILLIS && cached.second.isNotEmpty()) {
                return cached.second
            }

            // Retry system DNS briefly in case of transient Wi-Fi <-> cellular handoff.
            runCatching { Thread.sleep(150L) }
            val retryResult = runCatching { Dns.SYSTEM.lookup(cleanHost) }.getOrNull()
            if (!retryResult.isNullOrEmpty()) return retryResult

            val dohAddresses = resolveViaDoh(cleanHost)
            if (dohAddresses.isNotEmpty()) {
                Log.i(TAG, "Resolved $cleanHost via direct-IP DoH fallback (${dohAddresses.size} address(es))")
                cache[cleanHost.lowercase()] = now to dohAddresses
                return dohAddresses
            }
            throw primaryErr
        }
        throw UnknownHostException("Unable to resolve host \"$cleanHost\": No address associated with hostname")
    }

    private fun isLocalOrIpLiteral(host: String): Boolean {
        val lower = host.lowercase()
        return lower == "localhost" ||
            lower.endsWith(".local") ||
            ipv4LiteralRegex.matches(lower) ||
            ":" in lower
    }

    private fun resolveViaDoh(hostname: String): List<InetAddress> {
        val encoded = URLEncoder.encode(hostname, "UTF-8")
        val endpoints = listOf(
            "https://1.1.1.1/dns-query?name=$encoded&type=A",
            "https://8.8.8.8/resolve?name=$encoded&type=A"
        )
        for (url in endpoints) {
            val resolved = runCatching {
                val req = Request.Builder()
                    .url(url)
                    .header("Accept", "application/dns-json")
                    .get()
                    .build()
                dohClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use emptyList()
                    val body = resp.body?.string().orEmpty()
                    parseDohJsonAnswers(hostname, body)
                }
            }.getOrDefault(emptyList())
            if (resolved.isNotEmpty()) return resolved
        }
        return emptyList()
    }

    internal fun parseDohJsonAnswers(hostname: String, jsonBody: String): List<InetAddress> {
        if (jsonBody.isBlank()) return emptyList()
        val root = runCatching { JSONObject(jsonBody) }.getOrNull() ?: return emptyList()
        val answers = root.optJSONArray("Answer") ?: return emptyList()
        val results = mutableListOf<InetAddress>()
        for (i in 0 until answers.length()) {
            val item = answers.optJSONObject(i) ?: continue
            if (item.optInt("type", -1) != 1) continue
            val ip = item.optString("data", "").trim()
            if (!ipv4LiteralRegex.matches(ip)) continue
            runCatching {
                val bytes = InetAddress.getByName(ip).address
                results += InetAddress.getByAddress(hostname, bytes)
            }
        }
        return results
    }
}
