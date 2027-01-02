package com.example.data.local

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class EncryptedOutboxSnapshot(val ciphertext: ByteArray, val nonce: ByteArray, val payloadHash: String)

class TransactionOutboxCrypto(private val alias: String = "livingops.transaction.outbox.aes.v2") {
    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(alias, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(KeyGenParameterSpec.Builder(alias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256).setRandomizedEncryptionRequired(true).build())
        return generator.generateKey()
    }

    fun canonical(payload: Map<String, Any?>): String = canonicalValue(payload)

    private fun canonicalValue(value: Any?): String = when (value) {
        null, JSONObject.NULL -> "null"
        is Map<*, *> -> value.entries
            .sortedBy { it.key as? String ?: throw IllegalArgumentException("Kunci JSON harus String.") }
            .joinToString(prefix = "{", postfix = "}") {
                JSONObject.quote(it.key as String) + ":" + canonicalValue(it.value)
            }
        is Iterable<*> -> value.joinToString(prefix = "[", postfix = "]") { canonicalValue(it) }
        is Array<*> -> value.joinToString(prefix = "[", postfix = "]") { canonicalValue(it) }
        is Number -> value.toString().also { require(it != "NaN" && it != "Infinity" && it != "-Infinity") { "JSON number tidak finite." } }
        is Boolean -> value.toString()
        else -> JSONObject.quote(value.toString())
    }

    fun hash(payload: Map<String, Any?>): String =
        MessageDigest.getInstance("SHA-256")
            .digest(canonical(payload).toByteArray(StandardCharsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    fun encrypt(ownerUid: String, workspaceId: String, operation: String, idempotencyKey: String,
                payload: Map<String, Any?>): EncryptedOutboxSnapshot {
        require(ownerUid.isNotBlank() && workspaceId.isNotBlank() &&
            operation.isNotBlank() && idempotencyKey.isNotBlank())
        val plain = canonical(payload).toByteArray(StandardCharsets.UTF_8)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        cipher.updateAAD(aad(ownerUid, workspaceId, operation, idempotencyKey))
        return EncryptedOutboxSnapshot(cipher.doFinal(plain), cipher.iv, hash(payload))
    }

    fun decrypt(ownerUid: String, workspaceId: String, operation: String, idempotencyKey: String,
                ciphertext: ByteArray, nonce: ByteArray, expectedHash: String): Map<String, Any?> {
        require(nonce.size == 12) { "GCM nonce tidak valid." }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, nonce))
        cipher.updateAAD(aad(ownerUid, workspaceId, operation, idempotencyKey))
        val json = JSONObject(String(cipher.doFinal(ciphertext), StandardCharsets.UTF_8))
        val payload = json.keys().asSequence().associateWith { json.get(it).toKotlinValue() }
        require(hash(payload) == expectedHash) { "Payload hash mismatch; retry ditolak." }
        return payload
    }

    // Versioned length-prefixed UTF-8 fields; embedded separators cannot create collisions.
    private fun aad(owner: String, workspace: String, operation: String, key: String): ByteArray {
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).use { out ->
            out.write("OUTBOX-AAD-v1".toByteArray(StandardCharsets.UTF_8))
            listOf(owner, workspace, operation, key).forEach { field ->
                val encoded = field.toByteArray(StandardCharsets.UTF_8)
                out.writeInt(encoded.size)
                out.write(encoded)
            }
        }
        return bytes.toByteArray()
    }

    private fun Any?.toKotlinValue(): Any? = when (this) {
        null, JSONObject.NULL -> null
        is JSONObject -> keys().asSequence().associateWith { get(it).toKotlinValue() }
        is JSONArray -> (0 until length()).map { get(it).toKotlinValue() }
        else -> this
    }
}
