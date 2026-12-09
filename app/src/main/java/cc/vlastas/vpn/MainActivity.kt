package cc.vlastas.vpn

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
            VlastasVPNTheme { VpnMainScreen(state, tunnel, model, ::requestConnect) }
        }
    }
    override fun onStart() { super.onStart(); model.setVisible(true) }
    override fun onStop() { model.setVisible(false); super.onStop() }
}
