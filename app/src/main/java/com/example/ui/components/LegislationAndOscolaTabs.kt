package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.LegalResearchResult
import com.example.ui.theme.BrassContainer
import com.example.ui.theme.StrongAuthorityBg
import com.example.ui.theme.StrongAuthorityBorder
import com.example.ui.theme.StrongAuthorityFg

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ApplicableLegislationTab(
    result: LegalResearchResult,
    onCopyOscola: (String) -> Unit,
    onEnableLegislation: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (!result.config.sourceToggles.legislationGovUk) {
            SourceDisabledCard(
                title = "Legislation.gov.uk Statutes is Disabled",
                description = "Enable Legislation.gov.uk Statutes in Workspace Controls to inspect UK Acts, Senedd Acts (asc/anaw), and Statutory Instruments.",
                buttonLabel = "Enable Statutes",
                onEnable = onEnableLegislation
            )
            return
        }

        if (result.statutes.isEmpty()) {
            EmptyAuthoritiesCard(
                icon = Icons.Outlined.Description,
                title = "No Statutory Provisions Returned",
                subtitle = "This issue may turn primarily on common law precedent, or try refining your query."
            )
            return
        }

        result.statutes.forEachIndexed { idx, statute ->
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("statute_card_${idx + 1}"),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                shape = MaterialTheme.shapes.medium
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            shape = MaterialTheme.shapes.extraSmall
                        ) {
                            Text(
                                text = statute.legislationType,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                        Surface(
                            color = StrongAuthorityBg,
                            border = BorderStroke(1.dp, StrongAuthorityBorder),
                            shape = MaterialTheme.shapes.extraSmall
                        ) {
                            Text(
                                text = statute.inForceStatus,
                                style = MaterialTheme.typography.labelSmall,
                                color = StrongAuthorityFg,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }

                    Text(
                        text = statute.oscolaCitation,
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.primary
                    )

                    if (statute.relevantProvisions.isNotBlank()) {
                        Text(
                            text = formatOscolaAnnotatedString(statute.relevantProvisions),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { onCopyOscola(stripOscolaMarkdown(statute.oscolaCitation)) },
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.ContentCopy,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.size(6.dp))
                            Text(stringResource(R.string.action_copy_oscola))
                        }

                        if (statute.url.startsWith("http", ignoreCase = true)) {
                            Button(
                                onClick = { openVerifiedUrl(context, statute.url) },
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.size(6.dp))
                                Text("legislation.gov.uk")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun CommentaryTab(
    result: LegalResearchResult,
    onCopyOscola: (String) -> Unit,
    onEnableCommentary: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (!result.config.sourceToggles.openAccessCommentary) {
            SourceDisabledCard(
                title = "Open-Access Commentary is Disabled",
                description = "Enable Open-Access Commentary in Workspace Controls to retrieve chambers briefings, UKSC Blog notes, and Law Commission reports.",
                buttonLabel = "Enable Commentary",
                onEnable = onEnableCommentary
            )
            return
        }

        if (result.commentary.isEmpty()) {
            EmptyAuthoritiesCard(
                icon = Icons.Outlined.MenuBook,
                title = "No Commentary Sources Returned",
                subtitle = "Try querying a specific judgment or statutory reform topic to retrieve open-access commentary."
            )
            return
        }

        result.commentary.forEachIndexed { idx, item ->
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("commentary_card_${idx + 1}"),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                shape = MaterialTheme.shapes.medium
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        color = BrassContainer,
                        shape = MaterialTheme.shapes.extraSmall
                    ) {
                        Text(
                            text = item.sourceType,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }

                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.primary
                    )

                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = formatOscolaAnnotatedString(item.oscolaCitation),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(10.dp)
                        )
                    }

                    if (item.keyTakeaways.isNotBlank()) {
                        Text(
                            text = formatOscolaAnnotatedString(item.keyTakeaways),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { onCopyOscola(stripOscolaMarkdown(item.oscolaCitation)) },
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.ContentCopy,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.size(6.dp))
                            Text(stringResource(R.string.action_copy_oscola))
                        }

                        if (item.url.startsWith("http", ignoreCase = true)) {
                            Button(
                                onClick = { openVerifiedUrl(context, item.url) },
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.size(6.dp))
                                Text("Open Source")
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OscolaTablesTab(
    result: LegalResearchResult,
    onCopyText: (label: String, text: String) -> Unit,
    onCopyAll: () -> Unit,
    onDownloadMarkdown: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Export & Copy All Action Bar
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = onCopyAll,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("copy_all_oscola_button")
            ) {
                Icon(
                    imageVector = Icons.Default.ContentCopy,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.size(6.dp))
                Text(stringResource(R.string.action_copy_all))
            }

            OutlinedButton(
                onClick = onDownloadMarkdown,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("download_research_pack_button")
            ) {
                Icon(
                    imageVector = Icons.Default.Download,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.size(6.dp))
                Text(stringResource(R.string.action_download_md))
            }
        }

        // 1. Numbered OSCOLA Footnotes
        OscolaBlockCard(
            title = "1. Numbered OSCOLA Footnotes",
            subtitle = "Footnote style · each item ends with a full stop",
            lines = result.oscolaFootnotes.mapIndexed { idx, fn -> "${idx + 1}. $fn" },
            emptyFallback = "No footnotes generated for this query.",
            onCopyBlock = {
                val plain = result.oscolaFootnotes
                    .mapIndexed { idx, fn -> "${idx + 1}. ${stripOscolaMarkdown(fn)}" }
                    .joinToString("\n")
                onCopyText("OSCOLA footnotes", plain)
            }
        )

        // 2. Alphabetical Table of Cases
        OscolaBlockCard(
            title = "2. Table of Cases (Alphabetical)",
            subtitle = "OSCOLA table format · no trailing full stops",
            lines = result.tableOfCases,
            emptyFallback = "No cases in table.",
            onCopyBlock = {
                val plain = result.tableOfCases.joinToString("\n") { stripOscolaMarkdown(it) }
                onCopyText("Table of Cases", plain)
            }
        )

        // 3. Alphabetical Table of Legislation
        OscolaBlockCard(
            title = "3. Table of Legislation (Alphabetical)",
            subtitle = "OSCOLA table format · no trailing full stops",
            lines = result.tableOfLegislation,
            emptyFallback = "No legislation in table.",
            onCopyBlock = {
                val plain = result.tableOfLegislation.joinToString("\n") { stripOscolaMarkdown(it) }
                onCopyText("Table of Legislation", plain)
            }
        )
    }
}

@Composable
private fun OscolaBlockCard(
    title: String,
    subtitle: String,
    lines: List<String>,
    emptyFallback: String,
    onCopyBlock: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        shape = MaterialTheme.shapes.medium
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (lines.isNotEmpty()) {
                    TextButton(
                        onClick = onCopyBlock,
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.ContentCopy,
                            contentDescription = "Copy $title",
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.size(4.dp))
                        Text("Copy", fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            if (lines.isEmpty()) {
                Text(
                    text = emptyFallback,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                SelectionContainer {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        lines.forEach { line ->
                            Text(
                                text = formatOscolaAnnotatedString(line),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
        }
    }
}
