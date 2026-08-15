package cc.vlastas.vpn

import android.content.ComponentName
import android.content.Intent
import android.content.ServiceConnection
import android.os.Bundle
import android.os.IBinder
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import cc.vlastas.vpn.services.ConnectionStatus
import cc.vlastas.vpn.services.VpnConnectionService
import cc.vlastas.vpn.ui.theme.VlastasVPNTheme

class MainActivity : ComponentActivity() {
    private var vpnService: VpnConnectionService? = null
    private var isBound = false
    private var connectionStatus by mutableStateOf(ConnectionStatus.Unknown)
    private val connection = object : ServiceConnection {
        override fun onServiceConnected(
            name: ComponentName?, service: IBinder?
        ) {
            val binder = service as VpnConnectionService.LocalBinder
            vpnService = binder.getService()
            isBound = true
            connectionStatus = vpnService?.getConnectionStatus() ?: ConnectionStatus.Unknown
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            vpnService = null
            isBound = false
        }
    }

    override fun onStart() {
        super.onStart()
        Intent(this, VpnConnectionService::class.java).also { intent ->
            bindService(intent, connection, BIND_AUTO_CREATE)
        }
    }

    override fun onStop() {
        super.onStop()
        if (isBound) {
            unbindService(connection)
            isBound = false
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            VlastasVPNTheme {
                VlastasVPNApp(
                    connectionStatus = connectionStatus,
                    onConnect = { vpnService?.onConnect()?.let { connectionStatus = it } },
                    onDisconnect = { vpnService?.onDisconect()?.let { connectionStatus = it } }
                )
            }
        }
    }
}

@Composable
fun VlastasVPNApp(
    connectionStatus: ConnectionStatus,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
) {
    var currentDestination by rememberSaveable { mutableStateOf(AppDestinations.HOME) }
    Scaffold(bottomBar = {
        ButtonBar(
            connectionStatus,
            onConnect,
            onDisconnect
        )
    }) { paddingValues ->
        Box(modifier = Modifier.padding(paddingValues))
    }
}

enum class AppDestinations(
    val label: String,
    val icon: Int,
) {
    HOME("Home", R.drawable.ic_home)
}

@Composable
fun ButtonBar(
    connectionStatus: ConnectionStatus,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        Modifier
            .padding(16.dp, bottom = 64.dp)
            .fillMaxWidth(), contentAlignment = Alignment.Center
    ) {
        Button(
            onClick =onConnect, modifier = modifier
        ) {
            when (connectionStatus) {
                ConnectionStatus.Unknown -> Text("Unknown")
                ConnectionStatus.Connected -> Text("Connected")
                else -> Text("IDK")
            }
        }
    }
}