package com.fitness.app.feature.workouts

import androidx.activity.compose.BackHandler
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.ui.Alignment
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fitness.app.ui.components.AuroraBackground
import com.fitness.app.ui.components.ChartSeries
import com.fitness.app.ui.components.MultiLineChart
import com.fitness.app.ui.components.SelectAllTextField
import com.fitness.core.model.*
import com.fitness.core.repository.WeightProgression
import com.fitness.core.repository.weightProgression
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.time.format.DateTimeFormatter

private fun number(value: Double?): String = value?.let {
    if (it == it.toLong().toDouble()) it.toLong().toString() else it.toString()
}.orEmpty()
private fun setText(set: StrengthSet): String = if (set.weightKg == null) "${set.reps} חזרות · ללא משקל נוסף"
    else "${number(set.weightKg)} ק״ג × ${set.reps} חזרות"
private fun dateText(date: String): String = runCatching {
    LocalDate.parse(date).format(DateTimeFormatter.ofPattern("dd/MM/yyyy"))
}.getOrDefault(date)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WorkoutsScreen(viewModel: WorkoutsViewModel, onBack: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    if (state.analyticsOpen) {
        TrainingAnalyticsScreen(state, viewModel::closeAnalytics, viewModel::analyticsRange, viewModel::retry) {
            viewModel.closeAnalytics(); viewModel.open(it)
        }
        return
    }
    val listState = rememberLazyListState()
    var showFinishedSets by rememberSaveable(state.selected?.id, state.selected?.finishedAt) { mutableStateOf(false) }
    LaunchedEffect(state.selected?.id, state.selected?.finishedAt, state.selectedPlan?.id, state.progressExercise?.id) {
        listState.scrollToItem(0)
    }
    val snackbar = remember { SnackbarHostState() }
    var activityDialog by rememberSaveable { mutableStateOf<String?>(null) }
    var picker by rememberSaveable { mutableStateOf(false) }
    var nameAction by rememberSaveable { mutableStateOf<String?>(null) }
    var deleteAction by rememberSaveable { mutableStateOf(false) }
    var renameExerciseId by rememberSaveable { mutableStateOf<String?>(null) }
    var ruleExerciseId by rememberSaveable { mutableStateOf<String?>(null) }
    val back = {
        when {
            state.progressExercise != null -> viewModel.closeProgress()
            state.selected != null || state.selectedPlan != null -> viewModel.close()
            else -> onBack()
        }
    }
    BackHandler(state.selected != null || state.selectedPlan != null || state.progressExercise != null) { back() }
    LaunchedEffect(state.message) {
        state.message?.let { snackbar.showSnackbar(it); viewModel.dismissMessage() }
    }
    AuroraBackground {
        Scaffold(
            containerColor = Color.Transparent,
            contentColor = MaterialTheme.colorScheme.onSurface,
            snackbarHost = { SnackbarHost(snackbar) },
            bottomBar = {
                state.selected?.takeIf { it.finishedAt == null && state.progressExercise == null }?.let { workout ->
                    if (workout.restUntil != null) Box(Modifier.navigationBarsPadding().padding(8.dp)) {
                        RestTimer(workout.restUntil, onAdd = { viewModel.timer(30) }, onStop = { viewModel.timer(null) })
                    }
                }
            },
            topBar = { TopAppBar(title = { Text(when {
                state.progressExercise != null -> state.progressExercise!!.let { viewModel.exerciseName(it.id, it.name) }
                state.selectedPlan != null -> "עריכת תוכנית"
                state.selected != null -> state.selected!!.name
                else -> "האימונים שלי"
            }) }, navigationIcon = { TextButton(onClick = { back() }) { Text("חזרה") } },
                actions = { TextButton(onClick = viewModel::retry) { Text("רענן") } }) },
        ) { padding ->
            LazyColumn(Modifier.fillMaxSize().padding(padding).imePadding(),
                state = listState, contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (state.pending) item { Text("נשמר במכשיר · ממתין לסנכרון", style = MaterialTheme.typography.labelMedium) }
                else if (state.fromCache) item { Text("מוצגים הנתונים הזמינים במכשיר", style = MaterialTheme.typography.labelMedium) }
                when {
                    state.progressExercise != null -> {
                        val exercise = state.progressExercise!!.let { it.copy(name = viewModel.exerciseName(it.id, it.name)) }
                        item { ProgressCharts(exercise, state.progress) { viewModel.closeProgress(); viewModel.open(it) } }
                        items(state.progress.filter { it.finishedAt != null }.sortedByDescending { it.date }, key = { it.id }) { workout ->
                            WorkoutCard(workout, onClick = { viewModel.closeProgress(); viewModel.open(workout) }) {
                                workout.exercises.filter { it.exerciseId == exercise.id }.flatMap { it.sets }.forEach { Text(setText(it)) }
                            }
                        }
                        if (state.canLoadMoreProgress) item { TextButton(onClick = viewModel::moreProgress) { Text("טען אימונים קודמים נוספים") } }
                    }
                    state.selected?.activityType?.let { it != "strength" } == true -> {
                        item { ActivityWorkoutCard(state.selected!!, onEdit = { activityDialog = state.selected!!.activityType },
                            onDelete = { deleteAction = true }) }
                    }
                    state.selectedPlan != null || state.selected != null -> {
                        val plan = state.selectedPlan
                        val workout = state.selected
                        val exercises = plan?.exercises ?: workout!!.exercises
                        item {
                            Text(plan?.name ?: "${dateText(workout!!.date)} · ${workout.setCount} סטים",
                                style = MaterialTheme.typography.titleLarge)
                            if (plan != null) Text("התוכנית היא נקודת פתיחה. אפשר לשנות כל אימון בנפרד.")
                            Row {
                                TextButton(onClick = { nameAction = if (plan != null) "renamePlan" else "rename" }) { Text("שינוי שם") }
                                if (workout != null) TextButton(onClick = { nameAction = "date" }) { Text("שינוי תאריך") }
                                TextButton(onClick = { deleteAction = true }) { Text("מחיקה") }
                            }
                        }
                        if (workout?.finishedAt != null) item {
                            WorkoutRecapCard(workout, state, onRetry = viewModel::retry)
                            OutlinedButton(onClick = { showFinishedSets = !showFinishedSets }, modifier = Modifier.fillMaxWidth()) {
                                Text(if (showFinishedSets) "סגור את פירוט הסטים" else "פירוט הסטים ועריכת האימון")
                            }
                        }
                        if (workout?.finishedAt == null || showFinishedSets) {
                        items(exercises, key = { it.id }) { exercise ->
                            val catalog = state.exercises.find { it.id == exercise.exerciseId }
                            val hint = if (plan != null || workout?.finishedAt == null) weightProgression(exercise.exerciseId,
                                state.recentByExercise[exercise.exerciseId].orEmpty(), catalog?.progressionRule ?: "all",
                                exercise.sets.mapNotNull { it.weightKg }.maxOrNull()) else null
                            ExerciseCard(exercise.copy(name = viewModel.exerciseName(exercise.exerciseId, exercise.name)), plan != null, workout?.finishedAt == null,
                                hint = hint, cachedHint = exercise.exerciseId in state.recentCached,
                                rule = catalog?.progressionRule ?: "all",
                                onRename = { renameExerciseId = exercise.exerciseId },
                                onRule = { ruleExerciseId = exercise.exerciseId },
                                previous = viewModel.previousSets(exercise.exerciseId).drop(exercises.takeWhile { it.id != exercise.id }
                                    .filter { it.exerciseId == exercise.exerciseId }.sumOf { it.sets.size }),
                                previousMessage = when {
                                    exercise.exerciseId in state.recapErrors -> "לא ניתן לטעון את הסט המקביל"
                                    workout != null && exercise.exerciseId !in state.recapHistory -> "טוען את הסט המקביל…"
                                    exercise.exerciseId in state.recapCached -> "אין סט מקביל בנתונים שבמכשיר"
                                    else -> "אין סט מקביל באימון הקודם"
                                },
                                onSave = { id, weight, reps -> if (plan != null) viewModel.prescription(exercise.id, weight, reps)
                                    else viewModel.saveSet(exercise.id, id, weight, reps) },
                                onDeleteSet = { viewModel.deleteSet(exercise.id, it) },
                                onRemove = { viewModel.removeExercise(exercise.id) },
                                onMove = { viewModel.moveExercise(exercise.id, it) },
                                onRest = { viewModel.restSeconds(exercise.id, it) },
                                onTarget = { viewModel.targetSets(exercise.id, it) },
                                onStartRest = { viewModel.startRest(exercise.restSeconds) },
                                onProgress = { viewModel.progress(state.exercises.find { it.id == exercise.exerciseId }
                                    ?: StrengthExercise(id = exercise.exerciseId, name = exercise.name)) })
                        }
                        item { OutlinedButton(onClick = { picker = true }, modifier = Modifier.fillMaxWidth()) { Text("＋ הוסף תרגיל") } }
                        if (workout != null) {
                            if (workout.finishedAt == null) item {
                                Button(onClick = viewModel::finish, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) { Text("סיום אימון") }
                            }
                            item {
                                TextButton(onClick = { nameAction = "savePlan" }) { Text("שמור את הרכב האימון כתוכנית חדשה") }
                                if (workout.planId != null) TextButton(onClick = { nameAction = "updatePlan" }) { Text("עדכן גם את התוכנית המקורית") }
                                TextButton(onClick = viewModel::retrySave) { Text("שמור שוב אם הסנכרון נכשל") }
                            }
                        }
                        }
                    }
                    else -> {
                        item {
                            OutlinedButton(onClick = viewModel::openAnalytics, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
                                Text("התקדמות וניתוח · אימונים ומדדי גוף")
                            }
                        }
                        item { WorkoutRotationCard(state, viewModel::assignCycle, viewModel::retry) { viewModel.start(plan = it) } }
                        item {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(onClick = { viewModel.clearVideo(); activityDialog = "youtube" }, modifier = Modifier.weight(1f)) { Text("אימון YouTube") }
                                OutlinedButton(onClick = { viewModel.clearVideo(); activityDialog = "walking" }, modifier = Modifier.weight(1f)) { Text("תיעוד הליכה") }
                            }
                        }
                        items(state.active, key = { "active-${it.id}" }) { workout ->
                            Button(onClick = { viewModel.open(workout) }, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
                                Text("המשך ${workout.name} · ${workout.setCount} סטים")
                            }
                        }
                        item {
                            Button(onClick = { viewModel.start() }, enabled = state.loaded && state.activeLoaded,
                                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) { Text("התחל אימון חופשי") }
                        }
                        item { Section("התוכניות שלי") }
                        items(state.plans, key = { "plan-${it.id}" }) { plan ->
                            Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(16.dp)) {
                                Text(plan.name, style = MaterialTheme.typography.titleMedium)
                                Text(plan.exercises.joinToString(" · ") { viewModel.exerciseName(it.exerciseId, it.name) }.ifBlank { "אפשר להוסיף תרגילים" })
                                Row {
                                    Button(onClick = { viewModel.start(plan = plan) }, enabled = state.loaded && state.activeLoaded) { Text("התחל") }
                                    TextButton(onClick = { viewModel.editPlan(plan) }) { Text("עריכה") }
                                }
                            } }
                        }
                        item { OutlinedButton(onClick = { nameAction = "newPlan" }) { Text("＋ תוכנית חדשה") } }
                        if (state.exercises.isNotEmpty()) item { Section("התרגילים שלי") }
                        items(state.exercises, key = { "catalog-${it.id}" }) { exercise ->
                            val currentLoad = state.active.flatMap { it.exercises }.filter { it.exerciseId == exercise.id }
                                .flatMap { it.sets }.mapNotNull { it.weightKg }.maxOrNull()
                            val hint = weightProgression(exercise.id, state.recentByExercise[exercise.id].orEmpty(), exercise.progressionRule, currentLoad)
                            Column {
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    TextButton(onClick = { viewModel.progress(exercise) }, modifier = Modifier.weight(1f)) { Text(exercise.name) }
                                    IconButton(onClick = { renameExerciseId = exercise.id }) { Icon(Icons.Outlined.Edit, contentDescription = "שינוי שם ${exercise.name}") }
                                    TextButton(onClick = { ruleExerciseId = exercise.id }) { Text("כלל 15") }
                                }
                                hint?.let { ProgressionHint(it, exercise.progressionRule, exercise.id in state.recentCached) }
                            }
                        }
                        item { Section("אימונים קודמים") }
                        if (!state.loaded || !state.activeLoaded) item { Text("טוען אימונים…"); TextButton(onClick = viewModel::retry) { Text("נסה שוב") } }
                        if (state.loaded && state.history.none { it.finishedAt != null }) item { Text("האימונים שתסיים יופיעו כאן עם כל הסטים שביצעת.") }
                        items(state.history.filter { it.finishedAt != null }, key = { "history-${it.id}" }) { workout ->
                            WorkoutCard(workout, onClick = { viewModel.open(workout) }) {
                                if (workout.activityType == "strength") TextButton(onClick = { viewModel.start(previous = workout) }) { Text("חזור על האימון") }
                            }
                        }
                        if (state.canLoadMore) item { TextButton(onClick = viewModel::moreHistory) { Text("טען אימונים קודמים נוספים") } }
                    }
                }
                item { Spacer(Modifier.height(24.dp)) }
            }
        }
    }
    activityDialog?.let { type ->
        ActivityWorkoutDialog(type, state.selected?.takeIf { it.activityType == type }, state,
            onLookup = viewModel::lookupVideo,
            onDismiss = { activityDialog = null; viewModel.clearVideo() },
            onSave = { name, minutes, distance, url, date, initial ->
                if (viewModel.saveActivity(type, name, minutes, distance, url, date, initial)) {
                    activityDialog = null; viewModel.clearVideo(); true
                } else false
            })
    }
    renameExerciseId?.let { id ->
        val exercise = state.exercises.find { it.id == id }
        if (exercise != null) RenameExerciseDialog(exercise.name, onDismiss = { renameExerciseId = null }) { name ->
            if (viewModel.renameExercise(id, name)) { renameExerciseId = null; true } else false
        }
    }
    ruleExerciseId?.let { id ->
        val exercise = state.exercises.find { it.id == id }
        if (exercise != null) AlertDialog(onDismissRequest = { ruleExerciseId = null }, title = { Text("כלל העלאת משקל · ${exercise.name}") },
            text = { Column {
                Text("15 חזרות ומעלה בשלושת האימונים האחרונים שבהם בוצע התרגיל, באותו משקל חיצוני. אימונים פתוחים אינם נספרים.")
                listOf("all" to "בכל הסטים (כולל סטי חימום שנרשמו)", "any" to "לפחות בסט אחד בכל אימון").forEach { (rule, label) ->
                    Row(Modifier.fillMaxWidth().clickable { viewModel.progressionRule(id, rule) }, verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(exercise.progressionRule == rule, onClick = { viewModel.progressionRule(id, rule) }); Text(label)
                    }
                }
                Text("משקל ריק אינו מפעיל המלצה להעלאת משקל. שינוי הכלל נשמר לתרגיל הזה.", style = MaterialTheme.typography.bodySmall)
            } }, confirmButton = { TextButton(onClick = { ruleExerciseId = null }) { Text("סגור") } })
    }
    if (picker) ExercisePicker(state.exercises,
        onSelect = { viewModel.addExercise(it); picker = false },
        onCreate = { name, kind, rest -> viewModel.createExercise(name, kind, rest); picker = false }, onDismiss = { picker = false })
    if (nameAction != null) {
        val action = nameAction!!
        val initial = when (action) {
            "date" -> state.selected?.date.orEmpty()
            "renamePlan" -> state.selectedPlan?.name.orEmpty()
            "newPlan" -> ""
            else -> state.selected?.name.orEmpty()
        }
        TextDialog(title = when (action) {
            "date" -> "תאריך האימון (YYYY-MM-DD)"
            "updatePlan" -> "עדכון התוכנית לאימונים הבאים"
            else -> "שם האימון או התוכנית"
        }, initial = initial, onDismiss = { nameAction = null }) { text ->
            when (action) {
                "newPlan" -> viewModel.createPlan(text)
                "renamePlan" -> viewModel.renamePlan(text)
                "rename" -> viewModel.renameWorkout(text)
                "date" -> viewModel.updateDate(text)
                else -> viewModel.saveAsPlan(text, action == "updatePlan")
            }
            nameAction = null
        }
    }
    if (deleteAction) AlertDialog(onDismissRequest = { deleteAction = false }, title = { Text("למחוק?") },
        text = { Text(if (state.selectedPlan != null) "התוכנית תימחק. אימונים שכבר בוצעו יישארו בהיסטוריה." else "האימון וכל הסטים שבו יימחקו.") },
        confirmButton = { TextButton(onClick = { if (state.selectedPlan != null) viewModel.deletePlan() else viewModel.deleteWorkout(); deleteAction = false }) { Text("מחק") } },
        dismissButton = { TextButton(onClick = { deleteAction = false }) { Text("ביטול") } })
}

