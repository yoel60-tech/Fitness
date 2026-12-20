package com.fitness.core.remote

import com.fitness.core.model.MealEntry
import com.fitness.core.model.MealItem
import com.fitness.core.model.ParseMealResult
import com.fitness.core.model.ParseTurn
import com.fitness.core.model.Profile
import com.fitness.core.model.SavedMeal
import com.google.firebase.Timestamp
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

/**
 * All Firestore and Cloud Function access.
 *
 * Reads are exposed as Flows backed by snapshot listeners, so they update live
 * and are served from the local cache when offline. Writes go straight to the
 * SDK, which queues them itself until connectivity returns — there is no
 * outbox to maintain.
 */
class FirestoreDataSource(
    private val firestore: com.google.firebase.firestore.FirebaseFirestore = FirebaseProvider.firestore,
    private val functions: com.google.firebase.functions.FirebaseFunctions = FirebaseProvider.functions,
) {

    // ---- auth ----

    suspend fun signInWithGoogle(idToken: String): String {
        val credential = GoogleAuthProvider.getCredential(idToken, null)
        val result = FirebaseProvider.auth.signInWithCredential(credential).await()
        val uid = result.user?.uid ?: error("Sign-in returned no user")

        // Make sure the profile document exists before anything queries it.
        firestore.collection("users").document(uid).set(
            mapOf("displayName" to result.user?.displayName),
            SetOptions.merge(),
        ).await()

        return uid
    }

    fun signOut() = FirebaseProvider.auth.signOut()

    // ---- profile ----

    fun observeProfile(uid: String): Flow<Profile?> = callbackFlow {
        val registration = firestore.collection("users").document(uid)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    close(error)
                    return@addSnapshotListener
                }
                trySend(snapshot?.takeIf { it.exists() }?.toProfile(uid))
            }
        awaitClose { registration.remove() }
    }

    suspend fun profile(uid: String): Profile? =
        firestore.collection("users").document(uid).get().await()
            .takeIf { it.exists() }?.toProfile(uid)

    suspend fun updateGoals(uid: String, calorieGoal: Int?, proteinGoal: Int?) {
        firestore.collection("users").document(uid).set(
            mapOf(
                "dailyCalorieGoal" to calorieGoal,
                "dailyProteinGoal" to proteinGoal,
            ),
            SetOptions.merge(),
        ).await()
    }

    suspend fun familyMembers(familyId: String): List<Profile> =
        firestore.collection("users")
            .whereEqualTo("familyId", familyId)
            .get().await()
            .documents.map { it.toProfile(it.id) }

    // ---- meals ----

    private fun entriesRef(uid: String) =
        firestore.collection("users").document(uid).collection("entries")

    fun observeEntriesBetween(uid: String, fromMillis: Long, toMillis: Long): Flow<List<MealEntry>> =
        callbackFlow {
            val registration = entriesRef(uid)
                .whereGreaterThanOrEqualTo("eatenAt", Timestamp(fromMillis / 1000, 0))
                .whereLessThan("eatenAt", Timestamp(toMillis / 1000, 0))
                .orderBy("eatenAt", Query.Direction.ASCENDING)
                .addSnapshotListener { snapshot, error ->
                    if (error != null) {
                        close(error)
                        return@addSnapshotListener
                    }
                    trySend(
                        snapshot?.documents?.map { doc ->
                            // hasPendingWrites is how the UI knows a row hasn't
                            // reached the server yet.
                            doc.toMealEntry(snapshot.metadata.hasPendingWrites())
                        }.orEmpty()
                    )
                }
            awaitClose { registration.remove() }
        }

    suspend fun entry(uid: String, entryId: String): MealEntry? =
        entriesRef(uid).document(entryId).get().await()
            .takeIf { it.exists() }?.toMealEntry(false)

    suspend fun upsertEntry(uid: String, entry: MealEntry) {
        entriesRef(uid).document(entry.id).set(entry.toMap()).await()
    }

    /**
     * Fire-and-forget variant: returns as soon as the write is in the local
     * cache. Awaiting the task would hang until the device is back online.
     */
    fun upsertEntryOffline(uid: String, entry: MealEntry) {
        entriesRef(uid).document(entry.id).set(entry.toMap())
    }

    fun deleteEntry(uid: String, entryId: String) {
        entriesRef(uid).document(entryId).delete()
    }

    // ---- saved meals ----

    private fun savedMealsRef(familyId: String) =
        firestore.collection("families").document(familyId).collection("savedMeals")

    /**
     * The rules only return a doc that is yours or shared, and Firestore can't
     * filter by "either" in one query — so this runs both and merges.
     */
    fun observeSavedMeals(familyId: String, uid: String): Flow<List<SavedMeal>> = callbackFlow {
        val own = mutableListOf<SavedMeal>()
        val shared = mutableListOf<SavedMeal>()

        fun emitMerged() {
            val merged = (own + shared)
                .associateBy { it.id }
                .values
                .sortedBy { it.name }
            trySend(merged)
        }

        val ownReg = savedMealsRef(familyId)
            .whereEqualTo("ownerId", uid)
            .addSnapshotListener { snapshot, error ->
                if (error != null) return@addSnapshotListener
                own.clear()
                own.addAll(snapshot?.documents?.map { it.toSavedMeal() }.orEmpty())
                emitMerged()
            }

        val sharedReg = savedMealsRef(familyId)
            .whereEqualTo("isShared", true)
            .addSnapshotListener { snapshot, error ->
                if (error != null) return@addSnapshotListener
                shared.clear()
                shared.addAll(snapshot?.documents?.map { it.toSavedMeal() }.orEmpty())
                emitMerged()
            }

        awaitClose {
            ownReg.remove()
            sharedReg.remove()
        }
    }

    suspend fun savedMeal(familyId: String, id: String): SavedMeal? =
        savedMealsRef(familyId).document(id).get().await()
            .takeIf { it.exists() }?.toSavedMeal()

    suspend fun findSavedMealByBarcode(familyId: String, barcode: String): SavedMeal? =
        savedMealsRef(familyId)
            .whereEqualTo("barcode", barcode)
            .limit(1)
            .get().await()
            .documents.firstOrNull()?.toSavedMeal()

    fun upsertSavedMeal(familyId: String, meal: SavedMeal) {
        savedMealsRef(familyId).document(meal.id).set(meal.toMap())
    }

    fun deleteSavedMeal(familyId: String, id: String) {
        savedMealsRef(familyId).document(id).delete()
    }

    // ---- callable functions ----

    suspend fun parseMeal(text: String, history: List<ParseTurn> = emptyList()): ParseMealResult {
        val payload = mapOf(
            "text" to text,
            "history" to history.map { mapOf("role" to it.role, "content" to it.content) },
        )
        val raw = functions.getHttpsCallable("parseMeal").call(payload).await().getData()
        return (raw as? Map<*, *>)?.toParseResult()
            ?: error("parseMeal returned an unexpected shape")
    }

    suspend fun createFamily(name: String): String {
        val raw = functions.getHttpsCallable("createFamily")
            .call(mapOf("name" to name)).await().getData()
        return (raw as? Map<*, *>)?.get("familyId") as? String
            ?: error("createFamily returned no familyId")
    }

    suspend fun createInvite(): String {
        val raw = functions.getHttpsCallable("createInvite").call().await().getData()
        return (raw as? Map<*, *>)?.get("code") as? String
            ?: error("createInvite returned no code")
    }

    suspend fun redeemInvite(code: String): String {
        val raw = functions.getHttpsCallable("redeemInvite")
            .call(mapOf("code" to code)).await().getData()
        return (raw as? Map<*, *>)?.get("familyId") as? String
            ?: error("redeemInvite returned no familyId")
    }

    /** Returns the workbook as raw bytes, decoded from the function's base64. */
    suspend fun exportXlsx(fromMillis: Long, toMillis: Long, timeZone: String): ByteArray {
        val raw = functions.getHttpsCallable("exportXlsx").call(
            mapOf(
                "fromMillis" to fromMillis,
                "toMillis" to toMillis,
                "timeZone" to timeZone,
            )
        ).await().getData()
        val base64 = (raw as? Map<*, *>)?.get("base64") as? String
            ?: error("exportXlsx returned no file")
        return android.util.Base64.decode(base64, android.util.Base64.DEFAULT)
    }
}

