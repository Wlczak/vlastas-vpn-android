package cc.vlastas.vpn.model

import android.app.Application
import android.content.Intent
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import cc.vlastas.vpn.BuildConfig
import cc.vlastas.vpn.VpnApplication
import cc.vlastas.vpn.data.*
import cc.vlastas.vpn.services.VpnConnectionService
import cc.vlastas.vpn.tunnel.TunnelPhase
import com.wireguard.config.BadConfigException
import cc.vlastas.vpn.tunnel.buildTunnelConfig
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class ScreenState(
    val origin: String = "", val account: Account? = null, val needsSignIn: Boolean = true,
    val loading: Boolean = true, val busy: Boolean = false, val snapshot: Snapshot? = null,
    val catalog: Catalog? = null, val pool: CredentialPool? = null,
    val error: String? = null, val notice: String? = null,
) {
    val pending: Boolean get() = snapshot?.operations?.any { !it.terminal } == true || snapshot?.groups?.any { it.pending } == true
}

class VpnViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as VpnApplication
    private val repository = app.repository
    private val mutable = MutableStateFlow(ScreenState())
    val state = mutable.asStateFlow()
    val tunnel = app.tunnel.state
    private val mutex = Mutex()
    private var polling: Job? = null

    init {
        perform {
            val saved = withContext(Dispatchers.IO) { repository.saved() }
            mutable.update { it.copy(origin = saved.session?.origin ?: saved.lastOrigin, account = saved.session?.account, needsSignIn = saved.session == null) }
            if (saved.session != null) refreshInternal()
        }
    }

    private fun report(exception: Exception) {
        val error = readableFailure(exception)
        mutable.update { it.copy(error = when (error) {
            is ApiFailure -> error.message
            is IllegalArgumentException -> error.message
            is BadConfigException -> "The backend returned an invalid WireGuard configuration. Check its public endpoint, key and MTU."
            else -> "Could not reach the backend or read local identity storage. Check your connection and retry."
        }, needsSignIn = it.needsSignIn || (error is ApiFailure && error.status == 401)) }
    }

    private fun perform(block: suspend () -> Unit) {
        viewModelScope.launch {
            mutex.withLock {
                mutable.update { it.copy(busy = true, error = null, notice = null) }
                try { block() }
                catch (e: CancellationException) { throw e }
                catch (e: Exception) { report(e) }
                finally { mutable.update { it.copy(busy = false, loading = false) } }
            }
        }
    }

    private suspend fun refreshInternal() {
        val snapshot = withContext(Dispatchers.IO) { repository.refresh() }
        mutable.update { it.copy(snapshot = snapshot, account = snapshot.account, needsSignIn = false) }
    }

    fun setVisible(visible: Boolean) {
        polling?.cancel()
        polling = null
        if (!visible) return
        polling = viewModelScope.launch {
            while (isActive) {
                if (!mutable.value.loading && !mutable.value.needsSignIn && mutex.tryLock()) {
                    try { refreshInternal() }
                    catch (e: CancellationException) { throw e }
                    catch (e: Exception) { report(e) }
                    finally { mutex.unlock() }
                }
                delay(if (mutable.value.pending) 2_000 else 15_000)
            }
        }
    }

    fun refresh() = perform { refreshInternal(); mutable.update { it.copy(notice = "Backend state refreshed") } }
    fun dismissMessage() { mutable.update { it.copy(error = null, notice = null) } }
    fun permissionDenied() { mutable.update { it.copy(error = "VPN permission was not granted; tap Connect to try again") } }

    fun signIn(origin: String, username: String, password: String) = perform {
        val normalized = normalizeOrigin(origin, BuildConfig.DEBUG)
        val previous = withContext(Dispatchers.IO) { repository.session() }
        require(tunnel.value.phase == TunnelPhase.Disconnected || (previous?.origin == normalized && previous.account.username == username.trim())) {
            "Disconnect before switching backend or account"
        }
        withContext(Dispatchers.IO) { repository.signIn(normalized, username.trim(), password) }
        val authenticated = withContext(Dispatchers.IO) { repository.session() }
        if (previous?.account?.id != authenticated?.account?.id && tunnel.value.phase != TunnelPhase.Disconnected) {
            app.tunnel.disconnect()
        }
        mutable.update { it.copy(origin = normalized, needsSignIn = false, snapshot = null, catalog = null, pool = null) }
        refreshInternal()
    }

    fun signOut() = perform {
        app.tunnel.disconnect()
        require(tunnel.value.phase == TunnelPhase.Disconnected) { "Disconnect the VPN before signing out" }
        val revoked = withContext(Dispatchers.IO) { repository.signOut() }
        mutable.update { ScreenState(origin = it.origin, loading = false, notice = if (revoked) "Signed out. This phone's enrollment is retained." else
            "Signed out locally. The token could not be revoked; revoke Android companion in the web UI's personal tokens.") }
    }

    fun enroll(name: String, replace: Boolean) = perform {
        if (replace) {
            app.tunnel.disconnect()
            require(tunnel.value.phase == TunnelPhase.Disconnected) { "Disconnect before re-enrolling" }
        }
        withContext(Dispatchers.IO) { repository.enroll(name, replace) }
        refreshInternal()
    }

    fun connectApproved() = perform {
        refreshInternal()
        val snapshot = requireNotNull(mutable.value.snapshot)
        val device = requireNotNull(snapshot.device) { "Register this phone first" }
        require(snapshot.groups.any { it.id == device.groupId && it.ready }) { "Join a ready connection first" }
        val config = buildTunnelConfig(snapshot.server, device, requireNotNull(snapshot.identity))
        app.tunnel.request(config)
        try {
            app.startForegroundService(Intent(app, VpnConnectionService::class.java).setAction(VpnConnectionService.ACTION_CONNECT))
        } catch (_: Exception) {
            app.tunnel.fail("Could not start the VPN service; keep the app open and retry")
        }
    }
    fun disconnect() = perform { app.tunnel.disconnect() }

    private fun mutate(block: suspend (Snapshot) -> Unit) = perform {
        refreshInternal()
        val snapshot = requireNotNull(mutable.value.snapshot)
        try { withContext(Dispatchers.IO) { block(snapshot) } }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) {
            // Reconcile on uncertain outcomes. Never replay a POST/DELETE automatically.
            try { refreshInternal() } catch (cancelled: CancellationException) { throw cancelled } catch (_: Exception) { }
            throw e
        }
        refreshInternal()
    }
    fun move(groupId: String) = mutate { snapshot ->
        val device = requireNotNull(snapshot.device) { "Register this phone first" }
        if (groupId.isNotBlank()) require(snapshot.groups.any { it.id == groupId && it.ready }) { "The destination is not ready" }
        repository.move(device.id, groupId)
    }
    fun rename(name: String) = mutate { snapshot ->
        require(name.isNotBlank()) { "Enter a device name" }
        repository.rename(requireNotNull(snapshot.device).id, name)
    }
    fun loadCatalog() = perform {
        mutable.update { it.copy(catalog = null, pool = null) }
        // Independent reads: pool availability still loads if the catalog is unavailable.
        try { val pool = withContext(Dispatchers.IO) { repository.pool() }; mutable.update { it.copy(pool = pool) } }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) { report(e) }
        val catalog = withContext(Dispatchers.IO) { repository.catalog() }
        mutable.update { it.copy(catalog = catalog) }
    }
    fun createGroup(name: String, hostname: String) = mutate {
        require(name.isNotBlank()) { "Enter a connection name" }
        repository.create(name, hostname)
        mutable.update { it.copy(notice = "Connection requested. Wait until it is ready, then join it.") }
    }
    fun groupAction(id: String, action: String, hostname: String = "") = mutate {
        repository.action(id, action, hostname)
    }
    fun claim(id: String) = mutate { repository.claim(id) }
}
