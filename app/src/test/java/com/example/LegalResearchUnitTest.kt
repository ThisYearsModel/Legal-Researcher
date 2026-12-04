package com.example

import com.example.ai.LegalResearchRepository
import com.example.ai.OpenAiCompatibleRestClient
import com.example.model.AiEngineProvider
import com.example.model.AuthorityCurrencyStatus
import com.example.model.ByokSettings
import com.example.model.CaseAuthority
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
    fun `openAiClient extracts JSON object from fenced markdown responses`() {
        val client = OpenAiCompatibleRestClient()
        val raw = """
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
                "nvidia/llama-3.3-nemotron-super-49b-v1.5",
                "@cf/meta/llama-3.3-70b-instruct-fp8-fast"
            )
        )
        assertTrue(ranked.first() == "nvidia/llama-3.3-nemotron-super-49b-v1.5" || ranked.first() == "@cf/meta/llama-3.3-70b-instruct-fp8-fast")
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
