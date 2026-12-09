package cc.vlastas.vpn.data

import cc.vlastas.vpn.tunnel.buildTunnelConfig
import com.wireguard.crypto.KeyPair
import org.junit.Assert.*
import org.junit.Test

class ContractsTest {
    @Test fun normalizesOriginAndRejectsCredentialBearingUrls() {
        assertEquals("https://vpn.example.com", normalizeOrigin(" https://vpn.example.com/ ", false))
        assertEquals("http://10.0.2.2:8080", normalizeOrigin("http://10.0.2.2:8080", true))
        listOf("http://vpn.example", "https://user:pass@vpn.example", "https://vpn.example/api/v1/", "https://vpn.example/?token=secret", "https://vpn.example/#secret").forEach {
            try { normalizeOrigin(it, false); fail("Must reject $it") } catch (_: IllegalArgumentException) { }
        }
    }
    @Test fun contractHandlesCatalogEnvelopeAndRedactedOptionalGroupFields() {
        val catalog = apiGson.fromJson("""{"locations":[{"hostname":"cz-prg-wg-001","country_code":"cz","country_name":"Czech Republic","city_name":"Prague","pubkey":"unused-upstream-key"}],"stale":true,"error":"refresh failed"}""", Catalog::class.java)
        assertTrue(catalog.stale)
        assertEquals("Czech Republic", catalog.locations.single().countryName)
        val group = apiGson.fromJson("""{"id":"g1","owner_id":"u1","phase":"connected","pending":true,"pending_phase":"draining"}""", Group::class.java)
        assertFalse(group.ready)
        assertEquals("", group.error)
        assertEquals("u1", group.ownerId)
    }
    @Test fun configurationUsesBackendEndpointAndOnlyClientPrivateKey() {
        val pair = KeyPair()
        val serverPair = KeyPair()
        val identity = Identity(pair.privateKey.toBase64(), pair.publicKey.toBase64(), "d1", true)
        val server = ServerInfo(publicKey = serverPair.publicKey.toBase64(), publicEndpoint = "vpn.example.com:51821", mtu = 1420)
        val device = Device(id = "d1", publicKey = identity.publicKey, address = "10.1.0.2", groupId = "g1")
        val config = buildTunnelConfig(server, device, identity)
        val wire = config.toWgQuickString()
        assertTrue(wire.contains("10.1.0.2/32"))
        assertTrue(wire.contains("vpn.example.com:51821"))
        assertTrue(wire.contains("0.0.0.0/0"))
        assertTrue(wire.contains("DNS = 1.1.1.1"))
        assertTrue(wire.contains("MTU = 1420"))
        assertFalse(wire.contains("PresharedKey"))
        assertEquals(1, config.peers.size)
        assertTrue(config.`interface`.excludedApplications.isEmpty())
        try { buildTunnelConfig(server.copy(publicEndpoint = ""), device, identity); fail("Must not guess endpoint") }
        catch (_: IllegalArgumentException) { }
        try { buildTunnelConfig(server, device.copy(publicKey = "another-key"), identity); fail("Must reject identity mismatch") }
        catch (_: IllegalArgumentException) { }
    }
}
