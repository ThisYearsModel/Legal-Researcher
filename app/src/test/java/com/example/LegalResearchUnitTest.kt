package com.example

import com.example.ai.LegalResearchRepository
import com.example.model.AuthorityCurrencyStatus
import com.example.model.CaseAuthority
import org.junit.Assert.assertEquals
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
}
