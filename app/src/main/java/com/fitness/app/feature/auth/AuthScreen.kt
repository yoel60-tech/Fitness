package com.fitness.app.feature.auth

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import android.content.Context
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.compose.material3.Checkbox
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.fitness.app.ui.components.FitnessCard
import com.fitness.app.ui.theme.Space
import com.fitness.core.remote.FirestoreDataSource
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class AuthViewModel(
    private val remote: FirestoreDataSource = FirestoreDataSource(),
) : ViewModel() {

    private val _state = MutableStateFlow(AuthState())
    val state: StateFlow<AuthState> = _state.asStateFlow()

    fun signInWithGoogle(context: Context, onSuccess: () -> Unit) {
        val webClientId = googleWebClientId(context)
        if (webClientId == null) {
            _state.value = AuthState(error = "החיבור לגוגל לא הוגדר בגרסה הזאת.")
            return
        }
        _state.value = AuthState(loading = true)
        viewModelScope.launch {
            runCatching {
                val google = pickGoogleAccount(context, webClientId)
                remote.signInWithGoogle(google.idToken, google.displayName)
            }.onSuccess {
                _state.value = AuthState()
                onSuccess()
            }.onFailure { e ->
                _state.value = if (e is GetCredentialCancellationException) {
                    AuthState()
                } else {
                    AuthState(error = "ההתחברות עם גוגל נכשלה. בדוק חיבור לאינטרנט ונסה שוב.")
                }
            }
        }
    }
}

data class AuthState(
    val loading: Boolean = false,
    val error: String? = null,
)

@Composable
fun AuthScreen(
    viewModel: AuthViewModel,
    onOpenTerms: () -> Unit,
    onSignedIn: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    // Signing in also creates the account, so the terms are approved first.
    var acceptedTerms by rememberSaveable { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(Space.x8),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = "מעקב תזונה",
            style = MaterialTheme.typography.headlineLarge,
        )
        Text(
            text = "רושמים מה אכלתם, ורואים כמה נשאר להיום",
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = Space.x2, bottom = Space.x8),
        )

        val context = LocalContext.current
        Button(
            onClick = { viewModel.signInWithGoogle(context) { onSignedIn() } },
            enabled = !state.loading && acceptedTerms,
            modifier = Modifier.fillMaxWidth(),
        ) {
            if (state.loading) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
            } else {
                Text("התחברות עם Google")
            }
        }

        Row(
            modifier = Modifier.padding(top = Space.x4),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(checked = acceptedTerms, onCheckedChange = { acceptedTerms = it })
            Text(
                text = "קראתי ואני מאשר את תנאי השימוש ומדיניות הפרטיות",
                style = MaterialTheme.typography.bodySmall,
            )
        }
        TextButton(onClick = onOpenTerms) {
            Text("קריאת תנאי השימוש ומדיניות הפרטיות")
        }

        state.error?.let { message ->
            FitnessCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = Space.x6),
                container = MaterialTheme.colorScheme.errorContainer,
            ) {
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(Space.x4),
                )
            }
        }
    }
}
