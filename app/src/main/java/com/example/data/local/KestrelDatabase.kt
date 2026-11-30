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
}

@Database(
    entities = [
        CachedFileEntity::class,
        IndexedSymbolEntity::class,
        PendingSyncOpEntity::class
    ],
    version = 1,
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
