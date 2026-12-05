package com.example.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.Balance
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.HistoryEdu
import androidx.compose.material.icons.filled.LibraryBooks
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.R
import com.example.model.ByokSettings
import com.example.model.CaseAuthority
import com.example.model.FederatedFeedEntry
import com.example.model.LegalResearchResult
import com.example.model.ResearchUiState
import com.example.model.WorkspaceConfig
import com.example.ui.components.ApplicableLegislationTab
import com.example.ui.components.ByokSettingsDialog
import com.example.ui.components.CaseCitatorPanel
import com.example.ui.components.CommentaryTab
import com.example.ui.components.DisclaimerBanner
import com.example.ui.components.HierarchicalAuthoritiesTab
import com.example.ui.components.LegalSkillsDialog
import com.example.ui.components.LocalCorpusDialog
import com.example.ui.components.OscolaTablesTab
import com.example.ui.components.PipelineProgressCard
import com.example.ui.components.RecentSearchesBottomSheet
import com.example.ui.components.StageAFramingCard
import com.example.ui.components.StructuredAnalysisTab
import com.example.ui.components.WorkspaceControlsContent
import com.example.ui.components.openVerifiedUrl
import com.example.ui.components.stripOscolaMarkdown
import com.example.ui.theme.CautionCitatorBg
import com.example.ui.theme.CautionCitatorBorder
import com.example.ui.theme.CautionCitatorFg
import com.example.ui.theme.InnsNavy
import com.example.ui.theme.InnsNavyDark
import com.example.ui.theme.InnsNavyLight
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LegalWorkstationScreen(
    viewModel: LegalResearchViewModel = viewModel()
) {
    val config by viewModel.workspaceConfig.collectAsStateWithLifecycle()
    val byokSettings by viewModel.byokSettings.collectAsStateWithLifecycle()
    val recentSearches by viewModel.recentSearches.collectAsStateWithLifecycle()
    val importedSkills by viewModel.importedSkills.collectAsStateWithLifecycle()
    val queryText by viewModel.queryText.collectAsStateWithLifecycle()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val selectedTabIndex by viewModel.selectedTabIndex.collectAsStateWithLifecycle()
    val localCorpusStats by viewModel.localCorpusStats.collectAsStateWithLifecycle()
    val localCorpusSearchResults by viewModel.localCorpusSearchResults.collectAsStateWithLifecycle()
    val corpusBusy by viewModel.corpusBusy.collectAsStateWithLifecycle()
    val corpusStatusMessage by viewModel.corpusStatusMessage.collectAsStateWithLifecycle()
    val citatorStates by viewModel.citatorStates.collectAsStateWithLifecycle()
    val quickCitatorState by viewModel.quickCitatorState.collectAsStateWithLifecycle()
    val pointInTimeStates by viewModel.pointInTimeStates.collectAsStateWithLifecycle()

    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)

    var showSettingsModal by rememberSaveable { mutableStateOf(false) }
    var showSkillsModal by rememberSaveable { mutableStateOf(false) }
    var showLocalCorpusModal by rememberSaveable { mutableStateOf(false) }
    var showRecentSearchesSheet by rememberSaveable { mutableStateOf(false) }
    var showPointInTimeDialog by rememberSaveable { mutableStateOf(false) }
    var showQuickCitatorDialog by rememberSaveable { mutableStateOf(false) }
    var pendingMarkdownExport by remember { mutableStateOf<String?>(null) }

    val loadDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    stream.bufferedReader(Charsets.UTF_8).readText()
                }.orEmpty().trim()
            }.onSuccess { text ->
                if (text.isNotBlank()) {
                    viewModel.onQueryChange(text.take(24_000))
                    coroutineScope.launch {
                        snackbarHostState.showSnackbar("Loaded document text into query box.")
                    }
                } else {
                    Toast.makeText(context, "Selected file is empty.", Toast.LENGTH_SHORT).show()
                }
            }.onFailure {
                Toast.makeText(context, "Unable to read document text.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    val exportMarkdownLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/markdown")
    ) { uri ->
        val content = pendingMarkdownExport
        pendingMarkdownExport = null
        if (uri != null && content != null) {
            try {
                context.contentResolver.openOutputStream(uri)?.use { stream ->
                    stream.write(content.toByteArray(Charsets.UTF_8))
                }
                coroutineScope.launch {
                    snackbarHostState.showSnackbar("Research pack saved as Markdown (.md).")
                }
            } catch (e: Exception) {
                Toast.makeText(context, "Unable to write Markdown file.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun copyToClipboard(label: String, text: String) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
        coroutineScope.launch {
            snackbarHostState.showSnackbar("Copied $label to clipboard.")
        }
    }

    if (showSettingsModal) {
        ByokSettingsDialog(
            currentSettings = byokSettings,
            onDismiss = { showSettingsModal = false },
            onSave = { updatedSettings ->
                viewModel.saveByokSettings(updatedSettings)
                coroutineScope.launch {
                    val statusMsg = when {
                        updatedSettings.isOpenAiCompatibleActive ->
                            "Local AI (${updatedSettings.openAiModel}) saved on-device."
                        updatedSettings.isByokActive ->
                            "BYOK API key saved locally on-device."
                        else ->
                            "Using built-in Firebase AI Logic."
                    }
                    snackbarHostState.showSnackbar(statusMsg)
                }
            }
        )
    }

    if (showSkillsModal) {
        LegalSkillsDialog(
            config = config,
            importedSkills = importedSkills,
            onSelectPlaybook = viewModel::setPlaybook,
            onActivateCustomSkill = viewModel::activateCustomSkill,
            onInstallAndActivateSkill = viewModel::installAndActivateSkill,
            onDeleteSkill = viewModel::deleteImportedSkill,
            onDismiss = { showSkillsModal = false }
        )
    }

    if (showLocalCorpusModal) {
        LocalCorpusDialog(
            stats = localCorpusStats,
            prioritiseLocalCorpus = byokSettings.prioritiseLocalCorpus,
            isBusy = corpusBusy,
            statusMessage = corpusStatusMessage,
            searchResults = localCorpusSearchResults,
            onTogglePriority = viewModel::setPrioritiseLocalCorpus,
            onSearchOffline = viewModel::searchLocalCorpusOffline,
            onImportFileUri = viewModel::importCorpusFromUri,
            onImportUrl = viewModel::importCorpusFromUrl,
            onSyncLiveSource = viewModel::syncLiveDatabaseToLocal,
            onDeleteBucket = viewModel::deleteLocalCorpusBucket,
            onCopyCitation = { copyToClipboard("case citation", it) },
            onDismiss = { showLocalCorpusModal = false }
        )
    }

    if (showRecentSearchesSheet) {
        RecentSearchesBottomSheet(
            recentSearches = recentSearches,
            onDismiss = { showRecentSearchesSheet = false },
            onSelectSearch = { key -> viewModel.openRecentSearch(key) },
            onDeleteSearch = { key -> viewModel.deleteRecentSearch(key) },
            onClearAll = { viewModel.clearRecentSearches() }
        )
    }

    if (showPointInTimeDialog) {
        PointInTimeDateDialog(
            currentDate = config.pointInTimeDate,
            onApply = { date ->
                viewModel.setPointInTimeDate(date)
                showPointInTimeDialog = false
            },
            onDismiss = { showPointInTimeDialog = false }
        )
    }

    if (showQuickCitatorDialog) {
        QuickCitatorLookupDialog(
            state = quickCitatorState,
            onLookup = viewModel::verifyQuickCitation,
            onOpenUrl = { url -> openVerifiedUrl(context, url) },
            onDismiss = {
                showQuickCitatorDialog = false
                viewModel.clearQuickCitator()
            }
        )
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isExpandedLayout = maxWidth >= 840.dp

        val mainWorkspaceContent: @Composable (Boolean) -> Unit = { showDrawerButton ->
            Scaffold(
                modifier = Modifier
                    .fillMaxSize()
                    .imePadding(),
                containerColor = MaterialTheme.colorScheme.background,
                contentWindowInsets = WindowInsets.safeDrawing,
                snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                topBar = {
                    Box(
                        modifier = Modifier.background(
                            Brush.horizontalGradient(listOf(InnsNavyDark, InnsNavy, InnsNavyLight))
                        )
                    ) {
                        TopAppBar(
                            colors = TopAppBarDefaults.topAppBarColors(
                                containerColor = Color.Transparent,
                                titleContentColor = Color.White,
                                navigationIconContentColor = Color.White,
                                actionIconContentColor = Color.White
                            ),
                            navigationIcon = {
                                if (showDrawerButton) {
                                    IconButton(
                                        onClick = {
                                            coroutineScope.launch { drawerState.open() }
                                        },
                                        modifier = Modifier.testTag("drawer_toggle_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Menu,
                                            contentDescription = stringResource(R.string.cd_open_controls)
                                        )
                                    }
                                } else {
                                    Icon(
                                        imageVector = Icons.Default.Balance,
                                        contentDescription = null,
                                        modifier = Modifier.padding(start = 16.dp, end = 8.dp)
                                    )
                                }
                            },
                        title = {
                            Column {
                                Text(
                                    text = stringResource(R.string.workstation_title),
                                    style = MaterialTheme.typography.titleLarge,
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = stringResource(R.string.workstation_subtitle),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White.copy(alpha = 0.8f),
                                    maxLines = 1
                                )
                            }
                        },
                        actions = {
                            IconButton(
                                onClick = { showRecentSearchesSheet = true },
                                modifier = Modifier.testTag("recent_searches_button")
                            ) {
                                if (recentSearches.isNotEmpty()) {
                                    BadgedBox(
                                        badge = {
                                            Badge {
                                                Text(recentSearches.size.toString())
                                            }
                                        }
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.History,
                                            contentDescription = "Open recent searches offline cache"
                                        )
                                    }
                                } else {
                                    Icon(
                                        imageVector = Icons.Default.History,
                                        contentDescription = "Open recent searches offline cache"
                                    )
                                }
                            }
                            IconButton(
                                onClick = { showLocalCorpusModal = true },
                                modifier = Modifier.testTag("open_local_corpus_button")
                            ) {
                                if (localCorpusStats.totalCount > 0) {
                                    BadgedBox(
                                        badge = {
                                            Badge {
                                                Text(
                                                    text = if (localCorpusStats.totalCount > 999) "999+" else localCorpusStats.totalCount.toString()
                                                )
                                            }
                                        }
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.LibraryBooks,
                                            contentDescription = "Open Local Case-Law & Open Research Corpora Vault"
                                        )
                                    }
                                } else {
                                    Icon(
                                        imageVector = Icons.Default.LibraryBooks,
                                        contentDescription = "Open Local Case-Law & Open Research Corpora Vault"
                                    )
                                }
                            }
                            IconButton(
                                onClick = { showSettingsModal = true },
                                modifier = Modifier.testTag("byok_settings_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Settings,
                                    contentDescription = "Open BYOK and feed settings"
                                )
                            }
                        }
                    )
                    }
                }
            ) { innerPadding ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    DisclaimerBanner()

                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .widthIn(max = 920.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            QuickWorkspaceRibbon(
                                config = config,
                                byok = byokSettings,
                                firebaseAvailable = viewModel.isFirebaseAvailable,
                                localCorpusCount = localCorpusStats.totalCount,
                                showConfigureAction = showDrawerButton,
                                onOpenControls = {
                                    coroutineScope.launch { drawerState.open() }
                                },
                                onOpenPlaybooks = { showSkillsModal = true },
                                onOpenLocalCorpus = { showLocalCorpusModal = true },
                                onOpenPointInTime = { showPointInTimeDialog = true },
                                onOpenSettings = { showSettingsModal = true }
                            )

                            QueryInputCard(
                                queryText = queryText,
                                isRunning = uiState is ResearchUiState.Running,
                                sampleScenarios = viewModel.sampleScenarios,
                                onQueryChange = viewModel::onQueryChange,
                                onSelectScenario = viewModel::selectSampleScenario,
                                onLoadDocument = {
                                    loadDocumentLauncher.launch(arrayOf("text/plain", "text/markdown", "text/*", "*/*"))
                                },
                                onSubmit = {
                                    focusManager.clearFocus()
                                    viewModel.submitResearch(forceRefresh = false)
                                }
                            )

                            when (val state = uiState) {
                                is ResearchUiState.Idle -> {
                                    WelcomeWorkstationCard(
                                        config = config,
                                        localCorpusCount = localCorpusStats.totalCount,
                                        prioritiseLocalCorpus = byokSettings.prioritiseLocalCorpus,
                                        onOpenLocalCorpus = { showLocalCorpusModal = true },
                                        onToggleBailiiAndTna = {
                                            val next = !config.sourceToggles.bailiiAndTna
                                            viewModel.setBailiiAndTna(next)
                                            coroutineScope.launch {
                                                snackbarHostState.showSnackbar(
                                                    if (next) "TNA, Tribunals & BAILII case-law sweep enabled."
                                                    else "TNA, Tribunals & BAILII case-law sweep paused."
                                                )
                                            }
                                        },
                                        onToggleUkOfficialDatabases = {
                                            val next = !config.sourceToggles.ukOfficialDatabases
                                            viewModel.setUkOfficialDatabases(next)
                                            coroutineScope.launch {
                                                snackbarHostState.showSnackbar(
                                                    if (next) "HMRC, Hansard & Gazette official sweeps enabled."
                                                    else "HMRC, Hansard & Gazette official sweeps paused."
                                                )
                                            }
                                        },
                                        onOpenQuickCitator = { showQuickCitatorDialog = true }
                                    )
                                }

                                is ResearchUiState.Running -> {
                                    PipelineProgressCard(
                                        stage = state.stage,
                                        onCancel = viewModel::cancelResearch
                                    )
                                    state.partialFraming?.let { framing ->
                                        StageAFramingCard(framing = framing)
                                    }
                                }

                                is ResearchUiState.Error -> {
                                    ErrorBannerCard(
                                        message = state.message,
                                        onRetry = { viewModel.submitResearch(forceRefresh = true) },
                                        onOpenSettings = { showSettingsModal = true },
                                        onOpenLocalCorpus = { showLocalCorpusModal = true },
                                        onManageSpendCap = {
                                            openVerifiedUrl(context, "https://ai.studio/spend")
                                        }
                                    )
                                    state.partialFraming?.let { framing ->
                                        StageAFramingCard(framing = framing)
                                    }
                                    if (state.zeroTokenFeedHits.isNotEmpty()) {
                                        ZeroTokenFeedFallbackCard(
                                            hits = state.zeroTokenFeedHits,
                                            onCopyCitation = { text ->
                                                copyToClipboard("authority", text)
                                            },
                                            onOpenCorpus = { showLocalCorpusModal = true }
                                        )
                                    }
                                }

                                is ResearchUiState.Success -> {
                                    StageAFramingCard(framing = state.result.framing)
                                    TabbedResearchOutput(
                                        result = state.result,
                                        selectedTabIndex = selectedTabIndex,
                                        citatorStates = citatorStates,
                                        citatorKeyFor = viewModel::citatorKeyFor,
                                        onCheckGoodLaw = viewModel::verifyCaseGoodLaw,
                                        pointInTimeDate = config.pointInTimeDate,
                                        pointInTimeStates = pointInTimeStates,
                                        onLookupStatuteAtDate = viewModel::lookupStatuteAtDate,
                                        onOpenPointInTimeDialog = { showPointInTimeDialog = true },
                                        onSelectTab = viewModel::selectTab,
                                        onRefreshLive = { viewModel.submitResearch(forceRefresh = true) },
                                        onCopyOscola = { citation ->
                                            copyToClipboard("OSCOLA citation", citation)
                                        },
                                        onCopyText = { label, text ->
                                            copyToClipboard(label, text)
                                        },
                                        onCopyAllOscola = {
                                            val all = viewModel.buildOscolaTablesCopyText(state.result)
                                            copyToClipboard("OSCOLA Footnotes & Tables", all)
                                        },
                                        onDownloadMarkdown = {
                                            pendingMarkdownExport = viewModel.buildMarkdownExport(state.result)
                                            exportMarkdownLauncher.launch("ew-legal-research-pack.md")
                                        },
                                        onEnableBailii = { viewModel.setBailiiAndTna(true) },
                                        onEnableLegislation = { viewModel.setLegislationGovUk(true) },
                                        onEnableCommentary = { viewModel.setOpenAccessCommentary(true) }
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(16.dp))
                        }
                    }
                }
            }
        }

        if (isExpandedLayout) {
            Row(modifier = Modifier.fillMaxSize()) {
                Surface(
                    modifier = Modifier
                        .width(310.dp)
                        .fillMaxHeight(),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    WorkspaceControlsContent(
                        config = config,
                        onSelectMode = viewModel::setResearchMode,
                        onSelectJurisdiction = viewModel::setJurisdictionScope,
                        onToggleBailii = viewModel::setBailiiAndTna,
                        onToggleLegislation = viewModel::setLegislationGovUk,
                        onToggleCommentary = viewModel::setOpenAccessCommentary,
                        onToggleUkOfficial = viewModel::setUkOfficialDatabases,
                        onSetPointInTimeDate = viewModel::setPointInTimeDate,
                        onToggleDeepAnalysisPro = viewModel::setDeepAnalysisPro,
                        onToggleTwoStepIssueSpotter = viewModel::setTwoStepIssueSpotter,
                        onOpenSkillsDialog = { showSkillsModal = true },
                        modifier = Modifier.padding(top = 12.dp)
                    )
                }
                Box(modifier = Modifier.weight(1f)) {
                    mainWorkspaceContent(false)
                }
            }
        } else {
            ModalNavigationDrawer(
                drawerState = drawerState,
                drawerContent = {
                    ModalDrawerSheet(
                        modifier = Modifier.widthIn(max = 330.dp),
                        drawerContainerColor = MaterialTheme.colorScheme.background
                    ) {
                        WorkspaceControlsContent(
                            config = config,
                            onSelectMode = viewModel::setResearchMode,
                            onSelectJurisdiction = viewModel::setJurisdictionScope,
                            onToggleBailii = viewModel::setBailiiAndTna,
                            onToggleLegislation = viewModel::setLegislationGovUk,
                            onToggleCommentary = viewModel::setOpenAccessCommentary,
                            onToggleUkOfficial = viewModel::setUkOfficialDatabases,
                            onSetPointInTimeDate = viewModel::setPointInTimeDate,
                            onToggleDeepAnalysisPro = viewModel::setDeepAnalysisPro,
                            onToggleTwoStepIssueSpotter = viewModel::setTwoStepIssueSpotter,
                            onOpenSkillsDialog = {
                                coroutineScope.launch { drawerState.close() }
                                showSkillsModal = true
                            }
                        )
                    }
                }
            ) {
                mainWorkspaceContent(true)
            }
        }
    }
}

