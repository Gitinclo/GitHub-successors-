package com.example.data.cloud

import android.content.Context
import com.example.R
import com.example.core.OperationType
import com.example.core.handleFirestoreError
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class KestrelCloudRepository(private val db: FirebaseFirestore) {
    // Always initialize Firestore with the provisioned named database ID.
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private val auth = Firebase.auth

    private fun requireUserId(): String {
        val uid = auth.currentUser?.uid
        if (uid.isNullOrBlank()) {
            throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
        }
        return uid
    }

    private fun userDoc(uid: String) = db.collection("users").document(uid)

    private inline fun <reified T> observeSubcollection(subcollection: String): Flow<List<T>> = flow {
        val uid = requireUserId()
        val path = "users/$uid/$subcollection"
        emitAll(
            userDoc(uid).collection(subcollection)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        T::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeRepositories(): Flow<List<RepositoryDoc>> = observeSubcollection("repositories")
    fun observeStackedDiffs(): Flow<List<StackedDiffDoc>> = observeSubcollection("stackedDiffs")
    fun observeAssetEntries(): Flow<List<AssetEntryDoc>> = observeSubcollection("assetEntries")
    fun observeAgentThreads(): Flow<List<AgentThreadDoc>> = observeSubcollection("agentThreads")
    fun observeFederatedRemotes(): Flow<List<FederatedRemoteDoc>> = observeSubcollection("federatedRemotes")

    suspend fun createRepository(repo: RepositoryDoc, explicitId: String? = null): Result<String> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/repositories"
        return try {
            val uid = requireUserId()
            val col = userDoc(uid).collection("repositories")
            val docRef = if (!explicitId.isNullOrBlank()) col.document(sanitizeDocId(explicitId)) else col.document()
            docPath = docRef.path
            val payload = mutableMapOf<String, Any?>(
                "userId" to uid,
                "fullName" to repo.fullName.trim().take(160).ifEmpty { "kestrel/untitled" },
                "description" to repo.description.trim().take(1000),
                "defaultBranch" to repo.defaultBranch.trim().take(80).ifEmpty { "main" },
                "language" to repo.language.trim().take(60),
                "sourceType" to repo.sourceType.takeIf {
                    it in listOf("KESTREL_NATIVE", "GITHUB_PUBLIC", "FORGEJO_FEDERATED")
                }.orEmpty().ifEmpty { "KESTREL_NATIVE" },
                "remoteUrl" to repo.remoteUrl.trim().take(500),
                "ownerAvatarUrl" to repo.ownerAvatarUrl?.trim()?.take(500)?.ifEmpty { null },
                "starsCount" to repo.starsCount.coerceIn(0, 10_000_000),
                "symbolCount" to repo.symbolCount.coerceIn(0, 1_000_000),
                "mcpEnabled" to repo.mcpEnabled,
                "previewEnabled" to repo.previewEnabled,
                "vaultEnabled" to repo.vaultEnabled,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }
            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateRepoSymbolCount(repoId: String, symbolCount: Int): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/repositories/$repoId"
        return try {
            val uid = requireUserId()
            require(repoId.isNotBlank())
            val docRef = userDoc(uid).collection("repositories").document(repoId)
            docPath = docRef.path
            docRef.update(
                mapOf(
                    "symbolCount" to symbolCount.coerceIn(0, 1_000_000),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateRepoModules(
        repoId: String,
        mcpEnabled: Boolean,
        previewEnabled: Boolean,
        vaultEnabled: Boolean
    ): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/repositories/$repoId"
        return try {
            val uid = requireUserId()
            require(repoId.isNotBlank())
            val docRef = userDoc(uid).collection("repositories").document(repoId)
            docPath = docRef.path
            docRef.update(
                mapOf(
                    "mcpEnabled" to mcpEnabled,
                    "previewEnabled" to previewEnabled,
                    "vaultEnabled" to vaultEnabled,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun createStackedDiff(diff: StackedDiffDoc, explicitId: String? = null): Result<String> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/stackedDiffs"
        return try {
            val uid = requireUserId()
            val col = userDoc(uid).collection("stackedDiffs")
            val docRef = if (!explicitId.isNullOrBlank()) col.document(sanitizeDocId(explicitId)) else col.document()
            docPath = docRef.path
            val payload = mutableMapOf<String, Any?>(
                "userId" to uid,
                "repoId" to sanitizeDocId(diff.repoId),
                "stackId" to sanitizeDocId(diff.stackId.ifBlank { "stack_main" }),
                "parentDiffId" to diff.parentDiffId?.trim()?.take(128)?.ifEmpty { null },
                "stackOrder" to diff.stackOrder.coerceIn(0, 100),
                "title" to diff.title.trim().take(200).ifEmpty { "Untitled Stacked Diff" },
                "summary" to diff.summary.trim().take(2000),
                "layerTag" to diff.layerTag.takeIf {
                    it in listOf("DATA_MODEL", "API_LAYER", "UI_LAYER", "INFRA", "SECURITY")
                }.orEmpty().ifEmpty { "DATA_MODEL" },
                "branchName" to diff.branchName.trim().take(120).ifEmpty { "kestrel/diff" },
                "status" to diff.status.takeIf {
                    it in listOf("DRAFT", "IN_REVIEW", "REBASING", "READY", "MERGED")
                }.orEmpty().ifEmpty { "DRAFT" },
                "rawPatch" to diff.rawPatch.take(30000),
                "additions" to diff.additions.coerceIn(0, 100000),
                "deletions" to diff.deletions.coerceIn(0, 100000),
                "previewStatus" to diff.previewStatus.takeIf {
                    it in listOf("IDLE", "BOOTING", "LIVE", "FAILED")
                }.orEmpty().ifEmpty { "IDLE" },
                "previewUrl" to diff.previewUrl?.trim()?.take(500)?.ifEmpty { null },
                "previewBootMs" to diff.previewBootMs.coerceIn(0, 60000),
                "aiReviewSummary" to diff.aiReviewSummary?.trim()?.take(4000)?.ifEmpty { null },
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }
            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateDiffStackTransition(
        diffId: String,
        parentDiffId: String?,
        stackOrder: Int,
        status: String
    ): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/stackedDiffs/$diffId"
        return try {
            val uid = requireUserId()
            require(diffId.isNotBlank())
            val docRef = userDoc(uid).collection("stackedDiffs").document(diffId)
            docPath = docRef.path
            docRef.update(
                mapOf(
                    "parentDiffId" to (parentDiffId ?: ""),
                    "stackOrder" to stackOrder.coerceIn(0, 100),
                    "status" to status,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateDiffPreviewAndReview(
        diffId: String,
        previewStatus: String,
        previewUrl: String?,
        previewBootMs: Int,
        aiReviewSummary: String?
    ): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/stackedDiffs/$diffId"
        return try {
            val uid = requireUserId()
            require(diffId.isNotBlank())
            val docRef = userDoc(uid).collection("stackedDiffs").document(diffId)
            docPath = docRef.path
            val updates = mutableMapOf<String, Any?>(
                "previewStatus" to previewStatus,
                "previewBootMs" to previewBootMs.coerceIn(0, 60000),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (previewUrl != null) updates["previewUrl"] = previewUrl.take(500)
            if (aiReviewSummary != null) updates["aiReviewSummary"] = aiReviewSummary.take(4000)
            docRef.update(updates.filterValues { it != null }).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun createAssetEntry(asset: AssetEntryDoc, explicitId: String? = null): Result<String> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/assetEntries"
        return try {
            val uid = requireUserId()
            val col = userDoc(uid).collection("assetEntries")
            val docRef = if (!explicitId.isNullOrBlank()) col.document(sanitizeDocId(explicitId)) else col.document()
            docPath = docRef.path
            val payload = mutableMapOf<String, Any?>(
                "userId" to uid,
                "repoId" to sanitizeDocId(asset.repoId),
                "fileName" to asset.fileName.trim().take(200).ifEmpty { "asset.bin" },
                "mimeType" to asset.mimeType.trim().take(120).ifEmpty { "application/octet-stream" },
                "assetKind" to asset.assetKind.takeIf { it in listOf("MESH_3D", "IMAGE", "BINARY") }
                    .orEmpty().ifEmpty { "BINARY" },
                "totalBytes" to asset.totalBytes.coerceAtLeast(0),
                "chunkCount" to asset.chunkCount.coerceIn(0, 100000),
                "uniqueChunkCount" to asset.uniqueChunkCount.coerceIn(0, 100000),
                "dedupSavedBytes" to asset.dedupSavedBytes.coerceAtLeast(0),
                "versionNumber" to asset.versionNumber.coerceIn(1, 10000),
                "rootSha256" to asset.rootSha256.take(128).padEnd(8, '0'),
                "chunkHashes" to asset.chunkHashes.take(32),
                "locked" to asset.locked,
                "lockedByName" to asset.lockedByName?.trim()?.take(100)?.ifEmpty { null },
                "localUri" to asset.localUri?.trim()?.take(500)?.ifEmpty { null },
                "aiInspection" to asset.aiInspection?.trim()?.take(4000)?.ifEmpty { null },
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }
            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun toggleAssetLock(
        assetId: String,
        locked: Boolean,
        lockedByName: String
    ): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/assetEntries/$assetId"
        return try {
            val uid = requireUserId()
            require(assetId.isNotBlank())
            val docRef = userDoc(uid).collection("assetEntries").document(assetId)
            docPath = docRef.path
            docRef.update(
                mapOf(
                    "locked" to locked,
                    "lockedByName" to if (locked) lockedByName.take(100) else "",
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateAssetInspection(assetId: String, aiInspection: String): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/assetEntries/$assetId"
        return try {
            val uid = requireUserId()
            require(assetId.isNotBlank())
            val docRef = userDoc(uid).collection("assetEntries").document(assetId)
            docPath = docRef.path
            docRef.update(
                mapOf(
                    "aiInspection" to aiInspection.take(4000),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun createAgentThread(thread: AgentThreadDoc): Result<String> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/agentThreads"
        return try {
            val uid = requireUserId()
            val docRef = userDoc(uid).collection("agentThreads").document()
            docPath = docRef.path
            val payload = mutableMapOf<String, Any?>(
                "userId" to uid,
                "repoId" to sanitizeDocId(thread.repoId),
                "persona" to thread.persona.takeIf {
                    it in listOf("ARCHITECT", "AST_REVIEWER", "MCP_AGENT", "SECURITY_AUDITOR")
                }.orEmpty().ifEmpty { "MCP_AGENT" },
                "prompt" to thread.prompt.trim().take(4000).ifEmpty { "Inspect repository" },
                "responseText" to thread.responseText.take(20000),
                "mcpToolsUsed" to thread.mcpToolsUsed.take(20),
                "linkedDiffId" to thread.linkedDiffId?.take(128)?.ifEmpty { null },
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }
            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun createFederatedRemote(remote: FederatedRemoteDoc, explicitId: String? = null): Result<String> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/federatedRemotes"
        return try {
            val uid = requireUserId()
            val col = userDoc(uid).collection("federatedRemotes")
            val docRef = if (!explicitId.isNullOrBlank()) col.document(sanitizeDocId(explicitId)) else col.document()
            docPath = docRef.path
            val payload = mapOf(
                "userId" to uid,
                "label" to remote.label.trim().take(100).ifEmpty { "Federated Remote" },
                "instanceUrl" to remote.instanceUrl.trim().take(500).ifEmpty { "https://codeberg.org" },
                "protocol" to remote.protocol.takeIf {
                    it in listOf("GITHUB_REST", "FORGEJO_API", "KESTREL_MESH")
                }.orEmpty().ifEmpty { "FORGEJO_API" },
                "status" to remote.status.takeIf {
                    it in listOf("CONNECTED", "DEGRADED", "OFFLINE")
                }.orEmpty().ifEmpty { "CONNECTED" },
                "latencyMs" to remote.latencyMs.coerceIn(0, 60000),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateFederatedRemoteStatus(
        remoteId: String,
        status: String,
        latencyMs: Int
    ): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/federatedRemotes/$remoteId"
        return try {
            val uid = requireUserId()
            require(remoteId.isNotBlank())
            val docRef = userDoc(uid).collection("federatedRemotes").document(remoteId)
            docPath = docRef.path
            docRef.update(
                mapOf(
                    "status" to status,
                    "latencyMs" to latencyMs.coerceIn(0, 60000),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteFederatedRemote(remoteId: String): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/federatedRemotes/$remoteId"
        return try {
            val uid = requireUserId()
            require(remoteId.isNotBlank())
            val docRef = userDoc(uid).collection("federatedRemotes").document(remoteId)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    companion object {
        fun sanitizeDocId(raw: String): String {
            val cleaned = raw.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(120)
            return cleaned.ifBlank { "doc_${System.currentTimeMillis()}" }
        }
    }
}
