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
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val state = model.state.collectAsStateWithLifecycle().value
            VlastasVPNTheme { VpnMainScreen(state, model) }
        }
    }
    override fun onStart() { super.onStart(); model.setVisible(true) }
    override fun onStop() { model.setVisible(false); super.onStop() }
}
