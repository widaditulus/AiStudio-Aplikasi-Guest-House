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

@Entity(tableName = "ktp_photo_queue")
data class KtpPhotoEntity(
    @PrimaryKey val id: String,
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
    @Query("SELECT * FROM ktp_photo_queue ORDER BY createdAtMillis DESC")
    fun observeAll(): Flow<List<KtpPhotoEntity>>

    @Query("SELECT COUNT(*) FROM ktp_photo_queue WHERE syncStatus != 'SYNCED'")
    fun observePendingCount(): Flow<Int>

    @Query("SELECT * FROM ktp_photo_queue WHERE syncStatus IN ('PENDING', 'SYNCING', 'ERROR', 'STORAGE_NOT_CONFIGURED') ORDER BY createdAtMillis ASC")
    suspend fun getPendingUploads(): List<KtpPhotoEntity>

    @Query("SELECT * FROM ktp_photo_queue WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): KtpPhotoEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: KtpPhotoEntity)

    @Query("UPDATE ktp_photo_queue SET syncStatus = :status, remoteStoragePath = :remotePath, remoteDownloadUrl = :downloadUrl, errorMessage = :errorMessage, syncedAtMillis = :syncedAtMillis WHERE id = :id")
    suspend fun updateSyncState(
        id: String,
        status: String,
        remotePath: String?,
        downloadUrl: String?,
        errorMessage: String?,
        syncedAtMillis: Long?
    )
}

@Database(entities = [KtpPhotoEntity::class], version = 1, exportSchema = false)
abstract class KtpQueueDatabase : RoomDatabase() {
    abstract fun ktpPhotoDao(): KtpPhotoDao

    companion object {
        @Volatile
        private var INSTANCE: KtpQueueDatabase? = null

        fun getInstance(context: Context): KtpQueueDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    KtpQueueDatabase::class.java,
                    "livingops_ktp_queue.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}
