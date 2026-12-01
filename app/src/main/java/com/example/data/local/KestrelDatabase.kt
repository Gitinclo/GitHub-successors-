package com.example.data.local

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "cached_files")
data class CachedFileEntity(
    @PrimaryKey val fileKey: String, // "$repoId::$path"
    val repoId: String,
    val path: String,
    val language: String,
    val sizeBytes: Int,
    val content: String,
    val cachedAtMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "indexed_symbols")
data class IndexedSymbolEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val repoId: String,
    val filePath: String,
    val symbolName: String,
    val symbolKind: String,
    val lineNumber: Int,
    val signature: String
)

@Entity(tableName = "pending_sync_ops")
data class PendingSyncOpEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val userId: String,
    val collectionName: String,
    val documentId: String,
    val opType: String, // CREATE_DIFF, LOCK_ASSET, CREATE_REPO
    val title: String,
    val payloadSummary: String,
    val createdAtMs: Long = System.currentTimeMillis()
)

/**
 * Content-addressed CDC binary block persisted locally in Room.
 * Identical blocks across files or versions share one physical row via [chunkHash].
 */
@Entity(tableName = "cdc_chunk_blocks")
data class CdcChunkBlockEntity(
    @PrimaryKey val chunkHash: String,
    val sizeBytes: Int,
    val payload: ByteArray,
    val refCount: Int = 1,
    val createdAtMs: Long = System.currentTimeMillis()
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is CdcChunkBlockEntity) return false
        return chunkHash == other.chunkHash && sizeBytes == other.sizeBytes && refCount == other.refCount
    }

    override fun hashCode(): Int {
        var result = chunkHash.hashCode()
        result = 31 * result + sizeBytes
        result = 31 * result + refCount
        return result
    }
}

/**
 * Versioned binary/3D asset manifest stored locally in Room, pointing to ordered [CdcChunkBlockEntity] hashes.
 */
@Entity(tableName = "cdc_asset_versions")
data class CdcAssetVersionEntity(
    @PrimaryKey val versionKey: String, // "$repoId::$fileName::v$versionNumber"
    val repoId: String,
    val fileName: String,
    val assetKind: String,
    val versionNumber: Int,
    val rootSha256: String,
    val totalBytes: Int,
    val chunkCount: Int,
    val uniqueNewChunks: Int,
    val dedupSavedBytes: Int,
    val reusePercentVsPrior: Int,
    val chunkHashesCsv: String,
    val createdAtMs: Long = System.currentTimeMillis()
) {
    fun chunkHashList(): List<String> =
        chunkHashesCsv.split(',').map { it.trim() }.filter { it.isNotEmpty() }
}

/**
 * Persistent Multi-Agent MCP memory entry stored locally per repository and optional file context.
 */
@Entity(tableName = "agent_memories")
data class AgentMemoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val repoId: String,
    val personaCode: String,
    val memoryType: String, // DECISION, ARCHITECTURE, TOOL_INSIGHT, EDITOR_NOTE
    val title: String,
    val content: String,
    val fileContext: String? = null,
    val pinned: Boolean = false,
    val createdAtMs: Long = System.currentTimeMillis()
)

data class CdcLocalStoreStats(
    val totalUniqueBlocks: Int = 0,
    val physicalStoredBytes: Int = 0,
    val totalVersionCount: Int = 0,
    val logicalTotalBytes: Int = 0
) {
    val savedBytes: Int
        get() = (logicalTotalBytes - physicalStoredBytes).coerceAtLeast(0)

    val compressionRatioPercent: Int
        get() = if (logicalTotalBytes <= 0) 0
        else ((savedBytes.toFloat() / logicalTotalBytes.toFloat()) * 100f).toInt().coerceIn(0, 100)
}

@Dao
interface KestrelLocalDao {
    @Query("SELECT * FROM cached_files WHERE repoId = :repoId ORDER BY path ASC")
    fun observeFilesForRepo(repoId: String): Flow<List<CachedFileEntity>>

    @Query("SELECT * FROM cached_files WHERE repoId = :repoId ORDER BY path ASC")
    suspend fun getFilesForRepoOnce(repoId: String): List<CachedFileEntity>

    @Query("SELECT * FROM cached_files WHERE repoId = :repoId AND path = :path LIMIT 1")
    suspend fun getFileByPath(repoId: String, path: String): CachedFileEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertFiles(files: List<CachedFileEntity>)

    @Query("SELECT * FROM indexed_symbols WHERE repoId = :repoId ORDER BY symbolName ASC")
    fun observeSymbolsForRepo(repoId: String): Flow<List<IndexedSymbolEntity>>

    @Query(
        "SELECT * FROM indexed_symbols WHERE repoId = :repoId AND " +
            "(symbolName LIKE '%' || :query || '%' OR signature LIKE '%' || :query || '%' OR filePath LIKE '%' || :query || '%') " +
            "ORDER BY symbolName ASC LIMIT 60"
    )
    suspend fun searchSymbols(repoId: String, query: String): List<IndexedSymbolEntity>

