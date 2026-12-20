package com.fitness.core.repository

import com.fitness.core.model.DailySummary
import kotlin.math.abs
import kotlin.math.roundToInt

/** How the day is going, in four steps plus "too early to say". */
enum class GradeLevel {
    /** The day has barely started; praising it would be praising nothing. */
    Unknown,
    Poor,
    Ok,
    Good,
    Excellent,
    ;

    /** 0..4, for a meter that fills up. */
    val filled: Int
        get() = when (this) {
            Unknown -> 0
            Poor -> 1
            Ok -> 2
            Good -> 3
            Excellent -> 4
        }
}

/**
 * The day's verdict, in two parts.
 *
 * [headline] states what is actually true right now, in numbers. [note] is the
 * encouragement. They are separate because they answer different questions and
 * only one of them may be replaced by a stock phrase.
 */
data class DayGrade(
    val level: GradeLevel,
    val headline: String,
    val note: String,
)

/**
 * A word about the day so far.
 *
 * Three rules shape this, and each came from the thing going wrong without it:
 *
 *  - **The headline is built from the numbers.** "אתה בכיוון הנכון" is true of
 *    almost any day and tells you nothing about yours; a reader cannot see
 *    what it was based on, so it reads as filler. Naming the actual gap — how
 *    many calories, how much protein — is what makes it worth the space.
 *  - **Nothing is scolded.** The level carries the bad news, the note carries
 *    the way forward. A tracker that tells you off is one you stop opening.
 *  - **It holds still.** The note is picked from the date and the band, so it
 *    stays put all day. A compliment that reshuffles while you look at it is
 *    not a compliment, and the widget redraws constantly.
 */
object DayGrades {

    /**
     * Below this share of the eating window there is nothing to judge: at
     * eight in the morning everyone is perfectly on track, and saying so is
     * empty praise that devalues the real thing later.
     */
    const val TOO_EARLY = 0.15

    private val OVER = listOf(
        "מחר הזדמנות חדשה",
        "יום אחד לא משנה את התמונה",
        "השבוע נמדד בשבוע, לא ביום",
        "קורה לכולם",
        "מה שחשוב זה מה שקורה לאורך זמן",
    )

    private val POOR = listOf(
        "עוד אפשר לסגור את זה",
        "ארוחה אחת טובה מספיקה",
        "היום עוד לא נגמר",
        "אף יום לא נשפט לפי שעה אחת",
        "צעד קטן עכשיו עושה את ההבדל",
    )

    private val OK = listOf(
        "אתה בכיוון",
        "עוד קצת ואתה בדיוק ביעד",
        "תמשיך ככה",
        "שומר על הקו",
        "יציב",
    )

    private val GOOD = listOf(
        "יום טוב",
        "אתה עושה את זה נכון",
        "שליטה יפה על היום",
        "ככה נראה יום מסודר",
        "כל הכבוד",
    )

    private val EXCELLENT = listOf(
        "יום מושלם",
        "אין מה להוסיף",
        "דיוק מרשים",
        "יום למופת",
        "תשמור על זה",
    )

    fun of(summary: DailySummary, minuteOfDay: Int): DayGrade {
        val goal = summary.calorieGoal
        val due = DayPace.expectedFraction(minuteOfDay)

        if (goal == null || goal <= 0 || due < TOO_EARLY) {
            return DayGrade(GradeLevel.Unknown, "", "")
        }

        val over = summary.calories > goal
        val level = level(summary, goal, due, over)
        val pool = when {
            over -> OVER
            level == GradeLevel.Poor -> POOR
            level == GradeLevel.Ok -> OK
            level == GradeLevel.Good -> GOOD
            else -> EXCELLENT
        }
        return DayGrade(
            level = level,
            headline = headline(summary, goal, due, over),
            note = pool[pick(summary.date, level, pool.size)],
        )
    }

    /**
     * The one fact worth stating, chosen by which target is furthest off.
     *
     * Protein gets named ahead of calories when it is the bigger gap: hitting
     * the calories on nothing but carbohydrate is the failure mode a calorie
     * count alone cannot see, and it is the one worth saying out loud.
     */
    private fun headline(
        summary: DailySummary,
        goal: Int,
        due: Double,
        over: Boolean,
    ): String {
        if (over) return "עברת ב־${summary.calories - goal} קק״ל"

        val caloriesLeft = (goal - summary.calories).coerceAtLeast(0)
        val proteinGoal = summary.proteinGoal

        if (proteinGoal != null && proteinGoal > 0) {
            val proteinLeft = (proteinGoal - summary.protein).coerceAtLeast(0.0)
            val proteinShare = summary.protein / proteinGoal
            val calorieShare = summary.calories.toDouble() / goal

            // Protein is the weaker of the two by a clear margin, and there is
            // still a real amount of it owing.
            if (proteinShare < calorieShare - 0.15 && proteinLeft >= 10) {
                return "חסרים ${proteinLeft.roundToInt()} ג׳ חלבון"
            }
            if (proteinLeft <= 0 && caloriesLeft > 0) {
                return "החלבון הושלם · $caloriesLeft קק״ל נותרו"
            }
        }

        if (caloriesLeft == 0) return "היעד הושלם בדיוק"
        return "$caloriesLeft קק״ל נותרו היום"
    }

    private fun level(
        summary: DailySummary,
        goal: Int,
        due: Double,
        over: Boolean,
    ): GradeLevel {
        val eaten = summary.calories.toDouble() / goal

        // Half a day's worth off pace scores zero; anything closer scales.
        var calories = (1.0 - abs(eaten - due) / 0.5).coerceIn(0.0, 1.0)
        if (over) {
            // Overshooting is worse than lagging by the same amount: the
            // lagging day can still be fixed, the overshot one cannot.
            calories = minOf(calories, (1.0 - (eaten - 1.0) * 2.5).coerceIn(0.0, 1.0))
        }

        val proteinGoal = summary.proteinGoal
        val score = if (proteinGoal == null || proteinGoal <= 0) {
            calories
        } else {
            val protein = ((summary.protein / proteinGoal) / due).coerceIn(0.0, 1.0)
            calories * 0.62 + protein * 0.38
        }

        return when {
            score < 0.45 -> GradeLevel.Poor
            score < 0.68 -> GradeLevel.Ok
            score < 0.86 -> GradeLevel.Good
            else -> GradeLevel.Excellent
        }
    }

    /** Stable for a given day and band, different across days. */
    private fun pick(date: String, level: GradeLevel, size: Int): Int {
        val seed = (date + level.name).fold(7) { acc, c -> acc * 31 + c.code }
        return ((seed % size) + size) % size
    }
}
