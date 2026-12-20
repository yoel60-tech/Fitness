package com.fitness.core.repository

import com.fitness.core.model.Profile

/**
 * What the app says when a treat day is marked.
 *
 * Here rather than in the screen for the same reason [DayGrades] keeps its
 * pools here: text that gets *chosen* by a rule is a rule, and a rule belongs
 * where it can be tested.
 *
 * Two things it borrows from [DayGrades], and one it deliberately does not:
 *
 *  - **It holds still.** Picked from the date, so re-opening the day shows the
 *    same words. A compliment that reshuffles while you look at it is not a
 *    compliment. (Stability is within a pool version — adding a phrase later
 *    may move an old day's pick, which is a fair price for not writing the
 *    chosen id into every document forever.)
 *  - **Nothing is scolded.** A treat day is a plan being followed, not a lapse
 *    being forgiven, and the words have to sound like it.
 *  - **It is allowed to be warm.** Everywhere else this app understates on
 *    purpose. This is the one moment that is supposed to feel like something,
 *    so the pools carry a compliment rather than an observation — still with no
 *    exclamation marks, which Hebrew does not need to sound pleased.
 *
 * Gendered off [Profile.sex], which already exists for the BMR estimate. That
 * field is a body measurement being borrowed to guess how to address someone,
 * which is a compromise, not a claim — so when it is unset the pool falls back
 * to phrases that do not need to know.
 */
object TreatDayPhrases {

    /** Work for anyone. Also the whole pool when [Profile.sex] is unset. */
    private val NEUTRAL = listOf(
        "מגיע לך",
        "זה חלק מהתוכנית",
        "בלי אשמה",
    )

    private val FEMININE = listOf(
        "איזו אלופה את",
        "תיהני מזה",
    ) + NEUTRAL

    private val MASCULINE = listOf(
        "איזה אלוף אתה",
        "תיהנה מזה",
    ) + NEUTRAL

    /** [date] is an ISO day; [sex] is [Profile.SEX_MALE], [Profile.SEX_FEMALE] or null. */
    fun of(date: String, sex: String?): String {
        val pool = when (sex) {
            Profile.SEX_FEMALE -> FEMININE
            Profile.SEX_MALE -> MASCULINE
            else -> NEUTRAL
        }
        return pool[pick(date, pool.size)]
    }

    /** Stable for a given day, different across days. The [DayGrades] idiom. */
    private fun pick(date: String, size: Int): Int {
        val seed = date.fold(11) { acc, c -> acc * 31 + c.code }
        return ((seed % size) + size) % size
    }
}
