package com.example.data.local

import android.content.Context
import androidx.room.*
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@Entity(tableName = "transaction_callable_outbox",
    primaryKeys = ["workspaceId", "operation", "idempotencyKey"])
data class LegacyOutboxRow(
    val workspaceId: String, val operation: String, val idempotencyKey: String,
    val payloadHash: String, val state: String, val createdAtMillis: Long,
    val completedAtMillis: Long? = null
)
@Dao interface LegacyOutboxDao { @Insert suspend fun insert(row: LegacyOutboxRow) }
@Database(entities = [LegacyOutboxRow::class], version = 1, exportSchema = false)
abstract class LegacyOutboxDatabase : RoomDatabase() { abstract fun dao(): LegacyOutboxDao }

@RunWith(AndroidJUnit4::class)
class TransactionOutboxStage2Test {
    private lateinit var context: Context
    private lateinit var db: TransactionOutboxDatabase
    private lateinit var dao: TransactionOutboxDao
    private val crypto = TransactionOutboxCrypto("livingops.outbox.test.v2")

    @Before fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, TransactionOutboxDatabase::class.java).build()
        dao = db.outboxDao()
    }
    @After fun tearDown() { db.close() }

    private fun row(uid: String, payload: Map<String, Any?>, key: String = "idem-1"): TransactionOutboxEntity {
        val encrypted = crypto.encrypt(uid, "ws-1", "recordRoomTransaction", key, payload)
        return TransactionOutboxEntity(uid, "ws-1", "recordRoomTransaction", key,
            encrypted.ciphertext, encrypted.nonce, encrypted.payloadHash, "PENDING", false, 1L)
    }

    @Test fun ownerUidIsolation() = runBlocking {
        val payload = mapOf<String, Any?>("workspaceId" to "ws-1", "idempotencyKey" to "idem-1")
        dao.insertIfAbsent(row("uid-A", payload))
        assertNotNull(dao.get("uid-A", "ws-1", "recordRoomTransaction", "idem-1"))
        assertNull(dao.get("uid-B", "ws-1", "recordRoomTransaction", "idem-1"))
        assertTrue(dao.getPending("uid-B").isEmpty())
    }

    @Test fun nestedNullsPreservedInCanonicalHashAndDecrypt() {
        val payload = mapOf<String, Any?>(
            "topNull" to null,
            "nested" to mapOf("innerNull" to null, "items" to listOf("x", null, mapOf("deepNull" to null)))
        )
        val encrypted = crypto.encrypt("uid-A", "ws-1", "recordRoomTransaction", "idem-1", payload)
        val restored = crypto.decrypt("uid-A", "ws-1", "recordRoomTransaction", "idem-1",
            encrypted.ciphertext, encrypted.nonce, encrypted.payloadHash)
        assertEquals(crypto.canonical(payload), crypto.canonical(restored))
        assertNull(restored["topNull"])
        assertNull((restored["nested"] as Map<*, *>)["innerNull"])
        assertEquals(crypto.hash(payload), crypto.hash(restored))
    }

    @Test fun hashMismatchRejected() {
        val payload = mapOf<String, Any?>("amount" to 10L)
        val encrypted = crypto.encrypt("uid-A", "ws-1", "recordRoomTransaction", "idem-1", payload)
        assertThrows(IllegalArgumentException::class.java) {
            crypto.decrypt("uid-A", "ws-1", "recordRoomTransaction", "idem-1",
                encrypted.ciphertext, encrypted.nonce, "00".repeat(32))
        }
    }

    @Test fun ciphertextAndAadTamperingRejected() {
        val payload = mapOf<String, Any?>("amount" to 10L)
        val encrypted = crypto.encrypt("uid-A", "ws-1", "recordRoomTransaction", "idem-1", payload)
        val changed = encrypted.ciphertext.copyOf().also { it[0] = (it[0].toInt() xor 1).toByte() }
        assertThrows(Exception::class.java) {
            crypto.decrypt("uid-A", "ws-1", "recordRoomTransaction", "idem-1",
                changed, encrypted.nonce, encrypted.payloadHash)
        }
        assertThrows(Exception::class.java) {
            crypto.decrypt("uid-B", "ws-1", "recordRoomTransaction", "idem-1",
                encrypted.ciphertext, encrypted.nonce, encrypted.payloadHash)
        }
        assertThrows(Exception::class.java) {
            crypto.decrypt("uid-A", "ws-2", "recordRoomTransaction", "idem-1",
                encrypted.ciphertext, encrypted.nonce, encrypted.payloadHash)
        }
    }

    @Test fun generatedGcmNoncesAreUniqueInSample() {
        val payload = mapOf<String, Any?>("value" to 1)
        val nonces = (0 until 128).map { index ->
            crypto.encrypt("uid-A", "ws-1", "recordRoomTransaction", "idem-$index", payload)
                .nonce.joinToString("") { byte -> "%02x".format(byte) }
        }
        assertEquals(nonces.size, nonces.toSet().size)
    }

    @Test fun duplicateIdempotencyKeyDoesNotCreateSecondRow() = runBlocking {
        val payload = mapOf<String, Any?>("amount" to 10L)
        assertNotEquals(-1L, dao.insertIfAbsent(row("uid-A", payload)))
        assertEquals(-1L, dao.insertIfAbsent(row("uid-A", payload)))
        assertEquals(1, dao.getPending("uid-A").size)
    }

    @Test fun reopenRecoversEncryptedPendingSnapshot() = runBlocking {
        val name = "outbox-reopen-test.db"
        context.deleteDatabase(name)
        val first = Room.databaseBuilder(context, TransactionOutboxDatabase::class.java, name).build()
        val payload = mapOf<String, Any?>("workspaceId" to "ws-1", "idempotencyKey" to "idem-1")
        first.outboxDao().insertIfAbsent(row("uid-A", payload))
        first.close()
        val reopened = Room.databaseBuilder(context, TransactionOutboxDatabase::class.java, name).build()
        try {
            val saved = reopened.outboxDao().getPending("uid-A").single()
            assertEquals(crypto.canonical(payload), crypto.canonical(crypto.decrypt(saved.ownerUid,
                saved.workspaceId, saved.operation, saved.idempotencyKey,
                saved.snapshotCiphertext, saved.nonce, saved.payloadHash)))
        } finally {
            reopened.close()
            context.deleteDatabase(name)
        }
    }

    @Test fun migrationV1ToV2QuarantinesLegacyRowsAndCreatesPkAndIndex() = runBlocking {
        val name = "outbox-v1-migration-test.db"
        context.deleteDatabase(name)
        val legacy = Room.databaseBuilder(context, LegacyOutboxDatabase::class.java, name).build()
        legacy.dao().insert(LegacyOutboxRow("ws-old", "recordRoomTransaction", "idem-old",
            "legacy-hash", "PENDING", 123L))
        legacy.close()
        val migrated = Room.databaseBuilder(context, TransactionOutboxDatabase::class.java, name)
            .addMigrations(TransactionOutboxDatabase.MIGRATION_1_2).build()
        try {
            val sql = migrated.openHelper.readableDatabase
            val rows = sql.query("SELECT ownerUid,workspaceId,state,quarantined,quarantineReason FROM transaction_callable_outbox")
            assertTrue(rows.moveToFirst())
            assertEquals("", rows.getString(0))
            assertEquals("ws-old", rows.getString(1))
            assertEquals("QUARANTINED", rows.getString(2))
            assertEquals(1, rows.getInt(3))
            assertFalse(rows.isNull(4))
            rows.close()

            val info = sql.query("PRAGMA table_info(transaction_callable_outbox)")
            val pk = mutableListOf<Pair<Int, String>>()
            while (info.moveToNext()) {
                val order = info.getInt(info.getColumnIndexOrThrow("pk"))
                if (order > 0) pk += order to info.getString(info.getColumnIndexOrThrow("name"))
            }
            info.close()
            assertEquals(listOf("ownerUid", "workspaceId", "operation", "idempotencyKey"),
                pk.sortedBy { it.first }.map { it.second })

            val indexes = sql.query("PRAGMA index_list(transaction_callable_outbox)")
            var found = false
            while (indexes.moveToNext()) {
                if (indexes.getString(indexes.getColumnIndexOrThrow("name")) ==
                    "index_transaction_callable_outbox_ownerUid_state") found = true
            }
            indexes.close()
            assertTrue(found)
        } finally {
            migrated.close()
            context.deleteDatabase(name)
        }
    }
}
