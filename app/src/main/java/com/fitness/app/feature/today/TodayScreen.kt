package com.fitness.app.feature.today

import android.util.Log
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.MonitorWeight
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.CloudQueue
import androidx.compose.material.icons.outlined.HelpOutline
import androidx.compose.material.icons.outlined.RestaurantMenu
import androidx.compose.material.icons.outlined.FitnessCenter
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.fitness.app.health.BurnSummary
import com.fitness.app.health.HealthDataSource
import com.fitness.app.ui.components.AuroraBackground
import com.fitness.app.ui.components.CelebrationEvent
import com.fitness.app.ui.components.CelebrationOverlay
import com.fitness.app.ui.components.GlassCard
import com.fitness.app.ui.components.GoalHeart
import com.fitness.app.ui.components.SolidCard
import com.fitness.app.ui.components.PaceOrb
import com.fitness.app.ui.components.PaceOrbLegend
import com.fitness.app.ui.components.ProteinBlocks
import com.fitness.app.ui.components.GradeMeter
import com.fitness.app.ui.components.FitnessCard
import com.fitness.app.widget.TodayWidgetProvider
import com.fitness.app.widget.WidgetSummaryStore
import com.fitness.app.ui.components.GoalState
import com.fitness.app.ui.components.ProgressRing
import com.fitness.app.ui.components.ProteinMeter
import com.fitness.app.ui.components.SectionHeader
import com.fitness.app.ui.components.StatusPill
import com.fitness.app.ui.components.MacroValue
import com.fitness.app.ui.components.ValueUnit
import com.fitness.app.ui.components.calorieGlance
import com.fitness.app.ui.components.formatCalories
import com.fitness.app.ui.components.formatGrams
import com.fitness.app.ui.theme.FitnessShape
import com.fitness.app.ui.theme.HeroCaptionStyle
import com.fitness.app.ui.theme.HomeMetric
import com.fitness.app.ui.theme.LocalHomeMetrics
import com.fitness.app.ui.theme.Space
import com.fitness.app.ui.theme.Tier
import com.fitness.app.ui.theme.fitness
import com.fitness.core.AppContainer
import com.fitness.core.repository.DayGoalOutcomes
import com.fitness.core.repository.DayGoals
import com.fitness.core.repository.TreatDayPhrases
import com.fitness.core.repository.TreatDays
import com.fitness.core.repository.TreatEligibility
import com.fitness.core.repository.TreatMarks
import com.fitness.core.model.DailySummary
import com.fitness.core.model.MealEntry
import com.fitness.core.model.QuickAddEntry
import com.fitness.core.model.SavedMeal
import com.fitness.core.repository.DayGrades
import com.fitness.core.repository.GradeLevel
import com.fitness.core.repository.DayPace
import com.fitness.core.repository.PaceState
import com.fitness.core.repository.FrequentBand
import com.fitness.core.repository.HomeSections
import com.fitness.core.repository.SavedSuggestions
import com.fitness.core.repository.MealPatterns
import com.fitness.core.repository.asQuickAdd
import com.fitness.core.repository.SavedListOrder
import com.fitness.core.repository.toMealItem
import com.fitness.core.sync.WearSync
import com.fitness.core.util.DateTimes
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import java.time.LocalTime
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

