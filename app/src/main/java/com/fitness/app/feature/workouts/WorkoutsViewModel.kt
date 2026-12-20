package com.fitness.app.feature.workouts

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.fitness.core.AppContainer
import com.fitness.core.model.*
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import com.fitness.core.repository.youtubeVideoId

data class WorkoutUiState(
    val history: List<StrengthWorkout> = emptyList(),
    val active: List<StrengthWorkout> = emptyList(),
    val exercises: List<StrengthExercise> = emptyList(),
    val plans: List<WorkoutPlan> = emptyList(),
    val rotationHistory: Map<String, List<StrengthWorkout>> = emptyMap(),
    val rotationLoaded: Set<String> = emptySet(),
    val rotationErrors: Set<String> = emptySet(),
    val rotationCached: Set<String> = emptySet(),
    val videoDetails: com.fitness.core.repository.VideoWorkoutDetails? = null,
    val videoLoading: Boolean = false,
    val videoError: String? = null,
    val selected: StrengthWorkout? = null,
    val selectedPlan: WorkoutPlan? = null,
    val progressExercise: StrengthExercise? = null,
    val progress: List<StrengthWorkout> = emptyList(),
    val analyticsOpen: Boolean = false,
    val analyticsWeeks: Int = 26,
    val analyticsWorkouts: List<StrengthWorkout> = emptyList(),
    val bodyMeasurements: List<BodyMeasurement> = emptyList(),
    val analyticsLoaded: Boolean = false,
    val measurementsLoaded: Boolean = false,
    val analyticsTruncated: Boolean = false,
    val analyticsCache: Boolean = false,
    val analyticsError: String? = null,
    val recentByExercise: Map<String, List<StrengthWorkout>> = emptyMap(),
    val recentCached: Set<String> = emptySet(),
    val pending: Boolean = false,
    val fromCache: Boolean = false,
    val loaded: Boolean = false,
    val activeLoaded: Boolean = false,
    val previous: Map<String, List<StrengthSet>> = emptyMap(),
    val recapHistory: Map<String, List<StrengthWorkout>> = emptyMap(),
    val recapErrors: Set<String> = emptySet(),
    val recapCached: Set<String> = emptySet(),
    val canLoadMore: Boolean = false,
    val canLoadMoreProgress: Boolean = false,
    val message: String? = null,
)

class WorkoutsViewModel(private val container: AppContainer) : ViewModel() {
    private val uid = container.currentUserId.orEmpty()
    private val repository = container.workouts
    private val mutable = MutableStateFlow(WorkoutUiState())
    val state = mutable.asStateFlow()
    private var historyJob: Job? = null
    private var progressJob: Job? = null
    private var videoJob: Job? = null
    private val rotationJobs = mutableMapOf<String, Job>()
    private val catalogJobs = mutableListOf<Job>()
    private val readinessJobs = mutableMapOf<String, Job>()
    private var analyticsJob: Job? = null
    private var measurementsJob: Job? = null
    private var historyLimit = 30L
    private var progressLimit = 30L
    private var lastSetTap = 0L
    private val previousJobs = mutableMapOf<String, Job>()

    init {
        if (uid.isNotBlank()) {
            loadHistory()
            loadCatalog()
        }
    }

    private fun loadCatalog() {
            catalogJobs.forEach { it.cancel() }
            catalogJobs.clear()
            catalogJobs += viewModelScope.launch {
                repository.active(uid).catch { error("לא ניתן לטעון אימון פעיל: ${it.localizedMessage}") }
                    .collect { page -> mutable.update { it.copy(active = page.items.sortedByDescending { w -> w.startedAt }, activeLoaded = true) } }
            }
            catalogJobs += viewModelScope.launch {
                repository.exercises(uid).catch { error("לא ניתן לטעון תרגילים: ${it.localizedMessage}") }
                    .collect { page ->
                        mutable.update { it.copy(exercises = page.items) }
                        watchReadiness(page.items)
                    }
            }
            catalogJobs += viewModelScope.launch {
                repository.plans(uid).catch { error("לא ניתן לטעון תוכניות: ${it.localizedMessage}") }
                    .collect { page ->
                        mutable.update { it.copy(plans = page.items) }
                        watchRotation(page.items)
                    }
            }
    }

