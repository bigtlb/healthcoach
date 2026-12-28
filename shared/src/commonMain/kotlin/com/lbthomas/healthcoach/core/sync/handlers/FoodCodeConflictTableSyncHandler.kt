package com.lbthomas.healthcoach.core.sync.handlers

import com.lbthomas.healthcoach.Database
import com.lbthomas.healthcoach.core.sync.GenericTableSyncHandler
import com.lbthomas.healthcoach.foodjournal.data.FoodCodeConflict

object FoodCodeConflictTableSyncHandler : GenericTableSyncHandler<FoodCodeConflict>("foodCodeConflict") {
    override fun selectAll(database: Database): List<FoodCodeConflict> =
        database.foodCodeConflictQueries.selectAll().executeAsList()

    override fun getId(entity: FoodCodeConflict): String = entity.id
    override fun getUpdatedAt(entity: FoodCodeConflict): Long = entity.updated_at

    override fun insert(database: Database, entity: FoodCodeConflict) {
        database.foodCodeConflictQueries.insert(entity.id, entity.foodItemId, entity.value_, entity.updated_at)
    }

    override fun update(database: Database, entity: FoodCodeConflict) {
        database.foodCodeConflictQueries.delete(entity.id)
        database.foodCodeConflictQueries.insert(entity.id, entity.foodItemId, entity.value_, entity.updated_at)
    }

    override fun delete(database: Database, id: String) {
        database.foodCodeConflictQueries.delete(id)
    }
}