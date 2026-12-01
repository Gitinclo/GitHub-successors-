package com.example.ui

import android.app.Application
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Difference
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.navArgument
import com.example.core.signOutUser
import com.example.ui.components.TelemetryPill
import com.example.ui.navigation.KestrelRoutes
import com.example.ui.navigation.TopLevelDestination
import com.example.ui.navigation.rememberNavigationManager
import com.example.ui.screens.AgentsMcpScreen
import com.example.ui.screens.AssetVaultScreen
import com.example.ui.screens.CodeEditorScreen
import com.example.ui.screens.DiffViewerScreen
import com.example.ui.screens.FederationSyncSheet
import com.example.ui.screens.PreviewConsoleScreen
import com.example.ui.screens.ReposScreen
import com.example.ui.screens.StacksScreen
import com.example.ui.theme.LocalKestrelColors
import com.example.viewmodel.CloudDataState
import com.example.viewmodel.KestrelViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.auth

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun KestrelApp(
    currentUserId: String,
    onSignedOut: () -> Unit
) {
    val context = LocalContext.current
    val application = context.applicationContext as Application
    val viewModel: KestrelViewModel = viewModel(
        key = currentUserId,
        factory = KestrelViewModel.Factory(application, currentUserId)
    )

    val prefs by viewModel.prefsState.collectAsStateWithLifecycle()
    val reposState by viewModel.repositoriesState.collectAsStateWithLifecycle()
    val diffsState by viewModel.diffsState.collectAsStateWithLifecycle()
    val assetsState by viewModel.assetsState.collectAsStateWithLifecycle()
    val threadsState by viewModel.threadsState.collectAsStateWithLifecycle()
    val remotesState by viewModel.remotesState.collectAsStateWithLifecycle()
    val cachedFiles by viewModel.cachedFiles.collectAsStateWithLifecycle()
    val indexedSymbols by viewModel.indexedSymbols.collectAsStateWithLifecycle()
    val pendingOps by viewModel.pendingSyncOps.collectAsStateWithLifecycle()
    val totalCachedFiles by viewModel.totalCachedFiles.collectAsStateWithLifecycle()
    val activePersona by viewModel.activePersona.collectAsStateWithLifecycle()
    val aiStreamState by viewModel.aiStreamState.collectAsStateWithLifecycle()
    val githubState by viewModel.githubImportState.collectAsStateWithLifecycle()
    val vaultState by viewModel.assetVaultState.collectAsStateWithLifecycle()
    val snackbarMessage by viewModel.snackbarMessage.collectAsStateWithLifecycle()
    val busyDiffId by viewModel.busyDiffId.collectAsStateWithLifecycle()
    val selectedFile by viewModel.selectedFileContent.collectAsStateWithLifecycle()
    val isLoadingFile by viewModel.isLoadingFile.collectAsStateWithLifecycle()
    val editorAiState by viewModel.editorAiAssistState.collectAsStateWithLifecycle()
    val consoleLogs by viewModel.consoleLogs.collectAsStateWithLifecycle()
    val cdcAssetVersions by viewModel.cdcAssetVersions.collectAsStateWithLifecycle()
    val cdcLocalStats by viewModel.cdcLocalStats.collectAsStateWithLifecycle()
    val agentMemories by viewModel.agentMemories.collectAsStateWithLifecycle()
    val mcpTools by viewModel.mcpTools.collectAsStateWithLifecycle()
    val lastMcpProbe by viewModel.lastMcpProbe.collectAsStateWithLifecycle()
    val gitSyncState by viewModel.gitSyncState.collectAsStateWithLifecycle()

    val repos = (reposState as? CloudDataState.Success)?.data.orEmpty()
    val activeRepo = remember(repos, prefs.selectedRepoId) {
        repos.firstOrNull { it.id == prefs.selectedRepoId } ?: repos.firstOrNull()
    }

    LaunchedEffect(activeRepo?.id) {
        val id = activeRepo?.id.orEmpty()
        if (id.isNotBlank()) {
            viewModel.refreshGitStatusForRepo(id)
        }
    }

    val navigationManager = rememberNavigationManager()
    val navBackStackEntry by navigationManager.navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route
    val activeTopLevel = navigationManager.activeTopLevelFor(currentRoute)
    val isSubScreen = navigationManager.isDedicatedConsoleOrDiffRoute(currentRoute)
    val currentBaseRoute = navigationManager.baseRouteOf(currentRoute)

    val visibleDestinations = remember(prefs.showVaultModule) {
        if (prefs.showVaultModule) TopLevelDestination.entries
        else TopLevelDestination.entries.filter { it != TopLevelDestination.VAULT }
    }

    var showFederationSheet by remember { mutableStateOf(false) }

    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val kestrel = LocalKestrelColors.current

    LaunchedEffect(snackbarMessage) {
        if (!snackbarMessage.isNullOrBlank()) {
            snackbarHostState.showSnackbar(snackbarMessage!!)
            viewModel.clearSnackbar()
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isExpanded = maxWidth >= 840.dp
        val useRail = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            containerColor = MaterialTheme.colorScheme.background,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface,
                        titleContentColor = MaterialTheme.colorScheme.onSurface
                    ),
                    navigationIcon = {
                        if (isSubScreen) {
                            IconButton(
                                onClick = { navigationManager.navigateBack() },
                                modifier = Modifier.testTag("nav_back_button")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                    contentDescription = "Navigate back",
                                    tint = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    },
                    title = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = navigationManager.titleForRoute(currentRoute),
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (activeRepo != null && !isSubScreen) {
                                TelemetryPill(
                                    text = activeRepo.fullName.substringAfterLast("/"),
                                    accentColor = kestrel.cyan,
                                    containerColor = kestrel.cyanContainer
                                )
                            }
                        }
                    },
                    actions = {
                        // Quick jump to Diff Viewer via NavigationManager
                        IconButton(
                            onClick = { navigationManager.openDiffViewer() },
                            modifier = Modifier.testTag("topbar_open_diff_viewer_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Difference,
                                contentDescription = "Open Diff Viewer",
                                tint = if (currentBaseRoute == KestrelRoutes.DIFF_VIEWER_BASE) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    kestrel.textMuted
                                }
                            )
                        }

                        // Quick jump to Preview Console via NavigationManager
                        IconButton(
                            onClick = { navigationManager.openPreviewConsole() },
                            modifier = Modifier.testTag("topbar_open_preview_console_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Terminal,
                                contentDescription = "Open Preview Console",
                                tint = if (currentBaseRoute == KestrelRoutes.PREVIEW_CONSOLE_BASE) {
                                    kestrel.cyan
                                } else {
                                    kestrel.textMuted
                                }
                            )
                        }

                        if (prefs.showFederationBadges && useRail) {
                            TelemetryPill(
                                text = if (prefs.offlineDraftMode) "OFFLINE (${pendingOps.size})" else "SYNCED",
                                accentColor = if (prefs.offlineDraftMode) kestrel.amber else kestrel.emerald,
                                containerColor = if (prefs.offlineDraftMode) kestrel.amberContainer else kestrel.emeraldContainer,
                                icon = if (prefs.offlineDraftMode) Icons.Rounded.CloudOff else Icons.Rounded.CloudDone
                            )
                        }

                        IconButton(
                            onClick = { showFederationSheet = true },
                            modifier = Modifier.testTag("open_federation_hub_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Hub,
                                contentDescription = "Open Federation and Sync Hub",
                                tint = if (prefs.offlineDraftMode) kestrel.amber else MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                )
            },
            bottomBar = {
                if (!useRail) {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surface,
                        tonalElevation = 0.dp
                    ) {
                        visibleDestinations.forEach { dest ->
                            val selected = activeTopLevel == dest
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navigationManager.navigateToTopLevel(dest) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = dest.label,
                                        modifier = Modifier.size(22.dp)
                                    )
                                },
                                label = {
                                    Text(
                                        text = dest.label,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.primary,
                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                    indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                    unselectedIconColor = kestrel.textMuted,
                                    unselectedTextColor = kestrel.textMuted
                                ),
                                modifier = Modifier.testTag("nav_${dest.baseRoute}")
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useRail) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface
                    ) {
                        visibleDestinations.forEach { dest ->
                            val selected = activeTopLevel == dest
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigationManager.navigateToTopLevel(dest) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = dest.label
                                    )
                                },
                                label = { Text(dest.label) },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.primary,
                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                    indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                    unselectedIconColor = kestrel.textMuted,
                                    unselectedTextColor = kestrel.textMuted
                                ),
                                modifier = Modifier.testTag("rail_${dest.baseRoute}")
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background)
                ) {
                    NavHost(
                        navController = navigationManager.navController,
                        startDestination = KestrelRoutes.STACKS,
                        enterTransition = { fadeIn(animationSpec = tween(180)) },
                        exitTransition = { fadeOut(animationSpec = tween(140)) },
                        popEnterTransition = { EnterTransition.None },
                        popExitTransition = { ExitTransition.None },
                        modifier = Modifier.fillMaxSize()
                    ) {
                        composable(KestrelRoutes.STACKS) {
                            StacksScreen(
                                diffsState = diffsState,
                                activeRepo = activeRepo,
                                showPreviewModule = prefs.showPreviewModule,
                                busyDiffId = busyDiffId,
                                isExpandedWidth = isExpanded,
                                onCreateDiff = { stackId, parentId, title, summary, layer, branch, patch ->
                                    viewModel.createStackedDiff(
                                        repoId = activeRepo?.id.orEmpty(),
                                        stackId = stackId,
                                        parentDiffId = parentId,
                                        title = title,
                                        summary = summary,
                                        layerTag = layer,
                                        branchName = branch,
                                        rawPatch = patch
                                    )
                                },
                                onCascadeRebase = { viewModel.runCascadingRebase(it) },
                                onBottomUpMerge = { viewModel.mergeBottomUp(it) },
                                onRunAiReview = { viewModel.runAiAstReview(it) },
                                onLaunchPreview = { viewModel.launchEphemeralPreview(it) },
                                onOpenDiffViewer = { diffId -> navigationManager.openDiffViewer(diffId) },
                                onOpenPreviewConsole = { diffId -> navigationManager.openPreviewConsole(diffId) },
                                onNavigateToRepos = { navigationManager.openRepos() }
                            )
                        }

                        composable(KestrelRoutes.REPOS) {
                            ReposScreen(
                                reposState = reposState,
                                activeRepo = activeRepo,
                                cachedFiles = cachedFiles,
                                indexedSymbols = indexedSymbols,
                                isLoadingFile = isLoadingFile,
                                githubState = githubState,
                                gitSyncState = gitSyncState,
                                onSelectRepo = { viewModel.selectRepository(it) },
                                onCreateNativeRepo = { name, desc, lang, branch ->
                                    viewModel.createNativeRepository(name, desc, lang, branch)
                                },
                                onSearchGitHub = { viewModel.searchPublicGitHubRepos(it) },
                                onImportGitHubRepo = { viewModel.importPublicGitHubRepo(it) },
                                onCloneGitRemote = { url, branch, user, token ->
                                    viewModel.cloneGitRemoteRepo(url, branch, user, token)
                                },
                                onInitLocalGit = { viewModel.initLocalGitForActiveRepo() },
                                onPullGitRemote = { viewModel.pullActiveGitRepo() },
                                onCommitAndPushGit = { msg, remoteUrl, user, token, push ->
                                    viewModel.commitAndPushActiveGitRepo(msg, remoteUrl, user, token, push)
                                },
                                onCheckoutGitBranch = { branch, createNew ->
                                    viewModel.checkoutActiveGitBranch(branch, createNew)
                                },
                                onOpenFileInEditor = { repo, file ->
                                    viewModel.openCachedOrRemoteFile(repo, file) { ready ->
                                        navigationManager.openCodeEditor(ready.fileKey)
                                    }
                                },
                                onOpenCodeEditor = { navigationManager.openCodeEditor() },
                                onScaffoldPhase1 = { repoId ->
                                    viewModel.scaffoldPhase1MonorepoFiles(repoId)
                                },
                                onImportPrAsDiff = { repo, pr -> viewModel.importGitHubPrAsStackedDiff(repo, pr) },
                                onToggleRepoModules = { repo, mcp, preview, vault ->
                                    viewModel.toggleRepoModules(repo, mcp, preview, vault)
                                }
                            )
                        }

                        composable(
                            route = KestrelRoutes.CODE_EDITOR,
                            arguments = listOf(
                                navArgument(KestrelRoutes.ARG_FILE_KEY) {
                                    type = NavType.StringType
                                    nullable = true
                                    defaultValue = null
                                }
                            )
                        ) { entry ->
                            val fileKey = KestrelRoutes.decodeArg(
                                entry.arguments?.getString(KestrelRoutes.ARG_FILE_KEY)
                            )
                            CodeEditorScreen(
                                activeRepo = activeRepo,
                                cachedFiles = cachedFiles,
                                initialFileKey = fileKey,
                                selectedFileFromVm = selectedFile,
                                isLoadingFile = isLoadingFile,
                                editorAiState = editorAiState,
                                mcpTools = mcpTools,
                                lastMcpProbe = lastMcpProbe,
                                agentMemories = agentMemories,
                                gitSyncState = gitSyncState,
                                onRequestOpenFile = { repo, file ->
                                    viewModel.openCachedOrRemoteFile(repo, file)
                                },
                                onSaveFile = { repoId, path, content ->
                                    viewModel.saveEditedFileAndIndex(repoId, path, content)
                                },
                                onCreateNewFile = { repoId, path, content, onCreated ->
                                    viewModel.createNewEditorFile(repoId, path, content, onCreated)
                                },
                                onScaffoldPhase1 = { repoId, onDone ->
                                    viewModel.scaffoldPhase1MonorepoFiles(repoId, onDone)
                                },
                                onScaffoldDocsSuite = { repoId, categories, onDone ->
                                    viewModel.scaffoldRepoDocsSuite(repoId, categories, onDone)
                                },
                                onInitLocalGit = { viewModel.initLocalGitForActiveRepo() },
                                onPullGitRemote = { viewModel.pullActiveGitRepo() },
                                onCommitAndPushGit = { msg, remoteUrl, user, token, push ->
                                    viewModel.commitAndPushActiveGitRepo(msg, remoteUrl, user, token, push)
                                },
                                onCommitAsStackedDiff = { repoId, path, before, after, title, layer, onCommitted ->
                                    viewModel.commitEditorFileAsStackedDiff(
                                        repoId = repoId,
                                        filePath = path,
                                        originalContent = before,
                                        editedContent = after,
                                        commitTitle = title,
                                        layerTag = layer,
                                        onCommitted = onCommitted
                                    )
                                },
                                onRunAiAssist = { path, code, baseline, persona, multiAgent, instruction ->
                                    viewModel.runEditorAiAssist(
                                        filePath = path,
                                        codeContent = code,
                                        instruction = instruction,
                                        baselineContent = baseline,
                                        persona = persona,
                                        multiAgentPipeline = multiAgent
                                    )
                                },
                                onClearAiAssist = { viewModel.clearEditorAiAssist() },
                                onToggleMcpTool = { viewModel.toggleMcpTool(it) },
                                onProbeMcpTool = { uri, path, content, baseline ->
                                    viewModel.probeMcpTool(uri, path, content, baseline)
                                },
                                onSaveAgentMemory = { title, content, memType, fileCtx ->
                                    viewModel.saveAgentMemory(title, content, memType, fileCtx)
                                },
                                onTogglePinMemory = { viewModel.toggleAgentMemoryPin(it) },
                                onDeleteMemory = { viewModel.deleteAgentMemory(it) },
                                onOpenDiffViewer = { diffId -> navigationManager.openDiffViewer(diffId) },
                                onNavigateToRepos = { navigationManager.openRepos() }
                            )
                        }

                        composable(
                            route = KestrelRoutes.DIFF_VIEWER,
                            arguments = listOf(
                                navArgument(KestrelRoutes.ARG_DIFF_ID) {
                                    type = NavType.StringType
                                    nullable = true
                                    defaultValue = null
                                }
                            )
                        ) { entry ->
                            val diffId = KestrelRoutes.decodeArg(
                                entry.arguments?.getString(KestrelRoutes.ARG_DIFF_ID)
                            )
                            DiffViewerScreen(
                                diffsState = diffsState,
                                activeRepo = activeRepo,
                                initialDiffId = diffId,
                                busyDiffId = busyDiffId,
                                onRunAiReview = { viewModel.runAiAstReview(it) },
                                onCascadeRebase = { viewModel.runCascadingRebase(it) },
                                onBottomUpMerge = { viewModel.mergeBottomUp(it) },
                                onChainChildDiff = { stackId, parentId, title, summary, layer, branch, patch ->
                                    viewModel.createStackedDiff(
                                        repoId = activeRepo?.id.orEmpty(),
                                        stackId = stackId,
                                        parentDiffId = parentId,
                                        title = title,
                                        summary = summary,
                                        layerTag = layer,
                                        branchName = branch,
                                        rawPatch = patch
                                    )
                                },
                                onOpenPreviewConsole = { id -> navigationManager.openPreviewConsole(id) },
                                onOpenCodeEditor = { navigationManager.openCodeEditor() },
                                onNavigateToStacks = { navigationManager.openStacks() }
                            )
                        }

                        composable(
                            route = KestrelRoutes.PREVIEW_CONSOLE,
                            arguments = listOf(
                                navArgument(KestrelRoutes.ARG_DIFF_ID) {
                                    type = NavType.StringType
                                    nullable = true
                                    defaultValue = null
                                }
                            )
                        ) { entry ->
                            val diffId = KestrelRoutes.decodeArg(
                                entry.arguments?.getString(KestrelRoutes.ARG_DIFF_ID)
                            )
                            PreviewConsoleScreen(
                                activeRepo = activeRepo,
                                diffsState = diffsState,
                                assetsState = assetsState,
                                threadsState = threadsState,
                                consoleLogs = consoleLogs,
                                initialDiffId = diffId,
                                busyDiffId = busyDiffId,
                                onLaunchPreview = { viewModel.launchEphemeralPreview(it) },
                                onOpenDiffViewer = { id -> navigationManager.openDiffViewer(id) },
                                onClearLogs = { viewModel.clearConsoleLogs() }
                            )
                        }

                        composable(KestrelRoutes.AGENTS) {
                            AgentsMcpScreen(
                                activeRepo = activeRepo,
                                symbolCount = indexedSymbols.size,
                                cachedFileCount = cachedFiles.size,
                                activePersona = activePersona,
                                aiStreamState = aiStreamState,
                                threadsState = threadsState,
                                mcpTools = mcpTools,
                                lastMcpProbe = lastMcpProbe,
                                agentMemories = agentMemories,
                                onSelectPersona = { viewModel.selectAgentPersona(it) },
                                onRunPrompt = { prompt, propose, multiAgent ->
                                    viewModel.runMultiAgentPrompt(prompt, propose, multiAgent)
                                },
                                onCommitProposal = { viewModel.commitAgentDiffProposal(it) },
                                onToggleMcpTool = { viewModel.toggleMcpTool(it) },
                                onProbeMcpTool = { viewModel.probeMcpTool(it) },
                                onSaveMemory = { title, content, memType ->
                                    viewModel.saveAgentMemory(title, content, memType)
                                },
                                onTogglePinMemory = { viewModel.toggleAgentMemoryPin(it) },
                                onDeleteMemory = { viewModel.deleteAgentMemory(it) }
                            )
                        }

                        composable(KestrelRoutes.VAULT) {
                            AssetVaultScreen(
                                assetsState = assetsState,
                                activeRepo = activeRepo,
                                vaultState = vaultState,
                                cdcLocalStats = cdcLocalStats,
                                cdcAssetVersions = cdcAssetVersions,
                                onIngestUri = { viewModel.ingestAssetFromUri(it) },
                                onGenerate3DMesh = { viewModel.generateAndChunk3DMeshAsset(it) },
                                onCreateIncrementalMeshVersion = { viewModel.createIncremental3DMeshVersion(it) },
                                onVerifyLocalCdcVersion = { viewModel.verifyLocalCdcVersion(it) },
                                onPreviewMesh = { viewModel.previewMeshForAsset(it) },
                                onToggleLock = { viewModel.toggleAssetLock(it) },
                                onRunAiInspection = { viewModel.runAiAssetInspection(it) },
                                onNavigateToRepos = { navigationManager.openRepos() }
                            )
                        }
                    }
                }
            }
        }
    }

    if (showFederationSheet) {
        val currentUser = Firebase.auth.currentUser
        FederationSyncSheet(
            userDisplayName = currentUser?.displayName.orEmpty(),
            userEmail = currentUser?.email.orEmpty(),
            prefs = prefs,
            totalCachedFiles = totalCachedFiles,
            pendingOps = pendingOps,
            remotesState = remotesState,
            onDismiss = { showFederationSheet = false },
            onToggleOfflineMode = { viewModel.setOfflineDraftMode(it) },
            onFlushSyncQueue = { viewModel.flushPendingSyncQueue() },
            onUpdateModules = { p, v, f -> viewModel.updateProgressiveModules(p, v, f) },
            onAddRemote = { label, url, proto -> viewModel.addFederatedRemote(label, url, proto) },
            onProbeRemote = { viewModel.probeFederatedRemote(it) },
            onDeleteRemote = { viewModel.deleteFederatedRemote(it) },
            onSignOut = {
                showFederationSheet = false
                signOutUser(credentialManager, scope) {
                    onSignedOut()
                }
            }
        )
    }
}
