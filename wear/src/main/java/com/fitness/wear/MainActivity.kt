package com.fitness.wear

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.speech.RecognizerIntent
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material.Chip
import androidx.wear.compose.material.ChipDefaults
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.Scaffold
import androidx.wear.compose.material.Text
import androidx.wear.compose.material.TimeText
import androidx.wear.compose.material.Vignette
import androidx.wear.compose.material.VignettePosition
import com.fitness.core.model.DailySummary
import com.fitness.core.sync.WearSync
import com.google.android.gms.wearable.DataClient
import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.Wearable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.time.LocalDate
import java.util.Locale
import kotlin.math.roundToInt

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val open = intent?.getStringExtra(EXTRA_OPEN)
        setContent { WearApp(startOnYesterday = open == OPEN_YESTERDAY) }
    }

    companion object {
        /** Set by the tile to land straight on a list. */
        const val EXTRA_OPEN = "open"
        const val OPEN_YESTERDAY = "yesterday"
    }
}

@Composable
private fun WearApp(startOnYesterday: Boolean) {
    val context = LocalContext.current
    var summary by remember { mutableStateOf(DailySummary.empty("")) }
    var status by remember { mutableStateOf<String?>(null) }
    var savedMeals by remember { mutableStateOf<List<WearSync.WatchMeal>>(emptyList()) }
    var showMeals by remember { mutableStateOf(false) }
    var yesterday by remember { mutableStateOf("" to emptyList<WearSync.WatchEntry>()) }
    var showYesterday by remember { mutableStateOf(startOnYesterday) }
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current

    LaunchedEffect(Unit) {
        summary = latestSummary(context)
        savedMeals = latestSavedMeals(context)
        yesterday = latestYesterday(context)
        // The answer arrives as data changes, picked up by the listener below.
        runCatching { send(context, WearSync.PATH_REFRESH, "") }
    }

    // Only if it really is yesterday's: the list may be days old.
    val yesterdayMeals = yesterday.second
        .takeIf { yesterday.first == LocalDate.now().minusDays(1).toString() }
        .orEmpty()

    fun request(path: String, payload: String) {
        scope.launch {
            status = runCatching { send(context, path, payload) }
                .fold(
                    // Not "נוסף" yet — the phone has not answered. The real
                    // confirmation replaces this when it arrives.
                    onSuccess = { "נשלח — ממתין לתשובה" },
                    onFailure = { "הטלפון לא זמין" },
                )
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        }
    }

    // Keeps the screen live while it's open, instead of showing whatever was
    // cached when it was first composed.
    DisposableEffect(Unit) {
        val client = Wearable.getDataClient(context)
        val listener = DataClient.OnDataChangedListener { events ->
            events.forEach { event ->
                if (event.type != DataEvent.TYPE_CHANGED) return@forEach
                when (event.dataItem.uri.path) {
                    WearSync.PATH_SUMMARY -> {
                        summary = WearSync.fromDataMap(
                            DataMapItem.fromDataItem(event.dataItem).dataMap
                        ).also { SummaryStore.save(context, it) }
                    }

                    WearSync.PATH_SAVED_MEALS -> {
                        savedMeals = WearSync.savedMealsFromDataMap(
                            DataMapItem.fromDataItem(event.dataItem).dataMap
                        )
                    }

                    WearSync.PATH_YESTERDAY -> {
                        yesterday = WearSync.yesterdayFromDataMap(
                            DataMapItem.fromDataItem(event.dataItem).dataMap
                        )
                    }

                    // What the phone made of the last thing sent. Until this
                    // existed the watch said "נשלח לטלפון" and never learned
                    // whether anything was logged, or whether the reply needed
                    // detail a watch cannot supply.
                    WearSync.PATH_LOG_RESULT -> {
                        val map = DataMapItem.fromDataItem(event.dataItem).dataMap
                        status = when (map.getString(WearSync.KEY_STATUS)) {
                            WearSync.STATUS_LOGGED ->
                                "נוסף ✓  ${map.getString(WearSync.KEY_SUMMARY_TEXT).orEmpty()}"
                            WearSync.STATUS_NEEDS_INPUT -> "נשמר — צריך להשלים בטלפון"
                            else -> "לא הצלחתי לשמור"
                        }
                    }
                }
            }
            events.release()
        }
        client.addListener(listener)
        onDispose { client.removeListener(listener) }
    }

    // The confirmation used to stay on screen forever.
    LaunchedEffect(status) {
        val text = status ?: return@LaunchedEffect
        // Something that asks the user to do something on the phone has to
        // outlast a glance; a plain confirmation does not.
        delay(if (text.contains("להשלים")) 6_000 else 2_500)
        status = null
    }

    val speechLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode != Activity.RESULT_OK) return@rememberLauncherForActivityResult
        val spoken = result.data
            ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            ?.firstOrNull()
            ?: return@rememberLauncherForActivityResult

        // Parsing needs the Claude call, so the phone does the work; the watch
        // just forwards what was said.
        scope.launch {
            status = runCatching { sendToPhone(context, spoken) }
                .fold(
                    onSuccess = { "נשלח — ממתין לתשובה" },
                    onFailure = { "הטלפון לא זמין" },
                )
            // On a watch the haptic is the confirmation; the text is the backup.
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        }
    }

    if (showMeals) {
        SavedMealPicker(
            meals = savedMeals,
            onBack = { showMeals = false },
            onPick = { meal ->
                showMeals = false
                request(WearSync.PATH_LOG_SAVED, meal.payload)
            },
        )
        return
    }

    if (showYesterday) {
        YesterdayPicker(
            meals = yesterdayMeals,
            onBack = { showYesterday = false },
            onPick = { payload ->
                showYesterday = false
                request(WearSync.PATH_COPY_YESTERDAY, payload)
            },
        )
        return
    }

    FitnessWearTheme {
        Scaffold(
            timeText = { TimeText() },
            vignette = { Vignette(vignettePosition = VignettePosition.TopAndBottom) },
        ) {
            // ScalingLazyColumn pulls in a reduced-motion system-settings read
            // that some Wear OS builds refuse for targetSdk 35 apps and throw a
            // SecurityException on first frame. The screen is four short items
            // with no need for laziness or per-item scaling, so a plain
            // scrollable Column avoids that code path entirely.
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                CalorieBlock(summary)
                ProteinLine(summary)
                Chip(
                    onClick = {
                        speechLauncher.launch(
                            Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                                putExtra(
                                    RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                                    RecognizerIntent.LANGUAGE_MODEL_FREE_FORM,
                                )
                                putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale("he", "IL"))
                            }
                        )
                    },
                    // Wear's Button is a circular icon button — a full-width
                    // text label crammed inside one clips. Chip is the
                    // idiomatic labelled full-width action.
                    label = {
                        Text(
                            text = "הוסף בקול",
                            maxLines = 1,
                            modifier = Modifier.fillMaxWidth(),
                            textAlign = TextAlign.Center,
                        )
                    },
                    colors = ChipDefaults.primaryChipColors(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                )
                // The two the household reaches for most: one tap, no list.
                savedMeals.take(2).forEach { meal ->
                    WideChip("+ ${meal.name}") { request(WearSync.PATH_LOG_SAVED, meal.payload) }
                }
                if (yesterdayMeals.isNotEmpty()) {
                    WideChip("כמו אתמול") { showYesterday = true }
                }
                // No dictation, no AI, no waiting — the numbers are already
                // known. Hidden entirely when the phone hasn't sent any.
                if (savedMeals.isNotEmpty()) {
                    Chip(
                        onClick = { showMeals = true },
                        label = {
                            Text(
                                text = "מנות קבועות",
                                maxLines = 1,
                                modifier = Modifier.fillMaxWidth(),
                                textAlign = TextAlign.Center,
                            )
                        },
                        colors = ChipDefaults.secondaryChipColors(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp),
                    )
                }
                status?.let { message ->
                    Text(
                        text = message,
                        style = MaterialTheme.typography.caption3,
                        color = MaterialTheme.colors.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun WideChip(text: String, onClick: () -> Unit) {
    Chip(
        onClick = onClick,
        label = {
            Text(
                text = text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center,
            )
        },
        colors = ChipDefaults.secondaryChipColors(),
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp),
    )
}

/** The whole of yesterday in one tap, or any single meal from it. */
@Composable
private fun YesterdayPicker(
    meals: List<WearSync.WatchEntry>,
    onBack: () -> Unit,
    onPick: (String) -> Unit,
) {
    FitnessWearTheme {
        Scaffold(timeText = { TimeText() }) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = if (meals.isEmpty()) "אין ארוחות מאתמול" else "כמו אתמול",
                    style = MaterialTheme.typography.caption1,
                    color = MaterialTheme.colors.onSurfaceVariant,
                    modifier = Modifier.padding(top = 28.dp),
                )
                if (meals.size > 1) {
                    WideChip("כל היום · ${meals.sumOf { it.calories }}") { onPick(WearSync.COPY_ALL) }
                }
                meals.forEach { meal ->
                    WideChip("${meal.name} · ${meal.calories}") { onPick(meal.id) }
                }
                WideChip("חזור", onBack)
                Box(Modifier.height(16.dp))
            }
        }
    }
}

