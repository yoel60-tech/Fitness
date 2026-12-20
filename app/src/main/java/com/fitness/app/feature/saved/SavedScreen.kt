package com.fitness.app.feature.saved

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.QrCode
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.RestaurantMenu
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.FilterChip
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fitness.app.feature.saveditems.SavedItemsViewModel
import com.fitness.app.ui.components.FitnessCard
import com.fitness.app.ui.components.IndexRail
import com.fitness.app.ui.components.UnitField
import com.fitness.app.ui.components.NumberArrows
import com.fitness.core.util.foodQuantityStep
import com.fitness.app.ui.components.ValueUnit
import com.fitness.app.ui.theme.Tier
import com.fitness.app.ui.components.formatCalories
import com.fitness.app.ui.components.formatGrams
import com.fitness.app.ui.theme.FitnessShape
import com.fitness.app.ui.components.AuroraBackground
import com.fitness.app.ui.theme.Space
import com.fitness.core.model.SavedEntry
import com.fitness.core.model.SavedItem
import com.fitness.core.repository.FoodCategory
import com.fitness.core.repository.UnsavedFood
import com.fitness.core.repository.inCategory
import com.fitness.core.repository.FoodUnits
import com.fitness.core.model.SavedMeal
import com.fitness.core.repository.SavedArrangement
import com.fitness.core.repository.SavedListOrder
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.coroutines.launch

/** Below this many rows the list fits on a screen and a search box is clutter. */
private const val SEARCH_THRESHOLD = 8

/** Below this the list is short enough to fling; a jump rail would be decoration. */
private const val RAIL_THRESHOLD = 12

private enum class SavedTab(val label: String) {
    MEALS("מנות"),
    ITEMS("פריטים"),
}

