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
/** A way to the bridge's API: straight to it at home ([HueBridge]) or through the Philips Hue cloud ([HueCloud]). */
interface HueLink {
    suspend fun get(path: String): JSONObject
    suspend fun put(path: String, body: JSONObject)
}

data class FoundBridge(val ip: String, val id: String?)

/**
 * The Hue Bridge on the home network (CLIP API v2). Its HTTPS certificate is signed by Philips' own authority, which
 * Android does not know: the first certificate seen while pairing is remembered and every later connection must show
 * the same one (trust on first use).
 */
class HueBridge(context: Context) : HueLink {
    private val prefs = context.getSharedPreferences("hue_bridge", Context.MODE_PRIVATE)
    private val nsd = context.getSystemService(NsdManager::class.java)

    val ip: String? get() = prefs.getString(KEY_IP, null)
    private val appKey: String? get() = prefs.getString(KEY_APP_KEY, null)
    val paired: Boolean get() = ip != null && appKey != null

    /** Another only in the tests. */
    internal var port = 443

    fun forget() = prefs.edit().clear().apply()

    // --- HTTPS with the remembered certificate ---

    /**
     * The certificate of the last connection made without knowing ours. Taken here because OkHttp's own answer (handshake.peerCertificates)
     * comes empty for a certificate that no known authority signed: from 3.3.3 to 3.5.0 no bridge could be paired because of that.
     */
    @Volatile private var shown: X509Certificate? = null

    private val trust = object : X509TrustManager {
        override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = throw CertificateException()
        override fun checkServerTrusted(chain: Array<out X509Certificate>, authType: String?) {
            val pinned = prefs.getString(KEY_PIN, null)
            if (pinned == null) { shown = chain.first(); return } // until an answer with our key fixes it (see [get])
            if (pinned != sha256(chain.first().encoded)) throw CertificateException("The Hue Bridge certificate changed")
        }
        override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
    }

    /** Pairing with a bridge again (up to 3.3.2) forgot its certificate, and from then on any other would do. */
    val pinned: Boolean get() = prefs.contains(KEY_PIN)

    val http: OkHttpClient = OkHttpClient.Builder()
        .sslSocketFactory(SSLContext.getInstance("TLS").apply { init(null, arrayOf(trust), null) }.socketFactory, trust)
        // The certificate names the bridge's id, not its address: the pin above is what proves it is our bridge.
        .hostnameVerifier { host, _ -> host == ip }
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()

    /** No read timeout: the event stream stays open while the app is open. */
    val streamHttp: OkHttpClient = http.newBuilder().readTimeout(0, TimeUnit.SECONDS).build()

    fun request(path: String): Request.Builder =
        Request.Builder().url("https://$ip:$port$path").header("hue-application-key", appKey.orEmpty())

    override suspend fun get(path: String): JSONObject = withContext(Dispatchers.IO) {
        http.newCall(request(path).build()).execute().use { r ->
            if (!r.isSuccessful) throw HueException(r.code)
            if (!pinned && paired) shown?.let { prefs.edit().putString(KEY_PIN, sha256(it.encoded)).apply() }
            JSONObject(r.body.string())
        }
    }

    /** The bridge takes some ten orders a second and refuses the rest (429, 503): those are asked again a little later. */
    override suspend fun put(path: String, body: JSONObject): Unit = withContext(Dispatchers.IO) {
        for (attempt in 0..BUSY_RETRIES) {
            val code = http.newCall(request(path).put(body.toString().toRequestBody(JSON)).build()).execute().use { if (it.isSuccessful) 0 else it.code }
            if (code == 0) break
            if (attempt == BUSY_RETRIES || (code != 429 && code != 503)) throw HueException(code)
            delay(300L * (attempt + 1))
        }
    }

    /**
     * The older API (v1), for what v2 does not offer (timers). It answers 200 also when it refuses, with an "error" inside.
     */
    suspend fun v1(method: String, path: String, body: JSONObject? = null): String = withContext(Dispatchers.IO) {
        val request = Request.Builder().url("https://$ip:$port/api/${appKey.orEmpty()}$path").method(method, body?.toString()?.toRequestBody(JSON)).build()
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
        // A connection of its own: here any certificate is good, and the one of the bridge whose button is pressed is the one
        // remembered (also when it is the bridge we already had).
        var button: X509Certificate? = null
        val anyone = object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = throw CertificateException()
            override fun checkServerTrusted(chain: Array<out X509Certificate>, authType: String?) { button = chain.first() }
            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        }
        val pairing = OkHttpClient.Builder()
            .sslSocketFactory(SSLContext.getInstance("TLS").apply { init(null, arrayOf(anyone), null) }.socketFactory, anyone)
            .hostnameVerifier { host, _ -> host == bridgeIp }
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .build()
        val body = JSONObject().put("devicetype", "cehome#${deviceName.take(19)}").put("generateclientkey", true)
        repeat(seconds / 2) {
            val answer = runCatching {
                pairing.newCall(Request.Builder().url("https://$bridgeIp:$port/api").post(body.toString().toRequestBody(JSON)).build())
                    .execute().use { r -> JSONArray(r.body.string()).getJSONObject(0) }
            }.getOrNull()
            val key = answer?.optJSONObject("success")?.optString("username")
            val certificate = button
            if (!key.isNullOrEmpty() && certificate != null) {
                prefs.edit().putString(KEY_IP, bridgeIp).putString(KEY_APP_KEY, key).putString(KEY_PIN, sha256(certificate.encoded)).apply()
                return@withContext true
            }
            delay(2_000)
        }
        false
    }

    /** The bridge moved to another address (the router gave it a new one): keep the key and the certificate. */
    fun moveTo(newIp: String) = prefs.edit().putString(KEY_IP, newIp).apply()

    private fun sha256(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    companion object {
        private const val BUSY_RETRIES = 3
        private const val KEY_IP = "ip"
        private const val KEY_APP_KEY = "app_key"
        private const val KEY_PIN = "cert_sha256"
        private val JSON = "application/json".toMediaType()
    }
}

class HueException(val code: Int) : Exception("Hue Bridge answered $code")
