package com.fitness.app.feature.measurements

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.MonitorWeight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.fitness.app.ui.components.AuroraBackground
import com.fitness.app.ui.components.ChartLegend
import com.fitness.app.ui.components.ChartSeries
import com.fitness.app.ui.components.FitnessCard
import com.fitness.app.ui.components.MultiLineChart
import com.fitness.app.ui.components.SectionHeader
import com.fitness.app.ui.components.SelectAllTextField
import com.fitness.app.ui.components.ValueUnit
import com.fitness.app.ui.theme.FitnessShape
import com.fitness.app.ui.theme.Space
import com.fitness.app.ui.theme.Tier
import com.fitness.app.ui.theme.fitness
import com.fitness.core.AppContainer
import com.fitness.core.model.BodyMeasurement
import com.fitness.core.model.MeasurementField
import com.fitness.core.repository.Correlation
import com.fitness.core.util.DateTimes
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

/** How many Fridays the quick menu offers before falling back to a calendar. */
private const val FRIDAYS_OFFERED = 12

private val hebrewDate = DateTimeFormatter.ofPattern("d MMMM", Locale.forLanguageTag("he"))
private val shortDate = DateTimeFormatter.ofPattern("d/M", Locale.forLanguageTag("he"))

data class MeasurementsState(
    val date: LocalDate,
    /** Raw text, one entry per field being edited — blank means "not measured". */
    val values: Map<MeasurementField, String> = emptyMap(),
    /**
     * What was on file for [date] when it loaded.
     *
     * Kept so that a field the user emptied can be told apart from one that was
     * never filled in: the first is a deletion, the second is nothing at all.
     */
    val original: BodyMeasurement? = null,
    val saving: Boolean = false,
    val message: String? = null,
    /**
     * Which series the trend chart draws. A set rather than one value: the
     * point of the chart is comparing what moved together, and that is
     * impossible one line at a time.
     */
    val chartFields: Set<MeasurementField> = setOf(MeasurementField.WEIGHT),
    /**
     * Plot each series as percent change from its own first reading.
     *
     * Kilograms and centimetres on one axis are not comparable magnitudes; as
     * percentages of where each started, they are.
     */
    val normalized: Boolean = false,
    /** Drop Friday and Saturday from the weekly calorie average. */
    val excludeWeekend: Boolean = false,
)

class MeasurementsViewModel(private val container: AppContainer) : ViewModel() {

    private val userId = container.currentUserId.orEmpty()

    private val _state = MutableStateFlow(MeasurementsState(date = DateTimes.mostRecentFriday()))
    val state: StateFlow<MeasurementsState> = _state

