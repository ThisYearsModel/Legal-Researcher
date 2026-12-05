package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material.icons.outlined.FactCheck
import androidx.compose.material.icons.outlined.Gavel
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.CaseAuthority
import com.example.model.CitatorSignalStatus
import com.example.model.CitatorVerificationResult
import com.example.model.LegalResearchResult
import com.example.ui.CitatorUiState
import com.example.ui.theme.CautionCitatorBg
import com.example.ui.theme.CautionCitatorBorder
import com.example.ui.theme.CautionCitatorFg
import com.example.ui.theme.ContextDependentBg
import com.example.ui.theme.ContextDependentBorder
import com.example.ui.theme.ContextDependentFg
import com.example.ui.theme.LimitationAlertBg
import com.example.ui.theme.LimitationAlertBorder
import com.example.ui.theme.LimitationAlertFg
import com.example.ui.theme.StrongAuthorityBg
import com.example.ui.theme.StrongAuthorityBorder
import com.example.ui.theme.StrongAuthorityFg

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StructuredAnalysisTab(
    result: LegalResearchResult,
    onRefreshLive: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Framework Header, Federated Sweep Counts, Cache Badge & Executive Summary
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 1.dp,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            shape = MaterialTheme.shapes.large
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = MaterialTheme.shapes.extraSmall
                    ) {
                        Text(
                            text = "${result.config.researchMode.displayName} · ${result.analysisFrameworkLabel}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = MaterialTheme.shapes.extraSmall
                    ) {
                        val localPrefix = if (result.localCorpusHitsCount > 0) {
                            "Local Corpus: ${result.localCorpusHitsCount} · "
                        } else {
                            ""
                        }
                        Text(
                            text = "${result.modelUsed} · ${localPrefix}TNA: ${result.tnaFeedHitsCount} · Leg.gov.uk: ${result.legislationFeedHitsCount}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                    if (result.servedFromCache) {
                        Surface(
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            shape = MaterialTheme.shapes.extraSmall
                        ) {
                            Text(
                                text = "Offline Cache · 0 API Tokens",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Executive Legal Synthesis",
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    if (result.servedFromCache) {
                        TextButton(onClick = onRefreshLive) {
                            Text("Refresh Live")
                        }
                    }
                }

                Text(
                    text = formatOscolaAnnotatedString(result.executiveSummary),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }

        // Mode-Specific Structured Analysis Sections
        result.analysisSections.forEach { section ->
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 1.dp,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                shape = MaterialTheme.shapes.large
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = section.heading,
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Text(
                        text = formatOscolaAnnotatedString(section.body),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }

        // Procedural / Limitation / Essay Notes
        if (result.proceduralAndLimitationNotes.isNotBlank()) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = LimitationAlertBg,
                border = BorderStroke(1.dp, LimitationAlertBorder),
                shape = MaterialTheme.shapes.medium
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.FactCheck,
                            contentDescription = null,
                            tint = LimitationAlertFg,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Procedural, Limitation & Critical Notes",
                            style = MaterialTheme.typography.titleSmall,
                            color = LimitationAlertFg
                        )
                    }
                    Text(
                        text = formatOscolaAnnotatedString(result.proceduralAndLimitationNotes),
                        style = MaterialTheme.typography.bodyMedium,
                        color = LimitationAlertFg
                    )
                }
            }
        }

        // Google Search Grounding Transparency Card
        if (result.groundingSources.isNotEmpty() || result.webSearchQueriesExecuted.isNotEmpty()) {
            var expanded by rememberSaveable { mutableStateOf(false) }
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.surfaceVariant,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                shape = MaterialTheme.shapes.medium
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clickable { expanded = !expanded },
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Public,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Google Search Grounding (${result.groundingSources.size} verified web links)",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Icon(
                            imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }

                    AnimatedVisibility(visible = expanded) {
                        Column(
                            modifier = Modifier.padding(top = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (result.webSearchQueriesExecuted.isNotEmpty()) {
                                Text(
                                    text = "QUERIES EXECUTED",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    result.webSearchQueriesExecuted.forEach { q ->
                                        Surface(
                                            color = MaterialTheme.colorScheme.surface,
                                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                            shape = MaterialTheme.shapes.extraSmall
                                        ) {
                                            Text(
                                                text = q,
                                                style = MaterialTheme.typography.bodySmall,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                            )
                                        }
                                    }
                                }
                            }

                            if (result.groundingSources.isNotEmpty()) {
                                Text(
                                    text = "GROUNDING SOURCES",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                result.groundingSources.forEach { src ->
                                    Surface(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 48.dp)
                                            .clickable { openVerifiedUrl(context, src.url) },
                                        color = MaterialTheme.colorScheme.surface,
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                        shape = MaterialTheme.shapes.small
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(
                                                text = src.title,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.primary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )
                                            Icon(
                                                imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                                                contentDescription = stringResource(R.string.cd_open_external_link),
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun HierarchicalAuthoritiesTab(
    result: LegalResearchResult,
    onCopyOscola: (String) -> Unit,
    onEnableBailii: () -> Unit,
    citatorStates: Map<String, CitatorUiState> = emptyMap(),
    citatorKeyFor: (CaseAuthority) -> String = { "${it.caseName}|${it.oscolaCitation}" },
    onCheckGoodLaw: (CaseAuthority) -> Unit = {},
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (!result.config.sourceToggles.bailiiAndTna) {
            SourceDisabledCard(
                title = "BAILII & TNA Case Law is Disabled",
                description = "Enable the BAILII & TNA Case Law source toggle in Workspace Controls to retrieve and rank binding precedent.",
                buttonLabel = "Enable Case Law",
                onEnable = onEnableBailii
            )
            return
        }

        if (result.cases.isEmpty()) {
            EmptyAuthoritiesCard(
                icon = Icons.Outlined.Gavel,
                title = "No Case Authorities Returned",
                subtitle = "Try broadening your Jurisdiction Scope Filter or refining your factual scenario."
            )
            return
        }

        result.cases.forEachIndexed { index, caseItem ->
            CaseAuthorityCard(
                rank = index + 1,
                caseItem = caseItem,
                citatorState = citatorStates[citatorKeyFor(caseItem)],
                onCopyOscola = onCopyOscola,
                onCheckGoodLaw = { onCheckGoodLaw(caseItem) }
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CaseAuthorityCard(
    rank: Int,
    caseItem: CaseAuthority,
    citatorState: CitatorUiState?,
    onCopyOscola: (String) -> Unit,
    onCheckGoodLaw: () -> Unit
) {
    val context = LocalContext.current
    var showFacts by rememberSaveable { mutableStateOf(false) }
    var showRatio by rememberSaveable { mutableStateOf(true) }
    var showObiter by rememberSaveable { mutableStateOf(false) }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("case_card_$rank"),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shape = MaterialTheme.shapes.large
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Tier + Currency Badges
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                CourtTierBadge(tier = caseItem.tier, tierLabel = caseItem.tierLabel)
                AuthorityCurrencyBadge(status = caseItem.authorityStatus)
            }

            // Strict OSCOLA Citation Headline
            Text(
                text = formatOscolaAnnotatedString(caseItem.oscolaCitation),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.primary
            )

            // Action Buttons: Copy OSCOLA + Check Good Law + Clickable BAILII/TNA Link
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = { onCopyOscola(stripOscolaMarkdown(caseItem.oscolaCitation)) },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("copy_oscola_case_$rank")
                ) {
                    Icon(
                        imageVector = Icons.Default.ContentCopy,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.action_copy_oscola))
                }

                FilledTonalButton(
                    onClick = onCheckGoodLaw,
                    enabled = citatorState !is CitatorUiState.Loading,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("check_good_law_button_$rank")
                ) {
                    Icon(
                        imageVector = Icons.Default.Verified,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        when (citatorState) {
                            is CitatorUiState.Loading -> "Checking…"
                            is CitatorUiState.Loaded -> "Re-check Law"
                            else -> "Check Good Law"
                        }
                    )
                }

                if (caseItem.url.startsWith("http", ignoreCase = true)) {
                    Button(
                        onClick = { openVerifiedUrl(context, caseItem.url) },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("open_case_url_$rank")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("BAILII / TNA")
                    }
                }
            }

            AnimatedVisibility(visible = citatorState != null) {
                citatorState?.let { state ->
                    CaseCitatorPanel(
                        state = state,
                        onOpenUrl = { url -> openVerifiedUrl(context, url) }
                    )
                }
            }

            // Currency & Subsequent Treatment Audit
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = MaterialTheme.shapes.small
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "Currency & Subsequent Treatment",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = caseItem.currencyExplanation,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (caseItem.subsequentTreatment.isNotBlank()) {
                        Text(
                            text = "Judicial treatment: ${caseItem.subsequentTreatment}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }

            // Collapsible Subsections: Material Facts, Ratio Decidendi, Notable Obiter Dicta
            CollapsibleLegalSubsection(
                title = "Material Facts",
                body = caseItem.materialFacts,
                expanded = showFacts,
                onToggle = { showFacts = !showFacts }
            )
            CollapsibleLegalSubsection(
                title = "Ratio Decidendi (Binding Principle)",
                body = caseItem.ratioDecidendi,
                expanded = showRatio,
                onToggle = { showRatio = !showRatio }
            )
            CollapsibleLegalSubsection(
                title = "Notable Obiter Dicta",
                body = caseItem.notableObiter,
                expanded = showObiter,
                onToggle = { showObiter = !showObiter }
            )
        }
    }
}

@Composable
private fun CollapsibleLegalSubsection(
    title: String,
    body: String,
    expanded: Boolean,
    onToggle: () -> Unit
) {
    if (body.isBlank()) return
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.background,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        shape = MaterialTheme.shapes.small
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable(onClick = onToggle)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary
                )
                Icon(
                    imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = if (expanded) "Collapse $title" else "Expand $title",
                    tint = MaterialTheme.colorScheme.primary
                )
            }
            AnimatedVisibility(visible = expanded) {
                Column(
                    modifier = Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp)
                ) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = formatOscolaAnnotatedString(body),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
    }
}

@Composable
fun SourceDisabledCard(
    title: String,
    description: String,
    buttonLabel: String,
    onEnable: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        shape = MaterialTheme.shapes.medium
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            TextButton(
                onClick = onEnable,
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text(buttonLabel)
            }
        }
    }
}

@Composable
fun EmptyAuthoritiesCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        shape = MaterialTheme.shapes.medium
    ) {
        Column(
            modifier = Modifier.padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.size(32.dp)
            )
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CaseCitatorPanel(
    state: CitatorUiState,
    onOpenUrl: (String) -> Unit
) {
    when (state) {
        is CitatorUiState.Loading -> {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                shape = MaterialTheme.shapes.small
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "Checking Local Vault & TNA Reverse Citations (0 AI tokens)…",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
            }
        }

        is CitatorUiState.Error -> {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = CautionCitatorBg,
                border = BorderStroke(1.dp, CautionCitatorBorder),
                shape = MaterialTheme.shapes.small
            ) {
                Text(
                    text = state.message,
                    style = MaterialTheme.typography.bodySmall,
                    color = CautionCitatorFg,
                    modifier = Modifier.padding(12.dp)
                )
            }
        }

        is CitatorUiState.Loaded -> {
            val res: CitatorVerificationResult = state.result
            val (bg, fg, border) = when (res.status) {
                CitatorSignalStatus.APPLIED_OR_FOLLOWED,
                CitatorSignalStatus.NO_ADVERSE_FOUND ->
                    Triple(StrongAuthorityBg, StrongAuthorityFg, StrongAuthorityBorder)
                CitatorSignalStatus.DISTINGUISHED_OR_QUALIFIED,
                CitatorSignalStatus.CITED_NEUTRAL ->
                    Triple(ContextDependentBg, ContextDependentFg, ContextDependentBorder)
                CitatorSignalStatus.ADVERSE_SIGNAL_CAUTION ->
                    Triple(CautionCitatorBg, CautionCitatorFg, CautionCitatorBorder)
            }
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = bg.copy(alpha = 0.85f),
                border = BorderStroke(1.dp, border),
                shape = MaterialTheme.shapes.small
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Surface(
                            color = fg,
                            shape = MaterialTheme.shapes.extraSmall
                        ) {
                            Text(
                                text = res.status.label,
                                style = MaterialTheme.typography.labelSmall,
                                color = bg,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                            )
                        }
                        if (res.checkedOfflineFirst) {
                            Surface(
                                color = MaterialTheme.colorScheme.surface,
                                shape = MaterialTheme.shapes.extraSmall
                            ) {
                                Text(
                                    text = "Vault + TNA Verified (0 Tokens)",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                )
                            }
                        }
                    }

                    Text(
                        text = res.summary,
                        style = MaterialTheme.typography.bodySmall,
                        color = fg,
                        fontWeight = FontWeight.Medium
                    )

                    res.citingCases.take(4).forEach { citing ->
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .then(
                                    if (citing.url.startsWith("http", ignoreCase = true)) {
                                        Modifier.clickable { onOpenUrl(citing.url) }
                                    } else {
                                        Modifier
                                    }
                                ),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, border.copy(alpha = 0.7f)),
                            shape = MaterialTheme.shapes.extraSmall
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "${citing.treatmentTag} · ${citing.sourceLabel}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = fg,
                                        fontWeight = FontWeight.Bold
                                    )
                                    if (citing.publishedDate.isNotBlank()) {
                                        Text(
                                            text = citing.publishedDate.take(10),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                Text(
                                    text = citing.title,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.SemiBold
                                )
                                if (citing.contextSnippet.isNotBlank()) {
                                    Text(
                                        text = citing.contextSnippet,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 3,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
