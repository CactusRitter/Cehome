package com.cehome.app.hue

import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.cert.X509Certificate
import javax.net.ssl.SSLContext
import javax.net.ssl.X509TrustManager

/**
 * Android's own TLS, which is not the computer's: pairing with a bridge whose certificate nobody signed. Only on the emulator, built with
 * the debug and test APKs, installed by hand with `adb -s emulator-5554 install` and run with `am instrument`: never on every device connected.
 */
class PairingOnAndroidTest {
    private val server = MockWebServer().apply {
        val certificate = HeldCertificate.Builder().commonName("ecb5fafffe000000").build()
        useHttps(HandshakeCertificates.Builder().heldCertificate(certificate).build().sslSocketFactory(), false)
        start()
    }

    @Test fun theCertificateIsRememberedAndTheKeyKept() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val bridge = HueBridge(context).apply { forget(); port = server.port }
        server.enqueue(MockResponse().setBody("""[{"success":{"username":"key","clientkey":"x"}}]"""))
        assertTrue(runBlocking { bridge.pair(server.hostName, "Phone", seconds = 2) })
        assertTrue(bridge.paired && bridge.pinned)
        server.enqueue(MockResponse().setBody("""{"data":[]}"""))
        runBlocking { bridge.get("/clip/v2/resource") }
        bridge.forget()
    }

    /** Why it is taken from the connection: OkHttp says nothing about a certificate it cannot trace to a known authority. */
    @Test fun okHttpDoesNotGiveTheCertificate() {
        val anyone = object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
            override fun checkServerTrusted(chain: Array<out X509Certificate>, authType: String?) = Unit
            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        }
        val http = OkHttpClient.Builder().sslSocketFactory(SSLContext.getInstance("TLS").apply { init(null, arrayOf(anyone), null) }.socketFactory, anyone).hostnameVerifier { _, _ -> true }.build()
        server.enqueue(MockResponse())
        http.newCall(Request.Builder().url(server.url("/")).build()).execute().use { assertFalse(it.handshake!!.peerCertificates.isNotEmpty()) }
    }
}