    val history: StateFlow<List<BodyMeasurement>> =
        (if (userId.isEmpty()) flowOf(emptyList()) else container.measurements.observeAll(userId))
            .catch { emit(emptyList()) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /**
     * Daily calorie totals, for the correlation card.
     *
     * A wide window because the correlation is over weekly points and eight of
     * them is already thin; 26 weeks is the shortest history that can say
     * anything at all. Gap days come back as zero from observeDailyTotals,
     * which Correlation reads as "not logged" — the same thing it means here.
     */
    val dailyCalories: StateFlow<Map<String, Int>> =
        (if (userId.isEmpty()) {
            flowOf(emptyMap())
        } else {
            val today = LocalDate.now()
            container.meals.observeDailyTotals(userId, today.minusDays(CALORIE_WINDOW_DAYS), today)
                .map { days -> days.associate { it.date to it.calories } }
        })
            .catch { emit(emptyMap()) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    init {
        selectDate(_state.value.date)
    }

    /**
     * Moves the form to [date] and fills it with whatever is already on file.
     *
     * Loading rather than clearing is what makes back-filling and correcting
     * the same gesture: pick an older Friday and you are editing that week,
     * not starting a second record for it.
     */
    fun selectDate(date: LocalDate) {
        _state.update { it.copy(date = date, values = emptyMap(), original = null) }
        if (userId.isEmpty()) return

        viewModelScope.launch {
            val existing = runCatching { container.measurements.get(userId, date) }.getOrNull()
            _state.update { current ->
                // The user may have picked another Friday while this was in flight.
                if (current.date != date) return@update current
                current.copy(
                    original = existing,
                    values = existing?.let { measurement ->
                        MeasurementField.entries.mapNotNull { field ->
                            field.of(measurement)?.let { field to formatMeasure(it) }
                        }.toMap()
                    }.orEmpty(),
                )
            }
        }
    }

    fun setValue(field: MeasurementField, text: String) {
        _state.update { it.copy(values = it.values + (field to text), message = null) }
    }

    /** Toggles a series in or out — selection adds, it does not replace. */
    fun toggleChartField(field: MeasurementField) {
        _state.update { current ->
            val next = if (field in current.chartFields) current.chartFields - field
            else current.chartFields + field
            // Never leave the chart with nothing to draw.
            if (next.isEmpty()) current else current.copy(chartFields = next)
        }
    }

    fun toggleNormalized() {
        _state.update { it.copy(normalized = !it.normalized) }
    }

    fun toggleExcludeWeekend() {
        _state.update { it.copy(excludeWeekend = !it.excludeWeekend) }
    }

    fun dismissMessage() {
        _state.update { it.copy(message = null) }
    }

    fun save() {
        val current = _state.value
        if (userId.isEmpty()) return

        val parsed = mutableMapOf<MeasurementField, Double>()
        for (field in MeasurementField.entries) {
            val text = current.values[field]?.trim().orEmpty()
            if (text.isEmpty()) continue
            // A Hebrew keyboard offers a comma where the decimal point belongs.
            val value = text.replace(',', '.').toDoubleOrNull()
            if (value == null || value <= 0.0) {
                _state.update { it.copy(message = "${field.label}: ערך לא תקין") }
                return
            }
            parsed[field] = value
        }

        // Emptying a field that used to hold a value is a deletion, not an
        // omission — an omitted key means "leave it alone" to a merge write.
        // See FirestoreDataSource.upsertMeasurement.
        val cleared = MeasurementField.entries.filter { field ->
            field !in parsed && current.original?.let { field.of(it) } != null
        }.toSet()

        if (parsed.isEmpty() && cleared.isEmpty()) {
            _state.update { it.copy(message = "אין מה לשמור") }
            return
        }

        val measurement = parsed.entries.fold(BodyMeasurement(date = current.date.toString())) {
                acc, (field, value) ->
            field.set(acc, value)
        }
        // Back-filling an older Friday must not roll the profile weight — and
        // with it the resting-burn estimate — back to a stale reading.
        val isNewest = history.value.none { it.date > measurement.date }

        _state.update { it.copy(saving = true, message = null) }
        viewModelScope.launch {
            runCatching { container.measurements.save(userId, measurement, isNewest, cleared) }
                .onSuccess { _state.update { it.copy(saving = false, message = "נשמר") } }
                .onFailure { error ->
                    _state.update {
                        it.copy(saving = false, message = error.message ?: "השמירה נכשלה")
                    }
                }
        }
    }

    fun delete(date: LocalDate) {
        if (userId.isEmpty()) return
        container.measurements.delete(userId, date)
        // Deleting the week currently in the form empties it rather than
        // leaving the numbers on screen as if they were still saved.
        if (_state.value.date == date) selectDate(date)
    }

    companion object {
        private const val CALORIE_WINDOW_DAYS = 182L

        fun factory(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
            initializer { MeasurementsViewModel(container) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MeasurementsScreen(viewModel: MeasurementsViewModel, onBack: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val history by viewModel.history.collectAsStateWithLifecycle()
    val dailyCalories by viewModel.dailyCalories.collectAsStateWithLifecycle()

    val snackbar = remember { SnackbarHostState() }
    var confirmDelete by remember { mutableStateOf<LocalDate?>(null) }

    LaunchedEffect(state.message) {
        state.message?.let {
            snackbar.showSnackbar(it)
            viewModel.dismissMessage()
        }
    }

    AuroraBackground {
        Scaffold(
            containerColor = Color.Transparent,
            // Transparent has no contentColorFor, so it has to be named.
            contentColor = MaterialTheme.colorScheme.onSurface,
            snackbarHost = { SnackbarHost(snackbar) },
            topBar = {
                TopAppBar(
                    title = { Text("מדידות") },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(Icons.Default.ArrowForward, contentDescription = "חזור")
                        }
                    },
                )
            },
        ) { padding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = Space.gutter),
            ) {
                FridayPicker(
                    date = state.date,
                    onSelect = viewModel::selectDate,
                    modifier = Modifier.padding(top = Space.x2, bottom = Space.x3),
                )

                MeasurementForm(
                    state = state,
                    onChange = viewModel::setValue,
                    onSave = viewModel::save,
                )

                TrendSection(
                    history = history,
                    fields = state.chartFields,
                    normalized = state.normalized,
                    onToggleField = viewModel::toggleChartField,
                    onToggleNormalized = viewModel::toggleNormalized,
                )

                CorrelationSection(
                    history = history,
                    fields = state.chartFields,
                    dailyCalories = dailyCalories,
                    excludeWeekend = state.excludeWeekend,
                    onToggleWeekend = viewModel::toggleExcludeWeekend,
                )

                HistorySection(
                    history = history,
                    onEdit = { viewModel.selectDate(LocalDate.parse(it.date)) },
                    onDelete = { confirmDelete = LocalDate.parse(it.date) },
                )

                Spacer(Modifier.height(Space.x8))
            }
        }
    }

    confirmDelete?.let { date ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text("למחוק את המדידה?") },
            text = { Text(date.format(hebrewDate)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.delete(date)
                        confirmDelete = null
                    },
                ) {
                    Text("מחק", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = null }) { Text("ביטול") }
            },
        )
    }
}