    private fun loadHistory() {
        historyJob?.cancel()
        historyJob = viewModelScope.launch {
            repository.workouts(uid, historyLimit).catch { error("לא ניתן לטעון אימונים: ${it.localizedMessage}") }
                .collect { page -> mutable.update { it.copy(history = page.items, loaded = true,
                    canLoadMore = page.items.size.toLong() >= historyLimit,
                    pending = page.pending, fromCache = page.fromCache) } }
        }
    }
    fun moreHistory() { historyLimit += 30; loadHistory() }
    fun retry() {
        if (uid.isBlank()) return
        rotationJobs.values.forEach { it.cancel() }; rotationJobs.clear()
        mutable.update { it.copy(rotationLoaded = emptySet(), rotationErrors = emptySet()) }
        loadHistory(); loadCatalog()
        readinessJobs.values.forEach { it.cancel() }; readinessJobs.clear()
        if (state.value.analyticsOpen) loadAnalytics()
        state.value.selected?.let { clearPrevious(); watchPrevious(it) }
    }
    private fun watchReadiness(exercises: List<StrengthExercise>) {
        exercises.forEach { exercise ->
            if (exercise.id !in readinessJobs) readinessJobs[exercise.id] = viewModelScope.launch {
                repository.previous(uid, exercise.id, Long.MAX_VALUE, 3)
                    .catch { cause ->
                        mutable.update { it.copy(recentByExercise = it.recentByExercise - exercise.id) }
                        error("לא ניתן לבדוק את כלל העלאת המשקל: ${cause.localizedMessage}")
                    }
                    .collect { page -> mutable.update { current -> current.copy(
                        recentByExercise = current.recentByExercise + (exercise.id to page.items),
                        recentCached = if (page.fromCache) current.recentCached + exercise.id else current.recentCached - exercise.id)
                    } }
            }
        }
    }
    fun exerciseName(id: String, fallback: String): String = state.value.exercises.find { it.id == id }?.name ?: fallback
    fun renameExercise(id: String, name: String): Boolean {
        val trimmed = name.trim()
        if (trimmed.isEmpty() || trimmed.length > 100) { error("שם התרגיל צריך להכיל 1–100 תווים"); return false }
        if (state.value.exercises.any { it.id != id && it.name.equals(trimmed, ignoreCase = true) }) {
            error("כבר קיים תרגיל בשם הזה. שינוי שם אינו ממזג תרגילים."); return false
        }
        val old = state.value.exercises.find { it.id == id } ?: return false
        mutable.update { it.copy(exercises = it.exercises.map { e -> if (e.id == id) e.copy(name = trimmed) else e }) }
        repository.renameExercise(uid, id, trimmed) { failure ->
            mutable.update { it.copy(exercises = it.exercises.map { e -> if (e.id == id && e.name == trimmed) old else e }) }
            writeError(failure)
        }
        return true
    }
    fun progressionRule(id: String, rule: String) {
        val exercise = state.value.exercises.find { it.id == id } ?: return
        val updated = exercise.copy(progressionRule = rule)
        mutable.update { it.copy(exercises = it.exercises.map { e -> if (e.id == id) updated else e }) }
        repository.saveExercise(uid, updated, writeError)
    }
    fun openAnalytics() { mutable.update { it.copy(analyticsOpen = true) }; loadAnalytics() }
    fun closeAnalytics() { mutable.update { it.copy(analyticsOpen = false) }; analyticsJob?.cancel(); measurementsJob?.cancel() }
    fun analyticsRange(weeks: Int) { mutable.update { it.copy(analyticsWeeks = weeks) }; loadAnalytics() }
    private fun loadAnalytics() {
        analyticsJob?.cancel(); measurementsJob?.cancel()
        mutable.update { it.copy(analyticsLoaded = false, measurementsLoaded = false, analyticsError = null, analyticsWorkouts = emptyList(), bodyMeasurements = emptyList()) }
        val from = com.fitness.core.repository.TrainingAnalytics.week(LocalDate.now()).minusWeeks(state.value.analyticsWeeks.toLong() - 1)
        analyticsJob = viewModelScope.launch {
            repository.analytics(uid, from.atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli())
                .catch { cause -> mutable.update { it.copy(analyticsError = "טעינת האימונים נכשלה: ${cause.localizedMessage}") } }
                .collect { page -> mutable.update { it.copy(analyticsWorkouts = page.items, analyticsLoaded = true,
                    analyticsTruncated = page.items.size >= 2000, analyticsCache = page.fromCache) } }
        }
        measurementsJob = viewModelScope.launch {
            container.measurements.observeAll(uid)
                .catch { cause -> mutable.update { it.copy(analyticsError = "טעינת מדידות הגוף נכשלה: ${cause.localizedMessage}") } }
                .collect { measurements -> mutable.update { it.copy(bodyMeasurements = measurements, measurementsLoaded = true) } }
        }
    }
    private fun watchRotation(plans: List<WorkoutPlan>) {
        val ids = plans.filter { it.cycleSlot in listOf("A", "B") }.map { it.id }.toSet()
        (rotationJobs.keys - ids).forEach { rotationJobs.remove(it)?.cancel() }
        ids.forEach { id -> if (id !in rotationJobs) rotationJobs[id] = viewModelScope.launch {
            repository.lastForPlan(uid, id).catch {
                mutable.update { s -> s.copy(rotationErrors = s.rotationErrors + id, rotationLoaded = s.rotationLoaded - id) }
            }.collect { page -> mutable.update { s -> s.copy(rotationHistory = s.rotationHistory + (id to page.items),
                rotationLoaded = s.rotationLoaded + id, rotationErrors = s.rotationErrors - id,
                rotationCached = if (page.fromCache) s.rotationCached + id else s.rotationCached - id) } }
        } }
    }
    fun assignCycle(planId: String, slot: String?) {
        if (slot != null && slot !in listOf("A", "B")) return
        repository.assignCycle(uid, state.value.plans, planId, slot, writeError)
    }
    fun clearVideo() {
        videoJob?.cancel()
        mutable.update { it.copy(videoDetails = null, videoLoading = false, videoError = null) }
    }
    fun lookupVideo(url: String) {
        clearVideo()
        if (url.isBlank()) return
        mutable.update { it.copy(videoLoading = true) }
        videoJob = viewModelScope.launch {
            try {
                val details = repository.youtubeDetails(url)
                mutable.update { it.copy(videoDetails = details, videoLoading = false) }
            } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
            catch (failure: Exception) {
                mutable.update { it.copy(videoLoading = false, videoError = "לא ניתן לקבל את פרטי הסרטון. אפשר לנסות שוב או להזין שם וזמן ידנית.") }
            }
        }
    }
    fun saveActivity(type: String, name: String, minutes: String, distance: String, url: String, date: String, initial: StrengthWorkout?): Boolean {
        val duration = minutes.replace(',', '.').toDoubleOrNull()
        val km = distance.takeIf { it.isNotBlank() }?.replace(',', '.')?.toDoubleOrNull()
        val day = runCatching { LocalDate.parse(date) }.getOrNull()
        if (type !in listOf("youtube", "walking") || name.isBlank() || name.length > 200 ||
            duration == null || !duration.isFinite() || duration <= 0 || duration > 1440 || day == null ||
            (distance.isNotBlank() && (km == null || !km.isFinite() || km <= 0 || km > 1000))) {
            error("יש להזין שם, תאריך תקין וזמן בין 0 ל־1440 דקות. מרחק הוא אופציונלי וחיובי."); return false
        }
        val videoId = if (type == "youtube") com.fitness.core.repository.youtubeVideoId(url) else null
        if (type == "youtube" && videoId == null) { error("יש להזין קישור תקין לסרטון YouTube"); return false }
        val zone = java.time.ZoneId.systemDefault()
        val start = if (initial != null && initial.date == date) initial.startedAt else day.atTime(java.time.LocalTime.now())
            .atZone(zone).toInstant().toEpochMilli()
        val workout = (initial ?: StrengthWorkout()).copy(name = name.trim(), date = date, startedAt = start,
            finishedAt = initial?.finishedAt ?: System.currentTimeMillis(), activityType = type, durationMinutes = duration,
            distanceKm = if (type == "walking") km else null,
            videoUrl = videoId?.let { "https://www.youtube.com/watch?v=$it" },
            videoDurationSeconds = if (type == "youtube") state.value.videoDetails?.takeIf { youtubeVideoId(it.url) == videoId }?.durationSeconds
                ?: initial?.videoDurationSeconds?.takeIf { youtubeVideoId(initial.videoUrl.orEmpty()) == videoId } else null,
            restUntil = null)
        save(workout); return true
    }
    fun dismissMessage() { mutable.update { it.copy(message = null) } }
    private fun error(message: String) { mutable.update { it.copy(message = message) } }
    private val writeError: (Exception) -> Unit = { error("השמירה לא סונכרנה: ${it.localizedMessage}. נסה לשמור שוב.") }