@Composable private fun Section(text: String) { Text(text, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 12.dp)) }

@Composable
private fun WorkoutCard(workout: StrengthWorkout, onClick: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Card(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(workout.name, style = MaterialTheme.typography.titleMedium)
            Text("${dateText(workout.date)} · " + if (workout.activityType == "strength") "${workout.setCount} סטים" else
                "${number(workout.durationMinutes)} דקות${workout.distanceKm?.let { " · ${number(it)} ק״מ" }.orEmpty()}")
            content()
        }
    }
}

@Composable
private fun RestTimer(deadline: Long?, onAdd: () -> Unit, onStop: () -> Unit) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val haptic = LocalHapticFeedback.current
    LaunchedEffect(deadline) {
        now = System.currentTimeMillis()
        val wasRunning = deadline != null && deadline > now
        while (deadline != null && now < deadline) { delay(250); now = System.currentTimeMillis() }
        if (wasRunning) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
    }
    if (deadline != null) {
        val seconds = ((deadline - now + 999) / 1000).coerceAtLeast(0)
        Card(Modifier.fillMaxWidth()) { Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(if (seconds == 0L) "המנוחה הסתיימה" else "מנוחה  ${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}",
                Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
            TextButton(onClick = onAdd) { Text("＋30") }
            TextButton(onClick = onStop) { Text("דלג") }
        } }
    }
}

