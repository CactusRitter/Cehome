package com.cehome.app.auth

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
import net.openid.appauth.ClientAuthentication
import net.openid.appauth.GrantTypeValues
import net.openid.appauth.NoClientAuthentication
import net.openid.appauth.ResponseTypeValues
import net.openid.appauth.TokenRequest
import net.openid.appauth.TokenResponse
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Signing in to a service the same way Cemail and Celander sign in to Google (AppAuth: the system browser, code + PKCE,
 * no client secret in the app); the tokens are kept encrypted with the kit's [TokenStore].
 */
open class BrowserSignIn(
    context: Context,
    private val clientId: String,
    private val service: Service,
    private val proof: ClientAuthentication = NoClientAuthentication.INSTANCE,
) {
    /** [store] is the name of its file, [key] of the key that locks it and [account] of the account: changing any signs everybody out. */
    class Service(
        val name: String, val tag: String, authorize: String, token: String, val redirect: String,
        val key: String, val store: String, val account: String,
        val scopes: String? = null, val extra: Map<String, String> = emptyMap(),
    ) {
        val config = AuthorizationServiceConfiguration(Uri.parse(authorize), Uri.parse(token))
    }

    private val browser = AuthorizationService(context.applicationContext)
    protected val store = TokenStore(context, service.key, service.store)
    private val mutex = Mutex()

    val isConfigured: Boolean get() = clientId.isNotBlank()
    open val signedIn: Boolean get() = store.load(service.account) != null

    fun signInIntent(): Intent? {
        if (!isConfigured) return null
        val request = AuthorizationRequest.Builder(service.config, clientId, ResponseTypeValues.CODE, Uri.parse(service.redirect))
            .setScope(service.scopes)
            .setAdditionalParameters(service.extra)
            .build()
        return browser.getAuthorizationRequestIntent(request)
    }

    /** true once signed in. */
    suspend fun handleResult(data: Intent?): Boolean = withContext(Dispatchers.IO) {
        val response = data?.let { AuthorizationResponse.fromIntent(it) } ?: run {
            // Closed, refused or an error of the service: the reason goes to the log.
            AppLog.i(service.tag, "sign-in not completed: " + (data?.let { net.openid.appauth.AuthorizationException.fromIntent(it) }?.let { it.error ?: it.errorDescription } ?: "cancelled"))
            return@withContext false
        }
        val token = runCatching { exchange(response.createTokenExchangeRequest()) }
            .onFailure { AppLog.e(service.tag, "token exchange failed", it) }.getOrNull() ?: return@withContext false
        store.save(service.account, Tokens(token.refreshToken, token.accessToken, token.accessTokenExpirationTime ?: 0L))
        true
    }

    fun signOut() = store.clear(service.account)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /**
     * A valid access token (refreshed when about to expire); null when it must be connected again. The service gives a new
     * refresh token each time and the old one stops working: once asked for, the answer is always kept, also when whoever
     * asked has gone (another tab was opened, the widget got tired of waiting). Losing it would sign the user out.
     */
    open suspend fun accessToken(): String? = accessToken(60_000)

    /** The same, already renewed when it has less than [left] ms to go. */
    protected suspend fun accessToken(left: Long): String? = scope.async { renewed(left) }.await()

    private suspend fun renewed(left: Long): String? = mutex.withLock {
        val tokens = store.load(service.account) ?: return null
        if (tokens.accessToken != null && tokens.expiresAtMillis - System.currentTimeMillis() > left) return tokens.accessToken
        val refresh = tokens.refreshToken ?: return null
        val request = TokenRequest.Builder(service.config, clientId).setGrantType(GrantTypeValues.REFRESH_TOKEN).setRefreshToken(refresh).build()
        val response = exchange(request)
        if (response == null) {
            AppLog.i(service.tag, "${service.name} no longer accepts the saved sign-in: it must be connected again")
            store.clear(service.account)
            return null
        }
        val fresh = Tokens(response.refreshToken ?: refresh, response.accessToken, response.accessTokenExpirationTime ?: 0L)
        store.save(service.account, fresh)
        AppLog.i(service.tag, "sign-in renewed")
        fresh.accessToken
    }

    private suspend fun exchange(request: TokenRequest): TokenResponse? = suspendCancellableCoroutine { cont ->
        browser.performTokenRequest(request, proof) { response, error: AuthorizationException? ->
            if (response != null) cont.resume(response)
            else TokenFailure.of(error)?.let { cont.resumeWithException(it) } ?: cont.resume(null)
        }
    }
}
