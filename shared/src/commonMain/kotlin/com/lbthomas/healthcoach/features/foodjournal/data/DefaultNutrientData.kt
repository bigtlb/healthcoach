package com.lbthomas.healthcoach.features.foodjournal.data

import com.lbthomas.healthcoach.Database

data class DefaultNutrientUnitDef(
    val id: String,
    val code: String,
    val name: String,
    val abbreviation: String
)

data class DefaultNutrientTypeDef(
    val id: String,
    val code: String,
    val name: String,
    val displayOrder: Long,
    val displayGroup: String,
    val parentTypeId: String? = null,
    val defaultUnitId: String
)

data class DefaultNutrientDailyValueDef(
    val id: String,
    val nutrientTypeId: String,
    val referenceValue: Double,
    val nutrientUnitId: String
)

data class DefaultNutritionProvenanceDef(
    val id: String,
    val code: String,
    val name: String
)

object DefaultNutrientData {
    const val FDA_DV_STANDARD = "US_FDA_2016"
    const val USER_PROVENANCE_ID = "provenance-user"
    const val BUILT_IN_PROVENANCE_ID = "provenance-built-in"
    const val USDA_PROVENANCE_ID = "provenance-usda-fdc"
    const val OPEN_FOOD_FACTS_PROVENANCE_ID = "provenance-open-food-facts"
    const val ENERGY_TYPE_ID = "nutrient-energy"
    const val ENERGY_UNIT_ID = "nutrient-unit-kcal"

    val Units = listOf(
        DefaultNutrientUnitDef("nutrient-unit-kcal", "kcal", "kilocalories", "kcal"),
        DefaultNutrientUnitDef("nutrient-unit-kj", "kJ", "kilojoules", "kJ"),
        DefaultNutrientUnitDef("nutrient-unit-g", "g", "grams", "g"),
        DefaultNutrientUnitDef("nutrient-unit-mg", "mg", "milligrams", "mg"),
        DefaultNutrientUnitDef("nutrient-unit-mcg", "mcg", "micrograms", "mcg"),
        DefaultNutrientUnitDef("nutrient-unit-mcg-dfe", "mcg_DFE", "micrograms DFE", "mcg DFE"),
        DefaultNutrientUnitDef("nutrient-unit-mcg-rae", "mcg_RAE", "micrograms RAE", "mcg RAE"),
        DefaultNutrientUnitDef("nutrient-unit-mg-ne", "mg_NE", "milligrams NE", "mg NE")
    )

    private val g = "nutrient-unit-g"
    private val mg = "nutrient-unit-mg"
    private val mcg = "nutrient-unit-mcg"
    private val mcgDfe = "nutrient-unit-mcg-dfe"
    private val mcgRae = "nutrient-unit-mcg-rae"
    private val mgNe = "nutrient-unit-mg-ne"