/**
 * Which Friday is being filled in.
 *
 * Recent Fridays sit in a menu and anything older behind a calendar, so
 * back-filling is the same gesture as entering this week rather than a separate
 * mode to go and find.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FridayPicker(
    date: LocalDate,
    onSelect: (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    var showCalendar by remember { mutableStateOf(false) }
    val isCurrentWeek = date == DateTimes.mostRecentFriday()

    Box(modifier = modifier) {
        AssistChip(
            onClick = { expanded = true },
            shape = FitnessShape.pill,
            leadingIcon = { Icon(Icons.Outlined.CalendarMonth, contentDescription = null) },
            label = {
                Text(
                    if (isCurrentWeek) "שישי האחרון · ${date.format(hebrewDate)}"
                    else date.format(hebrewDate),
                )
            },
        )

        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DateTimes.fridaysBack(FRIDAYS_OFFERED).forEach { friday ->
                DropdownMenuItem(
                    text = { Text(friday.format(hebrewDate)) },
                    onClick = {
                        onSelect(friday)
                        expanded = false
                    },
                )
            }
            HorizontalDivider()
            DropdownMenuItem(
                text = { Text("תאריך אחר…") },
                onClick = {
                    expanded = false
                    showCalendar = true
                },
            )
        }
    }

    if (showCalendar) {
        val pickerState = rememberDatePickerState(
            // Picker millis are UTC midnight, never local — reading them back
            // through the device zone shifts the date by a whole day.
            initialSelectedDateMillis = date.atStartOfDay(ZoneOffset.UTC)
                .toInstant().toEpochMilli(),
            selectableDates = PastFridays,
        )
        DatePickerDialog(
            onDismissRequest = { showCalendar = false },
            confirmButton = {
                TextButton(
                    enabled = pickerState.selectedDateMillis != null,
                    onClick = {
                        pickerState.selectedDateMillis?.let { onSelect(utcDate(it)) }
                        showCalendar = false
                    },
                ) { Text("בחר") }
            },
            dismissButton = {
                TextButton(onClick = { showCalendar = false }) { Text("ביטול") }
            },
        ) {
            DatePicker(
                state = pickerState,
                title = {
                    Text("בחר יום שישי", modifier = Modifier.padding(Space.x4))
                },
            )
        }
    }
}

/** Only Fridays, and only ones that have already happened. */
@OptIn(ExperimentalMaterial3Api::class)
private object PastFridays : SelectableDates {
    override fun isSelectableDate(utcTimeMillis: Long): Boolean {
        val date = utcDate(utcTimeMillis)
        return date.dayOfWeek == DayOfWeek.FRIDAY && !date.isAfter(LocalDate.now())
    }

    override fun isSelectableYear(year: Int): Boolean = year <= LocalDate.now().year
}

private fun utcDate(millis: Long): LocalDate =
    Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()