@Composable
private fun QuickWorkspaceRibbon(
    config: WorkspaceConfig,
    byok: ByokSettings,
    firebaseAvailable: Boolean,
    localCorpusCount: Int,
    showConfigureAction: Boolean,
    onOpenControls: () -> Unit,
    onOpenPlaybooks: () -> Unit,
    onOpenLocalCorpus: () -> Unit,
    onOpenPointInTime: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val failoverChain = byok.buildEfficiencyFailoverChain()
    val engineLabel = when {
        byok.autoFailoverEnabled && failoverChain.size > 1 ->
            "Failover (${failoverChain.size} · ${failoverChain.first().label})"
        byok.isOpenAiCompatibleActive -> "Local · ${byok.openAiModel}"
        byok.isByokActive -> "Google AI BYOK"
        failoverChain.isNotEmpty() -> failoverChain.first().label
        firebaseAvailable -> "Built-in Gemini"
        else -> "Setup Engine (⚙)"
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (showConfigureAction) {
            val modeSummary = listOfNotNull(
                config.researchMode.shortLabel,
                config.jurisdictionScope.shortLabel,
                "2-Step".takeIf { config.twoStepIssueSpotter }
            ).joinToString(" · ")
            QuickRibbonPill(
                label = modeSummary,
                icon = Icons.Default.Tune,
                highlighted = config.twoStepIssueSpotter,
                onClick = onOpenControls
            )
        }
        QuickRibbonPill(
            label = config.activeLensLabel,
            icon = Icons.Default.Extension,
            highlighted = config.activeSkillName.isNotBlank() ||
                config.playbook != com.example.model.LegalPlaybook.GENERAL_RESEARCH,
            onClick = onOpenPlaybooks
        )
        QuickRibbonPill(
            label = if (byok.prioritiseLocalCorpus) {
                "Vault Priority ($localCorpusCount)"
            } else {
                "Vault ($localCorpusCount)"
            },
            icon = Icons.Default.LibraryBooks,
            highlighted = localCorpusCount > 0 && byok.prioritiseLocalCorpus,
            onClick = onOpenLocalCorpus
        )
        QuickRibbonPill(
            label = if (config.pointInTimeDate.isNotBlank()) {
                "As at ${config.pointInTimeDate}"
            } else {
                "Statutes: Current"
            },
            icon = Icons.Default.HistoryEdu,
            highlighted = config.pointInTimeDate.isNotBlank(),
            onClick = onOpenPointInTime
        )
        QuickRibbonPill(
            label = engineLabel,
            icon = Icons.Default.Settings,
            highlighted = !firebaseAvailable && failoverChain.isEmpty(),
            onClick = onOpenSettings
        )
    }
}

