package com.lbthomas.healthcoach.core.sync.handlers

import com.lbthomas.healthcoach.Database
import com.lbthomas.healthcoach.core.sync.GenericTableSyncHandler
import com.lbthomas.healthcoach.foodjournal.data.FoodCode

object FoodCodeTableSyncHandler : GenericTableSyncHandler<FoodCode>("foodCode") {
    override fun selectAll(database: Database): List<FoodCode> =
        database.foodCodeQueries.selectAll().executeAsList()

    override fun getId(entity: FoodCode): String = entity.id
    override fun getUpdatedAt(entity: FoodCode): Long = entity.updated_at

    override fun insert(database: Database, entity: FoodCode) {
        database.foodCodeQueries.insert(entity.id, entity.foodItemId, entity.value_, entity.updated_at)
    }

    override fun update(database: Database, entity: FoodCode) {
        database.foodCodeQueries.update(entity.foodItemId, entity.value_, entity.updated_at, entity.id)
    }

    override fun delete(database: Database, id: String) {
        database.foodCodeQueries.delete(id)
    }
}