// ---- mapping ----
// Explicit both ways so a field rename can't silently drop data.

private fun DocumentSnapshot.toProfile(uid: String) = Profile(
    id = uid,
    familyId = getString("familyId"),
    displayName = getString("displayName"),
    dailyCalorieGoal = getLong("dailyCalorieGoal")?.toInt(),
    dailyProteinGoal = getLong("dailyProteinGoal")?.toInt(),
)

private fun DocumentSnapshot.toMealEntry(pendingWrite: Boolean) = MealEntry(
    id = id,
    eatenAtMillis = getTimestamp("eatenAt")?.toDate()?.time ?: 0L,
    rawText = getString("rawText").orEmpty(),
    totalCalories = (getLong("totalCalories") ?: 0L).toInt(),
    totalProteinG = getDouble("totalProteinG") ?: 0.0,
    source = getString("source") ?: MealEntry.SOURCE_TEXT,
    items = (get("items") as? List<*>).orEmpty().mapNotNull { raw ->
        (raw as? Map<*, *>)?.let {
            MealItem(
                name = it["name"] as? String ?: return@let null,
                quantity = (it["quantity"] as? Number)?.toDouble() ?: 1.0,
                unit = it["unit"] as? String ?: "",
                calories = (it["calories"] as? Number)?.toInt() ?: 0,
                proteinG = (it["proteinG"] as? Number)?.toDouble() ?: 0.0,
                confidence = (it["confidence"] as? Number)?.toDouble() ?: 1.0,
            )
        }
    },
    pendingWrite = pendingWrite,
)