/**
 * Everything the household has saved, in one place.
 *
 * Meals and items are two different matching rules (see `SavedMealMatcher` vs
 * `SavedItemExtractor`), but from the user's side they are one question — "what
 * have we already measured?" — so they are two tabs rather than two screens a
 * level apart.
 *
 * Both tabs are ordered by use rather than alphabetically: see [SavedListOrder].
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SavedScreen(
    mealsViewModel: SavedMealsViewModel,
    itemsViewModel: SavedItemsViewModel,
    onBack: () -> Unit,
    onOpenAsMeal: (String) -> Unit,
) {
    val meals by mealsViewModel.meals.collectAsStateWithLifecycle()
    val items by itemsViewModel.items.collectAsStateWithLifecycle()
    val context = LocalContext.current

    var tab by remember { mutableStateOf(SavedTab.MEALS) }
    var query by remember { mutableStateOf("") }
    var shelf by remember { mutableStateOf<FoodCategory?>(null) }

    var editingMeal by remember { mutableStateOf<SavedMeal?>(null) }
    var editingItem by remember { mutableStateOf<SavedItem?>(null) }
    var showAdd by remember { mutableStateOf(false) }
    var qrForMeal by remember { mutableStateOf<SavedMeal?>(null) }
    var confirmDeleteMeal by remember { mutableStateOf<SavedMeal?>(null) }
    var confirmDeleteItem by remember { mutableStateOf<SavedItem?>(null) }

    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    fun announce(message: String) {
        scope.launch { snackbarHostState.showSnackbar(message) }
    }

    val visible = if (tab == SavedTab.MEALS) meals.size else items.size

    AuroraBackground {

    Scaffold(

        containerColor = Color.Transparent,
        // Transparent has no contentColorFor, so it has to be named.
        contentColor = MaterialTheme.colorScheme.onSurface,
        topBar = {
            Column {
                TopAppBar(
                    title = { Text("שמורים") },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = Color.Transparent,
                    ),
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(Icons.Default.ArrowForward, contentDescription = "חזור")
                        }
                    },
                    actions = {
                        // Only meals carry a code, so the scanner is only ever
                        // offered where it can find something.
                        if (tab == SavedTab.MEALS) {
                            IconButton(
                                onClick = {
                                    scanBarcode(context) { value ->
                                        mealsViewModel.findByBarcode(value) { meal ->
                                            if (meal == null) {
                                                announce("לא נמצאה מנה עם הברקוד הזה")
                                            } else {
                                                mealsViewModel.quickAdd(meal) {
                                                    announce("${meal.name} נוספה ליומן")
                                                }
                                            }
                                        }
                                    }
                                },
                            ) {
                                Icon(Icons.Default.QrCodeScanner, contentDescription = "סרוק ברקוד")
                            }
                        }
                    },
                )
                TabRow(selectedTabIndex = tab.ordinal) {
                    SavedTab.entries.forEach { entry ->
                        Tab(
                            selected = tab == entry,
                            onClick = { tab = entry; query = "" },
                            text = { Text(entry.label) },
                        )
                    }
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { showAdd = true },
                icon = { Icon(Icons.Default.Add, contentDescription = null) },
                text = { Text(if (tab == SavedTab.MEALS) "מנה חדשה" else "פריט חדש") },
                shape = FitnessShape.fab,
            )
        },
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            if (visible >= SEARCH_THRESHOLD) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    label = { Text("חיפוש") },
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            IconButton(onClick = { query = "" }) {
                                Icon(Icons.Default.Close, contentDescription = "נקה חיפוש")
                            }
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = Space.gutter, vertical = Space.x2),
                )
            }

            val suggested by itemsViewModel.suggestedToSave.collectAsStateWithLifecycle()
            if (tab == SavedTab.ITEMS && suggested.isNotEmpty() && query.isBlank()) {
                SuggestedToSave(foods = suggested, onSave = { itemsViewModel.saveSuggested(it) {} })
            }

            // Only the shelves that actually hold something. A row offering
            // nine empty categories is longer than the list it shortens.
            val shelves = remember(meals, items, tab) {
                FoodCategory.present(
                    if (tab == SavedTab.MEALS) meals.map { it.category }
                    else items.map { it.category },
                )
            }
            if (shelves.size > 1 && query.isBlank()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = Space.gutter, vertical = Space.x1),
                    horizontalArrangement = Arrangement.spacedBy(Space.x2),
                ) {
                    shelves.forEach { option ->
                        FilterChip(
                            selected = shelf == option,
                            // Tapping the selected one clears the filter, so
                            // there is no separate "all" chip taking up room.
                            onClick = { shelf = if (shelf == option) null else option },
                            label = { Text(option.label) },
                            shape = FitnessShape.pill,
                        )
                    }
                }
            }

            when (tab) {
                SavedTab.MEALS -> {
                    if (meals.isEmpty()) {
                        EmptySaved(
                            icon = Icons.Outlined.BookmarkBorder,
                            title = "אין עדיין מנות קבועות",
                            body = "לחץ \"מנה חדשה\" כדי להזין אחת, או שמור ארוחה " +
                                "שכבר חישבת — ואז אפשר יהיה להוסיף אותה בלחיצה אחת.",
                        )
                    } else {
                        SavedList(
                            // Remembered because arrange() reads the clock: an
                            // unremembered call rebuilds every row on each
                            // recomposition.
                            arrangement = remember(meals, query, shelf) {
                                SavedListOrder.arrange(
                                    meals.inCategory(shelf) { it.category }, query,
                                )
                            },
                            keyOf = { it.id },
                            emptyQuery = query,
                        ) { meal ->
                            SavedMealRow(
                                meal = meal,
                                mealsUid = mealsViewModel.currentUserId,
                                onPin = {
                                    mealsViewModel.setPinned(meal) { pinned ->
                                        announce(
                                            if (pinned) "${meal.name} מוצמדת לעמוד הבית שלך"
                                            else "${meal.name} כבר לא מוצמדת"
                                        )
                                    }
                                },
                                onAdd = {
                                    mealsViewModel.quickAdd(meal) {
                                        announce("${meal.name} נוספה ליומן")
                                    }
                                },
                                onEdit = { editingMeal = meal },
                                onShowQr = { qrForMeal = meal },
                                onDelete = { confirmDeleteMeal = meal },
                            )
                        }
                    }
                }

                SavedTab.ITEMS -> {
                    if (items.isEmpty()) {
                        EmptySaved(
                            icon = Icons.Outlined.RestaurantMenu,
                            title = "אין עדיין פריטים שמורים",
                            body = "פריט הוא רכיב בודד — \"פיתה\", לא ארוחה שלמה. אחרי " +
                                "שנשמר, הוא יזוהה אוטומטית בתוך משפט, בלי AI.",
                        )
                    } else {
                        SavedList(
                            arrangement = remember(items, query, shelf) {
                                SavedListOrder.arrange(
                                    items.inCategory(shelf) { it.category }, query,
                                )
                            },
                            keyOf = { it.id },
                            emptyQuery = query,
                        ) { item ->
                            SavedItemRow(
                                item = item,
                                itemsUid = itemsViewModel.currentUserId,
                                onPin = {
                                    itemsViewModel.setPinned(item) { pinned ->
                                        announce(
                                            if (pinned) "${item.name} מוצמד לעמוד הבית שלך"
                                            else "${item.name} כבר לא מוצמד"
                                        )
                                    }
                                },
                                onOpen = { onOpenAsMeal(item.id) },
                                onEdit = { editingItem = item },
                                onDelete = { confirmDeleteItem = item },
                            )
                        }
                    }
                }
            }
        }
    }

    // ---- dialogs ----

    if (showAdd) {
        val isMeal = tab == SavedTab.MEALS
        SavedEntryDialog(
            title = if (isMeal) "מנה חדשה" else "פריט חדש",
            nameLabel = if (isMeal) "שם המנה" else "שם הפריט",
            initialName = "",
            initialCalories = null,
            initialProtein = null,
            initialQuantity = null,
            initialUnit = if (isMeal) "מנה" else "יחידה",
            initialCategory = null,
            onDismiss = { showAdd = false },
            onConfirm = { name, calories, protein, quantity, unit, category ->
                if (isMeal) {
                    mealsViewModel.save(null, name, calories, protein, quantity, unit, category) {
                        showAdd = false
                        announce("$name נשמרה")
                    }
                } else {
                    itemsViewModel.save(null, name, calories, protein, quantity, unit, category) {
                        showAdd = false
                        announce("$name נשמר")
                    }
                }
            },
        )
    }

    editingMeal?.let { meal ->
        SavedEntryDialog(
            title = "עריכת מנה",
            nameLabel = "שם המנה",
            initialName = meal.name,
            initialCalories = meal.calories,
            initialProtein = meal.proteinG,
            initialQuantity = meal.defaultQuantity,
            initialUnit = meal.defaultUnit ?: "מנה",
            initialCategory = meal.category,
            onDismiss = { editingMeal = null },
            onConfirm = { name, calories, protein, quantity, unit, category ->
                mealsViewModel.save(meal.id, name, calories, protein, quantity, unit, category) {
                    editingMeal = null
                }
            },
        )
    }

    editingItem?.let { item ->
        SavedEntryDialog(
            title = "עריכת פריט",
            nameLabel = "שם הפריט",
            initialName = item.name,
            initialCalories = item.calories,
            initialProtein = item.proteinG,
            initialQuantity = item.defaultQuantity,
            initialUnit = item.defaultUnit ?: "יחידה",
            initialCategory = item.category,
            onDismiss = { editingItem = null },
            onConfirm = { name, calories, protein, quantity, unit, category ->
                itemsViewModel.save(item.id, name, calories, protein, quantity, unit, category) {
                    editingItem = null
                }
            },
        )
    }

    qrForMeal?.let { meal ->
        QrDialog(meal = meal, onDismiss = { qrForMeal = null })
    }

    confirmDeleteMeal?.let { meal ->
        ConfirmDelete(
            name = meal.name,
            body = "המנה תוסר מהרשימה. ארוחות שכבר נרשמו איתה יישארו.",
            onDismiss = { confirmDeleteMeal = null },
            onConfirm = {
                mealsViewModel.delete(meal.id)
                confirmDeleteMeal = null
            },
        )
    }

    confirmDeleteItem?.let { item ->
        ConfirmDelete(
            name = item.name,
            body = "הפריט יוסר מהרשימה. ארוחות שכבר נרשמו איתו יישארו.",
            onDismiss = { confirmDeleteItem = null },
            onConfirm = {
                itemsViewModel.delete(item.id)
                confirmDeleteItem = null
            },
        )
    }
}
    }

// ---- the sectioned list, shared by both tabs ----

private sealed interface Row<out T> {
    data class Header(val title: String) : Row<Nothing>
    data class Entry<T>(val value: T) : Row<T>
}

/**
 * Flattens the sections into rows, and works out what the jump rail offers.
 *
 * The rail indexes the alphabetical tail only — the used sections sit at the
 * top and are reachable by the "⌃" target, so giving each of them a rail letter
 * would just be two ways to reach the same place.
 */
