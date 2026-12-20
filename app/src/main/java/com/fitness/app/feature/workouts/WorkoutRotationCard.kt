package com.fitness.app.feature.workouts

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.fitness.core.model.WorkoutPlan
import com.fitness.core.repository.nextWorkoutPlan

@Composable
fun WorkoutRotationCard(state: WorkoutUiState, onAssign: (String, String?) -> Unit, onRetry: () -> Unit,
    onStart: (WorkoutPlan) -> Unit) {
    var settings by rememberSaveable { mutableStateOf(false) }
    val ids = state.plans.filter { it.cycleSlot in listOf("A", "B") }.map { it.id }.toSet()
    val configured = state.plans.count { it.cycleSlot == "A" } == 1 && state.plans.count { it.cycleSlot == "B" } == 1
    Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("האימון הבא שלך · A / B", style = MaterialTheme.typography.titleMedium)
        when {
            !configured -> Text("בחר שתי תוכניות לסבב האישי שלך.")
            ids.any { it in state.rotationErrors } -> {
                Text("לא ניתן לטעון את האימון האחרון."); TextButton(onClick = onRetry) { Text("נסה שוב") }
            }
            !state.rotationLoaded.containsAll(ids) -> Text("בודק איזה אימון עשית בפעם האחרונה…")
            else -> {
                val history = ids.flatMap { state.rotationHistory[it].orEmpty() }
                val next = nextWorkoutPlan(state.plans, history)
                val last = history.maxByOrNull { it.startedAt }
                if (next != null) {
                    Text("${next.cycleSlot} · ${next.name}", style = MaterialTheme.typography.titleLarge)
                    Text(last?.let { "האימון הקודם בסבב: ${it.name} · ${it.date}" } ?: "מתחילים בתוכנית A.", style = MaterialTheme.typography.bodySmall)
                    if (ids.any { it in state.rotationCached }) Text("מבוסס על ההיסטוריה הזמינה במכשיר", style = MaterialTheme.typography.labelSmall)
                    Button(onClick = { onStart(next) }, enabled = state.loaded && state.activeLoaded && state.active.isEmpty(),
                        modifier = Modifier.fillMaxWidth()) { Text("התחל ${next.cycleSlot}") }
                    if (state.active.isNotEmpty()) Text("יש אימון פתוח — אפשר להמשיך אותו למטה.", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        TextButton(onClick = { settings = !settings }) { Text(if (settings) "סגור בחירת תוכניות" else "בחר או שנה תוכניות A / B") }
        if (settings) {
            Text("הסבב מתקדם רק לאחר סיום אימון בתוכנית שנבחרה. כל אחד מכם מגדיר את התוכניות בחשבון שלו.", style = MaterialTheme.typography.bodySmall)
            if (state.plans.isEmpty()) Text("צור קודם שתי תוכניות ברשימת התוכניות למטה.")
            state.plans.forEach { plan ->
                Text(plan.name, style = MaterialTheme.typography.titleSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("A", "B").forEach { slot -> FilterChip(plan.cycleSlot == slot,
                        onClick = { onAssign(plan.id, if (plan.cycleSlot == slot) null else slot) }, label = { Text(slot) }) }
                }
            }
        }
    } }
}
