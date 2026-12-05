package com.example.ui.components

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.Balance
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Gavel
import androidx.compose.material.icons.filled.HistoryEdu
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.TravelExplore
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.LibraryBooks
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material3.AssistChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.AuthorityCurrencyStatus
import com.example.model.JurisdictionScope
import com.example.model.ResearchMode
import com.example.model.WorkspaceConfig
import com.example.ui.theme.CautionCitatorBg
import com.example.ui.theme.CautionCitatorBorder
import com.example.ui.theme.CautionCitatorFg
import com.example.ui.theme.ContextDependentBg
import com.example.ui.theme.ContextDependentBorder
import com.example.ui.theme.ContextDependentFg
import com.example.ui.theme.DisclaimerBannerBg
import com.example.ui.theme.DisclaimerBannerBorder
import com.example.ui.theme.DisclaimerBannerFg
import com.example.ui.theme.StrongAuthorityBg
import com.example.ui.theme.StrongAuthorityBorder
import com.example.ui.theme.StrongAuthorityFg
import com.example.ui.theme.Tier1BadgeBg
import com.example.ui.theme.Tier2BadgeBg
import com.example.ui.theme.Tier3BadgeBg
import com.example.ui.theme.Tier4BadgeBg
import com.example.ui.theme.Tier5BadgeBg

fun formatOscolaAnnotatedString(raw: String): AnnotatedString {
    if (raw.isEmpty()) return AnnotatedString("")
    return buildAnnotatedString {
        var i = 0
        while (i < raw.length) {
            if (i + 1 < raw.length && raw[i] == '*' && raw[i + 1] == '*') {
                val closeIdx = raw.indexOf("**", startIndex = i + 2)
                if (closeIdx != -1) {
                    pushStyle(SpanStyle(fontWeight = FontWeight.Bold))
                    append(raw.substring(i + 2, closeIdx))
                    pop()
                    i = closeIdx + 2
                    continue
                }
            }
            if (raw[i] == '*') {
                val closeIdx = raw.indexOf('*', startIndex = i + 1)
                if (closeIdx != -1 && closeIdx > i + 1) {
                    pushStyle(SpanStyle(fontStyle = FontStyle.Italic))
                    append(raw.substring(i + 1, closeIdx))
                    pop()
                    i = closeIdx + 1
                    continue
                }
            }
            append(raw[i])
            i++
        }
    }
}

fun stripOscolaMarkdown(raw: String): String =
    raw.replace("**", "").replace("*", "")

fun openVerifiedUrl(context: Context, rawUrl: String) {
    val trimmed = rawUrl.trim()
    if (!trimmed.startsWith("https://", ignoreCase = true) &&
        !trimmed.startsWith("http://", ignoreCase = true)
    ) {
        Toast.makeText(context, "No valid web URL available for this source.", Toast.LENGTH_SHORT).show()
        return
    }
    try {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(trimmed))
        context.startActivity(intent)
    } catch (e: Exception) {
        Toast.makeText(context, "Unable to open browser for URL.", Toast.LENGTH_SHORT).show()
    }
}

@Composable
fun DisclaimerBanner(modifier: Modifier = Modifier) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clickable { expanded = !expanded },
        color = DisclaimerBannerBg.copy(alpha = 0.85f),
        border = BorderStroke(0.5.dp, DisclaimerBannerBorder)
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Info,
                    contentDescription = null,
                    tint = DisclaimerBannerFg,
                    modifier = Modifier.size(15.dp)
                )
                Text(
                    text = if (expanded) {
                        "Verification Notice"
                    } else {
                        "AI research aid — always verify official law reports & citators"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = DisclaimerBannerFg,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Icon(
                    imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = if (expanded) "Collapse legal disclaimer" else "Expand legal disclaimer",
                    tint = DisclaimerBannerFg,
                    modifier = Modifier.size(18.dp)
                )
            }
            AnimatedVisibility(visible = expanded) {
                Text(
                    text = stringResource(R.string.disclaimer_banner_text),
                    style = MaterialTheme.typography.bodySmall,
                    color = DisclaimerBannerFg,
                    modifier = Modifier.padding(top = 4.dp, bottom = 2.dp)
                )
            }
        }
    }
}

