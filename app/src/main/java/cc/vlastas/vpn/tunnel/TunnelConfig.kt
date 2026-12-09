package cc.vlastas.vpn.tunnel

import cc.vlastas.vpn.data.Device
import cc.vlastas.vpn.data.Identity
import cc.vlastas.vpn.data.ServerInfo
import com.wireguard.config.Config
import com.wireguard.config.Interface
import com.wireguard.config.Peer

fun buildTunnelConfig(server: ServerInfo, device: Device, identity: Identity): Config {
    require(server.publicEndpoint.isNotBlank()) { "Ask an administrator to set the backend's public client endpoint" }
    require(device.publicKey == identity.publicKey) { "This device does not match the saved local key" }
    require(device.address.isNotBlank() && device.groupId.isNotBlank()) { "Join a ready connection first" }
    return Config.Builder().setInterface(
        Interface.Builder().parsePrivateKey(identity.privateKey).parseAddresses("${device.address}/32")
            .parseDnsServers("1.1.1.1").parseMtu(server.mtu.toString()).build()
    ).addPeer(
        // One IPv4 default-route peer makes GoBackend block the unconfigured IPv6 family.
        // Do not call allowFamily(AF_INET6), exclude apps, or add IPv6 passthrough.
        Peer.Builder().parsePublicKey(server.publicKey).parseEndpoint(server.publicEndpoint)
            .parseAllowedIPs("0.0.0.0/0").parsePersistentKeepalive("25").build()
    ).build()
}