private fun <T : SavedEntry> rowsOf(
    arrangement: SavedArrangement<T>,
): Pair<List<Row<T>>, Pair<List<String>, List<Int>>> {
    val rows = mutableListOf<Row<T>>()
    val labels = mutableListOf<String>()
    val targets = mutableListOf<Int>()

    fun section(title: String, entries: List<T>) {
        if (entries.isEmpty()) return
        if (arrangement.isSectioned) rows += Row.Header(title)
        entries.forEach { rows += Row.Entry(it) }
    }

    section("בשימוש תדיר", arrangement.frequent)
    section("לאחרונה", arrangement.recent)

    if (arrangement.rest.isNotEmpty()) {
        if (arrangement.isSectioned) rows += Row.Header("הכל")
        var lastLetter: Char? = null
        arrangement.rest.forEach { entry ->
            val letter = entry.name.firstOrNull { it.isLetter() }
            if (letter != null && letter != lastLetter) {
                labels += letter.toString()
                targets += rows.size
                lastLetter = letter
            }
            rows += Row.Entry(entry)
        }
    }

    // Only worth a rail once the letters actually outnumber a screenful.
    return if (rows.size >= RAIL_THRESHOLD && labels.size >= 2) {
        rows to (listOf(TOP_LABEL) + labels to listOf(0) + targets)
    } else {
        rows to (emptyList<String>() to emptyList())
    }
}

