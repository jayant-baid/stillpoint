package com.stillpoint.app.service

import android.os.SystemClock
import android.util.Log
import com.stillpoint.app.core.AdultFilter
import com.stillpoint.app.core.Dns
import com.stillpoint.app.data.Store
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.URL
import java.util.concurrent.Callable
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import javax.net.ssl.HttpsURLConnection

/**
 * Looks sites up for the phone. Cloudflare's family filter always decides whether a site is adult. The
 * address itself comes from the person's NextDNS profile if they gave one, so their ad blocking works
 * too, but nothing in that profile can let an adult site through.
 *
 * These are the only places Stillpoint connects to.
 */
class Resolver(private val onAdultSite: (host: String) -> Unit) {
    // Two pools, because lookups wait for requests and would otherwise starve them.
    private val lookups = Executors.newFixedThreadPool(LOOKUP_THREADS)
    private val requests = Executors.newFixedThreadPool(LOOKUP_THREADS * 2)
    private val verdicts = object : LinkedHashMap<String, Verdict>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: Map.Entry<String, Verdict>) = size > MAX_VERDICTS
    }

    private class Verdict(val adult: Boolean, val until: Long)

    /** Until when to skip the encrypted service, after a network that blocks it. */
    @Volatile private var plainUntil = 0L

    /** Calls [reply] from another thread, unless the query makes no sense. */
    fun lookUp(query: ByteArray, reply: (ByteArray) -> Unit) {
        val question = Dns.question(query) ?: return
        lookups.execute {
            val response = try {
                resolve(query, question)
            } catch (e: IOException) {
                Log.w(TAG, "A lookup failed: ${e.javaClass.simpleName}")
                Dns.refusal(query, question, Dns.SERVER_FAILURE)
            } catch (e: RejectedExecutionException) {
                Log.w(TAG, "Closed during a lookup", e)
                return@execute
            }
            reply(response)
        }
    }

    fun close() {
        lookups.shutdownNow()
        requests.shutdownNow()
    }

    private fun resolve(query: ByteArray, question: Dns.Question): ByteArray {
        val nextDns = Store.config.value.nextDnsId
        if (nextDns.isEmpty() && question.type == Dns.TYPE_A) {
            // One question does for both the verdict and the address.
            val response = family(query)
            if (!Dns.isFiltered(response)) return response
            onAdultSite(question.name)
            return Dns.refusal(query, question, Dns.NO_SUCH_NAME)
        }
        // Asked at the same time as the verdict, so checking doesn't slow anything down.
        val answer = requests.submit(Callable { if (nextDns.isEmpty()) family(query) else nextDns(nextDns, query) })
        if (isAdult(query, question)) {
            onAdultSite(question.name)
            return Dns.refusal(query, question, Dns.NO_SUCH_NAME)
        }
        return try {
            await(answer)
        } catch (e: IOException) {
            if (nextDns.isEmpty()) throw e
            family(query)
        }
    }

    private fun isAdult(query: ByteArray, question: Dns.Question): Boolean {
        val now = SystemClock.elapsedRealtime()
        synchronized(verdicts) { verdicts[question.name]?.takeIf { it.until > now } }?.let { return it.adult }
        val adult = Dns.isFiltered(family(Dns.addressQuery(query, question)))
        synchronized(verdicts) { verdicts[question.name] = Verdict(adult, now + VERDICT_MS) }
        return adult
    }

    private fun family(query: ByteArray): ByteArray {
        if (SystemClock.elapsedRealtime() >= plainUntil) {
            try {
                return encrypted("https://${AdultFilter.HOST}/dns-query", query)
            } catch (e: IOException) {
                Log.w(TAG, "The encrypted filter failed: ${e.javaClass.simpleName}")
                plainUntil = SystemClock.elapsedRealtime() + PLAIN_MS
            }
        }
        return plain(query)
    }

    private fun nextDns(id: String, query: ByteArray) = encrypted("https://dns.nextdns.io/$id", query)

    private fun encrypted(url: String, query: ByteArray): ByteArray {
        val connection = URL(url).openConnection() as HttpsURLConnection
        connection.connectTimeout = TIMEOUT_MS
        connection.readTimeout = TIMEOUT_MS
        connection.doOutput = true
        connection.useCaches = false
        connection.instanceFollowRedirects = false
        connection.setRequestProperty("Content-Type", "application/dns-message")
        connection.setRequestProperty("Accept", "application/dns-message")
        connection.setRequestProperty("User-Agent", "dns")
        try {
            connection.outputStream.use { it.write(query) }
            if (connection.responseCode != 200) throw IOException("HTTP ${connection.responseCode}")
            // Reading to the end lets the connection be used again, which is what makes this quick.
            val response = connection.inputStream.use { it.readBytes() }
            if (!Dns.answers(response, query)) throw IOException("Not an answer")
            return response
        } catch (e: IOException) {
            connection.disconnect()
            throw e
        }
    }

    /** Some Wi-Fi blocks encrypted lookups. This keeps the filter working there. */
    private fun plain(query: ByteArray): ByteArray = DatagramSocket().use { socket ->
        socket.soTimeout = TIMEOUT_MS
        socket.connect(InetAddress.getByAddress(byteArrayOf(1, 1, 1, 3)), 53)
        socket.send(DatagramPacket(query, query.size))
        val buffer = ByteArray(MAX_PLAIN_BYTES)
        val packet = DatagramPacket(buffer, buffer.size)
        socket.receive(packet)
        buffer.copyOf(packet.length).also { if (!Dns.answers(it, query)) throw IOException("Not an answer") }
    }

    private fun await(answer: Future<ByteArray>): ByteArray = try {
        answer.get(TIMEOUT_MS * 2L, TimeUnit.MILLISECONDS)
    } catch (e: ExecutionException) {
        throw IOException(e.cause)
    } catch (e: TimeoutException) {
        throw IOException(e)
    } catch (e: InterruptedException) {
        throw IOException(e)
    }

    private companion object {
        const val TAG = "Resolver"
        const val LOOKUP_THREADS = 12
        const val TIMEOUT_MS = 2_500
        const val PLAIN_MS = 15_000L
        const val VERDICT_MS = 10 * 60_000L
        const val MAX_VERDICTS = 2_000
        const val MAX_PLAIN_BYTES = 4_096
    }
}
