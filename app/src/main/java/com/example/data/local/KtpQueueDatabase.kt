package com.example.data.local

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "ktp_photo_queue", indices = [Index(value = ["ownerUid"])])
data class KtpPhotoEntity(
    @PrimaryKey val id: String,
    val ownerUid: String,
    val workspaceId: String,
    val propertyId: String,
    val roomId: String,
    val transactionId: String,
    val guestName: String,
    val localFilePath: String,
    val fileSizeBytes: Long,
    val syncStatus: String, // PENDING, SYNCING, SYNCED, STORAGE_NOT_CONFIGURED, ERROR
    val remoteStoragePath: String? = null,
    val remoteDownloadUrl: String? = null,
    val errorMessage: String? = null,
    val createdAtMillis: Long = System.currentTimeMillis(),
    val syncedAtMillis: Long? = null
)

@Dao
interface KtpPhotoDao {
    @Query("SELECT * FROM ktp_photo_queue WHERE ownerUid = :ownerUid ORDER BY createdAtMillis DESC")
    fun observeAll(ownerUid: String): Flow<List<KtpPhotoEntity>>

    @Query("SELECT COUNT(*) FROM ktp_photo_queue WHERE ownerUid = :ownerUid AND syncStatus != 'SYNCED'")
    fun observePendingCount(ownerUid: String): Flow<Int>

    @Query("SELECT * FROM ktp_photo_queue WHERE ownerUid = :ownerUid AND syncStatus IN ('PENDING', 'SYNCING', 'ERROR', 'STORAGE_NOT_CONFIGURED') ORDER BY createdAtMillis ASC")
    suspend fun getPendingUploads(ownerUid: String): List<KtpPhotoEntity>

    @Query("SELECT * FROM ktp_photo_queue WHERE id = :id AND ownerUid = :ownerUid LIMIT 1")
    suspend fun getById(id: String, ownerUid: String): KtpPhotoEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: KtpPhotoEntity)

    @Query("UPDATE ktp_photo_queue SET syncStatus = :status, remoteStoragePath = :remotePath, remoteDownloadUrl = :downloadUrl, errorMessage = :errorMessage, syncedAtMillis = :syncedAtMillis WHERE id = :id AND ownerUid = :ownerUid")
    suspend fun updateSyncState(
        id: String,
        ownerUid: String,
        status: String,
        remotePath: String?,
        downloadUrl: String?,
        errorMessage: String?,
        syncedAtMillis: Long?
    )
}

@Database(entities = [KtpPhotoEntity::class], version = 2, exportSchema = false)
abstract class KtpQueueDatabase : RoomDatabase() {
    abstract fun ktpPhotoDao(): KtpPhotoDao

    companion object {
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(database: SupportSQLiteDatabase) {
                // Legacy rows have no provable uploader identity. Keep them quarantined
                // under an empty UID rather than assigning them to whichever user logs in.
                database.execSQL(
                    "ALTER TABLE ktp_photo_queue ADD COLUMN ownerUid TEXT NOT NULL DEFAULT ''"
                )
                // Remove locally cached token URLs; this does not revoke tokens already shared.
                database.execSQL(
                    "UPDATE ktp_photo_queue SET remoteDownloadUrl = NULL WHERE remoteDownloadUrl IS NOT NULL"
                )
                database.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_ktp_photo_queue_ownerUid ON ktp_photo_queue(ownerUid)"
                )
            }
        }

        @Volatile
        private var INSTANCE: KtpQueueDatabase? = null

        fun getInstance(context: Context): KtpQueueDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    KtpQueueDatabase::class.java,
                    "livingops_ktp_queue.db"
                ).addMigrations(MIGRATION_1_2)
                    .build().also { INSTANCE = it }
            }
        }
    }
}
