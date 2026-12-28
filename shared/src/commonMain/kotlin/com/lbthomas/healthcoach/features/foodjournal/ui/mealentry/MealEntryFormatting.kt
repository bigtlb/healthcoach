package com.lbthomas.healthcoach.features.foodjournal.ui.mealentry

internal fun formatPortionDescription(
    label: String,
    quantity: Double?,
    unitName: String?,
    unitAbbreviation: String?
): String {
    val quantityText = quantity?.let {
        if (it % 1.0 == 0.0) it.toLong().toString() else it.toString()
    }
    val measure = unitAbbreviation?.takeIf(String::isNotBlank)
        ?: unitName?.takeIf(String::isNotBlank)
    return when {
        quantityText == null -> label
        measure == null -> "$quantityText $label"
        else -> "$quantityText $measure · $label"
    }
}