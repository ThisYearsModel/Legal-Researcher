package com.example.ui.components

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.LibraryBooks
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.FederatedFeedEntry
import com.example.model.LocalCorpusStats
import com.example.ui.theme.StrongAuthorityBg
import com.example.ui.theme.StrongAuthorityBorder
import com.example.ui.theme.StrongAuthorityFg

private const val LEXLMS_UK_COURTS_URL =
    "https://huggingface.co/datasets/lexlms/lex_files/resolve/main/uk_courts_cases.zip"

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LocalCorpusDialog(
    stats: LocalCorpusStats,
    prioritiseLocalCorpus: Boolean,
    isBusy: Boolean,
    statusMessage: String?,
    searchResults: List<FederatedFeedEntry>,
    onTogglePriority: (Boolean) -> Unit,
    onSearchOffline: (String) -> Unit,
    onImportFileUri: (android.net.Uri, String) -> Unit,
    onImportUrl: (String, String) -> Unit,
    onSyncLiveSource: (String) -> Unit,
    onDeleteBucket: (String?) -> Unit,
    onCopyCitation: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var offlineQuery by rememberSaveable { mutableStateOf("") }
    var corpusLabel by rememberSaveable { mutableStateOf("") }
    var corpusUrl by rememberSaveable { mutableStateOf("") }

    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            onImportFileUri(uri, corpusLabel.trim())
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.LibraryBooks,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Column {
                    Text(
                        text = "Offline Case-Law & Open Corpora",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "${stats.totalCount} indexed judgments (${stats.userCorpusCount} user · ${stats.autoCachedCount} cached)",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    color = StrongAuthorityBg,
                    border = BorderStroke(1.dp, StrongAuthorityBorder),
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Prioritise Local Open Corpora First",
                                style = MaterialTheme.typography.titleSmall,
                                color = StrongAuthorityFg
                            )
                            Text(
                                text = "Searches your local FTS4 corpus first and skips re-fetching/re-sending already uncovered cases when continuing live searches across TNA, GOV.UK, and Tavily—saving tokens while ranking all authorities together.",
                                style = MaterialTheme.typography.bodySmall,
                                color = StrongAuthorityFg
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Switch(
                            checked = prioritiseLocalCorpus,
                            onCheckedChange = onTogglePriority,
                            modifier = Modifier.testTag("local_corpus_priority_switch")
                        )
                    }
                }

                if (isBusy) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        Text(
                            text = "Indexing case-law corpus locally…",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                if (!statusMessage.isNullOrBlank()) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = statusMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }

                // Instant 0-token offline search
                Text(
                    text = "INSTANT 0-TOKEN OFFLINE SEARCH",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = offlineQuery,
                        onValueChange = { offlineQuery = it },
                        label = { Text("Search indexed cases offline") },
                        placeholder = { Text("e.g. unfair dismissal, dry rot, Felthouse") },
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("local_corpus_search_input")
                    )
                    Button(
                        onClick = { onSearchOffline(offlineQuery) },
                        enabled = !isBusy && offlineQuery.isNotBlank(),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("local_corpus_search_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = "Search local corpus offline",
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                if (searchResults.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        searchResults.forEachIndexed { idx, hit ->
                            Surface(
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                shape = MaterialTheme.shapes.small,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = hit.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = "${hit.sweepSource} · ${hit.courtOrLegislationType} ${if (hit.publishedOrUpdated.isNotBlank()) "· ${hit.publishedOrUpdated}" else ""}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    if (hit.summary.isNotBlank()) {
                                        Text(
                                            text = hit.summary,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 4,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        TextButton(
                                            onClick = { onCopyCitation(hit.title) },
                                            modifier = Modifier.heightIn(min = 48.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.ContentCopy,
                                                contentDescription = null,
                                                modifier = Modifier.size(15.dp)
                                            )
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("Copy")
                                        }
                                        if (hit.url.startsWith("http", ignoreCase = true)) {
                                            TextButton(
                                                onClick = { openVerifiedUrl(context, hit.url) },
                                                modifier = Modifier.heightIn(min = 48.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(15.dp)
                                                )
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Text("Open Source")
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                // Import Open Research Corpora
                Text(
                    text = "ADD OPEN RESEARCH CORPUS (OFFLINE FTS4)",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "Supports Hugging Face LexFiles (lexlms/lex_files), Cambridge Law Corpus (CLC / UKET), TNA LegalDocML (.xml/.zip), .jsonl, .json, .sqlite/.db, and .txt.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                OutlinedTextField(
                    value = corpusLabel,
                    onValueChange = { corpusLabel = it },
                    label = { Text("Corpus Name Label (Optional)") },
                    placeholder = { Text("e.g. Cambridge Law Corpus / LexFiles UK") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedButton(
                    onClick = { filePickerLauncher.launch(arrayOf("*/*")) },
                    enabled = !isBusy,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("import_corpus_file_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.FileOpen,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Import Local File (.zip / .jsonl / .json / .xml / .db / .txt)")
                }

                OutlinedTextField(
                    value = corpusUrl,
                    onValueChange = { corpusUrl = it },
                    label = { Text("Download Open Corpus from Direct URL") },
                    placeholder = { Text("https://huggingface.co/.../uk_courts_cases.zip") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("import_corpus_url_input")
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    AssistChip(
                        onClick = {
                            corpusUrl = LEXLMS_UK_COURTS_URL
                            if (corpusLabel.isBlank()) corpusLabel = "LexFiles UK Courts Corpus"
                        },
                        enabled = !isBusy,
                        label = { Text("Preset: HuggingFace lexlms/lex_files (UK)") },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("preset_lexlms_uk_button")
                    )
                    Button(
                        onClick = { onImportUrl(corpusUrl, corpusLabel) },
                        enabled = !isBusy && corpusUrl.isNotBlank(),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("import_corpus_url_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.CloudDownload,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Download & Index")
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                // 1-Tap Official Live Database Mirroring
                Text(
                    text = "SYNC LATEST OFFICIAL BULK FEEDS OFFLINE (NO KEY)",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    OutlinedButton(
                        onClick = { onSyncLiveSource("tna") },
                        enabled = !isBusy,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("sync_tna_local_button")
                    ) {
                        Icon(Icons.Default.Sync, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Sync TNA (25)")
                    }
                    OutlinedButton(
                        onClick = { onSyncLiveSource("govuk") },
                        enabled = !isBusy,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("sync_govuk_local_button")
                    ) {
                        Icon(Icons.Default.Sync, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Sync GOV.UK Tribunals (45)")
                    }
                    OutlinedButton(
                        onClick = { onSyncLiveSource("judiciary") },
                        enabled = !isBusy,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("sync_judiciary_local_button")
                    ) {
                        Icon(Icons.Default.Sync, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Sync Judiciary.uk (20)")
                    }
                }

                if (stats.buckets.isNotEmpty()) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "INSTALLED LOCAL CORPORA (${stats.buckets.size})",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        TextButton(
                            onClick = { onDeleteBucket(null) },
                            enabled = !isBusy,
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Text("Clear All")
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        stats.buckets.forEach { bucket ->
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                shape = MaterialTheme.shapes.small,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = bucket.corpusName,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        Text(
                                            text = "${bucket.count} cases · ${if (bucket.isUserCorpus) "User Open Corpus (Boosted First)" else "Auto-Cached Live Feed"}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    IconButton(
                                        onClick = { onDeleteBucket(bucket.corpusName) },
                                        enabled = !isBusy
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Delete,
                                            contentDescription = "Delete corpus ${bucket.corpusName}",
                                            tint = MaterialTheme.colorScheme.error
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text("Done")
            }
        }
    )
}
