package com.example.data.local

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Entity(
    tableName = "transaction_callable_outbox",
    primaryKeys = ["ownerUid", "workspaceId", "operation", "idempotencyKey"],
    indices = [Index(value = ["ownerUid", "state"])]
)
data class TransactionOutboxEntity(
    val ownerUid: String,
    val workspaceId: String,
    val operation: String,
    val idempotencyKey: String,
    val snapshotCiphertext: ByteArray,
    val nonce: ByteArray,
    val payloadHash: String,
    val state: String,
    val quarantined: Boolean = false,
    val createdAtMillis: Long,
    val completedAtMillis: Long? = null,
    val quarantineReason: String? = null
)

@Dao
interface TransactionOutboxDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIfAbsent(entity: TransactionOutboxEntity): Long

    @Query("SELECT * FROM transaction_callable_outbox WHERE ownerUid=:ownerUid AND workspaceId=:workspaceId AND operation=:operation AND idempotencyKey=:key LIMIT 1")
    suspend fun get(ownerUid: String, workspaceId: String, operation: String, key: String): TransactionOutboxEntity?

    @Query("SELECT * FROM transaction_callable_outbox WHERE ownerUid=:ownerUid AND state IN ('PENDING','ERROR') AND quarantined=0 ORDER BY createdAtMillis")
    suspend fun getPending(ownerUid: String): List<TransactionOutboxEntity>

    @Query("UPDATE transaction_callable_outbox SET state='SUCCEEDED', completedAtMillis=:completedAt WHERE ownerUid=:ownerUid AND workspaceId=:workspaceId AND operation=:operation AND idempotencyKey=:key AND quarantined=0")
    suspend fun markSucceeded(ownerUid: String, workspaceId: String, operation: String, key: String, completedAt: Long): Int

    @Query("UPDATE transaction_callable_outbox SET state='ERROR' WHERE ownerUid=:ownerUid AND workspaceId=:workspaceId AND operation=:operation AND idempotencyKey=:key AND quarantined=0")
    suspend fun markError(ownerUid: String, workspaceId: String, operation: String, key: String): Int

    @Query("UPDATE transaction_callable_outbox SET state='QUARANTINED', quarantined=1, quarantineReason=:reason WHERE ownerUid=:ownerUid AND workspaceId=:workspaceId AND operation=:operation AND idempotencyKey=:key")
    suspend fun quarantine(ownerUid: String, workspaceId: String, operation: String, key: String, reason: String): Int

    @Query("DELETE FROM transaction_callable_outbox WHERE ownerUid=:ownerUid AND workspaceId=:workspaceId AND operation=:operation AND idempotencyKey=:key")
    suspend fun delete(ownerUid: String, workspaceId: String, operation: String, key: String): Int
}

@Database(entities = [TransactionOutboxEntity::class], version = 2, exportSchema = false)
abstract class TransactionOutboxDatabase : RoomDatabase() {
    abstract fun outboxDao(): TransactionOutboxDao

    companion object {
        internal val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS transaction_callable_outbox_v2 (
                        ownerUid TEXT NOT NULL,
                        workspaceId TEXT NOT NULL,
                        operation TEXT NOT NULL,
                        idempotencyKey TEXT NOT NULL,
                        snapshotCiphertext BLOB NOT NULL,
                        nonce BLOB NOT NULL,
                        payloadHash TEXT NOT NULL,
                        state TEXT NOT NULL,
                        quarantined INTEGER NOT NULL,
                        createdAtMillis INTEGER NOT NULL,
                        completedAtMillis INTEGER,
                        quarantineReason TEXT,
                        PRIMARY KEY(ownerUid, workspaceId, operation, idempotencyKey)
                    )
                """.trimIndent())
                db.execSQL("""
                    INSERT INTO transaction_callable_outbox_v2
                    (ownerUid,workspaceId,operation,idempotencyKey,snapshotCiphertext,nonce,
                     payloadHash,state,quarantined,createdAtMillis,completedAtMillis,quarantineReason)
                    SELECT '',workspaceId,operation,idempotencyKey,X'',X'',payloadHash,
                           'QUARANTINED',1,createdAtMillis,completedAtMillis,
                           'Legacy v1 row has no authenticated owner or encrypted payload'
                    FROM transaction_callable_outbox
                """.trimIndent())
                db.execSQL("DROP TABLE transaction_callable_outbox")
                db.execSQL("ALTER TABLE transaction_callable_outbox_v2 RENAME TO transaction_callable_outbox")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_transaction_callable_outbox_ownerUid_state ON transaction_callable_outbox(ownerUid,state)")
            }
        }

        @Volatile private var INSTANCE: TransactionOutboxDatabase? = null

        fun getInstance(context: Context): TransactionOutboxDatabase =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    TransactionOutboxDatabase::class.java,
                    "livingops_transaction_outbox.db"
                ).addMigrations(MIGRATION_1_2).build().also { INSTANCE = it }
            }
    }
}
