package studio.rollport

import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Handler
import android.os.Looper
import java.net.Inet4Address

/** An AP auto-open must never cause a local network search or send a pairing request. */
internal fun isCameraGateway(gateway: String?, lastAp: String?, online: Boolean, captive: Boolean) =
    !online && !captive && gateway != null &&
        (gateway == "192.168.1.1" || gateway == lastAp)

internal fun matchesKnownCamera(model: String, identity: String, previous: String?): Boolean {
    if (!previous.isNullOrBlank()) return identity == previous
    return Regex("""(?i)^(?:nikon\s+)?z[ _-]?30$""").matches(model.trim())
}

internal data class CameraHotspot(val network: Network, val gateway: Inet4Address)

/** Observe local-only Wi-Fi even while cellular data is the default. No location/SSID access. */
internal class HotspotObserver(context: Context, private val onChange: (CameraHotspot?) -> Unit) {
    private val cm = context.getSystemService(ConnectivityManager::class.java)
    private val prefs = context.getSharedPreferences("camera", Context.MODE_PRIVATE)
    private val request = NetworkRequest.Builder()
        .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
        .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
        .build()
    private var callback: ConnectivityManager.NetworkCallback? = null

    fun start() {
        if (callback != null) return
        val observer = object : ConnectivityManager.NetworkCallback() {
            private val routes = mutableMapOf<Network, Inet4Address>()
            private val offline = mutableSetOf<Network>()
            private var selected: CameraHotspot? = null

            private fun publish() {
                if (callback !== this) return
                val last = prefs.getString("apGateway", null)
                val new = routes.entries.firstOrNull { (net, gateway) ->
                    net in offline && isCameraGateway(gateway.hostAddress, last, false, false)
                }?.let { CameraHotspot(it.key, it.value) }
                if (selected != new) {
                    selected = new
                    onChange(new)
                }
            }

            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                if (caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) ||
                    caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_CAPTIVE_PORTAL)) {
                    offline.remove(network)
                } else offline.add(network)
                publish()
            }

            override fun onLinkPropertiesChanged(network: Network, links: LinkProperties) {
                val gateway = links.routes.firstOrNull { it.isDefaultRoute && it.gateway is Inet4Address }
                    ?.gateway as? Inet4Address
                if (gateway == null) routes.remove(network) else routes[network] = gateway
                publish()
            }

            override fun onLost(network: Network) {
                routes.remove(network)
                offline.remove(network)
                publish()
            }
        }
        callback = observer
        try {
            cm.registerNetworkCallback(request, observer, Handler(Looper.getMainLooper()))
        } catch (_: RuntimeException) {
            callback = null // The normal Wi-Fi button still works without a callback.
        }
    }

    fun stop() {
        val observer = callback ?: return
        callback = null
        runCatching { cm.unregisterNetworkCallback(observer) }
    }
}
