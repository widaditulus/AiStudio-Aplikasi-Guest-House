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

@Entity(tableName = "transaction_callable_outbox", primaryKeys = ["workspaceId", "operation", "idempotencyKey"])
data class TransactionOutboxEntity(
    val workspaceId: String, val operation: String, val idempotencyKey: String,
    val payloadHash: String, val state: String, val createdAtMillis: Long,
    val completedAtMillis: Long? = null
)

@Dao
interface TransactionOutboxDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIfAbsent(entity: TransactionOutboxEntity): Long

    @Query("SELECT * FROM transaction_callable_outbox WHERE workspaceId = :workspaceId AND operation = :operation AND idempotencyKey = :key LIMIT 1")
    suspend fun get(workspaceId: String, operation: String, key: String): TransactionOutboxEntity?

    @Query("UPDATE transaction_callable_outbox SET state = 'SUCCEEDED', completedAtMillis = :completedAt WHERE workspaceId = :workspaceId AND operation = :operation AND idempotencyKey = :key")
    suspend fun markSucceeded(workspaceId: String, operation: String, key: String, completedAt: Long)
}

@Database(entities = [TransactionOutboxEntity::class], version = 1, exportSchema = false)
abstract class TransactionOutboxDatabase : RoomDatabase() {
    abstract fun outboxDao(): TransactionOutboxDao
    companion object {
        @Volatile private var INSTANCE: TransactionOutboxDatabase? = null
        fun getInstance(context: Context): TransactionOutboxDatabase =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(context.applicationContext,
                    TransactionOutboxDatabase::class.java, "livingops_transaction_outbox.db")
                    .build().also { INSTANCE = it }
            }
    }
}
