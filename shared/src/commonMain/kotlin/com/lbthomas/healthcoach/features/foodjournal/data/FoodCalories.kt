package com.lbthomas.healthcoach.features.foodjournal.data

import kotlin.math.ceil

internal fun roundCaloriesUp(value: Double): Double =
    if (value.isFinite()) ceil(value - 1e-9) else value