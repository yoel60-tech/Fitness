package com.fitness.app

import android.util.Log
import com.fitness.core.AppContainer
import com.fitness.core.model.MealEntry
import com.fitness.core.model.MealItem
import com.fitness.core.repository.SavedItemExtractor
import com.fitness.core.repository.SavedUse
import com.fitness.core.repository.SavedMealMatcher
import com.fitness.core.repository.copiesFor
import com.fitness.core.repository.toMealItem
import com.fitness.core.sync.WearSync
import com.fitness.core.sync.WearSync.STATUS_FAILED
import com.fitness.core.sync.WearSync.STATUS_LOGGED
import com.fitness.core.sync.WearSync.STATUS_NEEDS_INPUT
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.WearableListenerService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.time.LocalDate

/**
 * Handles dictation forwarded from the watch. The watch can't run the Claude
 * call itself, so the phone does the work and logs the meal.
 *
 * A meal the family has already saved is recognised here and logged from its
 * own measured numbers — no network, no cost, and no estimate that disagrees
 * with the same meal added by tapping it in the list.
 */
class QuickAddListenerService : WearableListenerService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onMessageReceived(messageEvent: MessageEvent) {
        val payload = String(messageEvent.data).trim()
        if (payload.isEmpty() && messageEvent.path != WearSync.PATH_REFRESH) return

        val container = AppContainer.get()
        val userId = container.currentUserId ?: return

