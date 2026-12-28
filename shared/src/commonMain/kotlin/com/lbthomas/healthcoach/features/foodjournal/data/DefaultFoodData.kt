package com.lbthomas.healthcoach.features.foodjournal.data

import com.lbthomas.healthcoach.Database

data class DefaultFoodUnitDef(
    val id: String,
    val name: String,
    val abbreviation: String? = null
)

object DefaultFoodData {
    val DefaultUnits: List<DefaultFoodUnitDef> = listOf(
        DefaultFoodUnitDef("unit-each", "Each", "ea"),
        DefaultFoodUnitDef("unit-cup", "Cup", "cup"),
        DefaultFoodUnitDef("unit-oz", "oz", "oz"),
        DefaultFoodUnitDef("unit-grams", "grams", "g"),
        DefaultFoodUnitDef("unit-kilograms", "Kilograms", "kg"),
        DefaultFoodUnitDef("unit-milligrams", "Milligrams", "mg"),
        DefaultFoodUnitDef("unit-milliliters", "Milliliters", "mL"),
        DefaultFoodUnitDef("unit-liters", "Liters", "L"),
        DefaultFoodUnitDef("unit-tablespoon", "Tablespoon", "tbsp"),
        DefaultFoodUnitDef("unit-teaspoon", "Teaspoon", "tsp"),
        DefaultFoodUnitDef("unit-lbs", "Lbs", "lbs"),
        DefaultFoodUnitDef("unit-fl-oz", "fl oz", "fl oz"),
        DefaultFoodUnitDef("unit-pint", "Pint", "pt"),
        DefaultFoodUnitDef("unit-quart", "Quart", "qt"),
        DefaultFoodUnitDef("unit-gallon", "Gallon", "gal")
    )

    fun ensureDefaultFoodData(database: Database) {
        database.transaction {
            DefaultNutrientData.ensureSeedData(database)
            for (unit in DefaultUnits) {
                if (database.foodUnitQueries.selectById(unit.id).executeAsOneOrNull() == null &&
                    database.foodUnitQueries.selectByName(unit.name).executeAsOneOrNull() == null
                ) {
                    database.foodUnitQueries.insert(
                        id = unit.id,
                        name = unit.name,
                        abbreviation = unit.abbreviation,
                        isDefault = 1L,
                        updated_at = 0L
                    )
                }
            }
        }
    }
}
