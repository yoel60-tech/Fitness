package com.fitness.app.feature.today

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.fitness.app.ui.components.ProgressRing
import com.fitness.core.AppContainer
import com.fitness.core.local.MealEntryEntity
import com.fitness.core.model.DailySummary
import com.fitness.core.sync.WearSync
import com.fitness.core.util.DateTimes
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

class TodayViewModel(
    private val container: AppContainer,
    private val appContext: android.content.Context,
) : ViewModel() {

    private val userId = container.currentUserId.orEmpty()

    private val _date = MutableStateFlow(LocalDate.now())
    val date: StateFlow<LocalDate> = _date

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val summary: StateFlow<DailySummary> = _date
        .flatMapLatest { day ->
            container.meals.observeDailySummary(
                userId = userId,
                date = day,
                goals = container.profiles.observeGoals(userId),
            )
        }
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5_000),
            DailySummary.empty(LocalDate.now().toString()),
        )

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val entries: StateFlow<List<MealEntryEntity>> = _date
        .flatMapLatest { day -> container.meals.observeDay(userId, day) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    init {
        refresh()
        // Keep the watch tile in step with whatever the phone is showing.
        viewModelScope.launch {
            summary.collect { current ->
                if (current.date == LocalDate.now().toString()) {
                    runCatching { WearSync.push(appContext, current) }
                }
            }
        }
    }

    fun previousDay() { _date.value = _date.value.minusDays(1) }

    fun nextDay() {
        // Logging into the future isn't meaningful; stop at today.
        if (_date.value.isBefore(LocalDate.now())) _date.value = _date.value.plusDays(1)
    }

    fun refresh() {
        if (userId.isEmpty()) return
        viewModelScope.launch {
            runCatching {
                container.profiles.refresh(userId)
                container.meals.refreshRange(userId, _date.value.minusDays(7), _date.value)
                container.savedMeals.refresh()
            }
        }
    }

    companion object {
        fun factory(container: AppContainer, context: android.content.Context): ViewModelProvider.Factory =
            viewModelFactory {
                initializer { TodayViewModel(container, context.applicationContext) }
            }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TodayScreen(
    viewModel: TodayViewModel,
    onAddMeal: () -> Unit,
    onEditEntry: (String) -> Unit,
    onOpenSaved: () -> Unit,
    onOpenCharts: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val summary by viewModel.summary.collectAsStateWithLifecycle()
    val entries by viewModel.entries.collectAsStateWithLifecycle()
    val date by viewModel.date.collectAsStateWithLifecycle()

    LaunchedEffect(date) { viewModel.refresh() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(dayTitle(date)) },
                actions = {
                    IconButton(onClick = onOpenSaved) { Text("מנות") }
                    IconButton(onClick = onOpenCharts) { Text("גרפים") }
                    IconButton(onClick = onOpenSettings) { Text("⚙") }
                },
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = onAddMeal) {
                Icon(Icons.Default.Add, contentDescription = "הוסף ארוחה")
            }
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            DayNavigator(
                date = date,
                onPrevious = viewModel::previousDay,
                onNext = viewModel::nextDay,
            )

            SummaryCard(summary)

            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

            if (entries.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    Text(
                        text = "עדיין לא נרשמה ארוחה ביום הזה",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(24.dp),
                    )
                }
            } else {
                LazyColumn(modifier = Modifier.fillMaxSize()) {
                    items(entries, key = { it.id }) { entry ->
                        MealRow(entry = entry, onClick = { onEditEntry(entry.id) })
                    }
                }
            }
        }
    }
}

@Composable
private fun DayNavigator(date: LocalDate, onPrevious: () -> Unit, onNext: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Chevrons are mirrored by the RTL layout direction automatically.
        IconButton(onClick = onPrevious) {
            Icon(Icons.Default.ChevronRight, contentDescription = "יום קודם")
        }
        Text(
            text = date.format(DateTimeFormatter.ofPattern("d MMMM yyyy", Locale("he"))),
            style = MaterialTheme.typography.titleMedium,
        )
        IconButton(
            onClick = onNext,
            enabled = date.isBefore(LocalDate.now()),
        ) {
            Icon(Icons.Default.ChevronLeft, contentDescription = "יום הבא")
        }
    }
}

@Composable
private fun SummaryCard(summary: DailySummary) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 20.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            ProgressRing(
                progress = summary.calorieProgress,
                label = "קלוריות",
                centerValue = summary.caloriesRemaining?.toString() ?: summary.calories.toString(),
                centerCaption = if (summary.calorieGoal != null) "נותרו" else "נצרכו",
                color = MaterialTheme.colorScheme.primary,
            )
            ProgressRing(
                progress = summary.proteinProgress,
                label = "חלבון (ג')",
                centerValue = summary.proteinRemaining?.let { formatGrams(it) }
                    ?: formatGrams(summary.protein),
                centerCaption = if (summary.proteinGoal != null) "נותרו" else "נצרכו",
                color = MaterialTheme.colorScheme.secondary,
            )
        }

        if (summary.calorieGoal == null && summary.proteinGoal == null) {
            Text(
                text = "לא הוגדרו יעדים — אפשר להגדיר בהגדרות",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
            )
        }
    }
}

@Composable
private fun MealRow(entry: MealEntryEntity, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = DateTimes.timeLabel(DateTimes.toIso(entry.eatenAtMillis)),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = "${entry.totalCalories} קק\"ל · ${formatGrams(entry.totalProteinG)} ג' חלבון",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
            )
        }
        Text(
            text = entry.rawText.orEmpty().ifBlank { "ארוחה" },
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.padding(top = 2.dp),
        )
        if (entry.pendingSync) {
            Text(
                text = "ממתין לסנכרון",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.tertiary,
            )
        }
    }
}

private fun dayTitle(date: LocalDate): String = when (date) {
    LocalDate.now() -> "היום"
    LocalDate.now().minusDays(1) -> "אתמול"
    else -> "יומן"
}

fun formatGrams(value: Double): String =
    if (value % 1.0 == 0.0) value.toInt().toString() else String.format(Locale.US, "%.1f", value)