class TodayViewModel(
    private val container: AppContainer,
    private val appContext: android.content.Context,
) : ViewModel() {

    private val userId = container.currentUserId.orEmpty()
    private val health = HealthDataSource(appContext)

    private val _date = MutableStateFlow(LocalDate.now())
    val date: StateFlow<LocalDate> = _date

    /** The calendar day as of the last sync; the process can outlive it. */
    private val _today = MutableStateFlow(LocalDate.now())

    /** True from a pull until the sync it asked for ends. */
    private val _refreshing = MutableStateFlow(false)
    val refreshing: StateFlow<Boolean> = _refreshing

    /** Why the last sync with the server failed, or null if it did not. */
    private val _syncError = MutableStateFlow<String?>(null)
    val syncError: StateFlow<String?> = _syncError

    private var syncJob: Job? = null
    private var resumedBefore = false

    /**
     * Calories burned and steps, display only — this number never feeds back
     * into the goal. Null whenever there is nothing to show (no permission, no
     * data yet, or looking at a day other than today), which the screen reads
     * as "hide the row" rather than as an error.
     */
    private val _burn = MutableStateFlow<BurnSummary?>(null)
    val burn: StateFlow<BurnSummary?> = _burn

    /** Null until the profile loads; saved meals live under the family document. */
    private val familyId = MutableStateFlow<String?>(null)

    /** Shown on the widget, so a shared home screen says whose numbers these are. */
    private val displayName = MutableStateFlow<String?>(null)

    /** Only ever used to choose how a compliment is phrased. Null until loaded. */
    private val sex = MutableStateFlow<String?>(null)

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val summary: StateFlow<DailySummary> = _date
        .flatMapLatest { day ->
            container.meals.observeDailySummary(
                uid = userId,
                date = day,
                goals = container.profiles.observeGoalTimeline(userId),
            )
        }
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5_000),
            DailySummary.empty(LocalDate.now().toString()),
        )

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val entries: StateFlow<List<MealEntry>> = _date
        .flatMapLatest { day -> container.meals.observeDay(userId, day) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /**
     * Every day marked as a treat day.
     *
     * Deliberately NOT collapsed to an empty set on failure, unlike every other
     * flow on this screen. Empty here is a claim that no day is marked, and
     * acting on that claim is how somebody spends two treat days in one week.
     */
    val treatMarks: StateFlow<TreatMarks> =
        (if (userId.isEmpty()) flowOf(TreatMarks.UNKNOWN) else container.treatDays.observeAll(userId))
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TreatMarks.UNKNOWN)

    /** Whether the day being looked at may be marked, and if not, why. */
    val treatEligibility: StateFlow<TreatEligibility> =
        combine(_date, treatMarks) { day, marks ->
            // Re-read today on every emission rather than capturing it once:
            // this screen survives midnight, and a stale "today" would refuse
            // a day that has since happened.
            TreatDays.eligibility(day, marks, LocalDate.now())
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TreatEligibility.Unknown)

    /** The words for the day being looked at, once it is marked. */
    val treatPhrase: StateFlow<String> =
        combine(_date, sex) { day, who -> TreatDayPhrases.of(day.toString(), who) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), "")

    /**
     * The last week, judged against the goals that were in force on each day.
     *
     * Anchored to today rather than to the day being browsed: this row is a
     * standing "how is the week going", and having it slide around as somebody
     * pages back through history would make it answer a different question on
     * every tap.
     *
     * Seven days is a cheap read — the calendar screen asks for a year, this
     * asks for a week — so it can live on the busiest screen in the app.
     */
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val week: StateFlow<List<DayGoals>> = _today.flatMapLatest { today ->
        combine(
            container.meals.observeDailyTotals(userId, today.minusDays(WEEK - 1), today),
            container.profiles.observeGoalTimeline(userId),
            treatMarks,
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
            .catch { emit(emptyList()) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /**
     * The one-tap row, in three bands: what the family pinned, what it eats a
     * lot, and what was just saved.
     *
     * Meals and items are merged here. They stay separate collections because
     * they are *matched* by different rules, but this row asks "what do we eat
     * a lot?" — a question with no reason to care which collection an answer
     * came from. Until this shipped the row showed meals only, so half the
     * saved food was invisible on the busiest screen in the app.
     *
     * Pinned entries are filtered by [userId]: the saved list is shared, the
     * top of a home screen is not.
     */
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val allSaved: StateFlow<List<QuickAddEntry>> = familyId
        .flatMapLatest { family ->
            combine(
                container.savedMeals.observeAll(family, userId),
                container.savedItems.observeAll(family, userId),
            ) { meals, items -> meals.map { it.asQuickAdd() } + items.map { it.asQuickAdd() } }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /**
     * Eight weeks of entries, for the pattern engine.
     *
     * Long enough that a weekly habit shows up several times, short enough that
     * it is a few hundred rows rather than a year of them. Read once here and
     * shared, so no other screen opens a second listener over the same span.
     */
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val history: StateFlow<List<MealEntry>> = _today
        .flatMapLatest { today ->
            if (userId.isEmpty()) flowOf(emptyList())
            else container.meals.observeRange(userId, today.minusDays(55), today)
        }
        .catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /**
     * What is usually eaten around now, narrowed to things that can be logged
     * in one tap.
     *
     * A pattern hit that was never saved has no numbers behind it, so it cannot
     * go in a quick-add row — it would be a suggestion you can look at and not
     * act on. Those are still visible through the repeat action on the meal
     * list instead.
     */
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val nowUsually: StateFlow<List<QuickAddEntry>> = combine(history, allSaved) { entries, saved ->
        if (entries.isEmpty() || saved.isEmpty()) return@combine emptyList()
        val minute = LocalTime.now().let { it.hour * 60 + it.minute }
        val bySavedName = saved.associateBy { SavedSuggestions.sameNameKey(it.name) }
        MealPatterns.atTimeOfDay(entries, minute, limit = MAX_QUICK_ADD_CHIPS)
            .mapNotNull { bySavedName[SavedSuggestions.sameNameKey(it.name)] }
    }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** The three standing bands, minus anything the time-of-day row already offers. */
    val quickAdd: StateFlow<HomeSections<QuickAddEntry>> =
        combine(allSaved, nowUsually) { saved, usual ->
            val shown = usual.map { "${it.isMeal}:${it.id}" }.toSet()
            SavedListOrder.home(
                saved.filterNot { "${it.isMeal}:${it.id}" in shown },
                userId,
                MAX_QUICK_ADD_CHIPS,
            )
        }
            .stateIn(
                viewModelScope,
                SharingStarted.WhileSubscribed(5_000),
                HomeSections(emptyList(), emptyList(), emptyList()),
            )

    @Suppress("unused")
    private val unusedWatchFeedPlaceholder: StateFlow<List<SavedMeal>> = familyId
        .flatMapLatest { container.savedMeals.observeAll(it, userId) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    init {
        // These flows are live Firestore listeners. [onResume] covers the case
        // where they have stopped hearing from the server.
        // Keep the watch tile in step with whatever the phone is showing.
        viewModelScope.launch {
            summary.collect { current ->
                if (current.date == LocalDate.now().toString()) {
                    runCatching { WearSync.push(appContext, current) }
                    // The launcher draws the widget from a cache, in its own
                    // process, long after this app is gone — so the numbers
                    // have to be handed over while we still have them.
                    runCatching {
                        WidgetSummaryStore.save(appContext, current, displayName.value)
                        TodayWidgetProvider.refresh(appContext)
                    }
                }
            }
        }
        viewModelScope.launch {
            val profile = runCatching { container.profiles.get(userId) }.getOrNull()
            familyId.value = profile?.familyId
            displayName.value = profile?.displayName
            sex.value = profile?.sex
        }
        // The watch has no Firestore session, so the list it offers can only be
        // one the phone hands it.
        viewModelScope.launch {
            // The same ranking the home row uses, so what is one tap away here
            // is one tap away there. Flattened first, so saved items travel
            // too — they were invisible on the watch, which is half the library.
            // nowUsually first, and it must be included: quickAdd deliberately
            // excludes what that band already shows, so pushing quickAdd alone
            // would strip the watch of exactly the foods most likely to be
            // logged right now.
            combine(nowUsually, quickAdd) { usual, sections ->
                usual + sections.pinned + sections.frequent + sections.newest
            }.collect { ranked ->
                runCatching { WearSync.pushSavedEntries(appContext, ranked) }
            }
        }
        refreshBurn()
    }

    /** The screen came to the front: first opening, or a return to it. */
    fun onResume() {
        // A first opening has a new connection already, and tearing it down
        // would fail the one-off reads that init is still making.
        sync(reconnect = resumedBefore)
        resumedBefore = true
    }

    fun onPullToRefresh() {
        _refreshing.value = true
        sync(reconnect = true)
    }

    private fun sync(reconnect: Boolean) {
        rollOverDay()
        refreshBurn()
        if (userId.isEmpty()) {
            _refreshing.value = false
            return
        }
        // The one already running answers for this call too.
        if (syncJob?.isActive == true) return
        syncJob = viewModelScope.launch {
            try {
                withTimeout(SYNC_TIMEOUT_MS) {
                    if (reconnect) container.meals.reconnect()
                    val today = _today.value
                    val weekStart = today.minusDays(WEEK - 1)
                    container.meals.syncFromServer(userId, weekStart, today)
                    val shown = _date.value
                    if (shown.isBefore(weekStart)) {
                        container.meals.syncFromServer(userId, shown, shown)
                    }
                }
                _syncError.value = null
            } catch (e: TimeoutCancellationException) {
                reportSyncFailure(e)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                reportSyncFailure(e)
            } finally {
                _refreshing.value = false
            }
        }
    }

    private fun reportSyncFailure(e: Exception) {
        Log.w("TodayViewModel", "Sync from server failed", e)
        val denied = (e as? FirebaseFirestoreException)?.code ==
            FirebaseFirestoreException.Code.PERMISSION_DENIED
        _syncError.value =
            if (denied) "אין הרשאה לקרוא מהשרת · כדאי להתנתק ולהתחבר מחדש"
            else "הסנכרון עם השרת נכשל, ייתכן שהנתונים לא מעודכנים. משיכה למטה תנסה שוב"
    }

    /** Moves "today" forward after midnight, unless an older day is being read. */
    private fun rollOverDay() {
        val now = LocalDate.now()
        val previous = _today.value
        if (now == previous) return
        if (_date.value == previous) _date.value = now
        _today.value = now
    }

    /** Health Connect has no live listener, so this is a point-in-time read. */
    fun refreshBurn() {
        if (_date.value != LocalDate.now()) {
            _burn.value = null
            return
        }
        viewModelScope.launch {
            val profile = runCatching { container.profiles.get(userId) }.getOrNull()
            _burn.value = runCatching { health.todaySummary(profile) }.getOrNull()
        }
    }

    fun previousDay() { _date.value = _date.value.minusDays(1); refreshBurn() }

    fun nextDay() {
        // Logging into the future isn't meaningful; stop at today.
        if (_date.value.isBefore(LocalDate.now())) _date.value = _date.value.plusDays(1)
        refreshBurn()
    }

    fun goToToday() { _date.value = LocalDate.now(); refreshBurn() }

    /**
     * Logs a saved meal straight to now — no AI call, works offline. Mirrors
     * `SavedMealsViewModel.quickAdd`, and hands back the new entry id so the
     * snackbar can offer a working undo.
     */
    fun quickAdd(entry: QuickAddEntry, onAdded: (String) -> Unit) {
        if (userId.isEmpty()) return
        val entryId = container.meals.saveEntry(
            uid = userId,
            eatenAtMillis = System.currentTimeMillis(),
            rawText = entry.name,
            items = listOf(entry.toMealItem()),
            source = MealEntry.SOURCE_SAVED,
        )
        // What lifts this up the row next time.
        familyId.value?.let { family ->
            if (entry.isMeal) container.savedMeals.recordUse(family, entry.id)
            else container.savedItems.recordUse(family, entry.id)
        }
        onAdded(entryId)
    }

    /**
     * Logs the same foods again, at the current time.
     *
     * Works on any entry, saved or not — most of what a household eats twice
     * was never saved as anything, and re-typing it is the tax this removes.
     * Costs nothing: the items are copied, so no AI call and no estimate that
     * disagrees with the meal it came from.
     */
    fun repeatEntry(entry: MealEntry, onAdded: (String) -> Unit) {
        if (userId.isEmpty() || entry.items.isEmpty()) return
        val entryId = container.meals.saveEntry(
            uid = userId,
            eatenAtMillis = System.currentTimeMillis(),
            rawText = entry.rawText.ifBlank { entry.items.joinToString(", ") { it.name } },
            items = entry.items,
            source = entry.source,
        )
        onAdded(entryId)
    }

    fun undoQuickAdd(entryId: String) {
        if (userId.isEmpty()) return
        container.meals.deleteEntry(userId, entryId)
    }

    // ---- treat days ----

    private val _celebration = MutableStateFlow<CelebrationEvent?>(null)

    /** Fired once by [markTreatDay] and never derived from stored state. */
    val celebration: StateFlow<CelebrationEvent?> = _celebration

    /**
     * Marks [date] as this week's treat day, and celebrates it.
     *
     * [date] is passed in rather than read back off `_date`, so a day that
     * rolled over between the tap and here cannot mark the wrong one.
     *
     * The eligibility check is repeated even though the button was only enabled
     * when it passed: the marks are live, and a second device could have
     * changed the answer while the screen sat open.
     *
     * The write is not awaited, like every other write in this app — it lands
     * in the local cache immediately and syncs later, so the confetti is not
     * held hostage to a signal. If it is ultimately rejected the listener will
     * say so and the row will go back to offering the day.
     */
    fun markTreatDay(date: LocalDate, origin: Offset) {
        if (userId.isEmpty()) return
        val marks = treatMarks.value
        if (TreatDays.eligibility(date, marks, LocalDate.now()) != TreatEligibility.Available) return

        container.treatDays.mark(userId, date)
        _celebration.value = CelebrationEvent(
            // The event's own stamp. Never the date, never anything readable
            // back from Firestore — see CelebrationEvent.id.
            id = System.currentTimeMillis(),
            phrase = TreatDayPhrases.of(date.toString(), sex.value),
            origin = origin,
        )
    }

    /** Frees the week again. Deliberately quiet — no confetti for taking it back. */
    fun unmarkTreatDay(date: LocalDate) {
        if (userId.isEmpty()) return
        container.treatDays.unmark(userId, date)
    }

    fun celebrationFinished(id: Long) {
        if (_celebration.value?.id == id) _celebration.value = null
    }

    companion object {
        fun factory(container: AppContainer, context: android.content.Context): ViewModelProvider.Factory =
            viewModelFactory {
                initializer { TodayViewModel(container, context.applicationContext) }
            }
    }
}

private const val MAX_QUICK_ADD_CHIPS = 6

/** Days in the home-screen goal row. */
private const val WEEK = 7L

/** Past this a sync counts as failed, so the spinner never hangs. */
private const val SYNC_TIMEOUT_MS = 15_000L

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TodayScreen(
    viewModel: TodayViewModel,
    onAddMeal: () -> Unit,
    onEditEntry: (String) -> Unit,
    onOpenSaved: () -> Unit,
    onOpenCharts: () -> Unit,
    onOpenMeasurements: () -> Unit,
    onOpenGoals: () -> Unit,
    onOpenWorkouts: () -> Unit,
    onComposeFrom: (QuickAddEntry) -> Unit,
    onOpenSettings: () -> Unit,
) {
    val summary by viewModel.summary.collectAsStateWithLifecycle()
    val week by viewModel.week.collectAsStateWithLifecycle()
    val treatEligibility by viewModel.treatEligibility.collectAsStateWithLifecycle()
    val treatPhrase by viewModel.treatPhrase.collectAsStateWithLifecycle()
    val celebration by viewModel.celebration.collectAsStateWithLifecycle()
    val entries by viewModel.entries.collectAsStateWithLifecycle()
    val date by viewModel.date.collectAsStateWithLifecycle()
    val quickAdd by viewModel.quickAdd.collectAsStateWithLifecycle()
    val nowUsually by viewModel.nowUsually.collectAsStateWithLifecycle()
    val burn by viewModel.burn.collectAsStateWithLifecycle()

    val listState = rememberLazyListState()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val scrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior()

    // Everything time-of-day-judged on this screen — the pace orb, the day
    // grade — reads this instead of calling LocalTime.now() itself. See
    // rememberMinuteOfDay for why that matters.
    val minuteOfDay = rememberMinuteOfDay()
    val isRefreshing by viewModel.refreshing.collectAsStateWithLifecycle()
    val syncError by viewModel.syncError.collectAsStateWithLifecycle()

    // ON_RESUME is also delivered when the observer is added to a screen that
    // is already resumed, so this covers opening as well as returning.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) viewModel.onResume()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val isToday = date == LocalDate.now()
    val hasPending = entries.any { it.pendingWrite }

    AuroraBackground {

    Scaffold(

        containerColor = Color.Transparent,
        // Transparent has no contentColorFor, so it has to be named.
        contentColor = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            TopAppBar(
                title = { Text(dayTitle(date)) },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Transparent,
                    scrolledContainerColor = Color.Transparent,
                ),
                actions = {
                    IconButton(onClick = onOpenSaved) {
                        Icon(Icons.Outlined.BookmarkBorder, contentDescription = "מנות קבועות")
                    }
                    IconButton(onClick = onOpenCharts) {
                        Icon(Icons.Outlined.BarChart, contentDescription = "גרפים")
                    }
                    IconButton(onClick = onOpenWorkouts) {
                        Icon(Icons.Outlined.FitnessCenter, contentDescription = "האימונים שלי")
                    }
                    IconButton(onClick = onOpenMeasurements) {
                        Icon(Icons.Outlined.MonitorWeight, contentDescription = "מדידות")
                    }
                    IconButton(onClick = onOpenSettings) {
                        Icon(Icons.Outlined.Settings, contentDescription = "הגדרות")
                    }
                },
                scrollBehavior = scrollBehavior,
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = onAddMeal,
                expanded = entries.isEmpty() || listState.firstVisibleItemIndex == 0,
                icon = { Icon(Icons.Default.Add, contentDescription = null) },
                text = { Text("מה אכלת?") },
                shape = FitnessShape.fab,
            )
        },
    ) { padding ->
        // Pull to sync with the server, and to re-read the clock and Health
        // Connect.
        PullToRefreshBox(
            isRefreshing = isRefreshing,
            onRefresh = {
                minuteOfDay.refresh()
                viewModel.onPullToRefresh()
            },
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
        Column(
            modifier = Modifier
                .fillMaxSize(),
        ) {
            if (hasPending) PendingSyncBanner()
            syncError?.let { SyncErrorBanner(it) }

            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = Space.gutter,
                    end = Space.gutter,
                    top = Space.x2,
                    // Clear the extended FAB.
                    bottom = 96.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(Space.between),
            ) {
                item {
                    DayStrip(
                        date = date,
                        isToday = isToday,
                        onPrevious = viewModel::previousDay,
                        onNext = viewModel::nextDay,
                        onToday = viewModel::goToToday,
                    )
                }

                item {
                    HeroCard(
                        summary = summary,
                        minuteOfDay = minuteOfDay.value,
                        onSetGoal = onOpenSettings,
                    )
                }

                item {
                    MacroChips(summary = summary, metrics = LocalHomeMetrics.current.current)
                }


                item {
                    TreatDayRow(
                        date = date,
                        eligibility = treatEligibility,
                        phrase = treatPhrase,
                        onMark = { origin -> viewModel.markTreatDay(date, origin) },
                        onUnmark = { viewModel.unmarkTreatDay(date) },
                    )
                }

                if (week.isNotEmpty()) {
                    item { GoalWeekCard(week = week, onOpenGoals = onOpenGoals) }
                }

                // Only for today: grading a day you are looking back at, and
                // telling its owner to "close the gap", is advice about a day
                // that already ended.
                if (isToday) {
                    val grade = DayGrades.of(summary, minuteOfDay.value)
                    if (grade.level != GradeLevel.Unknown) {
                        item {
                            FitnessCard(modifier = Modifier.fillMaxWidth()) {
                                GradeMeter(
                                    filled = grade.level.filled,
                                    headline = grade.headline,
                                    note = grade.note,
                                    modifier = Modifier.padding(
                                        horizontal = Space.x5,
                                        vertical = Space.x4,
                                    ),
                                )
                            }
                        }
                    }
                }

                // Purely informational — this number never feeds back into the
                // goal above. Absent entirely rather than shown as a zero when
                // Health Connect has nothing to say.
                burn?.let { item { BurnRow(burn = it, consumed = summary.calories) } }

                if (!quickAdd.isEmpty || nowUsually.isNotEmpty()) {
                    item {
                        QuickAddSection(
                            sections = quickAdd,
                            nowUsually = nowUsually,
                            // Tapping opens the meal with this already in it,
                            // rather than logging it on the spot. A suggestion
                            // is rarely the whole meal — chicken breast is a
                            // thing you eat WITH something — and logging it
                            // outright left no way to add the rest without
                            // reopening what was just written.
                            onCompose = onComposeFrom,
                            onQuickAdd = { entry ->
                                viewModel.quickAdd(entry) { entryId ->
                                    scope.launch {
                                        val result = snackbarHostState.showSnackbar(
                                            message = "${entry.name} נוסף ליומן",
                                            actionLabel = "בטל",
                                            duration = SnackbarDuration.Short,
                                        )
                                        if (result == SnackbarResult.ActionPerformed) {
                                            viewModel.undoQuickAdd(entryId)
                                        }
                                    }
                                }
                            },
                            onSeeAll = onOpenSaved,
                        )
                    }
                }

                item {
                    SectionHeader(
                        title = "ארוחות היום",
                        modifier = Modifier.padding(top = Space.x2),
                        trailing = {
                            if (entries.isNotEmpty()) {
                                ValueUnit(
                                    value = formatCalories(summary.calories),
                                    unit = "קק״ל",
                                )
                            }
                        },
                    )
                }

                if (entries.isEmpty()) {
                    item { EmptyDay(isToday = isToday) }
                } else {
                    // The query is oldest-first (charts rely on that order for
                    // their own aggregation) — reversed only here, for display,
                    // so the meal just added is the one you see first.
                    val recentFirst = entries.asReversed()
                    item {
                        FitnessCard(modifier = Modifier.fillMaxWidth()) {
                            Column {
                                recentFirst.forEachIndexed { index, entry ->
                                    MealRow(
                                        entry = entry,
                                        onClick = { onEditEntry(entry.id) },
                                        onRepeat = {
                                            viewModel.repeatEntry(entry) { newId ->
                                                scope.launch {
                                                    val result = snackbarHostState.showSnackbar(
                                                        message = "נוסף שוב",
                                                        actionLabel = "בטל",
                                                        duration = SnackbarDuration.Short,
                                                    )
                                                    if (result == SnackbarResult.ActionPerformed) {
                                                        viewModel.undoQuickAdd(newId)
                                                    }
                                                }
                                            }
                                        },
                                    )
                                    if (index != recentFirst.lastIndex) {
                                        HorizontalDivider(
                                            thickness = 1.dp,
                                            color = MaterialTheme.colorScheme.outlineVariant,
                                            modifier = Modifier.padding(start = Space.x4),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        }
    }

    // A sibling of the Scaffold inside AuroraBackground's Box, declared last
    // so it draws last. It has no pointer input of its own, so the screen
    // stays fully usable while it runs.
    CelebrationOverlay(
        event = celebration,
        onFinished = viewModel::celebrationFinished,
    )
}
    }

private val shortDate = DateTimeFormatter.ofPattern("d.M", Locale("he"))

/**
 * Spend, or have spent, this week's treat day.
 *
 * On the home screen rather than in the calendar because the decision is about
 * a day you are already looking at, and because the calendar is where you go to
 * see what happened, not to change it.
 *
 * Four states, and the blocked one names its date rather than just refusing: a
 * disabled button that says nothing is a puzzle, and the answer is one the app
 * already knows.
 */
@Composable
private fun TreatDayRow(
    date: LocalDate,
    eligibility: TreatEligibility,
    phrase: String,
    onMark: (Offset) -> Unit,
    onUnmark: () -> Unit,
) {
    // A day that has not happened has nothing to offer, and the day arrows
    // already stop you getting here. Nothing to draw rather than a refusal.
    if (eligibility == TreatEligibility.FutureDate) return

    val isToday = date == LocalDate.now()

    if (eligibility == TreatEligibility.AlreadyMarked) {
        FitnessCard(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = Space.x4, end = Space.x2, top = Space.x2, bottom = Space.x2),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("יום פינוק", style = MaterialTheme.typography.titleSmall)
                    Text(
                        text = phrase,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                // No confirmation dialog: the label says exactly what happens,
                // and marking again is one tap away.
                TextButton(onClick = onUnmark) { Text("בטל סימון") }
            }
        }
        return
    }

    // Where the tap happened, in window coordinates, so the confetti can start
    // from the button. Captured here and read at click time — the button lives
    // in a LazyColumn and its coordinates are only valid while it is composed.
    var origin by remember { mutableStateOf(Offset.Unspecified) }

    FitnessCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(Space.x4)) {
            OutlinedButton(
                onClick = { onMark(origin) },
                enabled = eligibility == TreatEligibility.Available,
                modifier = Modifier
                    .fillMaxWidth()
                    .onGloballyPositioned {
                        origin = it.positionInWindow() +
                            Offset(it.size.width / 2f, it.size.height / 2f)
                    },
                shape = FitnessShape.button,
            ) {
                Text(
                    // A past day names itself. Marking the wrong date because
                    // the button said "today" would be silently expensive —
                    // it costs the whole week.
                    text = if (isToday) "סמן יום פינוק" else "סמן את ${date.format(shortDate)} כיום פינוק",
                    style = MaterialTheme.typography.labelLarge,
                )
            }

            Text(
                text = when (eligibility) {
                    is TreatEligibility.Blocked -> blockedReason(eligibility, isToday)
                    TreatEligibility.Unknown -> "טוען את ימי הפינוק…"
                    else -> "יום פינוק ממלא את הלב ושומר על הרצף. אפשר לסמן יום אחד בכל שבעה ימים."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = Space.x2),
            )
        }
    }
}

/**
 * Why a day is refused, in the terms that day is being looked at.
 *
 * "The next one is available on X" is the right sentence for today and the
 * wrong one for a day in the past — there, the useful fact is which treat day
 * this one sits too close to.
 */
private fun blockedReason(blocked: TreatEligibility.Blocked, isToday: Boolean): String {
    val dates = blocked.conflicts.joinToString(" ו-") { it.format(shortDate) }
    return if (isToday) {
        val next = TreatDays.nextAvailable(
            TreatMarks(blocked.conflicts.toSet(), emptyMap(), loaded = true),
            LocalDate.now(),
        )
        "כבר היה פינוק ב-$dates. הבא זמין ב-${next.format(shortDate)}."
    } else {
        "התאריך הזה קרוב מדי ליום הפינוק ב-$dates."
    }
}

/**
 * Compact day navigation. 95% of sessions are "today", so this is a strip under
 * the app bar rather than the first full-width row of the screen.
 */
@Composable
private fun DayStrip(
    date: LocalDate,
    isToday: Boolean,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onToday: () -> Unit,
) {
    GlassCard(modifier = Modifier.fillMaxWidth(), shape = FitnessShape.pill) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Space.x1),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Chevrons are mirrored by the RTL layout direction automatically.
        IconButton(onClick = onPrevious) {
            Icon(Icons.Default.ChevronRight, contentDescription = "יום קודם")
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Space.x1),
        ) {
            Text(
                text = date.format(DateTimeFormatter.ofPattern("d MMMM", Locale("he"))),
                style = MaterialTheme.typography.titleSmall,
            )
            if (!isToday) {
                TextButton(
                    onClick = onToday,
                    contentPadding = PaddingValues(horizontal = Space.x2),
                ) {
                    Text("היום", style = MaterialTheme.typography.labelMedium)
                }
            }
        }
        IconButton(onClick = onNext, enabled = date.isBefore(LocalDate.now())) {
            Icon(Icons.Default.ChevronLeft, contentDescription = "יום הבא")
        }
    }
    }
}

/**
 * The current minute, kept honest while the screen sits open.
 *
 * A plain `LocalTime.now()` read inside a composable is only as fresh as the
 * last recomposition — and if nothing changes (no new entry, no flow
 * emission), nothing recomposes, so "now" quietly stops moving. That is
 * invisible for most of the UI, but the pace orb and the day grade both judge
 * the day against the clock, and a frozen clock a few hours stale reads as
 * "still on pace" long after the day has moved past it.
 *
 * Two triggers keep it current without a full recomposition storm:
 *  - [Lifecycle.Event.ON_RESUME], for the exact case that prompted this — the
 *    app was left open, not killed, and hours passed before it was looked at
 *    again. Android pauses and resumes the Activity whether or not the
 *    process survived, so this fires every time the app comes back to front.
 *  - A minute-aligned tick while the screen stays in the foreground the whole
 *    time, so a long session updates on its own too.
 */
@Stable
private class MinuteOfDayState {
    var value by mutableIntStateOf(nowMinuteOfDay())
        private set

    fun refresh() {
        value = nowMinuteOfDay()
    }
}

private fun nowMinuteOfDay(): Int = LocalTime.now().let { it.hour * 60 + it.minute }

@Composable
private fun rememberMinuteOfDay(): MinuteOfDayState {
    val state = remember { MinuteOfDayState() }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) state.refresh()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000L)
            state.refresh()
        }
    }

    return state
}

