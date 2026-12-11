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

    fun isAllowedHost(
        value: String,
        expectedPort: Int,
        allowedHostnames: Set<String>,
        allowIpLiterals: Boolean = false
    ): Boolean {
        val (hostname, port) = parseHostHeader(value) ?: return false
        if (port != null && port != expectedPort) return false
        if (hostname in allowedHostnames) return true
        return allowIpLiterals && isIpLiteral(hostname)
    }

    fun isAllowedUrl(
        value: String,
        allowedHostnames: Set<String>,
        allowIpLiterals: Boolean = false
    ): Boolean {
        return try {
            val hostname = URI(value).toURL().host?.let(::normalizeHostname) ?: return false
            hostname in allowedHostnames || (allowIpLiterals && isIpLiteral(hostname))
        } catch (_: Exception) {
            false
        }
    }

    /**
     * A literal address is safe to accept when the server is bound to a wildcard: a DNS
     * rebinding attack sends its own domain in `Host`, not an address. This also covers
     * Burp running in a container, where the address clients use (the host/NAT address)
     * is not one of the container's own interface addresses.
     */
    fun isIpLiteral(hostname: String): Boolean {
        if (hostname.isEmpty()) return false

        if (hostname.contains(':')) {
            // Normalized IPv6 has no brackets or zone id. Reject anything that is not
            // hexadecimal/colon/dot, so DNS names (which cannot contain ':') never match.
            return hostname.all { it.isDigit() || it in 'a'..'f' || it == ':' || it == '.' }
        }

        val parts = hostname.split('.')
        if (parts.size != 4) return false
        return parts.all { part ->
            part.isNotEmpty() &&
                    part.all(Char::isDigit) &&
                    part.toIntOrNull()?.let { it in 0..255 } == true
        }
    }
}