private const val TOP_LABEL = "⌃"

@Composable
private fun <T : SavedEntry> SavedList(
    arrangement: SavedArrangement<T>,
    keyOf: (T) -> String,
    emptyQuery: String,
    row: @Composable (T) -> Unit,
) {
    if (arrangement.all.isEmpty()) {
        Text(
            text = "לא נמצא מה שחיפשת: \"$emptyQuery\"",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(Space.x8),
        )
        return
    }

    val (rows, rail) = remember(arrangement) { rowsOf(arrangement) }
    val (railLabels, railTargets) = rail
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = Space.gutter,
                // Room for the rail, which floats over this edge.
                end = if (railLabels.isEmpty()) Space.gutter else Space.x8,
                top = Space.x2,
                bottom = 96.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(Space.x2),
        ) {
            itemsIndexed(
                items = rows,
                key = { index, entry ->
                    when (entry) {
                        is Row.Header -> "header-$index"
                        is Row.Entry -> keyOf(entry.value)
                    }
                },
            ) { _, entry ->
                when (entry) {
                    is Row.Header -> GroupHeader(entry.title)
                    is Row.Entry -> row(entry.value)
                }
            }
        }

        if (railLabels.isNotEmpty()) {
            IndexRail(
                labels = railLabels,
                onSelect = { index ->
                    railTargets.getOrNull(index)?.let {
                        scope.launch { listState.scrollToItem(it) }
                    }
                },
                // End resolves to the left edge under RTL, which is where a
                // mirrored index belongs in Hebrew.
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = Space.x1),
            )
        }
    }
}

@Composable
private fun GroupHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .padding(vertical = Space.x2),
    )
}

// ---- rows ----

@Composable
private fun SavedMealRow(
    meal: SavedMeal,
    mealsUid: String,
    onPin: () -> Unit,
    onAdd: () -> Unit,
    onEdit: () -> Unit,
    onShowQr: () -> Unit,
    onDelete: () -> Unit,
) {
    SavedRowShell(
        name = meal.name,
        calories = meal.calories,
        proteinG = meal.proteinG,
        onClick = onAdd,
        pinned = meal.isPinnedBy(mealsUid),
    ) { close ->
        PinMenuItem(meal.isPinnedBy(mealsUid)) { close(); onPin() }
        DropdownMenuItem(
            text = { Text("ערוך") },
            leadingIcon = { Icon(Icons.Outlined.Edit, contentDescription = null) },
            onClick = { close(); onEdit() },
        )
        DropdownMenuItem(
            text = { Text("ברקוד") },
            leadingIcon = { Icon(Icons.Default.QrCode, contentDescription = null) },
            onClick = { close(); onShowQr() },
        )
        DeleteMenuItem { close(); onDelete() }
    }
}