/**
 * The day, as two opposite gauges.
 *
 * Calories are a ceiling you spend down from and protein is a floor you build
 * up to, so they get opposite forms: a vessel that empties beside blocks that
 * stack. The pair reads at a glance precisely because they move in different
 * directions.
 *
 * The orb also carries the one thing the numbers cannot say on their own —
 * whether the day is on pace. See `DayPace`.
 *
 * [minuteOfDay] comes from the caller rather than being read here with
 * `remember(summary.date)` — that used to cache "now" for the whole day the
 * first time this composed, so leaving the app open for a few hours with
 * nothing new logged left the orb showing the pace from whenever it was last
 * recomposed, not the actual time. See `rememberMinuteOfDay`.
 */
@Composable
private fun HeroCard(summary: DailySummary, minuteOfDay: Int, onSetGoal: () -> Unit) {
    val glance = calorieGlance(summary.calories, summary.calorieGoal)
    val fitness = MaterialTheme.fitness
    val pace = DayPace.state(summary.calories, summary.calorieGoal, minuteOfDay)
    val levels = DayPace.levels(summary.calories, summary.calorieGoal, minuteOfDay)

    // Colour is reserved for alarm. Being under pace is information, not a
    // warning, so it keeps the ordinary tint and the gap between the orb's two
    // lines is what tells that story.
    val orbTint = when (pace) {
        PaceState.Over -> fitness.overGoal
        PaceState.Ahead -> fitness.overGoal
        // Lighter than the card it sits on, but still of it — flat white made
        // the orb look like a hole rather than something the card contains.
        else -> lerp(fitness.heroFrom, Color.White, 0.62f)
    }
    val paceCaption = when (pace) {
        PaceState.Behind -> "מתחת לקצב"
        PaceState.OnPace -> "בקצב"
        PaceState.Ahead -> "מקדים את הקצב"
        PaceState.Over -> "חריגה"
        PaceState.Unknown -> null
    }

    SolidCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(Space.x5)) {

            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = glance.caption,
                        style = MaterialTheme.typography.labelMedium,
                        color = fitness.onHero.copy(alpha = 0.74f),
                    )
                    Text(
                        text = formatCalories(glance.value),
                        style = MaterialTheme.typography.displayLarge,
                        color = fitness.onHero,
                        modifier = Modifier.padding(top = Space.x1),
                    )
                    summary.calorieGoal?.let {
                        Text(
                            text = "מתוך " + formatCalories(it),
                            style = MaterialTheme.typography.bodySmall,
                            color = fitness.onHero.copy(alpha = 0.62f),
                        )
                    }
                }

                if (levels != null) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        PaceOrb(
                            left = levels.first.toFloat(),
                            due = levels.second.toFloat(),
                            tint = orbTint,
                            label = (paceCaption ?: "") + " " + formatCalories(glance.value) +
                                " " + glance.caption,
                        )
                        PaceOrbLegend(
                            tint = fitness.onHero.copy(alpha = 0.72f),
                            modifier = Modifier.padding(top = Space.x1),
                        )
                    }
                }
            }

            if (summary.calorieGoal != null) {
                LinearProgressIndicator(
                    progress = { summary.calorieProgress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = Space.x4)
                        .height(8.dp)
                        .clip(FitnessShape.pill),
                    color = fitness.onHero,
                    trackColor = fitness.onHero.copy(alpha = 0.22f),
                    gapSize = 0.dp,
                    drawStopIndicator = {},
                )
            }

            if (paceCaption != null) {
                Row(
                    modifier = Modifier
                        .padding(top = Space.x3)
                        .background(fitness.onHero.copy(alpha = 0.18f), FitnessShape.pill)
                        .padding(horizontal = Space.x3, vertical = Space.x1),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Space.x2),
                ) {
                    // Never colour alone: this caption is what makes the orb
                    // readable to a colour-blind eye and to a screen reader.
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(FitnessShape.pill)
                            .background(orbTint),
                    )
                    Text(
                        text = paceCaption,
                        style = MaterialTheme.typography.labelSmall,
                        color = fitness.onHero,
                    )
                }
            }

            if (summary.calorieGoal == null) {
                TextButton(onClick = onSetGoal, contentPadding = PaddingValues(0.dp)) {
                    Text("הגדר יעד יומי", color = fitness.onHero)
                }
            }

            val proteinGoal = summary.proteinGoal
            if (proteinGoal != null) {
                Column(modifier = Modifier.padding(top = Space.x5)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Bottom,
                    ) {
                        Text(
                            text = "חלבון",
                            style = MaterialTheme.typography.labelMedium,
                            color = fitness.onHero.copy(alpha = 0.74f),
                        )
                        // Protein counts what has been built, not what is left
                        // — the opposite framing to calories above, because it
                        // is the opposite kind of goal.
                        Row(verticalAlignment = Alignment.Bottom) {
                            Text(
                                text = formatGrams(summary.protein),
                                style = MaterialTheme.typography.titleMedium,
                                color = fitness.onHero,
                            )
                            Text(
                                text = " / " + proteinGoal + " ג׳",
                                style = MaterialTheme.typography.bodySmall,
                                color = fitness.onHero.copy(alpha = 0.62f),
                            )
                        }
                    }
                    ProteinBlocks(
                        eaten = summary.protein,
                        goal = proteinGoal.toDouble(),
                        tint = fitness.onHero,
                        modifier = Modifier.padding(top = Space.x2),
                    )
                }
            }
        }
    }
}

