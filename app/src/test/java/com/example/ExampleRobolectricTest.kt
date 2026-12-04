package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.ai.LegalResearchRepository
import com.example.ai.LegalSystemInstructions
import com.example.ai.OpenAiCompatibleRestClient
import com.example.ai.UkLegalSkillsClient
import com.example.ai.optCleanString
import com.example.data.FederatedAtomSearchClient
import com.example.data.ResearchResultSerializer
import com.example.model.AiEngineProvider
import com.example.model.AnalysisSection
import com.example.model.AuthorityCurrencyStatus
import com.example.model.ByokSettings
import com.example.model.CaseAuthority
import com.example.model.CommentarySource
import com.example.model.FederatedFeedEntry
import com.example.model.GroundingSource
import com.example.model.IssueFraming
import com.example.model.JurisdictionScope
import com.example.model.LegalPlaybook
import com.example.model.LegalResearchResult
import com.example.model.ResearchMode
import com.example.model.SourceToggles
import com.example.model.StatuteAuthority
import com.example.model.WorkspaceConfig
import com.example.ui.components.buildBailiiSearchUrl
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException
import java.net.SocketException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun `read string from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("EW Legal", appName)
    }

    @Test
    fun `parseAtomXml parses TNA Find Case Law feed entries`() {
        val sampleAtom = """
            <?xml version="1.0" encoding="utf-8"?>
            <feed xmlns="http://www.w3.org/2005/Atom">
              <title>Find Case Law Search Results</title>
              <entry>
                <title>Test Claimant v Test Defendant [2024] UKSC 12</title>
                <link href="https://caselaw.nationalarchives.gov.uk/uksc/2024/12" rel="alternate"/>
                <published>2024-05-01T00:00:00Z</published>
                <summary type="html">&lt;p&gt;Supreme Court ruling on duty of care.&lt;/p&gt;</summary>
                <author><name>Supreme Court of the United Kingdom</name></author>
              </entry>
            </feed>
        """.trimIndent()

        val client = FederatedAtomSearchClient()
        val parsed = client.parseAtomXml(
            xml = sampleAtom,
            sweepSource = "TNA Find Case Law (2001–Present)",
            defaultType = "Judgment",
            maxEntries = 5
        )

        assertEquals(1, parsed.size)
        assertEquals("Test Claimant v Test Defendant [2024] UKSC 12", parsed[0].title)
        assertEquals("https://caselaw.nationalarchives.gov.uk/uksc/2024/12", parsed[0].url)
        assertEquals("Supreme Court of the United Kingdom", parsed[0].courtOrLegislationType)
        assertEquals("2024-05-01", parsed[0].publishedOrUpdated)
    }

    @Test
    fun `serializer roundtrips complete LegalResearchResult for offline Room cache`() {
        val original = LegalResearchResult(
            query = "Offer and acceptance by silence",
            config = WorkspaceConfig(
                researchMode = ResearchMode.LAW_STUDENT,
                jurisdictionScope = JurisdictionScope.EW_STRICT,
                sourceToggles = SourceToggles(),
                deepAnalysisPro = true
            ),
            framing = IssueFraming(
                chronologicalMaterialFacts = listOf("Buyer sent written offer", "Seller stayed silent"),
                legalDoctrinesAndIssues = listOf("Acceptance by silence"),
                causesOfActionAndProtections = listOf("Breach of contract (none formed)"),
                limitationAlerts = listOf("6 years under Limitation Act 1980, s 5"),
                statutorySearchQueries = listOf("Consumer Rights Act 2015 unsolicited goods", "Consumer Contracts Regulations 2013 inertia selling"),
                commonLawSearchQueries = listOf("Felthouse v Bindley acceptance by silence", "offer acceptance offeree silence England Wales")
            ),
            executiveSummary = "Silence cannot constitute acceptance.",
            analysisFrameworkLabel = "CLEO Problem Analysis",
            analysisSections = listOf(AnalysisSection("Law", "*Felthouse v Bindley* (1862) 11 CBNS 869.")),
            proceduralAndLimitationNotes = "Limitation Act 1980, s 5.",
            cases = emptyList(),
            statutes = listOf(
                StatuteAuthority(
                    title = "Consumer Rights Act 2015",
                    oscolaCitation = "Consumer Rights Act 2015, s 62",
                    legislationType = "UK Act of Parliament",
                    inForceStatus = "In force",
                    relevantProvisions = "Fairness requirement.",
                    url = "https://www.legislation.gov.uk/ukpga/2015/15/section/62"
                )
            ),
            commentary = listOf(
                CommentarySource(
                    title = "Contract Formation Notes",
                    oscolaCitation = "J Smith, 'Silence' [2020] LQR 1",
                    sourceType = "Journal",
                    keyTakeaways = "Confirms strict rule.",
                    url = "https://www.bailii.org"
                )
            ),
            oscolaFootnotes = listOf("*Felthouse v Bindley* (1862) 11 CBNS 869."),
            tableOfCases = listOf("*Felthouse v Bindley* (1862) 11 CBNS 869"),
            tableOfLegislation = listOf("Consumer Rights Act 2015"),
            webSearchQueriesExecuted = listOf("site:bailii.org Felthouse v Bindley"),
            groundingSources = listOf(GroundingSource("BAILII", "https://www.bailii.org")),
            modelUsed = "BYOK · gemini-4-hydrogen",
            tnaFeedHitsCount = 3,
            legislationFeedHitsCount = 2
        )

        val json = ResearchResultSerializer.toJson(original)
        val restored = ResearchResultSerializer.fromJson(json, cachedAtMillis = 123456L)

        assertEquals(original.query, restored.query)
        assertEquals(true, restored.servedFromCache)
        assertEquals(123456L, restored.cachedAtMillis)
        assertEquals(original.framing.legalDoctrinesAndIssues, restored.framing.legalDoctrinesAndIssues)
        assertEquals(original.statutes.size, restored.statutes.size)
        assertTrue(restored.config.deepAnalysisPro)
        assertEquals(3, restored.tnaFeedHitsCount)
        assertEquals(2, restored.legislationFeedHitsCount)
    }

    @Test
    fun `optCleanString returns fallback instead of literal null string`() {
        val json = JSONObject("""{"content":null,"title":"Felthouse v Bindley"}""")
        assertEquals("", json.optCleanString("content"))
        assertEquals("fallback", json.optCleanString("content", "fallback"))
        assertEquals("Felthouse v Bindley", json.optCleanString("title"))
    }

    @Test
    fun `extractChatCompletionJson handles null content with reasoning JSON fallback`() {
        val client = OpenAiCompatibleRestClient()
        val body = """
            {
              "model": "qwen/qwen3-next:free",
              "choices": [{
                "message": {
                  "content": null,
                  "reasoning": "Analysing issue... {\"executiveSummary\":\"Silence is not acceptance.\"}"
                }
              }]
            }
        """.trimIndent()
        val (jsonText, routedModel) = client.extractChatCompletionJson(
            httpCode = 200,
            body = body,
            endpoint = "https://openrouter.ai/api/v1/chat/completions",
            isAnthropic = false
        )
        assertEquals("qwen/qwen3-next:free", routedModel)
        assertEquals("Silence is not acceptance.", JSONObject(jsonText).optCleanString("executiveSummary"))
    }

    @Test
    fun `extractChatCompletionJson throws descriptive error instead of returning null string`() {
        val client = OpenAiCompatibleRestClient()
        val body = """{"choices":[{"message":{"content":null}}]}"""
        try {
            client.extractChatCompletionJson(
                httpCode = 200,
                body = body,
                endpoint = "https://openrouter.ai/api/v1/chat/completions",
                isAnthropic = false
            )
            fail("Expected IOException when content and reasoning are both null")
        } catch (expected: IOException) {
            assertTrue(expected.message.orEmpty().contains("empty or non-JSON", ignoreCase = true))
        }
    }

    @Test
    fun `extractChatCompletionJson detects inline error object on HTTP 200`() {
        val client = OpenAiCompatibleRestClient()
        val body = """{"error":{"code":429,"message":"Rate limit exceeded for free model"}}"""
        try {
            client.extractChatCompletionJson(
                httpCode = 200,
                body = body,
                endpoint = "https://openrouter.ai/api/v1/chat/completions",
                isAnthropic = false
            )
            fail("Expected IOException for inline error payload")
        } catch (expected: IOException) {
            assertTrue(expected.message.orEmpty().contains("429"))
            assertTrue(expected.message.orEmpty().contains("Rate limit exceeded"))
        }
    }

    @Test
    fun `normalizeGitHubRawUrl converts blob URLs to raw githubusercontent`() {
        val client = UkLegalSkillsClient()
        val input = "https://github.com/davendra/uk-legal-skills/blob/main/skills/contract-review/SKILL.md"
        val expected = "https://raw.githubusercontent.com/davendra/uk-legal-skills/main/skills/contract-review/SKILL.md"
        assertEquals(expected, client.normalizeGitHubRawUrl(input))
    }

    @Test
    fun `parseSkillMarkdown extracts YAML frontmatter and body`() {
        val client = UkLegalSkillsClient()
        val md = """
            ---
            name: "First Read Audit"
            description: "Rapid UK contract triage with SIGN/NEGOTIATE/WALK"
            ---
            # First Read Workflow
            1. Check governing law (England & Wales).
            2. Inspect UCTA 1977 caps.
        """.trimIndent()

        val skill = client.parseSkillMarkdown(
            rawMarkdown = md,
            fallbackName = "Fallback",
            sourceUrl = "https://example.com/SKILL.md"
        )
        assertEquals("First Read Audit", skill.name)
        assertEquals("Rapid UK contract triage with SIGN/NEGOTIATE/WALK", skill.description)
        assertTrue(skill.markdownBody.contains("Check governing law (England & Wales)."))
        assertTrue(!skill.markdownBody.contains("frontmatter"))
    }

    @Test
    fun `parseCatalogFromTreeJson filters skills commands and agents`() {
        val client = UkLegalSkillsClient()
        val treeJson = """
            {
              "tree": [
                {"type": "blob", "path": "README.md"},
                {"type": "blob", "path": "agents/uk-employment-counsel.md"},
                {"type": "blob", "path": "skills/uk-gdpr-audit/SKILL.md"},
                {"type": "blob", "path": "commands/first-read.md"},
                {"type": "tree", "path": "skills/uk-gdpr-audit"}
              ]
            }
        """.trimIndent()

        val catalog = client.parseCatalogFromTreeJson(treeJson)
        assertEquals(3, catalog.size)
        assertEquals("Skill", catalog[0].category)
        assertEquals("Uk Gdpr Audit", catalog[0].name)
        assertEquals("Command", catalog[1].category)
        assertEquals("Agent", catalog[2].category)
    }

    @Test
    fun `buildSpecialistLensBlock strips fenced code blocks and caps skill instructions`() {
        val longSkill = "Analyse liability clauses under UCTA 1977.\n```bash\nmcp run tool\n```\n" + "x".repeat(5_000)
        val config = WorkspaceConfig(
            activeSkillId = "skill:custom",
            activeSkillName = "Contract Audit",
            activeSkillInstructions = longSkill
        )
        val block = LegalSystemInstructions.buildSpecialistLensBlock(config, maxCustomChars = 500)
        assertTrue(block.contains("ACTIVE SPECIALIST CLAUDE SKILL (Contract Audit)"))
        assertTrue(!block.contains("mcp run tool"))
        assertTrue(block.length < 900)

        val playbookBlock = LegalSystemInstructions.buildSpecialistLensBlock(
            WorkspaceConfig(playbook = LegalPlaybook.CONTRACT_FIRST_READ)
        )
        assertTrue(playbookBlock.contains("CONTRACT FIRST-READ TRIAGE"))
        assertTrue(playbookBlock.contains("**SIGN**, **NEGOTIATE**, or **WALK**"))
    }

    @Test
    fun `serializer preserves playbook and active skill metadata across roundtrip`() {
        val original = LegalResearchResult(
            query = "SaaS cap review",
            config = WorkspaceConfig(
                researchMode = ResearchMode.PRACTITIONER,
                jurisdictionScope = JurisdictionScope.EW_STRICT,
                sourceToggles = SourceToggles(),
                playbook = LegalPlaybook.UK_GDPR_AUDIT,
                activeSkillId = "gh:davendra/uk-legal-skills:skills/gdpr/SKILL.md",
                activeSkillName = "UK GDPR Audit"
            ),
            framing = IssueFraming(emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), emptyList()),
            executiveSummary = "Summary",
            analysisFrameworkLabel = "UK GDPR Audit",
            analysisSections = emptyList(),
            proceduralAndLimitationNotes = "",
            cases = emptyList(),
            statutes = emptyList(),
            commentary = emptyList(),
            oscolaFootnotes = emptyList(),
            tableOfCases = emptyList(),
            tableOfLegislation = emptyList(),
            webSearchQueriesExecuted = emptyList(),
            groundingSources = emptyList(),
            modelUsed = "BYOK"
        )
        val restored = ResearchResultSerializer.fromJson(ResearchResultSerializer.toJson(original), cachedAtMillis = 999L)
        assertEquals(LegalPlaybook.UK_GDPR_AUDIT, restored.config.playbook)
        assertEquals("gh:davendra/uk-legal-skills:skills/gdpr/SKILL.md", restored.config.activeSkillId)
        assertEquals("UK GDPR Audit", restored.config.activeSkillName)
    }

    @Test
    fun `buildEfficiencyFailoverChain orders free providers before paid credits`() {
        val settings = ByokSettings(
            provider = AiEngineProvider.GEMINI,
            apiKey = "gem-key",
            autoFailoverEnabled = true,
            mistralApiKey = "mis-key",
            openRouterApiKey = "or-key",
            cerebrasApiKey = "cer-key",
            groqApiKey = "grq-key",
            githubModelsToken = "gh-key",
            openAiPaidKey = "oa-key",
            anthropicApiKey = "ant-key"
        )
        val ids = settings.buildEfficiencyFailoverChain().map { it.id }
        assertEquals(
            listOf(
                "gemini",
                "mistral",
                "openrouter",
                "cerebras",
                "groq",
                "github_models",
                "openai_paid",
                "anthropic_paid"
            ),
            ids
        )
        assertEquals(8, settings.configuredVaultCount)
    }

    @Test
    fun `buildEfficiencyFailoverChain puts primary OpenAI-compatible first and deduplicates vault match`() {
        val settings = ByokSettings(
            provider = AiEngineProvider.OPENAI_COMPATIBLE,
            openAiBaseUrl = "https://api.mistral.ai/v1/",
            openAiModel = "mistral-large-latest",
            openAiApiKey = "mis-key",
            autoFailoverEnabled = true,
            apiKey = "gem-key",
            mistralApiKey = "mis-key",
            openRouterApiKey = "or-key"
        )
        val ids = settings.buildEfficiencyFailoverChain().map { it.id }
        assertEquals(listOf("custom_primary", "gemini", "openrouter"), ids)
    }

    @Test
    fun `buildEfficiencyFailoverChain respects autoFailoverEnabled false`() {
        val settings = ByokSettings(
            provider = AiEngineProvider.GEMINI,
            apiKey = "gem-key",
            autoFailoverEnabled = false,
            mistralApiKey = "mis-key",
            openRouterApiKey = "or-key"
        )
        val ids = settings.buildEfficiencyFailoverChain().map { it.id }
        assertEquals(listOf("gemini"), ids)
    }

    @Test
    fun `formatGroundingSkipReason replaces raw quota billing dump with clear explanation`() {
        val repo = LegalResearchRepository()
        val raw = "You exceeded your current quota, please check your plan and billing details. https://aistudio.google.com/docs/rate-limits"
        val formatted = repo.formatGroundingSkipReason(429, raw)
        assertTrue(formatted.contains("separately from text tokens", ignoreCase = true))
        assertTrue(!formatted.contains("aistudio.google.com"))
    }

    @Test
    fun `extractCitedCasesFromTnaXml extracts LegalDocumentML refs and plain citations excluding self`() {
        val client = FederatedAtomSearchClient()
        val sampleXml = """
            <akomaNtoso xmlns:uk="https://caselaw.nationalarchives.gov.uk/akn">
              <judgment>
                <p>Applying <ref uk:type="case" uk:canonical="[1877] 2 App Cas 666">Brogden v Metropolitan Railway Co</ref>
                and distinguishing <ref uk:canonical="(1862) 11 CBNS 869" uk:type="case">Felthouse v Bindley</ref>.</p>
                <p>See also Thornton v Shoe Lane Parking Ltd [1971] 2 QB 163 and Modern v Self [2024] EWCA Civ 10.</p>
              </judgment>
            </akomaNtoso>
        """.trimIndent()

        val cited = client.extractCitedCasesFromTnaXml(
            xml = sampleXml,
            sourceTitle = "Modern v Self [2024] EWCA Civ 10"
        )
        assertTrue(cited.any { it.contains("Brogden v Metropolitan Railway Co") && it.contains("[1877] 2 App Cas 666") })
        assertTrue(cited.any { it.contains("Felthouse v Bindley") && it.contains("(1862) 11 CBNS 869") })
        assertTrue(cited.any { it.contains("Thornton v Shoe Lane Parking Ltd [1971] 2 QB 163") })
        assertTrue(cited.none { it.contains("Modern v Self") })
    }

    @Test
    fun `deduplicateAndRankCases sorts newest-first within tier and prefers TNA URLs over BAILII`() {
        val repo = LegalResearchRepository()
        fun sampleCase(
            name: String,
            citation: String,
            url: String,
            tier: Int,
            year: String
        ) = CaseAuthority(
            caseName = name,
            oscolaCitation = citation,
            url = url,
            tier = tier,
            tierLabel = "Tier $tier",
            courtName = "Court",
            decisionYear = year,
            authorityStatus = AuthorityCurrencyStatus.STRONG_AUTHORITY,
            currencyExplanation = "Current",
            subsequentTreatment = "Applied",
            materialFacts = "Facts",
            ratioDecidendi = "Ratio",
            notableObiter = "None"
        )

        val cases = listOf(
            sampleCase("Old Co v Old", "*Old Co v Old* [1893] 1 QB 256 (CA)", "https://www.bailii.org/ew/cases/EWCA/1893/1.html", tier = 2, year = "1893"),
            sampleCase("New Co v New", "*New Co v New* [2024] EWCA Civ 55", "https://www.bailii.org/ew/cases/EWCA/Civ/2024/55.html", tier = 2, year = "2024 (CA)"),
            sampleCase("New Co v New", "*New Co v New* [2024] EWCA Civ 55", "https://caselaw.nationalarchives.gov.uk/ewca/civ/2024/55", tier = 2, year = "2024"),
            sampleCase("Supreme Co v Top", "*Supreme Co v Top* [2021] UKSC 9", "https://caselaw.nationalarchives.gov.uk/uksc/2021/9", tier = 1, year = "2021")
        )

        val ranked = repo.deduplicateAndRankCases(cases)
        assertEquals(3, ranked.size)
        assertEquals("Supreme Co v Top", ranked[0].caseName)
        assertEquals("New Co v New", ranked[1].caseName)
        assertEquals("https://caselaw.nationalarchives.gov.uk/ewca/civ/2024/55", ranked[1].url)
        assertEquals("Old Co v Old", ranked[2].caseName)
    }

    @Test
    fun `buildSweep3AndSynthesisPrompt enforces TNA-first cascade and BAILII cited lineage section`() {
        val prompt = LegalSystemInstructions.buildSweep3AndSynthesisPrompt(
            query = "Acceptance by conduct vs silence",
            config = WorkspaceConfig(),
            framing = IssueFraming(
                chronologicalMaterialFacts = listOf("Offer sent"),
                legalDoctrinesAndIssues = listOf("Acceptance by silence"),
                causesOfActionAndProtections = listOf("Contract formation"),
                limitationAlerts = emptyList(),
                statutorySearchQueries = listOf("Consumer Rights Act 2015"),
                commonLawSearchQueries = listOf("acceptance by conduct")
            ),
            tnaFeedEntries = listOf(
                FederatedFeedEntry(
                    sweepSource = "TNA Find Case Law (2001–Present)",
                    title = "Alpha Ltd v Beta Ltd [2024] EWCA Civ 12",
                    url = "https://caselaw.nationalarchives.gov.uk/ewca/civ/2024/12",
                    courtOrLegislationType = "Court of Appeal",
                    publishedOrUpdated = "2024-03-01",
                    summary = "Conduct amounting to acceptance."
                )
            ),
            legislationFeedEntries = emptyList(),
            citedAuthoritiesInTna = listOf("Brogden v Metropolitan Railway Co (1877) 2 App Cas 666")
        )
        assertTrue(prompt.contains("SORTED NEWEST-FIRST — PRIORITISE THESE FIRST"))
        assertTrue(prompt.contains("CASES CITED INSIDE NEWEST TNA AUTHORITIES (TRACE ON BAILII AFTER EXHAUSTING TNA):"))
        assertTrue(prompt.contains("Brogden v Metropolitan Railway Co (1877) 2 App Cas 666"))
        assertTrue(prompt.contains("EXHAUST TNA -> BAILII BACKWARD-CITATION TRACING"))
    }

    @Test
    fun `extractChatCompletionJson turns Mistral top-level 402 error into clear Experiment-plan message`() {
        val client = OpenAiCompatibleRestClient()
        val body = """{"object":"error","message":"You need a subscription to access this API.","type":"invalid_request_error","code":null}"""
        try {
            client.extractChatCompletionJson(
                httpCode = 402,
                body = body,
                endpoint = "https://api.mistral.ai/v1/chat/completions",
                isAnthropic = false
            )
            fail("Expected IOException for Mistral 402")
        } catch (expected: IOException) {
            val msg = expected.message.orEmpty()
            assertTrue(msg.contains("Experiment tier", ignoreCase = true))
            assertTrue(msg.contains("console.mistral.ai"))
            assertTrue(!msg.contains("\"object\":\"error\""))
        }
    }

    @Test
    fun `isTransientConnectionAbort detects SocketException Software caused connection abort`() {
        val client = OpenAiCompatibleRestClient()
        assertTrue(client.isTransientConnectionAbort(SocketException("Software caused connection abort")))
        assertTrue(client.isTransientConnectionAbort(IOException("unexpected end of stream")))
    }

    @Test
    fun `filterAndRankChatModels prioritizes fast free models ahead of slow thinking models`() {
        val client = OpenAiCompatibleRestClient()
        val ranked = client.filterAndRankChatModels(
            listOf(
                "openai/gpt-4.1",
                "deepseek/deepseek-r1:free",
                "openrouter/free",
                "meta-llama/llama-3.3-70b-instruct:free"
            )
        )
        assertEquals("meta-llama/llama-3.3-70b-instruct:free", ranked[0])
        assertEquals("openrouter/free", ranked[1])
    }

    @Test
    fun `parseTavilyResponseJson parses BAILII and commentary hits safely`() {
        val client = FederatedAtomSearchClient()
        val json = """
            {
              "results": [
                {
                  "title": "Felthouse v Bindley [1862] EWHC CP J35",
                  "url": "https://www.bailii.org/ew/cases/EWHC/CP/1862/J35.html",
                  "content": "Acceptance cannot be imposed upon an offeree by silence."
                },
                {
                  "title": "Contract Formation Note",
                  "url": "https://ukscblog.com/note-1",
                  "content": null
                }
              ]
            }
        """.trimIndent()
        val parsed = client.parseTavilyResponseJson(json, "BAILII (Tavily Free Grounding)")
        assertEquals(2, parsed.size)
        assertEquals("BAILII Judgment / Resource", parsed[0].courtOrLegislationType)
        assertEquals("https://www.bailii.org/ew/cases/EWHC/CP/1862/J35.html", parsed[0].url)
        assertEquals("UK Legal Commentary", parsed[1].courtOrLegislationType)
        assertEquals("", parsed[1].summary)
    }

    @Test
    fun `buildBailiiSearchUrl creates boolean EW and UK case search URL`() {
        val url = buildBailiiSearchUrl("acceptance by silence Felthouse")
        assertTrue(url.startsWith("https://www.bailii.org/cgi-bin/lucy_search_1.cgi?"))
        assertTrue(url.contains("query=acceptance"))
        assertTrue(url.contains("mask_path=ew%2Fcases%20uk%2Fcases"))
    }

    @Test
    fun `buildSweep3AndSynthesisPrompt includes Tavily BAILII grounding entries when provided`() {
        val prompt = LegalSystemInstructions.buildSweep3AndSynthesisPrompt(
            query = "Acceptance by silence",
            config = WorkspaceConfig(),
            framing = IssueFraming(
                chronologicalMaterialFacts = listOf("Offer sent"),
                legalDoctrinesAndIssues = listOf("Acceptance by silence"),
                causesOfActionAndProtections = listOf("Contract"),
                limitationAlerts = emptyList(),
                statutorySearchQueries = listOf("Consumer Rights Act 2015"),
                commonLawSearchQueries = listOf("Felthouse v Bindley")
            ),
            tnaFeedEntries = emptyList(),
            legislationFeedEntries = emptyList(),
            bailiiWebGroundingEntries = listOf(
                FederatedFeedEntry(
                    sweepSource = "BAILII (Tavily Free Grounding)",
                    title = "Brogden v Metropolitan Railway Co (1877)",
                    url = "https://www.bailii.org/uk/cases/UKHL/1877/1.html",
                    courtOrLegislationType = "BAILII Judgment / Resource",
                    publishedOrUpdated = "",
                    summary = "Acceptance by conduct."
                )
            )
        )
        assertTrue(prompt.contains("SWEEP 3 LIVE RESULTS — BAILII & UK LEGAL WEB GROUNDING (TAVILY FREE SEARCH):"))
        assertTrue(prompt.contains("https://www.bailii.org/uk/cases/UKHL/1877/1.html"))
    }
}