@Composable
private fun ExerciseCard(item: WorkoutExercise, planMode: Boolean, active: Boolean,
    hint: WeightProgression?, cachedHint: Boolean, rule: String, onRename: () -> Unit, onRule: () -> Unit,
    previous: List<StrengthSet>, previousMessage: String,
    onSave: (String?, String, String) -> Boolean, onDeleteSet: (String) -> Unit,
    onRemove: () -> Unit, onMove: (Int) -> Unit, onRest: (Int) -> Unit,
    onTarget: (Int) -> Unit, onStartRest: () -> Unit, onProgress: () -> Unit) {
    val last = item.sets.lastOrNull()
    // A new-set draft is independent of every existing row's edit draft.
    var weight by rememberSaveable(item.id) { mutableStateOf(number(if (last != null) last.weightKg else item.suggestedWeightKg)) }
    var reps by rememberSaveable(item.id) { mutableStateOf((last?.reps ?: item.suggestedReps)?.toString().orEmpty()) }
    var editing by rememberSaveable(item.id) { mutableStateOf<String?>(null) }
    var menu by remember { mutableStateOf(false) }
    var details by rememberSaveable(item.id) { mutableStateOf(false) }
    var restDialog by remember { mutableStateOf(false) }
    var targetDialog by remember { mutableStateOf(false) }
    var removeDialog by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<String?>(null) }
    var expanded by rememberSaveable(item.id) { mutableStateOf(true) }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).clickable { expanded = !expanded }.padding(vertical = 8.dp)) {
                    Text(item.name, style = MaterialTheme.typography.titleLarge)
                    Text(if (planMode) "${item.targetSets} סטים מתוכננים" else "${item.sets.size} מתוך ${item.targetSets} סטים",
                        style = MaterialTheme.typography.labelMedium)
                }
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Outlined.MoreVert, contentDescription = "אפשרויות ${item.name}") }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text("שינוי שם התרגיל") }, onClick = { onRename(); menu = false })
                        DropdownMenuItem(text = { Text("כלל העלאת משקל") }, onClick = { onRule(); menu = false })
                        DropdownMenuItem(text = { Text(if (expanded) "כווץ תרגיל" else "פתח תרגיל") }, onClick = { expanded = !expanded; menu = false })
                        DropdownMenuItem(text = { Text("מנוחה: ${item.restSeconds} שניות") }, onClick = { restDialog = true; menu = false })
                        if (!planMode && active && item.restSeconds > 0) DropdownMenuItem(text = { Text("התחל מנוחה מחדש") }, onClick = { onStartRest(); menu = false })
                        DropdownMenuItem(text = { Text("מספר סטים מתוכנן") }, onClick = { targetDialog = true; menu = false })
                        DropdownMenuItem(text = { Text("העלה בסדר התרגילים") }, onClick = { onMove(-1); menu = false })
                        DropdownMenuItem(text = { Text("הורד בסדר התרגילים") }, onClick = { onMove(1); menu = false })
                        DropdownMenuItem(text = { Text("הסר תרגיל") }, onClick = { removeDialog = true; menu = false })
                    }
                }
            }
            hint?.let { ProgressionHint(it, rule, cachedHint) }
            if (expanded) {
                if (!planMode) {
                    item.sets.forEachIndexed { index, set ->
                        key(set.id) {
                            if (editing == set.id) {
                                InlineSetEditor(set, index + 1, previous.getOrNull(index), previousMessage,
                                    onSave = { kg, count -> if (onSave(set.id, kg, count)) { editing = null; true } else false },
                                    onCancel = { editing = null }, onDelete = { deleting = set.id })
                            } else {
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text("${index + 1}", style = MaterialTheme.typography.labelLarge)
                                    Column(Modifier.weight(1f)) {
                                        Text(setText(set), style = MaterialTheme.typography.bodyLarge)
                                        Text(previous.getOrNull(index)?.let { "סט ${index + 1} באימון הקודם: ${setText(it)}" }
                                            ?: previousMessage, style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    IconButton(onClick = { editing = set.id }) {
                                        Icon(Icons.Outlined.Edit, contentDescription = "ערוך סט ${index + 1}")
                                    }
                                }
                            }
                        }
                    }
                }
                // While a row is edited there is only one save action on this card.
                // Hiding this composer does not discard its draft.
                if (editing == null) {
                    if (item.sets.isNotEmpty()) HorizontalDivider()
                    Text(if (planMode) "הצעה לסט הראשון" else "הוספת סט ${item.sets.size + 1}", style = MaterialTheme.typography.titleMedium)
                    if (!planMode) Text(previous.getOrNull(item.sets.size)?.let {
                        "סט ${item.sets.size + 1} באימון הקודם: ${setText(it)}"
                    } ?: previousMessage, style = MaterialTheme.typography.bodySmall)
                    SetFields(weight, reps, { weight = it }, { reps = it })
                    Button(onClick = { onSave(null, weight, reps) }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                        Text(if (planMode) "שמור הצעה" else "✓ הוסף סט")
                    }
                }
                if (!planMode) {
                    TextButton(onClick = { details = !details }) { Text(if (details) "הסתר פרטים" else "ביצוע קודם וסיכום") }
                    if (details) {
                        if (previous.isNotEmpty()) {
                            Text("בפעם הקודמת", style = MaterialTheme.typography.labelLarge)
                            Text(previous.joinToString("\n", transform = ::setText), style = MaterialTheme.typography.bodySmall)
                        } else Text("אין ביצוע קודם זמין", style = MaterialTheme.typography.bodySmall)
                        val volume = item.sets.mapNotNull { it.volume }.takeIf { it.isNotEmpty() }?.sum()
                        if (volume != null) Text("נפח: ${number(volume)} ק״ג·חזרות", style = MaterialTheme.typography.bodySmall)
                        TextButton(onClick = onProgress) { Text("היסטוריה וגרפים") }
                    }
                }
            }
        }
    }
    if (restDialog) TextDialog("זמן מנוחה בשניות (0–1800)", item.restSeconds.toString(), { restDialog = false }, numeric = true) {
        onRest(it.toIntOrNull() ?: -1); restDialog = false
    }
    if (targetDialog) TextDialog("מספר סטים מתוכנן", item.targetSets.toString(), { targetDialog = false }, numeric = true) {
        onTarget(it.toIntOrNull() ?: -1); targetDialog = false
    }
    if (removeDialog || deleting != null) AlertDialog(onDismissRequest = { removeDialog = false; deleting = null },
        title = { Text(if (deleting != null) "למחוק את הסט?" else "להסיר את התרגיל?") },
        text = { Text(if (deleting != null) "הסט יוסר מהאימון." else "התרגיל והסטים שלו יוסרו רק מהאימון או התוכנית הנוכחיים.") },
        confirmButton = { TextButton(onClick = { if (deleting == editing) editing = null; deleting?.let(onDeleteSet) ?: onRemove(); deleting = null; removeDialog = false }) { Text("מחק") } },
        dismissButton = { TextButton(onClick = { removeDialog = false; deleting = null }) { Text("ביטול") } })
}