    val Types = listOf(
        DefaultNutrientTypeDef(ENERGY_TYPE_ID, "energy", "Calories", 0, "CORE", defaultUnitId = ENERGY_UNIT_ID),
        DefaultNutrientTypeDef("nutrient-total-fat", "total_fat", "Total Fat", 10, "CORE", defaultUnitId = g),
        DefaultNutrientTypeDef("nutrient-saturated-fat", "saturated_fat", "Saturated Fat", 11, "CORE", "nutrient-total-fat", g),
        DefaultNutrientTypeDef("nutrient-trans-fat", "trans_fat", "Trans Fat", 12, "CORE", "nutrient-total-fat", g),
        DefaultNutrientTypeDef("nutrient-polyunsaturated-fat", "polyunsaturated_fat", "Polyunsaturated Fat", 13, "CORE", "nutrient-total-fat", g),
        DefaultNutrientTypeDef("nutrient-monounsaturated-fat", "monounsaturated_fat", "Monounsaturated Fat", 14, "CORE", "nutrient-total-fat", g),
        DefaultNutrientTypeDef("nutrient-cholesterol", "cholesterol", "Cholesterol", 20, "CORE", defaultUnitId = mg),
        DefaultNutrientTypeDef("nutrient-sodium", "sodium", "Sodium", 30, "CORE", defaultUnitId = mg),
        DefaultNutrientTypeDef("nutrient-total-carbohydrate", "total_carbohydrate", "Total Carbohydrate", 40, "CORE", defaultUnitId = g),
        DefaultNutrientTypeDef("nutrient-dietary-fiber", "dietary_fiber", "Dietary Fiber", 41, "CORE", "nutrient-total-carbohydrate", g),
        DefaultNutrientTypeDef("nutrient-soluble-fiber", "soluble_fiber", "Soluble Fiber", 42, "CORE", "nutrient-dietary-fiber", g),
        DefaultNutrientTypeDef("nutrient-insoluble-fiber", "insoluble_fiber", "Insoluble Fiber", 43, "CORE", "nutrient-dietary-fiber", g),
        DefaultNutrientTypeDef("nutrient-total-sugars", "total_sugars", "Total Sugars", 44, "CORE", "nutrient-total-carbohydrate", g),
        DefaultNutrientTypeDef("nutrient-added-sugars", "added_sugars", "Added Sugars", 45, "CORE", "nutrient-total-sugars", g),
        DefaultNutrientTypeDef("nutrient-sugar-alcohol", "sugar_alcohol", "Sugar Alcohol", 46, "CORE", "nutrient-total-carbohydrate", g),
        DefaultNutrientTypeDef("nutrient-other-carbohydrate", "other_carbohydrate", "Other Carbohydrate", 47, "CORE", "nutrient-total-carbohydrate", g),
        DefaultNutrientTypeDef("nutrient-protein", "protein", "Protein", 50, "CORE", defaultUnitId = g),
        DefaultNutrientTypeDef("nutrient-vitamin-d", "vitamin_d", "Vitamin D", 60, "VITAMIN_MINERAL", defaultUnitId = mcg),
        DefaultNutrientTypeDef("nutrient-calcium", "calcium", "Calcium", 61, "VITAMIN_MINERAL", defaultUnitId = mg),
        DefaultNutrientTypeDef("nutrient-iron", "iron", "Iron", 62, "VITAMIN_MINERAL", defaultUnitId = mg),
        DefaultNutrientTypeDef("nutrient-potassium", "potassium", "Potassium", 63, "VITAMIN_MINERAL", defaultUnitId = mg),
        DefaultNutrientTypeDef("nutrient-vitamin-a", "vitamin_a", "Vitamin A", 70, "VITAMIN_MINERAL", defaultUnitId = mcgRae),
        DefaultNutrientTypeDef("nutrient-vitamin-c", "vitamin_c", "Vitamin C", 71, "VITAMIN_MINERAL", defaultUnitId = mg),
        DefaultNutrientTypeDef("nutrient-vitamin-e", "vitamin_e", "Vitamin E", 72, "VITAMIN_MINERAL", defaultUnitId = mg),
        DefaultNutrientTypeDef("nutrient-vitamin-k", "vitamin_k", "Vitamin K", 73, "VITAMIN_MINERAL", defaultUnitId = mcg),
        DefaultNutrientTypeDef("nutrient-thiamin", "thiamin", "Thiamin (B1)", 74, "VITAMIN_MINERAL", defaultUnitId = mg),
        DefaultNutrientTypeDef("nutrient-riboflavin", "riboflavin", "Riboflavin (B2)", 75, "VITAMIN_MINERAL", defaultUnitId = mg),
        DefaultNutrientTypeDef("nutrient-niacin", "niacin", "Niacin (B3)", 76, "VITAMIN_MINERAL", defaultUnitId = mgNe),
        DefaultNutrientTypeDef("nutrient-vitamin-b6", "vitamin_b6", "Vitamin B6", 77, "VITAMIN_MINERAL", defaultUnitId = mg),
        DefaultNutrientTypeDef("nutrient-folate", "folate", "Folate", 78, "VITAMIN_MINERAL", defaultUnitId = mcgDfe),
        DefaultNutrientTypeDef("nutrient-vitamin-b12", "vitamin_b12", "Vitamin B12", 79, "VITAMIN_MINERAL", defaultUnitId = mcg),
        DefaultNutrientTypeDef("nutrient-biotin", "biotin", "Biotin", 80, "VITAMIN_MINERAL", defaultUnitId = mcg),
        DefaultNutrientTypeDef("nutrient-pantothenic-acid", "pantothenic_acid", "Pantothenic Acid", 81, "VITAMIN_MINERAL", defaultUnitId = mg),
        DefaultNutrientTypeDef("nutrient-phosphorus", "phosphorus", "Phosphorus", 82, "VITAMIN_MINERAL", defaultUnitId = mg),
        DefaultNutrientTypeDef("nutrient-iodine", "iodine", "Iodine", 83, "VITAMIN_MINERAL", defaultUnitId = mcg),
        DefaultNutrientTypeDef("nutrient-magnesium", "magnesium", "Magnesium", 84, "VITAMIN_MINERAL", defaultUnitId = mg),
        DefaultNutrientTypeDef("nutrient-zinc", "zinc", "Zinc", 85, "VITAMIN_MINERAL", defaultUnitId = mg),
        DefaultNutrientTypeDef("nutrient-selenium", "selenium", "Selenium", 86, "VITAMIN_MINERAL", defaultUnitId = mcg),
        DefaultNutrientTypeDef("nutrient-copper", "copper", "Copper", 87, "VITAMIN_MINERAL", defaultUnitId = mg),
        DefaultNutrientTypeDef("nutrient-manganese", "manganese", "Manganese", 88, "VITAMIN_MINERAL", defaultUnitId = mg),
        DefaultNutrientTypeDef("nutrient-chromium", "chromium", "Chromium", 89, "VITAMIN_MINERAL", defaultUnitId = mcg),
        DefaultNutrientTypeDef("nutrient-molybdenum", "molybdenum", "Molybdenum", 90, "VITAMIN_MINERAL", defaultUnitId = mcg),
        DefaultNutrientTypeDef("nutrient-chloride", "chloride", "Chloride", 91, "VITAMIN_MINERAL", defaultUnitId = mg),
        DefaultNutrientTypeDef("nutrient-choline", "choline", "Choline", 92, "VITAMIN_MINERAL", defaultUnitId = mg),
        DefaultNutrientTypeDef("nutrient-fluoride", "fluoride", "Fluoride", 93, "VITAMIN_MINERAL", defaultUnitId = mg),
        DefaultNutrientTypeDef("nutrient-vitamin-a-beta-carotene", "vitamin_a_beta_carotene", "Vitamin A (as beta-carotene)", 94, "VITAMIN_MINERAL", defaultUnitId = mcg),
        DefaultNutrientTypeDef("nutrient-calories-saturated-fat", "calories_from_saturated_fat", "Calories from Saturated Fat", 15, "CORE", defaultUnitId = ENERGY_UNIT_ID)
    )

