package app.ledger.auth

import android.app.Activity
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import app.ledger.BuildConfig
import app.ledger.core.Api
import app.ledger.core.ApiException
import app.ledger.core.CredentialBody
import app.ledger.core.NativeSession
import app.ledger.core.SessionAuthority
import app.ledger.core.SessionStore
import app.ledger.core.SessionUser
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.lang.ref.WeakReference

sealed interface AuthState {
    data object Checking : AuthState
    data object SignedOut : AuthState
    data class SignedIn(val userId: String) : AuthState
}

/**
 * Owns the server session. Google sign-in (Credential Manager) yields an ID token for
 * the web client ID; the backend exchanges it at /auth/native/session for a session
 * token, which [SessionStore] keeps encrypted.
 */
class AuthManager(private val api: Api, private val store: SessionStore) : SessionAuthority {
    private val _state = MutableStateFlow<AuthState>(AuthState.Checking)
    val state: StateFlow<AuthState> = _state

    /** Credential Manager needs a live Activity to show its sheet. */
    var activity: WeakReference<Activity?> = WeakReference(null)

    val devMode: Boolean get() = BuildConfig.AUTH_MODE == "dev"

    fun restore() {
        val saved = store.load()
        if (saved != null) {
            api.token = saved.token
            _state.value = AuthState.SignedIn(saved.userId ?: "")
        } else {
            _state.value = AuthState.SignedOut
        }
    }

    /** Interactive sign-in from the sign-in screen. */
    suspend fun signIn(activity: Activity) {
        val idToken = googleIdToken(activity, interactive = true)
            ?: throw ApiException(0, "Sign-in was cancelled.")
        exchange(idToken)
    }

    /** Debug builds against a local backend running AUTH_PROVIDER=dev: the token is the user id. */
    fun devSignIn(userId: String) {
        store.save(userId, userId, 30L * 24 * 3600)
        api.token = userId
        _state.value = AuthState.SignedIn(userId)
    }

    private suspend fun exchange(idToken: String) {
        api.token = null
        val session: NativeSession = api.post("/auth/native/session", CredentialBody(idToken))
        store.save(session.token, session.user.id, session.expires_in)
        api.token = session.token
        _state.value = AuthState.SignedIn(session.user.id)
    }

    override suspend fun renewSession(): Boolean {
        if (devMode) return false
        val current = activity.get() ?: return false
        val idToken = runCatching { googleIdToken(current, interactive = false) }.getOrNull() ?: return false
        val previousUser = store.lastUserId()
        return runCatching {
            val session: NativeSession = Api(api.baseUrl).post("/auth/native/session", CredentialBody(idToken))
            if (previousUser != null && previousUser != session.user.id) return false
            store.save(session.token, session.user.id, session.expires_in)
            api.token = session.token
            true
        }.getOrDefault(false)
    }

    override suspend fun confirmIdentity(): Boolean {
        if (devMode) return true
        val current = activity.get() ?: return false
        val idToken = runCatching { googleIdToken(current, interactive = true, authorizedOnly = true) }
            .getOrNull() ?: return false
        return runCatching {
            // A separate client so this call can't recurse into another 428/401 recovery.
            Api(api.baseUrl).apply { token = api.token }.postJson("/auth/reauth", CredentialBody(idToken))
            true
        }.getOrDefault(false)
    }

    override fun sessionLost() {
        store.clear()
        api.token = null
        _state.value = AuthState.SignedOut
    }

    suspend fun signOut() {
        runCatching { api.delete("/auth/session") }
        activity.get()?.let { runCatching { CredentialManager.create(it).clearCredentialState(ClearCredentialStateRequest()) } }
        sessionLost()
    }

    private suspend fun googleIdToken(activity: Activity, interactive: Boolean, authorizedOnly: Boolean = false): String? {
        val clientId = BuildConfig.GOOGLE_WEB_CLIENT_ID
        if (clientId.isBlank()) throw ApiException(0, "This build has no Google client ID. Set ledger.googleWebClientId in android/local.properties.")
        val option = when {
            !interactive -> GetGoogleIdOption.Builder()
                .setServerClientId(clientId)
                .setFilterByAuthorizedAccounts(true)
                .setAutoSelectEnabled(true)
                .build()
            authorizedOnly -> GetGoogleIdOption.Builder()
                .setServerClientId(clientId)
                .setFilterByAuthorizedAccounts(true)
                .setAutoSelectEnabled(false)
                .build()
            else -> GetSignInWithGoogleOption.Builder(clientId).build()
        }
        val request = GetCredentialRequest.Builder().addCredentialOption(option).build()
        return try {
            val credential = CredentialManager.create(activity).getCredential(activity, request).credential
            if (credential is CustomCredential && credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                GoogleIdTokenCredential.createFrom(credential.data).idToken
            } else null
        } catch (cancelled: GetCredentialCancellationException) {
            null
        } catch (none: NoCredentialException) {
            if (interactive) throw ApiException(0, "No Google account is available on this phone.") else null
        } catch (error: GetCredentialException) {
            Log.w("Ledger", "Google sign-in failed: ${error.type}")
            if (interactive) throw ApiException(0, "Google sign-in failed. Try again.") else null
        }
    }
}
