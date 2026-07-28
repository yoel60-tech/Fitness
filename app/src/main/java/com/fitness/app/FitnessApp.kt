package com.fitness.app

import android.app.Application
import com.fitness.core.AppContainer

class FitnessApp : Application() {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer.get(this)
    }
}
