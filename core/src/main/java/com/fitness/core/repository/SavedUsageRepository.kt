package com.fitness.core.repository

import com.fitness.core.model.MealItem
import com.fitness.core.remote.FirestoreDataSource

/**
 * The one funnel every logging path calls to say "these saved foods were used".
 *
 * It exists because the counting used to be scattered across the screens that
 * happened to have a saved id in hand — which meant tapping a chip counted, and
 * typing the same meal as text did not, however clearly the matcher recognised
 * it. Every path now hands its recognised documents here and the same rule
 * applies to all of them.
 */
class SavedUsageRepository(
    private val remote: FirestoreDataSource = FirestoreDataSource(),
) {

    /**
     * Records a use for each candidate that survived into [items].
     *
     * Fire and forget, like every other write on the logging path: the Firestore
     * SDK queues it offline, and a use count is not worth making the user wait
     * for or showing an error about.
     */
    fun record(familyId: String?, items: List<MealItem>, candidates: List<SavedUse>) {
        if (familyId.isNullOrEmpty()) return

        val used = resolveSavedUses(items, candidates)
        if (used.isEmpty()) return

        remote.recordSavedUses(
            familyId = familyId,
            mealIds = used.filter { it.isMeal }.map { it.id },
            itemIds = used.filterNot { it.isMeal }.map { it.id },
        )
    }
}
