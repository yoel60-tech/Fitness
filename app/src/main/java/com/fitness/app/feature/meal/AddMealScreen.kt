package com.fitness.app.feature.meal

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.HelpOutline
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fitness.app.ui.components.FitnessCard
import com.fitness.app.ui.components.Skeleton
import com.fitness.app.ui.components.UnitField
import com.fitness.app.ui.components.NumberArrows
import com.fitness.core.util.foodQuantityStep
import com.fitness.app.ui.components.MacroValue
import com.fitness.app.ui.components.ValueUnit
import com.fitness.core.repository.SavedSuggestion
import com.fitness.core.repository.carbsTotal
import com.fitness.core.repository.fatTotal
import com.fitness.core.repository.fiberTotal
import com.fitness.app.ui.components.formatCalories
import com.fitness.app.ui.components.formatGrams
import com.fitness.app.ui.theme.FitnessShape
import com.fitness.app.ui.components.AuroraBackground
import com.fitness.app.ui.theme.Space
import com.fitness.app.ui.theme.Tier
import com.fitness.app.ui.theme.fitness
import com.fitness.core.model.MealEntry
import com.fitness.core.model.MealItem
import com.fitness.core.model.SavedItem
import com.fitness.core.repository.scaledTo
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/** Below this, an AI estimate is marked for review rather than shown silently. */
private const val CONFIDENCE_FLOOR = 0.8

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddMealScreen(
    viewModel: AddMealViewModel,
    entryId: String? = null,
    savedMealId: String? = null,
    savedItemId: String? = null,
    onClose: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    LaunchedEffect(entryId, savedMealId, savedItemId) {
        entryId?.let { viewModel.loadForEdit(it) }
        savedMealId?.let { viewModel.loadFromSavedMeal(it) }
        savedItemId?.let { viewModel.loadFromSavedItem(it) }
    }

    AuroraBackground {

    Scaffold(

        containerColor = Color.Transparent,
        // Transparent has no contentColorFor, so it has to be named.
        contentColor = MaterialTheme.colorScheme.onSurface,
        topBar = {
            TopAppBar(
                title = { Text(if (state.isEditing) "עריכת ארוחה" else "הוספת ארוחה") },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Transparent,
                ),
                navigationIcon = {
                    IconButton(onClick = onClose) {
                        Icon(Icons.Default.Close, contentDescription = "סגור")
                    }
                },
                actions = {
                    if (state.isEditing) {
                        IconButton(onClick = { viewModel.delete(onClose) }) {
                            Icon(
                                Icons.Default.Delete,
                                contentDescription = "מחק",
                                tint = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                },
            )
        },
        bottomBar = {
            // The save action is pinned rather than sitting at the end of a long
            // scroll — with four parsed items it was below the fold.
            if (state.items.isNotEmpty()) {
                SaveBar(
                    isEditing = state.isEditing,
                    enabled = state.items.any { it.name.isNotBlank() },
                    onSave = { viewModel.save(onClose) },
                )
            }
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            if (state.stage == Stage.LOADING) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = Space.gutter, vertical = Space.x4),
            ) {
                state.error?.let { raw ->
                    ErrorCard(
                        message = humanize(raw),
                        onRetry = if (state.photoFailed) null else viewModel::confirmLines,
                    )
                    Spacer(Modifier.height(Space.x4))
                }

                // One screen: the composer stays at the top while the meal is
                // built up underneath it, so another item can always be added
                // without going back.
                // `state.isEditing` is still false on the first frame of an
                // edit — loadForEdit/loadFromSavedMeal only reach PREVIEW
                // after a suspending fetch — so the launch arguments, which
                // are known from frame zero, decide whether to grab focus.
                ComposerStage(
                    state = state,
                    viewModel = viewModel,
                    autoFocus = entryId == null && savedMealId == null && savedItemId == null,
                )
            

                if (state.items.isNotEmpty()) {
                    Spacer(Modifier.height(Space.x5))
                    PreviewStage(state, viewModel)
                }

                // Placeholders for the rows about to arrive, so a two-second
                // call doesn't look like nothing happened.
                if (state.stage == Stage.LOADING) {
                    LoadingSkeletons()
                }
            }
        }
    }

}
    }

