package com.fitness.core.remote

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.ktx.auth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreSettings
import com.google.firebase.firestore.PersistentCacheSettings
import com.google.firebase.firestore.firestoreSettings
import com.google.firebase.firestore.ktx.firestore
import com.google.firebase.functions.FirebaseFunctions
import com.google.firebase.functions.ktx.functions
import com.google.firebase.ktx.Firebase

/**
 * Firebase entry points. Configuration is read from google-services.json at
 * build time, so nothing here needs a URL or a key.
 */
object FirebaseProvider {

    /** Must match the region the Cloud Functions are deployed to. */
    const val FUNCTIONS_REGION = "europe-west1"

    val auth: FirebaseAuth by lazy { Firebase.auth }

    val firestore: FirebaseFirestore by lazy {
        Firebase.firestore.apply {
            // Offline persistence is what replaces the hand-written sync queue:
            // reads are served from cache and writes are queued by the SDK.
            firestoreSettings = firestoreSettings {
                setLocalCacheSettings(
                    PersistentCacheSettings.newBuilder()
                        .setSizeBytes(FirebaseFirestoreSettings.CACHE_SIZE_UNLIMITED)
                        .build()
                )
            }
        }
    }

    val functions: FirebaseFunctions by lazy { Firebase.functions(FUNCTIONS_REGION) }

    val currentUserId: String? get() = auth.currentUser?.uid
}
