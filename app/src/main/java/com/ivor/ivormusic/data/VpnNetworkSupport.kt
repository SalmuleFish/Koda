package com.ivor.ivormusic.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Build
import android.os.SystemClock
import com.ivor.ivormusic.util.KLog
import java.io.IOException
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.UnknownHostException
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLHandshakeException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.ConnectionPool
import okhttp3.Dns
import okhttp3.EventListener
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request

/**
 * Interleave IPv4 and IPv6 addresses so a single stalled family (for example an
 * IPv6-only or IPv4-blackholed mobile VPN tunnel) fails over to the other
 * family after one connect timeout instead of exhausting every record of the
 * broken family first.
 */
internal fun orderAddressesForVpn(
    addresses: List<InetAddress>,
    preferIpv6: Boolean,
): List<InetAddress> {
    if (addresses.size <= 1) return addresses
    val ipv4 = addresses.filterIsInstance<Inet4Address>()
    val ipv6 = addresses.filterIsInstance<Inet6Address>()
    val other = addresses.filter { it !is Inet4Address && it !is Inet6Address }

    val primary = if (preferIpv6) ipv6 else ipv4
    val secondary = if (preferIpv6) ipv4 else ipv6
    if (primary.isEmpty() || secondary.isEmpty()) {
        return primary + secondary + other
    }

    val ordered = ArrayList<InetAddress>(addresses.size)
    val maxPairs = maxOf(primary.size, secondary.size)
    for (i in 0 until maxPairs) {
        if (i < primary.size) ordered.add(primary[i])
        if (i < secondary.size) ordered.add(secondary[i])
    }
    ordered.addAll(other)
    return ordered
}

/**
 * Process-wide VPN / Cloudflare WARP compatibility layer.
 *
 * Centralizes:
 * - Adaptive IPv4/IPv6 DNS resolution with active-network fallback on stale JVM DNS caches
 * - Automatic protocol/family tracking from real socket connect outcomes
 * - A shared pool registry so every OkHttp client (YouTube, Coil, downloads, lyrics, etc.)
 *   drops stale sockets immediately when switching into or out of a VPN
 * - A single process-scoped [ConnectivityManager.NetworkCallback] (avoiding Activity leaks)
 * - An on-device connection diagnostic for troubleshooting VPN/WARP failures
 */
object VpnNetworkSupport {

    private const val TAG = "VpnNetworkSupport"
    private const val DIAGNOSTIC_URL = "https://youtubei.googleapis.com/generate_204"
    private const val DIAGNOSTIC_HOST = "youtubei.googleapis.com"
    private const val NETWORK_RESET_DEBOUNCE_MS = 800L

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var preferIpv6: Boolean = false

    @Volatile
    private var started: Boolean = false

    @Volatile
    private var lastNetworkHandle: Long? = null

    @Volatile
    private var lastIsVpn: Boolean? = null

    @Volatile
    private var lastResetAtMs: Long = 0L

    private val sharedAuxiliaryPool = ConnectionPool(8, 2, TimeUnit.MINUTES)
    private val pools = CopyOnWriteArrayList<ConnectionPool>().apply {
        add(sharedAuxiliaryPool)
    }
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun start(context: Context) {
        val app = context.applicationContext
        appContext = app
        if (started) return
        synchronized(this) {
            if (started) return
            started = true
            registerNetworkCallback(app)
        }
    }

    private fun registerNetworkCallback(app: Context) {
        val cm = app.getSystemService(ConnectivityManager::class.java) ?: return
        cm.activeNetwork?.let { active ->
            lastNetworkHandle = active.networkHandle
            lastIsVpn = cm.getNetworkCapabilities(active)
                ?.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
        }
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                val handle = network.networkHandle
                val prev = lastNetworkHandle
                lastNetworkHandle = handle
                if (prev != null && prev != handle) {
                    handleNetworkTransition(app)
                }
            }

            override fun onCapabilitiesChanged(
                network: Network,
                capabilities: NetworkCapabilities,
            ) {
                val handle = network.networkHandle
                val isVpn = capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
                val prevHandle = lastNetworkHandle
                val prevVpn = lastIsVpn
                lastNetworkHandle = handle
                lastIsVpn = isVpn
                val changed = (prevHandle != null && prevHandle != handle) ||
                    (prevVpn != null && prevVpn != isVpn)
                if (changed) {
                    handleNetworkTransition(app)
                }
            }