    private fun save(workout: StrengthWorkout) {
        mutable.update { it.copy(selected = workout,
            active = it.active.filterNot { w -> w.id == workout.id } + if (workout.finishedAt == null) listOf(workout) else emptyList()) }
        repository.saveWorkout(uid, workout, writeError)
        watchPrevious(workout)
    }
    fun retrySave() { state.value.selected?.let(::save) }
    fun open(workout: StrengthWorkout) {
        clearPrevious()
        mutable.update { it.copy(selected = workout, selectedPlan = null, progressExercise = null) }
        watchPrevious(workout)
    }
    private fun clearPrevious() { previousJobs.values.forEach { it.cancel() }; previousJobs.clear(); mutable.update { it.copy(previous = emptyMap(), recapHistory = emptyMap(), recapErrors = emptySet(), recapCached = emptySet()) } }
    private fun watchPrevious(workout: StrengthWorkout) {
        workout.exercises.map { it.exerciseId }.distinct().forEach { id ->
            if (id !in previousJobs) previousJobs[id] = viewModelScope.launch {
                repository.previous(uid, id, workout.startedAt, 3)
                    .catch {
                        mutable.update { s -> if (s.selected?.id == workout.id && s.selected.startedAt == workout.startedAt)
                            s.copy(recapErrors = s.recapErrors + id) else s }
                        error("הביצוע הקודם לא נטען: ${it.localizedMessage}")
                    }
                    .collect { page -> mutable.update { s ->
                        if (s.selected?.id != workout.id || s.selected.startedAt != workout.startedAt) s else s.copy(
                            recapHistory = s.recapHistory + (id to page.items),
                            recapErrors = s.recapErrors - id,
                            recapCached = if (page.fromCache) s.recapCached + id else s.recapCached - id,
                            previous = s.previous + (id to page.items.take(1)
                                .flatMap { it.exercises }.filter { it.exerciseId == id }.flatMap { it.sets }))
                    } }
            }
        }
    }
    fun close() { mutable.update { it.copy(selected = null, selectedPlan = null, progressExercise = null) }; progressJob?.cancel(); clearPrevious() }
    fun start(plan: WorkoutPlan? = null, previous: StrengthWorkout? = null) {
        if (!state.value.loaded || !state.value.activeLoaded) { error("ממתין לטעינת האימונים"); return }
        state.value.active.firstOrNull()?.let { open(it); error("יש אימון פתוח — אפשר להמשיך או לסיים אותו"); return }
        clearPrevious()
        save(StrengthWorkout(name = plan?.name ?: previous?.name ?: "אימון חופשי",
            planId = plan?.id ?: previous?.planId,
            exercises = (plan?.exercises ?: previous?.exercises).orEmpty().asPrescription()))
    }
    fun updateDate(value: String) {
        if (runCatching { LocalDate.parse(value) }.isFailure) { error("יש להזין תאריך תקין: YYYY-MM-DD"); return }
        state.value.selected?.let {
            val zone = java.time.ZoneId.of(it.zoneId)
            val time = java.time.Instant.ofEpochMilli(it.startedAt).atZone(zone).toLocalTime()
            clearPrevious()
            save(it.copy(date = value, startedAt = LocalDate.parse(value).atTime(time).atZone(zone).toInstant().toEpochMilli()))
        }
    }
    fun renameWorkout(name: String) { state.value.selected?.let { save(it.copy(name = name.trim().ifBlank { "אימון" })) } }
    fun finish() {
        val workout = state.value.selected ?: return
        if (workout.setCount == 0) { error("יש לשמור לפחות סט אחד לפני סיום האימון"); return }
        save(workout.copy(finishedAt = System.currentTimeMillis(), restUntil = null))
    }
    fun deleteWorkout() {
        val workout = state.value.selected ?: return
        repository.deleteWorkout(uid, workout.id, writeError)
        close()
    }