/**
 * One-tap logging for the meals this household repeats: offline, free, and no AI
 * round-trip. Hidden entirely when there are no saved meals — an empty
 * "you have no quick adds" state would be noise on the most-visited screen.
 *
 * The list arrives already narrowed and ranked by use, so "עוד" is the way to
 * everything that did not make the cut.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun QuickAddSection(
    sections: HomeSections<QuickAddEntry>,
    nowUsually: List<QuickAddEntry>,
    onCompose: (QuickAddEntry) -> Unit,
    onQuickAdd: (QuickAddEntry) -> Unit,
    onSeeAll: () -> Unit,
) {
    Column {
        SectionHeader(
            title = "הוספה מהירה",
            trailing = {
                TextButton(onClick = onSeeAll, contentPadding = PaddingValues(horizontal = Space.x2)) {
                    Text("הכל ←", style = MaterialTheme.typography.labelMedium)
                }
            },
        )
        // Whether a heading is earned is a fact about the data, so it is
        // decided in SavedListOrder and tested there. Counting non-empty bands
        // here was the bug: a row that was entirely "what you actually eat"
        // came out with no heading at all.
        // Time-of-day always earns its heading: without one the row is just
        // chips, and "why these?" is the whole point of it being first.
        QuickAddBand("בדרך כלל עכשיו", nowUsually, labelled = true, onCompose, onQuickAdd)

        val labelled = sections.labelled || nowUsually.isNotEmpty()

        QuickAddBand("מוצמדים", sections.pinned, labelled, onCompose, onQuickAdd)
        QuickAddBand(
            title = when (sections.frequentKind) {
                FrequentBand.FREQUENT -> "הכי שכיחים"
                // Standing in until something has been logged twice — calling
                // one use "frequent" would be a claim the data does not make.
                FrequentBand.RECENT -> "לאחרונה"
            },
            entries = sections.frequent,
            labelled = labelled,
            onCompose = onCompose,
            onQuickAdd = onQuickAdd,
        )
        QuickAddBand("חדשים", sections.newest, labelled, onCompose, onQuickAdd)
    }
}

@OptIn(ExperimentalLayoutApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun QuickAddBand(
    title: String,
    entries: List<QuickAddEntry>,
    labelled: Boolean,
    onCompose: (QuickAddEntry) -> Unit,
    onQuickAdd: (QuickAddEntry) -> Unit,
) {
    if (entries.isEmpty()) return

    if (labelled) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = Space.x3, bottom = Space.x1),
        )
    }
    FlowRow(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = if (labelled) 0.dp else Space.x2),
        horizontalArrangement = Arrangement.spacedBy(Space.x2),
        verticalArrangement = Arrangement.spacedBy(Space.x2),
        maxLines = 2,
    ) {
        entries.forEach { entry ->
            // A Surface rather than AssistChip: the chip owns its own click
            // handling and swallows the gesture before an outer
            // combinedClickable can see it, so the long press never fired.
            // Same shape, border and colours — it is the chip, with both
            // gestures reaching it.
            // The non-clickable Surface overload on purpose: giving it an
            // onClick would put a second handler above the one below and
            // recreate the exact problem this replaced.
            Surface(
                shape = FitnessShape.pill,
                color = Color.Transparent,
                contentColor = MaterialTheme.colorScheme.onSurface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            ) {
                Box(
                    modifier = Modifier
                        .combinedClickable(
                            // Tap opens the meal with this in it; long press
                            // logs it outright, for the times it really is the
                            // whole meal.
                            onClick = { onCompose(entry) },
                            onLongClick = { onQuickAdd(entry) },
                            onLongClickLabel = "רשום מיד",
                        )
                        .padding(horizontal = Space.x3, vertical = Space.x2),
                ) {
                    Text(
                        text = entry.name,
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
private fun MealRow(entry: MealEntry, onClick: () -> Unit, onRepeat: () -> Unit) {
    var menuOpen by remember { mutableStateOf(false) }

    Box {
        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
            DropdownMenuItem(
                text = { Text("חזור עכשיו") },
                leadingIcon = { Icon(Icons.Outlined.Refresh, contentDescription = null) },
                onClick = {
                    menuOpen = false
                    onRepeat()
                },
            )
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            // Long press rather than another visible control: repeating is a
            // second-order action on a row that already has a primary one, and
            // the meal list is the densest part of the busiest screen.
            .combinedClickable(onClick = onClick, onLongClick = { menuOpen = true })
            .heightIn(min = 72.dp)
            .padding(horizontal = Space.x4, vertical = 14.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Bottom,
        ) {
            Text(
                text = DateTimes.timeLabel(DateTimes.toIso(entry.eatenAtMillis)),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            // One Text per value: concatenating two number+unit pairs into a
            // single string lets the bidi algorithm move the separator.
            Row(
                horizontalArrangement = Arrangement.spacedBy(Space.x2),
                verticalAlignment = Alignment.Bottom,
            ) {
                ValueUnit(value = formatCalories(entry.totalCalories), unit = "קק״ל")
                VerticalDivider(
                    modifier = Modifier.height(12.dp),
                    color = MaterialTheme.colorScheme.outlineVariant,
                )
                ValueUnit(value = formatGrams(entry.totalProteinG), unit = "ג׳")
            }
        }
        Text(
            text = entry.rawText.ifBlank { "ארוחה" },
            style = MaterialTheme.typography.bodyLarge,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 2.dp),
        )
        // Dictated from the watch but the model needed more detail. Without
        // this it reads as a meal that genuinely had no calories in it.
        if (entry.source == MealEntry.SOURCE_NEEDS_INPUT) {
            StatusPill(
                text = "צריך השלמה — הקש כדי לסיים",
                icon = Icons.Outlined.HelpOutline,
                container = MaterialTheme.fitness.lowConfidenceContainer,
                contentColor = MaterialTheme.fitness.onLowConfidenceContainer,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
        if (entry.pendingWrite) {
            StatusPill(
                text = "ממתין לסנכרון",
                icon = Icons.Outlined.CloudQueue,
                container = MaterialTheme.fitness.pendingSyncContainer,
                contentColor = MaterialTheme.fitness.onPendingSyncContainer,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
    }
}

/**
 * Eaten vs burned so far today, and the difference between them.
 *
 * Display only — none of this moves the goal in the hero above, which stays
 * plain "goal minus eaten". Shown as a flat secondary card rather than a ring
 * so it can never compete with that number.
 *
 * The balance is labelled in words (עודף / גירעון) rather than with a leading
 * +/- sign: a sign is a neutral character next to Hebrew text, and the bidi
 * algorithm is free to move it to the wrong end of the number.
 */
