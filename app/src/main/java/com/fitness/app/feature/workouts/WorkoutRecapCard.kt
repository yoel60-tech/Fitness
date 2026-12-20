package com.fitness.app.feature.workouts

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.fitness.core.model.*
import com.fitness.core.repository.*
import java.util.Locale

private fun fmt(value: Double) = String.format(Locale.US, "%.1f", value).removeSuffix(".0")
private fun label(change: RecapChange) = when (change) {
    RecapChange.IMPROVED -> "↑ שיפור בביצוע"
    RecapChange.LOWER -> "↓ ביצוע נמוך מהקודם"
    RecapChange.SAME -> "= ביצוע דומה"
    RecapChange.MIXED -> "↔ שילוב שונה של משקל וחזרות"
    RecapChange.NEW -> "נקודת פתיחה חדשה"
}
private fun best(sets: List<StrengthSet>): String = sets.groupBy { it.weightKg }.entries
    .sortedByDescending { it.key ?: -1.0 }.joinToString(" · ") { (load, rows) ->
        "${load?.let { "${fmt(it)} ק״ג" } ?: "ללא משקל נוסף"} × ${rows.maxOf { it.reps }}"
    }
private fun volume(sets: List<StrengthSet>) = sets.mapNotNull { it.volume }.takeIf { it.isNotEmpty() }?.sum()
private fun change(now: Double, before: Double): String {
    val delta = now - before
    return "${if (delta > 0) "+" else ""}${fmt(delta)}" +
        if (before > 0) " (${if (delta > 0) "+" else ""}${fmt(delta / before * 100)}%)" else ""
}

@Composable
fun WorkoutRecapCard(workout: StrengthWorkout, state: WorkoutUiState, onRetry: () -> Unit) {
    val exercises = workout.exercises.filter { it.sets.isNotEmpty() }.distinctBy { it.exerciseId }
    val recaps = exercises.associate { it.exerciseId to exerciseRecap(workout, it.exerciseId, state.recapHistory[it.exerciseId].orEmpty()) }
    val ready = recaps.filterKeys { it in state.recapHistory && it !in state.recapErrors }
    var details by rememberSaveable(workout.id) { mutableStateOf(false) }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("האימון הושלם!", style = MaterialTheme.typography.headlineSmall)
            Text("${exercises.size} תרגילים · ${workout.setCount} סטים · ${workout.exercises.flatMap { it.sets }.sumOf { it.reps }} חזרות")
            workout.volume?.let { Text("נפח במשקל חיצוני: ${fmt(it)} ק״ג·חזרות", style = MaterialTheme.typography.bodySmall) }
            val improved = ready.values.count { it.change == RecapChange.IMPROVED }
            if (improved > 0) Text("התקדמת ב־$improved תרגילים — יפה!", style = MaterialTheme.typography.titleMedium)
            Text("מול הביצוע הקודם בכל תרגיל", style = MaterialTheme.typography.titleSmall)
            exercises.forEach { exercise ->
                val id = exercise.exerciseId
                val recap = recaps.getValue(id)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(state.exercises.find { it.id == id }?.name ?: exercise.name, style = MaterialTheme.typography.titleMedium)
                    when {
                        id in state.recapErrors -> Text("ההשוואה לא נטענה")
                        id !in state.recapHistory -> Text("טוען ביצועים קודמים…")
                        recap.change == RecapChange.NEW && id in state.recapCached -> Text("אין ביצוע קודם בנתונים שבמכשיר")
                        else -> {
                            Text(label(recap.change), color = if (recap.change == RecapChange.IMPROVED)
                                MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                            Text("היום: ${best(recap.current)}", style = MaterialTheme.typography.bodyMedium)
                            if (recap.previous.isNotEmpty()) Text("קודם (${recap.previousDate}): ${best(recap.previous)}", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    if (id in state.recapCached && recap.previous.isNotEmpty()) Text("ההשוואה מבוססת על הנתונים שבמכשיר", style = MaterialTheme.typography.labelSmall)
                }
            }
            if (exercises.any { it.exerciseId in state.recapErrors }) TextButton(onClick = onRetry) { Text("נסה לטעון שוב") }
            TextButton(onClick = { details = !details }) { Text(if (details) "פחות פרטים" else "כמות העבודה וההשוואה ל־3 האימונים האחרונים") }
            if (details) {
                Text("הביצוע משווה את השילובים הטובים ביותר של משקל וחזרות, ללא תלות במספר הסטים. שיפור דורש לפחות אותו משקל ואותן חזרות בכל שילוב קודם, ושיפור באחד מהם. שינוי מעורב אינו מסומן כירידה.", style = MaterialTheme.typography.bodySmall)
                exercises.forEach { exercise ->
                    val recap = ready[exercise.exerciseId] ?: return@forEach
                    if (recap.previous.isEmpty()) return@forEach
                    Text(state.exercises.find { it.id == exercise.exerciseId }?.name ?: exercise.name, style = MaterialTheme.typography.titleSmall)
                    Text("סטים: ${recap.current.size} לעומת ${recap.previous.size} · חזרות בסך הכול: ${recap.current.sumOf { it.reps }} לעומת ${recap.previous.sumOf { it.reps }}")
                    val now = volume(recap.current)
                    val before = volume(recap.previous)
                    if (now != null && before != null) Text("נפח חיצוני: ${fmt(now)} לעומת ${fmt(before)} ק״ג·חזרות; שינוי ${change(now, before)}")
                    val meanSets = recap.recent.map { it.size }.average()
                    val meanReps = recap.recent.map { rows -> rows.sumOf { it.reps } }.average()
                    Text("ממוצע ${recap.recent.size} הביצועים הקודמים: ${fmt(meanSets)} סטים · ${fmt(meanReps)} חזרות לאימון", style = MaterialTheme.typography.bodySmall)
                }
                Text("הנפח כולל רק סטים עם משקל שהוזן ומושפע גם ממספר הסטים. משקל ריק מושווה בנפרד. הסיכום מתאר את האימון שנרשם; הוא אינו קובע מגמה או מובהקות סטטיסטית.", style = MaterialTheme.typography.bodySmall)
            }
            if (ready.values.any { it.change == RecapChange.LOWER }) Text("יום עם ביצוע נמוך יותר הוא חלק מהתהליך. כדאי לבחון את המגמה לאורך כמה אימונים.", style = MaterialTheme.typography.bodySmall)
        }
    }
}