@Composable
private fun SetFields(weight: String, reps: String, onWeight: (String) -> Unit, onReps: (String) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        SelectAllTextField(weight, onWeight, "משקל בק״ג", Modifier.weight(1f),
            placeholder = "ללא משקל", keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), step = 0.5, minimum = 0.5, maximum = 10000.0)
        SelectAllTextField(reps, onReps, "חזרות", Modifier.weight(1f),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), minimum = 1.0, maximum = 10000.0)
    }
}

@Composable
private fun InlineSetEditor(set: StrengthSet, index: Int, previous: StrengthSet?, previousMessage: String, onSave: (String, String) -> Boolean,
    onCancel: () -> Unit, onDelete: () -> Unit) {
    var weight by rememberSaveable(set.id) { mutableStateOf(number(set.weightKg)) }
    var reps by rememberSaveable(set.id) { mutableStateOf(set.reps.toString()) }
    Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = MaterialTheme.shapes.medium) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("עריכת סט $index", style = MaterialTheme.typography.titleMedium)
            Text(previous?.let { "באימון הקודם: ${setText(it)}" } ?: previousMessage, style = MaterialTheme.typography.bodySmall)
            SetFields(weight, reps, { weight = it }, { reps = it })
            Button(onClick = { onSave(weight, reps) }, modifier = Modifier.fillMaxWidth()) { Text("שמור שינויים בסט $index") }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onClick = onCancel) { Text("ביטול") }
                TextButton(onClick = onDelete) { Text("מחק סט") }
            }
        }
    }
}