        when (messageEvent.path) {
            PATH_QUICK_ADD -> scope.launch {
                runCatching { logDictation(container, userId, payload) }
                    .onFailure {
                        Log.w(TAG, "could not log dictation from the watch", it)
                        answer(STATUS_FAILED, "לא נשמר")
                    }
            }

            WearSync.PATH_REFRESH -> scope.launch {
                runCatching { WatchFeed.publishAll(this@QuickAddListenerService, container, userId) }
                    .onFailure { Log.w(TAG, "could not refresh the watch", it) }
            }

            WearSync.PATH_COPY_YESTERDAY -> scope.launch {
                runCatching { copyYesterday(container, userId, payload) }
                    .onFailure {
                        Log.w(TAG, "could not copy yesterday", it)
                        answer(STATUS_FAILED, "לא נשמר")
                    }
            }

            WearSync.PATH_LOG_SAVED -> scope.launch {
                runCatching { logSavedMeal(container, userId, payload) }
                    .onFailure { Log.w(TAG, "could not log the saved meal picked on the watch", it) }
            }
        }
    }

    /**
     * The watch sends only an id; the numbers stay authoritative on the phone.
     *
     * The payload carries which collection it came from — "m:" or "i:" — because
     * a bare id stopped being unique once saved items reached the watch too.
     */
    private suspend fun logSavedMeal(container: AppContainer, userId: String, payload: String) {
        val familyId = container.profiles.get(userId)?.familyId ?: return
        val isMeal = !payload.startsWith("i:")
        val id = payload.substringAfter(":", payload)

        val entry = if (isMeal) container.savedMeals.get(familyId, id)?.let {
            Triple(it.name, listOf(it.toMealItem()), SavedUse(it.id, true, it.name))
        } else container.savedItems.get(familyId, id)?.let {
            Triple(it.name, listOf(it.toMealItem()), SavedUse(it.id, false, it.name))
        }

        if (entry == null) {
            answer(STATUS_FAILED, "לא נמצא")
            return
        }

        val (name, items, use) = entry
        container.meals.saveEntry(
            uid = userId,
            eatenAtMillis = System.currentTimeMillis(),
            rawText = name,
            items = items,
            source = MealEntry.SOURCE_SAVED,
        )
        container.savedUsage.record(familyId, items, listOf(use))
        answer(STATUS_LOGGED, "$name · ${items.sumOf { it.calories }}")
        Log.d(TAG, "logged \"$name\" picked on the watch")
    }

    /** "Like yesterday": [payload] is one entry's id, or the whole day. */
    private suspend fun copyYesterday(container: AppContainer, userId: String, payload: String) {
        val today = LocalDate.now()
        val entries = withTimeoutOrNull(SAVED_MEALS_TIMEOUT_MS) {
            container.meals.observeDay(userId, today.minusDays(1)).first()
        }.orEmpty()
        val copies = copiesFor(
            yesterday = entries,
            today = today,
            now = System.currentTimeMillis(),
            onlyId = payload.takeIf { it != WearSync.COPY_ALL },
        )
        if (copies.isEmpty()) {
            answer(STATUS_FAILED, "אין מה להעתיק")
            return
        }
        copies.forEach {
            container.meals.saveEntry(
                uid = userId,
                eatenAtMillis = it.eatenAtMillis,
                rawText = it.rawText,
                items = it.items,
                source = it.source,
                entryId = it.id,
            )
        }
        val calories = copies.sumOf { it.totalCalories }
        answer(STATUS_LOGGED, if (copies.size == 1) "$calories" else "${copies.size} ארוחות · $calories")
    }

    /**
     * Tells the watch how it went.
     *
     * The watch used to say "נשלח לטלפון" and never learn anything more — not
     * even when the reply needed detail it cannot ask for, which left a row
     * flagged on the phone that nobody knew about.
     */
    private fun answer(status: String, summary: String) {
        scope.launch {
            runCatching {
                WearSync.pushLogResult(
                    this@QuickAddListenerService,
                    requestId = System.currentTimeMillis().toString(),
                    status = status,
                    summary = summary,
                )
            }
            // The ring on the watch should move even if the phone app is closed.
            val container = AppContainer.get()
            container.currentUserId?.let {
                WatchFeed.publishSummary(this@QuickAddListenerService, container, it)
            }
        }
    }

    private suspend fun logDictation(container: AppContainer, userId: String, text: String) {
        // Bounded: the lists come from snapshot listeners, and offline with a
        // cold cache they would otherwise never arrive. Missing either costs an
        // AI call, not a failure.
        val familyId = withTimeoutOrNull(SAVED_MEALS_TIMEOUT_MS) {
            runCatching { container.profiles.get(userId)?.familyId }.getOrNull()
        }
        val savedMeals = withTimeoutOrNull(SAVED_MEALS_TIMEOUT_MS) {
            runCatching { container.savedMeals.observeAll(familyId, userId).first() }.getOrNull()
        }.orEmpty()

        SavedMealMatcher.match(text, savedMeals)?.let { match ->
            val items = listOf(match.toMealItem())
            container.meals.saveEntry(
                uid = userId,
                eatenAtMillis = System.currentTimeMillis(),
                rawText = text,
                items = items,
                source = MealEntry.SOURCE_SAVED,
            )
            container.savedUsage.record(
                familyId, items, listOf(SavedUse(match.meal.id, true, match.meal.name)),
            )
            answer(STATUS_LOGGED, "${match.meal.name} · ${items.sumOf { it.calories }}")
            Log.d(TAG, "logged \"$text\" from a saved meal — no AI call")
            return
        }

        val savedItems = withTimeoutOrNull(SAVED_MEALS_TIMEOUT_MS) {
            runCatching { container.savedItems.observeAll(familyId, userId).first() }.getOrNull()
        }.orEmpty()

        // Same reasoning as the phone's own AddMealViewModel: whatever the
        // family already measured comes out of the sentence before it reaches
        // Claude, so the watch benefits from saved items too, not just meals.
        // Dictating "פיתה, ביצה" gets the same comma handling as typing it.
        val extraction = SavedItemExtractor.extractBySegments(text, savedItems)
        val extractedItems = extraction.items.map { it.toMealItem() }
        val extractedUses = extraction.items.map { SavedUse(it.item.id, false, it.item.name) }

        if (!extraction.hasRemainder && extractedItems.isNotEmpty()) {
            container.meals.saveEntry(
                uid = userId,
                eatenAtMillis = System.currentTimeMillis(),
                rawText = text,
                items = extractedItems,
                source = MealEntry.SOURCE_SAVED,
            )
            container.savedUsage.record(familyId, extractedItems, extractedUses)
            answer(STATUS_LOGGED, "${extractedItems.size} פריטים · ${extractedItems.sumOf { it.calories }}")
            Log.d(TAG, "logged \"$text\" entirely from saved items — no AI call")
            return
        }

        val remainder = if (extractedItems.isNotEmpty()) extraction.remainder else text
        val parsed = container.meals.parse(remainder)
        val items: List<MealItem> = extractedItems + parsed.items

        // A clarifying question can't be answered from the watch, so the words
        // are kept and the row is flagged rather than logged as a real 0-calorie
        // meal, which is indistinguishable from food with no calories in it.
        // Any items already recognised from the sentence are still included,
        // so the totals aren't wiped out by the part that needs a person.
        val source = if (parsed.needsClarification || parsed.items.isEmpty()) {
            MealEntry.SOURCE_NEEDS_INPUT
        } else {
            MealEntry.SOURCE_TEXT
        }

        container.meals.saveEntry(
            uid = userId,
            eatenAtMillis = System.currentTimeMillis(),
            rawText = text,
            items = items,
            source = source,
        )
        // The AI supplied the rest, but whatever the saved list recognised in
        // the sentence still counts — the same rule the phone applies.
        container.savedUsage.record(familyId, items, extractedUses)

        answer(
            if (source == MealEntry.SOURCE_NEEDS_INPUT) STATUS_NEEDS_INPUT else STATUS_LOGGED,
            if (source == MealEntry.SOURCE_NEEDS_INPUT) "צריך השלמה בטלפון"
            else "${items.size} פריטים · ${items.sumOf { it.calories }}",
        )
    }

    companion object {
        private const val TAG = "QuickAdd"
        private const val SAVED_MEALS_TIMEOUT_MS = 3_000L
        const val PATH_QUICK_ADD = "/fitness/quick-add"
    }
}
