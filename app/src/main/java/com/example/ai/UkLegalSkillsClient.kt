package com.example.ai

import com.example.model.ImportedLegalSkill
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.io.IOException
import java.util.concurrent.TimeUnit

data class RemoteSkillCatalogEntry(
    val id: String,
    val name: String,
    val category: String,
    val path: String,
    val rawUrl: String,
    val description: String = ""
)

class UkLegalSkillsClient {

    private val httpClient = OkHttpClient.Builder()
        .dns(ResilientDns)
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .callTimeout(35, TimeUnit.SECONDS)
        .build()

    suspend fun fetchRepoCatalog(
        repoSlug: String = DEFAULT_REPO_SLUG,
        branch: String = DEFAULT_BRANCH
    ): List<RemoteSkillCatalogEntry> = withContext(Dispatchers.IO) {
        val cleanSlug = repoSlug.trim().trim('/')
        val cleanBranch = branch.trim().ifBlank { DEFAULT_BRANCH }

        val registryUrl = "https://raw.githubusercontent.com/$cleanSlug/$cleanBranch/registry/skill-registry.json"
        val fromRegistry = runCatching {
            val raw = getString(registryUrl)
            parseCatalogFromRegistryJson(raw, cleanSlug, cleanBranch)
        }.getOrDefault(emptyList())

        if (fromRegistry.size >= 3) {
            return@withContext fromRegistry
        }

        val treeUrl = "https://api.github.com/repos/$cleanSlug/git/trees/$cleanBranch?recursive=1"
        val treeRaw = getString(treeUrl, acceptHeader = "application/vnd.github+json")
        val fromTree = parseCatalogFromTreeJson(treeRaw, cleanSlug, cleanBranch)
        if (fromTree.isNotEmpty()) {
            return@withContext fromTree
        }
        fromRegistry
    }

    suspend fun fetchSkillFromUrl(
        url: String,
        fallbackName: String = "",
        idOverride: String = ""
    ): ImportedLegalSkill = withContext(Dispatchers.IO) {
        val rawUrl = normalizeGitHubRawUrl(url)
        if (!rawUrl.startsWith("https://", ignoreCase = true) &&
            !rawUrl.startsWith("http://", ignoreCase = true)
        ) {
            throw IOException("Skill URL must start with https:// or http://.")
        }
        val markdown = getString(rawUrl)
        parseSkillMarkdown(
            rawMarkdown = markdown,
            fallbackName = fallbackName.ifBlank { deriveNameFromUrl(rawUrl) },
            sourceUrl = rawUrl,
            idOverride = idOverride
        )
    }

