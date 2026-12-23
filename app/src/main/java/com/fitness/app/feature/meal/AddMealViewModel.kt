package com.fitness.app.feature.meal

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.fitness.core.AppContainer
import com.fitness.core.model.MealEntry
import com.fitness.core.model.MealItem
import com.fitness.core.model.SavedItem
import com.fitness.core.model.SavedMeal
import com.fitness.core.repository.ItemLineParser
import com.fitness.core.repository.asQuickAdd
import com.fitness.core.repository.MealPatterns
import com.fitness.core.repository.knownSumIfComplete
import com.fitness.core.repository.Portion
import com.fitness.core.repository.PortionResolver
import com.fitness.core.repository.SavedItemExtractor
import com.fitness.core.repository.SavedSuggestion
import com.fitness.core.repository.SavedSuggestions
import com.fitness.core.repository.SavedUse
import com.fitness.core.repository.mergeMealItems
import com.fitness.core.repository.SavedMealMatcher
import com.fitness.core.repository.toMealItem
import com.fitness.core.util.DateTimes
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.LocalDate
import java.util.UUID

/**
 * Drives one meal entry from free text to a saved row.
 *
 * Input → (clarify → answer)* → editable preview → save. The preview is always
 * shown before anything is written, so an AI estimate never lands in the log
 * without the user seeing it.
 */
/**
 * One food being typed, and the saved entry it was matched to.
 *
 * [picked] decides *which* food; the text decides *how much*. Watermelon saved
 * at 100 g must not force 100 g onto someone who ate 50 — the saved figures are
 * a measurement of the food, not a decision about the portion.
 */
data class MealLine(
    val key: String = UUID.randomUUID().toString(),
    val text: String = "",
    val picked: SavedSuggestion? = null,
)