@Composable
private fun SaveBar(isEditing: Boolean, enabled: Boolean, onSave: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surface) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Space.gutter, vertical = Space.x3),
        ) {
            Button(
                onClick = onSave,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp),
                shape = FitnessShape.button,
                enabled = enabled,
            ) {
                Text(
                    text = if (isEditing) "שמור שינויים" else "שמור ליומן",
                    style = MaterialTheme.typography.labelLarge,
                )
            }
            if (!enabled) {
                Text(
                    text = "הוסף לפחות פריט אחד",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = Space.x1),
                )
            }
        }
    }
}

@Composable
@OptIn(ExperimentalLayoutApi::class)
private fun ComposerStage(
    state: AddMealState,
    viewModel: AddMealViewModel,
    autoFocus: Boolean,
) {
    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val savedItems by viewModel.savedItems.collectAsStateWithLifecycle()
    var showAddSavedItem by remember { mutableStateOf(false) }
    val loading = state.stage == Stage.LOADING

    // Land on the screen ready to type. Never steal focus in edit mode.
    LaunchedEffect(Unit) {
        if (autoFocus && !state.isEditing) {
            focusRequester.requestFocus()
            keyboard?.show()
        }
    }

    Text(
        text = if (state.items.isEmpty()) "מה אכלת?" else "להוסיף עוד?",
        style = MaterialTheme.typography.titleMedium,
    )

    // One box per food. Working out where one food ends and the next begins was
    // the app guessing at something the person typing already knows, and it was
    // where most mis-reads came from.
    state.lines.forEachIndexed { index, line ->
        MealLineRow(
            line = line,
            suggestions = viewModel.suggestionsFor(line.text),
            enabled = !loading,
            canRemove = state.lines.size > 1,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = if (index == 0) Space.x2 else Space.x2)
                .then(if (index == 0) Modifier.focusRequester(focusRequester) else Modifier),
            onChange = { viewModel.onLineChange(line.key, it) },
            onPick = { viewModel.pickSuggestion(line.key, it) },
            onRemove = { viewModel.removeLine(line.key) },
            onSubmit = { viewModel.confirmLines() },
        )
    }

    val offers by viewModel.suggestions.collectAsStateWithLifecycle()
    if (offers.isNotEmpty()) {
        Text(
            // The heading says which question is being answered, because the
            // answer changes: an empty meal is asked about the hour, a started
            // one about what goes with what is already in it.
            text = if (state.items.isEmpty()) "בדרך כלל עכשיו" else "בדרך כלל ביחד עם זה",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = Space.x3, bottom = Space.x1),
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.x2)) {
            offers.forEach { offer ->
                AssistChip(
                    onClick = { viewModel.addSuggestion(offer) },
                    label = { Text(offer.name) },
                    shape = FitnessShape.pill,
                )
            }
        }
    }

    TextButton(
        onClick = viewModel::addLine,
        enabled = !loading,
        modifier = Modifier.padding(top = Space.x1),
    ) {
        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
        Text("הוסף פריט", modifier = Modifier.padding(start = Space.x1))
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = Space.x3),
        horizontalArrangement = Arrangement.spacedBy(Space.x2),
    ) {
        FilledTonalButton(
            onClick = viewModel::confirmLines,
            modifier = Modifier
                .weight(1f)
                .height(52.dp),
            shape = FitnessShape.button,
            enabled = state.lines.any { it.text.isNotBlank() } && !loading,
        ) {
            Text("אישור", style = MaterialTheme.typography.labelLarge)
        }
        // Available from the very first frame, not only after a parse — adding
        // a known item shouldn't require typing anything at all.
        OutlinedButton(
            onClick = { showAddSavedItem = true },
            modifier = Modifier
                .weight(1f)
                .height(52.dp),
            shape = FitnessShape.button,
            enabled = savedItems.isNotEmpty() && !loading,
        ) {
            Icon(
                imageVector = Icons.Outlined.BookmarkBorder,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Text("פריטים שמורים", modifier = Modifier.padding(start = Space.x2))
        }
    }

    PhotoButtons(
        enabled = !loading,
        onPhoto = viewModel::analyzePhoto,
        onError = viewModel::photoError,
    )

    if (showAddSavedItem) {
        AddFromSavedItemsDialog(
            items = savedItems,
            onDismiss = { showAddSavedItem = false },
            onPick = { item ->
                viewModel.addSavedItem(item)
                showAddSavedItem = false
            },
        )
    }
}

