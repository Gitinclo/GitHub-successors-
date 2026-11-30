package com.example.data.cloud

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
@IgnoreExtraProperties
data class RepositoryDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val fullName: String = "",
    val description: String = "",
    val defaultBranch: String = "main",
    val language: String = "Kotlin",
    val sourceType: String = "KESTREL_NATIVE",
    val remoteUrl: String = "",
    val ownerAvatarUrl: String? = null,
    val starsCount: Int = 0,
    val symbolCount: Int = 0,
    val mcpEnabled: Boolean = true,
    val previewEnabled: Boolean = true,
    val vaultEnabled: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class StackedDiffDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val repoId: String = "",
    val stackId: String = "",
    val parentDiffId: String? = null,
    val stackOrder: Int = 0,
    val title: String = "",
    val summary: String = "",
    val layerTag: String = "DATA_MODEL",
    val branchName: String = "",
    val status: String = "DRAFT",
    val rawPatch: String = "",
    val additions: Int = 0,
    val deletions: Int = 0,
    val previewStatus: String = "IDLE",
    val previewUrl: String? = null,
    val previewBootMs: Int = 0,
    val aiReviewSummary: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class AssetEntryDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val repoId: String = "",
    val fileName: String = "",
    val mimeType: String = "application/octet-stream",
    val assetKind: String = "BINARY",
    val totalBytes: Int = 0,
    val chunkCount: Int = 0,
    val uniqueChunkCount: Int = 0,
    val dedupSavedBytes: Int = 0,
    val versionNumber: Int = 1,
    val rootSha256: String = "",
    val chunkHashes: List<String> = emptyList(),
    val locked: Boolean = false,
    val lockedByName: String? = null,
    val localUri: String? = null,
    val aiInspection: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class AgentThreadDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val repoId: String = "",
    val persona: String = "MCP_AGENT",
    val prompt: String = "",
    val responseText: String = "",
    val mcpToolsUsed: List<String> = emptyList(),
    val linkedDiffId: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class FederatedRemoteDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val label: String = "",
    val instanceUrl: String = "",
    val protocol: String = "GITHUB_REST",
    val status: String = "CONNECTED",
    val latencyMs: Int = 0,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

enum class AgentPersona(val code: String, val label: String, val tagline: String) {
    MCP_AGENT("MCP_AGENT", "MCP Agent", "Executes live repo tools & drafts stacked diffs"),
    AST_REVIEWER("AST_REVIEWER", "AST Reviewer", "Audits structural diffs & catches regressions"),
    ARCHITECT("ARCHITECT", "Architect", "Maps system boundaries & plans diff stacks"),
    SECURITY_AUDITOR("SECURITY_AUDITOR", "Sec Auditor", "Scans auth, supply chain & sandbox posture");

    companion object {
        fun fromCode(raw: String): AgentPersona =
            entries.firstOrNull { it.code == raw } ?: MCP_AGENT
    }
}
