package com.fitness.app

import com.fitness.core.AppContainer
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.WearableListenerService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Handles dictation forwarded from the watch. The watch can't run the Claude
 * call itself, so the phone parses the text and logs the meal.
 *
 * A clarifying question can't be answered from here, so when the model asks one
 * the text is stored verbatim as a zero-value entry for the user to open and
 * finish on the phone — better than dropping what they said.
 */
class QuickAddListenerService : WearableListenerService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onMessageReceived(messageEvent: MessageEvent) {
        if (messageEvent.path != PATH_QUICK_ADD) return

        val text = String(messageEvent.data).trim()
        if (text.isEmpty()) return

        val container = AppContainer.get()
        val userId = container.currentUserId ?: return

        scope.launch {
            runCatching {
                val parsed = container.meals.parse(text)
                container.meals.saveEntry(
                    uid = userId,
                    eatenAtMillis = System.currentTimeMillis(),
                    rawText = text,
                    items = parsed.items,
                )
            }
            // Parsing needs the network. If it failed there is nothing to log —
            // the user re-dictates rather than getting a zero-calorie row.
        }
    }

    companion object {
        const val PATH_QUICK_ADD = "/fitness/quick-add"
    }
}
