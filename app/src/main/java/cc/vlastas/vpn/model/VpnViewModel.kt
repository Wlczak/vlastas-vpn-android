package cc.vlastas.vpn.model

import android.app.Application
import android.content.Intent
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import cc.vlastas.vpn.BuildConfig
import cc.vlastas.vpn.VpnApplication
import cc.vlastas.vpn.data.*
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
        withContext(Dispatchers.IO) { repository.signIn(normalized, username.trim(), password) }
        mutable.update { it.copy(origin = normalized, needsSignIn = false, snapshot = null, catalog = null, pool = null) }
        refreshInternal()
    }

    fun signOut() = perform {
        val revoked = withContext(Dispatchers.IO) { repository.signOut() }
        mutable.update { ScreenState(origin = it.origin, loading = false, notice = if (revoked) "Signed out. This phone's enrollment is retained." else
            "Signed out locally. The token could not be revoked; revoke Android companion in the web UI's personal tokens.") }
    }

    fun enroll(name: String, replace: Boolean) = perform {
        withContext(Dispatchers.IO) { repository.enroll(name, replace) }
        refreshInternal()
    }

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
}
