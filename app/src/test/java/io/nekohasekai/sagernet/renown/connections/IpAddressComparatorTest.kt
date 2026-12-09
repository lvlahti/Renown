package io.nekohasekai.sagernet.renown.connections

import org.junit.Assert.assertEquals
import org.junit.Test

/** Regression test for upstream Throne Desktop issue #2240 (numeric IP sorting in Connections). */
class IpAddressComparatorTest {

    @Test
    fun sortsIpv4NumericallyNotLexicographically() {
        val input = listOf("10.0.0.10", "10.0.0.2", "192.168.1.100", "192.168.1.9", "1.1.1.1")
        val sorted = input.sortedWith(IpAddressComparator)
        assertEquals(listOf("1.1.1.1", "10.0.0.2", "10.0.0.10", "192.168.1.9", "192.168.1.100"), sorted)
    }

    @Test
    fun sortsIpv4BeforeIpv6BeforeHostnames() {
        val input = listOf("example.com", "2001:db8::10", "10.0.0.1", "2001:db8::2", "a.example.org")
        val sorted = input.sortedWith(IpAddressComparator)
        assertEquals(listOf("10.0.0.1", "2001:db8::2", "2001:db8::10", "a.example.org", "example.com"), sorted)
    }
}
