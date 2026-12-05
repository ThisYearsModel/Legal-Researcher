package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.ai.LegalResearchRepository
import com.example.ai.LegalSystemInstructions
import com.example.ai.OpenAiCompatibleRestClient
import com.example.ai.UkLegalSkillsClient
import com.example.ai.optCleanString
import com.example.data.FederatedAtomSearchClient
import com.example.data.LocalCaseLawRepository
import com.example.data.ResearchResultSerializer
import kotlinx.coroutines.runBlocking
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
import org.junit.Assert.assertFalse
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
            endpoint = "https://openrouter.ai/api/v1/chat/completions"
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
                endpoint = "https://openrouter.ai/api/v1/chat/completions"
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
                endpoint = "https://openrouter.ai/api/v1/chat/completions"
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
    fun `buildEfficiencyFailoverChain orders the 5 free providers and requires both Cloudflare fields`() {
        val settings = ByokSettings(
            provider = AiEngineProvider.GEMINI,
            apiKey = "gem-key",
            autoFailoverEnabled = true,
            openRouterApiKey = "or-key",
            nvidiaNimApiKey = "nvapi-key",
            cloudflareAccountId = "cf-acct-123",
            cloudflareApiToken = "cf-tok-456",
            groqApiKey = "grq-key"
        )
        val ids = settings.buildEfficiencyFailoverChain().map { it.id }
        assertEquals(
            listOf(
                "gemini",
                "openrouter",
                "nvidia_nim",
                "cloudflare_ai",
                "groq"
            ),
            ids
        )
        assertEquals(5, settings.configuredVaultCount)

        val missingCfToken = settings.copy(cloudflareApiToken = "")
        assertFalse("cloudflare_ai" in missingCfToken.buildEfficiencyFailoverChain().map { it.id })
        assertEquals(4, missingCfToken.configuredVaultCount)
    }

    @Test
    fun `buildEfficiencyFailoverChain puts primary OpenAI-compatible first and deduplicates vault match`() {
        val settings = ByokSettings(
            provider = AiEngineProvider.OPENAI_COMPATIBLE,
            openAiBaseUrl = "https://integrate.api.nvidia.com/v1/",
            openAiModel = "meta/llama-3.3-70b-instruct",
            openAiApiKey = "nvapi-key",
            autoFailoverEnabled = true,
            apiKey = "gem-key",
            openRouterApiKey = "or-key",
            nvidiaNimApiKey = "nvapi-key"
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
            nvidiaNimApiKey = "nvapi-key",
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
    fun `buildSingleCallResearchPrompt enforces TNA-first cascade and omits empty framing fields`() {
        val prompt = LegalSystemInstructions.buildSingleCallResearchPrompt(
            query = "Acceptance by conduct vs silence",
            config = WorkspaceConfig(),
            localHints = IssueFraming(
                chronologicalMaterialFacts = emptyList(),
                legalDoctrinesAndIssues = emptyList(),
                causesOfActionAndProtections = emptyList(),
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
        assertFalse(prompt.contains("Material Facts:"))
        assertFalse(prompt.contains("Limitation Alerts:"))
    }

    @Test
    fun `extractChatCompletionJson parses Cloudflare errors array cleanly`() {
        val client = OpenAiCompatibleRestClient()
        val body = """{"success":false,"errors":[{"code":7000,"message":"Workers AI daily neuron limit exceeded"}],"messages":[]}"""
        try {
            client.extractChatCompletionJson(
                httpCode = 429,
                body = body,
                endpoint = "https://api.cloudflare.com/client/v4/accounts/abc/ai/v1/chat/completions"
            )
            fail("Expected IOException for Cloudflare error payload")
        } catch (expected: IOException) {
            val msg = expected.message.orEmpty()
            assertTrue(msg.contains("7000"))
            assertTrue(msg.contains("Workers AI daily neuron limit exceeded"))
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
    fun `buildSingleCallResearchPrompt includes Tavily BAILII grounding entries when provided`() {
        val prompt = LegalSystemInstructions.buildSingleCallResearchPrompt(
            query = "Acceptance by silence",
            config = WorkspaceConfig(),
            localHints = IssueFraming(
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

    @Test
    fun `localCorpus imports JSONL JSON and LegalDocML XML into SQLite FTS4 and ranks user corpus first`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = LocalCaseLawRepository.getInstance(context)
        repo.clearCorpus(null)

        val jsonl = """
            {"case_id":"uksc_2022_1","title":"Smith v Jones Ltd","citation":"[2022] UKSC 15","court":"UK Supreme Court","year":2022,"text":"An unfair dismissal claim involving breach of mutual trust and confidence under English employment law."}
            {"case_id":"ewca_2018_4","title":"Old Co v Worker","citation":"[2018] EWCA Civ 9","court":"Court of Appeal","year":2018,"text":"Earlier mutual trust and unfair dismissal appeal."}
        """.trimIndent()
        val importRes = repo.importFromStream(
            corpusName = "Test LexGLUE UK",
            fileName = "uk_courts_cases.jsonl",
            inputStream = jsonl.byteInputStream()
        )
        assertEquals(2, importRes.importedCount)

        val xml = """
            <akomaNtoso xmlns:uk="https://caselaw.nationalarchives.gov.uk/akn">
              <meta><FRBRdate date="2024-02-10"/></meta>
              <title>Modern Worker v Employer [2024] EAT 11</title>
              <judgment><p>Applying <ref uk:type="case" uk:canonical="[2022] UKSC 15">Smith v Jones Ltd</ref> on constructive unfair dismissal.</p></judgment>
            </akomaNtoso>
        """.trimIndent()
        val xmlRes = repo.importFromStream(
            corpusName = "Test LegalDocML",
            fileName = "eat_2024_11.xml",
            inputStream = xml.byteInputStream()
        )
        assertEquals(1, xmlRes.importedCount)

        val hits = repo.searchLocalCorpus(listOf("unfair dismissal"), maxResults = 5)
        assertEquals(3, hits.size)
        // Sorted newest-first within user corpus: 2024 -> 2022 -> 2018
        assertTrue(hits[0].title.contains("Modern Worker v Employer"))
        assertTrue(hits[1].title.contains("Smith v Jones Ltd"))
        assertTrue(hits[2].title.contains("Old Co v Worker"))
        assertTrue(hits[0].summary.contains("unfair dismissal", ignoreCase = true))

        // Verify User Open Corpus (isUserCorpus=true) ranks ahead of Auto-Cached Live Feed (isUserCorpus=false)
        repo.upsertRecords(
            records = listOf(
                com.example.model.LocalCaseLawRecord(
                    docKey = "",
                    corpusName = "Auto-Cached Live",
                    title = "Cached Co v Claimant [2025] EWCA Civ 1",
                    citation = "[2025] EWCA Civ 1",
                    court = "Court of Appeal",
                    decisionYear = 2025,
                    publishedDate = "2025-01-10",
                    url = "https://caselaw.nationalarchives.gov.uk/ewca/civ/2025/1",
                    summary = "Unfair dismissal appeal in auto-cached live feed.",
                    fullTextExcerpt = "Unfair dismissal appeal in auto-cached live feed.",
                    isUserCorpus = false
                )
            ),
            isUserCorpus = false
        )
        val prioritizedHits = repo.searchLocalCorpus(listOf("unfair dismissal"), maxResults = 5)
        assertEquals(4, prioritizedHits.size)
        assertTrue(prioritizedHits[0].sweepSource.startsWith("Local Open Corpus"))
        assertTrue(prioritizedHits[3].title.contains("Cached Co v Claimant"))

        repo.clearCorpus("Test LegalDocML")
        assertEquals(3, repo.stats.value.totalCount)
        repo.clearCorpus(null)
        assertEquals(0, repo.stats.value.totalCount)
    }

    @Test
    fun `parseGovUkSearchJson Judiciary and EurLex parsers decode live UK and EU feeds`() {
        val client = FederatedAtomSearchClient()

        val govJson = """
            {
              "results": [
                {
                  "title": "Ms A v Acme Ltd: 2200123/2024",
                  "link": "/employment-tribunal-decisions/ms-a-v-acme-ltd-2200123-2024",
                  "description": "<p>Unfair dismissal and wrongful dismissal judgment.</p>",
                  "public_timestamp": "2024-09-12T10:00:00Z"
                }
              ]
            }
        """.trimIndent()
        val govHits = client.parseGovUkSearchJson(govJson, "Employment Tribunal (GOV.UK)")
        assertEquals(1, govHits.size)
        assertEquals("https://www.gov.uk/employment-tribunal-decisions/ms-a-v-acme-ltd-2200123-2024", govHits[0].url)
        assertEquals("2024-09-12", govHits[0].publishedOrUpdated)

        val judJson = """
            [
              {
                "date": "2024-11-04T09:30:00",
                "link": "https://www.judiciary.uk/judgments/sample-sentencing-remarks/",
                "title": {"rendered": "R v Bloggs &#8211; Sentencing Remarks"},
                "excerpt": {"rendered": "<p>High Court sentencing remarks in fraud trial.</p>"}
              }
            ]
        """.trimIndent()
        val judHits = client.parseJudiciaryWpJson(judJson)
        assertEquals(1, judHits.size)
        assertTrue(judHits[0].title.contains("Sentencing Remarks"))
        assertEquals("2024-11-04", judHits[0].publishedOrUpdated)

        val eurJson = """
            {
              "results": {
                "bindings": [
                  {
                    "work": {"value": "http://publications.europa.eu/resource/cellar/abc"},
                    "title": {"value": "Case C-311/18 Schrems II GDPR transfer"},
                    "date": {"value": "2020-07-16"}
                  }
                ]
              }
            }
        """.trimIndent()
        val eurHits = client.parseEurLexSparqlJson(eurJson)
        assertEquals(1, eurHits.size)
        assertTrue(eurHits[0].sweepSource.contains("Tier 5 Persuasive"))
    }

    @Test
    fun `prompts place STEP 0 local open corpora before TNA and BAILII sweeps`() {
        val localHit = FederatedFeedEntry(
            sweepSource = "Local Open Corpus (UK Courts)",
            title = "Guest Services Ltd v Shelmerdine [2020] EWCA Civ 85",
            url = "https://caselaw.nationalarchives.gov.uk/ewca/civ/2020/85",
            courtOrLegislationType = "Court of Appeal",
            publishedOrUpdated = "2020-02-04",
            summary = "Restrictive covenant construction."
        )
        val fullPrompt = LegalSystemInstructions.buildSingleCallResearchPrompt(
            query = "Restrictive covenant enforceability",
            config = WorkspaceConfig(),
            localHints = IssueFraming(emptyList(), listOf("Restraint of trade"), emptyList(), emptyList(), emptyList(), emptyList()),
            tnaFeedEntries = emptyList(),
            legislationFeedEntries = emptyList(),
            localCorpusEntries = listOf(localHit)
        )
        val compactPrompt = LegalSystemInstructions.buildCompactSingleCallPrompt(
            query = "Restrictive covenant enforceability",
            config = WorkspaceConfig(),
            tnaFeedEntries = emptyList(),
            legislationFeedEntries = emptyList(),
            localCorpusEntries = listOf(localHit),
            localHints = IssueFraming(emptyList(), listOf("Restraint of trade"), emptyList(), emptyList(), emptyList(), emptyList())
        )
        assertTrue(fullPrompt.contains("STEP 0 RESULTS — LOCAL OFFLINE CASE-LAW & OPEN RESEARCH CORPORA"))
        assertTrue(fullPrompt.indexOf("STEP 0 RESULTS") < fullPrompt.indexOf("SWEEP 1 RESULT"))
        assertTrue(compactPrompt.contains("STEP 0 LOCAL OPEN CORPORA"))
        assertTrue(compactPrompt.contains("Restraint of trade"))
        assertTrue(compactPrompt.contains("MULTI-ISSUE COMPLETENESS:"))
    }

    @Test
    fun `collectZeroTokenFeedEntries deduplicates URLs and spendCap error formatting guides user`() {
        val repo = LegalResearchRepository()
        val bundle = FederatedAtomSearchClient.FederatedSweepBundle(
            localCorpusEntries = listOf(
                FederatedFeedEntry(
                    sweepSource = "Local Open Corpus",
                    title = "Smith v Jones [2024] UKSC 1",
                    url = "https://caselaw.nationalarchives.gov.uk/uksc/2024/1",
                    courtOrLegislationType = "UK Supreme Court",
                    publishedOrUpdated = "2024-01-15",
                    summary = "Local corpus match."
                )
            ),
            tnaEntries = listOf(
                FederatedFeedEntry(
                    sweepSource = "TNA Find Case Law",
                    title = "Smith v Jones [2024] UKSC 1",
                    url = "https://caselaw.nationalarchives.gov.uk/uksc/2024/1",
                    courtOrLegislationType = "UK Supreme Court",
                    publishedOrUpdated = "2024-01-15",
                    summary = "Duplicate TNA entry."
                ),
                FederatedFeedEntry(
                    sweepSource = "TNA Find Case Law",
                    title = "Brown v Regulator [2025] EWCA Civ 42",
                    url = "https://caselaw.nationalarchives.gov.uk/ewca/civ/2025/42",
                    courtOrLegislationType = "Court of Appeal",
                    publishedOrUpdated = "2025-03-01",
                    summary = "Live feed hit."
                )
            ),
            legislationEntries = emptyList(),
            govUkTribunalEntries = listOf(
                FederatedFeedEntry(
                    sweepSource = "Employment Tribunal (GOV.UK)",
                    title = "A v B [2024] ET 1",
                    url = "https://www.gov.uk/employment-tribunal-decisions/a-v-b",
                    courtOrLegislationType = "Employment Tribunal",
                    publishedOrUpdated = "2024-06-01",
                    summary = "Tribunal decision."
                )
            )
        )

        assertEquals(4, bundle.allEntries().size)
        val collected = repo.collectZeroTokenFeedEntries(bundle)
        assertEquals(3, collected.size)
        assertEquals("Local Open Corpus", collected[0].sweepSource)

        assertTrue(
            repo.isSpendCapError(
                "Your project has exceeded its monthly spending cap. Please go to AI Studio at https://ai.studio/spend"
            )
        )

        val formatted = repo.formatActionableAiFailureMessage(
            failoverFailures = listOf(
                "Built-in Gemini: Your project has exceeded its monthly spending cap. Please go to AI Studio at https://ai.studio/spend"
            ),
            zeroTokenHitCount = collected.size
        )
        assertTrue(formatted.contains("https://ai.studio/spend"))
        assertTrue(formatted.contains("OpenRouter Free"))
        assertTrue(formatted.contains("3 live UK/EU feed & Local Corpus Vault match(es)"))
    }

    @Test
    fun `parseHansardJson and parseGazetteFeed parse Parliamentary debates and Gazette notices`() {
        val client = FederatedAtomSearchClient()
        val hansardJson = """
            {
              "Results": [
                {
                  "DebateSection": "Consumer Rights Bill",
                  "MemberName": "Baroness Neville-Rolfe",
                  "House": "Lords",
                  "SittingDate": "2015-01-12T00:00:00",
                  "ContributionTextFull": "<p>Clarifying transparency requirements under clause 62.</p>",
                  "DebateSectionExtId": "abc-123"
                }
              ]
            }
        """.trimIndent()
        val hansard = client.parseHansardJson(hansardJson)
        assertEquals(1, hansard.size)
        assertEquals("UK Parliament Hansard (Spoken Debates)", hansard[0].sweepSource)
        assertTrue(hansard[0].title.contains("Consumer Rights Bill"))
        assertEquals("https://hansard.parliament.uk/Lords/2015-01-12/debates/abc-123", hansard[0].url)

        val statementsJson = """
            {
              "results": [
                {
                  "value": {
                    "id": 1581457,
                    "uin": "HLWS518",
                    "title": "Renters' Rights Implementation",
                    "dateMade": "2025-03-10T00:00:00",
                    "house": "Lords",
                    "answeringMember": {"name": "Baroness Taylor"},
                    "statementText": "<p>Commencement timetable for Awaab's Law duties.</p>"
                  }
                }
              ],
              "totalResults": 1
            }
        """.trimIndent()
        val statements = client.parseWrittenStatementsJson(statementsJson)
        assertEquals(1, statements.size)
        assertEquals("UK Parliament Written Statements", statements[0].sweepSource)
        assertTrue(statements[0].title.contains("HLWS518"))
        assertEquals("https://questions-statements.parliament.uk/written-statements/detail/2025-03-10/HLWS518", statements[0].url)

        val gazetteXml = """
            <?xml version="1.0" encoding="utf-8"?>
            <feed xmlns="http://www.w3.org/2005/Atom">
              <entry>
                <title>Winding-Up Order: Acme Trading Ltd</title>
                <link href="https://www.thegazette.co.uk/notice/4567890" rel="alternate"/>
                <published>2025-02-01T09:00:00Z</published>
                <summary>Notice of appointment of liquidator.</summary>
              </entry>
            </feed>
        """.trimIndent()
        val gazette = client.parseGazetteFeed(gazetteXml)
        assertEquals(1, gazette.size)
        assertEquals("The Gazette Official Notices", gazette[0].sweepSource)
        assertEquals("https://www.thegazette.co.uk/notice/4567890", gazette[0].url)
    }

    @Test
    fun `buildLegislationPointInTimeUrls formats historical legislation gov uk snapshot paths`() {
        val client = FederatedAtomSearchClient()
        val pair = client.buildLegislationPointInTimeUrls(
            baseUrl = "https://www.legislation.gov.uk/ukpga/2015/15/contents",
            date = "2020-01-31"
        )
        assertEquals("https://www.legislation.gov.uk/ukpga/2015/15/2020-01-31", pair?.first)
        assertEquals("https://www.legislation.gov.uk/ukpga/2015/15/2020-01-31/data.xml", pair?.second)
        assertEquals(null, client.buildLegislationPointInTimeUrls("https://www.legislation.gov.uk/ukpga/2015/15", "bad-date"))
    }

    @Test
    fun `citator treatment classifier detects adverse, distinguished, and applied signals`() {
        val client = FederatedAtomSearchClient()
        assertEquals(3, client.classifyCitationContext("The court overruled [2015] UKSC 10 on this point.").second)
        assertEquals(2, client.classifyCitationContext("Distinguished on its narrow contractual facts.").second)
        assertEquals(1, client.classifyCitationContext("The Court of Appeal applied and followed the ratio.").second)

        val status = client.resolveOverallCitatorStatus(
            listOf(
                com.example.model.CitatorCitingAuthority(
                    title = "Later Case [2024] UKSC 2",
                    url = "https://caselaw.nationalarchives.gov.uk/uksc/2024/2",
                    sourceLabel = "TNA",
                    publishedDate = "2024-01-01",
                    treatmentTag = "Adverse / Overruled Signal",
                    contextSnippet = "The Supreme Court overruled [2015] UKSC 10."
                )
            )
        )
        assertEquals(com.example.model.CitatorSignalStatus.ADVERSE_SIGNAL_CAUTION, status)
    }

    @Test
    fun `localCorpus findReverseCitations locates citing rulings and excludes self`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = LocalCaseLawRepository.getInstance(context)
        repo.clearCorpus(null)

        repo.upsertRecords(
            records = listOf(
                com.example.model.LocalCaseLawRecord(
                    docKey = "",
                    corpusName = "Citator Test",
                    title = "Target Co v Claim [2018] EWCA Civ 10",
                    citation = "[2018] EWCA Civ 10",
                    court = "Court of Appeal",
                    decisionYear = 2018,
                    fullTextExcerpt = "Original ruling in [2018] EWCA Civ 10.",
                    citedCases = ""
                ),
                com.example.model.LocalCaseLawRecord(
                    docKey = "",
                    corpusName = "Citator Test",
                    title = "Supreme Review v Respondent [2023] UKSC 22",
                    citation = "[2023] UKSC 22",
                    court = "UK Supreme Court",
                    decisionYear = 2023,
                    fullTextExcerpt = "In this appeal we applied [2018] EWCA Civ 10 when construing notice terms.",
                    citedCases = "[2018] EWCA Civ 10"
                )
            ),
            isUserCorpus = true
        )

        val citing = repo.findReverseCitations("[2018] EWCA Civ 10", maxResults = 4)
        assertEquals(1, citing.size)
        assertTrue(citing[0].title.contains("Supreme Review"))
        assertTrue(citing[0].summary.contains("applied [2018] EWCA Civ 10", ignoreCase = true))
        repo.clearCorpus(null)
    }

    @Test
    fun `cache key and serializer preserve pointInTimeDate and ukOfficialDatabases`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = com.example.data.LegalResearchDatabase.getInstance(context)
        val cacheRepo = com.example.data.ResearchCacheRepository(db.researchCacheDao())

        val cfgA = WorkspaceConfig(
            sourceToggles = SourceToggles(ukOfficialDatabases = true),
            pointInTimeDate = "2020-01-31"
        )
        val cfgB = WorkspaceConfig(
            sourceToggles = SourceToggles(ukOfficialDatabases = false),
            pointInTimeDate = ""
        )
        assertFalse(cacheRepo.buildCacheKey("statutory cap", cfgA) == cacheRepo.buildCacheKey("statutory cap", cfgB))

        val original = LegalResearchResult(
            query = "Statutory cap test",
            config = cfgA,
            framing = IssueFraming(emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), emptyList()),
            executiveSummary = "Summary",
            analysisFrameworkLabel = "CLEO",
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
            modelUsed = "Gemini"
        )
        val restored = ResearchResultSerializer.fromJson(ResearchResultSerializer.toJson(original), cachedAtMillis = 42L)
        assertEquals("2020-01-31", restored.config.pointInTimeDate)
        assertTrue(restored.config.sourceToggles.ukOfficialDatabases)
    }

    @Test
    fun `extractLocalSearchHints maps real-life plain English scenarios to E&W doctrines and statutes`() {
        val client = FederatedAtomSearchClient()

        val housingHints = client.extractLocalSearchHints(
            "My landlord kept my deposit without protecting it and changed the locks while I was at work."
        )
        assertTrue(housingHints.legalDoctrinesAndIssues.any { it.contains("tenancy", ignoreCase = true) })
        assertTrue(housingHints.statuteTitleKeywords.contains("Housing"))
        assertTrue(housingHints.statuteTitleKeywords.contains("Protection from Eviction"))
        assertTrue(housingHints.statutorySearchQueries.any { it.contains("Housing Act 2004", ignoreCase = true) })
        assertTrue(housingHints.commonLawSearchQueries.any { it.contains("Street v Mountford", ignoreCase = true) })

        val employmentHints = client.extractLocalSearchHints(
            "I was sacked two weeks after reporting a serious health and safety breach to my manager."
        )
        assertTrue(employmentHints.legalDoctrinesAndIssues.any { it.contains("dismissal", ignoreCase = true) })
        assertTrue(employmentHints.statuteTitleKeywords.contains("Employment Rights"))
        assertTrue(employmentHints.limitationAlerts.any { it.contains("3 months", ignoreCase = true) })

        val offerSilenceHints = client.extractLocalSearchHints(
            "A collector wrote to a local shop offering £500 for a vintage watch and added 'If I hear nothing by Friday, I will assume the watch is mine.' The shop never replied and sold it elsewhere. Separately, a publisher posted an unsolicited £80 legal textbook to the collector with an invoice demanding payment unless returned within 14 days."
        )
        assertEquals(
            listOf("Contract formation, acceptance by silence & inertia selling"),
            offerSilenceHints.legalDoctrinesAndIssues
        )

        val repo = LegalResearchRepository()
        val offlineMsg = repo.formatActionableAiFailureMessage(
            failoverFailures = listOf(
                "Google AI Studio: Unable to resolve host \"generativelanguage.googleapis.com\": No address associated with hostname",
                "OpenRouter Free: Unable to resolve host \"openrouter.ai\": No address associated with hostname"
            ),
            zeroTokenHitCount = 6
        )
        assertTrue(offlineMsg.contains("Offline or DNS Error", ignoreCase = true))
        assertFalse(offlineMsg.contains("reached limits or failed", ignoreCase = true))

        val dohAddresses = com.example.ai.ResilientDns.parseDohJsonAnswers(
            hostname = "openrouter.ai",
            jsonBody = """{"Status":0,"Answer":[{"name":"openrouter.ai","type":5,"data":"cname.target."},{"name":"cname.target","type":1,"data":"104.18.2.115"}]}"""
        )
        assertEquals(1, dohAddresses.size)
        assertEquals("openrouter.ai", dohAddresses.first().hostName)
        assertEquals("104.18.2.115", dohAddresses.first().hostAddress)
    }

    @Test
    fun `buildIssueSpotterPrompt and cache serialization support twoStepIssueSpotter`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = com.example.data.LegalResearchDatabase.getInstance(context)
        val cacheRepo = com.example.data.ResearchCacheRepository(db.researchCacheDao())

        val cfgOneStep = WorkspaceConfig(twoStepIssueSpotter = false)
        val cfgTwoStep = WorkspaceConfig(twoStepIssueSpotter = true)
        assertFalse(cacheRepo.buildCacheKey("landlord deposit", cfgOneStep) == cacheRepo.buildCacheKey("landlord deposit", cfgTwoStep))

        val prompt = LegalSystemInstructions.buildIssueSpotterPrompt(
            query = "My landlord changed the locks after I reported damp.",
            config = cfgTwoStep
        )
        assertTrue(prompt.contains("statutorySearchQueries"))
        assertTrue(prompt.contains("commonLawSearchQueries"))

        val original = LegalResearchResult(
            query = "Locks changed",
            config = cfgTwoStep,
            framing = IssueFraming(emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), emptyList()),
            executiveSummary = "Summary",
            analysisFrameworkLabel = "CLEO",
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
            modelUsed = "Gemini"
        )
        val restored = ResearchResultSerializer.fromJson(ResearchResultSerializer.toJson(original), cachedAtMillis = 99L)
        assertTrue(restored.config.twoStepIssueSpotter)
    }
}


