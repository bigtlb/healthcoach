package com.lbthomas.healthcoach.core.sync.handlers

import com.lbthomas.healthcoach.Database
import com.lbthomas.healthcoach.core.sync.GenericTableSyncHandler
import com.lbthomas.healthcoach.foodjournal.data.FoodPortion

object FoodPortionTableSyncHandler : GenericTableSyncHandler<FoodPortion>("foodPortion") {
    override fun selectAll(database: Database): List<FoodPortion> =
        database.foodPortionQueries.selectAllForSync().executeAsList()

    override fun getId(entity: FoodPortion): String = entity.id
    override fun getUpdatedAt(entity: FoodPortion): Long = entity.updated_at

    override fun canApply(database: Database, entity: FoodPortion): Boolean {
        val dependents = database.foodPortionQueries.selectByBasisPortionId(entity.id).executeAsList()
        if (dependents.any { it.foodItemId != entity.foodItemId || entity.basisPortionId != null }) return false

        val basisPortionId = entity.basisPortionId ?: return entity.multiplier == null
        if (basisPortionId == entity.id || entity.multiplier == null) return false
        val basis = database.foodPortionQueries.selectById(basisPortionId).executeAsOneOrNull() ?: return false
        return basis.foodItemId == entity.foodItemId && basis.basisPortionId == null
    }

    override fun insert(database: Database, entity: FoodPortion) {
        database.foodPortionQueries.insert(
            entity.id,
            entity.foodItemId,
            entity.label,
            entity.quantity,
            entity.foodUnitId,
            entity.basisPortionId,
            entity.multiplier,
            entity.updated_at
        )
    }

    override fun update(database: Database, entity: FoodPortion) {
        database.foodPortionQueries.update(
            entity.foodItemId,
            entity.label,
            entity.quantity,
            entity.foodUnitId,
            entity.basisPortionId,
            entity.multiplier,
            entity.updated_at,
            entity.id
        )
    }

    override fun delete(database: Database, id: String) {
        database.foodPortionQueries.selectByBasisPortionId(id).executeAsList().forEach { derivedPortion ->
            delete(database, derivedPortion.id)
        }
        database.foodPortionQueries.delete(id)
    }
}