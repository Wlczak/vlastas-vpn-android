package cc.vlastas.vpn.services

import android.content.Intent
import android.net.VpnService
import android.os.Binder
import android.os.IBinder
import android.os.ParcelFileDescriptor

enum class ConnectionStatus {
    Unknown,
    Disconnected,
    Connecting,
    Connected,
    Disconnecting
}

class VpnConnectionService : VpnService() {

    private var connectionStatus = ConnectionStatus.Unknown
    private var vpnInterface: ParcelFileDescriptor? = null

    // This inner class is the bridge: it gives callers
    // a direct reference to the service instance itself
    inner class LocalBinder : Binder() {
        fun getService(): VpnConnectionService = this@VpnConnectionService
    }

    private val binder = LocalBinder()

    override fun onBind(intent: Intent?): IBinder = binder

    fun getConnectionStatus(): ConnectionStatus = connectionStatus

    fun onConnect(): ConnectionStatus {
        vpnInterface =
            Builder().setSession("VlastasVPN")
                .addAddress("10.0.1.4", 32)
                .addRoute("0.0.0.0", 0)
                .establish()
        connectionStatus = ConnectionStatus.Connected
        return connectionStatus
    }

    fun onDisconect(): ConnectionStatus {
        connectionStatus = ConnectionStatus.Disconnected
        vpnInterface?.close()
        vpnInterface = null
        return connectionStatus
    }

    override fun onRevoke() {
        onDisconect()
        super.onRevoke()
    }
}