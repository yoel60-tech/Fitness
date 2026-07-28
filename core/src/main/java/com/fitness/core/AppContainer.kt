package com.fitness.core

import android.content.Context
import com.fitness.core.remote.RemoteDataSource
import com.fitness.core.remote.SupabaseProvider
import com.fitness.core.repository.MealRepository
import com.fitness.core.repository.ProfileRepository
import com.fitness.core.repository.SavedMealRepository

/**
 * Hand-rolled DI. The dependency graph is small enough that a Hilt setup would
 * add build complexity without buying anything.
 */
class AppContainer(context: Context) {

    private val appContext = context.applicationContext

    val remote: RemoteDataSource by lazy { RemoteDataSource() }
    val meals: MealRepository by lazy { MealRepository(appContext, remote) }
    val savedMeals: SavedMealRepository by lazy { SavedMealRepository(appContext, remote) }
    val profiles: ProfileRepository by lazy { ProfileRepository(appContext, remote) }

    val currentUserId: String? get() = SupabaseProvider.currentUserId

    companion object {
        @Volatile
        private var instance: AppContainer? = null

        fun get(context: Context): AppContainer =
            instance ?: synchronized(this) {
                instance ?: AppContainer(context).also { instance = it }
            }
    }
}