/**
 * One food, and what the library thinks it might be.
 *
 * Picking a suggestion settles *which* food; it deliberately leaves the amount
 * alone. Watermelon saved at 100 g must not force 100 g onto someone who ate
 * 50 — so "אבטיח 50 גרם" keeps its 50, and picking only fixes the name.
 */
@Composable
private fun MealLineRow(
    line: MealLine,
    suggestions: List<SavedSuggestion>,
    enabled: Boolean,
    canRemove: Boolean,
    modifier: Modifier = Modifier,
    onChange: (String) -> Unit,
    onPick: (SavedSuggestion) -> Unit,
    onRemove: () -> Unit,
    onSubmit: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    var field by remember(line.key) {
        mutableStateOf(TextFieldValue(line.text, TextRange(line.text.length)))
    }

    // Picking from the list rewrites the box, and the caret has to follow the
    // text rather than stay where it happened to be — the next thing typed is
    // almost always the amount, and it belongs at the end.
    LaunchedEffect(line.text) {
        if (field.text != line.text) {
            field = TextFieldValue(line.text, TextRange(line.text.length))
        }
    }

    Column(modifier = modifier) {
        OutlinedTextField(
            value = field,
            onValueChange = {
                field = it
                onChange(it.text)
            },
            modifier = Modifier
                .fillMaxWidth()
                .onFocusChanged { focused = it.isFocused },
            placeholder = { Text("לדוגמה: אבטיח 50 גרם") },
            shape = FitnessShape.field,
            singleLine = true,
            enabled = enabled,
            leadingIcon = if (line.picked == null) null else {
                {
                    // Says the numbers are the family's own measurement rather
                    // than an estimate — the difference the whole screen is for.
                    Icon(
                        Icons.Outlined.CheckCircle,
                        contentDescription = "מוכר מהפריטים השמורים",
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            },
            trailingIcon = if (!canRemove) null else {
                {
                    IconButton(onClick = onRemove, enabled = enabled) {
                        Icon(Icons.Default.Close, contentDescription = "הסר שורה")
                    }
                }
            },
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Sentences,
                imeAction = ImeAction.Send,
            ),
            keyboardActions = KeyboardActions(onSend = { onSubmit() }),
        )

        // Only while this box has the cursor, and only until something is
        // picked: a list hanging under every box at once is noise.
        if (focused && line.picked == null && suggestions.isNotEmpty()) {
            FitnessCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = Space.x1),
                container = Tier.inset,
            ) {
                Column {
                    suggestions.forEach { suggestion ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onPick(suggestion) }
                                .padding(horizontal = Space.x3, vertical = Space.x2),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = suggestion.name,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            ValueUnit(
                                value = formatCalories(suggestion.calories),
                                unit = "קק״ל",
                                valueStyle = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Showing the shape of the answer while waiting makes a two-second call feel
 * like one. The user's own text stays visible above it.
 */
@Composable
private fun LoadingSkeletons() {
    Text(
        text = "מפענח את מה שכתבת…",
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.padding(top = Space.x5, bottom = Space.x3),
    )
    repeat(2) {
        Skeleton(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = Space.x2)
                .height(72.dp),
            shape = FitnessShape.item,
        )
    }
}

@Composable
private fun PreviewStage(state: AddMealState, viewModel: AddMealViewModel) {
    var showSaveMealDialog by remember { mutableStateOf(false) }
    // Which row's "save as reusable item" dialog is open, if any.
    var savingItemIndex by remember { mutableStateOf<Int?>(null) }

    // Only one row is open at a time; a single item starts open because that
    // usually means the user is correcting something.
    var expandedIndex by remember(state.items.size) {
        mutableIntStateOf(if (state.items.size == 1) 0 else -1)
    }

    // Says why some of these numbers are exact rather than estimated — and,
    // quietly, why they cost nothing.
    if (state.recognisedCount > 0) {
        Row(
            modifier = Modifier.padding(bottom = Space.x2),
            horizontalArrangement = Arrangement.spacedBy(Space.x1),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Outlined.BookmarkBorder,
                contentDescription = null,
                tint = MaterialTheme.fitness.protein,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = if (state.recognisedCount == 1) {
                    "פריט אחד זוהה מהשמורים — הערכים המדויקים שלך, בלי AI"
                } else {
                    "${state.recognisedCount} פריטים זוהו מהשמורים — בלי AI"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.fitness.protein,
            )
        }
    }
    if (state.source == MealEntry.SOURCE_PHOTO || state.source == MealEntry.SOURCE_TEXT) {
        ReportEstimateLink()
    }
    if (state.notes.isNotBlank()) {
        Text(
            text = state.notes,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = Space.x2),
        )
    }
    if (state.lowConfidence) {
        Row(
            modifier = Modifier.padding(bottom = Space.x2),
            horizontalArrangement = Arrangement.spacedBy(Space.x1),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Outlined.HelpOutline,
                contentDescription = null,
                tint = MaterialTheme.fitness.lowConfidence,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = "הערכה גסה — כדאי לבדוק את המסומנים",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.fitness.lowConfidence,
            )
        }
    }

    state.items.forEachIndexed { index, item ->
        EditableItemRow(
            item = item,
            expanded = expandedIndex == index,
            onToggle = { expandedIndex = if (expandedIndex == index) -1 else index },
            onChange = { viewModel.updateItem(index, it) },
            onRemove = { viewModel.removeItem(index) },
            onFillFromAi = { viewModel.fillItemFromAi(index) },
            isFillingFromAi = state.itemFillLoadingIndex == index,
            onSaveAsItem = { savingItemIndex = index },
        )
        Spacer(Modifier.height(Space.x2))
    }

    // The saved-items picker lives in the composer above, so all that's left
    // here is the blank row for something with no saved counterpart.
    TextButton(onClick = viewModel::addBlankItem) {
        Text("+ הוסף פריט ריק")
    }

    TotalsCard(
        state = state,
        onEatenAtChange = viewModel::setEatenAt,
        onSaveAsMeal = { showSaveMealDialog = true },
    )

    // Room for the pinned save bar.
    Spacer(Modifier.height(Space.x4))

    savingItemIndex?.let { index ->
        state.items.getOrNull(index)?.let { item ->
            SaveItemDialog(
                defaultName = item.name,
                onDismiss = { savingItemIndex = null },
                onConfirm = { name ->
                    viewModel.saveItemAsReusable(item, name)
                    savingItemIndex = null
                },
            )
        }
    }

    if (showSaveMealDialog) {
        SaveAsMealDialog(
            defaultName = state.text.take(40),
            onDismiss = { showSaveMealDialog = false },
            onConfirm = { name ->
                viewModel.saveAsSavedMeal(name)
                showSaveMealDialog = false
            },
        )
    }
}

/**
 * Collapsed by default: four items used to mean a 2000dp scroll of identical
 * grey boxes. The collapsed row is what the user scans; the form is what they
 * open when something is wrong.
 */
@Composable
private fun EditableItemRow(
    item: MealItem,
    expanded: Boolean,
    onToggle: () -> Unit,
    onChange: (MealItem) -> Unit,
    onRemove: () -> Unit,
    onFillFromAi: () -> Unit,
    isFillingFromAi: Boolean,
    onSaveAsItem: () -> Unit,
) {
    val uncertain = item.confidence < CONFIDENCE_FLOOR

    // The values a quantity change is measured against. Captured once and then
    // only moved deliberately (when a value is corrected by hand), because
    // re-reading it from `item` on every keystroke is exactly the accumulating
    // rounding that MealItemScaling exists to avoid. Keyed on the name so a row
    // that gets replaced by a different item starts over; that fails safe —
    // a reset anchor just counts from the values as they stand.
    var anchor by remember(item.name) { mutableStateOf(item) }

    FitnessCard(modifier = Modifier.fillMaxWidth(), shape = FitnessShape.item) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggle)
                    .heightIn(min = 72.dp)
                    .padding(horizontal = Space.x4, vertical = Space.x3),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Space.x3),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.name.ifBlank { "פריט חדש" },
                        style = MaterialTheme.typography.bodyLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${formatGrams(item.quantity)} ${item.unit}".trim(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                UncertainValues(uncertain = uncertain) {
                    ValueUnit(value = formatCalories(item.calories), unit = "קק״ל")
                    ValueUnit(value = formatGrams(item.proteinG), unit = "ג׳")
                }

                if (uncertain) {
                    Icon(
                        imageVector = Icons.Outlined.HelpOutline,
                        contentDescription = "הערכה לא ודאית — כדאי לבדוק",
                        tint = MaterialTheme.fitness.lowConfidence,
                        modifier = Modifier.size(16.dp),
                    )
                }

                Icon(
                    imageVector = Icons.Outlined.Edit,
                    contentDescription = if (expanded) "סגור עריכה" else "ערוך פריט",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }

            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically(),
                exit = shrinkVertically(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Tier.inset)
                        .padding(Space.x4),
                ) {
                    OutlinedTextField(
                        value = item.name,
                        onValueChange = { onChange(item.copy(name = it)) },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("מזון") },
                        shape = FitnessShape.field,
                        singleLine = true,
                    )
                    Row(
                        modifier = Modifier.padding(top = Space.x2),
                        horizontalArrangement = Arrangement.spacedBy(Space.x2),
                    ) {
                        NumberField(
                            value = item.quantity,
                            label = "כמות",
                            step = foodQuantityStep(item.unit),
                            modifier = Modifier.weight(1f),
                            // Always measured against the anchor, never against
                            // what is on screen right now — see MealItemScaling.
                            onValueChange = { onChange(item.scaledTo(anchor, it)) },
                        )
                        UnitField(
                            value = item.unit,
                            onValueChange = { onChange(item.copy(unit = it)) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Row(
                        modifier = Modifier.padding(top = Space.x2),
                        horizontalArrangement = Arrangement.spacedBy(Space.x2),
                    ) {
                        // Correcting a value by hand re-anchors, so the next
                        // quantity change builds on the correction instead of
                        // silently undoing it.
                        NumberField(
                            value = item.calories.toDouble(),
                            label = "קלוריות",
                            modifier = Modifier.weight(1f),
                            onValueChange = {
                                val edited = item.copy(calories = it.toInt())
                                anchor = edited
                                onChange(edited)
                            },
                        )
                        NumberField(
                            value = item.proteinG,
                            label = "חלבון (ג')",
                            modifier = Modifier.weight(1f),
                            onValueChange = {
                                val edited = item.copy(proteinG = it)
                                anchor = edited
                                onChange(edited)
                            },
                        )
                    }
                    Row(
                        modifier = Modifier.padding(top = Space.x2),
                        horizontalArrangement = Arrangement.spacedBy(Space.x2),
                    ) {
                        NullableNumberField(
                            value = item.carbsG,
                            label = "פחמימות",
                            modifier = Modifier.weight(1f),
                            onValueChange = { onChange(item.copy(carbsG = it)) },
                        )
                        NullableNumberField(
                            value = item.fatG,
                            label = "שומן",
                            modifier = Modifier.weight(1f),
                            onValueChange = { onChange(item.copy(fatG = it)) },
                        )
                        NullableNumberField(
                            value = item.fiberG,
                            label = "סיבים",
                            modifier = Modifier.weight(1f),
                            onValueChange = { onChange(item.copy(fiberG = it)) },
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = Space.x1),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        // Costs a Claude call, so it stays one deliberate tap
                        // inside the open row. The button holds its place while
                        // loading instead of being swapped for a spinner, which
                        // used to make the row jump.
                        TextButton(
                            onClick = onFillFromAi,
                            enabled = item.name.isNotBlank() && !isFillingFromAi,
                        ) {
                            if (isFillingFromAi) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Outlined.AutoAwesome,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                            Text(
                                text = "מלא ערכים אוטומטית",
                                modifier = Modifier.padding(start = Space.x2),
                            )
                        }
                        Row {
                            // Icon-only, next to the delete button it already
                            // sits beside — "מלא ערכים אוטומטית" is long enough
                            // on its own without a second labelled button.
                            IconButton(
                                onClick = onSaveAsItem,
                                enabled = item.name.isNotBlank(),
                            ) {
                                Icon(
                                    Icons.Outlined.BookmarkBorder,
                                    contentDescription = "שמור כפריט קבוע",
                                )
                            }
                            IconButton(onClick = onRemove) {
                                Icon(
                                    Icons.Default.Delete,
                                    contentDescription = "הסר פריט",
                                    tint = MaterialTheme.colorScheme.error,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * A dotted rule under a value that the model was unsure about. Colour alone
 * would not survive a colour-vision deficiency, so the row also carries a
 * question-mark icon.
 */
@Composable
private fun UncertainValues(uncertain: Boolean, content: @Composable () -> Unit) {
    val markColor = MaterialTheme.fitness.lowConfidence
    Row(
        horizontalArrangement = Arrangement.spacedBy(Space.x3),
        verticalAlignment = Alignment.Bottom,
        modifier = if (!uncertain) {
            Modifier
        } else {
            Modifier
                .drawBehind {
                    val y = size.height - 1.dp.toPx()
                    drawLine(
                        color = markColor,
                        start = Offset(0f, y),
                        end = Offset(size.width, y),
                        strokeWidth = 1.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(
                            floatArrayOf(2.dp.toPx(), 2.dp.toPx())
                        ),
                    )
                }
                .padding(bottom = Space.x1)
        },
    ) {
        content()
    }
}

/**
 * Totals, the eaten-at chip and the bookmark action. Sits directly above the
 * pinned save button so the eye path is totals then save, with nothing between.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TotalsCard(
    state: AddMealState,
    onEatenAtChange: (LocalDateTime) -> Unit,
    onSaveAsMeal: () -> Unit,
) {
    FitnessCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = Space.x3),
        container = Tier.inset,
    ) {
        Column(modifier = Modifier.padding(Space.x4)) {
            val carbs = state.items.carbsTotal()
            val fat = state.items.fatTotal()
            val fiber = state.items.fiberTotal()

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom,
            ) {
                Text("סה\"כ", style = MaterialTheme.typography.titleMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(Space.x4)) {
                    ValueUnit(
                        value = formatCalories(state.totalCalories),
                        unit = "קק״ל",
                        valueStyle = MaterialTheme.typography.titleLarge,
                    )
                    ValueUnit(
                        value = formatGrams(state.totalProtein),
                        unit = "ג׳",
                        valueStyle = MaterialTheme.typography.titleLarge,
                    )
                }
            }

            // A second, quieter row: these are display-only figures with no
            // goal behind them, so they must not compete with the two that do.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = Space.x3),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                MacroValue(carbs, "פחמימות", valueStyle = MaterialTheme.typography.bodyLarge)
                MacroValue(fat, "שומן", valueStyle = MaterialTheme.typography.bodyLarge)
                MacroValue(fiber, "סיבים", valueStyle = MaterialTheme.typography.bodyLarge)
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = Space.x3),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                EatenAtChip(value = state.eatenAt, onChange = onEatenAtChange)
                TextButton(onClick = onSaveAsMeal) {
                    Icon(
                        imageVector = Icons.Outlined.BookmarkBorder,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Text("שמור כמנה", modifier = Modifier.padding(start = Space.x1))
                }
            }
        }
    }
}

/**
 * Date and time of the meal — what makes late entry land on the right day. The
 * user almost never changes it, so it is a chip rather than two full-width
 * buttons above the food itself.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EatenAtChip(value: LocalDateTime, onChange: (LocalDateTime) -> Unit) {
    var menuOpen by remember { mutableStateOf(false) }
    var showDate by remember { mutableStateOf(false) }
    var showTime by remember { mutableStateOf(false) }

    val now = LocalDateTime.now()
    val label = when {
        ChronoUnit.MINUTES.between(value, now) in -5..5 ->
            "עכשיו · ${value.format(DateTimeFormatter.ofPattern("HH:mm"))}"

        value.toLocalDate() == LocalDate.now() ->
            "היום · ${value.format(DateTimeFormatter.ofPattern("HH:mm"))}"

        else -> value.format(DateTimeFormatter.ofPattern("d MMM · HH:mm", Locale("he")))
    }

    Box {
        AssistChip(
            onClick = { menuOpen = true },
            label = { Text(label) },
            shape = FitnessShape.pill,
            leadingIcon = {
                Icon(
                    imageVector = Icons.Outlined.Schedule,
                    contentDescription = null,
                    modifier = Modifier.size(AssistChipDefaults.IconSize),
                )
            },
        )
        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
            DropdownMenuItem(
                text = { Text("תאריך") },
                onClick = { menuOpen = false; showDate = true },
            )
            DropdownMenuItem(
                text = { Text("שעה") },
                onClick = { menuOpen = false; showTime = true },
            )
        }
    }

    if (showDate) {
        val pickerState = rememberDatePickerState(
            initialSelectedDateMillis = value.atZone(ZoneId.systemDefault())
                .toInstant().toEpochMilli(),
        )
        DatePickerDialog(
            onDismissRequest = { showDate = false },
            confirmButton = {
                TextButton(onClick = {
                    pickerState.selectedDateMillis?.let { millis ->
                        val picked = Instant.ofEpochMilli(millis)
                            .atZone(ZoneId.systemDefault()).toLocalDate()
                        onChange(LocalDateTime.of(picked, value.toLocalTime()))
                    }
                    showDate = false
                }) { Text("אישור") }
            },
            dismissButton = {
                TextButton(onClick = { showDate = false }) { Text("ביטול") }
            },
        ) {
            DatePicker(state = pickerState)
        }
    }

    if (showTime) {
        val timeState = rememberTimePickerState(
            initialHour = value.hour,
            initialMinute = value.minute,
            is24Hour = true,
        )
        AlertDialog(
            onDismissRequest = { showTime = false },
            shape = FitnessShape.hero,
            confirmButton = {
                TextButton(onClick = {
                    onChange(value.withHour(timeState.hour).withMinute(timeState.minute))
                    showTime = false
                }) { Text("אישור") }
            },
            dismissButton = {
                TextButton(onClick = { showTime = false }) { Text("ביטול") }
            },
            text = { TimePicker(state = timeState) },
        )
    }
}

/**
 * A number that may legitimately have no value at all.
 *
 * Separate from [NumberField] because clearing this one means "nobody measured
 * it", not "zero" — and a macro field that coerced a blank to 0.0 would write a
 * permanent lie into an entry nothing can later tell apart from a real zero.
 */
@Composable
private fun NullableNumberField(
    value: Double?,
    label: String,
    modifier: Modifier = Modifier,
    onValueChange: (Double?) -> Unit,
) {
    var text by remember(value) {
        val shown = value?.let(::formatGrams).orEmpty()
        mutableStateOf(TextFieldValue(shown, TextRange(shown.length)))
    }
    OutlinedTextField(
        value = text,
        onValueChange = { input ->
            text = input
            val cleaned = input.text.replace(',', '.').trim()
            onValueChange(if (cleaned.isEmpty()) null else cleaned.toDoubleOrNull())
        },
        modifier = modifier.onFocusChanged { state ->
            if (state.isFocused && text.text.isNotEmpty()) {
                text = text.copy(selection = TextRange(0, text.text.length))
            }
        },
        trailingIcon = { NumberArrows(text.text, 1.0) { new ->
            text = TextFieldValue(new, TextRange(new.length)); onValueChange(new.toDoubleOrNull())
        } },
        label = { Text(label) },
        placeholder = { Text("—") },
        shape = FitnessShape.field,
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
    )
}

@Composable
private fun NumberField(
    value: Double,
    label: String,
    step: Double = if (label == "קלוריות") 10.0 else 1.0,
    modifier: Modifier = Modifier,
    onValueChange: (Double) -> Unit,
) {
    // Keeps its own text so a half-typed value like "1." isn't wiped out.
    var text by remember(value) {
        val shown = formatGrams(value)
        mutableStateOf(TextFieldValue(shown, TextRange(shown.length)))
    }
    OutlinedTextField(
        value = text,
        onValueChange = { input ->
            text = input
            input.text.replace(',', '.').toDoubleOrNull()?.let(onValueChange)
        },
        modifier = modifier.onFocusChanged { state ->
            if (state.isFocused && text.text.isNotEmpty()) {
                text = text.copy(selection = TextRange(0, text.text.length))
            }
        },
        trailingIcon = { NumberArrows(text.text, step) { new ->
            text = TextFieldValue(new, TextRange(new.length)); new.toDoubleOrNull()?.let(onValueChange)
        } },
        label = { Text(label) },
        shape = FitnessShape.field,
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
    )
}

@Composable
private fun ErrorCard(message: String, onRetry: (() -> Unit)?) {
    FitnessCard(
        modifier = Modifier.fillMaxWidth(),
        container = MaterialTheme.colorScheme.errorContainer,
    ) {
        Column(modifier = Modifier.padding(Space.x4)) {
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onErrorContainer,
            )
            if (onRetry != null) {
                TextButton(
                    onClick = onRetry,
                    modifier = Modifier.padding(top = Space.x1),
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    ),
                ) {
                    Text("נסה שוב")
                }
            }
        }
    }
}

/**
 * The ViewModel surfaces whatever the failure carried, which for a Functions
 * error is English exception text in a Hebrew UI. Mapping happens here in the
 * UI layer so no ViewModel behaviour changes.
 */
private fun humanize(raw: String): String {
    val lower = raw.lowercase(Locale.US)
    return when {
        "network" in lower || "unavailable" in lower || "timeout" in lower || "offline" in lower ->
            "לא הצלחתי לחשב עכשיו. בדוק חיבור לאינטרנט ונסה שוב."

        "unauthenticated" in lower || "permission" in lower ->
            "אין הרשאה לפעולה הזו. נסה להתחבר מחדש."

        // Messages the app itself wrote are already Hebrew.
        raw.any { it in '֐'..'׿' } -> raw

        else -> "לא הצלחתי לחשב עכשיו. בדוק חיבור לאינטרנט ונסה שוב."
    }
}

@Composable
private fun SaveAsMealDialog(
    defaultName: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var name by remember { mutableStateOf(defaultName) }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = FitnessShape.hero,
        title = { Text("שמירה כמנה קבועה") },
        text = {
            Column {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("שם המנה") },
                    shape = FitnessShape.field,
                    singleLine = true,
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(name) },
                enabled = name.isNotBlank(),
            ) { Text("שמור") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("ביטול") }
        },
    )
}

/** Same shape as [SaveAsMealDialog] — naming one row, not the whole meal. */
@Composable
private fun SaveItemDialog(
    defaultName: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var name by remember { mutableStateOf(defaultName) }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = FitnessShape.hero,
        title = { Text("שמירה כפריט קבוע") },
        text = {
            Column {
                Text(
                    text = "בפעם הבאה שהשם הזה יופיע בתוך משפט, הוא יזוהה אוטומטית " +
                        "בלי לפנות ל-AI.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = Space.x3),
                )
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("שם הפריט") },
                    shape = FitnessShape.field,
                    singleLine = true,
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(name) },
                enabled = name.isNotBlank(),
            ) { Text("שמור") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("ביטול") }
        },
    )
}

/**
 * Asks which saved name a fragment meant, rather than guessing or silently
 * paying for a parse. Every option is something already measured, so picking
 * one is both faster and more accurate than the AI answer behind "משהו אחר".
 */
/** A simple picker for adding a saved item the user didn't type at all. */
@Composable
private fun AddFromSavedItemsDialog(
    items: List<SavedItem>,
    onDismiss: () -> Unit,
    onPick: (SavedItem) -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = FitnessShape.hero,
        title = { Text("הוספה מהפריטים השמורים") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                items.forEach { item ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onPick(item) }
                            .padding(vertical = Space.x3),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(item.name, style = MaterialTheme.typography.bodyLarge)
                        ValueUnit(value = formatCalories(item.calories), unit = "קק״ל")
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("סגור") }
        },
    )
}