@Composable
private fun SavedItemRow(
    item: SavedItem,
    itemsUid: String,
    onPin: () -> Unit,
    onOpen: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    SavedRowShell(
        name = item.name,
        calories = item.calories,
        proteinG = item.proteinG,
        onClick = onOpen,
        pinned = item.isPinnedBy(itemsUid),
    ) { close ->
        PinMenuItem(item.isPinnedBy(itemsUid)) { close(); onPin() }
        DropdownMenuItem(
            text = { Text("ערוך") },
            leadingIcon = { Icon(Icons.Outlined.Edit, contentDescription = null) },
            onClick = { close(); onEdit() },
        )
        DeleteMenuItem { close(); onDelete() }
    }
}

@Composable
private fun PinMenuItem(pinned: Boolean, onClick: () -> Unit) {
    DropdownMenuItem(
        text = { Text(if (pinned) "בטל הצמדה" else "הצמד לעמוד הבית שלי") },
        leadingIcon = {
            Icon(
                if (pinned) Icons.Filled.PushPin else Icons.Outlined.PushPin,
                contentDescription = null,
            )
        },
        onClick = onClick,
    )
}

@Composable
private fun DeleteMenuItem(onClick: () -> Unit) {
    DropdownMenuItem(
        text = { Text("מחק", color = MaterialTheme.colorScheme.error) },
        leadingIcon = {
            Icon(
                Icons.Outlined.DeleteOutline,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error,
            )
        },
        onClick = onClick,
    )
}

/**
 * The card both row types share. The overflow menu is never gated on who saved
 * the entry: the list belongs to the household, and hiding it on the other
 * member's rows meant nobody could tidy up anything they had not typed.
 */
@Composable
private fun SavedRowShell(
    name: String,
    calories: Int,
    proteinG: Double,
    onClick: () -> Unit,
    pinned: Boolean,
    menu: @Composable (close: () -> Unit) -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }

    FitnessCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .heightIn(min = 72.dp)
                .padding(start = Space.x4, end = Space.x1, top = Space.x3, bottom = Space.x3),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Space.x2),
        ) {
            if (pinned) {
                Icon(
                    imageVector = Icons.Filled.PushPin,
                    contentDescription = "מוצמד לעמוד הבית שלך",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp),
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = name,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(Space.x3),
                    modifier = Modifier.padding(top = 2.dp),
                ) {
                    ValueUnit(
                        value = formatCalories(calories),
                        unit = "קק״ל",
                        valueStyle = MaterialTheme.typography.bodySmall,
                        valueColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    ValueUnit(
                        value = formatGrams(proteinG),
                        unit = "ג׳",
                        valueStyle = MaterialTheme.typography.bodySmall,
                        valueColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Box {
                IconButton(onClick = { menuOpen = true }) {
                    Icon(Icons.Default.MoreVert, contentDescription = "עוד פעולות")
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    menu { menuOpen = false }
                }
            }
        }
    }
}

// ---- shared dialogs ----

@Composable
private fun EmptySaved(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    body: String,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = Space.x8),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.outlineVariant,
            modifier = Modifier.size(48.dp),
        )
        Text(
            text = title,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = Space.x3),
        )
        Text(
            text = body,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = Space.x2),
        )
    }
}

@Composable
private fun ConfirmDelete(
    name: String,
    body: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = FitnessShape.hero,
        title = { Text("למחוק את \"$name\"?") },
        text = { Text(body) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text("מחק", color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("ביטול") } },
    )
}

/**
 * Creating or editing either kind of saved entry — they hold the same fields,
 * so they get the same form.
 *
 * The quantity and unit are what the calories and protein *describe*: 100 grams
 * of rice, or one pita. Amounts written in free text are read against that base
 * (see `SavedItemExtractor`), which is why a blank falls back to one whole unit
 * rather than to zero.
 */
