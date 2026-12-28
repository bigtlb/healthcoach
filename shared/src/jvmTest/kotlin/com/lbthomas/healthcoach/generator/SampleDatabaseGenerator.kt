package com.lbthomas.healthcoach.generator

import com.lbthomas.healthcoach.Database
import com.lbthomas.healthcoach.core.database.DriverFactory
import com.lbthomas.healthcoach.core.database.createDatabaseForDriver
import com.lbthomas.healthcoach.core.database.createJdbcSqliteDriver
import com.lbthomas.healthcoach.core.enums.MealTime
import com.lbthomas.healthcoach.core.utils.generateUuid
import com.lbthomas.healthcoach.features.foodjournal.data.MealEntryData
import com.lbthomas.healthcoach.features.foodjournal.data.FoodJournalRepository
import kotlinx.datetime.*
import java.io.File
import java.nio.file.Files
import kotlin.random.Random
import kotlin.time.Clock

/**
 * Generates a realistic sample SQLite database (`docs/healthcoach_sample.db`)
 * containing two months of recent health tracking data for a hypothetical 50-year-old male
 * starting at ~260 lbs who is pursuing healthy weight loss with blood pressure tracking
 * and food journaling.
 */
object SampleDatabaseGenerator {

    @JvmStatic
    fun main(args: Array<String>) {
        require(args.size == 1) { "Expected exactly one output database path" }
        generateSampleDatabase(File(args.single()))
    }

    private fun generateSampleDatabase(dbFile: File) {
        dbFile.parentFile?.mkdirs()
        if (dbFile.exists() && !dbFile.delete()) {
            throw IllegalStateException("Could not replace existing sample database at ${dbFile.absolutePath}")
        }

        val seedCacheDirectory = Files.createTempDirectory("healthcoach-sample-seed").toFile()
        val driverFactory = DriverFactory(seedCacheDirectory.absolutePath)
        val driver = createJdbcSqliteDriver("jdbc:sqlite:${dbFile.absolutePath}")
        try {
            val database = createDatabaseForDriver(driver, driverFactory, dbFile.absolutePath)
            generateSampleDatabaseContents(dbFile, database)
        } finally {
            driver.close()
            seedCacheDirectory.deleteRecursively()
        }
    }

