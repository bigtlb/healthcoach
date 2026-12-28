package com.lbthomas.healthcoach.features.foodjournal.ui

import com.lbthomas.healthcoach.features.foodjournal.data.roundCaloriesUp
import kotlin.math.abs
import kotlin.math.ceil

internal fun formatCalories(calories: Double): String {
    return formatWholeAmountUp(calories)
}

internal fun formatWholeAmountUp(amount: Double): String {
    if (!amount.isFinite()) return "—"
    return formatThousands(roundCaloriesUp(amount).toLong())
}

internal fun formatAmountUpToOneDecimal(amount: Double): String {
    if (!amount.isFinite()) return "—"
    if (amount == 0.0) return "0"

    val scaledAmount = amount * 10.0
    if (!scaledAmount.isFinite() || abs(scaledAmount) >= Long.MAX_VALUE.toDouble()) {
        return amount.toString().removeSuffix(".0")
    }

    val roundingTolerance = abs(scaledAmount) * 1e-12
    val roundedTenths = ceil(scaledAmount - roundingTolerance).toLong()
    if (roundedTenths % 10L == 0L) return formatThousands(roundedTenths / 10L)

    val sign = if (roundedTenths < 0) "-" else ""
    val whole = formatThousands(abs(roundedTenths / 10L))
    val decimal = abs(roundedTenths % 10L)
    return "$sign$whole.$decimal"
}

private fun formatThousands(value: Long): String {
    val str = value.toString()
    val isNegative = str.startsWith("-")
    val digits = if (isNegative) str.substring(1) else str
    val formattedDigits = digits.reversed().chunked(3).joinToString(",").reversed()
    return if (isNegative) "-$formattedDigits" else formattedDigits
}