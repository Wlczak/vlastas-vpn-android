package cc.vlastas.vpn.services

import android.app.Service
import android.content.Intent
import android.os.Binder
import android.os.IBinder

enum class ConnectionStatus {
    Unknown,
    Disconnected,
    Connecting,
    Connected,
    Disconnecting
}

class VpnConnectionService : Service() {

    private var connectionStatus = ConnectionStatus.Unknown

    // This inner class is the bridge: it gives callers
    // a direct reference to the service instance itself
    inner class LocalBinder : Binder() {
        fun getService(): VpnConnectionService = this@VpnConnectionService
    }

    private val binder = LocalBinder()

    override fun onBind(intent: Intent?): IBinder = binder

    fun getConnectionStatus(): ConnectionStatus = connectionStatus

    fun onConnect(): ConnectionStatus {
        connectionStatus = ConnectionStatus.Connected
        return connectionStatus
    }

    fun onDisconect(): ConnectionStatus {
        connectionStatus = ConnectionStatus.Disconnected
        return connectionStatus
    }
}