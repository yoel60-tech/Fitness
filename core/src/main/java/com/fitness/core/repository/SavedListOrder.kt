package com.fitness.core.repository

import com.fitness.core.model.SavedEntry

/** What the middle band of the home row is actually showing. */
enum class FrequentBand {
    /** Logged enough times to be a habit. */
    FREQUENT,

    /**
     * Logged lately, but not yet often enough to be a habit.
     *
     * The band stands in for [FREQUENT] while the counts are still cold, so
     * the row is useful on day one instead of after a fortnight of logging.
     */
    RECENT,
}

/** The home screen's three bands, in the order they are drawn. */
data class HomeSections<T : SavedEntry>(
    /** Chosen by hand and held in place, however little they get used. */
    val pinned: List<T>,
    /** Earned their spot by being logged again and again. */
    val frequent: List<T>,
    /** Just saved — visible before they have had a chance to become frequent. */
    val newest: List<T>,
    /** Which heading [frequent] deserves. */
    val frequentKind: FrequentBand = FrequentBand.FREQUENT,
    /** True when there was no history to sort by and this is just the list. */
    val isPlainList: Boolean = false,
) {
    val isEmpty: Boolean get() = pinned.isEmpty() && frequent.isEmpty() && newest.isEmpty()

    /**
     * Whether the bands should be given headings.
     *
     * Lives here rather than in the screen because it is a statement about the
     * data, and the screen got it wrong: it counted non-empty bands and drew
     * headings only when more than one had content, so a row that was entirely
     * "what you actually eat" appeared with no heading at all and the user
     * could not tell it apart from "what you just saved".
     *
     * A heading is earned by a band that means something. "Newest" alone is
     * just the list in save order and says nothing worth a label.
     */
    val labelled: Boolean
        get() = !isPlainList && (pinned.isNotEmpty() || frequent.isNotEmpty())
}

/** A saved list split into the groups the screen shows as sections. */
data class SavedArrangement<T : SavedEntry>(
    /** Repeatedly used — what the household actually eats. */
    val frequent: List<T>,
    /** Used lately but not often enough to be a habit yet. */
    val recent: List<T>,
    /** Everything else, alphabetical. */
    val rest: List<T>,
) {
    val isSectioned: Boolean get() = frequent.isNotEmpty() || recent.isNotEmpty()
    val all: List<T> get() = frequent + recent + rest
}

/**
 * Orders saved meals and items by how much the household actually uses them.
 *
 * Alphabetical order treats a meal eaten twice a week the same as one saved
 * once and never repeated, which on the home screen means scrolling past the
 * latter to reach the former. Usage is the ordering that matches what the list
 * is for.
 *
 * "Frequent" and "recent" answer different questions and are kept apart on
 * purpose: the first is a standing habit, the second is what is going on this
 * week — a new cereal eaten three days running is not yet a habit, but it is
 * exactly what someone is most likely to log next.
 */
object SavedListOrder {

    /** How many chips the home screen's quick-add row will show. */
    const val QUICK_ADD_LIMIT = 8

    /** Below this a thing has been tried, not adopted. */
    const val FREQUENT_MIN_USES = 2

    const val FREQUENT_LIMIT = 6
    const val RECENT_LIMIT = 6

    /** How far back "lately" reaches. */
    const val RECENT_WINDOW_MILLIS = 14L * 24 * 60 * 60 * 1000

    /**
     * The most-used entries, for the home screen's one-tap row.
     *
     * Falls back to plain alphabetical order while nothing has been used yet —
     * on the day this ships every count is zero, and a quick-add row that
     * vanished until the user happened to log something twice would read as the
     * feature breaking.
     */
    fun <T : SavedEntry> quickAdd(all: List<T>, limit: Int = QUICK_ADD_LIMIT): List<T> {
        val used = all.filter { it.useCount > 0 }
        if (used.isEmpty()) return all.sortedBy { it.name }.take(limit)
        return used.sortedWith(byUsage()).take(limit)
    }

