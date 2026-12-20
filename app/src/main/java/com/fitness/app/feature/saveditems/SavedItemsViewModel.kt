package com.fitness.app.feature.saveditems

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.fitness.core.AppContainer
import com.fitness.core.model.SavedItem
import java.time.LocalDate
import com.fitness.core.repository.unsavedFrequentFoods
import com.fitness.core.repository.UnsavedFood
import com.fitness.core.model.SavedMeal
import com.fitness.core.model.MealEntry
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/** Mirrors [com.fitness.app.feature.saved.SavedMealsViewModel] — see that class for the shape rationale. */
class SavedItemsViewModel(private val container: AppContainer) : ViewModel() {

    private val uid = container.currentUserId.orEmpty()

    /** Pins are per person, so the row has to know whose screen this is. */
    val currentUserId: String get() = uid

    private val familyId = MutableStateFlow<String?>(null)

    @OptIn(ExperimentalCoroutinesApi::class)
    val items: StateFlow<List<SavedItem>> = familyId
        .flatMapLatest { container.savedItems.observeAll(it, uid) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Everything already saved as a meal, so those are not offered again. */
    @OptIn(ExperimentalCoroutinesApi::class)
    private val meals: StateFlow<List<SavedMeal>> = familyId
        .flatMapLatest { container.savedMeals.observeAll(it, uid) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val history = MutableStateFlow<List<MealEntry>>(emptyList())

    /**
     * Foods the household keeps eating and keeps paying the AI to re-read.
     *
     * Every one of these is the same food parsed over and over, each time
     * possibly landing on slightly different numbers. Saving it once replaces
     * all of that with one measurement — which is what the library is for, and
     * why this is worth putting in front of the user rather than waiting for
     * them to notice.
     *
     * Compared against BOTH collections: something already saved as a meal
     * should not be offered again as an item.
     */
    val suggestedToSave: StateFlow<List<UnsavedFood>> =
        combine(history, items, meals) { entries, savedItems, savedMeals ->
            if (entries.isEmpty()) return@combine emptyList()
            unsavedFrequentFoods(
                entries,
                savedNames = (savedItems.map { it.name } + savedMeals.map { it.name }).toSet(),
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    init {
        viewModelScope.launch {
            familyId.value = container.profiles.get(uid)?.familyId
            history.value = runCatching {
                container.meals
                    .observeRange(uid, LocalDate.now().minusDays(55), LocalDate.now())
                    .first()
            }.getOrDefault(emptyList())
        }
    }

    /** Saves one of the offered foods with the portion it is usually eaten in. */
    fun saveSuggested(food: UnsavedFood, onDone: () -> Unit) {
        val family = familyId.value ?: return
        container.savedItems.save(
            familyId = family,
            ownerId = uid,
            name = food.name,
            calories = food.calories,
            proteinG = food.proteinG,
            carbsG = food.carbsG,
            fatG = food.fatG,
            fiberG = food.fiberG,
            defaultQuantity = food.quantity,
            defaultUnit = food.unit,
        )
        onDone()
    }

    /** Creates a new item, or overwrites [existingId] if editing one. */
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
        container.savedItems.save(
            familyId = family,
            ownerId = uid,
            name = name,
            calories = calories,
            proteinG = proteinG,
            // What the calories and protein above describe — 100 grams, or one
            // unit. Amounts written in free text are read against this.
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
    fun setPinned(item: SavedItem, onDone: (Boolean) -> Unit) {
        val family = familyId.value ?: return
        if (uid.isEmpty()) return
        val pinned = !item.isPinnedBy(uid)
        container.savedItems.setPinned(family, item.id, uid, pinned)
        onDone(pinned)
    }

    fun delete(id: String) {
        familyId.value?.let { container.savedItems.delete(it, id) }
    }

    companion object {
        fun factory(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
            initializer { SavedItemsViewModel(container) }
        }
    }
}
