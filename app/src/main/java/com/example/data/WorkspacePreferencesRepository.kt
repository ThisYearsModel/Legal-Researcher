package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.ai.optCleanString
import com.example.model.AiEngineProvider
import com.example.model.ByokSettings
import com.example.model.ImportedLegalSkill
import com.example.model.JurisdictionScope
import com.example.model.LegalPlaybook
import com.example.model.ResearchMode
import com.example.model.SourceToggles
import com.example.model.WorkspaceConfig
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

private val Context.workspaceDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "ew_legal_workspace_prefs"
)

class WorkspacePreferencesRepository(private val context: Context) {

    private object Keys {
        val RESEARCH_MODE = stringPreferencesKey("research_mode")
        val JURISDICTION_SCOPE = stringPreferencesKey("jurisdiction_scope")
        val SOURCE_BAILII_TNA = booleanPreferencesKey("source_bailii_tna")
        val SOURCE_LEGISLATION = booleanPreferencesKey("source_legislation")
        val SOURCE_COMMENTARY = booleanPreferencesKey("source_commentary")
        val DEEP_ANALYSIS_PRO = booleanPreferencesKey("deep_analysis_pro")
        val LEGAL_PLAYBOOK = stringPreferencesKey("legal_playbook")
        val ACTIVE_CUSTOM_SKILL_ID = stringPreferencesKey("active_custom_skill_id")
        val IMPORTED_SKILLS_JSON = stringPreferencesKey("imported_skills_json")
        val AI_PROVIDER = stringPreferencesKey("ai_engine_provider")
        val BYOK_API_KEY = stringPreferencesKey("byok_api_key")
        val CORS_PROXY_URL = stringPreferencesKey("cors_proxy_url")
        val OPENAI_BASE_URL = stringPreferencesKey("openai_base_url")
        val OPENAI_MODEL = stringPreferencesKey("openai_model")
        val OPENAI_API_KEY = stringPreferencesKey("openai_api_key")
        val AUTO_FAILOVER_ENABLED = booleanPreferencesKey("auto_failover_enabled")
        val OPENROUTER_API_KEY = stringPreferencesKey("openrouter_api_key")
        val NVIDIA_NIM_API_KEY = stringPreferencesKey("nvidia_nim_api_key")
        val CLOUDFLARE_ACCOUNT_ID = stringPreferencesKey("cloudflare_account_id")
        val CLOUDFLARE_API_TOKEN = stringPreferencesKey("cloudflare_api_token")
        val GROQ_API_KEY = stringPreferencesKey("groq_api_key")
        val ENABLE_GEMINI_GROUNDING = booleanPreferencesKey("enable_gemini_search_grounding")
        val TAVILY_API_KEY = stringPreferencesKey("tavily_api_key")
        val PRIORITISE_LOCAL_CORPUS = booleanPreferencesKey("prioritise_local_corpus")
        val SOURCE_UK_OFFICIAL_DATABASES = booleanPreferencesKey("source_uk_official_databases")
        val POINT_IN_TIME_DATE = stringPreferencesKey("point_in_time_date")
        val TWO_STEP_ISSUE_SPOTTER = booleanPreferencesKey("two_step_issue_spotter")
    }

    val importedSkills: Flow<List<ImportedLegalSkill>> = context.workspaceDataStore.data.map { prefs ->
        parseImportedSkillsJson(prefs[Keys.IMPORTED_SKILLS_JSON].orEmpty())
    }

    val workspaceConfig: Flow<WorkspaceConfig> = context.workspaceDataStore.data.map { prefs ->
        val mode = prefs[Keys.RESEARCH_MODE]?.let { name ->
            ResearchMode.entries.firstOrNull { it.name == name }
        } ?: ResearchMode.LAW_STUDENT

        val scope = prefs[Keys.JURISDICTION_SCOPE]?.let { name ->
            JurisdictionScope.entries.firstOrNull { it.name == name }
        } ?: JurisdictionScope.INCLUDE_PERSUASIVE

        val toggles = SourceToggles(
            bailiiAndTna = prefs[Keys.SOURCE_BAILII_TNA] ?: true,
            legislationGovUk = prefs[Keys.SOURCE_LEGISLATION] ?: true,
            openAccessCommentary = prefs[Keys.SOURCE_COMMENTARY] ?: true,
            ukOfficialDatabases = prefs[Keys.SOURCE_UK_OFFICIAL_DATABASES] ?: true
        )

        val playbook = LegalPlaybook.fromStored(prefs[Keys.LEGAL_PLAYBOOK])
        val skills = parseImportedSkillsJson(prefs[Keys.IMPORTED_SKILLS_JSON].orEmpty())
        val activeSkillId = prefs[Keys.ACTIVE_CUSTOM_SKILL_ID].orEmpty()
        val activeSkill = skills.firstOrNull { it.id == activeSkillId }

        WorkspaceConfig(
            researchMode = mode,
            jurisdictionScope = scope,
            sourceToggles = toggles,
            deepAnalysisPro = prefs[Keys.DEEP_ANALYSIS_PRO] ?: false,
            twoStepIssueSpotter = prefs[Keys.TWO_STEP_ISSUE_SPOTTER] ?: false,
            playbook = playbook,
            activeSkillId = activeSkill?.id.orEmpty(),
            activeSkillName = activeSkill?.name.orEmpty(),
            activeSkillInstructions = activeSkill?.markdownBody.orEmpty(),
            pointInTimeDate = prefs[Keys.POINT_IN_TIME_DATE].orEmpty().trim()
        )
    }

