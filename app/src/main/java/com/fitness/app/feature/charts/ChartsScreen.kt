package com.fitness.app.feature.charts

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.fitness.app.ui.components.BarChart
import com.fitness.app.ui.components.ChartPoint
import com.fitness.app.ui.components.LineChart
import com.fitness.core.AppContainer
import com.fitness.core.model.DailySummary
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate

enum class Range(val label: String, val days: Long) {
    WEEK("שבוע", 6),
    MONTH("חודש", 29),
    QUARTER("3 חודשים", 89),
}

class ChartsViewModel(private val container: AppContainer) : ViewModel() {

    private val userId = container.currentUserId.orEmpty()

    private val _range = MutableStateFlow(Range.WEEK)
    val range: StateFlow<Range> = _range

    @OptIn(ExperimentalCoroutinesApi::class)
    val days: StateFlow<List<DailySummary>> = _range
        .flatMapLatest { range ->
            val today = LocalDate.now()
            container.meals.observeDailyTotals(userId, today.minusDays(range.days), today)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val goals: StateFlow<Pair<Int?, Int?>> = container.profiles.observeGoals(userId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null to null)

    init {
        // Charts read the local cache, so pull the window down first.
        viewModelScope.launch {
            combine(_range, _range) { r, _ -> r }.collect { range ->
                val today = LocalDate.now()
                runCatching {
                    container.meals.refreshRange(userId, today.minusDays(range.days), today)
                }
            }
        }
    }

    fun setRange(range: Range) { _range.value = range }

    companion object {
        fun factory(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
            initializer { ChartsViewModel(container) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChartsScreen(viewModel: ChartsViewModel, onBack: () -> Unit) {
    val days by viewModel.days.collectAsStateWithLifecycle()
    val range by viewModel.range.collectAsStateWithLifecycle()
    val (calorieGoal, proteinGoal) = viewModel.goals.collectAsStateWithLifecycle().value

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("גרפים") },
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
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
        ) {
            androidx.compose.foundation.layout.Row {
                Range.entries.forEach { option ->
                    FilterChip(
                        selected = range == option,
                        onClick = { viewModel.setRange(option) },
                        label = { Text(option.label) },
                        modifier = Modifier.padding(end = 8.dp),
                    )
                }
            }

            val caloriePoints = days.map { ChartPoint(it.date.takeLast(2), it.calories.toFloat()) }
            val proteinPoints = days.map { ChartPoint(it.date.takeLast(2), it.protein.toFloat()) }

            ChartCard(
                title = "קלוריות ליום",
                subtitle = averageLabel(days.map { it.calories.toDouble() }, "קק\"ל"),
            ) {
                BarChart(
                    points = caloriePoints,
                    goal = calorieGoal?.toFloat(),
                    color = MaterialTheme.colorScheme.primary,
                )
            }

            ChartCard(
                title = "חלבון ליום",
                subtitle = averageLabel(days.map { it.protein }, "ג'"),
            ) {
                BarChart(
                    points = proteinPoints,
                    goal = proteinGoal?.toFloat(),
                    color = MaterialTheme.colorScheme.secondary,
                )
            }

            ChartCard(title = "מגמת קלוריות", subtitle = "") {
                LineChart(points = caloriePoints, color = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

@Composable
private fun ChartCard(title: String, subtitle: String, content: @Composable () -> Unit) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 16.dp),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(title, fontWeight = FontWeight.SemiBold)
            if (subtitle.isNotBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Column(modifier = Modifier.padding(top = 12.dp)) { content() }
        }
    }
}

/** Averages only over days that actually have entries — empty days would skew it. */
private fun averageLabel(values: List<Double>, unit: String): String {
    val logged = values.filter { it > 0 }
    if (logged.isEmpty()) return ""
    return "ממוצע: ${Math.round(logged.average())} $unit ליום שנרשם"
}
