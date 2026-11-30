package com.example.core

import java.security.MessageDigest

data class CdcChunkResult(
    val totalBytes: Int,
    val chunkCount: Int,
    val uniqueChunkCount: Int,
    val dedupSavedBytes: Int,
    val rootSha256: String,
    val chunkHashes: List<String>
)

/**
 * Deterministic Content-Defined Chunker (CDC) using a fast rolling fingerprint
 * to find content-aligned block boundaries (min 4 KiB, avg 16 KiB, max 64 KiB)
 * and SHA-256 digests for block-level binary deduplication.
 */
object CdcChunker {
    private const val MIN_CHUNK = 4 * 1024
    private const val MAX_CHUNK = 64 * 1024
    private const val BOUNDARY_MASK = 0x3FFF // ~16 KiB average chunk boundary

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
                chunkHashes = emptyList()
            )
        }

        val hashes = mutableListOf<String>()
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
                val digest = sha256Hex(slice).take(16)
                hashes.add(digest)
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
            chunkHashes = hashes.take(32)
        )
    }

    private fun sha256Hex(bytes: ByteArray): String {
        val md = MessageDigest.getInstance("SHA-256")
        return md.digest(bytes).joinToString("") { "%02x".format(it) }
    }
}
