package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.FederatedAtomSearchClient
import com.example.data.ResearchResultSerializer
import com.example.model.AnalysisSection
import com.example.model.CommentarySource
import com.example.model.GroundingSource
import com.example.model.IssueFraming
import com.example.model.JurisdictionScope
import com.example.model.LegalResearchResult
import com.example.model.ResearchMode
import com.example.model.SourceToggles
import com.example.model.StatuteAuthority
import com.example.model.WorkspaceConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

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
}