class AddMealViewModel(
    private val container: AppContainer,
) : ViewModel() {

    private val userId = container.currentUserId.orEmpty()

    private val _state = MutableStateFlow(AddMealState())
    val state: StateFlow<AddMealState> = _state.asStateFlow()

    /**
     * Kept warm so [parse] can recognise an already-measured meal without a
     * round trip. Failing to load them is not an error — it just means every
     * entry goes to the AI, which is what used to happen anyway.
     */
    private val savedMeals = MutableStateFlow<List<SavedMeal>>(emptyList())

    /**
     * Same idea as [savedMeals], for items recognised *inside* a sentence.
     * Also exposed publicly — this is the list the "add from saved items"
     * picker in the preview shows.
     */
    private val _savedItems = MutableStateFlow<List<SavedItem>>(emptyList())
    val savedItems: StateFlow<List<SavedItem>> = _savedItems.asStateFlow()

    /**
     * Cached because [save] has to record uses before the screen pops, and a
     * suspending profile read there would race the navigation.
     */
    private var familyId: String? = null

    /**
     * Eight weeks of entries, for the pattern engine.
     *
     * Point-in-time rather than a live listener: this screen is open for a
     * minute at a time, and a standing subscription over two months of history
     * for every meal composed would cost far more than it returns.
     */
    private val history = MutableStateFlow<List<MealEntry>>(emptyList())

    /**
     * What to offer next, recomputed on every change rather than once.
     *
     * With nothing in the meal yet the question is "what do you eat at this
     * hour". Once something is in it the better question is "what goes with
     * that" — and the answer moves as each row is added, which is why this is
     * derived from [state] instead of being computed when the screen opened.
     */
    val suggestions: StateFlow<List<SavedSuggestion>> =
        combine(_state, history, savedMeals, _savedItems) { current, entries, meals, items ->
            if (entries.isEmpty()) return@combine emptyList()
            val already = current.items.map { it.name }.toSet()

            val names = if (current.items.isEmpty()) {
                val minute = LocalTime.now().let { it.hour * 60 + it.minute }
                MealPatterns.atTimeOfDay(entries, minute, limit = 8).map { it.name }
            } else {
                // Anchored on the last row added: it is the one the user is
                // still thinking about, and pairing against the whole meal
                // would keep re-offering what the first row implies.
                MealPatterns.goesWith(entries, current.items.last().name, exclude = already, limit = 8)
                    .map { it.name }
            }

            val byName = (meals.map { it.asQuickAdd() } + items.map { it.asQuickAdd() })
                .associateBy { SavedSuggestions.sameNameKey(it.name) }

            names.mapNotNull { name -> byName[SavedSuggestions.sameNameKey(name)] }
                .filterNot { it.name in already }
                .map { entry ->
                    SavedSuggestion(
                        id = entry.id,
                        isMeal = entry.isMeal,
                        name = entry.name,
                        calories = entry.calories,
                        proteinG = entry.proteinG,
                        defaultQuantity = null,
                        defaultUnit = null,
                    )
                }
                .take(4)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    init {
        viewModelScope.launch {
            // Read once when the screen opens; the suggestions above then move
            // with what is typed rather than with what Firestore is doing.
            history.value = runCatching {
                container.meals
                    .observeRange(userId, LocalDate.now().minusDays(55), LocalDate.now())
                    .first()
            }.getOrDefault(emptyList())
        }
        viewModelScope.launch {
            val familyId = runCatching { container.profiles.get(userId)?.familyId }.getOrNull()
            this@AddMealViewModel.familyId = familyId
            container.savedMeals.observeAll(familyId, userId)
                .catch { }
                .collect { savedMeals.value = it }
        }
        viewModelScope.launch {
            val familyId = runCatching { container.profiles.get(userId)?.familyId }.getOrNull()
            container.savedItems.observeAll(familyId, userId)
                .catch { }
                .collect { _savedItems.value = it }
        }
    }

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
                    savedUses = listOf(SavedUse(meal.id, true, meal.name)),
                    source = MealEntry.SOURCE_SAVED,
                )
            }
        }
    }

    /**
     * Opens a fresh meal already holding one saved item — what tapping a row on
     * the saved-items screen does. Deliberately stops at the editable preview
     * rather than logging straight away: an item is a piece of a meal, so the
     * next thing the user usually wants is to add the rest of it.
     */
    fun loadFromSavedItem(savedItemId: String) {
        viewModelScope.launch {
            val familyId = container.profiles.get(userId)?.familyId ?: return@launch
            val item = container.savedItems.get(familyId, savedItemId) ?: return@launch
            // Counted at save, not here: opening the screen is not eating, and
            // the row can still be removed before anything is logged.
            _state.update {
                it.copy(
                    stage = Stage.PREVIEW,
                    items = listOf(item.toMealItem()),
                    savedUses = listOf(SavedUse(item.id, false, item.name)),
                    source = MealEntry.SOURCE_SAVED,
                )
            }
        }
    }

    fun onTextChange(value: String) = _state.update { it.copy(text = value) }

    /**
     * Pasting a whole sentence still works: commas split it across boxes.
     *
     * Without this the new screen would be strictly slower than the old one for
     * anyone who already types "פיתה, ביצה, קפה" in one go.
     */
    fun onLineChange(key: String, value: String) = _state.update { current ->
        val index = current.lines.indexOfFirst { it.key == key }
        if (index < 0) return@update current

        val parts = value.split(",").map { it.trim() }
        val replacement = if (parts.size > 1 && parts.any { it.isNotEmpty() }) {
            parts.filter { it.isNotEmpty() }.map { MealLine(text = it) }
        } else {
            // Editing the text unpicks the match: the pick named the food that
            // was there, and it is not there any more.
            val line = current.lines[index]
            listOf(line.copy(text = value, picked = line.picked?.takeIf { stillNames(it, value) }))
        }

        current.copy(
            lines = current.lines.toMutableList().apply {
                removeAt(index)
                addAll(index, replacement)
            },
            error = null,
        )
    }

    fun pickSuggestion(key: String, suggestion: SavedSuggestion) = _state.update { current ->
        current.copy(
            lines = current.lines.map { line ->
                if (line.key != key) line
                else line.copy(text = withName(line.text, suggestion.name), picked = suggestion)
            },
        )
    }

    fun addLine() = _state.update { it.copy(lines = it.lines + MealLine()) }

    fun removeLine(key: String) = _state.update { current ->
        val remaining = current.lines.filterNot { it.key == key }
        // Never leave the screen with nowhere to type.
        current.copy(lines = remaining.ifEmpty { listOf(MealLine()) })
    }

    /** What to offer under a box, based on the food part of what is typed. */
    fun suggestionsFor(text: String): List<SavedSuggestion> {
        val name = ItemLineParser.parse(text).name
        if (name.isBlank()) return emptyList()
        return SavedSuggestions.forQuery(name, savedMeals.value, _savedItems.value)
    }

    /**
     * True while [text] still names [suggestion] — otherwise the pick is stale.
     *
     * Checked first as a prefix, not by re-parsing the whole line: typing an
     * amount after a picked name — with or without a unit word — is not a
     * rename, but [ItemLineParser.parse] cannot tell that apart from a
     * genuinely unknown "טונה 160"-style number and used to drop the pick the
     * moment a bare quantity landed with nothing after it. See
     * [SavedSuggestions.startsWithName].
     */
    private fun stillNames(suggestion: SavedSuggestion, text: String): Boolean {
        if (SavedSuggestions.startsWithName(text, suggestion.name)) return true
        val typed = ItemLineParser.parse(text).name
        return typed.isNotBlank() && SavedSuggestions.sameName(typed, suggestion.name)
    }

    /** Swaps the food part of [text] for [name], leaving the amount alone. */
    private fun withName(text: String, name: String): String {
        val parsed = ItemLineParser.parse(text)
        val amount = listOfNotNull(
            parsed.quantity?.let { if (it % 1.0 == 0.0) it.toInt().toString() else it.toString() },
            parsed.unit,
        ).joinToString(" ")
        // Trailing space when no amount was typed yet: the caret lands after it
        // and the next keystroke is the number, with no separator to remember.
        if (amount.isBlank()) return "$name "
        return "$name $amount"
    }

    fun setEatenAt(dateTime: LocalDateTime) = _state.update { it.copy(eatenAt = dateTime) }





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

    /**
     * Adds a saved item the user picked by hand — it was never in the text at
     * all. Moves to the composing view so the row is visible immediately, even
     * if nothing has been typed yet.
     */
    /** Adds a suggested food straight into the meal being composed. */
    fun addSuggestion(suggestion: SavedSuggestion) {
        val portion = PortionResolver.resolve(
            name = suggestion.name,
            calories = suggestion.calories,
            proteinG = suggestion.proteinG,
            savedQuantity = suggestion.defaultQuantity,
            savedUnit = suggestion.defaultUnit,
            typedQuantity = null,
            typedUnit = null,
        )
        val item = (portion as? Portion.Resolved)?.item ?: return
        _state.update { current ->
            current.copy(
                stage = Stage.PREVIEW,
                items = current.items + item,
                savedUses = current.savedUses +
                    SavedUse(suggestion.id, suggestion.isMeal, suggestion.name),
                error = null,
            )
        }
    }

    fun addSavedItem(item: SavedItem) = _state.update { current ->
        current.copy(
            stage = Stage.PREVIEW,
            items = current.items + item.toMealItem(),
            savedUses = current.savedUses + SavedUse(item.id, false, item.name),
            error = null,
        )
    }

    /**
     * Saves one row from the current preview as a reusable item, so next time
     * it's typed as part of a longer sentence it won't need the AI at all.
     */
    fun saveItemAsReusable(item: MealItem, name: String) {
        if (userId.isEmpty()) return
        viewModelScope.launch {
            val familyId = container.profiles.get(userId)?.familyId
            if (familyId == null) {
                _state.update { it.copy(error = "צריך להצטרף למשפחה כדי לשמור פריטים") }
                return@launch
            }
            container.savedItems.save(
                familyId = familyId,
                ownerId = userId,
                name = name,
                calories = item.calories,
                proteinG = item.proteinG,
                // Carried across, so a food measured once by the AI does not
                // lose its macros the moment it becomes reusable.
                carbsG = item.carbsG,
                fatG = item.fatG,
                fiberG = item.fiberG,
                defaultQuantity = item.quantity,
                defaultUnit = item.unit.ifBlank { null },
            )
        }
    }

    /** Looks up one row's calories/protein/quantity from just its name. */
    fun fillItemFromAi(index: Int) {
        val name = _state.value.items.getOrNull(index)?.name?.trim()
        if (name.isNullOrEmpty()) return

        _state.update { it.copy(itemFillLoadingIndex = index, error = null) }
        viewModelScope.launch {
            val result = runCatching { container.meals.parse(name) }
            _state.update { current ->
                val filled = result.getOrNull()?.items?.firstOrNull()
                when {
                    result.isFailure -> current.copy(error = "הפענוח נכשל. נסה שוב.")
                    filled == null -> current.copy(
                        error = "לא הצלחתי לזהות את \"$name\". נסה לנסח אחרת או מלא ידנית.",
                    )
                    else -> current.copy(
                        items = current.items.toMutableList().apply { this[index] = filled },
                    )
                }.copy(itemFillLoadingIndex = null)
            }
        }
    }

    /**
     * Turns every filled box into a diary row.
     *
     * Order of preference, and the whole point of the screen: a picked saved
     * food, then an exact name match against the library, and only what is left
     * goes to the AI. Each leftover goes on its own — a single food is what the
     * parser is most accurate on, and the boxes already said where the
     * boundaries are, so the calls run together rather than one after another.
     */
    fun confirmLines() {
        val lines = _state.value.lines.filter { it.text.isNotBlank() }
        if (lines.isEmpty()) return

        _state.update { it.copy(stage = Stage.LOADING, error = null, photoFailed = false) }

        viewModelScope.launch {
            val resolved = mutableListOf<MealItem>()
            val uses = mutableListOf<SavedUse>()
            val unresolved = mutableListOf<String>()

            for (line in lines) {
                val pick = line.picked ?: exactMatch(ItemLineParser.parse(line.text).name)
                if (pick == null) {
                    unresolved += line.text
                    continue
                }

                // Once the food is known — by a pick, or by an exact match
                // against the library — whatever is left in the box is
                // unambiguously the amount. Parsed against the RESOLVED
                // pick's own name, not the line's raw text: that is what lets
                // a bare "50" typed after a pick count as a quantity, where
                // parsing the whole line fresh would read it as part of a
                // still-unknown food's name. See ItemLineParser.amountFor.
                val amount = ItemLineParser.amountFor(line.text, pick.name)
                val item = portionFor(pick, amount.quantity, amount.unit)
                if (item == null) {
                    unresolved += line.text
                } else {
                    resolved += item
                    uses += SavedUse(pick.id, pick.isMeal, pick.name)
                }
            }

            val results = unresolved
                .map { text -> async { text to runCatching { container.meals.parse(text) } } }
                .awaitAll()
            val answers = results.map { (text, result) -> text to result.getOrNull() }
            // A refusal (daily limit, no network) has its own message, and what
            // was typed stays in its box so nothing has to be typed twice.
            val failed = results.filter { it.second.isFailure }
            val failure = failed.firstNotNullOfOrNull { it.second.exceptionOrNull()?.message }

            val aiItems = answers.flatMap { it.second?.items.orEmpty() }
            // A box holds one food, so "how much rice?" is answered by typing
            // the amount into that box — far better than the modal question the
            // old whole-sentence flow had to ask.
            val unclear = answers.filter { it.second?.needsClarification == true }.map { it.first }

            _state.update {
                it.copy(
                    stage = Stage.PREVIEW,
                    items = it.items + resolved + aiItems,
                    savedUses = it.savedUses + uses,
                    lines = failed.map { line -> MealLine(text = line.first) }.ifEmpty { listOf(MealLine()) },
                    recognisedCount = resolved.size,
                    source = if (aiItems.isEmpty()) MealEntry.SOURCE_SAVED else MealEntry.SOURCE_TEXT,
                    notes = "",
                    lowConfidence = answers.any { answer -> answer.second?.lowConfidence == true },
                    error = when {
                        failure != null -> failure
                        unclear.isNotEmpty() ->
                            "צריך פירוט על: ${unclear.joinToString(", ")} — הוסף כמות ונסה שוב"
                        resolved.isEmpty() && aiItems.isEmpty() -> "לא הצלחתי לזהות. נסה לנסח אחרת."
                        else -> null
                    },
                )
            }
        }
    }

    /**
     * Estimates a plate from its photo. Whatever is typed in the boxes goes
     * along as a note ("חצי מנה", "בלי שמן"), and the answer lands in the same
     * editable preview as typed food: nothing is saved without being seen.
     */
    fun analyzePhoto(imageBase64: String) {
        val note = _state.value.lines.map { it.text.trim() }.filter { it.isNotEmpty() }.joinToString(", ")
        _state.update { it.copy(stage = Stage.LOADING, error = null, photoFailed = false) }

        viewModelScope.launch {
            val result = runCatching { container.meals.parsePhoto(imageBase64, note) }
            val parsed = result.getOrNull()
            _state.update { current ->
                if (parsed == null || parsed.items.isEmpty()) {
                    current.copy(
                        stage = if (current.items.isEmpty()) Stage.INPUT else Stage.PREVIEW,
                        photoFailed = true,
                        error = parsed?.question?.takeIf { it.isNotBlank() }
                            ?: result.exceptionOrNull()?.message
                            ?: "לא זיהיתי אוכל בתמונה.",
                    )
                } else {
                    current.copy(
                        stage = Stage.PREVIEW,
                        items = current.items + parsed.items,
                        lines = listOf(MealLine()),
                        source = MealEntry.SOURCE_PHOTO,
                        notes = parsed.notes,
                        lowConfidence = true,
                    )
                }
            }
        }
    }

    fun photoError(message: String) = _state.update { it.copy(error = message, photoFailed = true) }

    /** A saved food whose name is exactly what was typed — no AI, no question. */
    private fun exactMatch(name: String): SavedSuggestion? {
        if (name.isBlank()) return null
        return SavedSuggestions.forQuery(name, savedMeals.value, _savedItems.value, limit = 1)
            .firstOrNull { SavedSuggestions.sameName(it.name, name) }
    }

    /**
     * The portion, learning a unit conversion once if it has to.
     *
     * Null means the food could not be sized — the line falls through to the
     * AI, which is a worse answer than a stored ratio but a better one than a
     * number nobody can see is wrong.
     */
    private suspend fun portionFor(
        pick: SavedSuggestion,
        quantity: Double?,
        unit: String?,
    ): MealItem? {
        val conversions = conversionsFor(pick)

        fun resolve(known: Map<String, Double>) = PortionResolver.resolve(
            name = pick.name,
            calories = pick.calories,
            proteinG = pick.proteinG,
            savedQuantity = pick.defaultQuantity,
            savedUnit = pick.defaultUnit,
            typedQuantity = quantity,
            typedUnit = unit,
            conversions = known,
        )

        return when (val portion = resolve(conversions)) {
            is Portion.Resolved -> portion.item
            is Portion.NeedsConversion -> {
                val factor = runCatching {
                    container.remote.unitConversion(portion.food, portion.typedUnit, portion.savedUnit)
                }.getOrNull() ?: return null

                // Stored on the food, so neither of us is ever asked again.
                familyId?.let {
                    container.remote.recordUnitConversion(
                        it, pick.id, pick.isMeal, portion.typedUnit, factor,
                    )
                }
                (resolve(conversions + (portion.typedUnit to factor)) as? Portion.Resolved)?.item
            }
        }
    }

    private fun conversionsFor(pick: SavedSuggestion): Map<String, Double> =
        if (pick.isMeal) savedMeals.value.firstOrNull { it.id == pick.id }?.unitConversions.orEmpty()
        else _savedItems.value.firstOrNull { it.id == pick.id }?.unitConversions.orEmpty()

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

        // Counted here rather than at match time, so a row the matcher got
        // wrong and the user deleted never ranks the home screen.
        container.savedUsage.record(familyId, items, current.savedUses)

        onSaved()
    }

    fun delete(onDeleted: () -> Unit) {
        val entryId = _state.value.editingEntryId ?: return
        container.meals.deleteEntry(userId, entryId)
        onDeleted()
    }

    /** Saves the current preview as a reusable one-tap meal. */
    fun saveAsSavedMeal(name: String) {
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
                // Only if every row knew its figure — a meal built from three
                // measured foods and one unmeasured one has no honest total.
                carbsG = current.items.knownSumIfComplete { it.carbsG },
                fatG = current.items.knownSumIfComplete { it.fatG },
                fiberG = current.items.knownSumIfComplete { it.fiberG },
            )
        }
    }

    companion object {
        fun factory(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
            initializer { AddMealViewModel(container) }
        }
    }
}

