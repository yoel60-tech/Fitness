package com.fitness.app.feature.charts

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.fitness.app.ui.components.BarChart
import com.fitness.app.ui.components.ChartPoint
import com.fitness.app.ui.components.FitnessCard
import com.fitness.app.ui.components.SectionHeader
import com.fitness.app.ui.components.ValueUnit
import com.fitness.app.ui.components.formatCalories
import com.fitness.app.ui.components.formatGrams
import com.fitness.app.ui.theme.FitnessShape
import com.fitness.app.ui.components.AuroraBackground
import com.fitness.app.ui.theme.Space
import com.fitness.app.ui.theme.Tier
import com.fitness.app.ui.theme.fitness
import com.fitness.core.AppContainer
import com.fitness.core.model.DailySummary
import com.fitness.core.model.Profile
import com.fitness.core.repository.GoalTimeline
import com.fitness.core.repository.LoggedDays
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate
import kotlin.math.roundToInt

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

    @OptIn(ExperimentalCoroutinesApi::class)
    val hourly: StateFlow<Map<Int, Int>> = _range
        .flatMapLatest { range ->
            val today = LocalDate.now()
            container.meals.observeHourlyTotals(userId, today.minusDays(range.days), today)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    @OptIn(ExperimentalCoroutinesApi::class)
    val weekday: StateFlow<Map<Int, Double>> = _range
        .flatMapLatest { range ->
            val today = LocalDate.now()
            container.meals.observeWeekdayTotals(userId, today.minusDays(range.days), today)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    /**
     * What the goal was on each past day, so the chart measures a day against
     * the target it was lived under. Days older than the earliest recorded
     * change fall back to the current goal, which is the old behaviour.
     */
    val goalTimeline: StateFlow<GoalTimeline> =
        container.profiles.observeGoalTimeline(userId)
            .stateIn(
                viewModelScope,
                SharingStarted.WhileSubscribed(5_000),
                GoalTimeline(emptyList()),
            )

    // Loaded once — family membership rarely changes, unlike the range.
    private val _familyMembers = MutableStateFlow<List<Profile>>(emptyList())

    /**
     * Each member's goal history, keyed by uid. Loaded alongside the member
     * list so a member's percentage can be scored day by day against the goal
     * they actually had, instead of dividing a multi-week average by whatever
     * their target happens to be today.
     */
    private val _memberGoals = MutableStateFlow<Map<String, GoalTimeline>>(emptyMap())
    val memberGoals: StateFlow<Map<String, GoalTimeline>> = _memberGoals

    /** Each family member's own daily totals, kept separate — never pooled together. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val memberDays: StateFlow<Map<Profile, List<DailySummary>>> =
        combine(_familyMembers, _range) { members, range -> members to range }
            .flatMapLatest { (members, range) ->
                if (members.isEmpty()) {
                    flowOf(emptyMap())
                } else {
                    val today = LocalDate.now()
                    val from = today.minusDays(range.days)
                    combine(
                        members.map { member ->
                            // A member's data can be unreadable (e.g. they left the
                            // family after this list loaded) — skip them, don't
                            // take the whole comparison down. Emitting null (rather
                            // than letting the flow just complete) keeps combine()
                            // running for the members that do work.
                            container.meals.observeDailyTotals(member.id, from, today)
                                .map<List<DailySummary>, Pair<Profile, List<DailySummary>>?> { member to it }
                                .catch { emit(null) }
                        }
                    ) { pairs -> pairs.filterNotNull().toMap() }
                }
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    init {
        viewModelScope.launch {
            runCatching {
                val familyId = container.profiles.get(userId)?.familyId
                familyId?.let { container.profiles.familyMembers(it) }.orEmpty()
            }.onSuccess { members ->
                _familyMembers.value = members
                _memberGoals.value = members.associate { member ->
                    member.id to GoalTimeline.of(
                        runCatching { container.profiles.goalHistory(member.id) }
                            .getOrDefault(emptyList()),
                        member.dailyCalorieGoal,
                        member.dailyProteinGoal,
                    )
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
fun ChartsScreen(
    viewModel: ChartsViewModel,
    onBack: () -> Unit,
    onOpenGoals: () -> Unit,
) {
    val days by viewModel.days.collectAsStateWithLifecycle()
    val hourly by viewModel.hourly.collectAsStateWithLifecycle()
    val weekday by viewModel.weekday.collectAsStateWithLifecycle()
    val memberDays by viewModel.memberDays.collectAsStateWithLifecycle()
    val range by viewModel.range.collectAsStateWithLifecycle()
    val goalTimeline by viewModel.goalTimeline.collectAsStateWithLifecycle()
    val memberGoals by viewModel.memberGoals.collectAsStateWithLifecycle()

    // One definition of "a day that counts", used by every average on the
    // screen. The tiles used to filter empty days while the chart subtitles
    // averaged over everything, so the same period showed two numbers.
    val countedDays = remember(days) { LoggedDays.complete(days) }
    val hasAnyData = countedDays.isNotEmpty()

    AuroraBackground {

    Scaffold(

        containerColor = Color.Transparent,
        // Transparent has no contentColorFor, so it has to be named.
        contentColor = MaterialTheme.colorScheme.onSurface,
        topBar = {
            TopAppBar(
                title = { Text("גרפים") },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Transparent,
                ),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Default.ArrowForward, contentDescription = "חזור")
                    }
                },
                actions = {
                    // Lives here rather than on the home bar, which already
                    // carries four icons and a title. The calendar is a
                    // retrospective view and belongs beside the other one.
                    IconButton(onClick = onOpenGoals) {
                        Icon(Icons.Outlined.CalendarMonth, contentDescription = "לוח היעדים")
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
            // spacedBy rather than a trailing padding on each chip: under RTL a
            // logical `end` padding lands on the visual left and leaves an
            // asymmetric gutter.
            Row(
                modifier = Modifier.padding(top = Space.x2, bottom = Space.x4),
                horizontalArrangement = Arrangement.spacedBy(Space.x2),
            ) {
                Range.entries.forEach { option ->
                    FilterChip(
                        selected = range == option,
                        onClick = { viewModel.setRange(option) },
                        label = { Text(option.label) },
                        shape = FitnessShape.pill,
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = range == option,
                        ),
                    )
                }
            }

            if (!hasAnyData) {
                EmptyRange(onLonger = { viewModel.setRange(Range.QUARTER) }, range = range)
                return@Column
            }

            SummaryStrip(days = days, counted = countedDays)

            val caloriePoints = days.map {
                ChartPoint(
                    label = it.date.takeLast(2),
                    value = it.calories.toFloat(),
                    goal = goalTimeline.calorieGoalOn(it.date)?.toFloat(),
                )
            }
            val proteinPoints = days.map {
                ChartPoint(
                    label = it.date.takeLast(2),
                    value = it.protein.toFloat(),
                    goal = goalTimeline.proteinGoalOn(it.date)?.toFloat(),
                )
            }

            ChartCard(
                title = "קלוריות ליום",
                subtitle = averageLabel(countedDays.map { it.calories.toDouble() }, "קק\"ל"),
            ) {
                BarChart(
                    points = caloriePoints,
                    color = MaterialTheme.fitness.calories,
                    emphasizeLast = true,
                )
            }

            ChartCard(
                title = "חלבון ליום",
                subtitle = averageLabel(countedDays.map { it.protein }, "ג'"),
            ) {
                BarChart(
                    points = proteinPoints,
                    color = MaterialTheme.fitness.protein,
                    emphasizeLast = true,
                )
            }

            if (memberDays.size > 1) {
                FamilySection(memberDays = memberDays, memberGoals = memberGoals)
            }

            PatternsSection(hourly = hourly, weekday = weekday)

            Spacer(Modifier.height(Space.x8))
        }
    }
}
    }

/**
 * The answer to "how was my week", above the fold. All three numbers were
 * already being computed — they were just buried in chart subtitles.
 */
@Composable
private fun SummaryStrip(days: List<DailySummary>, counted: List<DailySummary>) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(Space.x2),
    ) {
        StatTile(
            modifier = Modifier.weight(1f),
            label = "ממוצע קלוריות",
            value = if (counted.isEmpty()) "—" else
                formatCalories(counted.map { it.calories }.average().roundToInt()),
            unit = "קק״ל",
            color = MaterialTheme.fitness.calories,
        )
        StatTile(
            modifier = Modifier.weight(1f),
            label = "ממוצע חלבון",
            value = if (counted.isEmpty()) "—" else
                formatGrams((counted.map { it.protein }.average() * 10).roundToInt() / 10.0),
            unit = "ג׳",
            color = MaterialTheme.fitness.protein,
        )
        StatTile(
            modifier = Modifier.weight(1f),
            // Named "counted" rather than "logged" because that is what the
            // averages beside it actually used — a half-logged day is in
            // neither number, and the tile has to say so.
            label = "ימים שנספרו",
            // A single LTR run, so the slash cannot be reordered by bidi.
            value = "${counted.size}/${days.size}",
            unit = "ימים",
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun StatTile(
    label: String,
    value: String,
    unit: String,
    color: Color,
    modifier: Modifier = Modifier,
) {
    FitnessCard(modifier = modifier) {
        Column(modifier = Modifier.padding(Space.x3)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            ValueUnit(
                value = value,
                unit = unit,
                valueStyle = MaterialTheme.typography.titleLarge,
                valueColor = color,
                modifier = Modifier.padding(top = Space.x1),
            )
        }
    }
}

/**
 * A shared household, not a leaderboard. Each person is measured against their
 * own goal and nothing else — never two people on one axis, never an ordering.
 */
@Composable
private fun FamilySection(
    memberDays: Map<Profile, List<DailySummary>>,
    memberGoals: Map<String, GoalTimeline>,
) {
    val series = MaterialTheme.fitness.series

    SectionHeader(
        title = "המשפחה",
        modifier = Modifier.padding(top = Space.x6, bottom = Space.x2),
    )

    // Fixed order so the colours never shuffle between sessions.
    memberDays.entries
        .sortedBy { it.key.id }
        .forEachIndexed { index, (member, daily) ->
            MemberCard(
                member = member,
                daily = daily,
                goals = memberGoals[member.id],
                accent = series[index % series.size],
                modifier = Modifier.padding(bottom = Space.x2),
            )
        }
}

@Composable
private fun MemberCard(
    member: Profile,
    daily: List<DailySummary>,
    goals: GoalTimeline?,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    val logged = LoggedDays.complete(daily)
    val average = logged.map { it.calories }.average().takeIf { logged.isNotEmpty() }

    // The mean of each day's own percentage, not the mean divided by today's
    // goal: over a period spanning a goal change the latter compares each day
    // against a target most of them were never held to.
    val timeline = goals ?: GoalTimeline(
        emptyList(),
        member.dailyCalorieGoal to member.dailyProteinGoal,
    )
    val dailyPercents = logged.mapNotNull { day ->
        timeline.calorieGoalOn(day.date)
            ?.takeIf { it > 0 }
            ?.let { day.calories.toDouble() / it * 100 }
    }
    val percent = dailyPercents.average().takeIf { dailyPercents.isNotEmpty() }?.roundToInt()
    val name = member.displayName ?: "משתמש"

    FitnessCard(modifier = modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(Space.x4)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Space.x3),
            ) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(accent.copy(alpha = 0.18f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = name.take(1),
                        style = MaterialTheme.typography.titleSmall,
                        color = accent,
                    )
                }
                Text(text = name, style = MaterialTheme.typography.titleMedium)
            }

            Spacer(Modifier.height(Space.x3))

            if (percent == null) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(Space.x2),
                    verticalAlignment = Alignment.Bottom,
                ) {
                    Text(
                        text = "אין יעד",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (average != null) {
                        ValueUnit(
                            value = formatCalories(average.roundToInt()),
                            unit = "קק״ל בממוצע",
                        )
                    }
                }
            } else {
                // Percent of their own goal is the only figure that is fair to
                // show next to someone else's.
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(FitnessShape.pill)
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(fraction = (percent / 100f).coerceIn(0f, 1f))
                            .height(8.dp)
                            .clip(FitnessShape.pill)
                            .background(accent),
                    )
                }
                Text(
                    text = "$percent% מהיעד האישי",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = Space.x2),
                )
            }

            // Consistency is the shared signal worth reinforcing in a household
            // tracker: it rewards logging, not eating less.
            Row(
                modifier = Modifier.padding(top = Space.x2),
                horizontalArrangement = Arrangement.spacedBy(Space.x1),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "נרשמו ${logged.size}/${daily.size} ימים",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.weight(1f))
                daily.takeLast(14).forEach { day ->
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(
                                if (day.calories > 0) accent
                                else MaterialTheme.colorScheme.surfaceContainerHighest
                            ),
                    )
                }
            }
        }
    }
}

