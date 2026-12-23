package com.fitness.app.feature.workouts

import com.fitness.core.repository.ACTIVITY_EXTERNAL
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.fitness.app.ui.components.SelectAllTextField
import com.fitness.core.model.StrengthWorkout
import com.fitness.core.repository.youtubeVideoId
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.util.Locale

private fun display(n: Double?) = n?.let { String.format(Locale.US, "%.2f", it).trimEnd('0').trimEnd('.') }.orEmpty()

@Composable
fun ActivityWorkoutDialog(type: String, initial: StrengthWorkout?, state: WorkoutUiState,
    onLookup: (String) -> Unit, onDismiss: () -> Unit,
    onSave: (String, String, String, String, String, StrengthWorkout?) -> Boolean) {
    var url by rememberSaveable(type, initial?.id) { mutableStateOf(initial?.videoUrl.orEmpty()) }
    var name by rememberSaveable(type, initial?.id) { mutableStateOf(initial?.name ?: if (type == "walking") "הליכה" else "") }
    var minutes by rememberSaveable(type, initial?.id) { mutableStateOf(display(initial?.durationMinutes)) }
    var distance by rememberSaveable(type, initial?.id) { mutableStateOf(display(initial?.distanceKm)) }
    var date by rememberSaveable(type, initial?.id) { mutableStateOf(initial?.date ?: LocalDate.now().toString()) }
    var lookupUrl by rememberSaveable { mutableStateOf("") }
    var nameBeforeLookup by remember { mutableStateOf("") }
    var minutesBeforeLookup by remember { mutableStateOf("") }
    LaunchedEffect(url) {
        if (type == "youtube" && url.isNotBlank() && url != initial?.videoUrl) {
            delay(600)
            lookupUrl = url; nameBeforeLookup = name; minutesBeforeLookup = minutes
            onLookup(url)
        }
    }
    LaunchedEffect(state.videoDetails) {
        state.videoDetails?.takeIf { youtubeVideoId(it.url) == youtubeVideoId(url) }?.let {
            if (name == nameBeforeLookup) name = it.title
            if (minutes == minutesBeforeLookup) it.durationSeconds?.let { seconds -> minutes = display(seconds / 60.0) }
        }
    }
    val canSave = name.isNotBlank() && (minutes.replace(',', '.').toDoubleOrNull()?.let { it.isFinite() && it > 0 && it <= 1440 } == true) &&
        runCatching { LocalDate.parse(date) }.isSuccess && (type != "youtube" || youtubeVideoId(url) != null) &&
        (distance.isBlank() || distance.replace(',', '.').toDoubleOrNull()?.let { it.isFinite() && it > 0 && it <= 1000 } == true)
    AlertDialog(onDismissRequest = onDismiss, title = { Text(if (type == "youtube") "תיעוד אימון YouTube" else "תיעוד הליכה") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (type == "youtube") {
                SelectAllTextField(url, { url = it }, "קישור לסרטון", Modifier.fillMaxWidth(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri))
                if (state.videoLoading && url == lookupUrl) { LinearProgressIndicator(Modifier.fillMaxWidth()); Text("טוען את שם הסרטון והמשך שלו…") }
                if (state.videoError != null && url == lookupUrl) Text(state.videoError, style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = {
                    lookupUrl = url; nameBeforeLookup = name; minutesBeforeLookup = minutes; onLookup(url)
                }, enabled = youtubeVideoId(url) != null && !state.videoLoading) { Text("מלא פרטים מהסרטון") }
                Text("זמן הסרטון הוא נקודת פתיחה. עדכן את הדקות אם עשית רק חלק מהאימון או הוספת הפסקות.", style = MaterialTheme.typography.bodySmall)
            }
            SelectAllTextField(name, { name = it }, "שם האימון", Modifier.fillMaxWidth())
            SelectAllTextField(minutes, { minutes = it }, "משך האימון בדקות", Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), step = 1.0, maximum = 1440.0)
            if (type == "walking") SelectAllTextField(distance, { distance = it }, "מרחק בק״מ (אופציונלי)", Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), step = 0.1, maximum = 1000.0)
            SelectAllTextField(date, { date = it }, "תאריך · YYYY-MM-DD", Modifier.fillMaxWidth())
        }
    }, confirmButton = { TextButton(onClick = { onSave(name, minutes, distance, url, date, initial) }, enabled = canSave) { Text("שמור אימון") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("ביטול") } })
}

@Composable
fun ActivityWorkoutCard(workout: StrengthWorkout, onEdit: () -> Unit, onDelete: () -> Unit) {
    val uri = LocalUriHandler.current
    Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(workout.name, style = MaterialTheme.typography.titleLarge)
        val kind = when (workout.activityType) {
            "walking" -> "הליכה"
            ACTIVITY_EXTERNAL -> "מאפליקציה אחרת"
            else -> "YouTube"
        }
        Text("${workout.date} · $kind")
        workout.caloriesBurned?.let {
            Text("$it קלוריות" + if (workout.caloriesEstimated) " (הערכה)" else "")
        }
        Text("${display(workout.durationMinutes)} דקות", style = MaterialTheme.typography.headlineSmall)
        workout.distanceKm?.let { Text("${display(it)} ק״מ") }
        workout.videoDurationSeconds?.let { Text("משך הסרטון: ${it / 60}:${(it % 60).toString().padStart(2, '0')}", style = MaterialTheme.typography.bodySmall) }
        workout.videoUrl?.takeIf { youtubeVideoId(it) != null }?.let { url ->
            OutlinedButton(onClick = { uri.openUri(url) }) { Text("פתח את הסרטון") }
        }
        Row {
            // The edit dialog is built for walking and videos; a reported
            // workout is deleted and sent again instead.
            if (workout.activityType != ACTIVITY_EXTERNAL) TextButton(onClick = onEdit) { Text("עריכת האימון") }
            TextButton(onClick = onDelete) { Text("מחיקה") }
        }
    } }
}