@Composable
private fun BurnRow(burn: BurnSummary, consumed: Int) {
    val net = consumed - burn.caloriesBurned
    val balanceLabel = when {
        net > 0 -> "עודף"
        net < 0 -> "גירעון"
        else -> "מאוזן"
    }

    FitnessCard(
        modifier = Modifier.fillMaxWidth(),
        container = Tier.content,
        shape = FitnessShape.item,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Space.x4, vertical = Space.x3),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "מאזן עד עכשיו",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(Space.x1),
                    verticalAlignment = Alignment.Bottom,
                ) {
                    ValueUnit(
                        value = formatCalories(kotlin.math.abs(net)),
                        unit = "קק\"ל",
                        valueStyle = MaterialTheme.typography.titleLarge,
                    )
                    Text(
                        text = balanceLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            HorizontalDivider(
                modifier = Modifier.padding(vertical = Space.x3),
                color = MaterialTheme.colorScheme.outlineVariant,
            )

            // The three inputs the balance came from, so the arithmetic is
            // never a black box.
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                BurnStat(label = "נצרכו", value = formatCalories(consumed))
                BurnStat(
                    label = if (burn.includesRest) "נשרפו (כולל מנוחה)" else "נשרפו",
                    value = formatCalories(burn.caloriesBurned),
                )
                if (burn.steps > 0) {
                    BurnStat(label = "צעדים", value = formatCalories(burn.steps))
                }
            }
        }
    }
}

