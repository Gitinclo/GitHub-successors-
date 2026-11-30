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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Commit
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.core.AstDiffEngine
import com.example.core.SymbolIndexer
import com.example.data.cloud.RepositoryDoc
import com.example.data.local.CachedFileEntity
import com.example.ui.components.AstDiffVisualTree
import com.example.ui.components.EmptyWorkspaceCard
import com.example.ui.components.FileTreeNavigator
import com.example.ui.components.ObsidianCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.TelemetryPill
import com.example.ui.theme.CodeTextStyle
import com.example.ui.theme.LocalKestrelColors
import com.example.viewmodel.EditorAiAssistState
import java.security.MessageDigest

@Composable
fun CodeEditorScreen(
    activeRepo: RepositoryDoc?,
    cachedFiles: List<CachedFileEntity>,
    initialFileKey: String?,
    selectedFileFromVm: CachedFileEntity?,
    isLoadingFile: Boolean,
    editorAiState: EditorAiAssistState,
    onRequestOpenFile: (RepositoryDoc, CachedFileEntity) -> Unit,
    onSaveFile: (repoId: String, filePath: String, newContent: String) -> Unit,
    onCreateNewFile: (repoId: String, filePath: String, initialContent: String, onCreated: (CachedFileEntity) -> Unit) -> Unit,
    onScaffoldPhase1: (repoId: String, onDone: (String) -> Unit) -> Unit,
    onCommitAsStackedDiff: (
        repoId: String,
        filePath: String,
        originalContent: String,
        editedContent: String,
        title: String,
        layerTag: String,
        onCommitted: (String) -> Unit
    ) -> Unit,
    onRunAiAssist: (filePath: String, codeContent: String, instruction: String) -> Unit,
    onClearAiAssist: () -> Unit,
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
    val bufferShaShort = remember(bufferText) {
        val digest = MessageDigest.getInstance("SHA-256").digest(bufferText.toByteArray(Charsets.UTF_8))
        digest.take(6).joinToString("") { "%02x".format(it) }
    }

    var showFileTree by remember { mutableStateOf(false) }
    var showLiveAstDiff by remember { mutableStateOf(false) }
    var showNewFileDialog by remember { mutableStateOf(false) }
    var showCommitDialog by remember { mutableStateOf(false) }
    var showAiPanel by remember { mutableStateOf(false) }
    var aiPrompt by remember { mutableStateOf("") }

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
                        headerTitle = "Workspace Tree"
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
                            headerTitle = "Hierarchical Explorer"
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
                            OutlinedButton(
                                onClick = { showNewFileDialog = true },
                                modifier = Modifier.testTag("editor_empty_new_file_button")
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Create Custom File")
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

                    // Main viewport: either live Visual AST Diff comparator OR monospace code editor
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
                        val editorVerticalScroll = rememberScrollState()
                        val editorHorizontalScroll = rememberScrollState()
                        val lineCount = remember(bufferText) { bufferText.lines().size.coerceAtLeast(1) }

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
                                Row(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .verticalScroll(editorVerticalScroll)
                                        .padding(vertical = 10.dp)
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.5f))
                                            .padding(horizontal = 8.dp),
                                        horizontalAlignment = Alignment.End
                                    ) {
                                        for (lineNo in 1..lineCount) {
                                            Text(
                                                text = lineNo.toString(),
                                                style = CodeTextStyle,
                                                color = kestrel.textDim
                                            )
                                        }
                                    }

                                    BasicTextField(
                                        value = bufferText,
                                        onValueChange = { bufferText = it },
                                        textStyle = CodeTextStyle.copy(color = MaterialTheme.colorScheme.onSurface),
                                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                        modifier = Modifier
                                            .weight(1f)
                                            .horizontalScroll(editorHorizontalScroll)
                                            .padding(horizontal = 10.dp)
                                            .testTag("code_editor_text_field")
                                    )
                                }
                            }
                        }
                    }

                    // Collapsible inline Gemini Plan / Refactor Assist panel
                    AnimatedVisibility(visible = showAiPanel) {
                        ObsidianCard(
                            modifier = Modifier.fillMaxWidth(),
                            borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            Icons.Rounded.AutoAwesome,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Text(
                                            text = "Gemini 3.8 Flash • Inline Plan & Refactor",
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    IconButton(
                                        onClick = {
                                            showAiPanel = false
                                            onClearAiAssist()
                                        },
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(Icons.Rounded.Close, contentDescription = "Close AI assist", modifier = Modifier.size(18.dp))
                                    }
                                }

                                Row(
                                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    listOf(
                                        "Plan a clean refactor",
                                        "Audit edge cases & security",
                                        "Suggest stacked diff split"
                                    ).forEach { quick ->
                                        FilterChip(
                                            selected = false,
                                            onClick = {
                                                aiPrompt = quick
                                                onRunAiAssist(activeFile.path, bufferText, quick)
                                            },
                                            label = { Text(quick) }
                                        )
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    OutlinedTextField(
                                        value = aiPrompt,
                                        onValueChange = { aiPrompt = it },
                                        placeholder = { Text("Ask Gemini about ${activeFile.path.substringAfterLast('/')}...") },
                                        singleLine = true,
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("editor_ai_prompt_input")
                                    )
                                    Button(
                                        onClick = {
                                            if (aiPrompt.isNotBlank()) {
                                                onRunAiAssist(activeFile.path, bufferText, aiPrompt)
                                            }
                                        },
                                        enabled = aiPrompt.isNotBlank() && editorAiState !is EditorAiAssistState.Streaming,
                                        modifier = Modifier.testTag("editor_ai_run_button")
                                    ) {
                                        Text("Run")
                                    }
                                }

                                when (editorAiState) {
                                    is EditorAiAssistState.Idle -> Unit
                                    is EditorAiAssistState.Streaming -> {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(max = 160.dp)
                                                .verticalScroll(rememberScrollState())
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(kestrel.surfaceDeep)
                                                .padding(10.dp)
                                        ) {
                                            Text(
                                                text = editorAiState.text,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                        }
                                    }
                                    is EditorAiAssistState.Completed -> {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(max = 180.dp)
                                                .verticalScroll(rememberScrollState())
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(kestrel.surfaceDeep)
                                                .padding(10.dp)
                                        ) {
                                            Text(
                                                text = editorAiState.text,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                        }
                                    }
                                    is EditorAiAssistState.Error -> {
                                        Text(
                                            text = editorAiState.message,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = kestrel.crimson
                                        )
                                    }
                                }
                            }
                        }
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
                                Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                                tint = kestrel.amber
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(if (showAiPanel) "Hide Gemini" else "Gemini Assist", color = kestrel.amber)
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
