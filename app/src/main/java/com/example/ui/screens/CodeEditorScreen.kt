package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Commit
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.LibraryBooks
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.core.AstDiffEngine
import com.example.core.CodeFoldingEngine
import com.example.core.RepoDocCategory
import com.example.core.RepoDocsBlueprint
import com.example.core.SymbolIndexer
import com.example.data.ai.McpToolDescriptor
import com.example.data.ai.McpToolTrace
import com.example.data.cloud.AgentPersona
import com.example.data.cloud.RepositoryDoc
import com.example.data.local.AgentMemoryEntity
import com.example.data.local.CachedFileEntity
import com.example.ui.components.AstDiffVisualTree
import com.example.ui.components.CodeFoldingControlBar
import com.example.ui.components.EmptyWorkspaceCard
import com.example.ui.components.FileTreeNavigator
import com.example.ui.components.FoldableCodeViewport
import com.example.ui.components.GitCommitPushDialog
import com.example.ui.components.McpEditorWorkspacePanel
import com.example.ui.components.SectionHeader
import com.example.ui.components.TelemetryPill
import com.example.ui.theme.LocalKestrelColors
import com.example.viewmodel.EditorAiAssistState
import com.example.viewmodel.GitSyncUiState
import java.security.MessageDigest

@Composable
fun CodeEditorScreen(
    activeRepo: RepositoryDoc?,
    cachedFiles: List<CachedFileEntity>,
    initialFileKey: String?,
    selectedFileFromVm: CachedFileEntity?,
    isLoadingFile: Boolean,
    editorAiState: EditorAiAssistState,
    mcpTools: List<McpToolDescriptor>,
    lastMcpProbe: McpToolTrace?,
    agentMemories: List<AgentMemoryEntity>,
    gitSyncState: GitSyncUiState,
    onRequestOpenFile: (RepositoryDoc, CachedFileEntity) -> Unit,
    onSaveFile: (repoId: String, filePath: String, newContent: String) -> Unit,
    onCreateNewFile: (repoId: String, filePath: String, initialContent: String, onCreated: (CachedFileEntity) -> Unit) -> Unit,
    onScaffoldPhase1: (repoId: String, onDone: (String) -> Unit) -> Unit,
    onScaffoldDocsSuite: (repoId: String, categories: Set<RepoDocCategory>, onDone: (String) -> Unit) -> Unit,
    onInitLocalGit: () -> Unit,
    onPullGitRemote: () -> Unit,
    onCommitAndPushGit: (message: String, remoteUrlOverride: String, username: String, token: String, pushToRemote: Boolean) -> Unit,
    onCommitAsStackedDiff: (
        repoId: String,
        filePath: String,
        originalContent: String,
        editedContent: String,
        title: String,
        layerTag: String,
        onCommitted: (String) -> Unit
    ) -> Unit,
    onRunAiAssist: (
        filePath: String,
        codeContent: String,
        baselineContent: String,
        persona: AgentPersona,
        multiAgentPipeline: Boolean,
        instruction: String
    ) -> Unit,
    onClearAiAssist: () -> Unit,
    onToggleMcpTool: (String) -> Unit,
    onProbeMcpTool: (uri: String, filePath: String, content: String, baseline: String) -> Unit,
    onSaveAgentMemory: (title: String, content: String, memoryType: String, fileContext: String) -> Unit,
    onTogglePinMemory: (AgentMemoryEntity) -> Unit,
    onDeleteMemory: (Long) -> Unit,
    onOpenDiffViewer: (String) -> Unit,
    onNavigateToRepos: () -> Unit
) {
    val kestrel = LocalKestrelColors.current

    var activeFileKey by remember(initialFileKey, selectedFileFromVm?.fileKey) {
        mutableStateOf(
            initialFileKey?.takeIf { it.isNotBlank() }
                ?: selectedFileFromVm?.fileKey
                ?: cachedFiles.firstOrNull()?.fileKey
        )
    }

    val activeFile = remember(activeFileKey, cachedFiles, selectedFileFromVm) {
        cachedFiles.firstOrNull { it.fileKey == activeFileKey }
            ?: selectedFileFromVm?.takeIf { it.fileKey == activeFileKey || activeFileKey == null }
            ?: cachedFiles.firstOrNull()
    }

    LaunchedEffect(activeFile?.fileKey, activeFile?.content) {
        if (activeFile != null && activeFile.content.isBlank() && activeRepo != null && activeRepo.sourceType == "GITHUB_PUBLIC") {
            onRequestOpenFile(activeRepo, activeFile)
        }
    }

    var bufferText by remember(activeFile?.fileKey) { mutableStateOf(activeFile?.content.orEmpty()) }
    var baselineContent by remember(activeFile?.fileKey) { mutableStateOf(activeFile?.content.orEmpty()) }

    LaunchedEffect(activeFile?.fileKey, activeFile?.content) {
        val loaded = activeFile?.content.orEmpty()
        if (baselineContent.isEmpty() && loaded.isNotEmpty()) {
            bufferText = loaded
            baselineContent = loaded
        }
    }

    val isDirty = bufferText != baselineContent
    val liveSymbols = remember(bufferText) { SymbolIndexer.extractSymbols(bufferText) }
    val foldableRegions = remember(bufferText, activeFile?.language) {
        CodeFoldingEngine.detectFoldableRegions(bufferText, activeFile?.language.orEmpty())
    }
    var collapsedFoldLines by remember(activeFile?.fileKey) { mutableStateOf<Set<Int>>(emptySet()) }
    var isFoldViewportActive by remember(activeFile?.fileKey) { mutableStateOf(false) }

    val bufferShaShort = remember(bufferText) {
        val digest = MessageDigest.getInstance("SHA-256").digest(bufferText.toByteArray(Charsets.UTF_8))
        digest.take(6).joinToString("") { "%02x".format(it) }
    }

    var showFileTree by remember { mutableStateOf(false) }
    var showLiveAstDiff by remember { mutableStateOf(false) }
    var showNewFileDialog by remember { mutableStateOf(false) }
    var showDocsSuiteDialog by remember { mutableStateOf(false) }
    var showCommitDialog by remember { mutableStateOf(false) }
    var showGitPushDialog by remember { mutableStateOf(false) }
    var showAiPanel by remember { mutableStateOf(false) }

    val activeGitStatus = gitSyncState.status?.takeIf { it.repoId == activeRepo?.id && it.isGitInitialized }
    val gitModifiedSet = activeGitStatus?.let { it.modifiedPaths + it.stagedPaths }.orEmpty()
    val gitUntrackedSet = activeGitStatus?.untrackedPaths.orEmpty()

    if (activeRepo == null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
            contentAlignment = Alignment.Center
        ) {
            EmptyWorkspaceCard(
                icon = Icons.Rounded.Code,
                title = "Connect a Repository to Edit Code",
                description = "Import any public GitHub repository or create a native Kestrel repository to browse hierarchical file trees, edit code, and inspect live AST diffs.",
                actionLabel = "Go to Repositories",
                onAction = onNavigateToRepos
            )
        }
        return
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val splitTreeLayout = maxWidth >= 840.dp && cachedFiles.isNotEmpty()

        Row(modifier = Modifier.fillMaxSize()) {
            // Side-by-side persistent hierarchical File Tree Navigator on tablets/foldables
            if (splitTreeLayout) {
                Box(
                    modifier = Modifier
                        .width(300.dp)
                        .fillMaxHeight()
                        .verticalScroll(rememberScrollState())
                        .padding(start = 12.dp, top = 12.dp, bottom = 12.dp)
                ) {
                    FileTreeNavigator(
                        files = cachedFiles,
                        selectedFileKey = activeFile?.fileKey,
                        onSelectFile = { file ->
                            activeFileKey = file.fileKey
                            showLiveAstDiff = false
                            if (file.content.isBlank() && activeRepo.sourceType == "GITHUB_PUBLIC") {
                                onRequestOpenFile(activeRepo, file)
                            }
                        },
                        headerTitle = "Workspace Tree",
                        gitModifiedPaths = gitModifiedSet,
                        gitUntrackedPaths = gitUntrackedSet
                    )
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxSize()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SectionHeader(
                    title = "Code Editor & Ref-CAS",
                    subtitle = activeRepo.fullName,
                    trailing = {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (!splitTreeLayout && cachedFiles.isNotEmpty()) {
                                OutlinedButton(
                                    onClick = { showFileTree = !showFileTree },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                    modifier = Modifier.testTag("editor_toggle_tree_button")
                                ) {
                                    Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(if (showFileTree) "Hide Tree" else "Files (${cachedFiles.size})")
                                }
                            }
                            OutlinedButton(
                                onClick = { showDocsSuiteDialog = true },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                modifier = Modifier.testTag("editor_docs_suite_button")
                            ) {
                                Icon(Icons.Rounded.LibraryBooks, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Docs")
                            }
                            OutlinedButton(
                                onClick = { showNewFileDialog = true },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                modifier = Modifier.testTag("editor_new_file_button")
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("New")
                            }
                        }
                    }
                )

                // Collapsible hierarchical File Tree Navigator on compact screens
                AnimatedVisibility(visible = !splitTreeLayout && showFileTree && cachedFiles.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 280.dp)
                            .verticalScroll(rememberScrollState())
                    ) {
                        FileTreeNavigator(
                            files = cachedFiles,
                            selectedFileKey = activeFile?.fileKey,
                            onSelectFile = { file ->
                                activeFileKey = file.fileKey
                                showFileTree = false
                                showLiveAstDiff = false
                                if (file.content.isBlank() && activeRepo.sourceType == "GITHUB_PUBLIC") {
                                    onRequestOpenFile(activeRepo, file)
                                }
                            },
                            headerTitle = "Hierarchical Explorer",
                            gitModifiedPaths = gitModifiedSet,
                            gitUntrackedPaths = gitUntrackedSet
                        )
                    }
                }

                if (activeFile == null) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            EmptyWorkspaceCard(
                                icon = Icons.Rounded.Description,
                                title = "No Source Files in ${activeRepo.fullName}",
                                description = "Create a new source file or scaffold the Phase 1 polyglot monorepo tree (OpenFGA, Docker Compose, Envoy, NATS, Protobuf, Go) into Room.",
                                actionLabel = "Scaffold Phase 1 Monorepo Tree",
                                onAction = {
                                    onScaffoldPhase1(activeRepo.id) { firstKey ->
                                        activeFileKey = firstKey
                                        showFileTree = true
                                    }
                                }
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = { showDocsSuiteDialog = true },
                                    modifier = Modifier.testTag("editor_empty_docs_suite_button")
                                ) {
                                    Icon(Icons.Rounded.LibraryBooks, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Docs Suite (${RepoDocsBlueprint.totalCatalogCount})")
                                }
                                OutlinedButton(
                                    onClick = { showNewFileDialog = true },
                                    modifier = Modifier.testTag("editor_empty_new_file_button")
                                ) {
                                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("New File")
                                }
                            }
                        }
                    }
                } else {
                    // Buffer telemetry strip + Editor/Live AST Diff toggle
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TelemetryPill(
                            text = activeFile.path,
                            accentColor = MaterialTheme.colorScheme.primary,
                            containerColor = MaterialTheme.colorScheme.primaryContainer
                        )
                        TelemetryPill(
                            text = if (isDirty) "MODIFIED" else "SAVED",
                            accentColor = if (isDirty) kestrel.amber else kestrel.emerald,
                            containerColor = if (isDirty) kestrel.amberContainer else kestrel.emeraldContainer
                        )
                        TelemetryPill(
                            text = "${bufferText.lines().size} lines",
                            accentColor = kestrel.cyan,
                            containerColor = kestrel.cyanContainer
                        )
                        TelemetryPill(
                            text = "sha256:$bufferShaShort",
                            accentColor = kestrel.textMuted,
                            containerColor = MaterialTheme.colorScheme.surfaceVariant
                        )
                    }

                    // Live AST Symbol Outline strip
                    AnimatedVisibility(visible = liveSymbols.isNotEmpty() && !showLiveAstDiff) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            liveSymbols.take(12).forEach { sym ->
                                TelemetryPill(
                                    text = "${sym.kind.take(3).lowercase()} ${sym.name}:${sym.lineNumber}",
                                    accentColor = kestrel.amber,
                                    containerColor = kestrel.amberContainer
                                )
                            }
                        }
                    }

                    // Code Folding Controls Bar (classes, functions, blocks, markdown sections)
                    AnimatedVisibility(visible = foldableRegions.isNotEmpty() && !showLiveAstDiff) {
                        CodeFoldingControlBar(
                            regions = foldableRegions,
                            collapsedStartLines = collapsedFoldLines,
                            isFoldViewportActive = isFoldViewportActive,
                            onToggleFoldViewport = {
                                if (isFoldViewportActive) {
                                    collapsedFoldLines = emptySet()
                                    isFoldViewportActive = false
                                } else {
                                    isFoldViewportActive = true
                                }
                            },
                            onFoldAll = {
                                collapsedFoldLines = foldableRegions.map { it.startLine }.toSet()
                                isFoldViewportActive = true
                            },
                            onExpandAll = {
                                collapsedFoldLines = emptySet()
                            },
                            onFoldByKind = { kind ->
                                val matching = foldableRegions.filter { it.kind == kind }.map { it.startLine }.toSet()
                                if (matching.isNotEmpty()) {
                                    val allAlreadyCollapsed = matching.all { it in collapsedFoldLines }
                                    collapsedFoldLines = if (allAlreadyCollapsed) {
                                        collapsedFoldLines - matching
                                    } else {
                                        collapsedFoldLines + matching
                                    }
                                    isFoldViewportActive = collapsedFoldLines.isNotEmpty()
                                }
                            }
                        )
                    }

                    // Main viewport: either live Visual AST Diff comparator OR Foldable Code Editor
                    if (showLiveAstDiff) {
                        val livePatch = remember(activeFile.path, baselineContent, bufferText) {
                            AstDiffEngine.buildUnifiedPatch(activeFile.path, baselineContent, bufferText)
                        }
                        val liveAstAnalysis = remember(livePatch) {
                            AstDiffEngine.analyzePatch(livePatch)
                        }
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            AstDiffVisualTree(analysis = liveAstAnalysis)
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(kestrel.surfaceDeep)
                                .border(
                                    width = 1.dp,
                                    color = if (isDirty) kestrel.amber.copy(alpha = 0.65f) else kestrel.borderSubtle,
                                    shape = RoundedCornerShape(12.dp)
                                )
                        ) {
                            if (isLoadingFile && bufferText.isBlank()) {
                                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(24.dp),
                                            strokeWidth = 2.dp,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        Text(
                                            text = "Fetching ${activeFile.path} into Room cache…",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = kestrel.textMuted
                                        )
                                    }
                                }
                            } else {
                                FoldableCodeViewport(
                                    bufferText = bufferText,
                                    regions = foldableRegions,
                                    collapsedStartLines = collapsedFoldLines,
                                    isFoldViewportActive = isFoldViewportActive,
                                    onBufferChange = { bufferText = it },
                                    onToggleRegion = { startLine ->
                                        val next = if (startLine in collapsedFoldLines) {
                                            collapsedFoldLines - startLine
                                        } else {
                                            collapsedFoldLines + startLine
                                        }
                                        collapsedFoldLines = next
                                        if (next.isNotEmpty()) {
                                            isFoldViewportActive = true
                                        }
                                    },
                                    onSwitchToRawEdit = {
                                        collapsedFoldLines = emptySet()
                                        isFoldViewportActive = false
                                    }
                                )
                            }
                        }
                    }

                    // Embedded Multi-Agent Gemini MCP Workspace Manager panel
                    AnimatedVisibility(visible = showAiPanel) {
                        McpEditorWorkspacePanel(
                            filePath = activeFile.path,
                            editorAiState = editorAiState,
                            mcpTools = mcpTools,
                            lastToolProbe = lastMcpProbe,
                            agentMemories = agentMemories,
                            onRunCoordinate = { persona, multiAgentPipeline, instruction ->
                                onRunAiAssist(
                                    activeFile.path,
                                    bufferText,
                                    baselineContent,
                                    persona,
                                    multiAgentPipeline,
                                    instruction
                                )
                            },
                            onToggleTool = onToggleMcpTool,
                            onProbeTool = { uri ->
                                onProbeMcpTool(uri, activeFile.path, bufferText, baselineContent)
                            },
                            onSaveMemory = { title, content, memType ->
                                onSaveAgentMemory(title, content, memType, activeFile.path)
                            },
                            onTogglePinMemory = onTogglePinMemory,
                            onDeleteMemory = onDeleteMemory,
                            onClose = {
                                showAiPanel = false
                                onClearAiAssist()
                            }
                        )
                    }

                    // Primary editor action bar
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { showLiveAstDiff = !showLiveAstDiff },
                            modifier = Modifier.testTag("editor_toggle_live_ast_diff_button")
                        ) {
                            Icon(
                                Icons.Rounded.AccountTree,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                                tint = kestrel.cyan
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(if (showLiveAstDiff) "Back to Editor" else "AST Diff", color = kestrel.cyan)
                        }

                        OutlinedButton(
                            onClick = {
                                onSaveFile(activeRepo.id, activeFile.path, bufferText)
                                baselineContent = bufferText
                            },
                            modifier = Modifier.testTag("editor_save_local_button")
                        ) {
                            Icon(Icons.Rounded.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Save Local")
                        }

                        Button(
                            onClick = { showCommitDialog = true },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            ),
                            modifier = Modifier.testTag("editor_ref_cas_commit_button")
                        ) {
                            Icon(Icons.Rounded.Commit, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Ref-CAS Commit → Diff")
                        }

                        OutlinedButton(
                            onClick = { showAiPanel = !showAiPanel },
                            modifier = Modifier.testTag("editor_toggle_ai_button")
                        ) {
                            Icon(
                                Icons.Rounded.Hub,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                                tint = kestrel.amber
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(if (showAiPanel) "Hide MCP" else "MCP Agents", color = kestrel.amber)
                        }

                        if (activeGitStatus != null) {
                            OutlinedButton(
                                onClick = onPullGitRemote,
                                enabled = !gitSyncState.isBusy,
                                modifier = Modifier.testTag("editor_git_pull_button")
                            ) {
                                Icon(Icons.Rounded.Sync, contentDescription = null, modifier = Modifier.size(16.dp), tint = kestrel.emerald)
                                Spacer(Modifier.width(4.dp))
                                Text("Pull", color = kestrel.emerald)
                            }
                            OutlinedButton(
                                onClick = {
                                    if (isDirty) {
                                        onSaveFile(activeRepo.id, activeFile.path, bufferText)
                                        baselineContent = bufferText
                                    }
                                    showGitPushDialog = true
                                },
                                enabled = !gitSyncState.isBusy,
                                modifier = Modifier.testTag("editor_git_push_button")
                            ) {
                                Text("Git Push (${activeGitStatus.dirtyCount})", color = MaterialTheme.colorScheme.primary)
                            }
                        } else {
                            OutlinedButton(
                                onClick = onInitLocalGit,
                                enabled = !gitSyncState.isBusy,
                                modifier = Modifier.testTag("editor_git_init_button")
                            ) {
                                Icon(Icons.Rounded.Sync, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Init .git")
                            }
                        }
                    }
                }
            }
        }
    }

    if (showNewFileDialog) {
        CreateEditorFileDialog(
            onDismiss = { showNewFileDialog = false },
            onCreate = { path, initialContent ->
                onCreateNewFile(activeRepo.id, path, initialContent) { created ->
                    activeFileKey = created.fileKey
                    bufferText = created.content
                    baselineContent = created.content
                    showLiveAstDiff = false
                }
                showNewFileDialog = false
            }
        )
    }

    if (showDocsSuiteDialog) {
        ScaffoldDocsSuiteDialog(
            onDismiss = { showDocsSuiteDialog = false },
            onScaffold = { selectedCategories ->
                onScaffoldDocsSuite(activeRepo.id, selectedCategories) { firstKey ->
                    activeFileKey = firstKey
                    showFileTree = true
                    showLiveAstDiff = false
                }
                showDocsSuiteDialog = false
            }
        )
    }

    if (showCommitDialog && activeFile != null) {
        RefCasCommitDialog(
            filePath = activeFile.path,
            onDismiss = { showCommitDialog = false },
            onCommit = { title, layer, openDiffAfter ->
                onCommitAsStackedDiff(
                    activeRepo.id,
                    activeFile.path,
                    baselineContent,
                    bufferText,
                    title,
                    layer
                ) { createdDiffId ->
                    baselineContent = bufferText
                    showLiveAstDiff = false
                    if (openDiffAfter) {
                        onOpenDiffViewer(createdDiffId)
                    }
                }
                showCommitDialog = false
            }
        )
    }

    if (showGitPushDialog) {
        GitCommitPushDialog(
            currentBranch = activeGitStatus?.currentBranch ?: activeRepo.defaultBranch,
            existingRemoteUrl = activeGitStatus?.remoteUrl.orEmpty().ifBlank { activeRepo.remoteUrl },
            dirtyCount = activeGitStatus?.dirtyCount ?: 0,
            onDismiss = { showGitPushDialog = false },
            onExecute = { msg, remoteUrl, user, token, push ->
                onCommitAndPushGit(msg, remoteUrl, user, token, push)
                showGitPushDialog = false
            }
        )
    }
}

