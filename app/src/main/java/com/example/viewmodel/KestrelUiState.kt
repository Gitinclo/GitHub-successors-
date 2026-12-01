package com.example.viewmodel

import com.example.core.Mesh3DData
import com.example.data.ai.McpToolTrace
import com.example.data.ai.ProposedStackedDiff
import com.example.data.cloud.AgentPersona
import com.example.data.cloud.AgentThreadDoc
import com.example.data.cloud.AssetEntryDoc
import com.example.data.cloud.FederatedRemoteDoc
import com.example.data.cloud.RepositoryDoc
import com.example.data.cloud.StackedDiffDoc
import com.example.data.git.GitRepoStatus
import com.example.data.local.CachedFileEntity
import com.example.data.local.IndexedSymbolEntity
import com.example.data.local.PendingSyncOpEntity
import com.example.data.local.WorkspacePrefsState
import com.example.data.remote.GitHubPullRequestDto
import com.example.data.remote.GitHubRepoDto

sealed interface CloudDataState<out T> {
    data object Loading : CloudDataState<Nothing>
    data class Success<T>(val data: T) : CloudDataState<T>
    data class Error(val message: String) : CloudDataState<Nothing>
}

sealed interface AiStreamState {
    data object Idle : AiStreamState
    data object ExecutingMcpTools : AiStreamState
    data class Streaming(val text: String, val traces: List<McpToolTrace>) : AiStreamState
    data class Completed(
        val text: String,
        val traces: List<McpToolTrace>,
        val proposal: ProposedStackedDiff? = null
    ) : AiStreamState
    data class Error(val message: String) : AiStreamState
}

data class GitHubImportState(
    val isSearching: Boolean = false,
    val isImporting: Boolean = false,
    val searchResults: List<GitHubRepoDto> = emptyList(),
    val pullRequestsForActiveRepo: List<GitHubPullRequestDto> = emptyList(),
    val isLoadingPrs: Boolean = false,
    val statusMessage: String? = null,
    val errorMessage: String? = null
)

data class AssetVaultUiState(
    val isChunking: Boolean = false,
    val isInspectingAssetId: String? = null,
    val activeMesh: Mesh3DData? = null,
    val activeMeshAssetId: String? = null,
    val lastChunkFeedback: String? = null,
    val lastVerificationFeedback: String? = null
)

data class GitSyncUiState(
    val isBusy: Boolean = false,
    val activeOperation: String? = null,
    val progressText: String? = null,
    val status: GitRepoStatus? = null,
    val lastResultMessage: String? = null,
    val lastError: String? = null
)

enum class ConsoleLogLevel {
    INFO,
    SUCCESS,
    WARN,
    ERROR,
    AI,
    AUDIT
}

data class ConsoleLogEntry(
    val id: String,
    val timestampMs: Long = System.currentTimeMillis(),
    val category: String,
    val message: String,
    val level: ConsoleLogLevel = ConsoleLogLevel.INFO,
    val modelId: String? = null,
    val sha256Digest: String? = null
)

sealed interface EditorAiAssistState {
    data object Idle : EditorAiAssistState
    data class Streaming(
        val text: String,
        val activeStepLabel: String = "Coordinating MCP tools…",
        val traces: List<McpToolTrace> = emptyList()
    ) : EditorAiAssistState
    data class Completed(
        val text: String,
        val traces: List<McpToolTrace> = emptyList(),
        val recalledMemoriesCount: Int = 0,
        val proposal: ProposedStackedDiff? = null
    ) : EditorAiAssistState
    data class Error(val message: String) : EditorAiAssistState
}

data class KestrelDashboardSnapshot(
    val prefs: WorkspacePrefsState = WorkspacePrefsState(),
    val repositoriesState: CloudDataState<List<RepositoryDoc>> = CloudDataState.Loading,
    val diffsState: CloudDataState<List<StackedDiffDoc>> = CloudDataState.Loading,
    val assetsState: CloudDataState<List<AssetEntryDoc>> = CloudDataState.Loading,
    val threadsState: CloudDataState<List<AgentThreadDoc>> = CloudDataState.Loading,
    val remotesState: CloudDataState<List<FederatedRemoteDoc>> = CloudDataState.Loading,
    val cachedFiles: List<CachedFileEntity> = emptyList(),
    val indexedSymbols: List<IndexedSymbolEntity> = emptyList(),
    val pendingSyncOps: List<PendingSyncOpEntity> = emptyList(),
    val totalCachedFiles: Int = 0,
    val activePersona: AgentPersona = AgentPersona.MCP_AGENT,
    val aiStreamState: AiStreamState = AiStreamState.Idle,
    val githubImportState: GitHubImportState = GitHubImportState(),
    val assetVaultState: AssetVaultUiState = AssetVaultUiState(),
    val snackbarMessage: String? = null,
    val busyDiffId: String? = null
)