    @Query("SELECT COUNT(*) FROM indexed_symbols WHERE repoId = :repoId")
    suspend fun countSymbolsForRepo(repoId: String): Int

    @Query("DELETE FROM indexed_symbols WHERE repoId = :repoId")
    suspend fun clearSymbolsForRepo(repoId: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSymbols(symbols: List<IndexedSymbolEntity>)

    @Query("SELECT * FROM pending_sync_ops WHERE userId = :userId ORDER BY createdAtMs DESC")
    fun observePendingOps(userId: String): Flow<List<PendingSyncOpEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPendingOp(op: PendingSyncOpEntity)

    @Query("DELETE FROM pending_sync_ops WHERE id = :id")
    suspend fun deletePendingOp(id: Long)

    @Query("DELETE FROM pending_sync_ops WHERE userId = :userId")
    suspend fun clearPendingOpsForUser(userId: String)

    @Query("SELECT COUNT(*) FROM cached_files")
    fun observeTotalCachedFileCount(): Flow<Int>

    // --- CDC LOCAL CONTENT-ADDRESSED CHUNK STORAGE ---

    @Query("SELECT chunkHash FROM cdc_chunk_blocks")
    suspend fun getAllCdcChunkHashes(): List<String>

    @Query("SELECT * FROM cdc_chunk_blocks WHERE chunkHash = :chunkHash LIMIT 1")
    suspend fun getCdcChunkBlock(chunkHash: String): CdcChunkBlockEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertCdcChunkBlocksIgnore(blocks: List<CdcChunkBlockEntity>)

    @Query("UPDATE cdc_chunk_blocks SET refCount = refCount + 1 WHERE chunkHash = :chunkHash")
    suspend fun incrementChunkRefCount(chunkHash: String)

    @Query("SELECT COUNT(*) FROM cdc_chunk_blocks")
    fun observeCdcBlockCount(): Flow<Int>

    @Query("SELECT COALESCE(SUM(sizeBytes), 0) FROM cdc_chunk_blocks")
    fun observeCdcPhysicalBytes(): Flow<Int>

    @Query("SELECT * FROM cdc_asset_versions WHERE repoId = :repoId ORDER BY createdAtMs DESC")
    fun observeCdcAssetVersions(repoId: String): Flow<List<CdcAssetVersionEntity>>

    @Query("SELECT * FROM cdc_asset_versions WHERE repoId = :repoId ORDER BY createdAtMs DESC")
    suspend fun getCdcAssetVersionsOnce(repoId: String): List<CdcAssetVersionEntity>

    @Query("SELECT * FROM cdc_asset_versions WHERE repoId = :repoId AND fileName = :fileName ORDER BY versionNumber DESC LIMIT 1")
    suspend fun getLatestCdcVersionForFile(repoId: String, fileName: String): CdcAssetVersionEntity?

    @Query("SELECT * FROM cdc_asset_versions WHERE versionKey = :versionKey LIMIT 1")
    suspend fun getCdcAssetVersionByKey(versionKey: String): CdcAssetVersionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCdcAssetVersion(version: CdcAssetVersionEntity)

    // --- MCP MULTI-AGENT PERSISTENT MEMORY ---

    @Query("SELECT * FROM agent_memories WHERE repoId = :repoId ORDER BY pinned DESC, createdAtMs DESC")
    fun observeAgentMemories(repoId: String): Flow<List<AgentMemoryEntity>>

    @Query("SELECT * FROM agent_memories WHERE repoId = :repoId ORDER BY pinned DESC, createdAtMs DESC LIMIT 24")
    suspend fun getAgentMemoriesOnce(repoId: String): List<AgentMemoryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAgentMemory(memory: AgentMemoryEntity): Long

    @Query("UPDATE agent_memories SET pinned = :pinned WHERE id = :id")
    suspend fun setAgentMemoryPinned(id: Long, pinned: Boolean)

    @Query("DELETE FROM agent_memories WHERE id = :id")
    suspend fun deleteAgentMemory(id: Long)
}

@Database(
    entities = [
        CachedFileEntity::class,
        IndexedSymbolEntity::class,
        PendingSyncOpEntity::class,
        CdcChunkBlockEntity::class,
        CdcAssetVersionEntity::class,
        AgentMemoryEntity::class
    ],
    version = 2,
    exportSchema = false
)
abstract class KestrelDatabase : RoomDatabase() {
    abstract fun localDao(): KestrelLocalDao

    companion object {
        @Volatile
        private var INSTANCE: KestrelDatabase? = null

        fun getInstance(context: Context): KestrelDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    KestrelDatabase::class.java,
                    "kestrel_local_forge.db"
                ).fallbackToDestructiveMigration().build().also { INSTANCE = it }
            }
        }
    }
}