    val Provenance = listOf(
        DefaultNutritionProvenanceDef(USER_PROVENANCE_ID, "USER", "User"),
        DefaultNutritionProvenanceDef(OPEN_FOOD_FACTS_PROVENANCE_ID, "OPEN_FOOD_FACTS", "Open Food Facts"),
        DefaultNutritionProvenanceDef("provenance-usda-fdc", "USDA_FOODDATA_CENTRAL", "USDA FoodData Central"),
        DefaultNutritionProvenanceDef(BUILT_IN_PROVENANCE_ID, "BUILT_IN", "Built-in data")
    )

    val PortionLabels = listOf(
        "Serving", "Each", "Slice", "Piece", "Package", "Container", "Bar", "Cup", "Bottle", "Can", "100 g",
        "Scoop", "Tablespoon", "Teaspoon", "Whole", "Box", "Jar", "Packet", "Stick", "Clove",
        "Carton", "Cube", "Small", "Medium", "Large", "Extra Large", "Mashed", "Pot", "Leaf", "Head"
    ).distinct()

    val DailyValues = listOf(
        DefaultNutrientDailyValueDef("dv-total-fat-us-2016", "nutrient-total-fat", 78.0, g),
        DefaultNutrientDailyValueDef("dv-saturated-fat-us-2016", "nutrient-saturated-fat", 20.0, g),
        DefaultNutrientDailyValueDef("dv-cholesterol-us-2016", "nutrient-cholesterol", 300.0, mg),
        DefaultNutrientDailyValueDef("dv-sodium-us-2016", "nutrient-sodium", 2300.0, mg),
        DefaultNutrientDailyValueDef("dv-total-carbohydrate-us-2016", "nutrient-total-carbohydrate", 275.0, g),
        DefaultNutrientDailyValueDef("dv-dietary-fiber-us-2016", "nutrient-dietary-fiber", 28.0, g),
        DefaultNutrientDailyValueDef("dv-added-sugars-us-2016", "nutrient-added-sugars", 50.0, g),
        DefaultNutrientDailyValueDef("dv-protein-us-2016", "nutrient-protein", 50.0, g),
        DefaultNutrientDailyValueDef("dv-vitamin-d-us-2016", "nutrient-vitamin-d", 20.0, mcg),
        DefaultNutrientDailyValueDef("dv-calcium-us-2016", "nutrient-calcium", 1300.0, mg),
        DefaultNutrientDailyValueDef("dv-iron-us-2016", "nutrient-iron", 18.0, mg),
        DefaultNutrientDailyValueDef("dv-potassium-us-2016", "nutrient-potassium", 4700.0, mg),
        DefaultNutrientDailyValueDef("dv-vitamin-a-us-2016", "nutrient-vitamin-a", 900.0, mcgRae),
        DefaultNutrientDailyValueDef("dv-vitamin-c-us-2016", "nutrient-vitamin-c", 90.0, mg),
        DefaultNutrientDailyValueDef("dv-vitamin-e-us-2016", "nutrient-vitamin-e", 15.0, mg),
        DefaultNutrientDailyValueDef("dv-vitamin-k-us-2016", "nutrient-vitamin-k", 120.0, mcg),
        DefaultNutrientDailyValueDef("dv-thiamin-us-2016", "nutrient-thiamin", 1.2, mg),
        DefaultNutrientDailyValueDef("dv-riboflavin-us-2016", "nutrient-riboflavin", 1.3, mg),
        DefaultNutrientDailyValueDef("dv-niacin-us-2016", "nutrient-niacin", 16.0, mgNe),
        DefaultNutrientDailyValueDef("dv-vitamin-b6-us-2016", "nutrient-vitamin-b6", 1.7, mg),
        DefaultNutrientDailyValueDef("dv-folate-us-2016", "nutrient-folate", 400.0, mcgDfe),
        DefaultNutrientDailyValueDef("dv-vitamin-b12-us-2016", "nutrient-vitamin-b12", 2.4, mcg),
        DefaultNutrientDailyValueDef("dv-biotin-us-2016", "nutrient-biotin", 30.0, mcg),
        DefaultNutrientDailyValueDef("dv-pantothenic-acid-us-2016", "nutrient-pantothenic-acid", 5.0, mg),
        DefaultNutrientDailyValueDef("dv-phosphorus-us-2016", "nutrient-phosphorus", 1250.0, mg),
        DefaultNutrientDailyValueDef("dv-iodine-us-2016", "nutrient-iodine", 150.0, mcg),
        DefaultNutrientDailyValueDef("dv-magnesium-us-2016", "nutrient-magnesium", 420.0, mg),
        DefaultNutrientDailyValueDef("dv-zinc-us-2016", "nutrient-zinc", 11.0, mg),
        DefaultNutrientDailyValueDef("dv-selenium-us-2016", "nutrient-selenium", 55.0, mcg),
        DefaultNutrientDailyValueDef("dv-copper-us-2016", "nutrient-copper", 0.9, mg),
        DefaultNutrientDailyValueDef("dv-manganese-us-2016", "nutrient-manganese", 2.3, mg),
        DefaultNutrientDailyValueDef("dv-chromium-us-2016", "nutrient-chromium", 35.0, mcg),
        DefaultNutrientDailyValueDef("dv-molybdenum-us-2016", "nutrient-molybdenum", 45.0, mcg),
        DefaultNutrientDailyValueDef("dv-chloride-us-2016", "nutrient-chloride", 2300.0, mg),
        DefaultNutrientDailyValueDef("dv-choline-us-2016", "nutrient-choline", 550.0, mg)
    )

