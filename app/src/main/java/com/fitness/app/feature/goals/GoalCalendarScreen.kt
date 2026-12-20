package com.fitness.app.feature.goals

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.fitness.app.ui.components.AuroraBackground
import com.fitness.app.ui.components.FitnessCard
import com.fitness.app.ui.components.GoalHeart
import com.fitness.app.ui.components.SectionHeader
import com.fitness.app.ui.components.ValueUnit
import com.fitness.app.ui.theme.Space
import com.fitness.app.ui.theme.Tier
import com.fitness.core.AppContainer
import com.fitness.core.repository.DayGoalOutcomes
import com.fitness.core.repository.DayGoals
import com.fitness.core.repository.GoalOutcome
import com.fitness.core.repository.GoalStreaks
import com.fitness.core.repository.StreakSummary
import com.fitness.core.repository.TreatDays
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

/** How far back the calendar reaches. */
private const val MONTHS = 12L

private val monthTitle = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.forLanguageTag("he"))

/** Sunday first — the Israeli week, not the ISO one. */
private val WEEKDAYS = listOf("א", "ב", "ג", "ד", "ה", "ו", "ש")

class GoalCalendarViewModel(container: AppContainer) : ViewModel() {

    private val userId = container.currentUserId.orEmpty()

    /**
     * A year of days, each judged against the goal that was in force on it.
     *
     * Against the goal of the day, not today's: raising a target in June must
     * not retroactively fail every day in May. GoalTimeline already answers
     * that question and the charts screen already asks it this way.
     */
    val days: StateFlow<List<DayGoals>> =
        (if (userId.isEmpty()) {
            flowOf(emptyList())
        } else {
            val today = LocalDate.now()
            combine(
                container.meals.observeDailyTotals(userId, today.minusMonths(MONTHS), today),
                container.profiles.observeGoalTimeline(userId),
                container.treatDays.observeAll(userId),
            ) { summaries, timeline, marks ->
                val treats = TreatDays.effective(marks).map { it.toString() }.toSet()
                summaries.map {
                    DayGoalOutcomes.of(
                        it,
                        timeline.calorieGoalOn(it.date),
                        timeline.proteinGoalOn(it.date),
                        isTreatDay = it.date in treats,
                    )
                }
            }
        })
            .catch { emit(emptyList()) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /**
     * The marked days on their own, for the grid's fallback.
     *
     * The calendar draws whole months, so its oldest month starts a few days
     * before [days] reaches — and a treat day landing in that sliver has no
     * summary to be judged from. Without this it would draw as never logged,
     * which is the one thing a treat day is not.
     */
    val treatDates: StateFlow<Set<String>> =
        (if (userId.isEmpty()) {
            flowOf(emptySet())
        } else {
            container.treatDays.observeAll(userId)
                .map { marks -> TreatDays.effective(marks).map { it.toString() }.toSet() }
        })
            .catch { emit(emptySet()) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    val streaks: StateFlow<StreakSummary> = days
        .map { GoalStreaks.of(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), StreakSummary(0, 0, 0, 0))

    companion object {
        fun factory(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
            initializer { GoalCalendarViewModel(container) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GoalCalendarScreen(
    viewModel: GoalCalendarViewModel,
    onBack: () -> Unit,
) {
    val days by viewModel.days.collectAsStateWithLifecycle()
    val streaks by viewModel.streaks.collectAsStateWithLifecycle()
    val treatDates by viewModel.treatDates.collectAsStateWithLifecycle()

    val byDate = remember(days) { days.associateBy { it.date } }
    // Newest month first: scrolling down is scrolling back in time, as
    // everywhere else in the app, and it saves auto-scrolling on every open.
    val months = remember {
        val now = YearMonth.now()
        (0..MONTHS.toInt()).map { now.minusMonths(it.toLong()) }
    }

    AuroraBackground {
        Scaffold(
            containerColor = Color.Transparent,
            // Transparent has no contentColorFor, so it has to be named.
            contentColor = MaterialTheme.colorScheme.onSurface,
            topBar = {
                TopAppBar(
                    title = { Text("לוח היעדים") },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(Icons.Default.ArrowForward, contentDescription = "חזור")
                        }
                    },
                )
            },
        ) { padding ->
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(horizontal = Space.gutter),
            ) {
                item { StreakCard(streaks) }
                item { Legend() }
                items(months, key = { "${it.year}-${it.monthValue}" }) { month ->
                    MonthGrid(month = month, byDate = byDate, treatDates = treatDates)
                }
                item { Spacer(Modifier.height(Space.x8)) }
            }
        }
    }
}

@Composable
private fun StreakCard(streaks: StreakSummary) {
    FitnessCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = Space.x2),
        container = Tier.hero,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(Space.x4),
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            Stat("רצף נוכחי", streaks.current)
            Stat("הרצף הארוך", streaks.longest)
            Stat("ימים מלאים", streaks.fullDays)
        }
    }
}

