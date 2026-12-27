package studio.rollport

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import java.io.IOException
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.util.UUID

internal object WifiCamera {
    @Suppress("DEPRECATION")
    suspend fun open(
        context: Context, ip: String, mode: WifiMode, ask: suspend (PairRequest) -> String,
        automatic: CameraHotspot? = null,
        log: (String) -> Unit
    ): Camera {
        val cm = context.getSystemService(ConnectivityManager::class.java)
        val wifi = cm.allNetworks.filter { network ->
            val caps = cm.getNetworkCapabilities(network)
            caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true &&
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
        }
        val prefs = context.getSharedPreferences("camera", Context.MODE_PRIVATE)
        val uid = prefs.getString("guid", null)?.let { UUID.fromString(it) }
            ?: UUID.randomUUID().also { prefs.edit().putString("guid", it.toString()).apply() }
        val manual = ip.takeIf { it.isNotBlank() }?.let { InetAddress.getByAddress(parseAddress(it)) as Inet4Address }
        fun openAt(address: InetAddress, network: Network?): PtpIp {
            log("PTP/IP  ${address.hostAddress}:${PtpIp.PORT}")
            return PtpIp.open(uid, mode == WifiMode.STA, log) {
                val s = Socket()
                try {
                    network?.bindSocket(s)
                    s.tcpNoDelay = true
                    s.keepAlive = true
                    s.receiveBufferSize = 1024 * 1024
                    s.soTimeout = 12_000
                    s.connect(InetSocketAddress(address, PtpIp.PORT), if (automatic == null) 3200 else 1300)
                    s
                } catch (e: Exception) {
                    s.close()
                    throw e
                }
            }
        }

        if (mode == WifiMode.STA) {
            val saved = prefs.getString("staAddress", null)?.let { known ->
                runCatching { InetAddress.getByAddress(parseAddress(known)) as Inet4Address }.getOrNull()
            }
            // The camera may be on the phone's hotspot or on the same home Wi-Fi. An
            // Internet default route alone must never qualify a remembered local address.
            val prior = if (manual != null) null else saved?.let { address ->
                val lan = wifi.firstOrNull { net ->
                    cm.getLinkProperties(net)?.linkAddresses.orEmpty().any { link ->
                        (link.address as? Inet4Address)?.onLink(address, link.prefixLength) == true
                    }
                }
                when {
                    lan != null -> StaTarget(address, lan)
                    hotspotLinks(cm).any { it.includes(address) } -> StaTarget(address, null)
                    else -> null
                }
            }
            var target = if (manual != null) StaTarget(manual, null)
            else if (prior != null) prior else {
                log("正在查找局域网中的尼康相机")
                findStaCamera(context)
            }
            // Android may not expose a tethering interface as a Wi-Fi client Network.
            // Use its local route without binding the process or disturbing the phone's Internet.
            fun network() = target.network ?: wifi.firstOrNull { net ->
                cm.getLinkProperties(net)?.routes.orEmpty().any { !it.isDefaultRoute && it.matches(target.address) }
            }
            fun connect(): PtpIp = try {
                openAt(target.address, network())
            } catch (e: IOException) {
                val hint = when (e) {
                    is java.net.ConnectException -> "机身未接受连接。请在「连接到计算机」中按 OK 继续"
                    is java.net.NoRouteToHostException -> "相机地址不可达，请核对热点和机身上的 IP"
                    is SocketTimeoutException -> "等待机身超时，请确认相机未休眠，且 IP 未变化"
                    is java.net.SocketException, is java.io.EOFException -> "连接被中断，请在机身重新开启 Wi-Fi 连接"
                    else -> throw e
                }
                throw IOException(hint, e)
            }
            val camera = try {
                val opened = connect()
                val known = prefs.getString("staCamera", null)
                if (prior != null && !opened.requiresPairing && known != null && opened.identity != known) {
                    opened.close()
                    throw IOException("原地址上的相机已更换")
                }
                opened
            } catch (e: IOException) {
                if (manual != null || prior == null || e is CameraResponse) throw e
                currentCoroutineContext().ensureActive()
                log("上次的相机地址失效，正在重新查找")
                target = findStaCamera(context)
                connect()
            }
            fun connected(camera: PtpIp): PtpIp {
                prefs.edit().putString("staAddress", target.address.hostAddress)
                    .putString("staCamera", camera.identity).apply()
                return camera
            }
            if (!camera.requiresPairing) return connected(camera)
            camera.use { it.registerHost(ask) }
            log("已提交配对，请在相机上按 OK")
            repeat(12) { attempt ->
                delay(if (attempt == 0) 1500L else 2400L)
                val next = try { connect() } catch (_: IOException) { return@repeat }
                if (!next.requiresPairing) return connected(next)
                next.close()
            }
            throw IOException("请在机身确认配对完成，再点重试连接")
        }

        val network = automatic?.network ?: wifi.firstOrNull()
            ?: throw IOException("请先在系统 Wi-Fi 中加入相机热点，并保持连接")
        val addresses = linkedSetOf<InetAddress>()
        if (automatic != null) addresses.add(automatic.gateway)
        else if (manual != null) addresses.add(manual) else {
            val routes = cm.getLinkProperties(network)?.routes.orEmpty()
            routes.filter { it.isDefaultRoute }.mapNotNull { it.gateway as? Inet4Address }
                .filter { it.isSiteLocalAddress && !it.isAnyLocalAddress }.forEach { addresses.add(it) }
            addresses.add(InetAddress.getByAddress(parseAddress("192.168.1.1")))
        }
        var reason: IOException? = null
        for (address in addresses) {
            currentCoroutineContext().ensureActive()
            try {
                val camera = openAt(address, network)
                if (camera.requiresPairing || (automatic != null &&
                    !matchesKnownCamera(camera.model, camera.identity, prefs.getString("apCamera", null)))) {
                    camera.close()
                    throw IOException("请手动确认相机连接方式")
                }
                if (cm.getLinkProperties(network)?.routes.orEmpty().any { it.isDefaultRoute && it.gateway == address }) {
                    prefs.edit().putString("apGateway", address.hostAddress)
                        .putString("apCamera", camera.identity).apply()
                }
                return camera
            } catch (e: IOException) {
                if (e is CameraResponse) throw e
                reason = e
                log("连接失败 · ${e.message ?: e.javaClass.simpleName}")
            }
        }
        val hint = if (reason is SocketTimeoutException) "相机连接超时" else "未连接到相机"
        throw IOException("$hint，请连接相机热点并退出 SnapBridge", reason)
    }
}