/**
 * The one thing a glance is for. Until the Data Layer answers this shows "—"
 * rather than "0", because a zero is a lie that reads as "you've eaten nothing".
 */
@Composable
private fun CalorieBlock(summary: DailySummary) {
    val loaded = summary.date.isNotEmpty()
    val goal = summary.calorieGoal
    val over = goal != null && goal > 0 && summary.calories > goal

    val value = when {
        !loaded -> "—"
        goal == null || goal <= 0 -> number(summary.calories)
        over -> number(summary.calories - goal)
        else -> number(goal - summary.calories)
    }
    val caption = when {
        !loaded -> "טוען…"
        goal == null || goal <= 0 -> "קלוריות שנצרכו"
        over -> "מעל היעד"
        else -> "קלוריות שנותרו"
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = value,
            style = MaterialTheme.typography.display1,
            color = if (over) WearOverGoal else MaterialTheme.colors.onBackground,
            maxLines = 1,
        )
        Text(
            text = caption,
            style = MaterialTheme.typography.caption1,
            color = MaterialTheme.colors.onSurfaceVariant,
            textAlign = TextAlign.Center,
            maxLines = 1,
        )
        // The summary can be yesterday's if the phone has been out of range.
        if (loaded && summary.date != LocalDate.now().toString()) {
            Text(
                text = "נתונים מיום קודם",
                style = MaterialTheme.typography.caption3,
                color = MaterialTheme.colors.onSurfaceVariant,
                textAlign = TextAlign.Center,
                maxLines = 1,
            )
        }
    }
}