    fun editPlan(plan: WorkoutPlan) { mutable.update { it.copy(selectedPlan = plan, selected = null) } }
    fun createPlan(name: String) {
        if (name.isBlank()) return
        val plan = WorkoutPlan(name = name.trim())
        repository.savePlan(uid, plan, writeError)
        editPlan(plan)
    }
    fun renamePlan(name: String) {
        val plan = state.value.selectedPlan ?: return
        if (name.isBlank()) return
        savePlan(plan.copy(name = name.trim()))
    }
    private fun savePlan(plan: WorkoutPlan) {
        mutable.update { it.copy(selectedPlan = plan) }
        repository.savePlan(uid, plan, writeError)
    }
    fun deletePlan() {
        state.value.selectedPlan?.let { repository.deletePlan(uid, it.id, writeError) }
        close()
    }
    fun saveAsPlan(name: String, updateOriginal: Boolean) {
        val workout = state.value.selected ?: return
        if (name.isBlank()) return
        val plan = WorkoutPlan(id = if (updateOriginal) workout.planId ?: workoutId() else workoutId(),
            name = name.trim(), exercises = workout.exercises.asPrescription(),
            cycleSlot = if (updateOriginal) state.value.plans.find { it.id == workout.planId }?.cycleSlot else null)
        repository.savePlan(uid, plan, writeError)
        save(workout.copy(planId = plan.id))
        error("התוכנית נשמרה")
    }