@Composable
private fun BurnStat(label: String, value: String) {
    Column {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.padding(top = 2.dp),
        )
    }
}

@Composable
private fun PendingSyncBanner() {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.fitness.pendingSyncContainer)
            .padding(horizontal = Space.gutter, vertical = 6.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.Outlined.CloudQueue,
            contentDescription = null,
            tint = MaterialTheme.fitness.onPendingSyncContainer,
            modifier = Modifier.size(16.dp),
        )
        Text(
            text = "ממתין לסנכרון · הנתונים נשמרו במכשיר",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.fitness.onPendingSyncContainer,
            modifier = Modifier.padding(start = Space.x2),
        )
    }
}

@Composable
private fun SyncErrorBanner(message: String) {
    Text(
        text = message,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onErrorContainer,
        textAlign = TextAlign.Center,
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.errorContainer)
            .padding(horizontal = Space.gutter, vertical = 6.dp),
    )
}

@Composable
private fun EmptyDay(isToday: Boolean) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = Space.x8),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            imageVector = Icons.Outlined.RestaurantMenu,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.outlineVariant,
            modifier = Modifier.size(48.dp),
        )
        Text(
            text = "עדיין לא נרשמה ארוחה",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = Space.x3),
        )
        Text(
            text = if (isToday) "היום" else "ביום הזה",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private fun dayTitle(date: LocalDate): String = when (date) {
    LocalDate.now() -> "היום"
    LocalDate.now().minusDays(1) -> "אתמול"
    else -> "יומן"
}

/**
 * The quiet row under the hero: one to three secondary figures the user chose.
 *
 * A glass pill rather than a card, so it reads as an annotation on the hero
 * above it instead of a fourth block competing with it. Hidden entirely when
 * nothing is selected, which is the default — installing this should change
 * nothing for someone who never goes looking for it.
 */
@Composable
private fun MacroChips(summary: DailySummary, metrics: List<HomeMetric>) {
    if (metrics.isEmpty()) return

    GlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = Space.x2),
        shape = FitnessShape.pill,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Space.x4, vertical = Space.x3),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            metrics.forEach { metric ->
                when (metric) {
                    // Protein has been recorded since the app existed, so it is
                    // never partial and never a dash — it takes the plain path.
                    HomeMetric.PROTEIN -> Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text = metric.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        ValueUnit(
                            value = formatGrams(summary.protein),
                            unit = "ג׳",
                            valueStyle = MaterialTheme.typography.titleMedium,
                        )
                    }

                    HomeMetric.CARBS -> MacroValue(summary.carbs, metric.label, goal = summary.carbGoal)
                    HomeMetric.FAT -> MacroValue(summary.fat, metric.label, goal = summary.fatGoal)
                    HomeMetric.FIBER -> MacroValue(summary.fiber, metric.label)
                }
            }
        }
    }
}

