package com.fitness.core.remote

import com.fitness.core.model.BodyMeasurement
import com.fitness.core.model.GoalRecord
import com.fitness.core.model.MealEntry
import com.fitness.core.model.MealItem
import com.fitness.core.model.ParseMealResult
import com.fitness.core.model.ParseTurn
import com.fitness.core.model.Profile
import com.fitness.core.model.SavedItem
import com.fitness.core.model.SavedMeal
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.Source
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

/**
 * All Firestore and Cloud Function access.
 *
 * Reads are exposed as Flows backed by snapshot listeners, so they update live
 * and are served from the local cache when offline. Writes go straight to the
 * SDK, which queues them itself until connectivity returns — there is no
 * outbox to maintain.
 */
/**
 * Treat days as they come off the wire: ISO day to the millis it was marked.
 *
 * [loaded] false means the listener has errored, not that nothing is marked —
 * the distinction the whole rule depends on. Dates stay strings until the
 * repository lifts them, so the storage boundary is the only place that knows
 * about ISO text.
 */
data class TreatDayPage(
    val markedAt: Map<String, Long> = emptyMap(),
    val loaded: Boolean = false,
)

class FirestoreDataSource(
    private val firestore: com.google.firebase.firestore.FirebaseFirestore = FirebaseProvider.firestore,
    private val functions: com.google.firebase.functions.FirebaseFunctions = FirebaseProvider.functions,
) {

    // ---- auth ----

    /**
     * Private-family sign-in: no real identity check, just "which of us is
     * this device". Firebase Auth still issues a real uid, so security rules
     * keep working exactly as if this were Google Sign-In.
     */
    suspend fun signInAs(displayName: String): String {
        val existingUid = FirebaseProvider.auth.currentUser?.uid
        val uid = existingUid ?: FirebaseProvider.auth.signInAnonymously().await()
            .user?.uid ?: error("Sign-in returned no user")

        firestore.collection("users").document(uid).set(
            mapOf("displayName" to displayName),
            SetOptions.merge(),
        ).await()

        return uid
    }

    /**
     * Google sign-in. An anonymous session is upgraded in place (same uid), so
     * meals already saved on this device stay with the account. If the Google
     * account was already used on another device, we sign in to it instead.
     */
    suspend fun signInWithGoogle(idToken: String, googleName: String?): String {
        val auth = FirebaseProvider.auth
        val credential = com.google.firebase.auth.GoogleAuthProvider.getCredential(idToken, null)
        val current = auth.currentUser
        val user = if (current != null && current.isAnonymous) {
            try {
                current.linkWithCredential(credential).await().user
            } catch (e: com.google.firebase.auth.FirebaseAuthUserCollisionException) {
                auth.signInWithCredential(credential).await().user
            }
        } else {
            auth.signInWithCredential(credential).await().user
        } ?: error("Google sign-in returned no user")

        val ref = firestore.collection("users").document(user.uid)
        if (ref.get().await().getString("displayName").isNullOrBlank()) {
            ref.set(
                mapOf("displayName" to (googleName ?: user.displayName ?: "")),
                SetOptions.merge(),
            ).await()
        }
        return user.uid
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

    /** Optional — only used to estimate resting calories burned. */
    suspend fun updateBody(uid: String, weightKg: Double?, heightCm: Int?, birthYear: Int?, sex: String?) {
        firestore.collection("users").document(uid).set(
            mapOf(
                "weightKg" to weightKg,
                "heightCm" to heightCm,
                "birthYear" to birthYear,
                "sex" to sex,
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

    private fun entriesQuery(uid: String, fromMillis: Long, toMillis: Long): Query =
        entriesRef(uid)
            .whereGreaterThanOrEqualTo("eatenAt", Timestamp(fromMillis / 1000, 0))
            .whereLessThan("eatenAt", Timestamp(toMillis / 1000, 0))
            .orderBy("eatenAt", Query.Direction.ASCENDING)

    /**
     * Reads the range from the server, never from the cache, and throws if the
     * server cannot be reached. Nothing is returned: the result lands in the
     * cache, and the live listeners deliver it from there.
     */
    suspend fun fetchEntriesFromServer(uid: String, fromMillis: Long, toMillis: Long) {
        entriesQuery(uid, fromMillis, toMillis).get(Source.SERVER).await()
    }

    private val reconnectLock = Mutex()

    /**
     * Drops the server connection and opens a new one. A connection that went
     * quiet in the background reports no error, and its listeners keep serving
     * the cache; this makes all of them ask again. Queued writes are kept.
     */
    suspend fun reconnect() = withContext(NonCancellable) {
        reconnectLock.withLock {
            // NonCancellable: leaving between these two would leave the app offline.
            firestore.disableNetwork().await()
            firestore.enableNetwork().await()
        }
    }

    fun observeEntriesBetween(uid: String, fromMillis: Long, toMillis: Long): Flow<List<MealEntry>> =
        callbackFlow {
            val registration = entriesQuery(uid, fromMillis, toMillis)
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

    // ---- goal history ----

    private fun goalHistoryRef(uid: String) =
        firestore.collection("users").document(uid).collection("goalHistory")

    /**
     * Keyed by the date the goal took effect, so setting a goal twice in one
     * day overwrites rather than piling up records nobody can tell apart.
     */
    suspend fun writeGoals(uid: String, record: GoalRecord, previous: GoalRecord?) {
        val batch = firestore.batch()
        batch.set(
            firestore.collection("users").document(uid),
            mapOf(
                "dailyCalorieGoal" to record.calorieGoal,
                "dailyProteinGoal" to record.proteinGoal,
                "dailyCarbGoal" to record.carbGoal,
                "dailyFatGoal" to record.fatGoal,
            ),
            SetOptions.merge(),
        )
        for (goal in listOfNotNull(previous, record)) {
            batch.set(
                goalHistoryRef(uid).document(goal.effectiveFrom),
                mapOf(
                    "effectiveFrom" to goal.effectiveFrom,
                    "calorieGoal" to goal.calorieGoal,
                    "proteinGoal" to goal.proteinGoal,
                    "carbGoal" to goal.carbGoal,
                    "fatGoal" to goal.fatGoal,
                ),
            )
        }
        batch.commit().await()
    }

    fun observeGoalHistory(uid: String): Flow<List<GoalRecord>> = callbackFlow {
        val registration = goalHistoryRef(uid)
            .addSnapshotListener { snapshot, error ->
                if (error != null) return@addSnapshotListener
                trySend(snapshot?.documents?.map { it.toGoalRecord() }.orEmpty())
            }
        awaitClose { registration.remove() }
    }

    suspend fun goalHistory(uid: String): List<GoalRecord> =
        runCatching { goalHistoryRef(uid).get().await().documents.map { it.toGoalRecord() } }
            .getOrDefault(emptyList())

    // ---- body measurements ----

    private fun measurementsRef(uid: String) =
        firestore.collection("users").document(uid).collection("measurements")

    /**
     * Newest first, and capped: the chart and the history list both stop well
     * short of two years, and an uncapped listener on a collection that only
     * ever grows is a bill that arrives later.
     */
    fun observeMeasurements(uid: String, limit: Long = 104): Flow<List<BodyMeasurement>> =
        callbackFlow {
            val registration = measurementsRef(uid)
                .orderBy("date", Query.Direction.DESCENDING)
                .limit(limit)
                .addSnapshotListener { snapshot, error ->
                    if (error != null) {
                        close(error)
                        return@addSnapshotListener
                    }
                    trySend(snapshot?.documents?.map { it.toBodyMeasurement() }.orEmpty())
                }
            awaitClose { registration.remove() }
        }

    suspend fun measurement(uid: String, date: String): BodyMeasurement? =
        measurementsRef(uid).document(date).get().await()
            .takeIf { it.exists() }?.toBodyMeasurement()

    /**
     * Keyed by the Friday it belongs to, so re-measuring the same week
     * overwrites rather than piling up two records nobody can tell apart —
     * the same reason goalHistory is keyed by its effective date.
     *
     * [cleared] names the fields the user blanked out. They have to be deleted
     * explicitly: the write is a merge and [BodyMeasurement.toMap] omits nulls,
     * so an omitted field means "leave whatever is there" rather than "erase".
     */
    suspend fun upsertMeasurement(
        uid: String,
        measurement: BodyMeasurement,
        cleared: Set<String> = emptySet(),
    ) {
        val payload = measurement.toMap() + cleared.associateWith { FieldValue.delete() }
        measurementsRef(uid).document(measurement.date).set(payload, SetOptions.merge()).await()
    }

    fun deleteMeasurement(uid: String, date: String) {
        measurementsRef(uid).document(date).delete()
    }

    /**
     * Merges only the weight, leaving height, birth year and sex untouched.
     *
     * Separate from [updateBody], which writes all four together and would
     * blank the other three when called with the one value a weigh-in knows.
     */
    suspend fun updateWeight(uid: String, weightKg: Double) {
        firestore.collection("users").document(uid)
            .set(mapOf("weightKg" to weightKg), SetOptions.merge()).await()
    }

    // ---- treat days ----

    private fun treatDaysRef(uid: String) =
        firestore.collection("users").document(uid).collection("treatDays")

    /**
     * Every treat day, uncapped, and honest about not having arrived yet.
     *
     * Uncapped unlike [observeMeasurements], which is the same shape: a treat
     * day is at most one a week, so a lifetime of them is a few hundred tiny
     * documents. A limit here would be worse than useless — the rule asks
     * whether ANY marked day sits near the one being marked, and a truncated
     * answer would quietly say no.
     *
     * The failure is reported rather than swallowed. Everywhere else in this
     * class an error degrades to an empty list, which is harmless when empty
     * means "nothing to show". Here empty is a claim that no day is marked,
     * and acting on it would hand out a second treat day in the same week.
     */
    fun observeTreatDays(uid: String): Flow<TreatDayPage> = callbackFlow {
        val registration = treatDaysRef(uid)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    trySend(TreatDayPage(loaded = false))
                    return@addSnapshotListener
                }
                val marked = snapshot?.documents.orEmpty()
                    .mapNotNull { doc ->
                        val date = doc.getString("date") ?: doc.id
                        date to (doc.getLong("markedAt") ?: 0L)
                    }
                    .toMap()
                trySend(TreatDayPage(markedAt = marked, loaded = true))
            }
        awaitClose { registration.remove() }
    }

    /**
     * Not awaited, and not a transaction, for the reason every other write
     * here is not: awaiting would hang until the device is back online, and a
     * day marked on the sofa with no signal has to feel instant.
     *
     * Two devices signed in as the same person could therefore both write days
     * that sit too close. TreatDays.effective settles that deterministically
     * on read, which is cheaper than making this the one feature that needs a
     * network.
     */
    fun markTreatDay(uid: String, date: String, markedAt: Long) {
        treatDaysRef(uid).document(date).set(
            mapOf("date" to date, "markedAt" to markedAt),
        )
    }

    fun unmarkTreatDay(uid: String, date: String) {
        treatDaysRef(uid).document(date).delete()
    }

    // ---- saved meals ----

    private fun savedMealsRef(familyId: String) =
        firestore.collection("families").document(familyId).collection("savedMeals")

    /**
     * One listener, no filter: the saved list is the household's, and the
     * rules now return every row in the family. This used to run two queries
     * (mine + shared) and merge them, because a row could be invisible to the
     * other member — that can no longer happen.
     */
    fun observeSavedMeals(familyId: String, uid: String): Flow<List<SavedMeal>> = callbackFlow {
        val registration = savedMealsRef(familyId)
            .addSnapshotListener { snapshot, error ->
                if (error != null) return@addSnapshotListener
                trySend(snapshot?.documents?.map { it.toSavedMeal() }.orEmpty().sortedBy { it.name })
            }
        awaitClose { registration.remove() }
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

    /**
     * Merges rather than replaces: `useCount`/`lastUsedAt` are written only by
     * [recordSavedMealUse] and are deliberately not in [toMap], so a plain
     * `set` would reset a meal's usage every time it was edited.
     */
    fun upsertSavedMeal(familyId: String, meal: SavedMeal, isNew: Boolean = false) {
        savedMealsRef(familyId).document(meal.id)
            .set(meal.toMap() + createdStamp(isNew), SetOptions.merge())
    }

    /**
     * Adds or removes [uid] from the pin list.
     *
     * An array operation rather than a read-modify-write: both phones can pin
     * the same meal at the same moment and neither should erase the other.
     */
    fun setSavedMealPinned(familyId: String, id: String, uid: String, pinned: Boolean) {
        savedMealsRef(familyId).document(id).set(
            mapOf(
                "pinnedBy" to
                    if (pinned) FieldValue.arrayUnion(uid) else FieldValue.arrayRemove(uid),
            ),
            SetOptions.merge(),
        )
    }

    /** One atomic bump per log, so two devices logging at once both count. */
    fun recordSavedMealUse(familyId: String, id: String) {
        savedMealsRef(familyId).document(id).set(
            mapOf(
                "useCount" to FieldValue.increment(1),
                "lastUsedAt" to FieldValue.serverTimestamp(),
            ),
            SetOptions.merge(),
        )
    }

    fun deleteSavedMeal(familyId: String, id: String) {
        savedMealsRef(familyId).document(id).delete()
    }

    /**
     * Bumps every saved document a meal used, in one batch.
     *
     * One batch rather than a loop of single writes because a meal routinely
     * uses four or five saved foods, and five separate round trips to record a
     * single tap is five chances for a partial count.
     */
    fun recordSavedUses(familyId: String, mealIds: List<String>, itemIds: List<String>) {
        if (mealIds.isEmpty() && itemIds.isEmpty()) return

        val batch = firestore.batch()
        val payload = mapOf(
            "useCount" to FieldValue.increment(1),
            "lastUsedAt" to FieldValue.serverTimestamp(),
        )
        mealIds.forEach { batch.set(savedMealsRef(familyId).document(it), payload, SetOptions.merge()) }
        itemIds.forEach { batch.set(savedItemsRef(familyId).document(it), payload, SetOptions.merge()) }
        batch.commit()
    }

    /**
     * Remembers that one [unit] of this food is [factor] of its saved unit.
     *
     * Written as a nested merge rather than through toMap, for the same reason
     * useCount is: an ordinary edit of the food must not wipe what was learned
     * about it, and a second unit learned later must not wipe the first.
     */
    fun recordUnitConversion(
        familyId: String,
        id: String,
        isMeal: Boolean,
        unit: String,
        factor: Double,
    ) {
        if (unit.isBlank() || factor <= 0.0) return
        val ref = if (isMeal) savedMealsRef(familyId).document(id)
        else savedItemsRef(familyId).document(id)
        ref.set(mapOf("unitConversions" to mapOf(unit to factor)), SetOptions.merge())
    }

    /** Asks the model how many [toUnit] one [fromUnit] of [food] is. */
    suspend fun unitConversion(food: String, fromUnit: String, toUnit: String): Double? {
        val raw = functions.getHttpsCallable("unitConversion").call(
            mapOf("food" to food, "fromUnit" to fromUnit, "toUnit" to toUnit),
        ).await().getData()
        return ((raw as? Map<*, *>)?.get("factor") as? Number)?.toDouble()?.takeIf { it > 0.0 }
    }

    // ---- saved items ----
    // Same shape and same "own + shared, merged client-side" reasoning as
    // saved meals above — see that block's comment.

    private fun savedItemsRef(familyId: String) =
        firestore.collection("families").document(familyId).collection("savedItems")

    /** One unfiltered listener, same reasoning as [observeSavedMeals]. */
    fun observeSavedItems(familyId: String, uid: String): Flow<List<SavedItem>> = callbackFlow {
        val registration = savedItemsRef(familyId)
            .addSnapshotListener { snapshot, error ->
                if (error != null) return@addSnapshotListener
                trySend(snapshot?.documents?.map { it.toSavedItem() }.orEmpty().sortedBy { it.name })
            }
        awaitClose { registration.remove() }
    }

    suspend fun savedItem(familyId: String, id: String): SavedItem? =
        savedItemsRef(familyId).document(id).get().await()
            .takeIf { it.exists() }?.toSavedItem()

    /** Merges, for the same reason as [upsertSavedMeal]. */
    fun upsertSavedItem(familyId: String, item: SavedItem, isNew: Boolean = false) {
        savedItemsRef(familyId).document(item.id)
            .set(item.toMap() + createdStamp(isNew), SetOptions.merge())
    }

    /** See [setSavedMealPinned]. */
    fun setSavedItemPinned(familyId: String, id: String, uid: String, pinned: Boolean) {
        savedItemsRef(familyId).document(id).set(
            mapOf(
                "pinnedBy" to
                    if (pinned) FieldValue.arrayUnion(uid) else FieldValue.arrayRemove(uid),
            ),
            SetOptions.merge(),
        )
    }

    /** See [recordSavedMealUse]. */
    fun recordSavedItemUse(familyId: String, id: String) {
        savedItemsRef(familyId).document(id).set(
            mapOf(
                "useCount" to FieldValue.increment(1),
                "lastUsedAt" to FieldValue.serverTimestamp(),
            ),
            SetOptions.merge(),
        )
    }

    fun deleteSavedItem(familyId: String, id: String) {
        savedItemsRef(familyId).document(id).delete()
    }

    /**
     * `createdAt` is written once, when the document is first saved — every
     * later edit merges without it, so "newest" keeps meaning when it was
     * saved rather than when it was last touched.
     */
    private fun createdStamp(isNew: Boolean): Map<String, Any?> =
        if (isNew) mapOf("createdAt" to FieldValue.serverTimestamp()) else emptyMap()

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
    weightKg = getDouble("weightKg"),
    heightCm = getLong("heightCm")?.toInt(),
    birthYear = getLong("birthYear")?.toInt(),
    sex = getString("sex"),
    dailyCarbGoal = getLong("dailyCarbGoal")?.toInt(),
    dailyFatGoal = getLong("dailyFatGoal")?.toInt(),
)

private fun DocumentSnapshot.toMealEntry(pendingWrite: Boolean) = MealEntry(
    id = id,
    eatenAtMillis = getTimestamp("eatenAt")?.toDate()?.time ?: 0L,
    rawText = getString("rawText").orEmpty(),
    totalCalories = (getLong("totalCalories") ?: 0L).toInt(),
    totalProteinG = getDouble("totalProteinG") ?: 0.0,
    totalCarbsG = getDouble("totalCarbsG"),
    totalFatG = getDouble("totalFatG"),
    totalFiberG = getDouble("totalFiberG"),
    source = getString("source") ?: MealEntry.SOURCE_TEXT,
    items = (get("items") as? List<*>).orEmpty().mapNotNull { raw ->
        (raw as? Map<*, *>)?.let {
            MealItem(
                name = it["name"] as? String ?: return@let null,
                quantity = (it["quantity"] as? Number)?.toDouble() ?: 1.0,
                unit = it["unit"] as? String ?: "",
                calories = (it["calories"] as? Number)?.toInt() ?: 0,
                proteinG = (it["proteinG"] as? Number)?.toDouble() ?: 0.0,
                // Deliberately no fallback: a missing key means nobody measured
                // it, and 0.0 would claim they did and found none.
                carbsG = (it["carbsG"] as? Number)?.toDouble(),
                fatG = (it["fatG"] as? Number)?.toDouble(),
                fiberG = (it["fiberG"] as? Number)?.toDouble(),
                confidence = (it["confidence"] as? Number)?.toDouble() ?: 1.0,
            )
        }
    },
    pendingWrite = pendingWrite,
)

private fun MealEntry.toMap(): Map<String, Any?> = buildMap {
    put("eatenAt", Timestamp(eatenAtMillis / 1000, ((eatenAtMillis % 1000) * 1_000_000).toInt()))
    put("rawText", rawText)
    put("totalCalories", totalCalories)
    put("totalProteinG", totalProteinG)
    // Omitted rather than written as null, so "unknown" survives a round trip
    // instead of coming back as a measured zero.
    totalCarbsG?.let { put("totalCarbsG", it) }
    totalFatG?.let { put("totalFatG", it) }
    totalFiberG?.let { put("totalFiberG", it) }
    put("source", source)
    put("items", items.map { item ->
        buildMap {
            put("name", item.name)
            put("quantity", item.quantity)
            put("unit", item.unit)
            put("calories", item.calories)
            put("proteinG", item.proteinG)
            item.carbsG?.let { put("carbsG", it) }
            item.fatG?.let { put("fatG", it) }
            item.fiberG?.let { put("fiberG", it) }
            put("confidence", item.confidence)
        }
    })
}

private fun DocumentSnapshot.toGoalRecord() = GoalRecord(
    // The document id is the date, so a record is readable even if the field
    // was never written.
    effectiveFrom = getString("effectiveFrom") ?: id,
    calorieGoal = getLong("calorieGoal")?.toInt(),
    proteinGoal = getLong("proteinGoal")?.toInt(),
    carbGoal = getLong("carbGoal")?.toInt(),
    fatGoal = getLong("fatGoal")?.toInt(),
)

private fun DocumentSnapshot.toBodyMeasurement() = BodyMeasurement(
    // The document id is the date, so a record stays readable even if the
    // field was never written — same fallback as toGoalRecord.
    date = getString("date") ?: id,
    weightKg = getDouble("weightKg"),
    waistCm = getDouble("waistCm"),
    bellyCm = getDouble("bellyCm"),
    chestCm = getDouble("chestCm"),
    thighCm = getDouble("thighCm"),
    armCm = getDouble("armCm"),
    recordedAtMillis = getTimestamp("recordedAt")?.toDate()?.time ?: 0L,
)

/**
 * Nulls are omitted rather than written, so a merge that carries only the
 * weight cannot erase a waist measured last week. Clearing a field is an
 * explicit FieldValue.delete() — see upsertMeasurement.
 */
private fun BodyMeasurement.toMap(): Map<String, Any?> = buildMap {
    put("date", date)
    weightKg?.let { put("weightKg", it) }
    waistCm?.let { put("waistCm", it) }
    bellyCm?.let { put("bellyCm", it) }
    chestCm?.let { put("chestCm", it) }
    thighCm?.let { put("thighCm", it) }
    armCm?.let { put("armCm", it) }
    put("recordedAt", FieldValue.serverTimestamp())
}

private fun DocumentSnapshot.toSavedMeal() = SavedMeal(
    id = id,
    ownerId = getString("ownerId").orEmpty(),
    name = getString("name").orEmpty(),
    calories = (getLong("calories") ?: 0L).toInt(),
    proteinG = getDouble("proteinG") ?: 0.0,
    carbsG = getDouble("carbsG"),
    fatG = getDouble("fatG"),
    fiberG = getDouble("fiberG"),
    category = getString("category"),
    defaultQuantity = getDouble("defaultQuantity"),
    defaultUnit = getString("defaultUnit"),
    unitConversions = (get("unitConversions") as? Map<*, *>).orEmpty()
        .mapNotNull { (key, value) ->
            val unit = key as? String ?: return@mapNotNull null
            val factor = (value as? Number)?.toDouble()?.takeIf { it > 0.0 } ?: return@mapNotNull null
            unit to factor
        }
        .toMap(),
    barcode = getString("barcode"),
    useCount = (getLong("useCount") ?: 0L).toInt(),
    lastUsedAtMillis = getTimestamp("lastUsedAt")?.toDate()?.time ?: 0L,
    pinnedBy = (get("pinnedBy") as? List<*>).orEmpty().filterIsInstance<String>(),
    createdAtMillis = getTimestamp("createdAt")?.toDate()?.time ?: 0L,
)

private fun SavedMeal.toMap(): Map<String, Any?> = buildMap {
    put("ownerId", ownerId)
    put("name", name)
    put("calories", calories)
    put("proteinG", proteinG)
    carbsG?.let { put("carbsG", it) }
    fatG?.let { put("fatG", it) }
    fiberG?.let { put("fiberG", it) }
    category?.let { put("category", it) }
    put("defaultQuantity", defaultQuantity)
    put("defaultUnit", defaultUnit)
    put("barcode", barcode)
}

private fun DocumentSnapshot.toSavedItem() = SavedItem(
    id = id,
    ownerId = getString("ownerId").orEmpty(),
    name = getString("name").orEmpty(),
    calories = (getLong("calories") ?: 0L).toInt(),
    proteinG = getDouble("proteinG") ?: 0.0,
    carbsG = getDouble("carbsG"),
    fatG = getDouble("fatG"),
    fiberG = getDouble("fiberG"),
    category = getString("category"),
    defaultQuantity = getDouble("defaultQuantity"),
    defaultUnit = getString("defaultUnit"),
    unitConversions = (get("unitConversions") as? Map<*, *>).orEmpty()
        .mapNotNull { (key, value) ->
            val unit = key as? String ?: return@mapNotNull null
            val factor = (value as? Number)?.toDouble()?.takeIf { it > 0.0 } ?: return@mapNotNull null
            unit to factor
        }
        .toMap(),
    useCount = (getLong("useCount") ?: 0L).toInt(),
    lastUsedAtMillis = getTimestamp("lastUsedAt")?.toDate()?.time ?: 0L,
    pinnedBy = (get("pinnedBy") as? List<*>).orEmpty().filterIsInstance<String>(),
    createdAtMillis = getTimestamp("createdAt")?.toDate()?.time ?: 0L,
)

private fun SavedItem.toMap(): Map<String, Any?> = buildMap {
    put("ownerId", ownerId)
    put("name", name)
    put("calories", calories)
    put("proteinG", proteinG)
    carbsG?.let { put("carbsG", it) }
    fatG?.let { put("fatG", it) }
    fiberG?.let { put("fiberG", it) }
    category?.let { put("category", it) }
    put("defaultQuantity", defaultQuantity)
    put("defaultUnit", defaultUnit)
}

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
                carbsG = (it["carbs_g"] as? Number)?.toDouble(),
                fatG = (it["fat_g"] as? Number)?.toDouble(),
                fiberG = (it["fiber_g"] as? Number)?.toDouble(),
                confidence = (it["confidence"] as? Number)?.toDouble() ?: 1.0,
            )
        }
    },
    totalCalories = (this["total_calories"] as? Number)?.toInt() ?: 0,
    totalProteinG = (this["total_protein_g"] as? Number)?.toDouble() ?: 0.0,
    totalCarbsG = (this["total_carbs_g"] as? Number)?.toDouble() ?: 0.0,
    totalFatG = (this["total_fat_g"] as? Number)?.toDouble() ?: 0.0,
    totalFiberG = (this["total_fiber_g"] as? Number)?.toDouble() ?: 0.0,
    notes = this["notes"] as? String ?: "",
    lowConfidence = this["low_confidence"] as? Boolean ?: false,
)