@Composable
private fun MeasurementForm(
    state: MeasurementsState,
    onChange: (MeasurementField, String) -> Unit,
    onSave: () -> Unit,
) {
    FitnessCard(modifier = Modifier.fillMaxWidth(), container = Tier.hero) {
        Column(modifier = Modifier.padding(Space.x4)) {
            MeasurementField.entries.chunked(2).forEach { pair ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = Space.x2),
                    horizontalArrangement = Arrangement.spacedBy(Space.x2),
                ) {
                    pair.forEach { field ->
                        SelectAllTextField(
                            value = state.values[field].orEmpty(),
                            onValueChange = { onChange(field, it) },
                            label = "${field.label} (${field.unit})",
                            step = 0.5,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.weight(1f),
                        )
                    }
                    // Keeps a lone trailing field at half width instead of
                    // stretching it across the row, so the grid stays a grid.
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }

            Text(
                text = "שדה ריק פירושו שלא נמדד השבוע — אפשר למלא רק את מה שנמדד.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = Space.x1, bottom = Space.x3),
            )

            Button(
                onClick = onSave,
                enabled = !state.saving,
                shape = FitnessShape.button,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(if (state.saving) "שומר…" else "שמור מדידה")
            }
        }
    }
}

@Composable
private fun TrendSection(
    history: List<BodyMeasurement>,
    fields: Set<MeasurementField>,
    normalized: Boolean,
    onToggleField: (MeasurementField) -> Unit,
    onToggleNormalized: () -> Unit,
) {
    // Oldest first: the chart reads left-to-right in time, even though the
    // list below it reads newest-first.
    val ordered = remember(history) { history.reversed() }
    val palette = MaterialTheme.fitness.series

    val series = remember(ordered, fields, normalized, palette) {
        MeasurementField.entries.filter { it in fields }.mapIndexed { index, field ->
            val raw = ordered.map { field.of(it)?.toFloat() }
            ChartSeries(
                label = field.label,
                unit = if (normalized) "%" else field.unit,
                color = palette[index % palette.size],
                values = if (normalized) raw.asPercentChange() else raw,
            )
        }
    }

    Column(modifier = Modifier.padding(top = Space.x5)) {
        SectionHeader("מגמה")

        // Six chips do not fit a phone width, and wrapping them onto two rows
        // would push the chart below the fold on the first paint.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(top = Space.x2, bottom = Space.x2),
            horizontalArrangement = Arrangement.spacedBy(Space.x2),
        ) {
            MeasurementField.entries.forEach { option ->
                FilterChip(
                    selected = option in fields,
                    onClick = { onToggleField(option) },
                    label = { Text(option.label) },
                    shape = FitnessShape.pill,
                    border = FilterChipDefaults.filterChipBorder(
                        enabled = true,
                        selected = option in fields,
                    ),
                )
            }
        }

        FitnessCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(Space.x4)) {
                // Cropped to the data, not zero-based: a waist moving ten
                // centimetres is the whole point, and against a zero baseline
                // it draws as a flat line.
                MultiLineChart(
                    labels = ordered.map { LocalDate.parse(it.date).format(shortDate) },
                    series = series,
                    fitted = true,
                )

                if (series.size > 1 || normalized) {
                    ChartLegend(
                        series = series,
                        modifier = Modifier.padding(top = Space.x3),
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = Space.x3),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("שינוי באחוזים", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            text = "משווה משקל להיקפים על אותו סולם",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = normalized, onCheckedChange = { onToggleNormalized() })
                }
            }
        }
    }
}

/**
 * Each reading as a percentage of the first one recorded.
 *
 * Keyed on the first NON-NULL value, not the first slot: a series that starts
 * a month after the others still has to be measured against its own baseline,
 * and dividing by a missing reading would blank the whole line.
 */
private fun List<Float?>.asPercentChange(): List<Float?> {
    val base = firstOrNull { it != null && it != 0f } ?: return map { null }
    return map { value -> value?.let { (it / base!! - 1f) * 100f } }
}

