package com.cehome.app.hub

import android.content.Context
import android.net.wifi.WifiManager
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.net.URI
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class FoundHub(val ip: String, val name: String)

/** Finds the Hub on the home network with SSDP, the usual question of players and TVs ("who plays media here?"). */
class HubFinder(private val context: Context) {

    suspend fun find(): FoundHub? = withContext(Dispatchers.IO) {
        val lock = context.getSystemService(WifiManager::class.java).createMulticastLock("cehome-hub")
        runCatching { lock.acquire() }
        try {
            locations().firstNotNullOfOrNull { runCatching { describe(it) }.getOrNull() }
        } finally {
            runCatching { lock.release() }
        }
    }

    /** The description addresses of every media renderer that answers in three seconds. */
    private fun locations(): Set<URI> {
        val found = linkedSetOf<URI>()
        DatagramSocket().use { socket ->
            val ask = ("M-SEARCH * HTTP/1.1\r\nHOST: 239.255.255.250:1900\r\nMAN: \"ssdp:discover\"\r\nMX: 2\r\n" +
                "ST: urn:schemas-upnp-org:device:MediaRenderer:1\r\n\r\n").toByteArray()
            val packet = DatagramPacket(ask, ask.size, InetAddress.getByName("239.255.255.250"), 1900)
            // Twice: one datagram is easily lost over Wi‑Fi.
            repeat(2) { socket.send(packet) }
            val end = System.nanoTime() + 3_000_000_000
            val buffer = ByteArray(2048)
            while (true) {
                val left = (end - System.nanoTime()) / 1_000_000
                if (left <= 0) break
                socket.soTimeout = left.toInt().coerceAtLeast(1)
                val answer = DatagramPacket(buffer, buffer.size)
                try { socket.receive(answer) } catch (_: SocketTimeoutException) { break }
                val location = location(String(answer.data, 0, answer.length)) ?: continue
                // Only the device that answered may say where its description is.
                if (location.host == answer.address.hostAddress) found += location
            }
        }
        return found
    }

    /**
     * Reads the description and keeps it only if it is a Platin Surround Hub: no order is ever sent to another device.
     * The Hub serves it over plain HTTP, so it is read with a socket instead of opening the whole app to cleartext.
     */
    private fun describe(location: URI): FoundHub? {
        val port = if (location.port > 0) location.port else 80
        val text = Socket().use { socket ->
            socket.connect(InetSocketAddress(location.host, port), 2_000)
            socket.soTimeout = 2_000
            socket.getOutputStream().write("GET ${location.rawPath} HTTP/1.0\r\nHost: ${location.host}:$port\r\nConnection: close\r\n\r\n".toByteArray())
            val out = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(4096)
            while (out.size() < 64 * 1024) {
                val n = try { socket.getInputStream().read(buffer) } catch (_: SocketTimeoutException) { -1 }
                if (n < 0) break
                out.write(buffer, 0, n)
            }
            out.toString("UTF-8")
        }
        return hubName(text)?.let { FoundHub(location.host, it) }
    }

    companion object {
        fun location(answer: String): URI? =
            answer.lineSequence().firstOrNull { it.startsWith("LOCATION:", ignoreCase = true) }?.substringAfter(':')?.trim()
                ?.let { runCatching { URI(it) }.getOrNull() }?.takeIf { it.scheme == "http" && it.host != null }

        /** The name of the Hub if this description is a Platin Surround Hub's, null for anything else. */
        fun hubName(description: String): String? {
            fun tag(name: String) = description.substringAfter("<$name>", "").substringBefore("</$name>").trim()
            if (!tag("manufacturer").equals("Platin", ignoreCase = true) || !tag("modelName").startsWith("Surround Hub", ignoreCase = true)) return null
            return tag("friendlyName").ifEmpty { tag("modelName") }
        }
    }
}
