package com.fitness.app

import android.content.Context
import com.fitness.core.AppContainer
import com.fitness.core.repository.SavedListOrder
import com.fitness.core.repository.asQuickAdd
import com.fitness.core.repository.shortName
import com.fitness.core.sync.WearSync
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import java.time.LocalDate

/**
 * Hands the watch what it shows. The watch has no Firebase session, so this has
 * to run from the phone's background service too, not only while a screen is up.
 *
 * Every read is bounded: snapshot listeners with a cold cache and no network
 * would otherwise never answer. A failed part is skipped, not fatal.
 */
object WatchFeed {

    private const val TIMEOUT_MS = 4_000L

    private suspend fun <T> bounded(block: suspend () -> T): T? =
        withTimeoutOrNull(TIMEOUT_MS) { runCatching { block() }.getOrNull() }

    suspend fun publishSummary(context: Context, container: AppContainer, userId: String) {
        val summary = bounded {
            container.meals.observeDailySummary(
                userId,
                LocalDate.now(),
                container.profiles.observeGoalTimeline(userId),
            ).first()
        } ?: return
        runCatching { WearSync.push(context, summary) }
    }

    suspend fun publishYesterday(context: Context, container: AppContainer, userId: String) {
        val date = LocalDate.now().minusDays(1)
        val entries = bounded { container.meals.observeDay(userId, date).first() } ?: return
        val rows = entries
            .filter { it.items.isNotEmpty() }
            .map { WearSync.WatchEntry(it.id, it.shortName(), it.totalCalories) }
        WearSync.pushYesterday(context, date.toString(), rows)
    }

    private suspend fun publishSaved(context: Context, container: AppContainer, userId: String) {
        val familyId = bounded { container.profiles.get(userId)?.familyId } ?: return
        val meals = bounded { container.savedMeals.observeAll(familyId, userId).first() } ?: return
        val items = bounded { container.savedItems.observeAll(familyId, userId).first() } ?: return
        val all = meals.map { it.asQuickAdd() } + items.map { it.asQuickAdd() }
        val sections = SavedListOrder.home(all, userId, WearSync.MAX_WATCH_MEALS)
        WearSync.pushSavedEntries(context, sections.pinned + sections.frequent + sections.newest)
    }

    suspend fun publishAll(context: Context, container: AppContainer, userId: String) {
        publishSummary(context, container, userId)
        publishSaved(context, container, userId)
        publishYesterday(context, container, userId)
    }
}
