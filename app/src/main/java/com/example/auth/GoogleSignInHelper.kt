package com.example.auth

import android.content.Context
import android.content.MutableContextWrapper
import android.util.Base64
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import com.example.R
import com.example.data.model.GoogleAccountProfile
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenParsingException
import java.security.SecureRandom

sealed interface GoogleSignInResult {
    data class Success(val profile: GoogleAccountProfile) : GoogleSignInResult
    data object Cancelled : GoogleSignInResult
    data class Error(val message: String) : GoogleSignInResult
}

object GoogleSignInHelper {

    suspend fun signIn(activityContext: Context): GoogleSignInResult {
        val webClientId = runCatching {
            activityContext.getString(R.string.default_web_client_id)
        }.getOrNull()?.trim().orEmpty()

        if (webClientId.isEmpty()) {
            return GoogleSignInResult.Error(
                "Google Sign-In client ID is not configured in this build. You can still paste your own API key below."
            )
        }

        val wrappedContext = MutableContextWrapper(activityContext)
        val credentialManager = CredentialManager.create(wrappedContext)
        val option = GetSignInWithGoogleOption.Builder(webClientId)
            .setNonce(generateNonce())
            .build()
        val request = GetCredentialRequest.Builder()
            .addCredentialOption(option)
            .build()

        return try {
            val response = credentialManager.getCredential(
                context = wrappedContext,
                request = request
            )
            val credential = response.credential
            if (credential is CustomCredential &&
                credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
            ) {
                val googleCred = GoogleIdTokenCredential.createFrom(credential.data)
                val email = googleCred.id.trim()
                if (email.isEmpty()) {
                    GoogleSignInResult.Error("Google Sign-In did not return an account email.")
                } else {
                    GoogleSignInResult.Success(
                        GoogleAccountProfile(
                            email = email,
                            displayName = googleCred.displayName?.trim().orEmpty(),
                            photoUrl = googleCred.profilePictureUri?.toString()
                        )
                    )
                }
            } else {
                GoogleSignInResult.Error("Unsupported credential type returned.")
            }
        } catch (_: GetCredentialCancellationException) {
            GoogleSignInResult.Cancelled
        } catch (_: NoCredentialException) {
            GoogleSignInResult.Error(
                "No Google account available on this device. Add a Google account in device settings or enter your API key directly."
            )
        } catch (e: GoogleIdTokenParsingException) {
            GoogleSignInResult.Error("Could not parse Google Sign-In response: ${e.localizedMessage ?: "Invalid token"}")
        } catch (e: GetCredentialException) {
            GoogleSignInResult.Error(e.localizedMessage ?: "Google Sign-In failed. Check Google Play Services on this device.")
        } catch (e: Exception) {
            GoogleSignInResult.Error(e.localizedMessage ?: "Google Sign-In failed.")
        }
    }

    suspend fun signOut(context: Context) {
        runCatching {
            val credentialManager = CredentialManager.create(context.applicationContext)
            credentialManager.clearCredentialState(ClearCredentialStateRequest())
        }
    }

    private fun generateNonce(): String {
        val bytes = ByteArray(24)
        SecureRandom().nextBytes(bytes)
        return Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
    }
}