@Composable
private fun SavedEntryDialog(
    title: String,
    nameLabel: String,
    initialName: String,
    initialCalories: Int?,
    initialProtein: Double?,
    initialQuantity: Double?,
    initialUnit: String,
    initialCategory: String?,
    onDismiss: () -> Unit,
    onConfirm: (
        name: String,
        calories: Int,
        proteinG: Double,
        quantity: Double,
        unit: String,
        category: String?,
    ) -> Unit,
) {
    var category by remember { mutableStateOf(FoodCategory.byId(initialCategory)) }
    var categoryOpen by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf(initialName) }
    var calories by remember { mutableStateOf(initialCalories?.toString().orEmpty()) }
    var protein by remember { mutableStateOf(initialProtein?.let(::formatGrams).orEmpty()) }
    var quantity by remember { mutableStateOf(formatGrams(initialQuantity ?: 1.0)) }
    var unit by remember { mutableStateOf(initialUnit) }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = FitnessShape.hero,
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(nameLabel) },
                    shape = FitnessShape.field,
                    singleLine = true,
                )
                Text(
                    text = "הערכים הם עבור הכמות שתגדיר כאן — למשל 100 גרם, או יחידה אחת.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = Space.x2),
                )
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = Space.x2),
                    horizontalArrangement = Arrangement.spacedBy(Space.x2),
                ) {
                    OutlinedTextField(
                        trailingIcon = { NumberArrows(quantity,foodQuantityStep(unit)) { quantity = it } },
                        value = quantity,
                        onValueChange = {
                            quantity = it.replace(',', '.').filter { c -> c.isDigit() || c == '.' }
                        },
                        modifier = Modifier.weight(1f),
                        label = { Text("כמות") },
                        shape = FitnessShape.field,
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    )
                    UnitField(
                        value = unit,
                        onValueChange = { unit = it },
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = Space.x2),
                    horizontalArrangement = Arrangement.spacedBy(Space.x2),
                ) {
                    OutlinedTextField(
                        trailingIcon = { NumberArrows(calories,10.0) { calories = it } },
                        value = calories,
                        onValueChange = { calories = it.filter(Char::isDigit) },
                        modifier = Modifier.weight(1f),
                        label = { Text("קלוריות") },
                        shape = FitnessShape.field,
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    )
                    OutlinedTextField(
                        trailingIcon = { NumberArrows(protein,1.0) { protein = it } },
                        value = protein,
                        onValueChange = {
                            protein = it.replace(',', '.').filter { c -> c.isDigit() || c == '.' }
                        },
                        modifier = Modifier.weight(1f),
                        label = { Text("חלבון (ג')") },
                        shape = FitnessShape.field,
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    )
                }

                Box(modifier = Modifier.padding(top = Space.x2)) {
                    OutlinedButton(
                        onClick = { categoryOpen = true },
                        modifier = Modifier.fillMaxWidth(),
                        shape = FitnessShape.field,
                    ) { Text("קטגוריה: ${category.label}") }

                    DropdownMenu(
                        expanded = categoryOpen,
                        onDismissRequest = { categoryOpen = false },
                    ) {
                        FoodCategory.entries.forEach { option ->
                            DropdownMenuItem(
                                text = { Text(option.label) },
                                onClick = {
                                    category = option
                                    categoryOpen = false
                                },
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onConfirm(
                        name.trim(),
                        calories.toIntOrNull() ?: 0,
                        protein.toDoubleOrNull() ?: 0.0,
                        quantity.toDoubleOrNull()?.takeIf { it > 0.0 } ?: 1.0,
                        FoodUnits.canonical(unit).ifBlank { "יחידה" },
                        category.takeIf { it != FoodCategory.UNSORTED }?.id,
                    )
                },
                enabled = name.isNotBlank(),
            ) { Text("שמור") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("ביטול") } },
    )
}

