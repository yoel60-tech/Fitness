package com.fitness.app.feature.auth

import android.content.Context
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import androidx.compose.material3.Checkbox
import androidx.compose.material3.OutlinedButton
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.fitness.app.ui.components.FitnessCard
import com.fitness.app.ui.theme.FitnessShape
import com.fitness.app.ui.theme.Space
import com.fitness.app.ui.theme.Tier
import com.fitness.core.remote.FirestoreDataSource
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Private family app — no real identity check, just "which of us is this".
 * Firebase still issues a real (anonymous) uid, so Firestore security rules
 * work exactly as before.
 */
class AuthViewModel(
    private val remote: FirestoreDataSource = FirestoreDataSource(),
) : ViewModel() {

    private val _state = MutableStateFlow(AuthState())
    val state: StateFlow<AuthState> = _state.asStateFlow()

    /** Google sign-in through Credential Manager; the person cards still work without it. */
    fun signInWithGoogle(context: Context, onSuccess: () -> Unit) {
        val webClientId = context.resources
            .getIdentifier("default_web_client_id", "string", context.packageName)
            .takeIf { it != 0 }
            ?.let { context.getString(it) }
        if (webClientId == null) {
            _state.value = AuthState(error = "החיבור לגוגל עדיין לא הוגדר. אפשר להמשיך עם בחירת השם.")
            return
        }
        _state.value = AuthState(loading = true)
        viewModelScope.launch {
            runCatching {
                val request = GetCredentialRequest.Builder()
                    .addCredentialOption(GetSignInWithGoogleOption.Builder(webClientId).build())
                    .build()
                val credential = CredentialManager.create(context)
                    .getCredential(context, request).credential
                check(
                    credential is CustomCredential &&
                        credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL,
                )
                val google = GoogleIdTokenCredential.createFrom(credential.data)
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

    fun signInAs(displayName: String, onSuccess: () -> Unit) {
        _state.value = AuthState(loading = true)
        viewModelScope.launch {
            runCatching { remote.signInAs(displayName) }
                .onSuccess {
                    _state.value = AuthState()
                    onSuccess()
                }
                .onFailure {
                    _state.value = AuthState(
                        error = "ההתחברות נכשלה. בדוק חיבור לאינטרנט ונסה שוב.",
                    )
                }
        }
    }
}

data class AuthState(
    val loading: Boolean = false,
    val error: String? = null,
)

private val PEOPLE = listOf("יואל", "ריקי")

@Composable
fun AuthScreen(
    viewModel: AuthViewModel,
    onOpenTerms: () -> Unit,
    onSignedIn: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    // Signing in also creates the account, so the terms are approved first.
    var acceptedTerms by rememberSaveable { mutableStateOf(false) }
    // Which card was tapped, so the indicator can live inside it rather than
    // replacing the whole screen.
    var pending by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(state.error) {
        if (state.error != null) pending = null
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(Space.x8),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = "מעקב תזונה",
            style = MaterialTheme.typography.headlineLarge,
        )
        Text(
            text = "מי משתמש באפליקציה?",
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = Space.x2, bottom = Space.x8),
        )

        // Two named people is the entire identity model, so they are people,
        // not form controls.
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(Space.x3),
        ) {
            PEOPLE.forEachIndexed { index, name ->
                PersonCard(
                    name = name,
                    accent = if (index == 0) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.secondaryContainer
                    },
                    accentContent = if (index == 0) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSecondaryContainer
                    },
                    loading = pending == name,
                    enabled = !state.loading && acceptedTerms,
                    modifier = Modifier.weight(1f),
                    onClick = {
                        pending = name
                        viewModel.signInAs(name) { onSignedIn() }
                    },
                )
            }
        }

        val context = LocalContext.current
        OutlinedButton(
            onClick = { viewModel.signInWithGoogle(context) { onSignedIn() } },
            enabled = !state.loading && acceptedTerms,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = Space.x6),
        ) { Text("התחברות עם Google") }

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
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(Space.x4),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        textAlign = TextAlign.Center,
                    )
                    TextButton(
                        onClick = { pending?.let { viewModel.signInAs(it) { onSignedIn() } } },
                        enabled = pending != null,
                    ) { Text("נסה שוב") }
                }
            }
        }
    }
}

@Composable
private fun PersonCard(
    name: String,
    accent: Color,
    accentContent: Color,
    loading: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    FitnessCard(
        modifier = modifier,
        container = Tier.hero,
        shape = FitnessShape.hero,
        border = androidx.compose.foundation.BorderStroke(
            1.dp,
            MaterialTheme.colorScheme.outlineVariant,
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(enabled = enabled, onClick = onClick)
                .heightIn(min = 128.dp)
                .padding(Space.x4),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(accent),
                contentAlignment = Alignment.Center,
            ) {
                if (loading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(24.dp),
                        strokeWidth = 2.dp,
                        color = accentContent,
                    )
                } else {
                    Text(
                        text = name.take(1),
                        style = MaterialTheme.typography.headlineSmall,
                        color = accentContent,
                    )
                }
            }
            Text(
                text = name,
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(top = Space.x3),
            )
        }
    }
}
