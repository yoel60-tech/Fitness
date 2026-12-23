package com.fitness.app.feature.workouts

import android.content.Intent
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import android.widget.Toast
import com.fitness.core.AppContainer
import com.fitness.core.repository.ExternalWorkout
import com.fitness.core.repository.parseExternalWorkout
import com.fitness.core.repository.toStrengthWorkout

/** The workout carried by a `fitness://workout` link, or null for any other intent. */
fun externalWorkoutFrom(intent: Intent?): ExternalWorkout? {
    val uri = intent?.data ?: return null
    // Reopened from the recent-apps list: the same link, not a new workout.
    if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return null
    if (intent.action != Intent.ACTION_VIEW || uri.scheme != "fitness" || uri.host != "workout") return null
    return parseExternalWorkout(uri::getQueryParameter, System.currentTimeMillis())
}

/**
 * Asks before saving. Any app or web page can open the link, so nothing reaches
 * the log without a tap here.
 */
@Composable
fun ExternalWorkoutPrompt(container: AppContainer, workout: ExternalWorkout) {
    val userId = container.currentUserId ?: return
    val context = LocalContext.current
    var done by rememberSaveable { mutableStateOf(false) }
    var weightKg by remember { mutableStateOf<Double?>(null) }
    LaunchedEffect(userId) {
        weightKg = runCatching { container.profiles.get(userId)?.weightKg }.getOrNull()
    }
    if (done) return

    val entry = workout.toStrengthWorkout(weightKg)
    AlertDialog(
        onDismissRequest = { done = true },
        title = { Text("להוסיף את האימון?") },
        text = {
            Text(
                "${workout.name} · ${workout.minutes} דקות · " +
                    "${entry.caloriesBurned} קלוריות" +
                    if (entry.caloriesEstimated) " (הערכה)" else "",
            )
        },
        confirmButton = {
            TextButton(onClick = {
                done = true
                container.workouts.saveWorkout(userId, entry) {
                    Toast.makeText(context.applicationContext, "האימון לא נשמר", Toast.LENGTH_LONG).show()
                }
                Toast.makeText(context.applicationContext, "האימון נוסף", Toast.LENGTH_SHORT).show()
            }) { Text("הוסף") }
        },
        dismissButton = { TextButton(onClick = { done = true }) { Text("לא עכשיו") } },
    )
}