@Composable
private fun HistorySection(
    history: List<BodyMeasurement>,
    onEdit: (BodyMeasurement) -> Unit,
    onDelete: (BodyMeasurement) -> Unit,
) {
    Column(modifier = Modifier.padding(top = Space.x5)) {
        SectionHeader("היסטוריה")

        if (history.isEmpty()) {
            EmptyHistory()
            return@Column
        }

        FitnessCard(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = Space.x2),
        ) {
            Column {
                history.forEachIndexed { index, measurement ->
                    if (index > 0) HorizontalDivider(color = MaterialTheme.fitness.glassBorder)
                    HistoryRow(
                        measurement = measurement,
                        onEdit = { onEdit(measurement) },
                        onDelete = { onDelete(measurement) },
                    )
                }
            }
        }
    }
}

@Composable
private fun HistoryRow(
    measurement: BodyMeasurement,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onEdit)
            .padding(start = Space.x2, end = Space.x4, top = Space.x2, bottom = Space.x2),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onDelete) {
            Icon(
                Icons.Outlined.DeleteOutline,
                contentDescription = "מחק מדידה",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = LocalDate.parse(measurement.date).format(hebrewDate),
                style = MaterialTheme.typography.titleSmall,
            )
            Row(
                modifier = Modifier
                    .padding(top = Space.x1)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(Space.x3),
            ) {
                // A number and its unit are never concatenated into one string
                // — see the note at the top of Stats.kt.
                MeasurementField.entries.forEach { field ->
                    field.of(measurement)?.let { value ->
                        ValueUnit(
                            value = formatMeasure(value),
                            unit = field.unit,
                            valueStyle = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyHistory() {
    FitnessCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = Space.x2),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(Space.x6),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(
                Icons.Outlined.MonitorWeight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = "עוד לא נרשמה מדידה",
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.padding(top = Space.x2),
            )
            Text(
                text = "מלא את מה שנמדד ושמור — הגרף מופיע מהמדידה השנייה.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * How closely calorie intake moved with each measured series.
 *
 * Deliberately loud about the sample size. Pearson's r on eight weekly points
 * swings hard enough that a headline number with no n beside it would be worse
 * than showing nothing — so n is always present, a thin sample refuses to print
 * a coefficient at all, and the caveat sits under the card rather than in a
 * help screen nobody opens.
 */
@Composable
private fun CorrelationSection(
    history: List<BodyMeasurement>,
    fields: Set<MeasurementField>,
    dailyCalories: Map<String, Int>,
    excludeWeekend: Boolean,
    onToggleWeekend: () -> Unit,
) {
    val results = remember(history, fields, dailyCalories, excludeWeekend) {
        MeasurementField.entries
            .filter { it in fields }
            .map { it to Correlation.of(history, it, dailyCalories, excludeWeekend) }
    }

    Column(modifier = Modifier.padding(top = Space.x5)) {
        SectionHeader("קשר לצריכה קלורית")

        FitnessCard(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = Space.x2),
        ) {
            Column(modifier = Modifier.padding(Space.x4)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = Space.x3),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("בלי שישי-שבת", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            text = "מוציא מהממוצע את היומיים החריגים",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = excludeWeekend, onCheckedChange = { onToggleWeekend() })
                }

                results.forEach { (field, result) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = Space.x2),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = field.label,
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.weight(1f),
                        )
                        Column(horizontalAlignment = Alignment.End) {
                            when {
                                result == null -> Text(
                                    text = "אין מספיק שבועות",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                // Below the floor the coefficient is real but
                                // meaningless; printing it would invite trust
                                // the data cannot carry.
                                result.isThin -> Text(
                                    text = "עוד מעט נתונים",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                else -> {
                                    ValueUnit(
                                        value = String.format(Locale.US, "%.2f", result.r),
                                        unit = "r",
                                        valueStyle = MaterialTheme.typography.titleMedium,
                                    )
                                    Text(
                                        text = Correlation.describe(result.r),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            result?.let {
                                Text(
                                    text = "${it.n} שבועות",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }

                Text(
                    text = "מתאם אינו סיבתיות. עם מעט שבועות המספר הזה עשוי להשתנות מאוד.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = Space.x3),
                )
            }
        }
    }
}

/** One decimal at most — half a kilo matters, a tenth of a millimetre does not. */
private fun formatMeasure(value: Double): String =
    if (value % 1.0 == 0.0) value.toInt().toString()
    else String.format(Locale.US, "%.1f", value)
