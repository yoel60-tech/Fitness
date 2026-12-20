package com.fitness.core.repository

/**
 * The units a portion can be measured in.
 *
 * Public and in `:core` because two very different callers need the same
 * vocabulary and must not drift apart: the matcher, which has to recognise a
 * unit word so it can step over it and reach the food behind it, and the
 * picker on the phone, which offers the same words to type. That list used to
 * exist only inside [HebrewFoodText], private to an internal object, so the UI
 * could not see it at all and every screen invented its own default.
 *
 * The list is open, never closed. Existing entries hold whatever was typed
 * before this existed, the AI returns whatever an Israeli kitchen actually says
 * ("לאפה", "צלחת"), and rejecting those would lose real data to enforce a
 * tidiness nobody asked for. The list is what the picker offers first; anything
 * else is still accepted.
 */
object FoodUnits {

    /**
     * What the picker offers, most likely first.
     *
     * Weight and volume lead because they are what a scale and a measuring cup
     * give you, and those are the two that make a saved entry rescalable.
     */
    val COMMON: List<String> = listOf(
        "גרם",
        "מ\"ל",
        "יחידה",
        "כף",
        "כפית",
        "כוס",
        "פרוסה",
        "מנה",
        "חתיכה",
        "קופסה",
        "בקבוק",
        "אריזה",
    )

    /**
     * Every spelling that means one of [COMMON], keyed by its normalised form.
     *
     * Plurals and abbreviations are here rather than in the offered list: "כפות"
     * is what someone types, "כף" is what should be stored, and keeping both in
     * the picker would make it twice as long for no added meaning.
     */
    private val SYNONYMS: Map<String, String> = buildMap {
        fun alias(canonical: String, vararg spellings: String) {
            put(HebrewFoodText.normalize(canonical), canonical)
            spellings.forEach { put(HebrewFoodText.normalize(it), canonical) }
        }

        alias("גרם", "גר", "ג", "גרמים")
        alias("קילו", "קג", "קילוגרם", "ק\"ג")
        alias("מ\"ל", "מל", "מיליליטר")
        alias("ליטר", "ליטרים")
        alias("יחידה", "יחידות", "יח", "יח'")
        alias("כף", "כפות")
        alias("כפית", "כפיות")
        alias("כוס", "כוסות")
        alias("פרוסה", "פרוסות")
        alias("מנה", "מנות")
        alias("חתיכה", "חתיכות")
        alias("קופסה", "קופסאות")
        alias("בקבוק", "בקבוקים")
        alias("אריזה", "אריזות")
        alias("צלחת", "צלחות")
        alias("כדור", "כדורים")
    }

    /**
     * Words that measure a food rather than name one, in normalised form.
     *
     * Used as a negative filter: "גרם" tells you nothing about what was eaten,
     * so a match or a suggestion built on one is a match on nothing.
     */
    val MEASURE_WORDS: Set<String> = SYNONYMS.keys

    /** True when [token] measures a food instead of naming one. Expects a normalised token. */
    fun isMeasureWord(token: String): Boolean = token in MEASURE_WORDS

    /**
     * The stored spelling for [raw], or [raw] trimmed when it is not one we know.
     *
     * Unknown units pass through untouched on purpose — see the note above about
     * the list being open.
     */
    fun canonical(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return trimmed
        return SYNONYMS[HebrewFoodText.normalize(trimmed)] ?: trimmed
    }

    /** Whether two unit spellings mean the same measure — "כפות" and "כף" do. */
    fun sameUnit(a: String?, b: String?): Boolean {
        if (a.isNullOrBlank() || b.isNullOrBlank()) return false
        return canonical(a) == canonical(b)
    }
}