    val byokSettings: Flow<ByokSettings> = context.workspaceDataStore.data.map { prefs ->
        ByokSettings(
            provider = AiEngineProvider.fromStored(prefs[Keys.AI_PROVIDER]),
            apiKey = prefs[Keys.BYOK_API_KEY].orEmpty().trim(),
            corsProxyUrl = prefs[Keys.CORS_PROXY_URL].orEmpty().trim(),
            openAiBaseUrl = prefs[Keys.OPENAI_BASE_URL]?.trim()?.takeIf { it.isNotEmpty() }
                ?: "http://127.0.0.1:11434/v1",
            openAiModel = prefs[Keys.OPENAI_MODEL]?.trim()?.takeIf { it.isNotEmpty() }
                ?: "llama3.1:8b",
            openAiApiKey = prefs[Keys.OPENAI_API_KEY].orEmpty().trim(),
            enableGeminiSearchGrounding = prefs[Keys.ENABLE_GEMINI_GROUNDING] ?: true,
            autoFailoverEnabled = prefs[Keys.AUTO_FAILOVER_ENABLED] ?: true,
            openRouterApiKey = prefs[Keys.OPENROUTER_API_KEY].orEmpty().trim(),
            nvidiaNimApiKey = prefs[Keys.NVIDIA_NIM_API_KEY].orEmpty().trim(),
            cloudflareAccountId = prefs[Keys.CLOUDFLARE_ACCOUNT_ID].orEmpty().trim(),
            cloudflareApiToken = prefs[Keys.CLOUDFLARE_API_TOKEN].orEmpty().trim(),
            groqApiKey = prefs[Keys.GROQ_API_KEY].orEmpty().trim(),
            tavilyApiKey = prefs[Keys.TAVILY_API_KEY].orEmpty().trim(),
            prioritiseLocalCorpus = prefs[Keys.PRIORITISE_LOCAL_CORPUS] ?: true
        )
    }

    suspend fun setResearchMode(mode: ResearchMode) {
        context.workspaceDataStore.edit { prefs ->
            prefs[Keys.RESEARCH_MODE] = mode.name
        }
    }

    suspend fun setJurisdictionScope(scope: JurisdictionScope) {
        context.workspaceDataStore.edit { prefs ->
            prefs[Keys.JURISDICTION_SCOPE] = scope.name
        }
    }

    suspend fun setBailiiAndTna(enabled: Boolean) {
        context.workspaceDataStore.edit { prefs ->
            prefs[Keys.SOURCE_BAILII_TNA] = enabled
        }
    }

    suspend fun setLegislationGovUk(enabled: Boolean) {
        context.workspaceDataStore.edit { prefs ->
            prefs[Keys.SOURCE_LEGISLATION] = enabled
        }
    }

    suspend fun setOpenAccessCommentary(enabled: Boolean) {
        context.workspaceDataStore.edit { prefs ->
            prefs[Keys.SOURCE_COMMENTARY] = enabled
        }
    }

    suspend fun setUkOfficialDatabases(enabled: Boolean) {
        context.workspaceDataStore.edit { prefs ->
            prefs[Keys.SOURCE_UK_OFFICIAL_DATABASES] = enabled
        }
    }

    suspend fun setPointInTimeDate(date: String) {
        context.workspaceDataStore.edit { prefs ->
            prefs[Keys.POINT_IN_TIME_DATE] = date.trim()
        }
    }

    suspend fun setDeepAnalysisPro(enabled: Boolean) {
        context.workspaceDataStore.edit { prefs ->
            prefs[Keys.DEEP_ANALYSIS_PRO] = enabled
        }
    }

    suspend fun setTwoStepIssueSpotter(enabled: Boolean) {
        context.workspaceDataStore.edit { prefs ->
            prefs[Keys.TWO_STEP_ISSUE_SPOTTER] = enabled
        }
    }