    /**
     * Splits a saved list into the sections the screen draws.
     *
     * A non-blank [query] collapses them into one ranked list: someone typing a
     * name wants matches, not headings between them.
     */
    fun <T : SavedEntry> arrange(
        all: List<T>,
        query: String = "",
        nowMillis: Long = System.currentTimeMillis(),
    ): SavedArrangement<T> {
        val needle = HebrewFoodText.normalize(query)
        if (needle.isNotEmpty()) {
            val matches = all
                .filter { HebrewFoodText.normalize(it.name).contains(needle) }
                .sortedWith(byUsage())
            return SavedArrangement(emptyList(), emptyList(), matches)
        }

        val frequent = all
            .filter { it.useCount >= FREQUENT_MIN_USES }
            .sortedWith(byUsage())
            .take(FREQUENT_LIMIT)

        val taken = frequent.toMutableSet()

        val recent = all
            .filter { it !in taken && it.lastUsedAtMillis > 0 }
            .filter { nowMillis - it.lastUsedAtMillis <= RECENT_WINDOW_MILLIS }
            .sortedByDescending { it.lastUsedAtMillis }
            .take(RECENT_LIMIT)

        taken += recent

        return SavedArrangement(
            frequent = frequent,
            recent = recent,
            rest = all.filterNot { it in taken }.sortedBy { it.name },
        )
    }

    /**
     * The home screen's bands: what you pinned, what you actually eat, and
     * what you just added.
     *
     * Pins are per person: the saved list is the household's, but the top of
     * a home screen belongs to whoever is holding the phone.
     *
     * Each band excludes what an earlier one already showed — the same food
     * appearing three times would waste the screen it is meant to save. A
     * newly saved thing is deliberately given a place before it has any usage
     * history, since otherwise it is invisible on the screen it was saved for
     * until it has been logged twice from somewhere else.
     */
    fun <T : SavedEntry> home(
        all: List<T>,
        uid: String,
        limit: Int = QUICK_ADD_LIMIT,
        nowMillis: Long = System.currentTimeMillis(),
    ): HomeSections<T> {
        val pinned = all.filter { it.isPinnedBy(uid) }.sortedWith(byUsage())
        val taken = pinned.toMutableSet()

        val habitual = all
            .filter { it !in taken && it.useCount >= FREQUENT_MIN_USES }
            .sortedWith(byUsage())
            .take(limit)

        // Two uses is a low bar, but it still takes a fortnight to clear from a
        // standing start — and an empty middle band is exactly what made this
        // row look broken. Until something has been logged twice, show what was
        // logged at all, using the same window "lately" means in [arrange].
        val fallback = if (habitual.isNotEmpty()) emptyList() else {
            all.filter {
                it !in taken &&
                    it.lastUsedAtMillis > 0 &&
                    nowMillis - it.lastUsedAtMillis <= RECENT_WINDOW_MILLIS
            }
                .sortedByDescending { it.lastUsedAtMillis }
                .take(limit)
        }

        val frequent = habitual.ifEmpty { fallback }
        val kind = if (habitual.isNotEmpty()) FrequentBand.FREQUENT else FrequentBand.RECENT
        taken += frequent

        val newest = all
            .filter { it !in taken && it.createdAtMillis > 0 }
            .sortedByDescending { it.createdAtMillis }
            .take(limit)

        // Everything saved before counting began has no pin, no uses and no
        // createdAt, so all three bands come back empty and the row vanishes
        // from the busiest screen in the app. Same fallback and same reason as
        // [quickAdd]: show the list plainly until it has a history to sort by.
        if (pinned.isEmpty() && frequent.isEmpty() && newest.isEmpty()) {
            return HomeSections(
                pinned = emptyList(),
                frequent = emptyList(),
                newest = all.sortedBy { it.name }.take(limit),
                isPlainList = true,
            )
        }

        return HomeSections(pinned, frequent, newest, kind)
    }

    /** Most used first; a tie goes to whichever was used more recently. */
    private fun <T : SavedEntry> byUsage(): Comparator<T> =
        compareByDescending<T> { it.useCount }
            .thenByDescending { it.lastUsedAtMillis }
            .thenBy { it.name }
}
