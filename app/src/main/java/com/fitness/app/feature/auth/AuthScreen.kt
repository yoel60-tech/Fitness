package com.fitness.app.feature.auth

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.credentials.GetCredentialRequest
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.fitness.app.R
import com.fitness.core.remote.FirestoreDataSource
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.security.MessageDigest
import java.util.UUID

/**
 * Google Sign-In through Credential Manager, handed to Firebase Auth.
 *
 * The server client ID comes from google-services.json — the google-services
 * plugin generates default_web_client_id — so there is nothing to configure by
 * hand. Google receives the SHA-256 of the nonce; that pairing is what proves
 * the token was minted for this sign-in attempt.
 */
class GoogleAuth(private val remote: FirestoreDataSource = FirestoreDataSource()) {

    suspend fun signIn(context: Context): String {
        val rawNonce = UUID.randomUUID().toString()
        val hashedNonce = MessageDigest.getInstance("SHA-256")
            .digest(rawNonce.toByteArray())
            .joinToString("") { "%02x".format(it) }

        val option = GetGoogleIdOption.Builder()
            .setFilterByAuthorizedAccounts(false)
            .setServerClientId(context.getString(R.string.default_web_client_id))
            .setNonce(hashedNonce)
            .build()

        val request = GetCredentialRequest.Builder()
            .addCredentialOption(option)
            .build()

        val result = CredentialManager.create(context).getCredential(context, request)
        val credential = GoogleIdTokenCredential.createFrom(result.credential.data)

        return remote.signInWithGoogle(credential.idToken)
    }
}

class AuthViewModel(
    private val googleAuth: GoogleAuth = GoogleAuth(),
) : ViewModel() {

    private val _state = MutableStateFlow(AuthState())
    val state: StateFlow<AuthState> = _state.asStateFlow()

    fun signIn(context: Context, onSuccess: () -> Unit) {
        _state.value = AuthState(loading = true)
        viewModelScope.launch {
            runCatching { googleAuth.signIn(context) }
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

@Composable
fun AuthScreen(
    viewModel: AuthViewModel,
    onOpenTerms: () -> Unit,
    onSignedIn: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    // Signing in with Google also creates the account, so the terms are approved first.
    var acceptedTerms by rememberSaveable { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = "מעקב תזונה",
            style = MaterialTheme.typography.headlineLarge,
        )
        Text(
            text = "רשום מה אכלת במילים שלך, וקבל קלוריות וחלבון",
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp, bottom = 32.dp),
        )

        if (state.loading) {
            CircularProgressIndicator()
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = acceptedTerms, onCheckedChange = { acceptedTerms = it })
                Text(
                    text = "קראתי ואני מאשר את תנאי השימוש ומדיניות הפרטיות",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            TextButton(onClick = onOpenTerms) {
                Text("קריאת תנאי השימוש ומדיניות הפרטיות")
            }
            Button(
                onClick = { viewModel.signIn(context, onSignedIn) },
                enabled = acceptedTerms,
            ) {
                Text("התחברות עם Google")
            }
        }

        state.error?.let {
            Text(
                text = it,
                color = MaterialTheme.colorScheme.error,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 16.dp),
            )
        }
    }
}
