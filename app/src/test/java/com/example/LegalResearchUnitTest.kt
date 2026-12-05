package com.example

import com.example.ai.LegalResearchRepository
import com.example.ai.LegalSystemInstructions
import com.example.ai.OpenAiCompatibleRestClient
import com.example.data.FederatedAtomSearchClient
import com.example.model.AiEngineProvider
import com.example.model.AuthorityCurrencyStatus
import com.example.model.ByokSettings
import com.example.model.CaseAuthority
import com.example.model.FederatedFeedEntry
import com.example.model.IssueFraming
import com.example.model.WorkspaceConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LegalResearchUnitTest {

    @Test
    fun `deduplicateAndRankCases merges neutral citations and sorts Tier 1 to Tier 5`() {
        val repo = LegalResearchRepository()
        val cases = listOf(
            CaseAuthority(
                caseName = "Carlill v Carbolic Smoke Ball Co",
                oscolaCitation = "*Carlill v Carbolic Smoke Ball Co* [1893] 1 QB 256 (CA)",
                url = "https://www.bailii.org/ew/cases/EWCA/Civ/1892/1.html",
                tier = 2,
                tierLabel = "Tier 2: EWCA — Binding",
                courtName = "EWCA",
                decisionYear = "1892",
                authorityStatus = AuthorityCurrencyStatus.STRONG_AUTHORITY,
                currencyExplanation = "Foundational CA authority.",
                subsequentTreatment = "Followed repeatedly",
                materialFacts = "Advertised £100 reward.",
                ratioDecidendi = "Unilateral offer accepted by performance.",
                notableObiter = "None material"
            ),
            CaseAuthority(
                caseName = "Cavendish Square Holding BV v Makdessi",
                oscolaCitation = "*Cavendish Square Holding BV v Makdessi* [2015] UKSC 67, [2016] AC 1172",
                url = "",
                tier = 1,
                tierLabel = "Tier 1: UKSC — Binding",
                courtName = "UKSC",
                decisionYear = "2015",
                authorityStatus = AuthorityCurrencyStatus.STRONG_AUTHORITY,
                currencyExplanation = "Leading Supreme Court decision.",
                subsequentTreatment = "Applied",
                materialFacts = "Commercial non-compete.",
                ratioDecidendi = "Legitimate interest test for penalty clauses.",
                notableObiter = "None material"
            ),
            CaseAuthority(
                caseName = "Cavendish Square Holding v Makdessi (Duplicate)",
                oscolaCitation = "*Cavendish Square Holding BV v Makdessi* [2015] UKSC 67",
                url = "https://caselaw.nationalarchives.gov.uk/uksc/2015/67",
                tier = 1,
                tierLabel = "Tier 1: UKSC — Binding",
                courtName = "UKSC",
                decisionYear = "2015",
                authorityStatus = AuthorityCurrencyStatus.STRONG_AUTHORITY,
                currencyExplanation = "Leading Supreme Court decision.",
                subsequentTreatment = "Applied",
                materialFacts = "Commercial non-compete.",
                ratioDecidendi = "Legitimate interest test for penalty clauses.",
                notableObiter = "None material"
            )
        )

        val ranked = repo.deduplicateAndRankCases(cases)
        assertEquals(2, ranked.size)
        assertEquals(1, ranked[0].tier)
        assertEquals("https://caselaw.nationalarchives.gov.uk/uksc/2015/67", ranked[0].url)
        assertEquals(2, ranked[1].tier)
    }

    @Test
    fun `openAiClient resolves chat completions URLs cleanly`() {
        val client = OpenAiCompatibleRestClient()
        assertEquals(
            "http://127.0.0.1:11434/v1/chat/completions",
            client.resolveChatCompletionsUrl("http://127.0.0.1:11434")
        )
        assertEquals(
            "http://127.0.0.1:11434/v1/chat/completions",
            client.resolveChatCompletionsUrl("http://127.0.0.1:11434/v1/")
        )
        assertEquals(
            "http://127.0.0.1:8080/v1/chat/completions",
            client.resolveChatCompletionsUrl("http://127.0.0.1:8080/v1/chat/completions")
        )
    }

    @Test
    fun `openAiClient extracts JSON object from fenced markdown and think blocks`() {
        val client = OpenAiCompatibleRestClient()
        val raw = """
            <think>
            Weighing Felthouse v Bindley and unsolicited goods regulations. {ignore: "brace inside think"}
            </think>
            Here is your legal research pack:
            ```json
            {"executiveSummary":"Silence is not acceptance."}
            ```
        """.trimIndent()
        assertEquals("""{"executiveSummary":"Silence is not acceptance."}""", client.extractJsonObjectString(raw))
    }

    @Test
    fun `openAiClient resolves models URLs and ranks chat models ahead of guard and whisper`() {
        val client = OpenAiCompatibleRestClient()
        assertEquals(
            "https://api.groq.com/openai/v1/models",
            client.resolveModelsUrl("https://api.groq.com/openai/v1")
        )
        assertEquals(
            "http://127.0.0.1:11434/v1/models",
            client.resolveModelsUrl("http://127.0.0.1:11434/v1/chat/completions")
        )
        val ranked = client.filterAndRankChatModels(
            listOf(
                "whisper-large-v3",
                "meta-llama/llama-prompt-guard-2-22m",
                "openai/gpt-oss-20b",
                "openai/gpt-oss-120b",
                "qwen/qwen3.8-27b"
            )
        )
        assertEquals(
            listOf("openai/gpt-oss-120b", "qwen/qwen3.8-27b", "openai/gpt-oss-20b"),
            ranked
        )
    }

    @Test
    fun `openAiClient detects free provider prefixes and ranks NVIDIA NIM and Cloudflare chat models`() {
        val client = OpenAiCompatibleRestClient()
        assertEquals("NVIDIA NIM", client.resolveProviderPrefix("https://integrate.api.nvidia.com/v1"))
        assertEquals("Cloudflare AI", client.resolveProviderPrefix("https://api.cloudflare.com/client/v4/accounts/abc123/ai/v1"))
        assertEquals("OpenRouter", client.resolveProviderPrefix("https://openrouter.ai/api/v1"))
        assertEquals("Groq", client.resolveProviderPrefix("https://api.groq.com/openai/v1"))
        assertEquals("Local AI", client.resolveProviderPrefix("http://127.0.0.1:11434/v1"))

        val ranked = client.filterAndRankChatModels(
            listOf(
                "meta/llama-3.1-8b-instruct",
                "deepseek/deepseek-r1:free",
                "qwen/qwen3-235b-thinking",
                "meta/llama-3.3-70b-instruct",
                "@cf/meta/llama-3.3-70b-instruct-fp8-fast"
            )
        )
        assertTrue(ranked.first() == "meta/llama-3.3-70b-instruct" || ranked.first() == "@cf/meta/llama-3.3-70b-instruct-fp8-fast")
        assertTrue(ranked.indexOf("deepseek/deepseek-r1:free") > ranked.indexOf("meta/llama-3.1-8b-instruct"))
        assertTrue(ranked.indexOf("qwen/qwen3-235b-thinking") > ranked.indexOf("meta/llama-3.1-8b-instruct"))
    }

    @Test
    fun `buildCompactSingleCallPrompt injects localHints and multi-issue completeness directive`() {
        val hints = IssueFraming(
            chronologicalMaterialFacts = emptyList(),
            legalDoctrinesAndIssues = listOf("Contract formation, acceptance by silence & inertia selling"),
            causesOfActionAndProtections = listOf("Consumer Contracts Regulations 2013 reg 27A"),
            limitationAlerts = emptyList(),
            statutorySearchQueries = listOf("Consumer Contracts Regulations 2013 inertia selling"),
            commonLawSearchQueries = listOf("Felthouse v Bindley Brogden"),
            statuteTitleKeywords = listOf("Consumer Contracts", "Consumer Rights")
        )
        val prompt = LegalSystemInstructions.buildCompactSingleCallPrompt(
            query = "Email offer saying silence counts as acceptance. Separately, publisher posted an unsolicited £80 textbook.",
            config = WorkspaceConfig(),
            tnaFeedEntries = emptyList(),
            legislationFeedEntries = emptyList(),
            localHints = hints
        )
        assertTrue(prompt.contains("PRE-SPOTTED DOCTRINES & STATUTES TO ADDRESS:"))
        assertTrue(prompt.contains("Contract formation, acceptance by silence & inertia selling"))
        assertTrue(prompt.contains("Consumer Contracts Regulations 2013 reg 27A"))
        assertTrue(prompt.contains("MULTI-ISSUE COMPLETENESS:"))
    }

    @Test
    fun `shouldEnableGeminiSearchGrounding yields to Local Corpus and Tavily hits first`() {
        val repo = LegalResearchRepository()
        assertTrue(
            repo.shouldEnableGeminiSearchGrounding(
                settingEnabled = true,
                skippedForLocalSavings = false,
                tavilyHitsCount = 0
            )
        )
        assertFalse(
            repo.shouldEnableGeminiSearchGrounding(
                settingEnabled = true,
                skippedForLocalSavings = false,
                tavilyHitsCount = 3
            )
        )
        assertFalse(
            repo.shouldEnableGeminiSearchGrounding(
                settingEnabled = true,
                skippedForLocalSavings = true,
                tavilyHitsCount = 0
            )
        )
    }

    @Test
    fun `deduplicateAgainstLocalCorpus drops duplicate live cases and retains all uncovered authorities`() {
        val client = FederatedAtomSearchClient()
        val localHits = listOf(
            FederatedFeedEntry(
                sweepSource = "Local Open Corpus (UK Courts)",
                title = "Smith v Jones Ltd [2024] EWCA Civ 12",
                url = "",
                courtOrLegislationType = "Court of Appeal",
                publishedOrUpdated = "2024-02-01",
                summary = "Local excerpt on contract offer."
            ),
            FederatedFeedEntry(
                sweepSource = "Auto-Cached TNA Rulings",
                title = "Alpha Co v Beta Ltd",
                url = "https://caselaw.nationalarchives.gov.uk/ewhc/comm/2023/99",
                courtOrLegislationType = "High Court",
                publishedOrUpdated = "2023-06-15",
                summary = "Cached commercial dispute."
            )
        )
        val liveHits = listOf(
            FederatedFeedEntry(
                sweepSource = "TNA Find Case Law (2001–Present)",
                title = "Smith v Jones Ltd [2024] EWCA Civ 12",
                url = "https://caselaw.nationalarchives.gov.uk/ewca/civ/2024/12",
                courtOrLegislationType = "Court of Appeal",
                publishedOrUpdated = "2024-02-01",
                summary = "Live duplicate."
            ),
            FederatedFeedEntry(
                sweepSource = "BAILII (Tavily Free Grounding)",
                title = "Alpha Co v Beta Ltd [2023] EWHC 99 (Comm)",
                url = "https://www.bailii.org/ew/cases/EWHC/Comm/2023/99.html",
                courtOrLegislationType = "BAILII Judgment",
                publishedOrUpdated = "",
                summary = "Title duplicate."
            ),
            FederatedFeedEntry(
                sweepSource = "TNA Find Case Law (2001–Present)",
                title = "Supreme Authority Co v Crown [2025] UKSC 4",
                url = "https://caselaw.nationalarchives.gov.uk/uksc/2025/4",
                courtOrLegislationType = "UK Supreme Court",
                publishedOrUpdated = "2025-02-10",
                summary = "New Tier 1 authority."
            )
        )

        val result = client.deduplicateAgainstLocalCorpus(localHits, liveHits)
        assertEquals(2, result.skippedDuplicateCount)
        assertEquals(1, result.uncoveredLiveEntries.size)
        assertEquals("Supreme Authority Co v Crown [2025] UKSC 4", result.uncoveredLiveEntries[0].title)
        assertEquals(
            "https://caselaw.nationalarchives.gov.uk/ewca/civ/2024/12",
            result.enrichedLocalEntries[0].url
        )
    }

    @Test
    fun `byokSettings provider flags isolate Gemini BYOK and Local Ollama`() {
        val localSettings = ByokSettings(
            provider = AiEngineProvider.OPENAI_COMPATIBLE,
            apiKey = "AIzaShouldBeIgnoredWhenLocalSelected",
            openAiBaseUrl = "http://127.0.0.1:11434/v1",
            openAiModel = "llama3.2:3b",
            openAiApiKey = ""
        )
        assertTrue(localSettings.isOpenAiCompatibleActive)
        assertFalse(localSettings.isByokActive)
    }
}
