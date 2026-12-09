package io.nekohasekai.sagernet.renown.connections

import java.net.InetAddress

/**
 * Numeric IPv4 / IPv6 comparator fixing Throne Desktop issue #2240
 * (lexicographical string sorting puts 10.0.0.10 before 10.0.0.2).
 * IPv4 addresses sort numerically before IPv6 addresses, and valid IPs sort before non-IP hostnames.
 */
object IpAddressComparator : Comparator<String> {

    private fun parseIpBytes(raw: String): ByteArray? {
        val trimmed = raw.trim().removePrefix("[").removeSuffix("]")
        if (trimmed.isEmpty()) return null
        // Quick structural filter so InetAddress.getByName never performs a DNS lookup.
        val isV4Candidate = trimmed.all { it in '0'..'9' || it == '.' } && trimmed.count { it == '.' } == 3
        val isV6Candidate = trimmed.contains(':') && trimmed.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' || it == ':' || it == '.' }
        if (!isV4Candidate && !isV6Candidate) return null
        return runCatching { InetAddress.getByName(trimmed).address }.getOrNull()
    }

    override fun compare(a: String, b: String): Int {
        val ba = parseIpBytes(a)
        val bb = parseIpBytes(b)
        return when {
            ba != null && bb != null -> {
                if (ba.size != bb.size) {
                    ba.size.compareTo(bb.size) // IPv4 (4 bytes) before IPv6 (16 bytes)
                } else {
                    for (i in ba.indices) {
                        val cmp = (ba[i].toInt() and 0xFF).compareTo(bb[i].toInt() and 0xFF)
                        if (cmp != 0) return cmp
                    }
                    0
                }
            }
            ba != null -> -1
            bb != null -> 1
            else -> a.compareTo(b, ignoreCase = true)
        }
    }
}
