package com.example.data.local

import com.example.core.CdcChunkResult
import com.example.core.CdcChunker
import com.example.core.CdcVersionDelta
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class CdcStoreCommitReceipt(
    val version: CdcAssetVersionEntity,
    val chunkResult: CdcChunkResult,
    val deltaVsPrior: CdcVersionDelta?,
    val newlyPersistedBlockCount: Int
)

data class CdcReassemblyResult(
    val versionKey: String,
    val fileName: String,
    val versionNumber: Int,
    val bytes: ByteArray,
    val sha256Verified: Boolean,
    val reconstructedChunks: Int
)

/**
 * Local Content-Defined Chunking (CDC) storage engine backed by Room (`cdc_chunk_blocks`
 * and `cdc_asset_versions`). Stores each unique content-defined block once by SHA-256 hash,
 * tracks version manifests, computes cross-version delta reuse, and reassembles verified bytes.
 */
class CdcLocalStorageEngine(
    private val localDao: KestrelLocalDao
) {
    suspend fun storeVersionedAsset(
        repoId: String,
        fileName: String,
        assetKind: String,
        bytes: ByteArray,
        explicitVersionNumber: Int? = null
    ): CdcStoreCommitReceipt = withContext(Dispatchers.IO) {
        val knownHashes = localDao.getAllCdcChunkHashes().toSet()
        val priorVersion = localDao.getLatestCdcVersionForFile(repoId, fileName)
        val nextVersion = explicitVersionNumber ?: ((priorVersion?.versionNumber ?: 0) + 1)

        val cdcResult = CdcChunker.chunkBytes(bytes, knownHashes)

        val newBlocks = mutableListOf<CdcChunkBlockEntity>()
        val seenNewHashes = mutableSetOf<String>()
        cdcResult.blocks.forEach { block ->
            if (block.hash !in knownHashes && seenNewHashes.add(block.hash)) {
                newBlocks.add(
                    CdcChunkBlockEntity(
                        chunkHash = block.hash,
                        sizeBytes = block.sizeBytes,
                        payload = block.payload,
                        refCount = 1
                    )
                )
            } else {
                localDao.incrementChunkRefCount(block.hash)
            }
        }
        if (newBlocks.isNotEmpty()) {
            localDao.insertCdcChunkBlocksIgnore(newBlocks)
        }

        val deltaVsPrior = priorVersion?.let { prior ->
            CdcChunker.compareVersions(
                olderHashes = prior.chunkHashList(),
                newerHashes = cdcResult.chunkHashes
            )
        }

        val versionEntity = CdcAssetVersionEntity(
            versionKey = "$repoId::$fileName::v$nextVersion",
            repoId = repoId,
            fileName = fileName,
            assetKind = assetKind,
            versionNumber = nextVersion,
            rootSha256 = cdcResult.rootSha256,
            totalBytes = cdcResult.totalBytes,
            chunkCount = cdcResult.chunkCount,
            uniqueNewChunks = newBlocks.size,
            dedupSavedBytes = cdcResult.dedupSavedBytes,
            reusePercentVsPrior = deltaVsPrior?.reuseRatioPercent ?: cdcResult.dedupRatioPercent,
            chunkHashesCsv = cdcResult.chunkHashes.joinToString(",")
        )
        localDao.upsertCdcAssetVersion(versionEntity)

        CdcStoreCommitReceipt(
            version = versionEntity,
            chunkResult = cdcResult,
            deltaVsPrior = deltaVsPrior,
            newlyPersistedBlockCount = newBlocks.size
        )
    }

    suspend fun reassembleAndVerify(versionKey: String): CdcReassemblyResult? = withContext(Dispatchers.IO) {
        val manifest = localDao.getCdcAssetVersionByKey(versionKey) ?: return@withContext null
        val hashes = manifest.chunkHashList()
        val blockMap = HashMap<String, ByteArray>(hashes.size)
        for (hash in hashes.distinct()) {
            val entity = localDao.getCdcChunkBlock(hash) ?: return@withContext null
            blockMap[hash] = entity.payload
        }
        val bytes = CdcChunker.reconstructBytes(hashes) { blockMap[it] } ?: return@withContext null
        val verified = CdcChunker.verifyIntegrity(bytes, manifest.rootSha256)
        CdcReassemblyResult(
            versionKey = manifest.versionKey,
            fileName = manifest.fileName,
            versionNumber = manifest.versionNumber,
            bytes = bytes,
            sha256Verified = verified,
            reconstructedChunks = hashes.size
        )
    }

    suspend fun createIncrementalMeshRevision(
        repoId: String,
        fileName: String,
        deltaComment: String
    ): CdcStoreCommitReceipt? = withContext(Dispatchers.IO) {
        val latest = localDao.getLatestCdcVersionForFile(repoId, fileName) ?: return@withContext null
        val reconstructed = reassembleAndVerify(latest.versionKey) ?: return@withContext null
        val appendedDelta = buildString {
            append("\n# Kestrel CDC Incremental Revision v${latest.versionNumber + 1}: $deltaComment\n")
            val shift = (latest.versionNumber + 1) * 0.04f
            append("v ${"%.3f".format(shift)} ${"%.3f".format(0.45f + shift)} ${"%.3f".format(-0.12f)}\n")
            append("v ${"%.3f".format(-shift)} ${"%.3f".format(0.45f + shift)} ${"%.3f".format(0.18f)}\n")
        }.toByteArray(Charsets.UTF_8)

        val mutatedBytes = ByteArray(reconstructed.bytes.size + appendedDelta.size)
        System.arraycopy(reconstructed.bytes, 0, mutatedBytes, 0, reconstructed.bytes.size)
        System.arraycopy(appendedDelta, 0, mutatedBytes, reconstructed.bytes.size, appendedDelta.size)

        storeVersionedAsset(
            repoId = repoId,
            fileName = fileName,
            assetKind = latest.assetKind,
            bytes = mutatedBytes,
            explicitVersionNumber = latest.versionNumber + 1
        )
    }
}
