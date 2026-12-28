package com.cehome.app.hue

import android.content.Context
import android.os.Build
import com.ce.kit.log.AppLog
import com.cehome.app.BuildConfig
import com.cehome.app.auth.BrowserSignIn
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import net.openid.appauth.ClientAuthentication
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Signing in to the Philips Hue account. Hue only comes back to an https address and asks for the app's secret, which must
 * not travel inside an app: both go through our own server (Ce/sync-worker), which keeps nothing.
 */
open class HueAuth(context: Context, clientId: String = BuildConfig.HUE_CLIENT_ID, server: String = BuildConfig.SYNC_URL) : BrowserSignIn(
    context, clientId,
    Service(
        name = "Hue", tag = "Hue",
        authorize = "https://api.meethue.com/v2/oauth2/authorize", token = "$server/hue/token",
        redirect = "$server/hue/callback",
        key = "cehome_hue", store = "hue_tokens", account = "hue",
        extra = mapOf("devicename" to Build.MODEL),
    ),
    object : ClientAuthentication {
        override fun getRequestHeaders(clientId: String) = mapOf("x-app" to BuildConfig.SYNC_APP_KEY)
        override fun getRequestParameters(clientId: String) = mapOf("client_id" to clientId)
    },
) {
    /** The key of the bridge for orders that come through the cloud (another one than at home). */
    open var bridgeKey: String?
        get() = store.loadSecret("hue")
        set(value) { store.saveSecret("hue", value.orEmpty()) }

    /**
     * The sign-in lasts a week and each renewal needs our server: it is renewed days before, while everything answers, so
     * that a routine never depends on it.
     */
    open suspend fun keepFresh() { accessToken(FRESH) }

    /** Until when the present sign-in is good, for the log. */
    open val goodUntil: Long? get() = runCatching { store.load("hue")?.expiresAtMillis }.getOrNull()

    private companion object { const val FRESH = 5 * 24 * 3_600_000L }
}

/**
 * The same bridge from anywhere, through the Philips Hue cloud: the same orders and the same ids as at home. It is what the
 * routines use away from home, because Google Home answers no app while the phone is locked.
 */
class HueCloud(val auth: HueAuth, private val api: String = "https://api.meethue.com/route") : HueLink {
    val connected: Boolean get() = !auth.bridgeKey.isNullOrEmpty() && auth.signedIn

    /** For Settings → Diagnostics. */
    val status: String get() = when {
        !connected -> "not connected"
        else -> "connected" + auth.goodUntil?.let { ", sign-in good for ${(it - System.currentTimeMillis()) / 3_600_000} h" }.orEmpty()
    }

    private val http = OkHttpClient.Builder().callTimeout(12, TimeUnit.SECONDS).build()

    private suspend fun call(method: String, path: String, body: JSONObject? = null): String = withContext(Dispatchers.IO) {
        val start = System.nanoTime()
        // What was asked, without the id: "PUT light".
        val what = "$method ${path.substringAfter("/resource/").substringBefore('/').ifEmpty { path }}"
        val token = auth.accessToken() ?: throw HueException(401)
        val request = Request.Builder().url(api + path).header("Authorization", "Bearer $token")
            .apply { auth.bridgeKey?.takeIf { it.isNotEmpty() }?.let { header("hue-application-key", it) } }
            .method(method, body?.toString()?.toRequestBody(JSON)).build()
        for (attempt in 0 until TRIES) {
            val (code, answer) = http.newCall(request).execute().use { it.code to it.body.string() }
            val millis = (System.nanoTime() - start) / 1_000_000
            if (code in 200..299) {
                if (method != "GET") AppLog.i("Hue", "cloud: $what done in $millis ms")
                return@withContext answer
            }
            AppLog.i("Hue", "cloud: $what answered $code after $millis ms: ${answer.take(160)}")
            if ((code != 429 && code != 503) || attempt == TRIES - 1) throw HueException(code)
            delay(500L * (attempt + 1))
        }
        error("unreachable")
    }

    override suspend fun get(path: String) = JSONObject(call("GET", path))
    override suspend fun put(path: String, body: JSONObject) { call("PUT", path, body) }

    /** Once signed in: "presses" the bridge's button from afar and asks it for a key. */
    suspend fun connect(): Boolean = runCatching {
        auth.bridgeKey = null
        call("PUT", "/api/0/config", JSONObject().put("linkbutton", true))
        val answer = JSONArray(call("POST", "/api", JSONObject().put("devicetype", "cehome#${Build.MODEL.take(19)}"))).getJSONObject(0)
        val key = answer.optJSONObject("success")?.optString("username").orEmpty()
        check(key.isNotEmpty()) { "the bridge gave no key" }
        auth.bridgeKey = key
    }.onFailure { AppLog.e("Hue", "cloud: could not connect", it); auth.signOut() }.isSuccess

    fun forget() = auth.signOut()

    private companion object {
        const val TRIES = 3
        val JSON = "application/json".toMediaType()
    }
}
