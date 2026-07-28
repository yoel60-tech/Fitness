package com.fitness.app.feature.saved

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.fitness.core.AppContainer
import com.fitness.core.model.MealEntry
import com.fitness.core.model.SavedMeal
import com.fitness.core.repository.toMealItem
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SavedMealsViewModel(private val container: AppContainer) : ViewModel() {

    private val uid = container.currentUserId.orEmpty()

    /** Null until the profile loads; saved meals live under the family document. */
    private val familyId = MutableStateFlow<String?>(null)

    @OptIn(ExperimentalCoroutinesApi::class)
    val meals: StateFlow<List<SavedMeal>> = familyId
        .flatMapLatest { container.savedMeals.observeAll(it, uid) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    init {
        viewModelScope.launch {
            familyId.value = container.profiles.get(uid)?.familyId
        }
    }

    fun delete(id: String) {
        familyId.value?.let { container.savedMeals.delete(it, id) }
    }

    /** Logs a saved meal straight to now — no AI call, works offline. */
    fun quickAdd(meal: SavedMeal, onDone: () -> Unit) {
        if (uid.isEmpty()) return
        container.meals.saveEntry(
            uid = uid,
            eatenAtMillis = System.currentTimeMillis(),
            rawText = meal.name,
            items = listOf(meal.toMealItem()),
            source = MealEntry.SOURCE_SAVED,
        )
        onDone()
    }

    fun findByBarcode(value: String, onFound: (SavedMeal?) -> Unit) {
        val family = familyId.value ?: return onFound(null)
        viewModelScope.launch {
            onFound(runCatching { container.savedMeals.findByBarcode(family, value) }.getOrNull())
        }
    }

    companion object {
        fun factory(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
            initializer { SavedMealsViewModel(container) }
        }
    }
}
