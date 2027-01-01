package com.example.data.sync

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.Uri
import android.util.Log
import com.example.data.local.KtpPhotoDao
import com.example.data.remote.FirestoreProvider
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.storage.StorageMetadata
import com.google.firebase.storage.storage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import java.io.File

class NetworkSyncMonitor(
    private val context: Context,
    private val ktpPhotoDao: KtpPhotoDao
) {
    private val connectivityManager =
        context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val syncMutex = Mutex()

    private val _isOnline = MutableStateFlow(checkCurrentOnline())
    val isOnline: StateFlow<Boolean> = _isOnline.asStateFlow()

    private val _isSyncingKtp = MutableStateFlow(false)
    val isSyncingKtp: StateFlow<Boolean> = _isSyncingKtp.asStateFlow()

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            updateNetworkState()
        }

        override fun onLost(network: Network) {
            updateNetworkState()
        }

        override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
            updateNetworkState()
        }
    }

    init {
        try {
            connectivityManager.registerDefaultNetworkCallback(networkCallback)
        } catch (e: Exception) {
            Log.w(TAG, "Failed to register network callback: ${e.message}")
        }
        if (_isOnline.value) {
            triggerAutoSync()
        }
    }

    private fun checkCurrentOnline(): Boolean {
        val active = connectivityManager.activeNetwork ?: return false
        val caps = connectivityManager.getNetworkCapabilities(active) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    private fun updateNetworkState() {
        val onlineNow = checkCurrentOnline()
        val wasOffline = !_isOnline.value
        _isOnline.value = onlineNow
        if (onlineNow && (wasOffline || !_isSyncingKtp.value)) {
            triggerAutoSync()
        }
    }

    fun triggerAutoSync() {
        if (!_isOnline.value) return
        scope.launch {
            syncMutex.withLock {
                if (!_isOnline.value) return@withLock
                val uploaderUid = Firebase.auth.currentUser?.uid ?: return@withLock
                val pending = ktpPhotoDao.getPendingUploads(uploaderUid)
                if (pending.isEmpty()) return@withLock

                _isSyncingKtp.value = true
                val db = FirestoreProvider.getInstance(context)
                val storage = Firebase.storage
                try {
                    for (item in pending) {
                        if (!_isOnline.value) break
                        val file = File(item.localFilePath)
                        if (!file.exists()) {
                            ktpPhotoDao.updateSyncState(
                                id = item.id,\n                                ownerUid = uploaderUid,\n                                status = "ERROR",
                                remotePath = null,
                                downloadUrl = null,
                                errorMessage = "File lokal tidak ditemukan",
                                syncedAtMillis = null
                            )
                            continue
                        }

                        ktpPhotoDao.updateSyncState(
                            id = item.id,\n                            ownerUid = uploaderUid,\n                            status = "SYNCING",
                            remotePath = null,
                            downloadUrl = null,
                            errorMessage = null,
                            syncedAtMillis = null
                        )

                        try {
                            val storagePath = "ktp_photos/${item.ownerUid}/${item.workspaceId}/${item.propertyId}/${item.id}.jpg"
                            val ref = storage.reference.child(storagePath)
                            val metadata = StorageMetadata.Builder()
                                .setContentType("image/jpeg")
                                .build()
                            ref.putFile(Uri.fromFile(file), metadata).await()
                            // Do not mint a long-lived download-token URL for identity documents.
                            // Consumers should use authenticated Storage SDK access or a trusted
                            // short-lived backend grant when cross-user access is required.
                            val now = System.currentTimeMillis()

                            ktpPhotoDao.updateSyncState(
                                id = item.id,\n                                ownerUid = uploaderUid,\n                                status = "SYNCED",
                                remotePath = storagePath,
                                downloadUrl = null,
                                errorMessage = null,
                                syncedAtMillis = now
                            )

                            // Update transaction & room ktpSyncStatus in Firestore
                            if (item.transactionId.isNotBlank()) {
                                db.collection("workspaces").document(item.workspaceId)
                                    .collection("transactions").document(item.transactionId)
                                    .update(
                                        mapOf(
                                            "ktpSyncStatus" to "SYNCED",
                                            "updatedAt" to FieldValue.serverTimestamp()
                                        )
                                    )
                            }
                            if (item.roomId.isNotBlank()) {
                                db.collection("workspaces").document(item.workspaceId)
                                    .collection("rooms").document(item.roomId)
                                    .update(
                                        mapOf(
                                            "ktpSyncStatus" to "SYNCED",
                                            "updatedAt" to FieldValue.serverTimestamp()
                                        )
                                    )
                            }
                        } catch (e: Exception) {
                            Log.w(TAG, "KTP upload deferred (${item.id}): ${e.message}")
                            ktpPhotoDao.updateSyncState(
                                id = item.id,\n                                ownerUid = uploaderUid,\n                                status = "ERROR",
                                remotePath = null,
                                downloadUrl = null,
                                errorMessage = e.localizedMessage ?: "Gagal unggah ke Storage",
                                syncedAtMillis = null
                            )
                        }
                    }
                } finally {
                    _isSyncingKtp.value = false
                }
            }
        }
    }

    fun unregister() {
        try {
            connectivityManager.unregisterNetworkCallback(networkCallback)
        } catch (_: Exception) {
        }
    }

    private companion object {
        const val TAG = "NetworkSyncMonitor"
    }
}