@Composable
fun CourtTierBadge(
    tier: Int,
    tierLabel: String,
    modifier: Modifier = Modifier
) {
    val bgColor = when (tier) {
        1 -> Tier1BadgeBg
        2 -> Tier2BadgeBg
        3 -> Tier3BadgeBg
        4 -> Tier4BadgeBg
        else -> Tier5BadgeBg
    }
    Surface(
        modifier = modifier,
        color = bgColor,
        shape = MaterialTheme.shapes.extraSmall
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = if (tier <= 2) Icons.Default.Gavel else Icons.Default.Balance,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(13.dp)
            )
            Text(
                text = tierLabel,
                style = MaterialTheme.typography.labelSmall,
                color = Color.White,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
fun AuthorityCurrencyBadge(
    status: AuthorityCurrencyStatus,
    modifier: Modifier = Modifier
) {
    val (bg, fg, border, icon) = when (status) {
        AuthorityCurrencyStatus.STRONG_AUTHORITY -> Quad(
            StrongAuthorityBg,
            StrongAuthorityFg,
            StrongAuthorityBorder,
            Icons.Default.CheckCircle
        )
        AuthorityCurrencyStatus.CONTEXT_DEPENDENT -> Quad(
            ContextDependentBg,
            ContextDependentFg,
            ContextDependentBorder,
            Icons.Default.Info
        )
        AuthorityCurrencyStatus.CAUTION_VERIFY -> Quad(
            CautionCitatorBg,
            CautionCitatorFg,
            CautionCitatorBorder,
            Icons.Default.Warning
        )
    }
    Surface(
        modifier = modifier,
        color = bg,
        border = BorderStroke(1.dp, border),
        shape = MaterialTheme.shapes.extraSmall
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = fg,
                modifier = Modifier.size(13.dp)
            )
            Text(
                text = "[${status.badgeText}]",
                style = MaterialTheme.typography.labelSmall,
                color = fg,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WorkspaceControlsContent(
    config: WorkspaceConfig,
    onSelectMode: (ResearchMode) -> Unit,
    onSelectJurisdiction: (JurisdictionScope) -> Unit,
    onToggleBailii: (Boolean) -> Unit,
    onToggleLegislation: (Boolean) -> Unit,
    onToggleCommentary: (Boolean) -> Unit,
    onToggleUkOfficial: (Boolean) -> Unit = {},
    onSetPointInTimeDate: (String) -> Unit = {},
    onToggleDeepAnalysisPro: (Boolean) -> Unit,
    onToggleTwoStepIssueSpotter: (Boolean) -> Unit = {},
    onOpenSkillsDialog: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Default.VerifiedUser,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
            Text(
                text = "Workspace Controls",
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.primary
            )
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        // Practice Playbook / Claude SKILL.md Plugin
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "PRACTICE PLAYBOOK / CLAUDE PLUGIN",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.secondary
            )
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                shape = MaterialTheme.shapes.small
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Extension,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = if (config.activeSkillName.isNotBlank()) {
                                "Skill: ${config.activeSkillName}"
                            } else {
                                config.playbook.displayName
                            },
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Text(
                        text = if (config.activeSkillName.isNotBlank()) {
                            "Custom Claude SKILL.md plugin active"
                        } else {
                            config.playbook.subtitle
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedButton(
                        onClick = onOpenSkillsDialog,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("open_playbooks_plugins_button")
                    ) {
                        Text("Playbooks & GitHub Plugins")
                    }
                }
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        // Smart Model Routing (Flash default vs Deep Analysis Pro)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "SMART MODEL ROUTING",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.secondary
            )
            SourceToggleRow(
                title = "Deep Analysis (Pro)",
                subtitle = if (config.deepAnalysisPro) {
                    "Pro reasoning model enabled for complex multi-issue problems"
                } else {
                    "Fast Flash model active (free / ultra-low cost default)"
                },
                icon = Icons.Default.Psychology,
                checked = config.deepAnalysisPro,
                onCheckedChange = onToggleDeepAnalysisPro,
                tag = "toggle_deep_analysis_pro"
            )
            SourceToggleRow(
                title = "2-Step AI Issue Spotter",
                subtitle = if (config.twoStepIssueSpotter) {
                    "Pre-translates everyday facts into legal doctrines & queries before database sweeps (+1 fast Flash call)"
                } else {
                    "1-call quota saver + 0-token legal synonym mapping active"
                },
                icon = Icons.Default.TravelExplore,
                checked = config.twoStepIssueSpotter,
                onCheckedChange = onToggleTwoStepIssueSpotter,
                tag = "toggle_two_step_issue_spotter"
            )
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        // 1. Research Mode Switcher
        Column(
            modifier = Modifier.selectableGroup(),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = "RESEARCH MODE",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.secondary
            )
            ResearchMode.entries.forEach { mode ->
                val selected = config.researchMode == mode
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("mode_option_${mode.name.lowercase()}")
                        .selectable(
                            selected = selected,
                            onClick = { onSelectMode(mode) },
                            role = Role.RadioButton
                        ),
                    color = if (selected) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surface
                    },
                    border = BorderStroke(
                        1.dp,
                        if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                    ),
                    shape = MaterialTheme.shapes.small
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        RadioButton(
                            selected = selected,
                            onClick = null
                        )
                        Column {
                            Text(
                                text = mode.displayName,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = mode.subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        // 2. Jurisdiction Scope Filter
        Column(
            modifier = Modifier.selectableGroup(),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = "JURISDICTION SCOPE FILTER",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.secondary
            )
            JurisdictionScope.entries.forEach { scope ->
                val selected = config.jurisdictionScope == scope
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("jurisdiction_option_${scope.name.lowercase()}")
                        .selectable(
                            selected = selected,
                            onClick = { onSelectJurisdiction(scope) },
                            role = Role.RadioButton
                        ),
                    color = if (selected) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surface
                    },
                    border = BorderStroke(
                        1.dp,
                        if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                    ),
                    shape = MaterialTheme.shapes.small
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        RadioButton(
                            selected = selected,
                            onClick = null
                        )
                        Text(
                            text = scope.displayName,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        // 3. Source Toggles
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "SOURCE TOGGLES",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.secondary
            )
            SourceToggleRow(
                title = "BAILII & TNA Case Law",
                subtitle = "TNA Atom (2001–present) + BAILII pre-2001 & modern",
                icon = Icons.Outlined.LibraryBooks,
                checked = config.sourceToggles.bailiiAndTna,
                onCheckedChange = onToggleBailii,
                tag = "toggle_bailii_tna"
            )
            SourceToggleRow(
                title = "Legislation.gov.uk Statutes",
                subtitle = "UK Acts, Senedd Acts (asc/anaw) & SIs",
                icon = Icons.Outlined.Description,
                checked = config.sourceToggles.legislationGovUk,
                onCheckedChange = onToggleLegislation,
                tag = "toggle_legislation"
            )
            SourceToggleRow(
                title = "Open-Access Commentary",
                subtitle = "Chambers briefings, UKSC Blog & Law Com reports",
                icon = Icons.Outlined.MenuBook,
                checked = config.sourceToggles.openAccessCommentary,
                onCheckedChange = onToggleCommentary,
                tag = "toggle_commentary"
            )
            SourceToggleRow(
                title = "UK Official Databases",
                subtitle = "HMRC Manuals, Hansard (Debates & Written Statements) & The Gazette",
                icon = Icons.Default.AccountBalance,
                checked = config.sourceToggles.ukOfficialDatabases,
                onCheckedChange = onToggleUkOfficial,
                tag = "toggle_uk_official_databases"
            )
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        // 4. Point-in-Time Historical Legislation Date (legislation.gov.uk/{YYYY-MM-DD}/data.xml)
        var dateDraft by rememberSaveable(config.pointInTimeDate) { mutableStateOf(config.pointInTimeDate) }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.HistoryEdu,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = "POINT-IN-TIME STATUTES (HISTORICAL)",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.secondary
                )
            }
            Text(
                text = "Optionally fetch statute wording as in force on a specific date via legislation.gov.uk CLML XML (0 AI tokens).",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            OutlinedTextField(
                value = dateDraft,
                onValueChange = { dateDraft = it.take(10) },
                label = { Text("Date (YYYY-MM-DD) or blank for current") },
                placeholder = { Text("e.g. 2020-01-31") },
                singleLine = true,
                trailingIcon = {
                    if (dateDraft.isNotBlank() || config.pointInTimeDate.isNotBlank()) {
                        TextButton(onClick = {
                            dateDraft = ""
                            onSetPointInTimeDate("")
                        }) {
                            Text("Clear")
                        }
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("point_in_time_date_input")
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                AssistChip(
                    onClick = {
                        dateDraft = ""
                        onSetPointInTimeDate("")
                    },
                    label = { Text("Current") }
                )
                AssistChip(
                    onClick = {
                        dateDraft = "2020-01-31"
                        onSetPointInTimeDate("2020-01-31")
                    },
                    label = { Text("2020-01-31 (Brexit)") }
                )
                AssistChip(
                    onClick = {
                        dateDraft = "2015-10-01"
                        onSetPointInTimeDate("2015-10-01")
                    },
                    label = { Text("2015-10-01 (CRA)") }
                )
                if (dateDraft.trim().matches(Regex("^\\d{4}-\\d{2}-\\d{2}$")) &&
                    dateDraft.trim() != config.pointInTimeDate
                ) {
                    OutlinedButton(
                        onClick = { onSetPointInTimeDate(dateDraft.trim()) },
                        modifier = Modifier.heightIn(min = 40.dp)
                    ) {
                        Text("Apply Date")
                    }
                }
            }
        }
    }
}

@Composable
private fun SourceToggleRow(
    title: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    tag: String
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        shape = MaterialTheme.shapes.small
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
                Column {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                modifier = Modifier.testTag(tag)
            )
        }
    }
}
