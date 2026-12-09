package cc.vlastas.vpn

import android.content.Intent
import androidx.core.net.toUri
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import cc.vlastas.vpn.updates.UpdateViewModel
import cc.vlastas.vpn.ui.components.AccountSettingsScreen
import cc.vlastas.vpn.ui.components.SettingsScreen
import cc.vlastas.vpn.ui.components.UpdateSettingsScreen
import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cc.vlastas.vpn.model.VpnViewModel
import cc.vlastas.vpn.ui.components.VpnMainScreen
import cc.vlastas.vpn.ui.theme.VlastasVPNTheme
import com.wireguard.android.backend.GoBackend

class MainActivity : ComponentActivity() {
    private val updates by lazy { ViewModelProvider(this)[UpdateViewModel::class.java] }
    private val installPermission = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (packageManager.canRequestPackageInstalls()) installUpdate()
        else updates.reportInstallError("Installation permission was not granted. Tap Install update to retry.")
    }
    private fun installUpdate() {
        val file = updates.state.value.ready ?: return
        try {
            if (!file.isFile) {
                updates.reportInstallError("The cached update was removed. Download it again by checking for updates.")
                return
            }
            if (!packageManager.canRequestPackageInstalls()) {
                installPermission.launch(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, "package:$packageName".toUri()))
                return
            }
            val uri = FileProvider.getUriForFile(this, "$packageName.updates", file)
            startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
        } catch (error: Exception) {
            updates.reportInstallError(error.message ?: "Unable to open the Android installer.")
        }
    }
    private val model by lazy { ViewModelProvider(this)[VpnViewModel::class.java] }
    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { model.connectApproved() }
    private val vpnPermission = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (it.resultCode == RESULT_OK) startApproved() else model.permissionDenied()
    }
    private fun startApproved() {
        if (Build.VERSION.SDK_INT >= 33) notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        else model.connectApproved()
    }
    private fun requestConnect() {
        val intent = GoBackend.VpnService.prepare(this)
        if (intent != null) vpnPermission.launch(intent) else startApproved()
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val state = model.state.collectAsStateWithLifecycle().value
            val tunnel = model.tunnel.collectAsStateWithLifecycle().value
            val updateState = updates.state.collectAsStateWithLifecycle().value
            var page by rememberSaveable { mutableStateOf("home") }
            LaunchedEffect(state.needsSignIn) {
                if (state.needsSignIn) page = "home"
            }
            LaunchedEffect(state.locationRecovery) {
                if (state.locationRecovery != null) page = "location-recovery"
            }
            LaunchedEffect(state.locationApplied) {
                if (page == "location-recovery" && state.locationRecovery == null) page = "home"
            }
            VlastasVPNTheme {
                when (page) {
                    "settings" -> SettingsScreen(
                        updateAvailable = updateState.available != null,
                        onAccount = { page = "account" },
                        onUpdates = { page = "updates" },
                        onConnectionDetails = { page = "details" },
                        onBack = { page = "home" },
                    )
                    "account" -> AccountSettingsScreen(
                        accountName = state.account?.username.orEmpty(),
                        deviceName = state.snapshot?.device?.name.orEmpty(),
                        backend = state.origin,
                        signingOut = state.busy,
                        onSignOut = {
                            model.signOut()
                            page = "home"
                        },
                        onBack = { page = "settings" },
                    )
                    "updates" -> UpdateSettingsScreen(
                        updateState, updates::setIncludePrereleases, updates::check,
                        updates::download, ::installUpdate, onBack = { page = "settings" },
                    )
                    else -> VpnMainScreen(state, tunnel, model, ::requestConnect,
                        onSettings = { page = "settings" }, updateAvailable = updateState.available != null,
                        advanced = (page == "details" || page == "location-recovery") && !state.needsSignIn,
                        recoveringLocation = page == "location-recovery",
                        onBack = {
                            if (page == "location-recovery") {
                                model.closeLocationRecovery()
                                page = "home"
                            } else page = "settings"
                        })
                }
            }
        }
    }
    override fun onStart() { super.onStart(); model.setVisible(true); updates.checkAutomatically() }
    override fun onStop() { model.setVisible(false); super.onStop() }
}
