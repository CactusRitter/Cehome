package com.cehome.app.home

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.PowerManager
import com.ce.kit.log.AppLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.InetSocketAddress
import java.net.Socket

/**
 * Why the internet does not answer, for Settings → Diagnostics. On 29 Dec 2026 a routine ran with the phone locked just out
 * of home: Android said "mobile data" but no name could be looked up for six minutes, and the log could not tell a phone
 * without coverage from one that keeps the network from Cehome.
 */
object NetworkLook {
    private const val PAUSE = 60_000L
    @Volatile private var last = 0L

    /** Writes how the network is, at most once a minute; [job]: the one Android gave to the work that is running. */
    suspend fun explain(context: Context, host: String, job: Network?) = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        if (now - last in 0 until PAUSE) return@withContext
        last = now
        runCatching {
            val networks = context.getSystemService(ConnectivityManager::class.java)
            val power = context.getSystemService(PowerManager::class.java)
            val active = networks.activeNetwork
            AppLog.i("Network", "active ${describe(networks, active)}; of the work ${if (job == null) "none" else if (job == active) "the same" else describe(networks, job)}; " +
                "doze=${power.isDeviceIdleMode} saver=${power.isPowerSaveMode} data saver=${networks.restrictBackgroundStatus == ConnectivityManager.RESTRICT_BACKGROUND_STATUS_ENABLED}; " +
                "name: ${tried { (job ?: active)?.getAllByName(host) ?: error("no network") }}; address: ${tried { reach(job ?: active) }}")
        }
    }

    private fun describe(networks: ConnectivityManager, network: Network?): String {
        val caps = network?.let(networks::getNetworkCapabilities) ?: return "none"
        val by = listOfNotNull(
            "Wi‑Fi".takeIf { caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) }, "mobile data".takeIf { caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) },
            "VPN".takeIf { caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) },
        ).joinToString("+").ifEmpty { "other" }
        return by + (if (caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) "" else " (not checked by Android)") +
            (if (caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_SUSPENDED)) "" else " (suspended)") +
            (if (networks.getLinkProperties(network)?.isPrivateDnsActive == true) " private DNS" else "")
    }

    /** A plain connection to a well-known address, without looking up any name. Nothing is sent. */
    private fun reach(network: Network?) = (network?.socketFactory?.createSocket() ?: Socket()).use { it.connect(InetSocketAddress("1.1.1.1", 443), 4_000) }

    private fun tried(what: () -> Unit): String {
        val start = System.nanoTime()
        val error = runCatching(what).exceptionOrNull()
        return (error?.let { it.javaClass.simpleName } ?: "ok") + " in ${(System.nanoTime() - start) / 1_000_000} ms"
    }
}
