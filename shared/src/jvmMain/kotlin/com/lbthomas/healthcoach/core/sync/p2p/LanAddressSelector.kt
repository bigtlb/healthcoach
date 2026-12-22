package com.lbthomas.healthcoach.core.sync.p2p

import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface

/**
 * A snapshot of one network interface, holding only what [LanAddressSelector] needs.
 * Kept separate from [NetworkInterface] so the selection rules can be unit-tested.
 */
internal data class InterfaceCandidate(
    val name: String,
    val isUp: Boolean,
    val isLoopback: Boolean,
    val isPointToPoint: Boolean,
    val isVirtual: Boolean,
    val supportsMulticast: Boolean,
    val addresses: List<InetAddress>,
)

/**
 * Picks the local IPv4 address that mDNS (JmDNS) should bind to.
 *
 * mDNS needs multicast on the physical LAN. VPN and tunnel interfaces (Zscaler, Tailscale,
 * corporate VPNs, which appear as point-to-point `utun` devices on macOS) are often listed
 * before Wi-Fi or Ethernet but cannot carry LAN multicast, so binding to them makes every
 * send fail with `NoRouteToHostException`.
 */
internal object LanAddressSelector {

    /**
     * Returns the best address, in order of preference:
     * 1. A private (site-local) IPv4 address on a multicast-capable, non-tunnel interface.
     * 2. Any other non-link-local IPv4 address on such an interface.
     * 3. Any IPv4 address on any interface that is up and not loopback (the previous behavior).
     */
    fun select(candidates: List<InterfaceCandidate>): InetAddress? {
        val active = candidates.filter { it.isUp && !it.isLoopback }
        val lan = active.filter { !it.isPointToPoint && !it.isVirtual && it.supportsMulticast }

        val lanIpv4 = lan.ipv4Addresses()
        return lanIpv4.firstOrNull { it.isSiteLocalAddress }
            ?: lanIpv4.firstOrNull { !it.isLinkLocalAddress }
            ?: active.ipv4Addresses().firstOrNull()
    }

    /** Selects from this machine's interfaces. Returns null if none qualify or they cannot be read. */
    fun findLocalLanAddress(): InetAddress? = try {
        val interfaces = NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
        select(interfaces.mapNotNull { it.toCandidate() })
    } catch (_: Exception) {
        null
    }

    private fun List<InterfaceCandidate>.ipv4Addresses(): List<InetAddress> =
        flatMap { it.addresses }.filter { it is Inet4Address && !it.isLoopbackAddress }

    private fun NetworkInterface.toCandidate(): InterfaceCandidate? = try {
        InterfaceCandidate(
            name = name,
            isUp = isUp,
            isLoopback = isLoopback,
            isPointToPoint = isPointToPoint,
            isVirtual = isVirtual,
            supportsMulticast = supportsMulticast(),
            addresses = inetAddresses.toList(),
        )
    } catch (_: Exception) {
        // An interface can disappear or refuse queries while being enumerated; skip it.
        null
    }
}
