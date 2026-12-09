package cc.vlastas.vpn

import android.app.Application
import cc.vlastas.vpn.data.*
import cc.vlastas.vpn.tunnel.TunnelController
import cc.vlastas.vpn.tunnel.TunnelPhase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex

class VpnApplication : Application() {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val managementMutex = Mutex()
    val tunnel by lazy { TunnelController(this) }
    val repository by lazy {
        val transport = ManagementTransport(this)
        VpnRepository(SecureVault(this), ApiFactory { origin, token, cookies -> createApi(origin, token, transport.client(), cookies) })
    }

    // Call while holding managementMutex so a reconnect cannot race the detach.
    suspend fun disconnectManually() {
        val wasActive = tunnel.state.value.phase != TunnelPhase.Disconnected
        tunnel.disconnect()
        if (!wasActive || tunnel.state.value.phase != TunnelPhase.Disconnected) return
        withContext(Dispatchers.IO) {
            if (repository.session() == null) return@withContext
            val device = repository.refresh().device
            if (device != null && device.groupId.isNotBlank()) repository.detachOnDisconnect(device)
        }
    }
}