    fun ensureSeedData(database: Database) {
        Units.forEach { unit ->
            if (database.nutrientUnitQueries.selectById(unit.id).executeAsOneOrNull() == null) {
                database.nutrientUnitQueries.insert(unit.id, unit.code, unit.name, unit.abbreviation)
            }
        }
        Provenance.forEach { source ->
            if (database.nutritionProvenanceQueries.selectById(source.id).executeAsOneOrNull() == null) {
                database.nutritionProvenanceQueries.insert(source.id, source.code, source.name)
            }
        }
        Types.forEach { type ->
            if (database.nutrientTypeQueries.selectById(type.id).executeAsOneOrNull() == null) {
                database.nutrientTypeQueries.insert(
                    type.id,
                    type.code,
                    type.name,
                    type.displayOrder,
                    type.displayGroup,
                    type.parentTypeId,
                    type.defaultUnitId
                )
            }
        }
        DailyValues.forEach { value ->
            if (database.nutrientDailyValueQueries.selectByNutrientTypeId(value.nutrientTypeId)
                    .executeAsList().none { it.standardVersion == FDA_DV_STANDARD }
            ) {
                database.nutrientDailyValueQueries.insert(
                    value.id,
                    value.nutrientTypeId,
                    value.referenceValue,
                    value.nutrientUnitId,
                    FDA_DV_STANDARD
                )
            }
        }
        PortionLabels.forEach { label ->
            val id = "portion-label-${label.lowercase().replace(' ', '-')}"
            if (database.portionLabelQueries.selectAll().executeAsList().none { it.label == label }) {
                database.portionLabelQueries.insert(id, label)
            }
        }
    }
}