    private fun generateSampleDatabaseContents(dbFile: File, database: Database) {
        val foodJournalRepository = FoodJournalRepository(database)

        // Fixed seed keeps the generated patterns reproducible within the rolling date window.
        val random = Random(42)

        val totalDays = 60
        val endDate = Clock.System.todayIn(TimeZone.currentSystemDefault())
        val startDate = endDate.minus(DatePeriod(days = totalDays - 1))

        println("Generating sample dataset from $startDate to $endDate ($totalDays days)...")

        // =========================================================================
        // 1. Sample foods from the bundled catalog
        // =========================================================================
        val sampleFoods = mapOf(
            "black-coffee" to "food-sr-legacy-171890",
            "oatmeal" to "food-sr-legacy-170685",
            "blueberries" to "food-sr-legacy-171711",
            "eggs" to "food-sr-legacy-168787",
            "toast" to "food-sr-legacy-172689",
            "peanut-butter" to "food-sr-legacy-172471",
            "greek-yogurt" to "food-sr-legacy-170914",
            "granola" to "food-sr-legacy-173892",
            "protein-shake" to "food-sr-legacy-173170",
            "chicken-salad" to "food-sr-legacy-168115",
            "chicken-breast" to "food-sr-legacy-171140",
            "balsamic" to "food-sr-legacy-171037",
            "apple" to "food-sr-legacy-174094",
            "banana" to "food-sr-legacy-175082",
            "cheeseburger" to "food-sr-legacy-170691",
            "fries" to "food-sr-legacy-168445",
            "pizza" to "food-sr-legacy-172050",
            "root-beer" to "food-sr-legacy-171871",
            "salmon" to "food-sr-legacy-175167",
            "brown-rice" to "food-sr-legacy-168878",
            "broccoli" to "food-sr-legacy-170379",
            "sirloin" to "food-sr-legacy-172171",
            "potato-side" to "food-sr-legacy-168555",
            "sour-cream" to "food-sr-legacy-173444",
            "ground-turkey" to "food-sr-legacy-172850",
            "pasta" to "food-sr-legacy-172026",
            "marinara" to "food-sr-legacy-171597"
        ).mapValues { (sampleName, foodId) ->
            requireNotNull(foodJournalRepository.getFoodItemById(foodId)) {
                "Sample food '$sampleName' ($foodId) is missing from the bundled catalog seed."
            }
        }

        // =========================================================================
        // 2. Daily Simulation: Weight, Blood Pressure, Meals (60 Days)
        // =========================================================================
        // Target profile: 50yo Male, starts at 261.5 lbs, aims for ~1.25 lb loss/week down to ~251 lbs.
        // Convert to kg (1 lb = 0.45359237 kg)
        val lbsToKg = 0.45359237
        var currentWeightLbs = 261.5

        for (dayIndex in 0 until totalDays) {
            val date = startDate.plus(DatePeriod(days = dayIndex))
            val epochMillis = date.atTime(7, 0).toInstant(TimeZone.UTC).toEpochMilliseconds()
            val dayOfWeek = date.dayOfWeek
            val isWeekend = dayOfWeek == DayOfWeek.SATURDAY || dayOfWeek == DayOfWeek.SUNDAY

            // -------------------------------------------------------------
            // Weight Entry (logged ~85% of days, mostly mornings)
            // -------------------------------------------------------------
            // Daily weight fluctuates (+- 0.4-1.2 lbs for hydration/salt) while trending down ~0.17 lbs/day
            val dailyLoss = 0.175 + (random.nextDouble(-0.35, 0.25))
            currentWeightLbs = (currentWeightLbs - dailyLoss).coerceIn(249.0, 263.0)

            if (random.nextDouble() < 0.88 || dayIndex == 0 || dayIndex == totalDays - 1) {
                val weightKg = (currentWeightLbs * lbsToKg * 10.0).toInt() / 10.0 // round to 0.1 kg
                database.weightEntryQueries.insert(
                    id = generateUuid(),
                    date = date.toString(),
                    weight = weightKg,
                    updated_at = epochMillis
                )
            }

            // -------------------------------------------------------------
            // Blood Pressure Entries (1-2 per day with realistic excursions)
            // -------------------------------------------------------------
            // Base profile for this male: Stage 1 / Elevated (126-135 / 82-88, pulse 70-76)
            // We introduce realistic excursions across the clinical levels:
            // - Normal: relaxed days / post-workout (e.g. 116-120 / 76-79)
            // - Elevated: 121-129 / 78-82
            // - Stage 1: 130-139 / 83-89
            // - Stage 2: 142-152 / 92-98 (e.g. Day 18 stressful meeting, Day 42 high sodium weekend)
            // - Crisis excursion: 164/102 (Day 31 acute stress episode)
            val isHypertensiveCrisisDay = dayIndex == 30 // Mid-point stress excursion
            val isStage2Day = dayIndex in listOf(10, 18, 41, 52)
            val isNormalDay = dayIndex in listOf(7, 14, 21, 28, 35, 48, 56) // restful recovery days

            // Morning BP reading (around 7:30 - 8:30 AM)
            val morningHour = 7 + random.nextInt(2)
            val morningMin = random.nextInt(60)
            val morningTimeStr = "${date}T${morningHour.toString().padStart(2, '0')}:${morningMin.toString().padStart(2, '0')}:00Z"

            val (mSystolic, mDiastolic, mPulse) = when {
                isHypertensiveCrisisDay -> Triple(164 + random.nextInt(4), 102 + random.nextInt(3), 92 + random.nextInt(6))
                isStage2Day -> Triple(145 + random.nextInt(7), 93 + random.nextInt(5), 82 + random.nextInt(6))
                isNormalDay -> Triple(117 + random.nextInt(4), 76 + random.nextInt(4), 66 + random.nextInt(5))
                isWeekend -> Triple(124 + random.nextInt(6), 79 + random.nextInt(5), 70 + random.nextInt(5))
                else -> Triple(128 + random.nextInt(8), 83 + random.nextInt(6), 72 + random.nextInt(6))
            }

            database.bloodPressureEntryQueries.insert(
                id = generateUuid(),
                dateTime = morningTimeStr,
                systolic = mSystolic.toLong(),
                diastolic = mDiastolic.toLong(),
                pulse = mPulse.toLong(),
                updated_at = epochMillis + 1800000L
            )

            // Evening BP reading (~60% of days, around 7:00 - 9:30 PM)
            if (random.nextDouble() < 0.65 || isHypertensiveCrisisDay || isStage2Day) {
                val eveningHour = 19 + random.nextInt(3)
                val eveningMin = random.nextInt(60)
                val eveningTimeStr = "${date}T${eveningHour.toString().padStart(2, '0')}:${eveningMin.toString().padStart(2, '0')}:00Z"

                val (eSystolic, eDiastolic, ePulse) = when {
                    isHypertensiveCrisisDay -> Triple(158 + random.nextInt(5), 98 + random.nextInt(4), 88 + random.nextInt(5))
                    isStage2Day -> Triple(142 + random.nextInt(6), 91 + random.nextInt(5), 80 + random.nextInt(5))
                    isNormalDay -> Triple(119 + random.nextInt(3), 77 + random.nextInt(3), 68 + random.nextInt(4))
                    else -> Triple(mSystolic + random.nextInt(-4, 5), mDiastolic + random.nextInt(-3, 4), mPulse + random.nextInt(-3, 4))
                }

                database.bloodPressureEntryQueries.insert(
                    id = generateUuid(),
                    dateTime = eveningTimeStr,
                    systolic = eSystolic.toLong(),
                    diastolic = eDiastolic.toLong(),
                    pulse = ePulse.toLong(),
                    updated_at = date.atTime(eveningHour, eveningMin).toInstant(TimeZone.UTC).toEpochMilliseconds()
                )
            }

            // -------------------------------------------------------------
            // Food Journal & Meal Entries (Breakfast, Lunch, Dinner, Snacks)
            // -------------------------------------------------------------
            // Helper to log meal snapshot
            fun logMeal(mealTime: MealTime, sampleFoodName: String, portionMultiplier: Double = 1.0) {
                val food = sampleFoods.getValue(sampleFoodName)
                val portion = food.portions.first { it.id == food.defaultPortionId }
                val updatedAt = date.atTime(
                        when (mealTime) {
                            MealTime.BREAKFAST -> 8
                            MealTime.MORNING_SNACK -> 10
                            MealTime.LUNCH -> 12
                            MealTime.MIDDAY_SNACK -> 15
                            MealTime.DINNER -> 18
                            MealTime.EVENING_SNACK -> 21
                        },
                        random.nextInt(60)
                    ).toInstant(TimeZone.UTC).toEpochMilliseconds()
                foodJournalRepository.addMealEntry(
                    MealEntryData(
                        id = generateUuid(),
                        date = date,
                        mealTime = mealTime,
                        foodId = food.id,
                        foodPortionId = portion.id,
                        foodName = food.name,
                        foodDescription = food.description,
                        brand = food.brand,
                        portionLabelSnapshot = portion.label,
                        portionQuantitySnapshot = portion.quantity ?: 1.0,
                        portionMeasureUnitIdSnapshot = portion.foodUnitId,
                        portionMeasureUnitNameSnapshot = portion.foodUnitName,
                        portionMeasureUnitAbbreviationSnapshot = portion.foodUnitAbbreviation,
                        portionMultiplier = portionMultiplier,
                        updatedAt = updatedAt,
                        totalCaloriesSnapshot = 0.0
                    ),
                    updatedAt = updatedAt
                )
            }

            // Breakfast
            logMeal(MealTime.BREAKFAST, "black-coffee", 1.0)
            if (random.nextBoolean()) {
                logMeal(MealTime.BREAKFAST, "oatmeal", 1.5)
                logMeal(MealTime.BREAKFAST, "blueberries", 0.5)
            } else {
                logMeal(MealTime.BREAKFAST, "eggs", 1.0)
                logMeal(MealTime.BREAKFAST, "toast", 2.0)
                logMeal(MealTime.BREAKFAST, "peanut-butter", 0.5)
            }

            // Lunch
            if (isWeekend && random.nextDouble() < 0.4) {
                // Weekend burger excursion
                logMeal(MealTime.LUNCH, "cheeseburger", 1.0)
                logMeal(MealTime.LUNCH, "fries", 1.0)
            } else if (random.nextBoolean()) {
                logMeal(MealTime.LUNCH, "chicken-salad", 1.0)
                logMeal(MealTime.LUNCH, "apple", 1.0)
            } else {
                logMeal(MealTime.LUNCH, "chicken-salad", 1.0)
                logMeal(MealTime.LUNCH, "chicken-breast", 1.0)
                logMeal(MealTime.LUNCH, "balsamic", 1.0)
            }

            // Mid-day Snack / Pre-workout
            if (random.nextDouble() < 0.75) {
                if (random.nextBoolean()) {
                    logMeal(MealTime.MIDDAY_SNACK, "protein-shake", 1.0)
                    logMeal(MealTime.MIDDAY_SNACK, "banana", 1.0)
                } else {
                    logMeal(MealTime.MIDDAY_SNACK, "greek-yogurt", 1.0)
                    logMeal(MealTime.MIDDAY_SNACK, "granola", 0.5)
                }
            }

            // Dinner
            if (isWeekend && random.nextDouble() < 0.5) {
                // Weekend Pizza & Beer night
                logMeal(MealTime.DINNER, "pizza", 2.0)
                logMeal(MealTime.DINNER, "root-beer", 2.0)
            } else {
                val dinnerChoice = random.nextInt(3)
                when (dinnerChoice) {
                    0 -> {
                        logMeal(MealTime.DINNER, "salmon", 1.0)
                        logMeal(MealTime.DINNER, "brown-rice", 1.0)
                        logMeal(MealTime.DINNER, "broccoli", 1.0)
                    }
                    1 -> {
                        logMeal(MealTime.DINNER, "sirloin", 1.0)
                        logMeal(MealTime.DINNER, "potato-side", 1.0)
                        logMeal(MealTime.DINNER, "sour-cream", 0.5)
                        logMeal(MealTime.DINNER, "broccoli", 1.0)
                    }
                    else -> {
                        logMeal(MealTime.DINNER, "ground-turkey", 1.0)
                        logMeal(MealTime.DINNER, "pasta", 1.5)
                        logMeal(MealTime.DINNER, "marinara", 1.0)
                    }
                }
            }

            // Evening Snack (occasional)
            if (random.nextDouble() < 0.35) {
                logMeal(MealTime.EVENING_SNACK, "apple", 1.0)
                logMeal(MealTime.EVENING_SNACK, "peanut-butter", 0.5)
            }
        }

        // =========================================================================
        // 3. Validation & Reporting
        // =========================================================================
        val totalWeights = database.weightEntryQueries.selectAll().executeAsList().size
        val totalBp = database.bloodPressureEntryQueries.selectAll().executeAsList().size
        val totalMeals = database.mealEntryQueries.selectAll().executeAsList().size
        val totalFoodItems = database.foodItemQueries.selectAll().executeAsList().size

        println("Sample database generated successfully at: ${dbFile.absolutePath}")
        println("File size: ${dbFile.length()} bytes")
        println("Records created:")
        println(" - Weight entries: $totalWeights")
        println(" - Blood Pressure entries: $totalBp")
        println(" - Food Library items: $totalFoodItems")
        println(" - Meal entries: $totalMeals")

        check(dbFile.exists()) { "Database file must exist" }
        check(dbFile.length() > 0) { "Database file must not be empty" }
        check(totalWeights >= 45) { "Should have at least 45 weight readings" }
        check(totalBp >= 80) { "Should have at least 80 blood pressure readings" }
        check(totalMeals >= 150) { "Should have at least 150 meal entries" }
        check(totalFoodItems >= 20) { "Should have at least 20 food items" }
    }
}
