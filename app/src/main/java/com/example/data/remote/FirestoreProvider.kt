package com.example.data.remote

import android.content.Context
import com.example.R
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.PersistentCacheSettings
import com.google.firebase.firestore.firestoreSettings

object FirestoreProvider {
    @Volatile
    private var instance: FirebaseFirestore? = null

    fun getInstance(context: Context): FirebaseFirestore {
        return instance ?: synchronized(this) {
            instance ?: FirebaseFirestore.getInstance(
                context.applicationContext.getString(R.string.firestore_database_id)
            ).apply {
                firestoreSettings = firestoreSettings {
                    setLocalCacheSettings(PersistentCacheSettings.newBuilder().build())
                }
            }.also { instance = it }
        }
    }
}
