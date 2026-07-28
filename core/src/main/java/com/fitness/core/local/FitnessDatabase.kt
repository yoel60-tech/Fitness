package com.fitness.core.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        MealEntryEntity::class,
        MealItemEntity::class,
        SavedMealEntity::class,
        ProfileEntity::class,
        OutboxEntity::class,
    ],
    version = 1,
    exportSchema = false,
)
abstract class FitnessDatabase : RoomDatabase() {

    abstract fun mealDao(): MealDao
    abstract fun savedMealDao(): SavedMealDao
    abstract fun profileDao(): ProfileDao
    abstract fun outboxDao(): OutboxDao

    companion object {
        @Volatile
        private var instance: FitnessDatabase? = null

        fun get(context: Context): FitnessDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    FitnessDatabase::class.java,
                    "fitness.db",
                ).fallbackToDestructiveMigration().build().also { instance = it }
            }
    }
}
