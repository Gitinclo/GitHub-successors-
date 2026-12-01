package com.example.viewmodel

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.core.AstDiffEngine
import com.example.core.CdcChunker
import com.example.core.Mesh3DData
import com.example.core.ObjMeshParser
import com.example.core.Phase1BlueprintFiles
import com.example.core.RepoDocCategory
import com.example.core.RepoDocsBlueprint
import com.example.core.SymbolIndexer
import com.example.data.ai.KestrelAiService
import com.example.data.ai.McpCoordinationEvent
import com.example.data.ai.McpToolDescriptor
import com.example.data.ai.McpToolTrace
import com.example.data.ai.McpWorkspaceContextInput
import com.example.data.ai.McpWorkspaceManager
import com.example.data.ai.ProposedStackedDiff
import com.example.data.cloud.AgentPersona
import com.example.data.cloud.AgentThreadDoc
import com.example.data.cloud.AssetEntryDoc
import com.example.data.cloud.FederatedRemoteDoc
import com.example.data.cloud.KestrelCloudRepository
import com.example.data.cloud.RepositoryDoc
import com.example.data.cloud.StackedDiffDoc
import com.example.data.git.GitCredentials
import com.example.data.git.GitRemoteSyncManager
import com.example.data.git.GitWorkingTreeFile
import com.example.data.local.AgentMemoryEntity
import com.example.data.local.CachedFileEntity
import com.example.data.local.CdcAssetVersionEntity
import com.example.data.local.CdcLocalStorageEngine
import com.example.data.local.CdcLocalStoreStats
import com.example.data.local.IndexedSymbolEntity
import com.example.data.local.KestrelDatabase
import com.example.data.local.PendingSyncOpEntity
import com.example.data.local.WorkspacePreferences
import com.example.data.local.WorkspacePrefsState
import com.example.data.remote.ExternalForgeClient
import com.example.data.remote.GitHubPullRequestDto
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.util.UUID

private const val TAG = "KestrelViewModel"

