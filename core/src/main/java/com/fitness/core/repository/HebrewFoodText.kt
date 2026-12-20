package com.fitness.core.repository

/**
 * Text handling shared by [SavedMealMatcher] (matches a saved meal against the
 * *entire* typed text) and [SavedItemExtractor] (finds a saved item *embedded*
 * inside a longer sentence). Both need the same normalization and the same
 * "is this token a quantity" check; kept in one place so they can't drift.
 */
internal object HebrewFoodText {

    private val NIQQUD = Regex("[\\u0591-\\u05C7]")
    private val NOT_WORD_OR_SPACE = Regex("[^\\p{L}\\p{N} ]")
    private val WHITESPACE = Regex("\\s+")

    private val QUANTITY_WORDS = mapOf(
        "חצי" to 0.5,
        "אחד" to 1.0, "אחת" to 1.0,
        "שני" to 2.0, "שתי" to 2.0, "שניים" to 2.0, "שתיים" to 2.0,
        "שלוש" to 3.0, "שלושה" to 3.0,
        "ארבע" to 4.0, "ארבעה" to 4.0,
        "חמש" to 5.0, "חמישה" to 5.0,
        "שש" to 6.0, "שישה" to 6.0,
        "שבע" to 7.0, "שבעה" to 7.0,
        "שמונה" to 8.0,
        "תשע" to 9.0, "תשעה" to 9.0,
        "עשר" to 10.0, "עשרה" to 10.0,
        // Tens and hundreds. Without these "לחם תכלת חמישים גרם" read as a
        // food called "לחם תכלת חמישים", matched nothing in the library, and
        // went to the AI — for a food the household had already measured.
        "עשרים" to 20.0,
        "שלושים" to 30.0,
        "ארבעים" to 40.0,
        "חמישים" to 50.0,
        "שישים" to 60.0, "ששים" to 60.0,
        "שבעים" to 70.0,
        "שמונים" to 80.0,
        "תשעים" to 90.0,
        "מאה" to 100.0,
        "מאתיים" to 200.0,
        // Fractions people actually say about food.
        "רבע" to 0.25,
        "שליש" to 1.0 / 3,
        "שלושרבעי" to 0.75,
    )

    /**
     * True when [token] measures a food instead of naming one.
     *
     * The vocabulary lives in [FoodUnits] rather than here: the picker on the
     * phone offers the same words, and two lists would eventually disagree
     * about whether "כפות" is a unit.
     */
    fun isMeasureWord(token: String): Boolean = FoodUnits.isMeasureWord(token)

    /** True when [token] carries no identity of its own — a count or a unit. */
    fun isMeasurement(token: String): Boolean =
        quantityFor(token) != null || isMeasureWord(token)

    /** Lowercase, niqqud and punctuation stripped, whitespace collapsed. */
    fun normalize(raw: String): String =
        raw.lowercase()
            .replace(NIQQUD, "")
            .replace(NOT_WORD_OR_SPACE, " ")
            .replace(WHITESPACE, " ")
            .trim()

    /** A digit ("2") or a Hebrew number word ("שתי") — null if [token] is neither. */
    fun quantityFor(token: String): Double? {
        val asNumber = token.replace(',', '.').toDoubleOrNull()
        if (asNumber != null && asNumber > 0.0) return asNumber
        return QUANTITY_WORDS[token]
    }

    /**
     * A number word joined by "and" to the one before it — the "וחמש" of
     * "חמישים וחמש".
     *
     * Only meaningful after a tens or hundreds word, which is why it is a
     * separate lookup rather than something quantityFor accepts on its own:
     * "וקפה" is not five, and a bare "ושתיים" is not a portion.
     */
    fun joinedQuantityFor(token: String): Double? {
        if (token.length < 2 || !token.startsWith("ו")) return null
        return QUANTITY_WORDS[token.drop(1)]
    }

    /**
     * [token] plus the singular forms it could plausibly be, so a saved "ביצה"
     * is still found when someone writes "2 ביצים".
     *
     * Only the two regular plural suffixes, and only for tokens long enough
     * that stripping two letters still leaves a word — Hebrew has plenty of
     * irregular plurals this will miss. That is the safe direction to fail:
     * an unrecognised item goes to the AI, exactly as it does today.
     */
    fun singularCandidates(token: String): Set<String> {
        if (token.length <= 3) return setOf(token)
        val suffix = when {
            token.endsWith("ים") -> "ים"
            token.endsWith("ות") -> "ות"
            else -> return setOf(token)
        }
        val stem = token.dropLast(suffix.length)
        // "תפוחים" → "תפוח"; "ביצים" → "ביצה". Which one is right depends on
        // the word, so both are offered and the caller matches against the
        // saved name rather than guessing.
        return linkedSetOf(token, stem, stem + "ה")
    }

    /**
     * Whether [inputToken] as typed refers to [savedToken] from a saved item's
     * name — tolerating a plural, and (when [allowVav]) a fused "and" prefix,
     * since Hebrew writes "and-egg" as one word: "וביצה".
     */
    fun tokenMatches(inputToken: String, savedToken: String, allowVav: Boolean): Boolean {
        if (singularCandidates(inputToken).contains(savedToken)) return true
        if (allowVav && inputToken.length > 1 && inputToken.startsWith("ו")) {
            return singularCandidates(inputToken.drop(1)).contains(savedToken)
        }
        return false
    }
}
