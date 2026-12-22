package com.lbthomas.healthcoach.core.sync.p2p

import java.net.InetAddress
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class LanAddressSelectorTest {

    private fun ip(address: String): InetAddress = InetAddress.getByName(address)

    private fun iface(
        name: String,
        vararg addresses: String,
        isUp: Boolean = true,
        isLoopback: Boolean = false,
        isPointToPoint: Boolean = false,
        isVirtual: Boolean = false,
        supportsMulticast: Boolean = true,
    ) = InterfaceCandidate(
        name = name,
        isUp = isUp,
        isLoopback = isLoopback,
        isPointToPoint = isPointToPoint,
        isVirtual = isVirtual,
        supportsMulticast = supportsMulticast,
        addresses = addresses.map(::ip),
    )

    private val loopback = iface("lo0", "127.0.0.1", isLoopback = true)

    @Test
    fun prefersWifiOverVpnTunnelListedFirst() {
        // The macOS + Zscaler case: the utun tunnel is enumerated before Wi-Fi.
        val tunnel = iface("utun5", "100.64.0.1", isPointToPoint = true)
        val wifi = iface("en0", "192.168.4.38")

        assertEquals(ip("192.168.4.38"), LanAddressSelector.select(listOf(loopback, tunnel, wifi)))
    }

    @Test
    fun skipsVirtualAndNonMulticastInterfaces() {
        val virtual = iface("en0:1", "10.0.0.5", isVirtual = true)
        val noMulticast = iface("bridge0", "10.0.0.6", supportsMulticast = false)
        val ethernet = iface("en1", "10.0.0.7")

        assertEquals(ip("10.0.0.7"), LanAddressSelector.select(listOf(virtual, noMulticast, ethernet)))
    }

    @Test
    fun prefersPrivateAddressOverPublicAndLinkLocal() {
        val linkLocal = iface("en2", "169.254.10.20")
        val public = iface("en3", "203.0.113.9")
        val private = iface("en4", "172.16.5.4")

        assertEquals(ip("172.16.5.4"), LanAddressSelector.select(listOf(linkLocal, public, private)))
    }

    @Test
    fun prefersPublicOverLinkLocalWhenNoPrivateAddress() {
        val linkLocal = iface("en2", "169.254.10.20")
        val public = iface("en3", "203.0.113.9")

        assertEquals(ip("203.0.113.9"), LanAddressSelector.select(listOf(linkLocal, public)))
    }

    @Test
    fun ignoresIpv6AddressesOnLanInterface() {
        val wifi = iface("en0", "fe80::1", "192.168.1.10")

        assertEquals(ip("192.168.1.10"), LanAddressSelector.select(listOf(wifi)))
    }

    @Test
    fun fallsBackToTunnelWhenItIsTheOnlyActiveInterface() {
        val tunnel = iface("utun5", "100.64.0.1", isPointToPoint = true)

        assertEquals(ip("100.64.0.1"), LanAddressSelector.select(listOf(loopback, tunnel)))
    }

    @Test
    fun skipsInterfacesThatAreDown() {
        val down = iface("en0", "192.168.1.10", isUp = false)
        val up = iface("en1", "192.168.1.11")

        assertEquals(ip("192.168.1.11"), LanAddressSelector.select(listOf(down, up)))
    }

    @Test
    fun returnsNullWhenOnlyLoopbackIsAvailable() {
        assertNull(LanAddressSelector.select(listOf(loopback)))
    }
}