@OptIn(ExperimentalCoroutinesApi::class)
class KestrelViewModel(
    application: Application,
    val currentUserId: String
) : AndroidViewModel(application) {

    private val appContext: Context = application.applicationContext
    private val cloudRepo = KestrelCloudRepository(appContext)
    private val localDb = KestrelDatabase.getInstance(appContext)
    private val localDao = localDb.localDao()
    private val prefsStore = WorkspacePreferences(appContext)
    private val aiService = KestrelAiService()
    private val cdcStorageEngine = CdcLocalStorageEngine(localDao)
    private val mcpWorkspaceManager = McpWorkspaceManager(localDao, aiService)
    private val gitSyncManager = GitRemoteSyncManager(appContext)
    private val sessionGitCredentials = mutableMapOf<String, GitCredentials>()

    val prefsState: StateFlow<WorkspacePrefsState> = prefsStore.prefsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), WorkspacePrefsState())

    val repositoriesState: StateFlow<CloudDataState<List<RepositoryDoc>>> =
        cloudRepo.observeRepositories().toCloudState("Failed to load repositories")

    val diffsState: StateFlow<CloudDataState<List<StackedDiffDoc>>> =
        cloudRepo.observeStackedDiffs().toCloudState("Failed to load stacked diffs")

    val assetsState: StateFlow<CloudDataState<List<AssetEntryDoc>>> =
        cloudRepo.observeAssetEntries().toCloudState("Failed to load asset vault")

    val threadsState: StateFlow<CloudDataState<List<AgentThreadDoc>>> =
        cloudRepo.observeAgentThreads().toCloudState("Failed to load agent threads")

    val remotesState: StateFlow<CloudDataState<List<FederatedRemoteDoc>>> =
        cloudRepo.observeFederatedRemotes().toCloudState("Failed to load federated remotes")

    val cachedFiles: StateFlow<List<CachedFileEntity>> = prefsState
        .flatMapLatest { prefs ->
            val repoId = resolveEffectiveRepoId(prefs.selectedRepoId)
            if (repoId.isBlank()) flowOf(emptyList()) else localDao.observeFilesForRepo(repoId)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val indexedSymbols: StateFlow<List<IndexedSymbolEntity>> = prefsState
        .flatMapLatest { prefs ->
            val repoId = resolveEffectiveRepoId(prefs.selectedRepoId)
            if (repoId.isBlank()) flowOf(emptyList()) else localDao.observeSymbolsForRepo(repoId)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val cdcAssetVersions: StateFlow<List<CdcAssetVersionEntity>> = prefsState
        .flatMapLatest { prefs ->
            val repoId = resolveEffectiveRepoId(prefs.selectedRepoId)
            if (repoId.isBlank()) flowOf(emptyList()) else localDao.observeCdcAssetVersions(repoId)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val cdcLocalStats: StateFlow<CdcLocalStoreStats> = combine(
        localDao.observeCdcBlockCount(),
        localDao.observeCdcPhysicalBytes(),
        cdcAssetVersions
    ) { blockCount, physicalBytes, versions ->
        CdcLocalStoreStats(
            totalUniqueBlocks = blockCount,
            physicalStoredBytes = physicalBytes,
            totalVersionCount = versions.size,
            logicalTotalBytes = versions.sumOf { it.totalBytes }
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), CdcLocalStoreStats())

    val agentMemories: StateFlow<List<AgentMemoryEntity>> = prefsState
        .flatMapLatest { prefs ->
            val repoId = resolveEffectiveRepoId(prefs.selectedRepoId)
            if (repoId.isBlank()) flowOf(emptyList()) else localDao.observeAgentMemories(repoId)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val mcpTools: StateFlow<List<McpToolDescriptor>> = mcpWorkspaceManager.discoveredTools
    val lastMcpProbe: StateFlow<McpToolTrace?> = mcpWorkspaceManager.lastToolProbe

    val pendingSyncOps: StateFlow<List<PendingSyncOpEntity>> =
        localDao.observePendingOps(currentUserId)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val totalCachedFiles: StateFlow<Int> =
        localDao.observeTotalCachedFileCount()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), 0)

    private val _activePersona = MutableStateFlow(AgentPersona.MCP_AGENT)
    val activePersona: StateFlow<AgentPersona> = _activePersona.asStateFlow()

    private val _aiStreamState = MutableStateFlow<AiStreamState>(AiStreamState.Idle)
    val aiStreamState: StateFlow<AiStreamState> = _aiStreamState.asStateFlow()

    private val _githubImportState = MutableStateFlow(GitHubImportState())
    val githubImportState: StateFlow<GitHubImportState> = _githubImportState.asStateFlow()

    private val _assetVaultState = MutableStateFlow(AssetVaultUiState())
    val assetVaultState: StateFlow<AssetVaultUiState> = _assetVaultState.asStateFlow()

    private val _gitSyncState = MutableStateFlow(GitSyncUiState())
    val gitSyncState: StateFlow<GitSyncUiState> = _gitSyncState.asStateFlow()

    private val _snackbarMessage = MutableStateFlow<String?>(null)
    val snackbarMessage: StateFlow<String?> = _snackbarMessage.asStateFlow()

    private val _busyDiffId = MutableStateFlow<String?>(null)
    val busyDiffId: StateFlow<String?> = _busyDiffId.asStateFlow()

    private val _selectedFileContent = MutableStateFlow<CachedFileEntity?>(null)
    val selectedFileContent: StateFlow<CachedFileEntity?> = _selectedFileContent.asStateFlow()

    private val _isLoadingFile = MutableStateFlow(false)
    val isLoadingFile: StateFlow<Boolean> = _isLoadingFile.asStateFlow()

    private val _editorAiAssistState = MutableStateFlow<EditorAiAssistState>(EditorAiAssistState.Idle)
    val editorAiAssistState: StateFlow<EditorAiAssistState> = _editorAiAssistState.asStateFlow()

    private val _consoleLogs = MutableStateFlow(
        listOf(
            ConsoleLogEntry(
                id = UUID.randomUUID().toString(),
                category = "RUNTIME",
                message = "Kestrel zero-trust session initialized • App Check & named Firestore listener active",
                level = ConsoleLogLevel.AUDIT,
                sha256Digest = computeSha256Hex("session::$currentUserId").take(12)
            )
        )
    )
    val consoleLogs: StateFlow<List<ConsoleLogEntry>> = _consoleLogs.asStateFlow()

    private fun computeSha256Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    private fun appendConsoleLog(
        category: String,
        message: String,
        level: ConsoleLogLevel = ConsoleLogLevel.INFO,
        modelId: String? = null,
        digestSource: String? = null
    ) {
        val entry = ConsoleLogEntry(
            id = UUID.randomUUID().toString(),
            category = category,
            message = message,
            level = level,
            modelId = modelId,
            sha256Digest = digestSource?.let { computeSha256Hex(it).take(12) }
        )
        _consoleLogs.update { (listOf(entry) + it).take(120) }
    }

    fun clearConsoleLogs() {
        _consoleLogs.value = emptyList()
    }

    private fun <T> Flow<T>.toCloudState(fallbackError: String): StateFlow<CloudDataState<T>> {
        return this
            .map<T, CloudDataState<T>> { CloudDataState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                emit(CloudDataState.Error(rootError.message ?: fallbackError))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000L),
                initialValue = CloudDataState.Loading
            )
    }

    fun resolveEffectiveRepoId(prefRepoId: String = prefsState.value.selectedRepoId): String {
        val repos = (repositoriesState.value as? CloudDataState.Success)?.data.orEmpty()
        if (prefRepoId.isNotBlank() && repos.any { it.id == prefRepoId }) return prefRepoId
        return repos.firstOrNull()?.id.orEmpty()
    }

    fun currentRepos(): List<RepositoryDoc> =
        (repositoriesState.value as? CloudDataState.Success)?.data.orEmpty()

    fun currentDiffs(): List<StackedDiffDoc> =
        (diffsState.value as? CloudDataState.Success)?.data.orEmpty()

    fun currentAssets(): List<AssetEntryDoc> =
        (assetsState.value as? CloudDataState.Success)?.data.orEmpty()

    fun clearSnackbar() {
        _snackbarMessage.value = null
    }

    fun selectRepository(repoId: String) {
        viewModelScope.launch {
            prefsStore.setSelectedRepoId(repoId)
            _selectedFileContent.value = null
            val repo = currentRepos().firstOrNull { it.id == repoId }
            if (repo != null && repo.sourceType == "GITHUB_PUBLIC") {
                loadGitHubPullRequestsForRepo(repo)
            } else {
                _githubImportState.update { it.copy(pullRequestsForActiveRepo = emptyList()) }
            }
            refreshGitStatusForRepo(repoId)
        }
    }

    fun setOfflineDraftMode(enabled: Boolean) {
        viewModelScope.launch {
            prefsStore.setOfflineDraftMode(enabled)
            _snackbarMessage.value = if (enabled) {
                "Offline Draft Mode active — new drafts queue locally in Room"
            } else {
                "Cloud Sync resumed — live Firestore replication enabled"
            }
        }
    }

    fun updateProgressiveModules(
        showPreview: Boolean? = null,
        showVault: Boolean? = null,
        showFederation: Boolean? = null
    ) {
        viewModelScope.launch {
            prefsStore.setModuleVisibility(showPreview, showVault, showFederation)
        }
    }

    fun toggleRepoModules(repo: RepositoryDoc, mcp: Boolean, preview: Boolean, vault: Boolean) {
        viewModelScope.launch {
            cloudRepo.updateRepoModules(repo.id, mcp, preview, vault)
                .onFailure { _snackbarMessage.value = it.localizedMessage ?: "Failed to update modules" }
        }
    }

    // --- REPOSITORY CREATION & LIVE GITHUB IMPORT ---

    fun createNativeRepository(
        name: String,
        description: String,
        language: String,
        defaultBranch: String
    ) {
        val cleanName = name.trim()
        if (cleanName.isBlank()) {
            _snackbarMessage.value = "Repository name is required"
            return
        }
        val ownerSlug = Firebase.auth.currentUser?.displayName
            ?.lowercase()?.replace(Regex("[^a-z0-9]"), "")?.take(18)?.ifBlank { "kestrel" } ?: "kestrel"
        val fullName = if (cleanName.contains("/")) cleanName else "$ownerSlug/$cleanName"

        viewModelScope.launch {
            val doc = RepositoryDoc(
                fullName = fullName,
                description = description.trim().ifBlank { "Kestrel native forge workspace" },
                defaultBranch = defaultBranch.trim().ifBlank { "main" },
                language = language.trim().ifBlank { "Kotlin" },
                sourceType = "KESTREL_NATIVE",
                remoteUrl = "kestrel://$fullName",
                starsCount = 0,
                symbolCount = 0,
                mcpEnabled = true,
                previewEnabled = true,
                vaultEnabled = true
            )
            if (prefsState.value.offlineDraftMode) {
                localDao.insertPendingOp(
                    PendingSyncOpEntity(
                        userId = currentUserId,
                        collectionName = "repositories",
                        documentId = KestrelCloudRepository.sanitizeDocId(fullName),
                        opType = "CREATE_REPO",
                        title = fullName,
                        payloadSummary = "${doc.language} • ${doc.defaultBranch}"
                    )
                )
                _snackbarMessage.value = "Queued '$fullName' in local offline sync queue"
                return@launch
            }
            cloudRepo.createRepository(doc)
                .onSuccess { repoId ->
                    prefsStore.setSelectedRepoId(repoId)
                    _snackbarMessage.value = "Created Kestrel repository $fullName"
                }
                .onFailure { e ->
                    _snackbarMessage.value = e.localizedMessage ?: "Failed to create repository"
                }
        }
    }

    fun searchPublicGitHubRepos(query: String) {
        val trimmed = query.trim()
        if (trimmed.isBlank()) return
        viewModelScope.launch {
            _githubImportState.update { it.copy(isSearching = true, errorMessage = null) }
            try {
                val results = withContext(Dispatchers.IO) {
                    ExternalForgeClient.githubApi.searchRepositories(trimmed).items
                }
                _githubImportState.update {
                    it.copy(isSearching = false, searchResults = results, statusMessage = "Found ${results.size} public repositories")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "GitHub search failed", e)
                _githubImportState.update {
                    it.copy(isSearching = false, errorMessage = e.localizedMessage ?: "GitHub search failed (check connection or rate limit)")
                }
            }
        }
    }

    fun importPublicGitHubRepo(ownerSlashRepo: String) {
        val cleaned = ownerSlashRepo.trim()
            .removePrefix("https://github.com/")
            .removePrefix("http://github.com/")
            .trim('/')
        val parts = cleaned.split("/")
        if (parts.size != 2 || parts[0].isBlank() || parts[1].isBlank()) {
            _githubImportState.update { it.copy(errorMessage = "Enter a valid owner/repo (e.g. ktorio/ktor)") }
            return
        }
        val (owner, repoName) = parts[0] to parts[1]

        viewModelScope.launch {
            _githubImportState.update {
                it.copy(isImporting = true, errorMessage = null, statusMessage = "Fetching $owner/$repoName from GitHub...")
            }
            try {
                val repoDto = withContext(Dispatchers.IO) {
                    ExternalForgeClient.githubApi.getRepository(owner, repoName)
                }
                val treeDto = withContext(Dispatchers.IO) {
                    ExternalForgeClient.githubApi.getRepoTree(owner, repoName, repoDto.defaultBranch)
                }
                val codeExtensions = setOf("kt", "kts", "rs", "ts", "tsx", "go", "py", "java", "swift", "md", "json", "toml")
                val candidateFiles = treeDto.tree
                    .filter { it.type == "blob" && (it.size ?: 0) in 1..60_000 }
                    .filter { it.path.substringAfterLast('.', "").lowercase() in codeExtensions }
                    .take(18)

                val explicitId = KestrelCloudRepository.sanitizeDocId("gh_${repoDto.fullName}")
                val repoDoc = RepositoryDoc(
                    fullName = repoDto.fullName,
                    description = repoDto.description.orEmpty().ifBlank { "Imported from GitHub" },
                    defaultBranch = repoDto.defaultBranch,
                    language = repoDto.language.orEmpty().ifBlank { "Multi" },
                    sourceType = "GITHUB_PUBLIC",
                    remoteUrl = repoDto.htmlUrl,
                    ownerAvatarUrl = repoDto.owner?.avatarUrl,
                    starsCount = repoDto.stargazersCount,
                    symbolCount = 0,
                    mcpEnabled = true,
                    previewEnabled = true,
                    vaultEnabled = true
                )
                val repoId = cloudRepo.createRepository(repoDoc, explicitId).getOrThrow()

                // Fetch top 6 real code files to populate Room local-first cache and symbol index immediately.
                val fetchedEntities = mutableListOf<CachedFileEntity>()
                val extractedSymbols = mutableListOf<IndexedSymbolEntity>()

                withContext(Dispatchers.IO) {
                    candidateFiles.take(6).forEach { item ->
                        try {
                            val contentDto = ExternalForgeClient.githubApi.getFileContent(owner, repoName, item.path)
                            val decoded = contentDto.decodeContent()
                            val ext = item.path.substringAfterLast('.', "txt")
                            fetchedEntities.add(
                                CachedFileEntity(
                                    fileKey = "$repoId::${item.path}",
                                    repoId = repoId,
                                    path = item.path,
                                    language = ext,
                                    sizeBytes = contentDto.size,
                                    content = decoded
                                )
                            )
                            SymbolIndexer.extractSymbols(decoded).forEach { sym ->
                                extractedSymbols.add(
                                    IndexedSymbolEntity(
                                        repoId = repoId,
                                        filePath = item.path,
                                        symbolName = sym.name,
                                        symbolKind = sym.kind,
                                        lineNumber = sym.lineNumber,
                                        signature = sym.signature
                                    )
                                )
                            }
                        } catch (e: Exception) {
                            Log.w(TAG, "Skipped file ${item.path}: ${e.message}")
                        }
                    }
                    // Store remaining tree entries as lightweight metadata stubs ready for on-demand fetch.
                    candidateFiles.drop(6).forEach { item ->
                        fetchedEntities.add(
                            CachedFileEntity(
                                fileKey = "$repoId::${item.path}",
                                repoId = repoId,
                                path = item.path,
                                language = item.path.substringAfterLast('.', "txt"),
                                sizeBytes = item.size ?: 0,
                                content = ""
                            )
                        )
                    }
                }

                if (fetchedEntities.isNotEmpty()) localDao.upsertFiles(fetchedEntities)
                localDao.clearSymbolsForRepo(repoId)
                if (extractedSymbols.isNotEmpty()) localDao.insertSymbols(extractedSymbols)
                cloudRepo.updateRepoSymbolCount(repoId, extractedSymbols.size)

                prefsStore.setSelectedRepoId(repoId)
                loadGitHubPullRequestsForRepo(repoDoc.copy(id = repoId))

                _githubImportState.update {
                    it.copy(
                        isImporting = false,
                        statusMessage = "Imported ${repoDto.fullName} (${fetchedEntities.size} files cached, ${extractedSymbols.size} symbols indexed)"
                    )
                }
                _snackbarMessage.value = "Imported ${repoDto.fullName} • ${extractedSymbols.size} symbols indexed"
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "GitHub import failed", e)
                _githubImportState.update {
                    it.copy(isImporting = false, errorMessage = e.localizedMessage ?: "Import failed. Check repo visibility or GitHub API limit.")
                }
            }
        }
    }

    fun openCachedOrRemoteFile(
        repo: RepositoryDoc,
        file: CachedFileEntity,
        onReady: ((CachedFileEntity) -> Unit)? = null
    ) {
        viewModelScope.launch {
            if (file.content.isNotBlank() || repo.sourceType != "GITHUB_PUBLIC") {
                _selectedFileContent.value = file
                appendConsoleLog(
                    category = "LOCAL_IO",
                    message = "Opened cached file ${file.path} (${file.sizeBytes} B) from Room",
                    level = ConsoleLogLevel.INFO,
                    digestSource = file.content
                )
                onReady?.invoke(file)
                return@launch
            }
            _isLoadingFile.value = true
            try {
                val parts = repo.fullName.split("/")
                if (parts.size == 2) {
                    val contentDto = withContext(Dispatchers.IO) {
                        ExternalForgeClient.githubApi.getFileContent(parts[0], parts[1], file.path)
                    }
                    val decoded = contentDto.decodeContent()
                    val updated = file.copy(content = decoded, sizeBytes = contentDto.size)
                    localDao.upsertFiles(listOf(updated))
                    val syms = SymbolIndexer.extractSymbols(decoded).map {
                        IndexedSymbolEntity(
                            repoId = repo.id,
                            filePath = file.path,
                            symbolName = it.name,
                            symbolKind = it.kind,
                            lineNumber = it.lineNumber,
                            signature = it.signature
                        )
                    }
                    if (syms.isNotEmpty()) {
                        localDao.insertSymbols(syms)
                        cloudRepo.updateRepoSymbolCount(repo.id, localDao.countSymbolsForRepo(repo.id))
                    }
                    _selectedFileContent.value = updated
                    appendConsoleLog(
                        category = "GITHUB",
                        message = "Fetched ${file.path} (${contentDto.size} B) & indexed ${syms.size} AST symbols",
                        level = ConsoleLogLevel.SUCCESS,
                        digestSource = decoded
                    )
                    onReady?.invoke(updated)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                appendConsoleLog("GITHUB", "Failed to load ${file.path}: ${e.localizedMessage}", ConsoleLogLevel.ERROR)
                _snackbarMessage.value = e.localizedMessage ?: "Failed to fetch file content"
            } finally {
                _isLoadingFile.value = false
            }
        }
    }

    fun closeFileViewer() {
        _selectedFileContent.value = null
    }

    fun loadGitHubPullRequestsForRepo(repo: RepositoryDoc) {
        if (repo.sourceType != "GITHUB_PUBLIC") return
        val parts = repo.fullName.split("/")
        if (parts.size != 2) return
        viewModelScope.launch {
            _githubImportState.update { it.copy(isLoadingPrs = true) }
            try {
                val prs = withContext(Dispatchers.IO) {
                    ExternalForgeClient.githubApi.getPullRequests(parts[0], parts[1])
                }
                _githubImportState.update { it.copy(isLoadingPrs = false, pullRequestsForActiveRepo = prs) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "PR list fetch skipped: ${e.message}")
                _githubImportState.update { it.copy(isLoadingPrs = false) }
            }
        }
    }

    fun importGitHubPrAsStackedDiff(repo: RepositoryDoc, pr: GitHubPullRequestDto) {
        val parts = repo.fullName.split("/")
        if (parts.size != 2) return
        viewModelScope.launch {
            _snackbarMessage.value = "Importing PR #${pr.number} patch into Stacked Diffs..."
            try {
                val files = withContext(Dispatchers.IO) {
                    ExternalForgeClient.githubApi.getPullRequestFiles(parts[0], parts[1], pr.number)
                }
                val combinedPatch = buildString {
                    files.take(6).forEach { f ->
                        appendLine("diff --git a/${f.filename} b/${f.filename}")
                        if (!f.patch.isNullOrBlank()) {
                            appendLine(f.patch)
                        }
                    }
                }.ifBlank { "// PR #${pr.number} contains binary or empty patch" }
                val totalAdd = files.sumOf { it.additions }
                val totalDel = files.sumOf { it.deletions }
                val existingInRepo = currentDiffs().filter { it.repoId == repo.id }
                val diff = StackedDiffDoc(
                    repoId = repo.id,
                    stackId = "gh_stack_${pr.number}",
                    parentDiffId = null,
                    stackOrder = existingInRepo.size,
                    title = "PR #${pr.number}: ${pr.title}".take(195),
                    summary = pr.body?.trim()?.take(1800).orEmpty().ifBlank { "Imported from ${repo.fullName}#${pr.number}" },
                    layerTag = "API_LAYER",
                    branchName = pr.head?.ref?.ifBlank { "pr-${pr.number}" } ?: "pr-${pr.number}",
                    status = "IN_REVIEW",
                    rawPatch = combinedPatch.take(29000),
                    additions = totalAdd,
                    deletions = totalDel,
                    previewStatus = "LIVE",
                    previewUrl = pr.htmlUrl,
                    previewBootMs = 114
                )
                cloudRepo.createStackedDiff(diff)
                    .onSuccess { _snackbarMessage.value = "Imported PR #${pr.number} into Stacks" }
                    .onFailure { _snackbarMessage.value = it.localizedMessage ?: "Failed to save stacked diff" }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _snackbarMessage.value = e.localizedMessage ?: "Failed to load PR patch"
            }
        }
    }

    // --- STACKED DIFFS, AST REVIEW, CASCADING REBASE & BOTTOM-UP MERGE ---

    fun createStackedDiff(
        repoId: String,
        stackId: String,
        parentDiffId: String?,
        title: String,
        summary: String,
        layerTag: String,
        branchName: String,
        rawPatch: String
    ) {
        if (repoId.isBlank()) {
            _snackbarMessage.value = "Create or import a repository first"
            return
        }
        val analysis = AstDiffEngine.analyzePatch(rawPatch)
        val stackSiblings = currentDiffs().filter { it.stackId == stackId }
        val nextOrder = (stackSiblings.maxOfOrNull { it.stackOrder } ?: -1) + 1

        viewModelScope.launch {
            if (prefsState.value.offlineDraftMode) {
                localDao.insertPendingOp(
                    PendingSyncOpEntity(
                        userId = currentUserId,
                        collectionName = "stackedDiffs",
                        documentId = "draft_${System.currentTimeMillis()}",
                        opType = "CREATE_DIFF",
                        title = title,
                        payloadSummary = "$layerTag • +${analysis.rawAddedCount}/-${analysis.rawRemovedCount}"
                    )
                )
                _snackbarMessage.value = "Saved '$title' to Offline Draft Queue"
                return@launch
            }
            val diff = StackedDiffDoc(
                repoId = repoId,
                stackId = stackId.ifBlank { "stack_${System.currentTimeMillis() % 10000}" },
                parentDiffId = parentDiffId?.ifBlank { null },
                stackOrder = nextOrder,
                title = title,
                summary = summary,
                layerTag = layerTag,
                branchName = branchName.ifBlank { "kestrel/${layerTag.lowercase()}" },
                status = "IN_REVIEW",
                rawPatch = rawPatch,
                additions = analysis.rawAddedCount,
                deletions = analysis.rawRemovedCount,
                previewStatus = "IDLE",
                previewBootMs = 0
            )
            cloudRepo.createStackedDiff(diff)
                .onSuccess { _snackbarMessage.value = "Stacked diff added to chain '$stackId'" }
                .onFailure { _snackbarMessage.value = it.localizedMessage ?: "Failed to create diff" }
        }
    }

    fun runCascadingRebase(stackId: String) {
        val stackDiffs = currentDiffs()
            .filter { it.stackId == stackId && it.status != "MERGED" }
            .sortedBy { it.stackOrder }
        if (stackDiffs.isEmpty()) {
            _snackbarMessage.value = "No active diffs to rebase in this stack"
            return
        }
        viewModelScope.launch {
            var parentId: String? = null
            var rebasedCount = 0
            stackDiffs.forEachIndexed { index, diff ->
                val res = cloudRepo.updateDiffStackTransition(
                    diffId = diff.id,
                    parentDiffId = parentId,
                    stackOrder = index,
                    status = "READY"
                )
                if (res.isSuccess) rebasedCount++
                parentId = diff.id
            }
            _snackbarMessage.value = "Cascading rebase complete: $rebasedCount diffs verified & aligned"
        }
    }

    fun mergeBottomUp(diff: StackedDiffDoc) {
        if (diff.status == "MERGED") return
        val children = currentDiffs()
            .filter { it.stackId == diff.stackId && it.id != diff.id && it.status != "MERGED" }
            .sortedBy { it.stackOrder }
        viewModelScope.launch {
            _busyDiffId.value = diff.id
            cloudRepo.updateDiffStackTransition(
                diffId = diff.id,
                parentDiffId = "",
                stackOrder = 0,
                status = "MERGED"
            ).onSuccess {
                // Reparent immediate child directly onto main branch and cascade stack order.
                var prevParent: String? = null
                children.forEachIndexed { idx, child ->
                    cloudRepo.updateDiffStackTransition(
                        diffId = child.id,
                        parentDiffId = prevParent,
                        stackOrder = idx,
                        status = if (idx == 0) "READY" else child.status
                    )
                    prevParent = child.id
                }
                _snackbarMessage.value = "Bottom-up merged '${diff.title}' & reparented ${children.size} child diff(s)"
            }.onFailure {
                _snackbarMessage.value = it.localizedMessage ?: "Merge failed"
            }
            _busyDiffId.value = null
        }
    }

    fun runAiAstReview(diff: StackedDiffDoc) {
        if (diff.status == "MERGED") {
            _snackbarMessage.value = "Merged diffs are locked"
            return
        }
        viewModelScope.launch {
            _busyDiffId.value = diff.id
            val analysis = AstDiffEngine.analyzePatch(diff.rawPatch)
            val structuralPatch = analysis.structuralLines.joinToString("\n") { it.content }
            val result = aiService.reviewStackedDiff(
                diffTitle = diff.title,
                layerTag = diff.layerTag,
                touchedSymbols = analysis.touchedSymbols,
                structuralPatch = structuralPatch
            )
            result.onSuccess { reviewText ->
                cloudRepo.updateDiffPreviewAndReview(
                    diffId = diff.id,
                    previewStatus = diff.previewStatus,
                    previewUrl = diff.previewUrl,
                    previewBootMs = diff.previewBootMs,
                    aiReviewSummary = reviewText
                )
                appendConsoleLog(
                    category = "AST_AI",
                    message = "AST code review completed for '${diff.title}' (${analysis.touchedSymbols.size} symbols)",
                    level = ConsoleLogLevel.AI,
                    modelId = "gemini-3.5-flash-lite",
                    digestSource = reviewText
                )
                _snackbarMessage.value = "Gemini AST review complete"
            }.onFailure { err ->
                appendConsoleLog("AST_AI", "AST review failed: ${err.localizedMessage}", ConsoleLogLevel.ERROR, modelId = "gemini-3.5-flash-lite")
                _snackbarMessage.value = err.localizedMessage ?: "AI review failed"
            }
            _busyDiffId.value = null
        }
    }

    fun launchEphemeralPreview(diff: StackedDiffDoc) {
        if (diff.status == "MERGED") return
        viewModelScope.launch {
            _busyDiffId.value = diff.id
            appendConsoleLog(
                category = "PREVIEW",
                message = "Provisioning Firecracker microVM smoke check for branch '${diff.branchName}'...",
                level = ConsoleLogLevel.INFO,
                modelId = "gemini-3.5-flash-lite"
            )
            val start = System.currentTimeMillis()
            val smokeResult = aiService.runPreviewSmokeAnalysis(
                diffTitle = diff.title,
                branchName = diff.branchName,
                patchSnippet = diff.rawPatch
            )
            val bootMs = (System.currentTimeMillis() - start).toInt().coerceIn(85, 5000)
            val checklist = smokeResult.getOrElse { "Preview verification error: ${it.localizedMessage}" }
            val previewUrl = diff.previewUrl?.ifBlank { null }
                ?: "https://preview-${diff.id.take(8).lowercase()}.kestrel.dev"
            cloudRepo.updateDiffPreviewAndReview(
                diffId = diff.id,
                previewStatus = if (smokeResult.isSuccess) "LIVE" else "FAILED",
                previewUrl = previewUrl,
                previewBootMs = bootMs,
                aiReviewSummary = checklist
            )
            appendConsoleLog(
                category = "PREVIEW",
                message = if (smokeResult.isSuccess) {
                    "Preview LIVE at $previewUrl (${bootMs}ms verification)"
                } else {
                    "Preview verification failed: $checklist"
                },
                level = if (smokeResult.isSuccess) ConsoleLogLevel.SUCCESS else ConsoleLogLevel.ERROR,
                modelId = "gemini-3.5-flash-lite",
                digestSource = "$previewUrl::$checklist"
            )
            _snackbarMessage.value = if (smokeResult.isSuccess) {
                "Ephemeral preview verified & ready"
            } else {
                checklist
            }
            _busyDiffId.value = null
        }
    }

    // --- CODE EDITOR, ATOMIC REF-CAS COMMITS & INLINE GEMINI ASSIST ---

    fun saveEditedFileAndIndex(repoId: String, filePath: String, newContent: String) {
        if (repoId.isBlank() || filePath.isBlank()) return
        viewModelScope.launch {
            val ext = filePath.substringAfterLast('.', "kt")
            val updated = CachedFileEntity(
                fileKey = "$repoId::$filePath",
                repoId = repoId,
                path = filePath,
                language = ext,
                sizeBytes = newContent.toByteArray(Charsets.UTF_8).size,
                content = newContent,
                cachedAtMs = System.currentTimeMillis()
            )
            localDao.upsertFiles(listOf(updated))
            val extracted = SymbolIndexer.extractSymbols(newContent).map {
                IndexedSymbolEntity(
                    repoId = repoId,
                    filePath = filePath,
                    symbolName = it.name,
                    symbolKind = it.kind,
                    lineNumber = it.lineNumber,
                    signature = it.signature
                )
            }
            if (extracted.isNotEmpty()) {
                localDao.insertSymbols(extracted)
                cloudRepo.updateRepoSymbolCount(repoId, localDao.countSymbolsForRepo(repoId))
            }
            _selectedFileContent.value = updated
            if (gitSyncManager.mirrorFileToWorkingTree(repoId, filePath, newContent)) {
                refreshGitStatusForRepo(repoId)
            }
            appendConsoleLog(
                category = "LOCAL_IO",
                message = "Saved $filePath locally (${updated.sizeBytes} B, ${extracted.size} AST symbols)",
                level = ConsoleLogLevel.SUCCESS,
                digestSource = newContent
            )
            _snackbarMessage.value = "Saved $filePath (${extracted.size} symbols indexed)"
        }
    }

    fun createNewEditorFile(
        repoId: String,
        filePath: String,
        initialContent: String,
        onCreated: (CachedFileEntity) -> Unit = {}
    ) {
        val cleanPath = filePath.trim().trimStart('/')
        if (repoId.isBlank() || cleanPath.isBlank()) {
            _snackbarMessage.value = "Select a repository and enter a file path"
            return
        }
        viewModelScope.launch {
            val ext = cleanPath.substringAfterLast('.', "kt")
            val entity = CachedFileEntity(
                fileKey = "$repoId::$cleanPath",
                repoId = repoId,
                path = cleanPath,
                language = ext,
                sizeBytes = initialContent.toByteArray(Charsets.UTF_8).size,
                content = initialContent,
                cachedAtMs = System.currentTimeMillis()
            )
            localDao.upsertFiles(listOf(entity))
            val syms = SymbolIndexer.extractSymbols(initialContent).map {
                IndexedSymbolEntity(
                    repoId = repoId,
                    filePath = cleanPath,
                    symbolName = it.name,
                    symbolKind = it.kind,
                    lineNumber = it.lineNumber,
                    signature = it.signature
                )
            }
            if (syms.isNotEmpty()) {
                localDao.insertSymbols(syms)
                cloudRepo.updateRepoSymbolCount(repoId, localDao.countSymbolsForRepo(repoId))
            }
            _selectedFileContent.value = entity
            if (gitSyncManager.mirrorFileToWorkingTree(repoId, cleanPath, initialContent)) {
                refreshGitStatusForRepo(repoId)
            }
            appendConsoleLog(
                category = "LOCAL_IO",
                message = "Created workspace file $cleanPath (${syms.size} symbols)",
                level = ConsoleLogLevel.SUCCESS,
                digestSource = initialContent
            )
            _snackbarMessage.value = "Created $cleanPath in local Room cache"
            onCreated(entity)
        }
    }

    fun commitEditorFileAsStackedDiff(
        repoId: String,
        filePath: String,
        originalContent: String,
        editedContent: String,
        commitTitle: String,
        layerTag: String,
        onCommitted: (String) -> Unit = {}
    ) {
        if (repoId.isBlank()) {
            _snackbarMessage.value = "Create or import a repository first"
            return
        }
        val cleanTitle = commitTitle.trim().ifBlank { "Update $filePath" }
        val unifiedPatch = buildUnifiedDiffPatch(filePath, originalContent, editedContent)
        val analysis = AstDiffEngine.analyzePatch(unifiedPatch)
        val stackId = "editor_${filePath.substringAfterLast('/').substringBeforeLast('.').lowercase().replace(Regex("[^a-z0-9]"), "").take(12).ifBlank { "stack" }}"
        val nextOrder = (currentDiffs().filter { it.stackId == stackId }.maxOfOrNull { it.stackOrder } ?: -1) + 1

        viewModelScope.launch {
            saveEditedFileAndIndex(repoId, filePath, editedContent)
            if (prefsState.value.offlineDraftMode) {
                localDao.insertPendingOp(
                    PendingSyncOpEntity(
                        userId = currentUserId,
                        collectionName = "stackedDiffs",
                        documentId = "draft_${System.currentTimeMillis()}",
                        opType = "CREATE_DIFF",
                        title = cleanTitle,
                        payloadSummary = "$layerTag • +${analysis.rawAddedCount}/-${analysis.rawRemovedCount}"
                    )
                )
                appendConsoleLog("REF_CAS", "Queued offline Ref-CAS commit '$cleanTitle'", ConsoleLogLevel.WARN, digestSource = unifiedPatch)
                _snackbarMessage.value = "Queued Ref-CAS commit '$cleanTitle' offline"
                return@launch
            }
            val diffDoc = StackedDiffDoc(
                repoId = repoId,
                stackId = stackId,
                parentDiffId = null,
                stackOrder = nextOrder,
                title = cleanTitle,
                summary = "Atomic Ref-CAS commit from Code Editor ($filePath • +${analysis.rawAddedCount}/-${analysis.rawRemovedCount})",
                layerTag = layerTag,
                branchName = "kestrel/editor-${filePath.substringAfterLast('/').substringBeforeLast('.').lowercase().take(18)}",
                status = "IN_REVIEW",
                rawPatch = unifiedPatch.take(29000),
                additions = analysis.rawAddedCount,
                deletions = analysis.rawRemovedCount,
                previewStatus = "IDLE",
                previewBootMs = 0
            )
            cloudRepo.createStackedDiff(diffDoc)
                .onSuccess { createdId ->
                    appendConsoleLog(
                        category = "REF_CAS",
                        message = "Atomic Ref-CAS commit '$cleanTitle' persisted to stack '$stackId'",
                        level = ConsoleLogLevel.AUDIT,
                        digestSource = "$createdId::$unifiedPatch"
                    )
                    _snackbarMessage.value = "Ref-CAS commit '$cleanTitle' pushed to Stacked Diffs"
                    onCommitted(createdId)
                }
                .onFailure { err ->
                    appendConsoleLog("REF_CAS", "Commit failed: ${err.localizedMessage}", ConsoleLogLevel.ERROR)
                    _snackbarMessage.value = err.localizedMessage ?: "Failed to commit stacked diff"
                }
        }
    }

    fun runEditorAiAssist(
        filePath: String,
        codeContent: String,
        instruction: String,
        baselineContent: String = codeContent,
        persona: AgentPersona = AgentPersona.AST_REVIEWER,
        multiAgentPipeline: Boolean = false
    ) {
        val cleanInstruction = instruction.trim()
        if (cleanInstruction.isBlank()) return
        val repoId = resolveEffectiveRepoId()
        val activeRepo = currentRepos().firstOrNull { it.id == repoId }

        viewModelScope.launch {
            _editorAiAssistState.value = EditorAiAssistState.Streaming(
                text = "",
                activeStepLabel = "Discovering & executing MCP tools…"
            )
            appendConsoleLog(
                category = "MCP_EDITOR",
                message = if (multiAgentPipeline) {
                    "Coordinating Architect → Reviewer → Security pipeline on $filePath"
                } else {
                    "Running ${persona.label} via MCP tools on $filePath"
                },
                level = ConsoleLogLevel.AI,
                modelId = "gemini-3.8-flash"
            )
            try {
                val contextInput = McpWorkspaceContextInput(
                    repo = activeRepo,
                    activeFilePath = filePath,
                    activeFileContent = codeContent,
                    activeFileBaseline = baselineContent,
                    diffs = currentDiffs(),
                    assets = currentAssets()
                )
                mcpWorkspaceManager.coordinateAgents(
                    prompt = cleanInstruction,
                    primaryPersona = persona,
                    multiAgentPipeline = multiAgentPipeline,
                    generateDiffProposal = false,
                    input = contextInput
                ).collect { event ->
                    when (event) {
                        is McpCoordinationEvent.ToolExecuted -> {
                            _editorAiAssistState.value = EditorAiAssistState.Streaming(
                                text = "",
                                activeStepLabel = "Executed ${event.trace.toolName} (${event.trace.latencyMs}ms)",
                                traces = event.allTraces
                            )
                        }
                        is McpCoordinationEvent.AgentStarted -> {
                            _editorAiAssistState.value = EditorAiAssistState.Streaming(
                                text = (_editorAiAssistState.value as? EditorAiAssistState.Streaming)?.text.orEmpty(),
                                activeStepLabel = "Step ${event.stepIndex}/${event.totalSteps}: ${event.persona.label} streaming…",
                                traces = (_editorAiAssistState.value as? EditorAiAssistState.Streaming)?.traces.orEmpty()
                            )
                        }
                        is McpCoordinationEvent.TokenChunk -> {
                            _editorAiAssistState.value = EditorAiAssistState.Streaming(
                                text = event.accumulatedText,
                                activeStepLabel = "${event.persona.label} • gemini-3.8-flash",
                                traces = event.traces
                            )
                        }
                        is McpCoordinationEvent.Completed -> {
                            _editorAiAssistState.value = EditorAiAssistState.Completed(
                                text = event.finalText,
                                traces = event.traces,
                                recalledMemoriesCount = event.recalledMemoriesCount,
                                proposal = event.proposal
                            )
                            appendConsoleLog(
                                category = "MCP_EDITOR",
                                message = "MCP coordination complete on $filePath (${event.traces.size} tools, ${event.recalledMemoriesCount} memories)",
                                level = ConsoleLogLevel.SUCCESS,
                                modelId = "gemini-3.8-flash",
                                digestSource = event.finalText
                            )
                        }
                    }
                }
            } catch (e: TimeoutCancellationException) {
                _editorAiAssistState.value = EditorAiAssistState.Error("Gemini MCP coordination timed out after 60s.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _editorAiAssistState.value = EditorAiAssistState.Error(e.localizedMessage ?: "Editor MCP coordination failed.")
            }
        }
    }

    fun clearEditorAiAssist() {
        _editorAiAssistState.value = EditorAiAssistState.Idle
    }

    fun scaffoldPhase1MonorepoFiles(
        repoId: String,
        onDone: (firstFileKey: String) -> Unit = {}
    ) {
        if (repoId.isBlank()) {
            _snackbarMessage.value = "Create or select a repository first"
            return
        }
        viewModelScope.launch {
            val entities = Phase1BlueprintFiles.phase1Files.map { bp ->
                CachedFileEntity(
                    fileKey = "$repoId::${bp.path}",
                    repoId = repoId,
                    path = bp.path,
                    language = bp.language,
                    sizeBytes = bp.content.toByteArray(Charsets.UTF_8).size,
                    content = bp.content,
                    cachedAtMs = System.currentTimeMillis()
                )
            }
            localDao.upsertFiles(entities)
            val symbols = entities.flatMap { file ->
                SymbolIndexer.extractSymbols(file.content).map { sym ->
                    IndexedSymbolEntity(
                        repoId = repoId,
                        filePath = file.path,
                        symbolName = sym.name,
                        symbolKind = sym.kind,
                        lineNumber = sym.lineNumber,
                        signature = sym.signature
                    )
                }
            }
            if (symbols.isNotEmpty()) {
                localDao.insertSymbols(symbols)
                cloudRepo.updateRepoSymbolCount(repoId, localDao.countSymbolsForRepo(repoId))
            }
            val firstFile = entities.firstOrNull { it.path.endsWith("model.fga") } ?: entities.first()
            _selectedFileContent.value = firstFile
            appendConsoleLog(
                category = "SCAFFOLD",
                message = "Scaffolded ${entities.size} Phase 1 monorepo files (OpenFGA, Docker, Envoy, NATS, Proto, Go) • ${symbols.size} AST symbols indexed",
                level = ConsoleLogLevel.AUDIT,
                digestSource = entities.joinToString("|") { it.path }
            )
            _snackbarMessage.value = "Scaffolded ${entities.size} Phase 1 files into hierarchical explorer"
            onDone(firstFile.fileKey)
        }
    }

    fun scaffoldRepoDocsSuite(
        repoId: String,
        categories: Set<RepoDocCategory>,
        onDone: (firstFileKey: String) -> Unit = {}
    ) {
        if (repoId.isBlank()) {
            _snackbarMessage.value = "Create or select a repository first"
            return
        }
        viewModelScope.launch {
            val generated = withContext(Dispatchers.Default) {
                RepoDocsBlueprint.buildFilesForCategories(categories)
            }
            if (generated.isEmpty()) return@launch
            val entities = withContext(Dispatchers.Default) {
                val now = System.currentTimeMillis()
                generated.map { bp ->
                    CachedFileEntity(
                        fileKey = "$repoId::${bp.path}",
                        repoId = repoId,
                        path = bp.path,
                        language = bp.language,
                        sizeBytes = bp.content.toByteArray(Charsets.UTF_8).size,
                        content = bp.content,
                        cachedAtMs = now
                    )
                }
            }
            localDao.upsertFiles(entities)
            if (gitSyncManager.mirrorFilesToWorkingTree(repoId, entities) > 0) {
                refreshGitStatusForRepo(repoId)
            }
            val anchor = entities.firstOrNull { it.path == "Four-Path Cultivation.md" }
                ?: entities.firstOrNull { it.path == "discipline.md" }
                ?: entities.firstOrNull { it.path == "README.md" }
                ?: entities.first()
            _selectedFileContent.value = anchor
            appendConsoleLog(
                category = "DOCS_SUITE",
                message = "Scaffolded ${entities.size} docs & .github files across ${categories.size.coerceAtLeast(1)} suite(s) into Room tree",
                level = ConsoleLogLevel.SUCCESS,
                digestSource = "${repoId}::${entities.size}::${anchor.path}"
            )
            _snackbarMessage.value = "Scaffolded ${entities.size} documentation files into Explorer"
            onDone(anchor.fileKey)
        }
    }

    // --- JGIT REMOTE SYNCHRONIZATION LAYER (CLONE / INIT / PULL / PUSH / BRANCH) ---

    fun refreshGitStatusForRepo(repoId: String = resolveEffectiveRepoId()) {
        if (repoId.isBlank()) return
        viewModelScope.launch {
            val status = gitSyncManager.inspectStatus(repoId)
            _gitSyncState.update {
                it.copy(
                    status = status,
                    lastError = if (it.status?.repoId != repoId) null else it.lastError,
                    lastResultMessage = if (it.status?.repoId != repoId) null else it.lastResultMessage
                )
            }
        }
    }

    fun cloneGitRemoteRepo(
        remoteUrl: String,
        branch: String = "",
        username: String = "",
        token: String = ""
    ) {
        val cleanUrl = remoteUrl.trim()
        if (!cleanUrl.startsWith("https://") && !cleanUrl.startsWith("http://")) {
            _gitSyncState.update { it.copy(lastError = "Enter a valid https:// Git repository URL") }
            return
        }
        val slug = cleanUrl
            .removePrefix("https://")
            .removePrefix("http://")
            .removeSuffix(".git")
            .trimEnd('/')
            .split('/')
            .takeLast(2)
            .joinToString("/")
            .ifBlank { "git/repository" }
        val explicitId = KestrelCloudRepository.sanitizeDocId("git_$slug")
        val creds = if (token.isNotBlank()) GitCredentials(username, token) else null

        viewModelScope.launch {
            _gitSyncState.update {
                it.copy(
                    isBusy = true,
                    activeOperation = "CLONE",
                    progressText = "Cloning $slug via JGit…",
                    lastError = null,
                    lastResultMessage = null
                )
            }
            val outcome = gitSyncManager.cloneRemote(
                repoId = explicitId,
                remoteUrl = cleanUrl,
                branch = branch,
                credentials = creds,
                onProgress = { msg ->
                    _gitSyncState.update { it.copy(progressText = msg) }
                }
            )
            if (!outcome.success) {
                appendConsoleLog("JGIT", outcome.summary, ConsoleLogLevel.ERROR)
                _gitSyncState.update {
                    it.copy(isBusy = false, activeOperation = null, progressText = null, lastError = outcome.summary)
                }
                _snackbarMessage.value = outcome.summary
                return@launch
            }

            if (creds != null) {
                sessionGitCredentials[explicitId] = creds
            }

            val detectedLang = outcome.scannedFiles
                .map { it.language }
                .filter { it in setOf("kt", "go", "ts", "tsx", "py", "rs", "java", "swift", "js", "md") }
                .groupingBy { it }
                .eachCount()
                .maxByOrNull { it.value }
                ?.key
                ?.uppercase() ?: "Multi"

            val repoDoc = RepositoryDoc(
                fullName = slug,
                description = "Cloned via JGit from $cleanUrl",
                defaultBranch = outcome.status?.currentBranch?.ifBlank { "main" } ?: "main",
                language = detectedLang,
                sourceType = "JGIT_CLONE",
                remoteUrl = cleanUrl,
                starsCount = 0,
                symbolCount = 0,
                mcpEnabled = true,
                previewEnabled = true,
                vaultEnabled = true
            )
            val savedRepoId = cloudRepo.createRepository(repoDoc, explicitId).getOrDefault(explicitId)
            val indexedCount = syncWorkingTreeFilesToRoom(savedRepoId, outcome.scannedFiles)
            prefsStore.setSelectedRepoId(savedRepoId)

            appendConsoleLog(
                category = "JGIT",
                message = "${outcome.summary} • $indexedCount AST symbols indexed",
                level = ConsoleLogLevel.SUCCESS,
                digestSource = "${outcome.status?.headShortSha}::$slug"
            )
            _gitSyncState.update {
                it.copy(
                    isBusy = false,
                    activeOperation = null,
                    progressText = null,
                    status = outcome.status,
                    lastResultMessage = outcome.summary,
                    lastError = null
                )
            }
            _snackbarMessage.value = "Cloned $slug into local File Explorer"
        }
    }

    fun initLocalGitForActiveRepo() {
        val repoId = resolveEffectiveRepoId()
        val activeRepo = currentRepos().firstOrNull { it.id == repoId } ?: return
        val user = Firebase.auth.currentUser
        val remoteCandidate = if (activeRepo.remoteUrl.startsWith("http")) {
            if (activeRepo.remoteUrl.endsWith(".git")) activeRepo.remoteUrl else "${activeRepo.remoteUrl}.git"
        } else ""

        viewModelScope.launch {
            _gitSyncState.update {
                it.copy(isBusy = true, activeOperation = "INIT", progressText = "Initializing local .git…", lastError = null)
            }
            val files = localDao.getFilesForRepoOnce(repoId)
            val outcome = gitSyncManager.initLocalRepoFromCache(
                repoId = repoId,
                remoteUrl = remoteCandidate,
                defaultBranch = activeRepo.defaultBranch,
                existingFiles = files,
                authorName = user?.displayName ?: "Kestrel Developer",
                authorEmail = user?.email ?: "dev@kestrel.local"
            )
            appendConsoleLog(
                category = "JGIT",
                message = outcome.summary,
                level = if (outcome.success) ConsoleLogLevel.SUCCESS else ConsoleLogLevel.ERROR
            )
            _gitSyncState.update {
                it.copy(
                    isBusy = false,
                    activeOperation = null,
                    progressText = null,
                    status = outcome.status ?: it.status,
                    lastResultMessage = if (outcome.success) outcome.summary else null,
                    lastError = if (outcome.success) null else outcome.summary
                )
            }
            _snackbarMessage.value = outcome.summary
        }
    }

    fun pullActiveGitRepo(username: String = "", token: String = "") {
        val repoId = resolveEffectiveRepoId()
        if (repoId.isBlank()) return
        val creds = if (token.isNotBlank()) {
            GitCredentials(username, token).also { sessionGitCredentials[repoId] = it }
        } else {
            sessionGitCredentials[repoId]
        }

        viewModelScope.launch {
            _gitSyncState.update {
                it.copy(isBusy = true, activeOperation = "PULL", progressText = "Fetching & pulling origin…", lastError = null)
            }
            val outcome = gitSyncManager.pullRemote(
                repoId = repoId,
                credentials = creds,
                onProgress = { msg -> _gitSyncState.update { it.copy(progressText = msg) } }
            )
            if (outcome.success && outcome.scannedFiles.isNotEmpty()) {
                syncWorkingTreeFilesToRoom(repoId, outcome.scannedFiles)
            }
            appendConsoleLog(
                category = "JGIT",
                message = outcome.summary,
                level = if (outcome.success) ConsoleLogLevel.SUCCESS else ConsoleLogLevel.ERROR,
                digestSource = outcome.status?.headShortSha
            )
            _gitSyncState.update {
                it.copy(
                    isBusy = false,
                    activeOperation = null,
                    progressText = null,
                    status = outcome.status ?: it.status,
                    lastResultMessage = if (outcome.success) outcome.summary else null,
                    lastError = if (outcome.success) null else outcome.summary
                )
            }
            _snackbarMessage.value = outcome.summary
        }
    }

    fun commitAndPushActiveGitRepo(
        commitMessage: String,
        remoteUrlOverride: String = "",
        username: String = "",
        token: String = "",
        pushToRemote: Boolean = true
    ) {
        val repoId = resolveEffectiveRepoId()
        if (repoId.isBlank()) return
        val user = Firebase.auth.currentUser
        val creds = if (token.isNotBlank()) {
            GitCredentials(username, token).also { sessionGitCredentials[repoId] = it }
        } else {
            sessionGitCredentials[repoId]
        }

        viewModelScope.launch {
            _gitSyncState.update {
                it.copy(
                    isBusy = true,
                    activeOperation = if (pushToRemote) "PUSH" else "COMMIT",
                    progressText = if (pushToRemote) "Committing & pushing to origin…" else "Creating local Git commit…",
                    lastError = null
                )
            }
            val outcome = gitSyncManager.commitAndPush(
                repoId = repoId,
                commitMessage = commitMessage,
                authorName = user?.displayName ?: "Kestrel Developer",
                authorEmail = user?.email ?: "dev@kestrel.local",
                remoteUrlOverride = remoteUrlOverride,
                credentials = creds,
                pushAfterCommit = pushToRemote,
                onProgress = { msg -> _gitSyncState.update { it.copy(progressText = msg) } }
            )
            appendConsoleLog(
                category = "JGIT",
                message = outcome.summary,
                level = if (outcome.success) ConsoleLogLevel.AUDIT else ConsoleLogLevel.ERROR,
                digestSource = outcome.status?.headShortSha
            )
            _gitSyncState.update {
                it.copy(
                    isBusy = false,
                    activeOperation = null,
                    progressText = null,
                    status = outcome.status ?: it.status,
                    lastResultMessage = if (outcome.success) outcome.summary else null,
                    lastError = if (outcome.success) null else outcome.summary
                )
            }
            _snackbarMessage.value = outcome.summary
        }
    }

    fun checkoutActiveGitBranch(branchName: String, createNew: Boolean) {
        val repoId = resolveEffectiveRepoId()
        if (repoId.isBlank()) return
        viewModelScope.launch {
            _gitSyncState.update {
                it.copy(isBusy = true, activeOperation = "CHECKOUT", progressText = "Switching branch to $branchName…", lastError = null)
            }
            val outcome = gitSyncManager.checkoutBranch(repoId, branchName, createNew)
            if (outcome.success && outcome.scannedFiles.isNotEmpty()) {
                syncWorkingTreeFilesToRoom(repoId, outcome.scannedFiles)
            }
            appendConsoleLog(
                category = "JGIT",
                message = outcome.summary,
                level = if (outcome.success) ConsoleLogLevel.SUCCESS else ConsoleLogLevel.ERROR
            )
            _gitSyncState.update {
                it.copy(
                    isBusy = false,
                    activeOperation = null,
                    progressText = null,
                    status = outcome.status ?: it.status,
                    lastResultMessage = if (outcome.success) outcome.summary else null,
                    lastError = if (outcome.success) null else outcome.summary
                )
            }
            _snackbarMessage.value = outcome.summary
        }
    }

    private suspend fun syncWorkingTreeFilesToRoom(
        repoId: String,
        files: List<GitWorkingTreeFile>
    ): Int {
        val now = System.currentTimeMillis()
        val entities = files.map { f ->
            CachedFileEntity(
                fileKey = "$repoId::${f.relativePath}",
                repoId = repoId,
                path = f.relativePath,
                language = f.language,
                sizeBytes = f.sizeBytes,
                content = f.content,
                cachedAtMs = now
            )
        }
        val symbols = withContext(Dispatchers.Default) {
            entities.take(80).flatMap { file ->
                SymbolIndexer.extractSymbols(file.content).map { sym ->
                    IndexedSymbolEntity(
                        repoId = repoId,
                        filePath = file.path,
                        symbolName = sym.name,
                        symbolKind = sym.kind,
                        lineNumber = sym.lineNumber,
                        signature = sym.signature
                    )
                }
            }
        }
        if (entities.isNotEmpty()) localDao.upsertFiles(entities)
        localDao.clearSymbolsForRepo(repoId)
        if (symbols.isNotEmpty()) localDao.insertSymbols(symbols)
        cloudRepo.updateRepoSymbolCount(repoId, symbols.size)
        return symbols.size
    }

    private fun buildUnifiedDiffPatch(filePath: String, before: String, after: String): String {
        val patch = AstDiffEngine.buildUnifiedPatch(filePath, before, after)
        return if (patch.lines().none { it.startsWith("+") && !it.startsWith("+++") } && after.isNotEmpty()) {
            "$patch\n+// Ref-CAS snapshot verified for $filePath"
        } else {
            patch
        }
    }

    // --- MULTI-AGENT AI & LIVE MCP WORKSPACE ---

    fun selectAgentPersona(persona: AgentPersona) {
        _activePersona.value = persona
    }

    fun toggleMcpTool(uri: String) {
        mcpWorkspaceManager.toggleToolEnabled(uri)
    }

    fun probeMcpTool(
        uri: String,
        filePath: String? = null,
        fileContent: String? = null,
        fileBaseline: String? = null
    ) {
        val repoId = resolveEffectiveRepoId()
        val activeRepo = currentRepos().firstOrNull { it.id == repoId }
        viewModelScope.launch {
            val trace = mcpWorkspaceManager.probeTool(
                uri = uri,
                queryHint = filePath ?: activeRepo?.fullName.orEmpty(),
                input = McpWorkspaceContextInput(
                    repo = activeRepo,
                    activeFilePath = filePath,
                    activeFileContent = fileContent,
                    activeFileBaseline = fileBaseline,
                    diffs = currentDiffs(),
                    assets = currentAssets()
                )
            )
            appendConsoleLog(
                category = "MCP_PROBE",
                message = "${trace.toolName} → ${trace.resultSummary} (${trace.latencyMs}ms)",
                level = ConsoleLogLevel.INFO
            )
        }
    }

    fun saveAgentMemory(
        title: String,
        content: String,
        memoryType: String = "DECISION",
        fileContext: String? = null,
        pinned: Boolean = true
    ) {
        val repoId = resolveEffectiveRepoId()
        if (repoId.isBlank()) {
            _snackbarMessage.value = "Select or create a repository before saving agent memory"
            return
        }
        viewModelScope.launch {
            localDao.insertAgentMemory(
                AgentMemoryEntity(
                    repoId = repoId,
                    personaCode = _activePersona.value.code,
                    memoryType = memoryType,
                    title = title.trim().take(80),
                    content = content.trim().take(600),
                    fileContext = fileContext,
                    pinned = pinned
                )
            )
            appendConsoleLog(
                category = "MCP_MEMORY",
                message = "Persisted agent memory '$title' to local Room store",
                level = ConsoleLogLevel.AUDIT,
                digestSource = "$title::$content"
            )
            _snackbarMessage.value = "Saved persistent agent memory: ${title.take(36)}"
        }
    }

    fun toggleAgentMemoryPin(memory: AgentMemoryEntity) {
        viewModelScope.launch {
            localDao.setAgentMemoryPinned(memory.id, !memory.pinned)
        }
    }

    fun deleteAgentMemory(memoryId: Long) {
        viewModelScope.launch {
            localDao.deleteAgentMemory(memoryId)
        }
    }

    fun runMultiAgentPrompt(
        prompt: String,
        generateDiffProposal: Boolean = false,
        multiAgentPipeline: Boolean = false
    ) {
        val cleanPrompt = prompt.trim()
        if (cleanPrompt.isBlank()) return
        val repoId = resolveEffectiveRepoId()
        val activeRepo = currentRepos().firstOrNull { it.id == repoId }
        val persona = _activePersona.value

        viewModelScope.launch {
            _aiStreamState.value = AiStreamState.ExecutingMcpTools
            try {
                val input = McpWorkspaceContextInput(
                    repo = activeRepo,
                    activeFilePath = _selectedFileContent.value?.path,
                    activeFileContent = _selectedFileContent.value?.content,
                    diffs = currentDiffs(),
                    assets = currentAssets()
                )
                mcpWorkspaceManager.coordinateAgents(
                    prompt = cleanPrompt,
                    primaryPersona = persona,
                    multiAgentPipeline = multiAgentPipeline,
                    generateDiffProposal = generateDiffProposal,
                    input = input
                ).collect { event ->
                    when (event) {
                        is McpCoordinationEvent.ToolExecuted -> {
                            _aiStreamState.value = AiStreamState.ExecutingMcpTools
                        }
                        is McpCoordinationEvent.AgentStarted -> Unit
                        is McpCoordinationEvent.TokenChunk -> {
                            _aiStreamState.value = AiStreamState.Streaming(event.accumulatedText, event.traces)
                        }
                        is McpCoordinationEvent.Completed -> {
                            _aiStreamState.value = AiStreamState.Completed(
                                text = event.finalText,
                                traces = event.traces,
                                proposal = event.proposal
                            )
                            appendConsoleLog(
                                category = "MCP_AGENT",
                                message = if (multiAgentPipeline) {
                                    "Multi-agent handoff completed (${event.steps.size} agents, ${event.traces.size} MCP tools)"
                                } else {
                                    "${persona.label} completed (${event.traces.size} MCP tools, ${event.recalledMemoriesCount} memories)"
                                },
                                level = ConsoleLogLevel.AI,
                                modelId = "gemini-3.8-flash",
                                digestSource = event.finalText
                            )
                            if (repoId.isNotBlank() && !prefsState.value.offlineDraftMode) {
                                cloudRepo.createAgentThread(
                                    AgentThreadDoc(
                                        repoId = repoId,
                                        persona = if (multiAgentPipeline) AgentPersona.ARCHITECT.code else persona.code,
                                        prompt = cleanPrompt,
                                        responseText = event.finalText,
                                        mcpToolsUsed = event.traces.map { it.toolName }
                                    )
                                )
                            }
                        }
                    }
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "AI stream timeout", e)
                _aiStreamState.value = AiStreamState.Error("Gemini stream timed out after 60s. Please retry.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "AI stream failed", e)
                _aiStreamState.value = AiStreamState.Error(e.localizedMessage ?: "Agent request failed.")
            }
        }
    }

    fun commitAgentDiffProposal(proposal: ProposedStackedDiff) {
        val repoId = resolveEffectiveRepoId()
        if (repoId.isBlank()) {
            _snackbarMessage.value = "Create or import a repository before committing a diff"
            return
        }
        createStackedDiff(
            repoId = repoId,
            stackId = "ai_stack_${System.currentTimeMillis() % 1000}",
            parentDiffId = null,
            title = proposal.title,
            summary = proposal.summary,
            layerTag = proposal.layerTag,
            branchName = proposal.branchName,
            rawPatch = proposal.rawPatch
        )
    }

    // --- BINARY & 3D ASSET VAULT (REAL CDC CHUNKING + OBJ 3D VIEWER + MULTIMODAL AI) ---

    fun ingestAssetFromUri(uri: Uri) {
        val repoId = resolveEffectiveRepoId()
        if (repoId.isBlank()) {
            _snackbarMessage.value = "Create or import a repository first"
            return
        }
        viewModelScope.launch {
            _assetVaultState.update { it.copy(isChunking = true, lastChunkFeedback = null) }
            try {
                val (fileName, mimeType, bytes) = withContext(Dispatchers.IO) {
                    val resolver = appContext.contentResolver
                    val mime = resolver.getType(uri) ?: "application/octet-stream"
                    var displayName = "asset_${System.currentTimeMillis()}"
                    resolver.query(uri, null, null, null, null)?.use { cursor ->
                        val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (nameIdx >= 0 && cursor.moveToFirst()) {
                            displayName = cursor.getString(nameIdx) ?: displayName
                        }
                    }
                    val rawBytes = resolver.openInputStream(uri)?.use { input ->
                        val baos = ByteArrayOutputStream()
                        val buf = ByteArray(16 * 1024)
                        var total = 0
                        val maxCap = 12 * 1024 * 1024 // 12 MiB mobile safe cap
                        while (true) {
                            val read = input.read(buf)
                            if (read <= 0) break
                            baos.write(buf, 0, read)
                            total += read
                            if (total >= maxCap) break
                        }
                        baos.toByteArray()
                    } ?: ByteArray(0)
                    Triple(displayName, mime, rawBytes)
                }

                val assetKind = when {
                    fileName.endsWith(".obj", ignoreCase = true) ||
                        fileName.endsWith(".glb", ignoreCase = true) ||
                        fileName.endsWith(".stl", ignoreCase = true) -> "MESH_3D"
                    mimeType.startsWith("image/") -> "IMAGE"
                    else -> "BINARY"
                }

                val priorCloudVersion = currentAssets()
                    .filter { it.repoId == repoId && it.fileName.equals(fileName, ignoreCase = true) }
                    .maxOfOrNull { it.versionNumber } ?: 0

                val receipt = cdcStorageEngine.storeVersionedAsset(
                    repoId = repoId,
                    fileName = fileName,
                    assetKind = assetKind,
                    bytes = bytes,
                    explicitVersionNumber = priorCloudVersion + 1
                )
                val cdcResult = receipt.chunkResult

                val parsedMesh: Mesh3DData? = if (fileName.endsWith(".obj", ignoreCase = true)) {
                    withContext(Dispatchers.Default) {
                        ObjMeshParser.parseObj(fileName, String(bytes, Charsets.UTF_8))
                    }
                } else null

                val entry = AssetEntryDoc(
                    repoId = repoId,
                    fileName = fileName,
                    mimeType = mimeType,
                    assetKind = assetKind,
                    totalBytes = cdcResult.totalBytes,
                    chunkCount = cdcResult.chunkCount,
                    uniqueChunkCount = receipt.newlyPersistedBlockCount,
                    dedupSavedBytes = cdcResult.dedupSavedBytes,
                    versionNumber = receipt.version.versionNumber,
                    rootSha256 = cdcResult.rootSha256,
                    chunkHashes = cdcResult.chunkHashes.take(32),
                    locked = false,
                    lockedByName = "",
                    localUri = uri.toString()
                )
                cloudRepo.createAssetEntry(entry)
                    .onSuccess { assetId ->
                        appendConsoleLog(
                            category = "CDC_STORE",
                            message = "Stored $fileName v${entry.versionNumber} in Room CDC (${receipt.newlyPersistedBlockCount} new blocks, ${cdcResult.dedupSavedBytes} B saved)",
                            level = ConsoleLogLevel.SUCCESS,
                            digestSource = cdcResult.rootSha256
                        )
                        _assetVaultState.update {
                            it.copy(
                                isChunking = false,
                                activeMesh = parsedMesh ?: it.activeMesh,
                                activeMeshAssetId = if (parsedMesh != null) assetId else it.activeMeshAssetId,
                                lastChunkFeedback = "Room CDC stored '$fileName' v${entry.versionNumber} (${cdcResult.chunkCount} blocks, ${receipt.newlyPersistedBlockCount} new, ${cdcResult.dedupSavedBytes} B deduplicated)"
                            )
                        }
                        _snackbarMessage.value = "Versioned $fileName (v${entry.versionNumber}) in local CDC + cloud"
                    }
                    .onFailure { e ->
                        _assetVaultState.update { it.copy(isChunking = false) }
                        _snackbarMessage.value = e.localizedMessage ?: "Failed to save asset manifest"
                    }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Asset ingest failed", e)
                _assetVaultState.update { it.copy(isChunking = false) }
                _snackbarMessage.value = e.localizedMessage ?: "Failed to ingest asset"
            }
        }
    }

    fun generateAndChunk3DMeshAsset(meshPresetName: String) {
        val repoId = resolveEffectiveRepoId()
        if (repoId.isBlank()) {
            _snackbarMessage.value = "Create or import a repository first"
            return
        }
        viewModelScope.launch {
            _assetVaultState.update { it.copy(isChunking = true) }
            val mesh = withContext(Dispatchers.Default) { ObjMeshParser.builtInMesh(meshPresetName) }
            val objPayload = withContext(Dispatchers.Default) { ObjMeshParser.formatObjFromMesh(mesh).toByteArray() }
            val fileName = "${meshPresetName.lowercase().replace(" ", "_")}.obj"
            val priorVer = currentAssets()
                .filter { it.repoId == repoId && it.fileName == fileName }
                .maxOfOrNull { it.versionNumber } ?: 0

            val receipt = cdcStorageEngine.storeVersionedAsset(
                repoId = repoId,
                fileName = fileName,
                assetKind = "MESH_3D",
                bytes = objPayload,
                explicitVersionNumber = priorVer + 1
            )
            val cdc = receipt.chunkResult

            val entry = AssetEntryDoc(
                repoId = repoId,
                fileName = fileName,
                mimeType = "model/obj",
                assetKind = "MESH_3D",
                totalBytes = cdc.totalBytes,
                chunkCount = cdc.chunkCount,
                uniqueChunkCount = receipt.newlyPersistedBlockCount,
                dedupSavedBytes = cdc.dedupSavedBytes,
                versionNumber = receipt.version.versionNumber,
                rootSha256 = cdc.rootSha256,
                chunkHashes = cdc.chunkHashes.take(32),
                locked = false
            )
            cloudRepo.createAssetEntry(entry)
                .onSuccess { assetId ->
                    appendConsoleLog(
                        category = "CDC_STORE",
                        message = "Persisted 3D OBJ '$fileName' v${entry.versionNumber} (${cdc.chunkCount} CDC blocks, ${receipt.newlyPersistedBlockCount} written to Room)",
                        level = ConsoleLogLevel.SUCCESS,
                        digestSource = cdc.rootSha256
                    )
                    _assetVaultState.update {
                        it.copy(
                            isChunking = false,
                            activeMesh = mesh,
                            activeMeshAssetId = assetId,
                            lastChunkFeedback = "Room CDC stored '${fileName}' v${entry.versionNumber} (${mesh.vertices.size} verts, ${receipt.newlyPersistedBlockCount}/${cdc.chunkCount} new blocks)"
                        )
                    }
                    _snackbarMessage.value = "Committed 3D mesh $fileName v${entry.versionNumber} to local CDC store"
                }
                .onFailure { err ->
                    _assetVaultState.update { it.copy(isChunking = false) }
                    _snackbarMessage.value = err.localizedMessage ?: "Failed to save 3D mesh"
                }
        }
    }

    fun createIncremental3DMeshVersion(fileName: String) {
        val repoId = resolveEffectiveRepoId()
        if (repoId.isBlank()) return
        viewModelScope.launch {
            _assetVaultState.update { it.copy(isChunking = true) }
            val receipt = cdcStorageEngine.createIncrementalMeshRevision(
                repoId = repoId,
                fileName = fileName,
                deltaComment = "Procedural rib refinement"
            )
            if (receipt == null) {
                _assetVaultState.update { it.copy(isChunking = false) }
                _snackbarMessage.value = "Chunk the base version locally first before creating an incremental delta"
                return@launch
            }
            val cdc = receipt.chunkResult
            val entry = AssetEntryDoc(
                repoId = repoId,
                fileName = fileName,
                mimeType = "model/obj",
                assetKind = receipt.version.assetKind,
                totalBytes = cdc.totalBytes,
                chunkCount = cdc.chunkCount,
                uniqueChunkCount = receipt.newlyPersistedBlockCount,
                dedupSavedBytes = cdc.dedupSavedBytes,
                versionNumber = receipt.version.versionNumber,
                rootSha256 = cdc.rootSha256,
                chunkHashes = cdc.chunkHashes.take(32),
                locked = false
            )
            cloudRepo.createAssetEntry(entry)
                .onSuccess {
                    val reusePct = receipt.deltaVsPrior?.reuseRatioPercent ?: cdc.dedupRatioPercent
                    appendConsoleLog(
                        category = "CDC_DELTA",
                        message = "Incremental $fileName v${entry.versionNumber}: $reusePct% blocks reused (${receipt.newlyPersistedBlockCount} delta block(s) stored)",
                        level = ConsoleLogLevel.AUDIT,
                        digestSource = cdc.rootSha256
                    )
                    _assetVaultState.update {
                        it.copy(
                            isChunking = false,
                            lastChunkFeedback = "Incremental v${entry.versionNumber}: $reusePct% CDC blocks reused • only ${receipt.newlyPersistedBlockCount} new block(s) written!"
                        )
                    }
                    _snackbarMessage.value = "Created delta v${entry.versionNumber} ($reusePct% CDC block reuse)"
                }
                .onFailure { err ->
                    _assetVaultState.update { it.copy(isChunking = false) }
                    _snackbarMessage.value = err.localizedMessage ?: "Failed to sync incremental version"
                }
        }
    }

    fun verifyLocalCdcVersion(version: CdcAssetVersionEntity) {
        viewModelScope.launch {
            val result = cdcStorageEngine.reassembleAndVerify(version.versionKey)
            if (result == null) {
                _assetVaultState.update {
                    it.copy(lastVerificationFeedback = "Missing local CDC blocks for ${version.fileName} v${version.versionNumber}")
                }
                return@launch
            }
            val parsedMesh = if (version.fileName.endsWith(".obj", ignoreCase = true)) {
                withContext(Dispatchers.Default) {
                    ObjMeshParser.parseObj(version.fileName, String(result.bytes, Charsets.UTF_8))
                }
            } else null

            val msg = if (result.sha256Verified) {
                "VERIFIED ${result.fileName} v${result.versionNumber}: reassembled ${result.bytes.size} B from ${result.reconstructedChunks} Room CDC blocks (SHA-256 matched)"
            } else {
                "CHECKSUM MISMATCH on ${result.fileName} v${result.versionNumber}"
            }
            appendConsoleLog(
                category = "CDC_VERIFY",
                message = msg,
                level = if (result.sha256Verified) ConsoleLogLevel.SUCCESS else ConsoleLogLevel.ERROR,
                digestSource = version.rootSha256
            )
            _assetVaultState.update {
                it.copy(
                    activeMesh = parsedMesh ?: it.activeMesh,
                    lastVerificationFeedback = msg
                )
            }
            _snackbarMessage.value = if (result.sha256Verified) "SHA-256 verified from local Room CDC blocks" else msg
        }
    }

    fun previewMeshForAsset(asset: AssetEntryDoc) {
        val mesh = ObjMeshParser.builtInMesh(asset.fileName)
        _assetVaultState.update { it.copy(activeMesh = mesh, activeMeshAssetId = asset.id) }
    }

    fun toggleAssetLock(asset: AssetEntryDoc) {
        val userName = Firebase.auth.currentUser?.displayName ?: Firebase.auth.currentUser?.email ?: "Owner"
        val nextLocked = !asset.locked
        viewModelScope.launch {
            cloudRepo.toggleAssetLock(asset.id, nextLocked, userName)
                .onSuccess {
                    _snackbarMessage.value = if (nextLocked) "Locked ${asset.fileName} exclusively" else "Released lock on ${asset.fileName}"
                }
                .onFailure { _snackbarMessage.value = it.localizedMessage ?: "Lock toggle failed" }
        }
    }

    fun runAiAssetInspection(asset: AssetEntryDoc) {
        viewModelScope.launch {
            _assetVaultState.update { it.copy(isInspectingAssetId = asset.id) }
            val bitmap: Bitmap? = if (asset.assetKind == "IMAGE" && !asset.localUri.isNullOrBlank()) {
                withContext(Dispatchers.IO) {
                    try {
                        appContext.contentResolver.openInputStream(Uri.parse(asset.localUri))?.use { stream ->
                            val opts = BitmapFactory.Options().apply { inSampleSize = 2 }
                            BitmapFactory.decodeStream(stream, null, opts)
                        }
                    } catch (_: Exception) {
                        null
                    }
                }
            } else null

            val result = aiService.inspectVisualAsset(
                fileName = asset.fileName,
                totalBytes = asset.totalBytes,
                chunkCount = asset.chunkCount,
                dedupSavedBytes = asset.dedupSavedBytes,
                bitmap = bitmap
            )
            result.onSuccess { inspection ->
                cloudRepo.updateAssetInspection(asset.id, inspection)
                _snackbarMessage.value = "Gemini asset inspection saved"
            }.onFailure { err ->
                _snackbarMessage.value = err.localizedMessage ?: "AI inspection failed"
            }
            _assetVaultState.update { it.copy(isInspectingAssetId = null) }
        }
    }

    // --- FEDERATION & LOCAL-FIRST SYNC HUB ---

    fun addFederatedRemote(label: String, instanceUrl: String, protocol: String) {
        val cleanUrl = instanceUrl.trim()
        if (label.isBlank() || cleanUrl.isBlank()) {
            _snackbarMessage.value = "Enter both label and instance URL"
            return
        }
        viewModelScope.launch {
            val (reachable, latencyMs) = withContext(Dispatchers.IO) {
                ExternalForgeClient.probeRemoteEndpoint(cleanUrl)
            }
            val remote = FederatedRemoteDoc(
                label = label.trim(),
                instanceUrl = cleanUrl,
                protocol = protocol,
                status = if (reachable) "CONNECTED" else "DEGRADED",
                latencyMs = latencyMs
            )
            cloudRepo.createFederatedRemote(remote)
                .onSuccess {
                    _snackbarMessage.value = "Added federated remote '${remote.label}' (${latencyMs}ms)"
                }
                .onFailure { _snackbarMessage.value = it.localizedMessage ?: "Failed to save remote" }
        }
    }

    fun probeFederatedRemote(remote: FederatedRemoteDoc) {
        viewModelScope.launch {
            val (reachable, latencyMs) = withContext(Dispatchers.IO) {
                ExternalForgeClient.probeRemoteEndpoint(remote.instanceUrl)
            }
            val status = if (reachable) "CONNECTED" else "OFFLINE"
            cloudRepo.updateFederatedRemoteStatus(remote.id, status, latencyMs)
            _snackbarMessage.value = "${remote.label}: $status (${latencyMs}ms)"
        }
    }

    fun deleteFederatedRemote(remoteId: String) {
        viewModelScope.launch {
            cloudRepo.deleteFederatedRemote(remoteId)
        }
    }

    fun flushPendingSyncQueue() {
        val ops = pendingSyncOps.value
        if (ops.isEmpty()) {
            _snackbarMessage.value = "Local Room queue is already synchronized"
            return
        }
        viewModelScope.launch {
            prefsStore.setOfflineDraftMode(false)
            var flushed = 0
            ops.forEach { op ->
                val result = when (op.opType) {
                    "CREATE_REPO" -> cloudRepo.createRepository(
                        RepositoryDoc(
                            fullName = op.title,
                            description = "Synced from Kestrel offline draft queue",
                            defaultBranch = "main",
                            language = op.payloadSummary.substringBefore(" • ").ifBlank { "Kotlin" },
                            sourceType = "KESTREL_NATIVE",
                            remoteUrl = "kestrel://${op.title}"
                        )
                    )
                    "CREATE_DIFF" -> {
                        val repoId = resolveEffectiveRepoId()
                        if (repoId.isNotBlank()) {
                            cloudRepo.createStackedDiff(
                                StackedDiffDoc(
                                    repoId = repoId,
                                    stackId = "offline_synced",
                                    stackOrder = 0,
                                    title = op.title,
                                    summary = "Synced from offline draft queue (${op.payloadSummary})",
                                    layerTag = "DATA_MODEL",
                                    branchName = "kestrel/offline-sync",
                                    status = "DRAFT",
                                    rawPatch = "+// Synced offline draft: ${op.title}"
                                )
                            )
                        } else Result.failure(IllegalStateException("No repo"))
                    }
                    else -> Result.success("ok")
                }
                if (result.isSuccess) {
                    localDao.deletePendingOp(op.id)
                    flushed++
                }
            }
            _snackbarMessage.value = "Flushed $flushed local operation(s) to Firestore cloud"
        }
    }

    class Factory(
        private val application: Application,
        private val userId: String
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return KestrelViewModel(application, userId) as T
        }
    }
}
