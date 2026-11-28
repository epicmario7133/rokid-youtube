package it.rokidyoutube.remote

import java.net.Inet4Address
import java.net.NetworkInterface

/** The addresses at which the phone can reach the glasses. */
object Network {
    /** IPv4 addresses of the active interfaces, Wi-Fi first; no mobile or internal networks. */
    fun addresses(): List<String> = runCatching {
        NetworkInterface.getNetworkInterfaces().toList()
            .filter { it.isUp && !it.isLoopback && !it.isVirtual }
            .filterNot { it.name.startsWith("rmnet") || it.name.startsWith("dummy") || it.name.startsWith("tun") }
            .sortedBy { rank(it.name) }
            .flatMap { ni -> ni.inetAddresses.toList().filterIsInstance<Inet4Address>().map { it.hostAddress ?: "" } }
            .filter { it.isNotEmpty() && !it.startsWith("169.254.") }
            .distinct()
    }.getOrDefault(emptyList())

    private fun rank(name: String) = when {
        name.startsWith("wlan") -> 0
        name.startsWith("ap") || name.startsWith("swlan") -> 1
        name.startsWith("eth") -> 2
        else -> 3
    }
}
