package cc.vlastas.vpn.tunnel

import android.content.Context
import com.wireguard.android.backend.GoBackend
import com.wireguard.android.backend.Tunnel
import com.wireguard.config.Config
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

enum class TunnelPhase { Disconnected, Connecting, Connected, Disconnecting }
data class TunnelState(val phase: TunnelPhase = TunnelPhase.Disconnected, val error: String? = null)

class TunnelController(private val context: Context) {
    private val mutex = Mutex()
    private var backend: GoBackend? = null
    private val mutable = MutableStateFlow(TunnelState())
    val state = mutable.asStateFlow()
    var requestedConfig: Config? = null
        private set
    private val tunnel = object : Tunnel {
        override fun getName() = "vlastas"
        override fun onStateChange(newState: Tunnel.State) {
            mutable.value = TunnelState(if (newState == Tunnel.State.UP) TunnelPhase.Connected else TunnelPhase.Disconnected)
        }
    }
    fun request(config: Config) { requestedConfig = config }
    fun fail(message: String) { mutable.value = TunnelState(mutable.value.phase, message) }

    suspend fun connectRequested() = mutex.withLock {
        if (mutable.value.phase == TunnelPhase.Connected) return@withLock
        val config = requestedConfig ?: run { fail("Connection request expired; tap Connect again"); return@withLock }
        requestedConfig = null
        mutable.value = TunnelState(TunnelPhase.Connecting)
        try {
            withContext(Dispatchers.IO) {
                val instance = backend ?: GoBackend(context).also { backend = it }
                instance.setState(tunnel, Tunnel.State.UP, config)
            }
        } catch (e: CancellationException) {
            withContext(NonCancellable + Dispatchers.IO) { backend?.setState(tunnel, Tunnel.State.DOWN, null) }
            mutable.value = TunnelState()
            throw e
        } catch (_: Exception) {
            mutable.value = TunnelState(error = "Could not start the WireGuard tunnel. Check VPN permission and the server configuration.")
        }
    }

    suspend fun disconnect() = mutex.withLock {
        requestedConfig = null
        if (backend == null || mutable.value.phase == TunnelPhase.Disconnected) return@withLock
        mutable.value = TunnelState(TunnelPhase.Disconnecting)
        try {
            withContext(Dispatchers.IO) { backend?.setState(tunnel, Tunnel.State.DOWN, null) }
            mutable.value = TunnelState()
        } catch (_: Exception) {
            mutable.value = TunnelState(TunnelPhase.Connected, "Could not stop the tunnel; retry or disconnect in Android VPN settings")
        }
    }
}
