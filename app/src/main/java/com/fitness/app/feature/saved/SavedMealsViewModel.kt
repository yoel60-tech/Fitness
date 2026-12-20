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

    /** Pins are per person, so the row has to know whose screen this is. */
    val currentUserId: String get() = uid

    /**
     * Exposed so the list can tell which rows this user may change — the rules
     * only allow the owner to edit or share a meal.
     */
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

    /**
     * Creates a meal, or overwrites [existingId] when editing one.
     *
     * Saving a meal used to be possible only on the way out of a calculated
     * entry, which meant the only way to record something already known was to
     * log a meal nobody ate and then delete it.
     */
    fun save(
        existingId: String?,
        name: String,
        calories: Int,
        proteinG: Double,
        quantity: Double,
        unit: String,
        category: String?,
        onDone: () -> Unit,
    ) {
        val family = familyId.value ?: return
        if (uid.isEmpty()) return
        container.savedMeals.save(
            familyId = family,
            ownerId = uid,
            name = name,
            calories = calories,
            proteinG = proteinG,
            defaultQuantity = quantity,
            defaultUnit = unit,
            category = category,
            id = existingId ?: java.util.UUID.randomUUID().toString(),
            // Only a first save stamps createdAt, which is what "newest" means.
            isNew = existingId == null,
        )
        onDone()
    }

    /** Holds this at the top of *this* person's home screen, or lets it go. */
    fun setPinned(meal: SavedMeal, onDone: (Boolean) -> Unit) {
        val family = familyId.value ?: return
        if (uid.isEmpty()) return
        val pinned = !meal.isPinnedBy(uid)
        container.savedMeals.setPinned(family, meal.id, uid, pinned)
        onDone(pinned)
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
        // What makes this meal rise in the quick-add row next time.
        familyId.value?.let { container.savedMeals.recordUse(it, meal.id) }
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