/** Sunday first — the Israeli week, not the ISO one. */
private val WEEK_LETTERS = listOf("א", "ב", "ג", "ד", "ה", "ו", "ש")

/**
 * The last seven days, as goal hearts.
 *
 * On the home screen rather than only in the calendar because a week is the
 * span somebody can still act on — seeing three faded days in a row on Thursday
 * changes what Thursday's dinner is, and a screen you have to navigate to
 * never gets looked at in time.
 *
 * Today is last in the row, on the left in RTL, where the eye lands after
 * reading the week.
 */
@Composable
private fun GoalWeekCard(week: List<DayGoals>, onOpenGoals: () -> Unit) {
    FitnessCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(
                start = Space.x4,
                end = Space.x2,
                top = Space.x3,
                bottom = Space.x4,
            ),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "השבוע ביעדים",
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onOpenGoals) {
                    Icon(
                        Icons.Outlined.CalendarMonth,
                        contentDescription = "לוח היעדים",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = Space.x1, end = Space.x2),
            ) {
                week.forEach { day ->
                    Column(
                        modifier = Modifier.weight(1f),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        GoalHeart(day = day, size = 34.dp)
                        Text(
                            text = weekLetter(day.date),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = Space.x1),
                        )
                    }
                }
            }
        }
    }
}

/** The Hebrew initial of a yyyy-MM-dd date's weekday. */
private fun weekLetter(date: String): String =
    runCatching { WEEK_LETTERS[LocalDate.parse(date).dayOfWeek.value % 7] }.getOrDefault("")
