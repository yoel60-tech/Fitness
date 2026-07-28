package com.fitness.wear

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.speech.RecognizerIntent
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material.Button
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.Scaffold
import androidx.wear.compose.material.Text
import com.fitness.core.model.DailySummary
import com.google.android.gms.wearable.Wearable
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.util.Locale

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { WearApp() }
    }
}

@Composable
private fun WearApp() {
    val context = LocalContext.current
    var summary by remember { mutableStateOf(DailySummary.empty("")) }
    var status by remember { mutableStateOf<String?>(null) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()

    LaunchedEffect(Unit) { summary = SummaryStore.load(context) }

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
                    onSuccess = { "נשלח לטלפון" },
                    onFailure = { "הטלפון לא זמין" },
                )
        }
    }

    MaterialTheme {
        Scaffold {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = summary.caloriesRemaining?.let { "$it" } ?: "${summary.calories}",
                    style = MaterialTheme.typography.display1,
                )
                Text(
                    text = if (summary.calorieGoal != null) "קלוריות שנותרו" else "קלוריות שנצרכו",
                    style = MaterialTheme.typography.caption1,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = "חלבון ${summary.protein.toInt()}" +
                        (summary.proteinGoal?.let { " / $it" } ?: "") + " ג'",
                    style = MaterialTheme.typography.caption2,
                    modifier = Modifier.padding(top = 4.dp),
                )

                Button(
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
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp),
                ) {
                    Text("הוסף בקול")
                }

                status?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.caption3,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
        }
    }
}

const val PATH_QUICK_ADD = "/fitness/quick-add"

private suspend fun sendToPhone(context: android.content.Context, text: String) {
    val nodes = Wearable.getNodeClient(context).connectedNodes.await()
    if (nodes.isEmpty()) error("no connected node")
    nodes.forEach { node ->
        Wearable.getMessageClient(context)
            .sendMessage(node.id, PATH_QUICK_ADD, text.toByteArray())
            .await()
    }
}
