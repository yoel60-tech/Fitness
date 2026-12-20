package com.fitness.core.repository

import com.fitness.core.model.*
import com.fitness.core.remote.FirebaseProvider
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.Query
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.*
import kotlinx.coroutines.tasks.await

data class WorkoutPage<T>(val items: List<T>, val pending: Boolean, val fromCache: Boolean)

/** Native Firestore maps keep every set independently inspectable and exportable. */
class WorkoutRepository {
    suspend fun youtubeDetails(url: String): VideoWorkoutDetails {
        val id = youtubeVideoId(url) ?: throw IllegalArgumentException("Invalid YouTube link")
        val result = FirebaseProvider.functions.getHttpsCallable("youtubeWorkoutMetadata")
            .call(mapOf("url" to "https://www.youtube.com/watch?v=$id")).await().getData() as? Map<*, *>
            ?: throw IllegalStateException("Invalid video response")
        return VideoWorkoutDetails(result["title"] as? String ?: throw IllegalStateException("Missing title"),
            result["url"] as? String ?: url, (result["durationSeconds"] as? Number)?.toInt())
    }
    private val db get() = FirebaseProvider.firestore
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private fun collection(uid: String, name: String) = db.collection("users").document(uid).collection(name)

    private inline fun <reified T> observe(query: Query): Flow<WorkoutPage<T>> = callbackFlow {
        val listener = query.addSnapshotListener(MetadataChanges.INCLUDE) { snapshot, error ->
            if (error != null) { close(error); return@addSnapshotListener }
            if (snapshot != null) {
                runCatching {
                    snapshot.documents.map { json.decodeFromJsonElement<T>(toJson(it.data.orEmpty())) }
                }.onSuccess { trySend(WorkoutPage(it, snapshot.metadata.hasPendingWrites(), snapshot.metadata.isFromCache)) }
                    .onFailure { close(it) }
            }
        }
        awaitClose { listener.remove() }
    }

    fun workouts(uid: String, limit: Long) = observe<StrengthWorkout>(
        collection(uid, "workouts").orderBy("startedAt", Query.Direction.DESCENDING).limit(limit))
    fun active(uid: String) = observe<StrengthWorkout>(collection(uid, "workouts").whereEqualTo("finishedAt", null))
    fun exercises(uid: String) = observe<StrengthExercise>(collection(uid, "strengthExercises").orderBy("name"))
    fun plans(uid: String) = observe<WorkoutPlan>(collection(uid, "workoutPlans").orderBy("name"))
    fun lastForPlan(uid: String, planId: String) = observe<StrengthWorkout>(collection(uid, "workouts")
        .whereEqualTo("planId", planId).whereEqualTo("completed", true)
        .orderBy("startedAt", Query.Direction.DESCENDING).limit(1))
    fun assignCycle(uid: String, plans: List<WorkoutPlan>, planId: String, slot: String?, onError: (Exception) -> Unit) {
        val batch = db.batch()
        plans.filter { it.id == planId || (slot != null && it.cycleSlot == slot) }.forEach {
            batch.update(collection(uid, "workoutPlans").document(it.id), "cycleSlot", if (it.id == planId) slot else null)
        }
        batch.commit().addOnFailureListener(onError)
    }
    fun exerciseHistory(uid: String, exerciseId: String, limit: Long) = observe<StrengthWorkout>(
        collection(uid, "workouts").whereArrayContains("exerciseIds", exerciseId)
            .orderBy("startedAt", Query.Direction.DESCENDING).limit(limit))
    fun previous(uid: String, exerciseId: String, before: Long, limit: Long = 1) = observe<StrengthWorkout>(
        collection(uid, "workouts").whereArrayContains("exerciseIds", exerciseId)
            .whereEqualTo("completed", true).whereLessThan("startedAt", before)
            .orderBy("startedAt", Query.Direction.DESCENDING).limit(limit))
    fun analytics(uid: String, fromMillis: Long) = observe<StrengthWorkout>(
        collection(uid, "workouts").whereGreaterThanOrEqualTo("startedAt", fromMillis)
            .orderBy("startedAt", Query.Direction.DESCENDING).limit(2000))
    fun renameExercise(uid: String, id: String, name: String, onError: (Exception) -> Unit) {
        collection(uid, "strengthExercises").document(id).update("name", name).addOnFailureListener(onError)
    }

    private inline fun <reified T> save(uid: String, collection: String, id: String, value: T,
        extra: Map<String, Any?> = emptyMap(), noinline onError: (Exception) -> Unit) {
        @Suppress("UNCHECKED_CAST")
        val fields = toFirestore(json.parseToJsonElement(json.encodeToString(value))) as Map<String, Any?>
        // Never await server acknowledgement: the SDK queues writes on disk while offline.
        this.collection(uid, collection).document(id).set(fields + extra).addOnFailureListener(onError)
    }

    fun saveWorkout(uid: String, workout: StrengthWorkout, onError: (Exception) -> Unit) =
        save(uid, "workouts", workout.id, workout,
            mapOf("exerciseIds" to workout.exercises.filter { it.sets.isNotEmpty() }.map { it.exerciseId }.distinct(),
                "completed" to (workout.finishedAt != null)), onError)
    fun saveExercise(uid: String, exercise: StrengthExercise, onError: (Exception) -> Unit) =
        save(uid, "strengthExercises", exercise.id, exercise, onError = onError)
    fun savePlan(uid: String, plan: WorkoutPlan, onError: (Exception) -> Unit) =
        save(uid, "workoutPlans", plan.id, plan, onError = onError)
    fun deleteWorkout(uid: String, id: String, onError: (Exception) -> Unit) {
        collection(uid, "workouts").document(id).delete().addOnFailureListener(onError)
    }
    fun deletePlan(uid: String, id: String, onError: (Exception) -> Unit) {
        collection(uid, "workoutPlans").document(id).delete().addOnFailureListener(onError)
    }

    private fun toFirestore(element: JsonElement): Any? = when (element) {
        JsonNull -> null
        is JsonObject -> element.mapValues { toFirestore(it.value) }
        is JsonArray -> element.map(::toFirestore)
        is JsonPrimitive -> if (element.isString) element.content
            else element.booleanOrNull ?: element.longOrNull ?: element.double
    }
    private fun toJson(value: Any?): JsonElement = when (value) {
        null -> JsonNull
        is Map<*, *> -> JsonObject(value.entries.associate { it.key.toString() to toJson(it.value) })
        is List<*> -> JsonArray(value.map(::toJson))
        is Number -> JsonPrimitive(value)
        is Boolean -> JsonPrimitive(value)
        else -> JsonPrimitive(value.toString())
    }
}