    private fun getString(url: String, acceptHeader: String = "text/plain, application/json"): String {
        val req = Request.Builder()
            .url(url)
            .header("Accept", acceptHeader)
            .header("User-Agent", "EW-Legal-Research-Android")
            .get()
            .build()
        return httpClient.newCall(req).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                val apiMsg = runCatching {
                    (JSONTokener(body).nextValue() as? JSONObject)?.optCleanString("message").orEmpty()
                }.getOrDefault("")
                throw IOException(apiMsg.ifBlank { "HTTP ${resp.code} fetching $url" })
            }
            if (body.isBlank()) {
                throw IOException("Empty response from $url")
            }
            body
        }
    }

    internal fun normalizeGitHubRawUrl(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        val blobRegex = Regex("^https?://github\\.com/([^/]+/[^/]+)/blob/([^/]+)/(.+)$", RegexOption.IGNORE_CASE)
        val match = blobRegex.find(trimmed) ?: return trimmed
        val repo = match.groupValues[1]
        val branch = match.groupValues[2]
        val path = match.groupValues[3]
        return "https://raw.githubusercontent.com/$repo/$branch/$path"
    }

    internal fun parseCatalogFromTreeJson(
        treeJson: String,
        repoSlug: String = DEFAULT_REPO_SLUG,
        branch: String = DEFAULT_BRANCH
    ): List<RemoteSkillCatalogEntry> {
        val root = runCatching { JSONTokener(treeJson).nextValue() as? JSONObject }.getOrNull()
            ?: return emptyList()
        val tree = root.optJSONArray("tree") ?: return emptyList()
        val entries = mutableListOf<RemoteSkillCatalogEntry>()

        for (i in 0 until tree.length()) {
            val item = tree.optJSONObject(i) ?: continue
            if (item.optCleanString("type") != "blob") continue
            val path = item.optCleanString("path").trim()
            if (!path.endsWith(".md", ignoreCase = true)) continue

            val category = when {
                path.startsWith("skills/", ignoreCase = true) && path.endsWith("/SKILL.md", ignoreCase = true) -> "Skill"
                path.startsWith("commands/", ignoreCase = true) || path.startsWith(".claude/commands/", ignoreCase = true) -> "Command"
                path.startsWith("agents/", ignoreCase = true) -> "Agent"
                path.equals("legal/SKILL.md", ignoreCase = true) -> "Router"
                else -> continue
            }

            val rawName = when {
                path.endsWith("/SKILL.md", ignoreCase = true) ->
                    path.removeSuffix("/SKILL.md").substringAfterLast('/')
                else ->
                    path.substringAfterLast('/').removeSuffix(".md").removeSuffix(".MD")
            }
            if (rawName.isBlank()) continue

            entries += RemoteSkillCatalogEntry(
                id = "gh:$repoSlug:$path",
                name = formatDisplayTitle(rawName),
                category = category,
                path = path,
                rawUrl = "https://raw.githubusercontent.com/$repoSlug/$branch/$path",
                description = "/legal ${rawName.lowercase()} ($category)"
            )
        }

        return entries.sortedWith(
            compareBy<RemoteSkillCatalogEntry> {
                when (it.category) {
                    "Skill" -> 0
                    "Command" -> 1
                    "Agent" -> 2
                    else -> 3
                }
            }.thenBy { it.name.lowercase() }
        )
    }

    internal fun parseCatalogFromRegistryJson(
        registryJson: String,
        repoSlug: String = DEFAULT_REPO_SLUG,
        branch: String = DEFAULT_BRANCH
    ): List<RemoteSkillCatalogEntry> {
        val parsed = runCatching { JSONTokener(registryJson).nextValue() }.getOrNull() ?: return emptyList()
        val collected = mutableListOf<RemoteSkillCatalogEntry>()

        fun collectArray(arr: JSONArray?, defaultCategory: String) {
            if (arr == null) return
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val path = obj.optCleanString("path")
                    .ifBlank { obj.optCleanString("file") }
                    .ifBlank { obj.optCleanString("skillPath") }
                    .trim()
                val rawId = obj.optCleanString("id")
                    .ifBlank { obj.optCleanString("slug") }
                    .ifBlank { obj.optCleanString("command") }
                    .ifBlank { obj.optCleanString("name") }
                    .trim()
                val resolvedPath = when {
                    path.endsWith(".md", ignoreCase = true) -> path.trimStart('/')
                    rawId.isNotBlank() && !rawId.contains("/") -> "skills/${rawId.removePrefix("/legal ").trim()}/SKILL.md"
                    else -> ""
                }
                if (resolvedPath.isBlank()) continue
                val displayName = obj.optCleanString("title")
                    .ifBlank { obj.optCleanString("name") }
                    .ifBlank { formatDisplayTitle(rawId.ifBlank { resolvedPath }) }
                val desc = obj.optCleanString("description")
                    .ifBlank { obj.optCleanString("summary") }
                    .trim()
                val cat = obj.optCleanString("category")
                    .ifBlank { defaultCategory }
                collected += RemoteSkillCatalogEntry(
                    id = "gh:$repoSlug:$resolvedPath",
                    name = displayName,
                    category = cat,
                    path = resolvedPath,
                    rawUrl = "https://raw.githubusercontent.com/$repoSlug/$branch/$resolvedPath",
                    description = desc
                )
            }
        }

        when (parsed) {
            is JSONArray -> collectArray(parsed, "Skill")
            is JSONObject -> {
                collectArray(parsed.optJSONArray("skills"), "Skill")
                collectArray(parsed.optJSONArray("commands"), "Command")
                collectArray(parsed.optJSONArray("agents"), "Agent")
                collectArray(parsed.optJSONArray("entries"), "Skill")
            }
        }
        return collected.distinctBy { it.path }
    }

    internal fun parseSkillMarkdown(
        rawMarkdown: String,
        fallbackName: String,
        sourceUrl: String = "",
        idOverride: String = ""
    ): ImportedLegalSkill {
        val normalized = rawMarkdown.replace("\r\n", "\n").trim()
        if (normalized.isBlank()) {
            throw IOException("Skill markdown is empty.")
        }

        var frontmatterName = ""
        var frontmatterDesc = ""
        var body = normalized

        if (normalized.startsWith("---\n")) {
            val endIdx = normalized.indexOf("\n---", startIndex = 4)
            if (endIdx > 0) {
                val fmBlock = normalized.substring(4, endIdx)
                fmBlock.lines().forEach { line ->
                    val colon = line.indexOf(':')
                    if (colon > 0) {
                        val key = line.substring(0, colon).trim().lowercase()
                        val value = line.substring(colon + 1).trim().trim('"', '\'')
                        when (key) {
                            "name", "title" -> if (frontmatterName.isBlank()) frontmatterName = value
                            "description", "summary" -> if (frontmatterDesc.isBlank()) frontmatterDesc = value
                        }
                    }
                }
                body = normalized.substring(endIdx + 4).trim()
            }
        }

        if (body.isBlank()) {
            body = normalized
        }

        val headingName = body.lines()
            .firstOrNull { it.trim().startsWith("#") }
            ?.trim()
            ?.trimStart('#')
            ?.trim()
            .orEmpty()

        val resolvedName = frontmatterName
            .ifBlank { fallbackName }
            .ifBlank { headingName }
            .ifBlank { "Imported UK Legal Skill" }
            .take(64)

        val resolvedDesc = frontmatterDesc.ifBlank {
            body.lines()
                .firstOrNull { line ->
                    val t = line.trim()
                    t.isNotBlank() && !t.startsWith("#") && !t.startsWith("```")
                }
                .orEmpty()
                .take(140)
        }

        val resolvedId = idOverride.ifBlank {
            val slug = resolvedName.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-')
            "skill:${slug.ifBlank { body.hashCode().toString() }}"
        }

        return ImportedLegalSkill(
            id = resolvedId,
            name = resolvedName,
            description = resolvedDesc,
            sourceUrl = sourceUrl,
            markdownBody = body.take(12_000)
        )
    }

    private fun deriveNameFromUrl(url: String): String {
        val clean = url.substringBefore('?').trimEnd('/')
        val segment = if (clean.endsWith("/SKILL.md", ignoreCase = true)) {
            clean.removeSuffix("/SKILL.md").substringAfterLast('/')
        } else {
            clean.substringAfterLast('/').removeSuffix(".md").removeSuffix(".MD")
        }
        return formatDisplayTitle(segment)
    }

    private fun formatDisplayTitle(raw: String): String =
        raw.replace('_', '-')
            .split('-')
            .filter { it.isNotBlank() }
            .joinToString(" ") { part ->
                part.replaceFirstChar { ch -> if (ch.isLowerCase()) ch.titlecase() else ch.toString() }
            }

    companion object {
        const val DEFAULT_REPO_SLUG = "davendra/uk-legal-skills"
        const val DEFAULT_BRANCH = "main"
    }
}