@Composable
private fun QrDialog(meal: SavedMeal, onDismiss: () -> Unit) {
    // Encodes the meal's own code when it has one, otherwise its document id —
    // SavedMealRepository.findByBarcode resolves either.
    val bitmap = remember(meal.id) { generateQr(meal.barcode ?: meal.id) }
    val context = LocalContext.current

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = FitnessShape.hero,
        title = { Text(meal.name) },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                bitmap?.let {
                    // White padding inside the clip keeps the code scannable in
                    // dark mode, where the dialog surface is nearly black.
                    Box(
                        modifier = Modifier
                            .clip(FitnessShape.item)
                            .background(androidx.compose.ui.graphics.Color.White)
                            .padding(Space.x3),
                    ) {
                        Image(
                            bitmap = it.asImageBitmap(),
                            contentDescription = "ברקוד המנה",
                            modifier = Modifier.size(200.dp),
                        )
                    }
                }
                Text(
                    text = "הדפס, הדבק על האריזה, וסרוק כדי להוסיף את המנה בלחיצה. " +
                        "המדבקה נושאת גם את השם והערכים, כדי שאפשר יהיה לזהות אותה בלי לסרוק.",
                    style = MaterialTheme.typography.bodySmall,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = Space.x3),
                )
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(Space.x1)) {
                TextButton(
                    onClick = {
                        bitmap?.let {
                            QrLabel.print(
                                context,
                                QrLabel.render(
                                    it, meal.name, meal.calories, meal.proteinG,
                                    meal.defaultQuantity, meal.defaultUnit,
                                ),
                                meal.name,
                            )
                        }
                    },
                    enabled = bitmap != null,
                ) { Text("הדפס") }
                TextButton(
                    onClick = {
                        bitmap?.let {
                            QrLabel.share(
                                context,
                                QrLabel.render(
                                    it, meal.name, meal.calories, meal.proteinG,
                                    meal.defaultQuantity, meal.defaultUnit,
                                ),
                                meal.name,
                            )
                        }
                    },
                    enabled = bitmap != null,
                ) { Text("שתף") }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("סגור") } },
    )
}

private fun generateQr(content: String, size: Int = 512): Bitmap? = runCatching {
    val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, size, size)
    Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).apply {
        for (x in 0 until size) {
            for (y in 0 until size) {
                setPixel(
                    x,
                    y,
                    if (matrix[x, y]) android.graphics.Color.BLACK else android.graphics.Color.WHITE,
                )
            }
        }
    }
}.getOrNull()

/**
 * Play Services' code scanner — a single call, no camera permission and no
 * CameraX wiring on our side.
 */
private fun scanBarcode(context: Context, onResult: (String) -> Unit) {
    val options = GmsBarcodeScannerOptions.Builder()
        .setBarcodeFormats(
            Barcode.FORMAT_QR_CODE,
            Barcode.FORMAT_EAN_13,
        )
        .build()

    GmsBarcodeScanning.getClient(context, options)
        .startScan()
        .addOnSuccessListener { barcode -> barcode.rawValue?.let(onResult) }
}

/**
 * Foods eaten again and again that were never saved.
 *
 * Each one is the same food sent to the AI over and over, each time possibly
 * coming back with slightly different numbers. Saving it once ends both the
 * cost and the drift — worth interrupting the list for, but only with a row
 * that can be acted on in one tap and ignored just as easily.
 */
@Composable
private fun SuggestedToSave(foods: List<UnsavedFood>, onSave: (UnsavedFood) -> Unit) {
    FitnessCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Space.gutter, vertical = Space.x2),
        container = Tier.inset,
    ) {
        Column(modifier = Modifier.padding(Space.x4)) {
            Text("כדאי לשמור", style = MaterialTheme.typography.titleSmall)
            Text(
                text = "אלה חוזרים אצלכם הרבה ולא שמורים — כל פעם הם נשלחים ל-AI מחדש.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = Space.x2),
            )

            foods.forEach { food ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = Space.x1),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(food.name, style = MaterialTheme.typography.bodyMedium)
                        Text(
                            text = "${food.occurrences} פעמים",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    ValueUnit(
                        value = formatCalories(food.calories),
                        unit = "קק״ל",
                        valueStyle = MaterialTheme.typography.bodySmall,
                    )
                    TextButton(onClick = { onSave(food) }) { Text("שמור") }
                }
            }
        }
    }
}
