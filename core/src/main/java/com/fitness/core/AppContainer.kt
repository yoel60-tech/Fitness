package com.fitness.core

import com.fitness.core.remote.FirebaseProvider
import com.fitness.core.remote.FirestoreDataSource
import com.fitness.core.repository.MealRepository
import com.fitness.core.repository.MeasurementRepository
import com.fitness.core.repository.ProfileRepository
import com.fitness.core.repository.SavedItemRepository
import com.fitness.core.repository.SavedMealRepository
import com.fitness.core.repository.SavedUsageRepository
import com.fitness.core.repository.TreatDayRepository

/**
 * Hand-rolled DI. The dependency graph is small enough that a Hilt setup would
 * add build complexity without buying anything.
 */
class AppContainer {

    val remote: FirestoreDataSource by lazy { FirestoreDataSource() }
    val workouts by lazy { com.fitness.core.repository.WorkoutRepository() }
    val meals: MealRepository by lazy { MealRepository(remote) }
    val measurements: MeasurementRepository by lazy { MeasurementRepository(remote) }
    val savedMeals: SavedMealRepository by lazy { SavedMealRepository(remote) }
    val savedItems: SavedItemRepository by lazy { SavedItemRepository(remote) }
    val profiles: ProfileRepository by lazy { ProfileRepository(remote) }
    val savedUsage: SavedUsageRepository by lazy { SavedUsageRepository(remote) }
    val treatDays: TreatDayRepository by lazy { TreatDayRepository(remote) }

    val currentUserId: String? get() = FirebaseProvider.currentUserId

    companion object {
        @Volatile
        private var instance: AppContainer? = null

        fun get(): AppContainer =
            instance ?: synchronized(this) { instance ?: AppContainer().also { instance = it } }
    }
}
