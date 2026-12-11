package net.portswigger.mcp

import java.net.NetworkInterface
import java.net.URI

/**
 * Host-header validation used by the MCP HTTP server.
 *
 * The allowlist is derived from the configured bind host plus the machine's own interface
 * addresses. This keeps the DNS-rebinding defense (a rebinding attack sends the attacker's
 * hostname in `Host`) while allowing clients to reach the server through any local address
 * when it is bound to `0.0.0.0`.
 */
internal object HostValidation {

    private val wildcardHosts = setOf("0.0.0.0", "::")

    fun localHostnames(configuredHost: String): Set<String> {
        val hosts = mutableSetOf("localhost", "127.0.0.1", "::1")
        val configured = normalizeHostname(configuredHost)
        if (configured.isNotEmpty() && configured !in wildcardHosts) {
            hosts += configured
        }
        try {
            NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
                .flatMap { it.inetAddresses.toList() }
                .forEach { hosts += normalizeHostname(it.hostAddress) }
        } catch (_: Exception) {
            // Interface enumeration is best-effort; loopback stays allowed.
        }
        return hosts
    }

    fun isWildcard(host: String): Boolean = normalizeHostname(host) in wildcardHosts

    fun normalizeHostname(value: String): String =
        value.trim().lowercase().removePrefix("[").removeSuffix("]").substringBefore('%')

    /**
     * Splits a `Host` header into hostname and optional port. Supports bracketed IPv6
     * (`[::1]:9876`) and bare IPv6 (`::1`).
     */
    fun parseHostHeader(value: String): Pair<String, Int?>? {
        val trimmed = value.trim()
        if (trimmed.isEmpty()) return null

        if (trimmed.startsWith("[")) {
            val close = trimmed.indexOf(']')
            if (close < 0) return null
            val hostname = normalizeHostname(trimmed.substring(1, close))
            val rest = trimmed.substring(close + 1)
            val port = when {
                rest.isEmpty() -> null
                rest.startsWith(":") -> rest.substring(1).toIntOrNull() ?: return null
                else -> return null
            }
            return hostname to port
        }

        if (trimmed.count { it == ':' } == 1) {
            val hostname = normalizeHostname(trimmed.substringBefore(':'))
            val port = trimmed.substringAfter(':').toIntOrNull() ?: return null
            return hostname to port
        }

        return normalizeHostname(trimmed) to null
    }

    fun isAllowedHost(value: String, expectedPort: Int, allowedHostnames: Set<String>): Boolean {
        val (hostname, port) = parseHostHeader(value) ?: return false
        if (hostname !in allowedHostnames) return false
        return port == null || port == expectedPort
    }

    fun isAllowedUrl(value: String, allowedHostnames: Set<String>): Boolean {
        return try {
            val hostname = URI(value).toURL().host?.let(::normalizeHostname) ?: return false
            hostname in allowedHostnames
        } catch (_: Exception) {
            false
        }
    }
}
