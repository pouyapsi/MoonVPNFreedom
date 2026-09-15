package com.moonvpn.freedom.feature.vpn

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class XrayShareMetadataTest {
    @Test fun convertedNamesAreRemovedFromEveryOutboundBeforePingAndTun() {
        val config = JSONObject("""{"outbounds":[
            {"tag":"proxy","protocol":"vless","sendThrough":"MoonGate VLESS_REALITY","settings":{"address":"127.0.0.1","port":443},"streamSettings":{"sockopt":{"dialerProxy":"relay"}}},
            {"tag":"relay","protocol":"socks","sendThrough":"MoonGate VMESS_WEBSOCKET","settings":{"address":"127.0.0.1","port":1080}}
        ]}""")
        val original = JSONObject(config.toString())
        val names = XrayShareMetadata.detachNames(config, "vless://example#MoonGate")
        assertEquals("MoonGate VLESS_REALITY", names[0])
        assertEquals("MoonGate VMESS_WEBSOCKET", names[1])
        for (i in 0..1) {
            original.getJSONArray("outbounds").getJSONObject(i).remove("sendThrough")
            assertFalse(config.getJSONArray("outbounds").getJSONObject(i).has("sendThrough"))
        }
        assertEquals(original.toString(), config.toString())
        val candidate = XrayCandidate("test", names.getValue(0), config.toString(), "proxy")
        val tun = JSONObject(XrayTunConfigFactory.create(candidate, 42))
        assertEquals(3, tun.getJSONArray("outbounds").length())
        assertEquals(config.getJSONArray("outbounds").getJSONObject(0).toString(),
            tun.getJSONArray("outbounds").getJSONObject(0).toString())
        assertEquals("42", tun.getJSONObject("env").getString("xray.tun.fd"))
    }

    @Test fun tunDnsIsInterceptedAndResolvedOutsideTheVpnRoute() {
        val candidate = XrayCandidate("id", "label",
            """{"outbounds":[{"tag":"proxy","protocol":"freedom"}]}""", "proxy")
        val tun = JSONObject(XrayTunConfigFactory.create(candidate, 42))

        assertEquals("https+local://1.1.1.1/dns-query",
            tun.getJSONObject("dns").getJSONArray("servers").getString(0))
        assertEquals("UseIPv4", tun.getJSONObject("dns").getString("queryStrategy"))
        val dnsOutbound = tun.getJSONArray("outbounds").getJSONObject(1)
        assertEquals("dns", dnsOutbound.getString("protocol"))
        assertEquals("hijack", dnsOutbound.getJSONObject("settings")
            .getJSONArray("rules").getJSONObject(0).getString("action"))
        assertEquals(dnsOutbound.getString("tag"), tun.getJSONObject("routing")
            .getJSONArray("rules").getJSONObject(0).getString("outboundTag"))
    }

    @Test fun generatedDnsTagNeverCollidesWithSubscriptionOutbounds() {
        val candidate = XrayCandidate("id", "label", """{"outbounds":[
            {"tag":"proxy","protocol":"freedom"},
            {"tag":"moongate-dns","protocol":"blackhole"}
        ]}""", "proxy")
        val tun = JSONObject(XrayTunConfigFactory.create(candidate, 42))
        val dnsOutbound = tun.getJSONArray("outbounds").getJSONObject(2)
        assertEquals("moongate-dns-1", dnsOutbound.getString("tag"))
    }

    @Test fun preVpnBenchmarkAddressesAreServedByInterceptedDns() {
        val candidate = XrayCandidate("id", "label",
            """{"outbounds":[{"tag":"proxy","protocol":"freedom"}]}""", "proxy",
            benchmarkHostIps = listOf("104.16.248.249", "104.16.249.249"))
        val hosts = JSONObject(XrayTunConfigFactory.create(candidate, 42))
            .getJSONObject("dns").getJSONObject("hosts")
            .getJSONArray("speed.cloudflare.com")

        assertEquals("104.16.248.249", hosts.getString(0))
        assertEquals("104.16.249.249", hosts.getString(1))
    }

    @Test fun ipLookingShareNamesAreStillMetadata() {
        for (name in listOf("192.0.2.1", "2001:db8::1", "origin", "srcip", "")) {
            val config = JSONObject().put("outbounds", org.json.JSONArray().put(
                JSONObject().put("protocol", "vless").put("sendThrough", name)))
            XrayShareMetadata.detachNames(config, "vless://example#$name")
            assertFalse(config.getJSONArray("outbounds").getJSONObject(0).has("sendThrough"))
        }
    }

    @Test fun nativeJsonSourceBindingsArePreserved() {
        for (binding in listOf("192.0.2.1", "2001:db8::1", "2001:db8::/64", "origin", "srcip")) {
            val raw = """{"outbounds":[{"protocol":"freedom","sendThrough":"$binding"}]}"""
            for (source in listOf(raw, "[$raw]")) {
                val config = JSONObject(raw)
                assertTrue(XrayShareMetadata.detachNames(config, source).isEmpty())
                assertEquals(binding, config.getJSONArray("outbounds").getJSONObject(0).getString("sendThrough"))
            }
        }
    }

    @Test fun repeatedNormalizationDoesNotAlterRuntimeSettings() {
        val config = JSONObject("""{"outbounds":[{"tag":"proxy","protocol":"vless","sendThrough":"Test"},{"tag":"direct","protocol":"freedom"}]}""")
        XrayShareMetadata.detachNames(config, "vless://example#Test")
        val normalized = config.toString()
        assertTrue(XrayShareMetadata.detachNames(config, "vless://example#Test").isEmpty())
        assertEquals(normalized, config.toString())
    }

    @Test fun convertedRealityDropsServerModeFieldsButKeepsClientCredentials() {
        val config = JSONObject("""{"outbounds":[{"protocol":"vless","sendThrough":"Test",
            "streamSettings":{"security":"reality","realitySettings":{
                "target":null,"dest":null,"serverNames":null,"privateKey":"",
                "shortIds":null,"show":false,"xver":0,"serverName":"example.com",
                "publicKey":"public","shortId":"01","fingerprint":"chrome"}}}]}""")

        XrayShareMetadata.detachNames(config, "vless://example#Test")

        val reality = config.getJSONArray("outbounds").getJSONObject(0)
            .getJSONObject("streamSettings").getJSONObject("realitySettings")
        for (field in listOf("target", "dest", "serverNames", "privateKey", "shortIds", "show", "xver")) {
            assertFalse(field, reality.has(field))
        }
        assertEquals("example.com", reality.getString("serverName"))
        assertEquals("public", reality.getString("publicKey"))
        assertEquals("01", reality.getString("shortId"))
        assertEquals("chrome", reality.getString("fingerprint"))
    }

    @Test fun nativeRealityDocumentIsNotNormalized() {
        val raw = """{"outbounds":[{"protocol":"vless","streamSettings":{"security":"reality",
            "realitySettings":{"target":"example.com:443","serverNames":["example.com"],
            "privateKey":"private"}}}]}"""
        val config = JSONObject(raw)

        XrayShareMetadata.detachNames(config, raw)

        assertEquals(JSONObject(raw).toString(), config.toString())
    }

    @Test fun convertedShareIsSanitizedAgainAtEveryNativeRuntimeBoundary() {
        val raw = """{"outbounds":[{"tag":"proxy-0","protocol":"vless",
            "sendThrough":"MoonGate VLESS_REALITY","streamSettings":{"security":"reality",
            "realitySettings":{"target":null,"serverNames":null,"serverName":"example.com",
            "publicKey":"public"}}}]}"""
        val candidate = XrayCandidate("id", "label", raw, "proxy-0", convertedShare = true)

        val runtime = JSONObject(XrayShareMetadata.runtimeJson(candidate))
        val outbound = runtime.getJSONArray("outbounds").getJSONObject(0)
        assertFalse(outbound.has("sendThrough"))
        assertFalse(outbound.getJSONObject("streamSettings")
            .getJSONObject("realitySettings").has("serverNames"))
        assertFalse(JSONObject(XrayTunConfigFactory.create(candidate, 42))
            .getJSONArray("outbounds").getJSONObject(0).has("sendThrough"))
    }

    @Test fun nativeCandidateRuntimeBindingIsStillPreserved() {
        val raw = """{"outbounds":[{"tag":"proxy","protocol":"freedom",
            "sendThrough":"192.0.2.1"}]}"""
        val candidate = XrayCandidate("id", "label", raw, "proxy")
        assertEquals("192.0.2.1", JSONObject(XrayShareMetadata.runtimeJson(candidate))
            .getJSONArray("outbounds").getJSONObject(0).getString("sendThrough"))
    }

    @Test fun convertedTlsWebSocketUsesHttp11Only() {
        val raw = """{"outbounds":[{"tag":"proxy","protocol":"vmess","sendThrough":"WS",
            "streamSettings":{"network":"ws","security":"tls","tlsSettings":{
            "serverName":"example.com","alpn":["h2","http/1.1"]}}}]}"""
        val config = JSONObject(raw)

        XrayShareMetadata.detachNames(config, "vmess://example")

        val alpn = config.getJSONArray("outbounds").getJSONObject(0)
            .getJSONObject("streamSettings").getJSONObject("tlsSettings")
            .getJSONArray("alpn")
        assertEquals(1, alpn.length())
        assertEquals("http/1.1", alpn.getString(0))
    }

    @Test fun convertedTrojanUsesDecodedSharePassword() {
        val config = JSONObject("""{"outbounds":[{"tag":"proxy","protocol":"trojan",
            "sendThrough":"Trojan","settings":{"password":"wrong"}}]}""")

        XrayShareMetadata.detachNames(config, "trojan://a%2Bb%3Ac@example.com:443#Trojan")

        assertEquals("a+b:c", config.getJSONArray("outbounds").getJSONObject(0)
            .getJSONObject("settings").getString("password"))
    }
}
