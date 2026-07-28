package com.fitness.app

import android.app.Application
import com.fitness.core.AppContainer

class FitnessApp : Application() {

    val container: AppContainer by lazy { AppContainer.get() }
}