@Composable
private fun Stat(label: String, value: Int) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        ValueUnit(
            value = value.toString(),
            unit = "ימים",
            valueStyle = MaterialTheme.typography.headlineSmall,
        )
    }
}

/**
 * What the shapes mean, stated once.
 *
 * Necessary rather than decorative: three of the four states differ only in
 * how filled they are, and nobody should have to infer the rule from their own
 * history.
 */
@Composable
private fun Legend() {
    Column(modifier = Modifier.padding(top = Space.x4, bottom = Space.x2)) {
        SectionHeader("מקרא")
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = Space.x2),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            LegendItem(GoalOutcome.Met, GoalOutcome.Met, "בשני היעדים")
            LegendItem(GoalOutcome.Close, GoalOutcome.Close, "קרוב")
            LegendItem(GoalOutcome.Missed, GoalOutcome.Missed, "מחוץ ליעד")
            LegendItem(GoalOutcome.NotLogged, GoalOutcome.NotLogged, "לא נרשם")
        }
        Text(
            text = "הטבעת החיצונית קלוריות, הפנימית חלבון. קלוריות נספרות עד היעד, " +
                "חלבון מהיעד ומעלה.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = Space.x2),
        )
    }
}

@Composable
private fun LegendItem(calories: GoalOutcome, protein: GoalOutcome, label: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        GoalHeart(DayGoals("", calories, protein), size = 28.dp)
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = Space.x1),
        )
    }
}

/**
 * A day the totals query did not reach.
 *
 * Blank unless it was marked — a treat day is a decision, and it holds whether
 * or not there is a summary behind it to judge.
 */
private fun fallbackDay(date: String, isTreatDay: Boolean): DayGoals =
    if (isTreatDay) {
        DayGoals(date, GoalOutcome.Met, GoalOutcome.Met)
    } else {
        DayGoals(date, GoalOutcome.NotLogged, GoalOutcome.NotLogged)
    }

@Composable
private fun MonthGrid(
    month: YearMonth,
    byDate: Map<String, DayGoals>,
    treatDates: Set<String>,
) {
    val today = remember { LocalDate.now() }
    val first = month.atDay(1)
    // DayOfWeek is Monday=1..Sunday=7; the grid starts on Sunday.
    val leading = first.dayOfWeek.value % 7

    FitnessCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = Space.x3),
    ) {
        Column(modifier = Modifier.padding(Space.x4)) {
            Text(
                text = first.format(monthTitle),
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.padding(bottom = Space.x2),
            )

            Row(modifier = Modifier.fillMaxWidth()) {
                WEEKDAYS.forEach { name ->
                    Text(
                        text = name,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            val cells = leading + month.lengthOfMonth()
            val weeks = (cells + 6) / 7

            repeat(weeks) { week ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = Space.x1),
                ) {
                    repeat(7) { column ->
                        val dayNumber = week * 7 + column - leading + 1
                        Box(
                            modifier = Modifier.weight(1f),
                            contentAlignment = Alignment.Center,
                        ) {
                            val date = if (dayNumber in 1..month.lengthOfMonth()) {
                                month.atDay(dayNumber)
                            } else {
                                null
                            }

                            // Days that have not happened yet are left blank
                            // rather than drawn: observeDailyTotals fills gaps
                            // with zeros, and a zero for tomorrow would draw as
                            // a day already failed.
                            if (date != null && !date.isAfter(today)) {
                                val iso = date.toString()
                                GoalHeart(
                                    day = byDate[iso] ?: fallbackDay(iso, iso in treatDates),
                                    size = 32.dp,
                                )
                            } else {
                                Spacer(Modifier.size(32.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}
