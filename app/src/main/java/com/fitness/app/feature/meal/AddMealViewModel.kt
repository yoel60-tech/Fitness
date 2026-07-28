package com.fitness.app.feature.meal

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.fitness.core.AppContainer
import com.fitness.core.model.ParseTurn
import com.fitness.core.model.ParsedItem
import com.fitness.core.repository.toParsedItem
import com.fitness.core.util.DateTimes
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDateTime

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
            val entry = container.meals.getEntry(entryId) ?: return@launch
            val items = container.meals.itemsFor(entryId).map { it.toParsedItem() }
            _state.update {
                it.copy(
                    stage = Stage.PREVIEW,
                    editingEntryId = entryId,
                    text = entry.rawText.orEmpty(),
                    items = items,
                    eatenAt = DateTimes.toLocalDateTime(DateTimes.toIso(entry.eatenAtMillis)),
                )
            }
        }
    }

    /** One-tap add from the saved-meal list — skips the AI entirely. */
    fun loadFromSavedMeal(savedMealId: String) {
        viewModelScope.launch {
            val meal = container.savedMeals.get(savedMealId) ?: return@launch
            _state.update {
                it.copy(
                    stage = Stage.PREVIEW,
                    text = meal.name,
                    items = listOf(meal.toParsedItem()),
                    source = "saved",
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

    fun updateItem(index: Int, item: ParsedItem) = _state.update { current ->
        current.copy(items = current.items.toMutableList().apply { this[index] = item })
    }

    fun removeItem(index: Int) = _state.update { current ->
        current.copy(items = current.items.toMutableList().apply { removeAt(index) })
    }

    fun addBlankItem() = _state.update { current ->
        current.copy(
            items = current.items + ParsedItem("", 1.0, "יחידה", 0, 0.0, 1.0),
        )
    }

    fun save(onSaved: () -> Unit) {
        val current = _state.value
        if (current.items.isEmpty() || userId.isEmpty()) return

        viewModelScope.launch {
            runCatching {
                container.meals.saveEntry(
                    userId = userId,
                    eatenAtIso = DateTimes.fromLocalDateTime(current.eatenAt),
                    rawText = current.text.ifBlank { current.items.joinToString(", ") { it.name } },
                    items = current.items.filter { it.name.isNotBlank() },
                    source = current.source,
                    entryId = current.editingEntryId ?: java.util.UUID.randomUUID().toString(),
                )
            }
                .onSuccess { onSaved() }
                .onFailure { error ->
                    _state.update { it.copy(error = error.message ?: "השמירה נכשלה") }
                }
        }
    }

    fun delete(onDeleted: () -> Unit) {
        val entryId = _state.value.editingEntryId ?: return
        viewModelScope.launch {
            container.meals.deleteEntry(entryId)
            onDeleted()
        }
    }

    /** Saves the current preview as a reusable one-tap meal. */
    fun saveAsSavedMeal(name: String, shareWithFamily: Boolean) {
        val current = _state.value
        if (current.items.isEmpty() || userId.isEmpty()) return

        viewModelScope.launch {
            val familyId = container.profiles.get(userId)?.familyId
            container.savedMeals.save(
                ownerId = userId,
                familyId = familyId,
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
    val items: List<ParsedItem> = emptyList(),
    val notes: String = "",
    val lowConfidence: Boolean = false,
    val eatenAt: LocalDateTime = LocalDateTime.now(),
    val editingEntryId: String? = null,
    val source: String = "text",
    val error: String? = null,
) {
    val totalCalories: Int get() = items.sumOf { it.calories }
    val totalProtein: Double get() = items.sumOf { it.proteinG }
    val isEditing: Boolean get() = editingEntryId != null
}