@Composable
private fun TextDialog(title: String, initial: String, onDismiss: () -> Unit, numeric: Boolean = false, onSave: (String) -> Unit) {
    var value by rememberSaveable { mutableStateOf(initial) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(title) }, text = {
        SelectAllTextField(value, { value = it }, title, keyboardOptions = KeyboardOptions(keyboardType = if (numeric) KeyboardType.Number else KeyboardType.Text))
    }, confirmButton = { TextButton(onClick = { onSave(value) }, enabled = value.isNotBlank()) { Text("שמור") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("ביטול") } })
}

@Composable
private fun ExercisePicker(exercises: List<StrengthExercise>, onSelect: (StrengthExercise) -> Unit,
    onCreate: (String, String, Int) -> Unit, onDismiss: () -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    var kind by rememberSaveable { mutableStateOf("compound") }
    var rest by rememberSaveable { mutableStateOf("120") }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("בחר או הוסף תרגיל") }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(query, { query = it }, label = { Text("שם התרגיל") }, singleLine = true)
            LazyColumn(Modifier.heightIn(max = 180.dp)) {
                items(exercises.filter { it.name.contains(query, ignoreCase = true) }, key = { it.id }) { exercise ->
                    TextButton(onClick = { onSelect(exercise) }, modifier = Modifier.fillMaxWidth()) { Text(exercise.name) }
                }
            }
            Text("לתרגיל חדש: סוג וזמן מנוחה מוצע")
            Row(Modifier.horizontalScroll(rememberScrollState())) {
                listOf(Triple("compound", "מורכב", "120"), Triple("isolation", "מבודד", "60"), Triple("bodyweight", "משקל גוף", "90")).forEach { (id, label, seconds) ->
                    FilterChip(selected = kind == id, onClick = { kind = id; rest = seconds }, label = { Text(label) })
                }
            }
            SelectAllTextField(rest, { rest = it }, "מנוחה בשניות", keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
        }
    }, confirmButton = { TextButton(onClick = { onCreate(query, kind, rest.toInt()) },
        enabled = query.isNotBlank() && rest.toIntOrNull()?.let { it in 0..1800 } == true) { Text("הוסף תרגיל") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("סגור") } })
}

