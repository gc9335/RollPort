package studio.rollport

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.DatagramPacket
import java.net.MulticastSocket
import java.net.SocketTimeoutException
import android.os.SystemClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

internal data class StaTarget(val address: Inet4Address, val network: Network?)

/** Browse only the PTP service advertised by a Nikon camera. Never enumerate the subnet. */
@Suppress("DEPRECATION")
internal suspend fun findStaCamera(context: Context): StaTarget = coroutineScope {
    val manager = context.getSystemService(NsdManager::class.java)
    val found = CompletableDeferred<StaTarget>()
    val hotspots = hotspotLinks(context.getSystemService(ConnectivityManager::class.java))
    val multicast = runCatching {
        context.applicationContext.getSystemService(android.net.wifi.WifiManager::class.java)
            ?.createMulticastLock("RollPort:discover")?.apply { acquire() }
    }.getOrNull()
    val searches = hotspots.map { link ->
        launch(Dispatchers.IO) {
            try { link.discover(found) }
            catch (_: IOException) { /* NSD and manual entry remain available. */ }
            catch (_: SecurityException) { /* OS restricts multicast on this interface. */ }
        }
    }
    val listener = object : NsdManager.DiscoveryListener {
        override fun onDiscoveryStarted(type: String) = Unit
        override fun onDiscoveryStopped(type: String) = Unit
        override fun onStopDiscoveryFailed(type: String, code: Int) = Unit
        override fun onStartDiscoveryFailed(type: String, code: Int) {
            if (searches.isEmpty()) found.completeExceptionally(IOException("无法搜索局域网，请手动输入相机 IP"))
        }
        override fun onServiceLost(info: NsdServiceInfo) = Unit
        override fun onServiceFound(info: NsdServiceInfo) {
            if (!found.isActive || !PtpDns.camera(info.serviceName)) return
            runCatching {
                manager.resolveService(info, object : NsdManager.ResolveListener {
                    override fun onResolveFailed(info: NsdServiceInfo, code: Int) = Unit
                    override fun onServiceResolved(service: NsdServiceInfo) {
                        if (service.port != PtpIp.PORT) return
                        val ip = if (Build.VERSION.SDK_INT >= 34)
                            service.hostAddresses.filterIsInstance<Inet4Address>().firstOrNull()
                            else service.host as? Inet4Address
                        if (ip != null && (ip.isSiteLocalAddress || ip.isLinkLocalAddress)) {
                            found.complete(StaTarget(ip, if (Build.VERSION.SDK_INT >= 33) service.network else null))
                        }
                    }
                })
            }
        }
    }
    try {
        try {
            manager.discoverServices("_ptp._tcp", NsdManager.PROTOCOL_DNS_SD, listener)
        } catch (e: RuntimeException) {
            if (searches.isEmpty()) throw IOException("无法自动查找，请输入相机 IP", e)
        }
        withTimeoutOrNull(5500L) { found.await() }
            ?: throw IOException("未收到相机广播。请在机身按 OK 继续，或输入相机 IP")
    } finally {
        searches.forEach { it.cancel() }
        found.cancel()
        if (multicast?.isHeld == true) multicast.release()
        runCatching { manager.stopServiceDiscovery(listener) }
    }
}

private suspend fun Hotspot.discover(found: CompletableDeferred<StaTarget>) {
    val group = InetAddress.getByName("224.0.0.251")
    val id = java.util.concurrent.ThreadLocalRandom.current().nextInt(1, 65536)
    val bytes = PtpDns.query(id)
    val buffer = ByteArray(9000)
    MulticastSocket(null).use { socket ->
        socket.bind(InetSocketAddress(address, 0))
        socket.networkInterface = nic
        socket.timeToLive = 255
        socket.soTimeout = 225
        val packet = DatagramPacket(buffer, buffer.size)
        repeat(3) {
            if (!found.isActive) return
            currentCoroutineContext().ensureActive()
            socket.send(DatagramPacket(bytes, bytes.size, group, 5353))
            val end = SystemClock.elapsedRealtime() + 1550L
            while (found.isActive && SystemClock.elapsedRealtime() < end) {
                currentCoroutineContext().ensureActive()
                packet.length = buffer.size
                try { socket.receive(packet) } catch (_: SocketTimeoutException) { continue }
                val sender = packet.address as? Inet4Address ?: continue
                if (packet.port == 5353 && includes(sender) && PtpDns.advertisesNikon(buffer, packet.length, id)) {
                    found.complete(StaTarget(sender, null))
                    return
                }
            }
        }
    }
}
