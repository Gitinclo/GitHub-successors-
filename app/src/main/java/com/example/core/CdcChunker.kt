package com.example.core

import java.io.ByteArrayOutputStream
import java.security.MessageDigest

data class CdcBlock(
    val hash: String,
    val offsetBytes: Int,
    val sizeBytes: Int,
    val payload: ByteArray
)

data class CdcVersionDelta(
    val reusedChunks: Int,
    val addedChunks: Int,
    val removedChunks: Int,
    val reuseRatioPercent: Int
)

data class CdcChunkResult(
    val totalBytes: Int,
    val chunkCount: Int,
    val uniqueChunkCount: Int,
    val dedupSavedBytes: Int,
    val rootSha256: String,
    val chunkHashes: List<String>,
    val blocks: List<CdcBlock> = emptyList()
) {
    val dedupRatioPercent: Int
        get() = if (totalBytes <= 0) 0 else ((dedupSavedBytes.toFloat() / totalBytes.toFloat()) * 100f).toInt().coerceIn(0, 100)
}

/**
 * Deterministic Content-Defined Chunker (CDC) using a rolling polynomial fingerprint
 * to identify content-aligned block boundaries (min 2 KiB, avg 8 KiB, max 32 KiB)
 * with SHA-256 content addressing, local block reassembly, integrity verification,
 * and cross-version delta analysis.
 */
object CdcChunker {
    private const val MIN_CHUNK = 2 * 1024
    private const val MAX_CHUNK = 32 * 1024
    private const val BOUNDARY_MASK = 0x1FFF // ~8 KiB average content-defined block

    fun chunkBytes(
        data: ByteArray,
        knownChunkHashes: Set<String> = emptySet()
    ): CdcChunkResult {
        if (data.isEmpty()) {
            return CdcChunkResult(
                totalBytes = 0,
                chunkCount = 0,
                uniqueChunkCount = 0,
                dedupSavedBytes = 0,
                rootSha256 = sha256Hex(ByteArray(0)).take(32),
                chunkHashes = emptyList(),
                blocks = emptyList()
            )
        }

        val hashes = mutableListOf<String>()
        val blocks = mutableListOf<CdcBlock>()
        val seenInThisRun = mutableSetOf<String>()
        var uniqueCount = 0
        var dedupSavedBytes = 0

        var chunkStart = 0
        var rolling = 0
        var i = 0
        val n = data.size

        while (i < n) {
            val b = data[i].toInt() and 0xFF
            rolling = ((rolling shl 1) + b * 31) and 0xFFFFF
            val chunkLen = i - chunkStart + 1
            val isBoundary = (chunkLen >= MIN_CHUNK && (rolling and BOUNDARY_MASK) == 0) ||
                chunkLen >= MAX_CHUNK ||
                i == n - 1

            if (isBoundary) {
                val slice = data.copyOfRange(chunkStart, i + 1)
                val digest = sha256Hex(slice).take(24)
                hashes.add(digest)
                blocks.add(
                    CdcBlock(
                        hash = digest,
                        offsetBytes = chunkStart,
                        sizeBytes = slice.size,
                        payload = slice
                    )
                )
                if (digest in knownChunkHashes || !seenInThisRun.add(digest)) {
                    dedupSavedBytes += slice.size
                } else {
                    uniqueCount++
                }
                chunkStart = i + 1
                rolling = 0
            }
            i++
        }

        val rootDigest = sha256Hex(data).take(32)
        return CdcChunkResult(
            totalBytes = data.size,
            chunkCount = hashes.size,
            uniqueChunkCount = uniqueCount,
            dedupSavedBytes = dedupSavedBytes,
            rootSha256 = rootDigest,
            chunkHashes = hashes,
            blocks = blocks
        )
    }

    fun reconstructBytes(
        chunkHashes: List<String>,
        blockLookup: (String) -> ByteArray?
    ): ByteArray? {
        val baos = ByteArrayOutputStream()
        for (hash in chunkHashes) {
            val bytes = blockLookup(hash) ?: return null
            baos.write(bytes)
        }
        return baos.toByteArray()
    }

    fun verifyIntegrity(data: ByteArray, expectedRootSha256: String): Boolean {
        return sha256Hex(data).take(expectedRootSha256.length)
            .equals(expectedRootSha256, ignoreCase = true)
    }

    fun compareVersions(
        olderHashes: List<String>,
        newerHashes: List<String>
    ): CdcVersionDelta {
        if (newerHashes.isEmpty()) {
            return CdcVersionDelta(
                reusedChunks = 0,
                addedChunks = 0,
                removedChunks = olderHashes.size,
                reuseRatioPercent = 0
            )
        }
        val oldSet = olderHashes.toSet()
        val newSet = newerHashes.toSet()
        val reused = newerHashes.count { it in oldSet }
        val added = newerHashes.count { it !in oldSet }
        val removed = olderHashes.count { it !in newSet }
        val ratio = ((reused.toFloat() / newerHashes.size.toFloat()) * 100f).toInt().coerceIn(0, 100)
        return CdcVersionDelta(
            reusedChunks = reused,
            addedChunks = added,
            removedChunks = removed,
            reuseRatioPercent = ratio
        )
    }

    fun sha256Hex(bytes: ByteArray): String {
        val md = MessageDigest.getInstance("SHA-256")
        return md.digest(bytes).joinToString("") { "%02x".format(it) }
    }
}
