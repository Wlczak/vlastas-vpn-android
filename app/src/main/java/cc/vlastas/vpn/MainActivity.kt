package cc.vlastas.vpn

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cc.vlastas.vpn.model.VpnViewModel
import cc.vlastas.vpn.ui.components.VpnMainScreen
import cc.vlastas.vpn.ui.theme.VlastasVPNTheme

class MainActivity : ComponentActivity() {
    private val model by lazy { ViewModelProvider(this)[VpnViewModel::class.java] }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { VlastasVPNTheme { VpnMainScreen(model.state.collectAsStateWithLifecycle().value) } }
    }
}
