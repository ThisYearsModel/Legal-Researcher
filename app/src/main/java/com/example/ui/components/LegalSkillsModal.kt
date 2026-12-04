package com.example.ui.components

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.Link
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ai.RemoteSkillCatalogEntry
import com.example.ai.UkLegalSkillsClient
import com.example.model.ImportedLegalSkill
import com.example.model.LegalPlaybook
import com.example.model.WorkspaceConfig
import com.example.ui.theme.StrongAuthorityBg
import com.example.ui.theme.StrongAuthorityBorder
import com.example.ui.theme.StrongAuthorityFg
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LegalSkillsDialog(
    config: WorkspaceConfig,
    importedSkills: List<ImportedLegalSkill>,
    onSelectPlaybook: (LegalPlaybook) -> Unit,
    onActivateCustomSkill: (String) -> Unit,
    onInstallAndActivateSkill: (ImportedLegalSkill) -> Unit,
    onDeleteSkill: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val skillsClient = remember { UkLegalSkillsClient() }

    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var repoSlug by rememberSaveable { mutableStateOf(UkLegalSkillsClient.DEFAULT_REPO_SLUG) }
    var catalog by remember { mutableStateOf<List<RemoteSkillCatalogEntry>>(emptyList()) }
    var isFetchingCatalog by remember { mutableStateOf(false) }
    var installingPath by remember { mutableStateOf<String?>(null) }
    var searchFilter by rememberSaveable { mutableStateOf("") }
    var categoryFilter by rememberSaveable { mutableStateOf("All") }
    var customUrlInput by rememberSaveable { mutableStateOf("") }
    var isImportingUrl by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val openSkillFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            errorMessage = null
            statusMessage = null
            runCatching {
                val text = context.contentResolver.openInputStream(uri)?.use { stream ->
                    stream.bufferedReader(Charsets.UTF_8).readText()
                }.orEmpty()
                val fileName = uri.lastPathSegment?.substringAfterLast('/')
                    ?.removeSuffix(".md")
                    ?.removeSuffix(".txt")
                    .orEmpty()
                skillsClient.parseSkillMarkdown(
                    rawMarkdown = text,
                    fallbackName = fileName.ifBlank { "Local Skill" },
                    sourceUrl = "local-file"
                )
            }.onSuccess { parsed ->
                onInstallAndActivateSkill(parsed)
                statusMessage = "Imported & activated '${parsed.name}'."
                selectedTab = 0
            }.onFailure { err ->
                errorMessage = err.message ?: "Failed to read markdown skill file."
            }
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
                    imageVector = Icons.Default.Extension,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = "UK Legal Playbooks & Claude Plugins",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                TabRow(selectedTabIndex = selectedTab) {
                    Tab(
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        text = { Text("Playbooks (${LegalPlaybook.entries.size})") }
                    )
                    Tab(
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        text = { Text("GitHub / .md Plugins") }
                    )
                }

                errorMessage?.let { err ->
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = err,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }

                statusMessage?.let { msg ->
                    Surface(
                        color = StrongAuthorityBg,
                        border = BorderStroke(1.dp, StrongAuthorityBorder),
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = msg,
                            style = MaterialTheme.typography.bodySmall,
                            color = StrongAuthorityFg,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (selectedTab == 0) {
                        Text(
                            text = "BUILT-IN PRACTICE PLAYBOOKS",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.secondary
                        )

                        LegalPlaybook.entries.forEach { playbook ->
                            val isSelected = config.activeSkillId.isBlank() && config.playbook == playbook
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("playbook_option_${playbook.name.lowercase()}")
                                    .clickable {
                                        onSelectPlaybook(playbook)
                                        statusMessage = "Active playbook: ${playbook.shortLabel}"
                                    },
                                color = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                                border = BorderStroke(
                                    1.dp,
                                    if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                                ),
                                shape = MaterialTheme.shapes.small
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = playbook.displayName,
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = playbook.subtitle,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    if (isSelected) {
                                        Icon(
                                            imageVector = Icons.Default.CheckCircle,
                                            contentDescription = "Active playbook",
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            }
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "IMPORTED CLAUDE SKILLS (${importedSkills.size})",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.secondary
                            )
                            TextButton(onClick = { selectedTab = 1 }) {
                                Text("Add from GitHub / .md")
                            }
                        }

                        if (importedSkills.isEmpty()) {
                            Text(
                                text = "No Claude SKILL.md plugins imported yet. Switch to 'GitHub / .md Plugins' to load skills directly from davendra/uk-legal-skills or pick a local .md file.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            importedSkills.forEach { skill ->
                                val isActive = config.activeSkillId == skill.id
                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            onActivateCustomSkill(if (isActive) "" else skill.id)
                                        },
                                    color = if (isActive) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                                    border = BorderStroke(
                                        1.dp,
                                        if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                                    ),
                                    shape = MaterialTheme.shapes.small
                                ) {
                                    Row(
                                        modifier = Modifier.padding(10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = skill.name,
                                                style = MaterialTheme.typography.titleSmall,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                            if (skill.description.isNotBlank()) {
                                                Text(
                                                    text = skill.description,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                        IconButton(onClick = { onDeleteSkill(skill.id) }) {
                                            Icon(
                                                imageVector = Icons.Default.Delete,
                                                contentDescription = "Delete imported skill",
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        Text(
                            text = "BROWSE GITHUB CLAUDE PLUGINS",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.secondary
                        )

                        OutlinedTextField(
                            value = repoSlug,
                            onValueChange = { repoSlug = it },
                            label = { Text("GitHub Repository (owner/repo)") },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("github_skills_repo_input")
                        )

                        Button(
                            onClick = {
                                isFetchingCatalog = true
                                errorMessage = null
                                statusMessage = null
                                scope.launch {
                                    val result = runCatching { skillsClient.fetchRepoCatalog(repoSlug) }
                                    isFetchingCatalog = false
                                    result.onSuccess { items ->
                                        catalog = items
                                        statusMessage = "Loaded ${items.size} skills/agents from $repoSlug."
                                    }.onFailure { err ->
                                        errorMessage = err.message ?: "Unable to fetch repository skills."
                                    }
                                }
                            },
                            enabled = !isFetchingCatalog && repoSlug.isNotBlank(),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("fetch_github_skills_button")
                        ) {
                            if (isFetchingCatalog) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Loading Catalog...")
                            } else {
                                Icon(
                                    imageVector = Icons.Default.CloudDownload,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Fetch Live Skills from GitHub")
                            }
                        }

                        if (catalog.isNotEmpty()) {
                            OutlinedTextField(
                                value = searchFilter,
                                onValueChange = { searchFilter = it },
                                label = { Text("Filter skills (e.g. first-read, gdpr, ir35, redline)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )

                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                listOf("All", "Skill", "Command", "Agent").forEach { cat ->
                                    FilterChip(
                                        selected = categoryFilter == cat,
                                        onClick = { categoryFilter = cat },
                                        label = { Text(cat) },
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    )
                                }
                            }

                            val filtered = catalog.filter { entry ->
                                val matchesCat = categoryFilter == "All" || entry.category.equals(categoryFilter, ignoreCase = true)
                                val q = searchFilter.trim().lowercase()
                                val matchesQuery = q.isEmpty() ||
                                    entry.name.lowercase().contains(q) ||
                                    entry.path.lowercase().contains(q) ||
                                    entry.description.lowercase().contains(q)
                                matchesCat && matchesQuery
                            }

                            filtered.take(25).forEach { entry ->
                                val isBusy = installingPath == entry.path
                                val alreadyInstalled = importedSkills.any { it.id == entry.id }
                                Surface(
                                    color = MaterialTheme.colorScheme.surface,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                    shape = MaterialTheme.shapes.small,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "${entry.name} (${entry.category})",
                                                style = MaterialTheme.typography.titleSmall,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                            Text(
                                                text = entry.description.ifBlank { entry.path },
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        OutlinedButton(
                                            onClick = {
                                                installingPath = entry.path
                                                errorMessage = null
                                                statusMessage = null
                                                scope.launch {
                                                    val res = runCatching {
                                                        skillsClient.fetchSkillFromUrl(
                                                            url = entry.rawUrl,
                                                            fallbackName = entry.name,
                                                            idOverride = entry.id
                                                        )
                                                    }
                                                    installingPath = null
                                                    res.onSuccess { skill ->
                                                        onInstallAndActivateSkill(skill)
                                                        statusMessage = "Installed & activated '${skill.name}'."
                                                        selectedTab = 0
                                                    }.onFailure { err ->
                                                        errorMessage = err.message ?: "Failed to download ${entry.name}."
                                                    }
                                                }
                                            },
                                            enabled = installingPath == null,
                                            modifier = Modifier.heightIn(min = 48.dp)
                                        ) {
                                            if (isBusy) {
                                                CircularProgressIndicator(
                                                    modifier = Modifier.size(14.dp),
                                                    strokeWidth = 2.dp
                                                )
                                            } else {
                                                Text(if (alreadyInstalled) "Update" else "Use")
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                        Text(
                            text = "IMPORT CUSTOM SKILL.MD URL OR FILE",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.secondary
                        )

                        OutlinedTextField(
                            value = customUrlInput,
                            onValueChange = { customUrlInput = it },
                            label = { Text("GitHub / Raw Markdown URL") },
                            placeholder = { Text("https://github.com/davendra/uk-legal-skills/blob/main/skills/...") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    isImportingUrl = true
                                    errorMessage = null
                                    statusMessage = null
                                    scope.launch {
                                        val res = runCatching { skillsClient.fetchSkillFromUrl(customUrlInput) }
                                        isImportingUrl = false
                                        res.onSuccess { skill ->
                                            onInstallAndActivateSkill(skill)
                                            statusMessage = "Imported & activated '${skill.name}'."
                                            customUrlInput = ""
                                            selectedTab = 0
                                        }.onFailure { err ->
                                            errorMessage = err.message ?: "Unable to import URL."
                                        }
                                    }
                                },
                                enabled = !isImportingUrl && customUrlInput.isNotBlank(),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Link,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(if (isImportingUrl) "Importing..." else "Import URL")
                            }

                            OutlinedButton(
                                onClick = {
                                    openSkillFileLauncher.launch(arrayOf("text/markdown", "text/plain", "*/*"))
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.FileOpen,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Pick .md File")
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
                Text("Done", fontWeight = FontWeight.SemiBold)
            }
        }
    )
}
