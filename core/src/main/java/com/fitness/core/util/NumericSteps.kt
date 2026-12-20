package com.fitness.core.util

import com.fitness.core.repository.FoodUnits
import java.math.BigDecimal

fun foodQuantityStep(unit: String): Double = when (FoodUnits.canonical(unit)) {
    "גרם", "מ\"ל" -> 10.0
    "קילו", "ליטר" -> 0.1
    "כוס", "כף", "כפית", "מנה" -> 0.25
    else -> 1.0
}

fun steppedNumber(text: String, step: Double, direction: Int, minimum: Double = 0.0, maximum: Double = 1000000.0): String? {
    if (!step.isFinite() || step <= 0 || direction !in listOf(-1, 1)) return null
    val old = if (text.isBlank()) 0.0 else text.trim().replace(',', '.').toDoubleOrNull() ?: return null
    if (!old.isFinite()) return null
    val result = BigDecimal.valueOf(old).add(BigDecimal.valueOf(step).multiply(BigDecimal.valueOf(direction.toLong())))
        .coerceIn(BigDecimal.valueOf(minimum), BigDecimal.valueOf(maximum))
    return result.stripTrailingZeros().toPlainString()
}
