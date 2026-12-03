package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.AiEngineProvider
import com.example.model.ByokSettings
import com.example.model.JurisdictionScope
import com.example.model.ResearchMode
import com.example.model.SourceToggles
import com.example.model.WorkspaceConfig
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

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
        val AI_PROVIDER = stringPreferencesKey("ai_engine_provider")
        val BYOK_API_KEY = stringPreferencesKey("byok_api_key")
        val CORS_PROXY_URL = stringPreferencesKey("cors_proxy_url")
        val OPENAI_BASE_URL = stringPreferencesKey("openai_base_url")
        val OPENAI_MODEL = stringPreferencesKey("openai_model")
        val OPENAI_API_KEY = stringPreferencesKey("openai_api_key")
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
            openAccessCommentary = prefs[Keys.SOURCE_COMMENTARY] ?: true
        )

        WorkspaceConfig(
            researchMode = mode,
            jurisdictionScope = scope,
            sourceToggles = toggles,
            deepAnalysisPro = prefs[Keys.DEEP_ANALYSIS_PRO] ?: false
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
            openAiApiKey = prefs[Keys.OPENAI_API_KEY].orEmpty().trim()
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

    suspend fun setDeepAnalysisPro(enabled: Boolean) {
        context.workspaceDataStore.edit { prefs ->
            prefs[Keys.DEEP_ANALYSIS_PRO] = enabled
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
        }
    }
}