@Composable
private fun QuickRibbonPill(
    label: String,
    icon: ImageVector,
    highlighted: Boolean,
    onClick: () -> Unit
) {
    Surface(
        color = if (highlighted) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surface
        },
        border = BorderStroke(
            1.dp,
            if (highlighted) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
            else MaterialTheme.colorScheme.outlineVariant
        ),
        shape = MaterialTheme.shapes.small,
        modifier = Modifier
            .heightIn(min = 40.dp)
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (highlighted) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(15.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = if (highlighted) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                maxLines = 1
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PointInTimeDateDialog(
    currentDate: String,
    onApply: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var draft by rememberSaveable(currentDate) { mutableStateOf(currentDate) }
    val cleanDraft = draft.trim()
    val valid = cleanDraft.isEmpty() || Regex("^\\d{4}-\\d{2}-\\d{2}$").matches(cleanDraft)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Point-in-Time Statutes") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Inspect UK & Welsh statutes as in force on a specific historical date via legislation.gov.uk/{YYYY-MM-DD}/data.xml (0 AI tokens).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it.take(10) },
                    label = { Text("Snapshot Date (YYYY-MM-DD)") },
                    placeholder = { Text("Leave blank for current law") },
                    singleLine = true,
                    isError = !valid,
                    modifier = Modifier.fillMaxWidth()
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    AssistChip(onClick = { draft = "" }, label = { Text("Current") })
                    AssistChip(onClick = { draft = "2020-01-31" }, label = { Text("2020-01-31 (Brexit)") })
                    AssistChip(onClick = { draft = "2015-10-01" }, label = { Text("2015-10-01 (CRA)") })
                    AssistChip(onClick = { draft = "2022-12-01" }, label = { Text("2022-12-01 (Wales)") })
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { if (valid) onApply(cleanDraft) },
                enabled = valid
            ) {
                Text("Apply")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun QuickCitatorLookupDialog(
    state: CitatorUiState?,
    onLookup: (String) -> Unit,
    onOpenUrl: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var draft by rememberSaveable { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Good-Law Citator (0 Tokens)") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Check subsequent applied, distinguished, or adverse rulings across your Local Vault and TNA Find Case Law (2001–Present) using zero AI tokens.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    label = { Text("Case Name or Neutral Citation") },
                    placeholder = { Text("e.g. [2015] UKSC 11 or Donoghue v Stevenson") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("quick_citator_input")
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    AssistChip(
                        onClick = {
                            draft = "[2015] UKSC 11"
                            onLookup("[2015] UKSC 11")
                        },
                        label = { Text("[2015] UKSC 11") }
                    )
                    AssistChip(
                        onClick = {
                            draft = "[2016] UKSC 33"
                            onLookup("[2016] UKSC 33")
                        },
                        label = { Text("[2016] UKSC 33") }
                    )
                    AssistChip(
                        onClick = {
                            draft = "Donoghue v Stevenson"
                            onLookup("Donoghue v Stevenson")
                        },
                        label = { Text("Donoghue v Stevenson") }
                    )
                }
                Button(
                    onClick = { onLookup(draft) },
                    enabled = draft.isNotBlank() && state !is CitatorUiState.Loading,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("quick_citator_run_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Verified,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Check Good Law")
                }
                if (state != null) {
                    CaseCitatorPanel(
                        state = state,
                        onOpenUrl = onOpenUrl
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close")
            }
        }
    )
}

@Composable
private fun QueryInputCard(
    queryText: String,
    isRunning: Boolean,
    sampleScenarios: List<SampleLegalScenario>,
    onQueryChange: (String) -> Unit,
    onSelectScenario: (SampleLegalScenario) -> Unit,
    onLoadDocument: () -> Unit,
    onSubmit: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 2.dp,
        shadowElevation = 2.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shape = MaterialTheme.shapes.large
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Legal Research Query",
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.primary
                )
                if (queryText.isNotBlank() && !isRunning) {
                    TextButton(onClick = { onQueryChange("") }) {
                        Text("Clear")
                    }
                }
            }

            OutlinedTextField(
                value = queryText,
                onValueChange = onQueryChange,
                label = { Text(stringResource(R.string.query_input_label)) },
                placeholder = { Text(stringResource(R.string.query_input_placeholder)) },
                minLines = 3,
                maxLines = 8,
                shape = MaterialTheme.shapes.medium,
                trailingIcon = {
                    if (queryText.isNotEmpty() && !isRunning) {
                        IconButton(onClick = { onQueryChange("") }) {
                            Icon(
                                imageVector = Icons.Default.Clear,
                                contentDescription = stringResource(R.string.cd_clear_query)
                            )
                        }
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("query_input_field")
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                sampleScenarios.forEachIndexed { idx, scenario ->
                    AssistChip(
                        onClick = { onSelectScenario(scenario) },
                        label = {
                            Text(
                                text = scenario.title,
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Outlined.AutoAwesome,
                                contentDescription = null,
                                modifier = Modifier.size(15.dp)
                            )
                        },
                        modifier = Modifier.testTag("sample_scenario_$idx")
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = onLoadDocument,
                    enabled = !isRunning,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("load_contract_doc_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.FileOpen,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Load Doc", maxLines = 1)
                }
                Button(
                    onClick = onSubmit,
                    enabled = !isRunning && queryText.isNotBlank(),
                    shape = MaterialTheme.shapes.medium,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("research_authorities_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.action_research_authorities),
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun WelcomeWorkstationCard(
    config: WorkspaceConfig,
    localCorpusCount: Int,
    prioritiseLocalCorpus: Boolean,
    onOpenLocalCorpus: () -> Unit,
    onToggleBailiiAndTna: () -> Unit,
    onToggleUkOfficialDatabases: () -> Unit,
    onOpenQuickCitator: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shape = MaterialTheme.shapes.large
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "Zero-Token & Live UK Legal Workstation",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Tap any tile to toggle live UK sources, search your offline vault, or run a 0-token Good-Law Citator check.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                CapabilityTile(
                    icon = Icons.Default.LibraryBooks,
                    title = "Local Vault First",
                    detail = "Searches offline Open Corpora & SQLite FTS4 first (0 tokens).",
                    statusBadge = when {
                        localCorpusCount > 0 && prioritiseLocalCorpus -> "$localCorpusCount · Priority"
                        localCorpusCount > 0 -> "$localCorpusCount saved"
                        else -> "Open Vault"
                    },
                    selected = localCorpusCount > 0 && prioritiseLocalCorpus,
                    onClick = onOpenLocalCorpus,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("workstation_tile_local_vault")
                )
                CapabilityTile(
                    icon = Icons.Default.Balance,
                    title = "TNA · Tribunals · BAILII",
                    detail = "2001–present TNA, GOV.UK Tribunals, Judiciary & BAILII lineage.",
                    statusBadge = if (config.sourceToggles.bailiiAndTna) "Selected" else "Off",
                    selected = config.sourceToggles.bailiiAndTna,
                    onClick = onToggleBailiiAndTna,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("workstation_tile_tna_bailii")
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                CapabilityTile(
                    icon = Icons.Default.AccountBalance,
                    title = "HMRC · Hansard · Gazette",
                    detail = "HMRC manuals, full modern Hansard (debates & written statements) & Point-in-Time Acts.",
                    statusBadge = if (config.sourceToggles.ukOfficialDatabases) "Selected" else "Off",
                    selected = config.sourceToggles.ukOfficialDatabases,
                    onClick = onToggleUkOfficialDatabases,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("workstation_tile_uk_official")
                )
                CapabilityTile(
                    icon = Icons.Default.Verified,
                    title = "Good-Law Citator",
                    detail = "1-tap local & live TNA reverse-citation checks on any authority.",
                    statusBadge = "Lookup ↗",
                    selected = false,
                    onClick = onOpenQuickCitator,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("workstation_tile_good_law_citator")
                )
            }
        }
    }
}

@Composable
private fun CapabilityTile(
    icon: ImageVector,
    title: String,
    detail: String,
    statusBadge: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        modifier = modifier.heightIn(min = 48.dp),
        color = if (selected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
        },
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)
            } else {
                MaterialTheme.colorScheme.outlineVariant
            }
        ),
        shape = MaterialTheme.shapes.medium
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Surface(
                    color = if (selected) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.surface
                    },
                    shape = MaterialTheme.shapes.extraSmall,
                    border = if (selected) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        if (selected) {
                            Icon(
                                imageVector = Icons.Default.CheckCircle,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(11.dp)
                            )
                        }
                        Text(
                            text = statusBadge,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (selected) {
                                MaterialTheme.colorScheme.onPrimary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }
                }
            }
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = detail,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ErrorBannerCard(
    message: String,
    onRetry: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenLocalCorpus: () -> Unit,
    onManageSpendCap: () -> Unit
) {
    val lower = message.lowercase()
    val isOfflineOrDns = "unable to resolve host" in lower || "no address associated" in lower ||
        "appears offline" in lower || "offline or dns" in lower || "network is unreachable" in lower
    val isQuotaOrCap = !isOfflineOrDns && (
        "spending cap" in lower || "quota" in lower || "limits or failed" in lower || "no ai api key" in lower
        )
    val showsSpendLink = "spending cap" in lower || "ai.studio/spend" in lower

    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = CautionCitatorBg,
        border = BorderStroke(1.dp, CautionCitatorBorder),
        shape = MaterialTheme.shapes.medium
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = when {
                    isOfflineOrDns -> "AI Providers Unreachable (Offline / DNS Error)"
                    isQuotaOrCap -> "AI Synthesis Paused (Quota / Cap Reached)"
                    else -> "Research Error"
                },
                style = MaterialTheme.typography.titleMedium,
                color = CautionCitatorFg
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = CautionCitatorFg
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onOpenSettings,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("error_add_free_key_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Settings,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Add Free Key / Ollama (⚙)")
                }
                if (showsSpendLink) {
                    OutlinedButton(
                        onClick = onManageSpendCap,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("error_manage_spend_cap_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Manage Spend Cap")
                    }
                }
                OutlinedButton(
                    onClick = onOpenLocalCorpus,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("error_open_corpora_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.LibraryBooks,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Corpora Vault")
                }
                OutlinedButton(
                    onClick = onRetry,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("error_retry_research_button")
                ) {
                    Text("Retry")
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ZeroTokenFeedFallbackCard(
    hits: List<FederatedFeedEntry>,
    onCopyCitation: (String) -> Unit,
    onOpenCorpus: () -> Unit
) {
    val context = LocalContext.current
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("zero_token_feed_fallback_card"),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        shape = MaterialTheme.shapes.medium
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "0-Token Retrieved Authorities (${hits.size})",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "Retrieved directly from your Local Open Corpora & live UK/EU official feeds with zero AI tokens.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                OutlinedButton(
                    onClick = onOpenCorpus,
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Vault")
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            hits.take(12).forEach { entry ->
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    shape = MaterialTheme.shapes.small
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Surface(
                                color = MaterialTheme.colorScheme.primaryContainer,
                                shape = MaterialTheme.shapes.extraSmall
                            ) {
                                Text(
                                    text = entry.sweepSource,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                            if (entry.publishedOrUpdated.isNotBlank()) {
                                Surface(
                                    color = MaterialTheme.colorScheme.surface,
                                    shape = MaterialTheme.shapes.extraSmall
                                ) {
                                    Text(
                                        text = entry.publishedOrUpdated,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }
                        Text(
                            text = entry.title,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold
                        )
                        if (entry.summary.isNotBlank()) {
                            Text(
                                text = entry.summary,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 4,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (entry.url.startsWith("http", ignoreCase = true)) {
                                OutlinedButton(
                                    onClick = { openVerifiedUrl(context, entry.url) },
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Open Source")
                                }
                            }
                            OutlinedButton(
                                onClick = {
                                    val copyText = listOfNotNull(
                                        entry.title,
                                        entry.url.takeIf { it.isNotBlank() }
                                    ).joinToString(" — ")
                                    onCopyCitation(copyText)
                                },
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.ContentCopy,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Copy")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TabbedResearchOutput(
    result: LegalResearchResult,
    selectedTabIndex: Int,
    citatorStates: Map<String, CitatorUiState>,
    citatorKeyFor: (CaseAuthority) -> String,
    onCheckGoodLaw: (CaseAuthority) -> Unit,
    pointInTimeDate: String,
    pointInTimeStates: Map<String, PointInTimeLookupState>,
    onLookupStatuteAtDate: (statuteUrl: String, date: String) -> Unit,
    onOpenPointInTimeDialog: () -> Unit,
    onSelectTab: (Int) -> Unit,
    onRefreshLive: () -> Unit,
    onCopyOscola: (String) -> Unit,
    onCopyText: (String, String) -> Unit,
    onCopyAllOscola: () -> Unit,
    onDownloadMarkdown: () -> Unit,
    onEnableBailii: () -> Unit,
    onEnableLegislation: () -> Unit,
    onEnableCommentary: () -> Unit
) {
    val tabTitles = listOf(
        "Analysis",
        "Authorities (${result.cases.size})",
        "Legislation (${result.statutes.size})",
        "Commentary (${result.commentary.size})",
        "OSCOLA"
    )

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceVariant,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            shape = MaterialTheme.shapes.medium
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                tabTitles.forEachIndexed { index, title ->
                    val selected = selectedTabIndex == index
                    Surface(
                        color = if (selected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.surface
                        },
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clickable { onSelectTab(index) }
                            .testTag("output_tab_$index")
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                        ) {
                            Text(
                                text = title,
                                style = MaterialTheme.typography.labelLarge,
                                color = if (selected) {
                                    MaterialTheme.colorScheme.onPrimary
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }

        when (selectedTabIndex) {
            0 -> StructuredAnalysisTab(
                result = result,
                onRefreshLive = onRefreshLive
            )
            1 -> HierarchicalAuthoritiesTab(
                result = result,
                onCopyOscola = { citation -> onCopyOscola(stripOscolaMarkdown(citation)) },
                onEnableBailii = onEnableBailii,
                citatorStates = citatorStates,
                citatorKeyFor = citatorKeyFor,
                onCheckGoodLaw = onCheckGoodLaw
            )
            2 -> ApplicableLegislationTab(
                result = result,
                onCopyOscola = { citation -> onCopyOscola(stripOscolaMarkdown(citation)) },
                onEnableLegislation = onEnableLegislation,
                pointInTimeDate = pointInTimeDate,
                pointInTimeStates = pointInTimeStates,
                onLookupStatuteAtDate = onLookupStatuteAtDate,
                onOpenPointInTimeDialog = onOpenPointInTimeDialog
            )
            3 -> CommentaryTab(
                result = result,
                onCopyOscola = { citation -> onCopyOscola(stripOscolaMarkdown(citation)) },
                onEnableCommentary = onEnableCommentary
            )
            4 -> OscolaTablesTab(
                result = result,
                onCopyText = onCopyText,
                onCopyAll = onCopyAllOscola,
                onDownloadMarkdown = onDownloadMarkdown
            )
        }
    }
}
