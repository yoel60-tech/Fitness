package com.fitness.core.repository

/** One typed line broken into how much, in what, and of what. */
data class ParsedLine(
    val quantity: Double?,
    /** Canonical spelling, or null when the line named no unit. */
    val unit: String?,
    val name: String,
) {
    val isEmpty: Boolean get() = name.isBlank()
    val hasAmount: Boolean get() = quantity != null
}

/**
 * Reads a single food line: "אבטיח 50 גרם", "2 כוסות אורז", "חצי פיתה".
 *
 * One line, one food. That constraint is the whole reason this is reliable
 * where the old whole-sentence parsing was not: splitting "פיתה עם ביצה וקפה"
 * into three foods is genuinely hard and was the source of most mis-reads, and
 * it is a problem the app invented for itself — the person typing knows exactly
 * where the boundaries are, and now has a box per food to say so.
 */
object ItemLineParser {

    fun parse(raw: String): ParsedLine {
        val tokens = raw.trim().split(WHITESPACE).filter { it.isNotBlank() }
        if (tokens.isEmpty()) return ParsedLine(null, null, "")

        val normalized = tokens.map { HebrewFoodText.normalize(it) }
        val units = normalized.map { it.isNotEmpty() && FoodUnits.isMeasureWord(it) }

        // A percentage is a strength, not a portion: "קוטג' 5%" is one food
        // with a number in its name, and reading the 5 as a quantity would log
        // five tubs of cottage cheese.
        val amounts = tokens.indices.map { index ->
            if (tokens[index].contains('%')) {
                null
            } else {
                // The raw token first: normalising strips the comma a Hebrew
                // keyboard puts where the decimal point belongs, so "1,5"
                // would arrive here as two useless halves.
                HebrewFoodText.quantityFor(tokens[index])
                    ?: HebrewFoodText.quantityFor(normalized[index])
            }
        }

        /** The index of a "and five" style continuation right after [index]. */
        fun joinedAfter(index: Int): Int? = (index + 1)
            .takeIf { it < tokens.size && HebrewFoodText.joinedQuantityFor(normalized[it]) != null }

        // A bare number only counts as a quantity when it leads the line or
        // sits against a unit word. Anything else is part of the name —
        // "טונה 160" is a tin size, "אורז 3 דקות" is a brand.
        val quantityAt = tokens.indices.firstOrNull { index ->
            if (amounts[index] == null) return@firstOrNull false
            val joined = joinedAfter(index)
            index == 0 ||
                (index + 1 < tokens.size && units[index + 1]) ||
                (index > 0 && units[index - 1]) ||
                // "חמישים וחמש גרם": the unit sits past the continuation.
                (joined != null && (joined + 1 >= tokens.size || units[joined + 1]))
        }

        // "חמישים וחמש" is one number across two tokens. Only joined after a
        // number, so a stray "ו..." elsewhere in a name is left alone.
        val joinedAt = quantityAt?.let { joinedAfter(it) }
        val quantity = quantityAt?.let { at ->
            (amounts[at] ?: 0.0) + (joinedAt?.let { HebrewFoodText.joinedQuantityFor(normalized[it]) } ?: 0.0)
        }

        val unitAt = when {
            quantityAt == null -> tokens.indices.firstOrNull { units[it] }
            joinedAt != null && joinedAt + 1 < tokens.size && units[joinedAt + 1] -> joinedAt + 1
            quantityAt + 1 < tokens.size && units[quantityAt + 1] -> quantityAt + 1
            quantityAt > 0 && units[quantityAt - 1] -> quantityAt - 1
            else -> null
        }

        val name = tokens.indices
            .filterNot { it == quantityAt || it == unitAt || it == joinedAt }
            .joinToString(" ") { tokens[it] }
            .trim()

        return ParsedLine(
            quantity = quantity,
            unit = unitAt?.let { FoodUnits.canonical(tokens[it]) },
            name = name,
        )
    }

    /**
     * The amount left in [text] once [name] — a food already known, by a pick
     * or an exact match, not by guessing — is accounted for.
     *
     * [parse] treats a bare trailing number as part of an unknown food's name
     * ("טונה 160" is a tin size, not a portion) because with nothing else to
     * go on that is the safer read. Once the food is settled, that protection
     * has nothing left to protect: re-running [parse] on the whole line would
     * reapply the same rule and swallow a plain "50" typed after picking a
     * suggestion, which is exactly the bug this exists to fix — the pick
     * survives, but the amount typed after it silently vanished, and the line
     * fell through to the AI as if nothing had been picked at all.
     *
     * Matched token by token, normalised, rather than as a raw substring —
     * an apostrophe or a percent sign spelled slightly differently between
     * the box and the saved name must not stop the match.
     */
    fun amountFor(text: String, name: String): ParsedLine {
        val tokens = text.trim().split(WHITESPACE).filter { it.isNotBlank() }
        val nameTokens = name.trim().split(WHITESPACE).filter { it.isNotBlank() }

        val opensWithName = nameTokens.isNotEmpty() &&
            nameTokens.size <= tokens.size &&
            tokens.take(nameTokens.size).zip(nameTokens)
                .all { (a, b) -> HebrewFoodText.normalize(a) == HebrewFoodText.normalize(b) }

        val remainder = if (opensWithName) tokens.drop(nameTokens.size) else tokens
        return parse(remainder.joinToString(" "))
    }

    private val WHITESPACE = Regex("\\s+")
}