@Composable
private fun CreateEditorFileDialog(
    onDismiss: () -> Unit,
    onCreate: (filePath: String, content: String) -> Unit
) {
    var path by remember { mutableStateOf("services/git-storage-svc/internal/refcas/lock.go") }
    var content by remember {
        mutableStateOf(
            """package refcas

type LockLease struct {
    RepoID string
    Ref    string
    Owner  string
}

func AcquireLease(repoID string, ref string) LockLease {
    return LockLease{RepoID: repoID, Ref: ref, Owner: "kestrel"}
}
"""
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = { Text("Create Workspace File") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = path,
                    onValueChange = { path = it },
                    label = { Text("Hierarchical Path (e.g. infra/openfga/model.fga)") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("new_file_path_input")
                )
                OutlinedTextField(
                    value = content,
                    onValueChange = { content = it },
                    label = { Text("Initial Code") },
                    minLines = 5,
                    maxLines = 8,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { if (path.isNotBlank()) onCreate(path, content) },
                enabled = path.isNotBlank(),
                modifier = Modifier.testTag("confirm_new_file_button")
            ) {
                Text("Create & Open")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun ScaffoldDocsSuiteDialog(
    onDismiss: () -> Unit,
    onScaffold: (Set<RepoDocCategory>) -> Unit
) {
    val kestrel = LocalKestrelColors.current
    var selected by remember { mutableStateOf(RepoDocCategory.entries.toSet()) }
    val selectedFileCount = remember(selected) {
        selected.sumOf { RepoDocsBlueprint.countFor(it) }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = { Text("Scaffold Repository Docs Suite") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "Generate structured Markdown specs, SRE runbooks, security policies, cultivation/lore docs, and .github/ templates into Room.",
                    style = MaterialTheme.typography.bodySmall,
                    color = kestrel.textMuted
                )
                RepoDocCategory.entries.forEach { category ->
                    val checked = category in selected
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = checked,
                            onCheckedChange = { isChecked ->
                                selected = if (isChecked) selected + category else selected - category
                            },
                            modifier = Modifier.testTag("docs_cat_${category.name}")
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${category.title} (${RepoDocsBlueprint.countFor(category)})",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = category.summary,
                                style = MaterialTheme.typography.labelSmall,
                                color = kestrel.textMuted
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onScaffold(selected) },
                enabled = selected.isNotEmpty(),
                modifier = Modifier.testTag("confirm_scaffold_docs_suite_button")
            ) {
                Text("Scaffold $selectedFileCount Files")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun RefCasCommitDialog(
    filePath: String,
    onDismiss: () -> Unit,
    onCommit: (title: String, layerTag: String, openDiffAfter: Boolean) -> Unit
) {
    var title by remember { mutableStateOf("D301: Update ${filePath.substringAfterLast('/')}") }
    var layerTag by remember { mutableStateOf("API_LAYER") }
    val layers = listOf("DATA_MODEL", "API_LAYER", "UI_LAYER", "INFRA", "SECURITY")

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = { Text("Atomic Ref-CAS Commit") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Persists $filePath locally in Room and pushes a verifiable unified diff into your Stacked Diffs queue.",
                    style = MaterialTheme.typography.bodySmall,
                    color = LocalKestrelColors.current.textMuted
                )
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Commit / Stacked Diff Title") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("ref_cas_commit_title_input")
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    layers.forEach { layer ->
                        FilterChip(
                            selected = layerTag == layer,
                            onClick = { layerTag = layer },
                            label = { Text(layer.replace("_", " ")) }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onCommit(title, layerTag, true) },
                enabled = title.isNotBlank(),
                modifier = Modifier.testTag("confirm_ref_cas_commit_button")
            ) {
                Text("Commit & Inspect AST Diff")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
