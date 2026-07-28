package com.fitness.app.feature.meal

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.fitness.core.AppContainer
import com.fitness.core.model.MealEntry
import com.fitness.core.model.MealItem
import com.fitness.core.model.ParseTurn
import com.fitness.core.repository.toMealItem
import com.fitness.core.util.DateTimes
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDateTime
import java.util.UUID

/**
 * Drives one meal entry from free text to a saved row.
 *
 * Input → (clarify → answer)* → editable preview → save. The preview is always
 * shown before anything is written, so an AI estimate never lands in the log
 * without the user seeing it.
 */
class AddMealViewModel(
    private val container: AppContainer,
) : ViewModel() {

    private val userId = container.currentUserId.orEmpty()

    private val _state = MutableStateFlow(AddMealState())
    val state: StateFlow<AddMealState> = _state.asStateFlow()

    /** Opens the screen on an existing entry so it can be edited or deleted. */
    fun loadForEdit(entryId: String) {
        viewModelScope.launch {
            val entry = container.meals.getEntry(userId, entryId) ?: return@launch
            _state.update {
                it.copy(
                    stage = Stage.PREVIEW,
                    editingEntryId = entryId,
                    text = entry.rawText,
                    items = entry.items,
                    source = entry.source,
                    eatenAt = DateTimes.toLocalDateTime(DateTimes.toIso(entry.eatenAtMillis)),
                )
            }
        }
    }

    /** One-tap add from the saved-meal list — skips the AI entirely. */
    fun loadFromSavedMeal(savedMealId: String) {
        viewModelScope.launch {
            val familyId = container.profiles.get(userId)?.familyId ?: return@launch
            val meal = container.savedMeals.get(familyId, savedMealId) ?: return@launch
            _state.update {
                it.copy(
                    stage = Stage.PREVIEW,
                    text = meal.name,
                    items = listOf(meal.toMealItem()),
                    source = MealEntry.SOURCE_SAVED,
                )
            }
        }
    }

    fun onTextChange(value: String) = _state.update { it.copy(text = value) }

    fun onAnswerChange(value: String) = _state.update { it.copy(answer = value) }

    fun setEatenAt(dateTime: LocalDateTime) = _state.update { it.copy(eatenAt = dateTime) }

    fun parse() {
        val text = _state.value.text.trim()
        if (text.isEmpty()) return

        _state.update { it.copy(stage = Stage.LOADING, error = null) }
        viewModelScope.launch {
            runCatching { container.meals.parse(text) }
                .onSuccess { response ->
                    if (response.needsClarification) {
                        _state.update {
                            it.copy(
                                stage = Stage.CLARIFY,
                                question = response.question,
                                history = listOf(
                                    ParseTurn("user", text),
                                    ParseTurn("assistant", response.question),
                                ),
                                answer = "",
                            )
                        }
                    } else {
                        _state.update {
                            it.copy(
                                stage = Stage.PREVIEW,
                                items = response.items,
                                notes = response.notes,
                                lowConfidence = response.lowConfidence,
                            )
                        }
                    }
                }
                .onFailure { error ->
                    _state.update {
                        it.copy(stage = Stage.INPUT, error = error.message ?: "הפענוח נכשל")
                    }
                }
        }
    }

    /** Sends the user's answer back with the earlier turns for context. */
    fun submitAnswer() {
        val current = _state.value
        val answer = current.answer.trim()
        if (answer.isEmpty()) return

        _state.update { it.copy(stage = Stage.LOADING, error = null) }
        viewModelScope.launch {
            runCatching { container.meals.parse(answer, current.history) }
                .onSuccess { response ->
                    if (response.needsClarification) {
                        _state.update {
                            it.copy(
                                stage = Stage.CLARIFY,
                                question = response.question,
                                history = it.history + listOf(
                                    ParseTurn("user", answer),
                                    ParseTurn("assistant", response.question),
                                ),
                                answer = "",
                            )
                        }
                    } else {
                        _state.update {
                            it.copy(
                                stage = Stage.PREVIEW,
                                items = response.items,
                                notes = response.notes,
                                lowConfidence = response.lowConfidence,
                            )
                        }
                    }
                }
                .onFailure { error ->
                    _state.update {
                        it.copy(stage = Stage.CLARIFY, error = error.message ?: "הפענוח נכשל")
                    }
                }
        }
    }

    // ---- editing the preview ----

    fun updateItem(index: Int, item: MealItem) = _state.update { current ->
        current.copy(items = current.items.toMutableList().apply { this[index] = item })
    }

    fun removeItem(index: Int) = _state.update { current ->
        current.copy(items = current.items.toMutableList().apply { removeAt(index) })
    }

    fun addBlankItem() = _state.update { current ->
        current.copy(items = current.items + MealItem(name = "", quantity = 1.0, unit = "יחידה"))
    }

    fun save(onSaved: () -> Unit) {
        val current = _state.value
        val items = current.items.filter { it.name.isNotBlank() }
        if (items.isEmpty() || userId.isEmpty()) return

        // The Firestore write is queued locally, so this returns immediately
        // even with no connection.
        container.meals.saveEntry(
            uid = userId,
            eatenAtMillis = DateTimes.toEpochMillis(DateTimes.fromLocalDateTime(current.eatenAt)),
            rawText = current.text.ifBlank { items.joinToString(", ") { it.name } },
            items = items,
            source = current.source,
            entryId = current.editingEntryId ?: UUID.randomUUID().toString(),
        )
        onSaved()
    }

    fun delete(onDeleted: () -> Unit) {
        val entryId = _state.value.editingEntryId ?: return
        container.meals.deleteEntry(userId, entryId)
        onDeleted()
    }

    /** Saves the current preview as a reusable one-tap meal. */
    fun saveAsSavedMeal(name: String, shareWithFamily: Boolean) {
        val current = _state.value
        if (current.items.isEmpty() || userId.isEmpty()) return

        viewModelScope.launch {
            val familyId = container.profiles.get(userId)?.familyId
            if (familyId == null) {
                _state.update { it.copy(error = "צריך להצטרף למשפחה כדי לשמור מנות") }
                return@launch
            }
            container.savedMeals.save(
                familyId = familyId,
                ownerId = userId,
                name = name,
                calories = current.items.sumOf { it.calories },
                proteinG = current.items.sumOf { it.proteinG },
                isShared = shareWithFamily,
            )
        }
    }

    companion object {
        fun factory(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
            initializer { AddMealViewModel(container) }
        }
    }
}

enum class Stage { INPUT, LOADING, CLARIFY, PREVIEW }

data class AddMealState(
    val stage: Stage = Stage.INPUT,
    val text: String = "",
    val question: String = "",
    val answer: String = "",
    val history: List<ParseTurn> = emptyList(),
    val items: List<MealItem> = emptyList(),
    val notes: String = "",
    val lowConfidence: Boolean = false,
    val eatenAt: LocalDateTime = LocalDateTime.now(),
    val editingEntryId: String? = null,
    val source: String = MealEntry.SOURCE_TEXT,
    val error: String? = null,
) {
    val totalCalories: Int get() = items.sumOf { it.calories }
    val totalProtein: Double get() = items.sumOf { it.proteinG }
    val isEditing: Boolean get() = editingEntryId != null
}
