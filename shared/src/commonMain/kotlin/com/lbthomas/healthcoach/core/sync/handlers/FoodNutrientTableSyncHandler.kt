package com.lbthomas.healthcoach.core.sync.handlers

import com.lbthomas.healthcoach.Database
import com.lbthomas.healthcoach.core.sync.GenericTableSyncHandler
import com.lbthomas.healthcoach.foodjournal.data.FoodNutrient

object FoodNutrientTableSyncHandler : GenericTableSyncHandler<FoodNutrient>("foodNutrient") {
    override fun selectAll(database: Database): List<FoodNutrient> =
        database.foodNutrientQueries.selectAll().executeAsList()

    override fun getId(entity: FoodNutrient): String = entity.id
    override fun getUpdatedAt(entity: FoodNutrient): Long = entity.updated_at

    override fun canApply(database: Database, entity: FoodNutrient): Boolean =
        database.foodPortionQueries.selectById(entity.foodPortionId).executeAsOneOrNull() != null

    override fun insert(database: Database, entity: FoodNutrient) {
        database.foodNutrientQueries.insert(
            entity.id,
            entity.foodPortionId,
            entity.nutrientTypeId,
            entity.nutrientUnitId,
            entity.value_,
            entity.provenanceId,
            entity.updated_at
        )
    }

    override fun update(database: Database, entity: FoodNutrient) {
        database.foodNutrientQueries.update(
            entity.foodPortionId,
            entity.nutrientTypeId,
            entity.nutrientUnitId,
            entity.value_,
            entity.provenanceId,
            entity.updated_at,
            entity.id
        )
    }

    override fun delete(database: Database, id: String) {
        database.foodNutrientQueries.delete(id)
    }
}