enum class Stage { INPUT, LOADING, PREVIEW }

data class AddMealState(
    val stage: Stage = Stage.INPUT,
    val text: String = "",
    val items: List<MealItem> = emptyList(),
    val notes: String = "",
    val lowConfidence: Boolean = false,
    val eatenAt: LocalDateTime = LocalDateTime.now(),
    val editingEntryId: String? = null,
    val source: String = MealEntry.SOURCE_TEXT,
    val error: String? = null,
    /** The error is about a photo, so "try again" on the typed boxes would do nothing. */
    val photoFailed: Boolean = false,
    val itemFillLoadingIndex: Int? = null,
    /**
     * How many items the last confirm recognised from saved meals/items
     * without asking the AI. Drives the "recognised automatically" note.
     */
    val recognisedCount: Int = 0,
    /**
     * One box per food.
     *
     * Splitting a sentence into foods was the app guessing at something the
     * person typing already knows, and it was where most mis-reads came from.
     * A box per food removes the guess entirely.
     */
    val lines: List<MealLine> = listOf(MealLine()),
    /**
     * Saved documents recognised while composing, waiting to be counted.
     *
     * Held until save because the preview can still lose a row, and a use
     * recorded for food that never reached the diary is worse than none.
     */
    val savedUses: List<SavedUse> = emptyList(),
) {
    val totalCalories: Int get() = items.sumOf { it.calories }
    val totalProtein: Double get() = items.sumOf { it.proteinG }
    val isEditing: Boolean get() = editingEntryId != null
}
