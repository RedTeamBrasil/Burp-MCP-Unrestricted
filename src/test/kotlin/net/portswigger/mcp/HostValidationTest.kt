package net.portswigger.mcp

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class HostValidationTest {

    private val allowed = setOf("localhost", "127.0.0.1", "::1", "10.40.0.200")

    @Test
    fun `accepts loopback host with expected port`() {
        assertTrue(HostValidation.isAllowedHost("127.0.0.1:9876", 9876, allowed))
        assertTrue(HostValidation.isAllowedHost("localhost:9876", 9876, allowed))
    }

    @Test
    fun `accepts local interface address`() {
        assertTrue(HostValidation.isAllowedHost("10.40.0.200:9876", 9876, allowed))
    }

    @Test
    fun `accepts host without port`() {
        assertTrue(HostValidation.isAllowedHost("localhost", 9876, allowed))
    }

    @Test
    fun `rejects foreign host`() {
        assertFalse(HostValidation.isAllowedHost("evil.com:9876", 9876, allowed))
    }

    @Test
    fun `rejects wrong port`() {
        assertFalse(HostValidation.isAllowedHost("127.0.0.1:8080", 9876, allowed))
    }

    @Test
    fun `accepts bracketed ipv6`() {
        assertTrue(HostValidation.isAllowedHost("[::1]:9876", 9876, allowed))
    }

    @Test
    fun `parses bare ipv6 without port`() {
        assertEquals("::1" to null, HostValidation.parseHostHeader("::1"))
    }

    @Test
    fun `validates origin against allowlist`() {
        assertTrue(HostValidation.isAllowedUrl("http://10.40.0.200:9876", allowed))
        assertTrue(HostValidation.isAllowedUrl("http://[::1]:9876", allowed))
        assertFalse(HostValidation.isAllowedUrl("http://evil.com", allowed))
    }

    @Test
    fun `detects wildcard binds`() {
        assertTrue(HostValidation.isWildcard("0.0.0.0"))
        assertTrue(HostValidation.isWildcard("::"))
        assertTrue(HostValidation.isWildcard("[::]"))
        assertFalse(HostValidation.isWildcard("127.0.0.1"))
    }

    @Test
    fun `local hostnames always include loopback and configured host`() {
        val hosts = HostValidation.localHostnames("10.40.0.200")
        assertTrue("localhost" in hosts)
        assertTrue("127.0.0.1" in hosts)
        assertTrue("10.40.0.200" in hosts)
    }

    @Test
    fun `wildcard bind does not add a wildcard hostname to the allowlist`() {
        val hosts = HostValidation.localHostnames("0.0.0.0")
        assertFalse("0.0.0.0" in hosts)
        assertTrue("127.0.0.1" in hosts)
    }
}
