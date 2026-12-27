package studio.rollport

import android.net.ConnectivityManager
import java.net.Inet4Address
import java.net.NetworkInterface

internal fun Inet4Address.onLink(other: Inet4Address, prefix: Int): Boolean {
    if (prefix !in 8..30 || this == other || !other.isSiteLocalAddress) return false
    val hostMask = -1 ushr prefix
    fun Inet4Address.bits() = address.fold(0) { acc, b -> (acc shl 8) or (b.toInt() and 255) }
    val value = other.bits()
    val host = value and hostMask
    return host != 0 && host != hostMask && ((bits() xor value) and hostMask.inv()) == 0
}

internal data class Hotspot(val nic: NetworkInterface, val address: Inet4Address, val prefix: Int) {
    fun includes(other: Inet4Address) = address.onLink(other, prefix)
}

@Suppress("DEPRECATION")
internal fun hotspotLinks(cm: ConnectivityManager): List<Hotspot> = runCatching {
    val routed = cm.allNetworks.mapNotNull { cm.getLinkProperties(it)?.interfaceName }.toSet()
    NetworkInterface.getNetworkInterfaces()?.toList().orEmpty().filter { nic ->
        nic.name !in routed && nic.name.matches(Regex("(ap|softap|swlan|wlan|wifi|bridged_ap)[_a-z0-9]*")) &&
            nic.isUp && !nic.isLoopback
    }.flatMap { nic ->
        nic.interfaceAddresses.mapNotNull { entry ->
            val ip = entry.address as? Inet4Address ?: return@mapNotNull null
            if (ip.isSiteLocalAddress) Hotspot(nic, ip, entry.networkPrefixLength.toInt()) else null
        }
    }
}.getOrDefault(emptyList())