@Composable
private fun ProgressCharts(exercise: StrengthExercise, history: List<StrengthWorkout>, onOpen: (StrengthWorkout) -> Unit) {
    var metric by rememberSaveable(exercise.id) { mutableStateOf("reps") }
    val workouts = history.filter { it.finishedAt != null }.sortedWith(compareBy({ it.date }, { it.startedAt }))
    val sets = workouts.map { w -> w.exercises.filter { it.exerciseId == exercise.id }.flatMap { it.sets } }
    val loads = sets.flatten().map { it.weightKg }.distinct().sortedWith(nullsFirst(naturalOrder()))
    var loadText by rememberSaveable(exercise.id) { mutableStateOf("") }
    val load = if (loadText.isEmpty()) loads.firstOrNull() else loadText.toDoubleOrNull()
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("reps" to "חזרות", "weight" to "משקל", "volume" to "נפח").forEach { (id, label) ->
                FilterChip(selected = metric == id, onClick = { metric = id }, label = { Text(label) })
            }
        }
        if (metric == "reps") {
            Text("הכי הרבה חזרות בסט אחד, במשקל שנבחר")
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                loads.forEach { kg -> FilterChip(selected = kg == load, onClick = { loadText = kg?.toString() ?: "bodyweight" },
                    label = { Text(if (kg == null) "ללא משקל" else "${number(kg)} ק״ג") }) }
            }
        }
        val values = sets.map { list -> when (metric) {
            "weight" -> list.mapNotNull { it.weightKg }.maxOrNull()?.toFloat()
            "volume" -> list.mapNotNull { it.volume }.takeIf { it.isNotEmpty() }?.sum()?.toFloat()
            else -> list.filter { it.weightKg == load }.maxOfOrNull { it.reps }?.toFloat()
        } }
        val label = when (metric) { "weight" -> "משקל מרבי בק״ג"; "volume" -> "נפח במשקל חיצוני (ק״ג·חזרות)"; else -> "חזרות" }
        Text(label, style = MaterialTheme.typography.titleMedium)
        Text("הסקאלה מותאמת לנתונים המוצגים", style = MaterialTheme.typography.labelSmall)
        if (values.count { it != null } < 2) Text("הגרף יופיע כשיהיו לפחות שני אימונים עם נתונים מתאימים.")
        else MultiLineChart(workouts.map { dateText(it.date) }, listOf(ChartSeries(label, "", MaterialTheme.colorScheme.primary, values)),
            fitted = true, minimumStep = if (metric == "reps") 1f else 0f,
            onPointSelected = { index -> onOpen(workouts[index]) })
        if (metric == "volume") Text("הנפח כולל רק סטים עם משקל מתועד. יותר סטים יכולים להגדיל את הנפח.", style = MaterialTheme.typography.bodySmall)
        Text("לחץ על נקודה בגרף או על אימון ברשימה כדי לראות את כל הסטים.", style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun RenameExerciseDialog(initial: String, onDismiss: () -> Unit, onSave: (String) -> Boolean) {
    var name by rememberSaveable(initial) { mutableStateOf(initial) }
    var failed by remember { mutableStateOf(false) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("שינוי שם התרגיל") }, text = { Column {
        SelectAllTextField(name, { name = it; failed = false }, "שם התרגיל")
        Text("השם יעודכן גם בתצוגת התוכניות וההיסטוריה. הסטים והנתונים נשארים ללא שינוי.")
        if (failed) Text("השם אינו תקין או כבר קיים בספרייה.", color = MaterialTheme.colorScheme.error)
    } }, confirmButton = { TextButton(onClick = { failed = !onSave(name) }, enabled = name.isNotBlank()) { Text("שמור שם") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("ביטול") } })
}