    suspend fun setPlaybook(playbook: LegalPlaybook) {
        context.workspaceDataStore.edit { prefs ->
            prefs[Keys.LEGAL_PLAYBOOK] = playbook.name
            prefs[Keys.ACTIVE_CUSTOM_SKILL_ID] = ""
        }
    }

    suspend fun setActiveCustomSkill(skillId: String) {
        context.workspaceDataStore.edit { prefs ->
            prefs[Keys.ACTIVE_CUSTOM_SKILL_ID] = skillId
        }
    }

    suspend fun upsertAndActivateSkill(skill: ImportedLegalSkill) {
        context.workspaceDataStore.edit { prefs ->
            val current = parseImportedSkillsJson(prefs[Keys.IMPORTED_SKILLS_JSON].orEmpty())
                .filterNot { it.id == skill.id }
            val updated = listOf(skill) + current
            prefs[Keys.IMPORTED_SKILLS_JSON] = serializeImportedSkillsJson(updated.take(40))
            prefs[Keys.ACTIVE_CUSTOM_SKILL_ID] = skill.id
        }
    }

    suspend fun deleteImportedSkill(skillId: String) {
        context.workspaceDataStore.edit { prefs ->
            val current = parseImportedSkillsJson(prefs[Keys.IMPORTED_SKILLS_JSON].orEmpty())
                .filterNot { it.id == skillId }
            prefs[Keys.IMPORTED_SKILLS_JSON] = serializeImportedSkillsJson(current)
            if (prefs[Keys.ACTIVE_CUSTOM_SKILL_ID] == skillId) {
                prefs[Keys.ACTIVE_CUSTOM_SKILL_ID] = ""
            }
        }
    }

    suspend fun saveByokSettings(settings: ByokSettings) {
        context.workspaceDataStore.edit { prefs ->
            prefs[Keys.AI_PROVIDER] = settings.provider.name
            prefs[Keys.BYOK_API_KEY] = settings.apiKey.trim()
            prefs[Keys.CORS_PROXY_URL] = settings.corsProxyUrl.trim()
            prefs[Keys.OPENAI_BASE_URL] = settings.openAiBaseUrl.trim()
            prefs[Keys.OPENAI_MODEL] = settings.openAiModel.trim()
            prefs[Keys.OPENAI_API_KEY] = settings.openAiApiKey.trim()
            prefs[Keys.ENABLE_GEMINI_GROUNDING] = settings.enableGeminiSearchGrounding
            prefs[Keys.AUTO_FAILOVER_ENABLED] = settings.autoFailoverEnabled
            prefs[Keys.OPENROUTER_API_KEY] = settings.openRouterApiKey.trim()
            prefs[Keys.NVIDIA_NIM_API_KEY] = settings.nvidiaNimApiKey.trim()
            prefs[Keys.CLOUDFLARE_ACCOUNT_ID] = settings.cloudflareAccountId.trim()
            prefs[Keys.CLOUDFLARE_API_TOKEN] = settings.cloudflareApiToken.trim()
            prefs[Keys.GROQ_API_KEY] = settings.groqApiKey.trim()
            prefs[Keys.TAVILY_API_KEY] = settings.tavilyApiKey.trim()
            prefs[Keys.PRIORITISE_LOCAL_CORPUS] = settings.prioritiseLocalCorpus
        }
    }

    suspend fun setPrioritiseLocalCorpus(enabled: Boolean) {
        context.workspaceDataStore.edit { prefs ->
            prefs[Keys.PRIORITISE_LOCAL_CORPUS] = enabled
        }
    }

    private fun parseImportedSkillsJson(raw: String): List<ImportedLegalSkill> {
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val obj = arr.optJSONObject(i) ?: return@mapNotNull null
                val id = obj.optCleanString("id").trim()
                val name = obj.optCleanString("name").trim()
                val body = obj.optCleanString("markdownBody").trim()
                if (id.isBlank() || name.isBlank() || body.isBlank()) return@mapNotNull null
                ImportedLegalSkill(
                    id = id,
                    name = name,
                    description = obj.optCleanString("description").trim(),
                    sourceUrl = obj.optCleanString("sourceUrl").trim(),
                    markdownBody = body
                )
            }
        }.getOrDefault(emptyList())
    }

    private fun serializeImportedSkillsJson(skills: List<ImportedLegalSkill>): String {
        val arr = JSONArray()
        skills.forEach { s ->
            arr.put(
                JSONObject().apply {
                    put("id", s.id)
                    put("name", s.name)
                    put("description", s.description)
                    put("sourceUrl", s.sourceUrl)
                    put("markdownBody", s.markdownBody)
                }
            )
        }
        return arr.toString()
    }
}
