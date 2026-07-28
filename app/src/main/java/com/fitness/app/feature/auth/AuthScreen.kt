package com.fitness.app.feature.auth

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.credentials.CredentialManager
import androidx.credentials.GetCredentialRequest
import com.fitness.core.BuildConfig
import com.fitness.core.remote.RemoteDataSource
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.security.MessageDigest
import java.util.UUID

/**
 * Google Sign-In through Credential Manager. Google is given the SHA-256 of the
 * nonce while Supabase gets the raw value — that pairing is what proves the
 * token was minted for this sign-in attempt.
 */
class GoogleAuth(private val remote: RemoteDataSource = RemoteDataSource()) {

    suspend fun signIn(context: Context) {
        val rawNonce = UUID.randomUUID().toString()
        val hashedNonce = MessageDigest.getInstance("SHA-256")
            .digest(rawNonce.toByteArray())
            .joinToString("") { "%02x".format(it) }

        val option = GetGoogleIdOption.Builder()
            .setFilterByAuthorizedAccounts(false)
            .setServerClientId(BuildConfig.GOOGLE_WEB_CLIENT_ID)
            .setNonce(hashedNonce)
            .build()

        val request = GetCredentialRequest.Builder()
            .addCredentialOption(option)
            .build()

        val result = CredentialManager.create(context).getCredential(context, request)
        val credential = GoogleIdTokenCredential.createFrom(result.credential.data)

        remote.signInWithGoogle(credential.idToken)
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
                    _state.value = AuthState(error = "ההתחברות נכשלה. בדוק חיבור לאינטרנט ונסה שוב.")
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
    onSignedIn: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current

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
            Button(onClick = { viewModel.signIn(context, onSignedIn) }) {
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
