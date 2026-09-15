package com.moonvpn.freedom.provisioning

import org.junit.Assert.assertEquals
import org.junit.Test

class RelayHttpsEndpointTest {
    @Test
    fun `3x-ui panel keeps its generated port and path`() {
        val endpoint = RelayHttpsEndpointResolver.fromPanelUrl(
            "https://panel.example.com:46929/moon/"
        )

        assertEquals(46929, endpoint.port)
        assertEquals("/moon/", endpoint.path)
        assertEquals(
            "https://panel.example.com:46929/moon/",
            endpoint.publicUrl("panel.example.com")
        )
    }

    @Test
    fun `PasarGuard keeps standard HTTPS forwarding`() {
        val endpoint = RelayHttpsEndpointResolver.fromPanelUrl(
            "https://panel.example.com/pasarguard/"
        )

        assertEquals(443, endpoint.port)
        assertEquals("/pasarguard/", endpoint.path)
        assertEquals(
            "https://panel.example.com/pasarguard/",
            endpoint.publicUrl("panel.example.com")
        )
    }

    @Test
    fun `unsafe or non HTTPS panel URL falls back safely`() {
        val endpoint = RelayHttpsEndpointResolver.fromPanelUrl(
            "http://panel.example.com:8080/unsafe;path"
        )

        assertEquals(443, endpoint.port)
        assertEquals("/", endpoint.path)
    }
}