@Composable
private fun ProgressionHint(hint: WeightProgression, rule: String, cached: Boolean) {
    var details by remember { mutableStateOf(false) }
    AssistChip(onClick = { details = true }, label = { Text("↑ כלל העלאת משקל הושג · ${number(hint.weightKg)} ק״ג") })
    if (details) AlertDialog(onDismissRequest = { details = false }, title = { Text("שלושה אימונים עם 15+ חזרות") }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("${if (rule == "any") "לפחות סט אחד" else "כל הסטים"} בכל אימון, ב־${number(hint.weightKg)} ק״ג.")
            hint.evidence.forEach { workout ->
                Text(dateText(workout.date) + ": " + workout.exercises.filter { it.exerciseId == hint.exerciseId }
                    .flatMap { it.sets }.filter { it.weightKg == hint.weightKg }.joinToString(" · ") { "${it.reps} חזרות" })
            }
            if (cached) Text("מבוסס על המידע הזמין במכשיר; ייתכן שההיסטוריה בענן מעודכנת יותר.")
            Text("זהו חיווי לפי הכלל שהגדרת. הוא אינו משנה משקל אוטומטית ואינו קובע את גודל ההעלאה.")
        }
    }, confirmButton = { TextButton(onClick = { details = false }) { Text("סגור") } })
}
