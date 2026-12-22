package com.cehome.app.spotify

import com.ce.kit.log.AppLog
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.ce.kit.auth.TokenFailure
import com.ce.kit.auth.TokenStore
import com.ce.kit.auth.Tokens
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import net.openid.appauth.AuthorizationException
import net.openid.appauth.AuthorizationRequest
import net.openid.appauth.AuthorizationResponse
import net.openid.appauth.AuthorizationService
import net.openid.appauth.AuthorizationServiceConfiguration
import net.openid.appauth.GrantTypeValues
import net.openid.appauth.ResponseTypeValues
import net.openid.appauth.TokenRequest
import net.openid.appauth.TokenResponse
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Signing in to Spotify the same way Cemail and Celander sign in to Google (AppAuth: the system browser, code + PKCE,
 * no client secret in the app); the tokens are kept encrypted with the kit's [TokenStore].
 */
open class SpotifyAuth(context: Context, private val clientId: String) {
    private val service = AuthorizationService(context.applicationContext)
    private val config = AuthorizationServiceConfiguration(
        Uri.parse("https://accounts.spotify.com/authorize"),
        Uri.parse("https://accounts.spotify.com/api/token"),
    )
    private val store = TokenStore(context, "cehome_spotify", "spotify_tokens")
    private val mutex = Mutex()

    val isConfigured: Boolean get() = clientId.isNotBlank()
    open val signedIn: Boolean get() = store.load(ACCOUNT) != null

    fun signInIntent(): Intent? {
        if (!isConfigured) return null
        val request = AuthorizationRequest.Builder(config, clientId, ResponseTypeValues.CODE, Uri.parse(REDIRECT))
            .setScope(SCOPES)
            .build()
        return service.getAuthorizationRequestIntent(request)
    }

    /** true once signed in. */
    suspend fun handleResult(data: Intent?): Boolean = withContext(Dispatchers.IO) {
        val response = data?.let { AuthorizationResponse.fromIntent(it) } ?: run {
            // Closed, refused or a Spotify error: the reason goes to the log.
            AppLog.i("Music", "sign-in not completed: " + (data?.let { net.openid.appauth.AuthorizationException.fromIntent(it) }?.let { it.error ?: it.errorDescription } ?: "cancelled"))
            return@withContext false
        }
        val token = runCatching { exchange(response.createTokenExchangeRequest()) }
            .onFailure { AppLog.e("Music", "token exchange failed", it) }.getOrNull() ?: return@withContext false
        store.save(ACCOUNT, Tokens(token.refreshToken, token.accessToken, token.accessTokenExpirationTime ?: 0L))
        true
    }

    fun signOut() = store.clear(ACCOUNT)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /**
     * A valid access token (refreshed when about to expire); null when Spotify must be connected again. Spotify gives a new
     * refresh token each time and the old one stops working: once asked for, the answer is always kept, also when whoever
     * asked has gone (another tab was opened, the widget got tired of waiting). Losing it would sign the user out.
     */
    open suspend fun accessToken(): String? = scope.async { renewed() }.await()

    private suspend fun renewed(): String? = mutex.withLock {
        val tokens = store.load(ACCOUNT) ?: return null
        if (tokens.accessToken != null && tokens.expiresAtMillis - System.currentTimeMillis() > 60_000) return tokens.accessToken
        val refresh = tokens.refreshToken ?: return null
        val request = TokenRequest.Builder(config, clientId).setGrantType(GrantTypeValues.REFRESH_TOKEN).setRefreshToken(refresh).build()
        val response = exchange(request)
        if (response == null) {
            AppLog.i("Music", "Spotify no longer accepts the saved sign-in: it must be connected again")
            store.clear(ACCOUNT)
            return null
        }
        val fresh = Tokens(response.refreshToken ?: refresh, response.accessToken, response.accessTokenExpirationTime ?: 0L)
        store.save(ACCOUNT, fresh)
        fresh.accessToken
    }

    private suspend fun exchange(request: TokenRequest): TokenResponse? = suspendCancellableCoroutine { cont ->
        service.performTokenRequest(request) { response, error: AuthorizationException? ->
            if (response != null) cont.resume(response)
            else TokenFailure.of(error)?.let { cont.resumeWithException(it) } ?: cont.resume(null)
        }
    }

    companion object {
        private const val ACCOUNT = "spotify"
        /** Must be listed as a Redirect URI of the app in Spotify's developer dashboard. */
        const val REDIRECT = "com.cehome.app://spotify"
        private const val SCOPES = "user-read-playback-state user-modify-playback-state user-read-currently-playing playlist-read-private user-library-read user-read-recently-played"
    }
}
