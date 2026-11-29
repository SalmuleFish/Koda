package com.ivor.ivormusic.data

import java.net.InetAddress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VpnNetworkSupportTest {

    private fun ipv4(lastOctet: Int): InetAddress =
        InetAddress.getByAddress("example.com", byteArrayOf(142.toByte(), 250.toByte(), 1, lastOctet.toByte()))

    private fun ipv6(lastByte: Int): InetAddress =
        InetAddress.getByAddress(
            "example.com",
            byteArrayOf(0x26, 0x07, 0x00, 0x00, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, lastByte.toByte()),
        )

    @Test
    fun `interleaves ipv4 first when preferIpv6 is false`() {
        val v4a = ipv4(1)
        val v4b = ipv4(2)
        val v6a = ipv6(10)
        val v6b = ipv6(20)

        val ordered = orderAddressesForVpn(listOf(v6a, v6b, v4a, v4b), preferIpv6 = false)

        assertEquals(listOf(v4a, v6a, v4b, v6b), ordered)
    }

    @Test
    fun `interleaves ipv6 first when preferIpv6 is true`() {
        val v4a = ipv4(1)
        val v4b = ipv4(2)
        val v6a = ipv6(10)
        val v6b = ipv6(20)

        val ordered = orderAddressesForVpn(listOf(v4a, v4b, v6a, v6b), preferIpv6 = true)

        assertEquals(listOf(v6a, v4a, v6b, v4b), ordered)
    }

    @Test
    fun `handles uneven family counts and single-family lists`() {
        val v4a = ipv4(1)
        val v4b = ipv4(2)
        val v4c = ipv4(3)
        val v6a = ipv6(10)

        assertEquals(
            listOf(v4a, v6a, v4b, v4c),
            orderAddressesForVpn(listOf(v6a, v4a, v4b, v4c), preferIpv6 = false),
        )
        assertEquals(
            listOf(v4a, v4b, v4c),
            orderAddressesForVpn(listOf(v4a, v4b, v4c), preferIpv6 = true),
        )
        assertEquals(
            listOf(v6a),
            orderAddressesForVpn(listOf(v6a), preferIpv6 = false),
        )
        assertEquals(
            emptyList<InetAddress>(),
            orderAddressesForVpn(emptyList(), preferIpv6 = false),
        )
    }

    @Test
    fun `wifi only policy allows wifi and wifi plus vpn while blocking cellular`() {
        assertTrue(isWifiOnlyNetworkAllowed(hasWifiOrEthernet = true, hasCellular = false, hasVpn = false, isUnmetered = true))
        assertTrue(isWifiOnlyNetworkAllowed(hasWifiOrEthernet = true, hasCellular = false, hasVpn = true, isUnmetered = true))
        assertTrue(isWifiOnlyNetworkAllowed(hasWifiOrEthernet = false, hasCellular = false, hasVpn = true, isUnmetered = true))

        assertFalse(isWifiOnlyNetworkAllowed(hasWifiOrEthernet = false, hasCellular = true, hasVpn = false, isUnmetered = false))
        assertFalse(isWifiOnlyNetworkAllowed(hasWifiOrEthernet = false, hasCellular = true, hasVpn = true, isUnmetered = false))
        assertFalse(isWifiOnlyNetworkAllowed(hasWifiOrEthernet = false, hasCellular = false, hasVpn = true, isUnmetered = false))
        assertFalse(isWifiOnlyNetworkAllowed(hasWifiOrEthernet = false, hasCellular = false, hasVpn = false, isUnmetered = true))
    }
}