/**
 * Interesting once a month, not every visit — so it starts collapsed instead of
 * pushing the charts that matter below the fold.
 */
@Composable
private fun PatternsSection(hourly: Map<Int, Int>, weekday: Map<Int, Double>) {
    var expanded by remember { mutableStateOf(false) }

    Column(modifier = Modifier.padding(top = Space.x6)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(FitnessShape.card)
                .clickable { expanded = !expanded }
                .padding(vertical = Space.x2),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "דפוסים",
                style = MaterialTheme.typography.titleMedium,
            )
            Icon(
                imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                contentDescription = if (expanded) "סגור" else "הצג דפוסים",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically(),
            exit = shrinkVertically(),
        ) {
            Column {
                val hourPoints = hourly.entries.sortedBy { it.key }
                    .map { (hour, calories) ->
                        ChartPoint(hour.toString().padStart(2, '0'), calories.toFloat())
                    }
                ChartCard(title = "חלוקה לפי שעות ביום", subtitle = "סה\"כ קלוריות לכל שעה") {
                    BarChart(
                        points = hourPoints,
                        color = MaterialTheme.colorScheme.tertiary,
                        height = 140.dp,
                    )
                }

                val weekdayPoints = weekOrderedWeekdays().map { day ->
                    ChartPoint(hebrewWeekdayLabel(day), (weekday[day.value] ?: 0.0).toFloat())
                }
                ChartCard(title = "ממוצע לפי יום בשבוע", subtitle = "ממוצע קלוריות ליום שנרשם") {
                    BarChart(
                        points = weekdayPoints,
                        color = MaterialTheme.fitness.calories,
                        height = 140.dp,
                    )
                }
            }
        }
    }
}

