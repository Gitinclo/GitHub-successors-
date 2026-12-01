package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.cloud.RepositoryDoc
import com.example.data.local.CachedFileEntity
import com.example.data.local.IndexedSymbolEntity
import com.example.data.remote.GitHubPullRequestDto
import com.example.ui.components.CloneGitRemoteDialog
import com.example.ui.components.EmptyWorkspaceCard
import com.example.ui.components.FileTreeNavigator
import com.example.ui.components.GitBranchDialog
import com.example.ui.components.GitCommitPushDialog
import com.example.ui.components.GitRemoteSyncCard
import com.example.ui.components.ObsidianCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.TelemetryPill
import com.example.ui.components.formatByteSize
import com.example.ui.theme.CodeTextStyle
import com.example.ui.theme.LocalKestrelColors
import com.example.viewmodel.CloudDataState
import com.example.viewmodel.GitHubImportState
import com.example.viewmodel.GitSyncUiState

@Composable
fun ReposScreen(
    reposState: CloudDataState<List<RepositoryDoc>>,
    activeRepo: RepositoryDoc?,
    cachedFiles: List<CachedFileEntity>,
    indexedSymbols: List<IndexedSymbolEntity>,
    isLoadingFile: Boolean,
    githubState: GitHubImportState,
    gitSyncState: GitSyncUiState,
    onSelectRepo: (String) -> Unit,
    onCreateNativeRepo: (name: String, desc: String, lang: String, branch: String) -> Unit,
    onSearchGitHub: (String) -> Unit,
    onImportGitHubRepo: (String) -> Unit,
    onCloneGitRemote: (url: String, branch: String, username: String, token: String) -> Unit,
    onInitLocalGit: () -> Unit,
    onPullGitRemote: () -> Unit,
    onCommitAndPushGit: (message: String, remoteUrlOverride: String, username: String, token: String, pushToRemote: Boolean) -> Unit,
    onCheckoutGitBranch: (branchName: String, createNew: Boolean) -> Unit,
    onOpenFileInEditor: (RepositoryDoc, CachedFileEntity) -> Unit,
    onOpenCodeEditor: () -> Unit,
    onScaffoldPhase1: (String) -> Unit,
    onImportPrAsDiff: (RepositoryDoc, GitHubPullRequestDto) -> Unit,
    onToggleRepoModules: (RepositoryDoc, Boolean, Boolean, Boolean) -> Unit
) {
    val kestrel = LocalKestrelColors.current
    var showImportDialog by remember { mutableStateOf(false) }
    var showCloneDialog by remember { mutableStateOf(false) }
    var showCommitPushDialog by remember { mutableStateOf(false) }
    var showBranchDialog by remember { mutableStateOf(false) }
    var showCreateRepoDialog by remember { mutableStateOf(false) }
    var symbolSearchQuery by remember { mutableStateOf("") }
    var subTab by remember { mutableStateOf(0) } // 0=Files, 1=Symbols, 2=Open PRs

    val repos = (reposState as? CloudDataState.Success)?.data.orEmpty()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            SectionHeader(
                title = "Repositories & Git Sync",
                subtitle = "JGit clone/pull/push + GitHub import + Room explorer",
                trailing = {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedButton(
                            onClick = { showCreateRepoDialog = true },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                            modifier = Modifier.testTag("create_repo_button")
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(3.dp))
                            Text("New")
                        }
                        OutlinedButton(
                            onClick = { showCloneDialog = true },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                            modifier = Modifier.testTag("header_clone_git_button")
                        ) {
                            Icon(Icons.Rounded.Sync, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(3.dp))
                            Text("Clone")
                        }
                        Button(
                            onClick = { showImportDialog = true },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                            modifier = Modifier.testTag("import_github_button")
                        ) {
                            Icon(Icons.Rounded.CloudDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(3.dp))
                            Text("GitHub")
                        }
                    }
                }
            )
        }

        if (githubState.isImporting) {
            item {
                ObsidianCard(
                    modifier = Modifier.fillMaxWidth(),
                    borderColor = MaterialTheme.colorScheme.primary
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = githubState.statusMessage ?: "Importing repository & indexing AST symbols...",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }

        when (reposState) {
            is CloudDataState.Loading -> {
                item {
                    Box(Modifier.fillMaxWidth().padding(28.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
            is CloudDataState.Error -> {
                item {
                    ObsidianCard(
                        modifier = Modifier.fillMaxWidth(),
                        borderColor = kestrel.crimson,
                        containerColor = kestrel.crimsonContainer
                    ) {
                        Text(
                            text = reposState.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = kestrel.crimson,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                }
            }
            is CloudDataState.Success -> {
                if (repos.isEmpty()) {
                    item {
                        EmptyWorkspaceCard(
                            icon = Icons.Rounded.FolderOpen,
                            title = "Your Kestrel Forge Is Ready",
                            description = "Import any real public GitHub repository (trees, source files, and open PRs) or spin up a fresh Kestrel-native repository.",
                            actionLabel = "Import Public GitHub Repo",
                            onAction = { showImportDialog = true }
                        )
                    }
                } else {
                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            repos.forEach { repo ->
                                val isActive = repo.id == activeRepo?.id
                                FilterChip(
                                    selected = isActive,
                                    onClick = { onSelectRepo(repo.id) },
                                    label = {
                                        Text(
                                            text = repo.fullName,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    },
                                    modifier = Modifier.testTag("repo_chip_${repo.id}")
                                )
                            }
                        }
                    }

                    if (activeRepo != null) {
                        item {
                            ObsidianCard(modifier = Modifier.fillMaxWidth()) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = activeRepo.fullName,
                                            style = MaterialTheme.typography.titleMedium,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.weight(1f)
                                        )
                                        TelemetryPill(
                                            text = activeRepo.sourceType.replace("_", " "),
                                            accentColor = MaterialTheme.colorScheme.primary,
                                            containerColor = MaterialTheme.colorScheme.primaryContainer
                                        )
                                    }
                                    Text(
                                        text = activeRepo.description.ifBlank { "No description." },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = kestrel.textMuted
                                    )
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        modifier = Modifier.horizontalScroll(rememberScrollState())
                                    ) {
                                        TelemetryPill(
                                            text = activeRepo.language,
                                            accentColor = kestrel.amber,
                                            containerColor = kestrel.amberContainer
                                        )
                                        TelemetryPill(
                                            text = "branch:${activeRepo.defaultBranch}",
                                            accentColor = kestrel.cyan,
                                            containerColor = kestrel.cyanContainer
                                        )
                                        TelemetryPill(
                                            text = "${activeRepo.symbolCount} AST symbols",
                                            accentColor = kestrel.emerald,
                                            containerColor = kestrel.emeraldContainer
                                        )
                                        if (activeRepo.starsCount > 0) {
                                            TelemetryPill(
                                                text = "${activeRepo.starsCount}",
                                                accentColor = kestrel.amber,
                                                containerColor = kestrel.amberContainer,
                                                icon = Icons.Rounded.Star
                                            )
                                        }
                                    }

                                    // Zero-clutter per-repo progressive module toggles
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            "Progressive Modules (MCP / Preview / Vault)",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = kestrel.textDim
                                        )
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Switch(
                                                checked = activeRepo.mcpEnabled,
                                                onCheckedChange = {
                                                    onToggleRepoModules(activeRepo, it, activeRepo.previewEnabled, activeRepo.vaultEnabled)
                                                }
                                            )
                                            Switch(
                                                checked = activeRepo.previewEnabled,
                                                onCheckedChange = {
                                                    onToggleRepoModules(activeRepo, activeRepo.mcpEnabled, it, activeRepo.vaultEnabled)
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // JGit Remote Synchronization Card (Clone / Init / Pull / Commit & Push / Branch)
                        item {
                            GitRemoteSyncCard(
                                activeRepo = activeRepo,
                                gitSyncState = gitSyncState,
                                onInitLocalGit = onInitLocalGit,
                                onOpenCloneDialog = { showCloneDialog = true },
                                onPullRemote = onPullGitRemote,
                                onOpenCommitPushDialog = { showCommitPushDialog = true },
                                onOpenBranchDialog = { showBranchDialog = true }
                            )
                        }

                        item {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilterChip(
                                    selected = subTab == 0,
                                    onClick = { subTab = 0 },
                                    label = { Text("Files (${cachedFiles.size})") }
                                )
                                FilterChip(
                                    selected = subTab == 1,
                                    onClick = { subTab = 1 },
                                    label = { Text("Symbols (${indexedSymbols.size})") }
                                )
                                if (activeRepo.sourceType == "GITHUB_PUBLIC") {
                                    FilterChip(
                                        selected = subTab == 2,
                                        onClick = { subTab = 2 },
                                        label = { Text("GitHub PRs (${githubState.pullRequestsForActiveRepo.size})") }
                                    )
                                }
                            }
                        }

                        if (isLoadingFile) {
                            item {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(8.dp),
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                                }
                            }
                        }

                        when (subTab) {
                            0 -> {
                                item {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        OutlinedButton(
                                            onClick = onOpenCodeEditor,
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                            modifier = Modifier.testTag("repos_open_code_editor_button")
                                        ) {
                                            Icon(Icons.Rounded.Code, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("Open Editor")
                                        }
                                        OutlinedButton(
                                            onClick = { onScaffoldPhase1(activeRepo.id) },
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                            modifier = Modifier.testTag("repos_scaffold_phase1_button")
                                        ) {
                                            Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("Scaffold Phase 1 Tree")
                                        }
                                    }
                                }
                                if (cachedFiles.isEmpty()) {
                                    item {
                                        ObsidianCard(modifier = Modifier.fillMaxWidth()) {
                                            Text(
                                                text = "No source files cached yet. Import a GitHub repo, scaffold the Phase 1 monorepo tree, or open the Code Editor to create a new file in Room.",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = kestrel.textMuted,
                                                modifier = Modifier.padding(14.dp)
                                            )
                                        }
                                    }
                                } else {
                                    item {
                                        val activeStatus = gitSyncState.status?.takeIf { it.repoId == activeRepo.id }
                                        FileTreeNavigator(
                                            files = cachedFiles,
                                            selectedFileKey = null,
                                            onSelectFile = { file -> onOpenFileInEditor(activeRepo, file) },
                                            headerTitle = "${activeRepo.fullName.substringAfterLast('/')} Tree",
                                            gitModifiedPaths = activeStatus?.modifiedPaths.orEmpty() + activeStatus?.stagedPaths.orEmpty(),
                                            gitUntrackedPaths = activeStatus?.untrackedPaths.orEmpty()
                                        )
                                    }
                                }
                            }
                            1 -> {
                                item {
                                    OutlinedTextField(
                                        value = symbolSearchQuery,
                                        onValueChange = { symbolSearchQuery = it },
                                        placeholder = { Text("Instant lexical/AST symbol search...") },
                                        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth().testTag("symbol_search_input")
                                    )
                                }
                                val filteredSyms = indexedSymbols.filter { sym ->
                                    symbolSearchQuery.isBlank() ||
                                        sym.symbolName.contains(symbolSearchQuery, ignoreCase = true) ||
                                        sym.filePath.contains(symbolSearchQuery, ignoreCase = true)
                                }
                                items(filteredSyms.take(60), key = { it.id }) { sym ->
                                    ObsidianCard(modifier = Modifier.fillMaxWidth()) {
                                        Column(
                                            modifier = Modifier.padding(12.dp),
                                            verticalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                Text(
                                                    text = sym.symbolName,
                                                    style = MaterialTheme.typography.titleSmall,
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                                TelemetryPill(
                                                    text = sym.symbolKind,
                                                    accentColor = kestrel.amber,
                                                    containerColor = kestrel.amberContainer
                                                )
                                            }
                                            Text(
                                                text = "${sym.filePath}:${sym.lineNumber}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = kestrel.textMuted
                                            )
                                            Text(
                                                text = sym.signature,
                                                style = CodeTextStyle,
                                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                            2 -> {
                                if (githubState.isLoadingPrs) {
                                    item {
                                        Box(Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) {
                                            CircularProgressIndicator(modifier = Modifier.size(22.dp))
                                        }
                                    }
                                } else if (githubState.pullRequestsForActiveRepo.isEmpty()) {
                                    item {
                                        ObsidianCard(modifier = Modifier.fillMaxWidth()) {
                                            Text(
                                                text = "No open pull requests found for ${activeRepo.fullName}.",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = kestrel.textMuted,
                                                modifier = Modifier.padding(14.dp)
                                            )
                                        }
                                    }
                                } else {
                                    items(githubState.pullRequestsForActiveRepo, key = { it.number }) { pr ->
                                        ObsidianCard(modifier = Modifier.fillMaxWidth()) {
                                            Column(
                                                modifier = Modifier.padding(12.dp),
                                                verticalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                Text(
                                                    text = "#${pr.number} ${pr.title}",
                                                    style = MaterialTheme.typography.titleSmall,
                                                    color = MaterialTheme.colorScheme.onSurface
                                                )
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Text(
                                                        text = pr.head?.ref.orEmpty(),
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = kestrel.cyan
                                                    )
                                                    Button(
                                                        onClick = { onImportPrAsDiff(activeRepo, pr) },
                                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                                                    ) {
                                                        Icon(Icons.Rounded.Code, contentDescription = null, modifier = Modifier.size(16.dp))
                                                        Spacer(Modifier.width(4.dp))
                                                        Text("Import to Stacks")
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
        }
    }

    if (showImportDialog) {
        ImportGitHubDialog(
            githubState = githubState,
            onDismiss = { showImportDialog = false },
            onSearch = onSearchGitHub,
            onImport = { slug ->
                onImportGitHubRepo(slug)
                showImportDialog = false
            }
        )
    }

    if (showCreateRepoDialog) {
        CreateRepoDialog(
            onDismiss = { showCreateRepoDialog = false },
            onCreate = { name, desc, lang, branch ->
                onCreateNativeRepo(name, desc, lang, branch)
                showCreateRepoDialog = false
            }
        )
    }

    if (showCloneDialog) {
        CloneGitRemoteDialog(
            onDismiss = { showCloneDialog = false },
            onClone = { url, branch, user, token ->
                onCloneGitRemote(url, branch, user, token)
                showCloneDialog = false
            }
        )
    }

    if (showCommitPushDialog) {
        val status = gitSyncState.status
        GitCommitPushDialog(
            currentBranch = status?.currentBranch?.ifBlank { activeRepo?.defaultBranch ?: "main" } ?: "main",
            existingRemoteUrl = status?.remoteUrl.orEmpty().ifBlank { activeRepo?.remoteUrl.orEmpty() },
            dirtyCount = status?.dirtyCount ?: 0,
            onDismiss = { showCommitPushDialog = false },
            onExecute = { msg, remoteUrl, user, token, push ->
                onCommitAndPushGit(msg, remoteUrl, user, token, push)
                showCommitPushDialog = false
            }
        )
    }

    if (showBranchDialog) {
        val status = gitSyncState.status
        GitBranchDialog(
            currentBranch = status?.currentBranch ?: activeRepo?.defaultBranch ?: "main",
            localBranches = status?.localBranches.orEmpty().ifEmpty { listOf(activeRepo?.defaultBranch ?: "main") },
            onDismiss = { showBranchDialog = false },
            onCheckout = { branchName, createNew ->
                onCheckoutGitBranch(branchName, createNew)
                showBranchDialog = false
            }
        )
    }
}

@Composable
private fun FileCodeViewerScreen(
    file: CachedFileEntity,
    onBack: () -> Unit
) {
    val kestrel = LocalKestrelColors.current
    val lines = remember(file.content) { file.content.lines() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back to files")
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = file.path,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${file.language.uppercase()} • ${lines.size} lines • Cached locally",
                    style = MaterialTheme.typography.labelSmall,
                    color = kestrel.emerald
                )
            }
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(10.dp))
                .background(kestrel.surfaceDeep)
                .border(1.dp, kestrel.borderSubtle, RoundedCornerShape(10.dp))
                .padding(8.dp)
        ) {
            items(lines.size) { index ->
                Row(modifier = Modifier.fillMaxWidth().padding(vertical = 1.dp)) {
                    Text(
                        text = (index + 1).toString().padStart(4, ' '),
                        style = CodeTextStyle,
                        color = kestrel.textDim,
                        modifier = Modifier.width(38.dp)
                    )
                    Text(
                        text = lines[index],
                        style = CodeTextStyle,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
    }
}

@Composable
private fun ImportGitHubDialog(
    githubState: GitHubImportState,
    onDismiss: () -> Unit,
    onSearch: (String) -> Unit,
    onImport: (String) -> Unit
) {
    var query by remember { mutableStateOf("") }
    val quickPicks = listOf("square/okhttp", "google/gson", "ktorio/ktor")

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = { Text("Import Real Public GitHub Repo") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text("owner/repo or search keyword") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("github_repo_input")
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { onSearch(query) },
                        enabled = query.isNotBlank() && !githubState.isSearching,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(if (githubState.isSearching) "Searching..." else "Search API")
                    }
                    Button(
                        onClick = { onImport(query) },
                        enabled = query.contains("/"),
                        modifier = Modifier.weight(1f).testTag("confirm_github_import_button")
                    ) {
                        Text("Import Direct")
                    }
                }

                Text(
                    "Quick-import real public repositories:",
                    style = MaterialTheme.typography.labelSmall,
                    color = LocalKestrelColors.current.textMuted
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    quickPicks.forEach { slug ->
                        FilterChip(
                            selected = query == slug,
                            onClick = { query = slug },
                            label = { Text(slug) }
                        )
                    }
                }

                if (!githubState.errorMessage.isNullOrBlank()) {
                    Text(
                        text = githubState.errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = LocalKestrelColors.current.crimson
                    )
                }

                if (githubState.searchResults.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        githubState.searchResults.take(4).forEach { repo ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant)
                                    .clickable { onImport(repo.fullName) }
                                    .padding(10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(repo.fullName, style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        repo.description.orEmpty().take(70),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = LocalKestrelColors.current.textMuted,
                                        maxLines = 1
                                    )
                                }
                                Text("★ ${repo.stargazersCount}", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}

@Composable
private fun CreateRepoDialog(
    onDismiss: () -> Unit,
    onCreate: (String, String, String, String) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var desc by remember { mutableStateOf("") }
    var lang by remember { mutableStateOf("Kotlin") }
    var branch by remember { mutableStateOf("main") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = { Text("Create Kestrel Repository") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Repository Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("new_repo_name_input")
                )
                OutlinedTextField(
                    value = desc,
                    onValueChange = { desc = it },
                    label = { Text("Description") },
                    maxLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = lang,
                        onValueChange = { lang = it },
                        label = { Text("Language") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = branch,
                        onValueChange = { branch = it },
                        label = { Text("Branch") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onCreate(name, desc, lang, branch) },
                enabled = name.isNotBlank(),
                modifier = Modifier.testTag("confirm_create_repo_button")
            ) {
                Text("Create")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