private fun MealEntry.toMap(): Map<String, Any?> = mapOf(
    "eatenAt" to Timestamp(eatenAtMillis / 1000, ((eatenAtMillis % 1000) * 1_000_000).toInt()),
    "rawText" to rawText,
    "totalCalories" to totalCalories,
    "totalProteinG" to totalProteinG,
    "source" to source,
    "items" to items.map {
        mapOf(
            "name" to it.name,
            "quantity" to it.quantity,
            "unit" to it.unit,
            "calories" to it.calories,
            "proteinG" to it.proteinG,
            "confidence" to it.confidence,
        )
    },
)

private fun DocumentSnapshot.toSavedMeal() = SavedMeal(
    id = id,
    ownerId = getString("ownerId").orEmpty(),
    name = getString("name").orEmpty(),
    isShared = getBoolean("isShared") ?: false,
    calories = (getLong("calories") ?: 0L).toInt(),
    proteinG = getDouble("proteinG") ?: 0.0,
    defaultQuantity = getDouble("defaultQuantity"),
    defaultUnit = getString("defaultUnit"),
    barcode = getString("barcode"),
)

private fun SavedMeal.toMap(): Map<String, Any?> = mapOf(
    "ownerId" to ownerId,
    "name" to name,
    "isShared" to isShared,
    "calories" to calories,
    "proteinG" to proteinG,
    "defaultQuantity" to defaultQuantity,
    "defaultUnit" to defaultUnit,
    "barcode" to barcode,
)

private fun Map<*, *>.toParseResult() = ParseMealResult(
    status = this["status"] as? String ?: "parsed",
    question = this["question"] as? String ?: "",
    items = (this["items"] as? List<*>).orEmpty().mapNotNull { raw ->
        (raw as? Map<*, *>)?.let {
            MealItem(
                name = it["name"] as? String ?: return@let null,
                quantity = (it["quantity"] as? Number)?.toDouble() ?: 1.0,
                unit = it["unit"] as? String ?: "",
                calories = (it["calories"] as? Number)?.toInt() ?: 0,
                // The function speaks snake_case; the app speaks camelCase.
                proteinG = (it["protein_g"] as? Number)?.toDouble() ?: 0.0,
                confidence = (it["confidence"] as? Number)?.toDouble() ?: 1.0,
            )
        }
    },
    totalCalories = (this["total_calories"] as? Number)?.toInt() ?: 0,
    totalProteinG = (this["total_protein_g"] as? Number)?.toDouble() ?: 0.0,
    notes = this["notes"] as? String ?: "",
    lowConfidence = this["low_confidence"] as? Boolean ?: false,
)