@Composable
private fun EmptyRange(range: Range, onLonger: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 64.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            imageVector = Icons.Outlined.BarChart,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.outlineVariant,
            modifier = Modifier.size(48.dp),
        )
        Text(
            text = "אין עדיין נתונים לתקופה הזו",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = Space.x3),
        )
        if (range != Range.QUARTER) {
            androidx.compose.material3.TextButton(onClick = onLonger) {
                Text("החלף לטווח ארוך יותר")
            }
        }
    }
}

/** Sunday first, matching the Israeli week — the ISO values are Monday(1)..Sunday(7). */
private fun weekOrderedWeekdays(): List<DayOfWeek> =
    listOf(
        DayOfWeek.SUNDAY, DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY,
        DayOfWeek.THURSDAY, DayOfWeek.FRIDAY, DayOfWeek.SATURDAY,
    )

private fun hebrewWeekdayLabel(day: DayOfWeek): String = when (day) {
    DayOfWeek.SUNDAY -> "א'"
    DayOfWeek.MONDAY -> "ב'"
    DayOfWeek.TUESDAY -> "ג'"
    DayOfWeek.WEDNESDAY -> "ד'"
    DayOfWeek.THURSDAY -> "ה'"
    DayOfWeek.FRIDAY -> "ו'"
    DayOfWeek.SATURDAY -> "ש'"
}

@Composable
private fun ChartCard(title: String, subtitle: String, content: @Composable () -> Unit) {
    FitnessCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = Space.x3),
        container = Tier.content,
    ) {
        Column(modifier = Modifier.padding(Space.x4)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            if (subtitle.isNotBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Column(modifier = Modifier.padding(top = Space.x3)) { content() }
        }
    }
}

/** Averages only over days that actually have entries — empty days would skew it. */
private fun averageLabel(values: List<Double>, unit: String): String {
    val logged = values.filter { it > 0 }
    if (logged.isEmpty()) return ""
    return "ממוצע: ${Math.round(logged.average())} $unit ליום שנרשם"
}
