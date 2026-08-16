package cc.vlastas.vpn.services

import android.app.Service
import android.content.Intent
import android.os.Binder
import android.os.IBinder
import android.util.Log
import com.wireguard.android.backend.GoBackend
import com.wireguard.android.backend.Tunnel
import com.wireguard.config.Config
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

enum class ConnectionStatus {
    Unknown, Disconnected, Connecting, Connected, Disconnecting
}

class VpnConnectionService : Service() {
    private lateinit var backend: GoBackend

    override fun onCreate() {
        super.onCreate()
        backend = GoBackend(this)
    }
    private val tunnel = object : Tunnel {
        override fun getName() = "vlastas"
        override fun onStateChange(newState: Tunnel.State) {
//            TODO("Not yet implemented")
        }
    }

    private var connectionStatus = ConnectionStatus.Unknown

    inner class LocalBinder : Binder() {
        fun getService(): VpnConnectionService = this@VpnConnectionService
    }

    private val binder = LocalBinder()
    override fun onBind(intent: Intent?): IBinder = binder
    fun getConnectionStatus(): ConnectionStatus = connectionStatus
    suspend fun onConnect(config: Config): ConnectionStatus {
        connectionStatus = ConnectionStatus.Connected
        connectionStatus = try {
            withContext(Dispatchers.IO) {
                backend.setState(tunnel, Tunnel.State.UP, config)
            }
            ConnectionStatus.Connected
        } catch (exception: Exception) {
            Log.e("VpnConnectionService", "Failed to connect VPN", exception)
            ConnectionStatus.Disconnected
        }
        return connectionStatus
    }

    fun onDisconect(): ConnectionStatus {
        backend.setState(tunnel, Tunnel.State.DOWN, null)
        connectionStatus = ConnectionStatus.Disconnected
        return connectionStatus
    }
}