package com.cehome.app.hue

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.X509TrustManager
import kotlin.coroutines.resume

/** A bridge found on the network (not yet paired). */
data class FoundBridge(val ip: String, val id: String?)

/**
 * The Hue Bridge on the home network (CLIP API v2). Its HTTPS certificate is signed by Philips' own authority, which
 * Android does not know: the first certificate seen while pairing is remembered and every later connection must show
 * the same one (trust on first use).
 */
class HueBridge(context: Context) {
    private val prefs = context.getSharedPreferences("hue_bridge", Context.MODE_PRIVATE)
    private val nsd = context.getSystemService(NsdManager::class.java)

    val ip: String? get() = prefs.getString(KEY_IP, null)
    private val appKey: String? get() = prefs.getString(KEY_APP_KEY, null)
    val paired: Boolean get() = ip != null && appKey != null

    fun forget() = prefs.edit().clear().apply()

    // --- HTTPS with the remembered certificate ---

    private val trust = object : X509TrustManager {
        override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = throw CertificateException()
        override fun checkServerTrusted(chain: Array<out X509Certificate>, authType: String?) {
            val seen = sha256(chain.first().encoded)
            val pinned = prefs.getString(KEY_PIN, null)
            when {
                pinned == null -> pendingPin = seen
                pinned != seen -> throw CertificateException("The Hue Bridge certificate changed")
            }
        }
        override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
    }

    /** The certificate seen while pairing, saved together with the key once pairing works. */
    @Volatile private var pendingPin: String? = null

    val http: OkHttpClient = OkHttpClient.Builder()
        .sslSocketFactory(SSLContext.getInstance("TLS").apply { init(null, arrayOf(trust), null) }.socketFactory, trust)
        // The certificate names the bridge's id, not its address: the pin above is what proves it is our bridge.
        .hostnameVerifier { host, _ -> host == ip || host == pairingIp }
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()

    /** No read timeout: the event stream stays open while the app is open. */
    val streamHttp: OkHttpClient = http.newBuilder().readTimeout(0, TimeUnit.SECONDS).build()

    @Volatile private var pairingIp: String? = null

    fun request(path: String): Request.Builder =
        Request.Builder().url("https://$ip$path").header("hue-application-key", appKey.orEmpty())

    suspend fun get(path: String): JSONObject = withContext(Dispatchers.IO) {
        http.newCall(request(path).build()).execute().use { r ->
            if (!r.isSuccessful) throw HueException(r.code)
            JSONObject(r.body.string())
        }
    }

    suspend fun put(path: String, body: JSONObject) = withContext(Dispatchers.IO) {
        http.newCall(request(path).put(body.toString().toRequestBody(JSON)).build()).execute().use { r ->
            if (!r.isSuccessful) throw HueException(r.code)
        }
    }

    /**
     * The older API (v1), for what v2 does not offer (timers). It answers 200 also when it refuses, with an "error" inside.
     */
    suspend fun v1(method: String, path: String, body: JSONObject? = null): String = withContext(Dispatchers.IO) {
        val request = Request.Builder().url("https://$ip/api/${appKey.orEmpty()}$path").method(method, body?.toString()?.toRequestBody(JSON)).build()
        http.newCall(request).execute().use { r ->
            val answer = r.body.string()
            if (!r.isSuccessful || answer.startsWith("[{\"error\"")) throw HueException(r.code)
            answer
        }
    }

    /** The address a schedule's command needs, key included. */
    fun v1Address(path: String) = "/api/${appKey.orEmpty()}$path"

    // --- Finding the bridge ---

    /** Bridges announced on this network (mDNS), then Philips' discovery service if none answers. */
    suspend fun discover(): List<FoundBridge> {
        val local = withTimeoutOrNull(5_000) { discoverLocal() }.orEmpty()
        if (local.isNotEmpty()) return local
        return runCatching {
            withContext(Dispatchers.IO) {
                OkHttpClient().newCall(Request.Builder().url("https://discovery.meethue.com/").build()).execute().use { r ->
                    val list = JSONArray(r.body.string())
                    (0 until list.length()).map { list.getJSONObject(it) }
                        .map { FoundBridge(it.getString("internalipaddress"), it.optString("id").takeIf { id -> id.isNotEmpty() }) }
                }
            }
        }.getOrDefault(emptyList())
    }

    @Suppress("DEPRECATION")
    private suspend fun discoverLocal(): List<FoundBridge> {
        val found = mutableListOf<FoundBridge>()
        val services = mutableListOf<NsdServiceInfo>()
        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(serviceType: String) {}
            override fun onDiscoveryStopped(serviceType: String) {}
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {}
            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {}
            override fun onServiceFound(info: NsdServiceInfo) { synchronized(services) { services += info } }
            override fun onServiceLost(info: NsdServiceInfo) {}
        }
        nsd.discoverServices("_hue._tcp", NsdManager.PROTOCOL_DNS_SD, listener)
        try {
            delay(2_500)
        } finally {
            runCatching { nsd.stopServiceDiscovery(listener) }
        }
        for (info in synchronized(services) { services.toList() }) {
            val resolved = withTimeoutOrNull(2_000) {
                suspendCancellableCoroutine<NsdServiceInfo?> { cont ->
                    nsd.resolveService(info, object : NsdManager.ResolveListener {
                        override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) { if (cont.isActive) cont.resume(null) }
                        override fun onServiceResolved(serviceInfo: NsdServiceInfo) { if (cont.isActive) cont.resume(serviceInfo) }
                    })
                }
            } ?: continue
            val host = resolved.host?.hostAddress ?: continue
            found += FoundBridge(host, resolved.attributes["bridgeid"]?.decodeToString())
        }
        return found.distinctBy { it.ip }
    }

    // --- Pairing ---

    /**
     * Asks [bridgeIp] for a key every two seconds for [seconds]: it gives one only after its round button is pressed.
     * Returns true once paired.
     */
    suspend fun pair(bridgeIp: String, deviceName: String, seconds: Int = 40): Boolean = withContext(Dispatchers.IO) {
        pairingIp = bridgeIp
        pendingPin = null
        val body = JSONObject().put("devicetype", "cehome#${deviceName.take(19)}").put("generateclientkey", true)
        repeat(seconds / 2) {
            val answer = runCatching {
                http.newCall(Request.Builder().url("https://$bridgeIp/api").post(body.toString().toRequestBody(JSON)).build())
                    .execute().use { JSONArray(it.body.string()).getJSONObject(0) }
            }.getOrNull()
            val key = answer?.optJSONObject("success")?.optString("username")
            if (!key.isNullOrEmpty()) {
                prefs.edit().putString(KEY_IP, bridgeIp).putString(KEY_APP_KEY, key).putString(KEY_PIN, pendingPin).apply()
                pairingIp = null
                return@withContext true
            }
            delay(2_000)
        }
        pairingIp = null
        false
    }

    /** The bridge moved to another address (the router gave it a new one): keep the key and the certificate. */
    fun moveTo(newIp: String) = prefs.edit().putString(KEY_IP, newIp).apply()

    private fun sha256(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    companion object {
        private const val KEY_IP = "ip"
        private const val KEY_APP_KEY = "app_key"
        private const val KEY_PIN = "cert_sha256"
        private val JSON = "application/json".toMediaType()
    }
}

class HueException(val code: Int) : Exception("Hue Bridge answered $code")
