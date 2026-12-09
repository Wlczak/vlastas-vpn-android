package cc.vlastas.vpn

import android.app.Application
import cc.vlastas.vpn.data.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class VpnApplication : Application() {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val repository by lazy {
        val transport = ManagementTransport(this)
        VpnRepository(SecureVault(this), ApiFactory { origin, token, cookies -> createApi(origin, token, transport.client(), cookies) })
    }
}