            override fun onLost(network: Network) {
                if (network.networkHandle == lastNetworkHandle) {
                    lastIsVpn = null
                    handleNetworkTransition(app)
                }
            }
        }
        runCatching { cm.registerDefaultNetworkCallback(callback) }
            .onFailure { KLog.w(TAG, "Unable to register default network callback: ${it.message}") }
    }

    private fun handleNetworkTransition(app: Context) {
        val now = SystemClock.elapsedRealtime()
        if (now - lastResetAtMs < NETWORK_RESET_DEBOUNCE_MS) return
        lastResetAtMs = now
        resetAdaptiveFamily()
        val cfg = EnhancedPrivacyPreferences.read(app)
        if (cfg.resetIdentityOnNetworkChange) {
            EnhancedPrivacyPreferences.resetNetworkAndIdentity(app)
        } else if (cfg.vpnCompatibility || cfg.forceHttp11) {
            evictAllPoolsAsync()
        }
    }

    fun registerPool(pool: ConnectionPool) {
        if (!pools.contains(pool)) {
            pools.addIfAbsent(pool)
        }
    }

    fun resetAdaptiveFamily() {
        preferIpv6 = false
    }

    /** Evict idle sockets across all registered OkHttp pools. Must not run on main thread. */
    fun evictAllPools() {
        for (pool in pools) {
            runCatching { pool.evictAll() }
        }
    }

    fun evictAllPoolsAsync() {
        ioScope.launch {
            evictAllPools()
        }
    }

    val adaptiveDns: Dns = object : Dns {
        override fun lookup(hostname: String): List<InetAddress> {
            val vpnCompat = EnhancedPrivacyPreferences.isVpnCompatibilityCached()
            val systemResult = try {
                Dns.SYSTEM.lookup(hostname)
            } catch (e: UnknownHostException) {
                if (!vpnCompat) throw e
                val activeResolved = resolveOnActiveNetwork(hostname)
                if (activeResolved.isNotEmpty()) activeResolved else throw e
            }
            if (!vpnCompat) return systemResult
            val resolved = if (systemResult.isNotEmpty()) {
                systemResult
            } else {
                resolveOnActiveNetwork(hostname).ifEmpty {
                    throw UnknownHostException("No addresses resolved for $hostname")
                }
            }
            return orderAddressesForVpn(resolved, preferIpv6)
        }
    }

    private fun resolveOnActiveNetwork(hostname: String): List<InetAddress> {
        val cm = appContext?.getSystemService(ConnectivityManager::class.java) ?: return emptyList()
        val network = cm.activeNetwork ?: return emptyList()
        return runCatching { network.getAllByName(hostname)?.toList().orEmpty() }
            .getOrDefault(emptyList())
    }

    val eventListenerFactory: EventListener.Factory = EventListener.Factory {
        object : EventListener() {
            override fun connectEnd(
                call: Call,
                inetSocketAddress: InetSocketAddress,
                proxy: Proxy,
                protocol: Protocol?,
            ) {
                preferIpv6 = inetSocketAddress.address is Inet6Address
            }

            override fun connectFailed(
                call: Call,
                inetSocketAddress: InetSocketAddress,
                proxy: Proxy,
                protocol: Protocol?,
                ioe: IOException,
            ) {
                val addr = inetSocketAddress.address
                if (addr is Inet6Address && preferIpv6) {
                    preferIpv6 = false
                } else if (addr is Inet4Address && !preferIpv6) {
                    preferIpv6 = true
                }
            }
        }
    }

    fun applyTo(
        builder: OkHttpClient.Builder,
        useSharedPool: Boolean = true,
    ): OkHttpClient.Builder {
        builder
            .dns(adaptiveDns)
            .eventListenerFactory(eventListenerFactory)
        if (useSharedPool) {
            builder.connectionPool(sharedAuxiliaryPool)
        }
        return builder
    }

    suspend fun runConnectionDiagnostic(context: Context): String = withContext(Dispatchers.IO) {
        val app = context.applicationContext
        val cfg = EnhancedPrivacyPreferences.read(app)
        val cm = app.getSystemService(ConnectivityManager::class.java)
        val active = cm?.activeNetwork
        val caps = active?.let { cm.getNetworkCapabilities(it) }
        val links = active?.let { cm.getLinkProperties(it) }
        val kind = currentNetworkKind(app)

        val report = StringBuilder()
        report.appendLine("Network: ${kind ?: "NONE"} | internet=${caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true} | validated=${caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true} | vpn=${caps?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true}")
        if (links != null) {
            val dnsList = links.dnsServers.joinToString(", ") { it.hostAddress ?: "?" }.ifBlank { "none" }
            val privateDns = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                if (links.isPrivateDnsActive) links.privateDnsServerName ?: "opportunistic" else "off"
            } else {
                "n/a (<API28)"
            }
            report.appendLine("Interface: ${links.interfaceName ?: "?"} | DNS=[$dnsList] | PrivateDNS=$privateDns")
        } else {
            report.appendLine("Interface: unavailable")
        }

        val localOnly = ThemePreferences.isLocalOnly(app)
        report.appendLine("Flags: localOnly=$localOnly | vpnCompat=${cfg.vpnCompatibility} | forceHttp11=${cfg.forceHttp11} | resetOnNet=${cfg.resetIdentityOnNetworkChange}")
        report.appendLine("State: preferFamily=${if (preferIpv6) "IPv6" else "IPv4"} | rateLimited=${YouTubeRateLimit.isHeld()} | botCheck=${YouTubeRepository.isBotCheckVerdictActive()}")

        var systemDnsOk = false
        var v4Count = 0
        var v6Count = 0
        val dnsStart = SystemClock.elapsedRealtime()
        try {
            val sysAddrs = Dns.SYSTEM.lookup(DIAGNOSTIC_HOST)
            v4Count = sysAddrs.count { it is Inet4Address }
            v6Count = sysAddrs.count { it is Inet6Address }
            systemDnsOk = sysAddrs.isNotEmpty()
            report.appendLine("DNS SYSTEM ($DIAGNOSTIC_HOST): OK v4=$v4Count v6=$v6Count (${SystemClock.elapsedRealtime() - dnsStart} ms)")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            report.appendLine("DNS SYSTEM ($DIAGNOSTIC_HOST): FAIL ${e.javaClass.simpleName}: ${e.message}")
        }

        if (active != null) {
            val netDnsStart = SystemClock.elapsedRealtime()
            try {
                val netAddrs = active.getAllByName(DIAGNOSTIC_HOST).toList()
                val nv4 = netAddrs.count { it is Inet4Address }
                val nv6 = netAddrs.count { it is Inet6Address }
                report.appendLine("DNS ActiveNet: OK v4=$nv4 v6=$nv6 (${SystemClock.elapsedRealtime() - netDnsStart} ms)")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                report.appendLine("DNS ActiveNet: FAIL ${e.javaClass.simpleName}: ${e.message}")
            }
        }

        val probeV4 = runProbe(
            label = "HTTPS IPv4 + H2",
            dns = familyOnlyDns(Inet4Address::class.java),
            protocols = listOf(Protocol.HTTP_2, Protocol.HTTP_1_1),
        )
        val probeV6 = runProbe(
            label = "HTTPS IPv6 + H2",
            dns = familyOnlyDns(Inet6Address::class.java),
            protocols = listOf(Protocol.HTTP_2, Protocol.HTTP_1_1),
        )
        val probeH11 = runProbe(
            label = "HTTPS Auto + H1.1",
            dns = adaptiveDns,
            protocols = listOf(Protocol.HTTP_1_1),
        )

        report.appendLine(probeV4.summary)
        report.appendLine(probeV6.summary)
        report.appendLine(probeH11.summary)

        report.appendLine()
        report.appendLine("Hints:")
        when {
            localOnly -> report.appendLine("- Local-only mode is ON and blocks all network requests.")
            !systemDnsOk && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && links?.isPrivateDnsActive == true ->
                report.appendLine("- Private DNS (${links.privateDnsServerName ?: "active"}) with VPN often blackholes DNS. Try Private DNS = Off.")
            probeV4.error is SSLHandshakeException || probeV6.error is SSLHandshakeException || probeH11.error is SSLHandshakeException ->
                report.appendLine("- TLS handshake failed: system-only CA trust blocks custom/Zero Trust certificates.")
            (!probeV4.ok && probeV6.ok) || (probeV4.ok && !probeV6.ok) ->
                report.appendLine("- Only one IP family reached YouTube. Keep VPN & WARP compatibility ON for adaptive fallback.")
            (!probeV4.ok && !probeV6.ok && probeH11.ok) ->
                report.appendLine("- HTTP/2 stalled while HTTP/1.1 succeeded. Enable Force HTTP/1.1.")
            !probeV4.ok && !probeV6.ok && !probeH11.ok ->
                report.appendLine("- All probes failed. Check Android Always-on VPN lockdown, WARP Private DNS conflict, or firewall rules.")
            else ->
                report.appendLine("- Network path to YouTube is reachable.")
        }

        report.toString().trimEnd()
    }

    private data class ProbeResult(
        val ok: Boolean,
        val summary: String,
        val error: Throwable? = null,
    )

    private fun <T : InetAddress> familyOnlyDns(targetClass: Class<T>): Dns = object : Dns {
        override fun lookup(hostname: String): List<InetAddress> {
            val all = runCatching { Dns.SYSTEM.lookup(hostname) }
                .getOrElse { resolveOnActiveNetwork(hostname) }
            val filtered = all.filter { targetClass.isInstance(it) }
            if (filtered.isEmpty()) {
                throw UnknownHostException("No ${targetClass.simpleName} address for $hostname")
            }
            return filtered
        }
    }

    private fun runProbe(
        label: String,
        dns: Dns,
        protocols: List<Protocol>,
    ): ProbeResult {
        val client = OkHttpClient.Builder()
            .dns(dns)
            .protocols(protocols)
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(6, TimeUnit.SECONDS)
            .callTimeout(8, TimeUnit.SECONDS)
            .build()
        val request = Request.Builder()
            .url(DIAGNOSTIC_URL)
            .get()
            .build()
        val start = SystemClock.elapsedRealtime()
        return try {
            client.newCall(request).execute().use { response ->
                val ms = SystemClock.elapsedRealtime() - start
                ProbeResult(
                    ok = response.code in 200..399,
                    summary = "$label: HTTP ${response.code} ($ms ms)",
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val ms = SystemClock.elapsedRealtime() - start
            ProbeResult(
                ok = false,
                summary = "$label: FAIL ${e.javaClass.simpleName} ($ms ms) - ${e.message}",
                error = e,
            )
        } finally {
            client.connectionPool.evictAll()
            client.dispatcher.executorService.shutdown()
        }
    }
}
