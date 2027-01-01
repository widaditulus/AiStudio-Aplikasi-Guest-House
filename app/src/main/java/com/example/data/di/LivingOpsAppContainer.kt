package com.example.data.di

import android.content.Context
import com.example.data.local.KtpQueueDatabase
import com.example.data.remote.FirestoreProvider
import com.example.data.repository.LivingOpsRepository
import com.example.data.sync.NetworkSyncMonitor

/**
 * Application dependency composition root.
 *
 * Keeps Firebase/Room construction out of Composables and ViewModels.
 * This container deliberately reuses the existing singleton database/provider
 * implementations so this extraction does not change persistence behavior.
 */
class LivingOpsAppContainer(context: Context) {
    private val appContext = context.applicationContext

    private val ktpPhotoDao by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        KtpQueueDatabase.getInstance(appContext).ktpPhotoDao()
    }

    fun createNetworkSyncMonitor(): NetworkSyncMonitor =
        NetworkSyncMonitor(appContext, ktpPhotoDao)

    fun createRepository(syncMonitor: NetworkSyncMonitor): LivingOpsRepository =
        LivingOpsRepository(
            db = FirestoreProvider.getInstance(appContext),
            ktpPhotoDao = ktpPhotoDao,
            networkSyncMonitor = syncMonitor
        )
}