    fun createExercise(name: String, kind: String, rest: Int) {
        if (name.isBlank()) return
        val existing = state.value.exercises.firstOrNull { it.name.trim().equals(name.trim(), ignoreCase = true) }
        if (existing != null) { addExercise(existing); return }
        val exercise = StrengthExercise(name = name.trim(), kind = kind, restSeconds = rest)
        repository.saveExercise(uid, exercise, writeError)
        addExercise(exercise)
    }
    fun addExercise(exercise: StrengthExercise) {
        val previous = previousSets(exercise.id).lastOrNull()
        val item = WorkoutExercise(exerciseId = exercise.id, name = exercise.name, restSeconds = exercise.restSeconds,
            suggestedWeightKg = if (previous != null) previous.weightKg else exercise.lastWeightKg,
            suggestedReps = previous?.reps)
        changeExercises { it + item }
    }
    private fun changeExercises(transform: (List<WorkoutExercise>) -> List<WorkoutExercise>) {
        state.value.selectedPlan?.let { savePlan(it.copy(exercises = transform(it.exercises))); return }
        state.value.selected?.let { save(it.copy(exercises = transform(it.exercises))) }
    }
    fun removeExercise(id: String) = changeExercises { list -> list.filterNot { it.id == id } }
    fun moveExercise(id: String, direction: Int) = changeExercises { list ->
        val index = list.indexOfFirst { it.id == id }
        val target = index + direction
        if (index < 0 || target !in list.indices) list else list.toMutableList().apply { add(target, removeAt(index)) }
    }
    fun restSeconds(id: String, seconds: Int) {
        if (seconds !in 0..1800) { error("זמן המנוחה צריך להיות בין 0 ל־1800 שניות"); return }
        val item = (state.value.selectedPlan?.exercises ?: state.value.selected?.exercises).orEmpty().find { it.id == id } ?: return
        changeExercises { list -> list.map { if (it.id == id) it.copy(restSeconds = seconds) else it } }
        state.value.exercises.find { it.id == item.exerciseId }?.let {
            repository.saveExercise(uid, it.copy(restSeconds = seconds), writeError)
        }
    }
    fun prescription(id: String, weight: String, reps: String): Boolean {
        val parsed = parseSet(weight, reps) ?: return false
        changeExercises { list -> list.map { if (it.id == id) it.copy(suggestedWeightKg = parsed.first, suggestedReps = parsed.second) else it } }
        return true
    }
    fun targetSets(id: String, count: Int) {
        if (count !in 1..100) { error("מספר הסטים המתוכנן צריך להיות בין 1 ל־100"); return }
        changeExercises { list -> list.map { if (it.id == id) it.copy(targetSets = count) else it } }
    }
    private fun parseSet(weight: String, reps: String): Pair<Double?, Int>? {
        val kg = if (weight.isBlank()) null else weight.trim().replace(',', '.').toDoubleOrNull()
        val count = reps.trim().toIntOrNull()
        if ((weight.isNotBlank() && kg == null) || count == null || !validStrengthSet(kg, count)) {
            error("יש להזין חזרות שלמות וחיוביות. המשקל יכול להיות ריק או מספר חיובי."); return null
        }
        return kg to count
    }
    fun saveSet(exerciseId: String, setId: String?, weight: String, reps: String): Boolean {
        val workout = state.value.selected ?: return false
        val parsed = parseSet(weight, reps) ?: return false
        val now = android.os.SystemClock.elapsedRealtime()
        if (setId == null && now - lastSetTap < 700) return false
        lastSetTap = now
        val item = workout.exercises.find { it.id == exerciseId } ?: return false
        val old = item.sets.find { it.id == setId }
        val set = StrengthSet(id = old?.id ?: workoutId(), weightKg = parsed.first, reps = parsed.second,
            performedAt = old?.performedAt ?: System.currentTimeMillis())
        val sets = if (old == null) item.sets + set else item.sets.map { if (it.id == old.id) set else it }
        val feedback = if (old == null && workout.finishedAt == null && item.sets.none {
                it.weightKg == set.weightKg && it.reps >= set.reps
            }) strengthFeedback(set, previousSets(item.exerciseId)) else null
        save(workout.copy(restUntil = if (old == null && workout.finishedAt == null && item.restSeconds > 0)
            System.currentTimeMillis() + item.restSeconds * 1000L else workout.restUntil,
            exercises = workout.exercises.map { if (it.id == item.id) it.copy(sets = sets) else it }))
        state.value.exercises.find { it.id == item.exerciseId }?.let {
            repository.saveExercise(uid, it.copy(lastWeightKg = set.weightKg), writeError)
        }
        if (feedback != null) error(feedback)
        return true
    }
    fun deleteSet(exerciseId: String, setId: String) = changeExercises { list ->
        list.map { if (it.id == exerciseId) it.copy(sets = it.sets.filterNot { s -> s.id == setId }) else it }
    }
    fun timer(seconds: Int?) {
        val workout = state.value.selected ?: return
        save(workout.copy(restUntil = seconds?.let { maxOf(workout.restUntil ?: 0, System.currentTimeMillis()) + it * 1000L }))
    }
    fun startRest(seconds: Int) {
        val workout = state.value.selected ?: return
        if (workout.finishedAt != null || seconds <= 0) return
        save(workout.copy(restUntil = System.currentTimeMillis() + seconds * 1000L))
    }
    fun previousSets(exerciseId: String): List<StrengthSet> {
        state.value.previous[exerciseId]?.let { return it }
        val selected = state.value.selected
        return (state.value.history + state.value.progress).distinctBy { it.id }
            .filter { it.id != selected?.id && it.finishedAt != null && (selected == null || it.startedAt < selected.startedAt) }
            .sortedByDescending { it.startedAt }
            .firstOrNull { w -> w.exercises.any { it.exerciseId == exerciseId && it.sets.isNotEmpty() } }
            ?.exercises?.filter { it.exerciseId == exerciseId }?.flatMap { it.sets }.orEmpty()
    }
    fun progress(exercise: StrengthExercise) {
        mutable.update { it.copy(progressExercise = exercise, progress = emptyList()) }
        progressLimit = 30
        loadProgress()
    }
    private fun loadProgress() {
        val exercise = state.value.progressExercise ?: return
        progressJob?.cancel()
        progressJob = viewModelScope.launch {
            repository.exerciseHistory(uid, exercise.id, progressLimit).catch { error("לא ניתן לטעון התקדמות: ${it.localizedMessage}") }
                .collect { page -> mutable.update { it.copy(progress = page.items,
                    canLoadMoreProgress = page.items.size.toLong() >= progressLimit) } }
        }
    }
    fun moreProgress() { progressLimit += 30; loadProgress() }
    fun closeProgress() { mutable.update { it.copy(progressExercise = null) }; progressJob?.cancel() }

    companion object {
        fun factory(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
            initializer { WorkoutsViewModel(container) }
        }
    }
}
