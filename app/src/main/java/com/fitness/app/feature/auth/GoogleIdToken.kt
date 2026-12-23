package com.fitness.app.feature.auth

import android.content.Context
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential

/** The account picker's answer: a token Firebase accepts, and the name to greet with. */
data class GoogleAccount(val idToken: String, val displayName: String?)

/** Null when this build has no Google client configured in google-services.json. */
fun googleWebClientId(context: Context): String? =
    context.resources
        .getIdentifier("default_web_client_id", "string", context.packageName)
        .takeIf { it != 0 }
        ?.let { context.getString(it) }

/** Shows Android's Google account picker. [context] must be an Activity. */
suspend fun pickGoogleAccount(context: Context, webClientId: String): GoogleAccount {
    val request = GetCredentialRequest.Builder()
        .addCredentialOption(GetSignInWithGoogleOption.Builder(webClientId).build())
        .build()
    val credential = CredentialManager.create(context).getCredential(context, request).credential
    check(
        credential is CustomCredential &&
            credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL,
    )
    val google = GoogleIdTokenCredential.createFrom(credential.data)
    return GoogleAccount(google.idToken, google.displayName)
}