/**
 * Split into separate Texts rather than one interpolated string: a slash between
 * two numbers inside a Hebrew sentence is a neutral character, and the bidi
 * algorithm is free to move it.
 */
@Composable
private fun ProteinLine(summary: DailySummary) {
    val consumed = summary.protein.roundToInt()
    val goal = summary.proteinGoal

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier
                .padding(vertical = 8.dp)
                .fillMaxWidth(0.4f)
                .height(1.dp)
                .background(MaterialTheme.colors.onSurfaceVariant.copy(alpha = 0.3f))
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "חלבון",
                style = MaterialTheme.typography.caption2,
                color = MaterialTheme.colors.onSurfaceVariant,
            )
            Text(
                // A single left-to-right run, so it cannot be reordered.
                text = if (goal != null && goal > 0) "$consumed/$goal" else "$consumed",
                style = MaterialTheme.typography.caption2,
                color = MaterialTheme.colors.secondary,
            )
            Text(
                text = "ג׳",
                style = MaterialTheme.typography.caption2,
                color = MaterialTheme.colors.onSurfaceVariant,
            )
        }
    }
}

/**
 * The saved meals, one tap each. Uses a plain scrollable Column for the same
 * reason the main screen does — ScalingLazyColumn crashes on this watch.
 */
@Composable
private fun SavedMealPicker(
    meals: List<WearSync.WatchMeal>,
    onBack: () -> Unit,
    onPick: (WearSync.WatchMeal) -> Unit,
) {
    FitnessWearTheme {
        Scaffold(timeText = { TimeText() }) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = "מנות קבועות",
                    style = MaterialTheme.typography.caption1,
                    color = MaterialTheme.colors.onSurfaceVariant,
                    modifier = Modifier.padding(top = 28.dp, bottom = 8.dp),
                )
                meals.forEach { meal ->
                    Chip(
                        onClick = { onPick(meal) },
                        label = {
                            Text(
                                text = meal.name,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        secondaryLabel = {
                            // One left-to-right run so the bidi algorithm can't
                            // reorder the number away from its unit.
                            Text(text = "${meal.calories} kcal", maxLines = 1)
                        },
                        colors = ChipDefaults.secondaryChipColors(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 6.dp),
                    )
                }
                Chip(
                    onClick = onBack,
                    label = {
                        Text(
                            text = "חזור",
                            maxLines = 1,
                            modifier = Modifier.fillMaxWidth(),
                            textAlign = TextAlign.Center,
                        )
                    },
                    colors = ChipDefaults.secondaryChipColors(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp, bottom = 16.dp),
                )
            }
        }
    }
}

private fun number(value: Int): String = String.format(Locale.US, "%,d", value)

const val PATH_QUICK_ADD = "/fitness/quick-add"

private suspend fun sendToPhone(context: android.content.Context, text: String) =
    send(context, PATH_QUICK_ADD, text)

private suspend fun send(context: android.content.Context, path: String, payload: String) {
    val nodes = Wearable.getNodeClient(context).connectedNodes.await()
    if (nodes.isEmpty()) error("no connected node")
    nodes.forEach { node ->
        Wearable.getMessageClient(context)
            .sendMessage(node.id, path, payload.toByteArray())
            .await()
    }
}
