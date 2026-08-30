package cc.vlastas.vpn

import android.content.ComponentName
import android.content.Intent
import android.content.ServiceConnection
import android.os.Bundle
import android.os.IBinder
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SheetState
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetScaffoldState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import cc.vlastas.vpn.services.ConnectionStatus
import cc.vlastas.vpn.services.LocationService
import cc.vlastas.vpn.services.VpnConnectionService
import cc.vlastas.vpn.ui.theme.VlastasVPNTheme
import com.wireguard.android.backend.GoBackend
import com.wireguard.config.Config
import com.wireguard.config.Interface
import com.wireguard.config.Peer
import kotlinx.coroutines.launch
import org.intellij.lang.annotations.JdkConstants

class MainActivity : ComponentActivity() {
    private var vpnService: VpnConnectionService? = null
    private var isVpnServiceBound = false
    private var connectionStatus by mutableStateOf(ConnectionStatus.Unknown)

    private var locationService: LocationService? = null
    private var isLocationServiceBound = false


    private val vpnPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == RESULT_OK) lifecycleScope.launch { doConnect() }
        }

    private fun requestConnect() {
        val prepareIntent = GoBackend.VpnService.prepare(this)
        if (prepareIntent != null) {
            // consent not yet granted — launch the system dialog
            vpnPermissionLauncher.launch(prepareIntent)
        } else {
            // already granted previously — skip straight to connecting
            lifecycleScope.launch { doConnect() }
        }
    }

    private suspend fun doConnect() {

        val testingConfig = Config.Builder().setInterface(
            Interface // Client
                .Builder().parsePrivateKey("")
                .parseAddresses("10.0.0.108/32").build()
        ).addPeer(
            Peer.Builder().parsePublicKey("") //Server
                .parseEndpoint("").parseAllowedIPs("10.0.0.0/24")
                .parsePreSharedKey("")
                .parsePersistentKeepalive("25")
                .build()
        ).build()
        connectionStatus = vpnService?.onConnect(testingConfig) ?: connectionStatus
    }

    private val vpnServiceConnection = object : ServiceConnection {
        override fun onServiceConnected(
            name: ComponentName?, service: IBinder?
        ) {
            val binder = service as VpnConnectionService.LocalBinder
            vpnService = binder.getService()
            isVpnServiceBound = true
            connectionStatus = vpnService?.getConnectionStatus() ?: ConnectionStatus.Unknown
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            vpnService = null
            isVpnServiceBound = false
        }
    }

    private val locationServiceConnection = object : ServiceConnection {
        override fun onServiceConnected(
            name: ComponentName?, service: IBinder?
        ) {
            val binder = service as LocationService.LocalBinder
            locationService = binder.getService()
            isLocationServiceBound = true
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            locationService = null
            isLocationServiceBound = false
        }
    }

    override fun onStart() {
        super.onStart()
        Intent(this, VpnConnectionService::class.java).also { intent ->
            bindService(intent, vpnServiceConnection, BIND_AUTO_CREATE)
        }
        Intent(this, LocationService::class.java).also { intent ->
            bindService(intent, locationServiceConnection, BIND_AUTO_CREATE)
        }
    }

    override fun onStop() {
        super.onStop()
        if (isVpnServiceBound) {
            unbindService(vpnServiceConnection)
            isVpnServiceBound = false
        }
        if (isLocationServiceBound) {
            unbindService(locationServiceConnection)
            isLocationServiceBound = false
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            VlastasVPNTheme {
                VlastasVPNApp(
                    connectionStatus = connectionStatus,
                    requestConnect = { requestConnect() },
                    onDisconnect = { vpnService?.onDisconect()?.let { connectionStatus = it } })
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VlastasVPNApp(
    connectionStatus: ConnectionStatus,
    requestConnect: () -> Unit,
    onDisconnect: () -> Unit,
) {
    var currentDestination by rememberSaveable { mutableStateOf(AppDestinations.HOME) }
    var showModalSheet by remember { mutableStateOf(false) }
    Scaffold(
        bottomBar = {
            ButtonBar(
                connectionStatus, requestConnect, onDisconnect, { showModalSheet = true }
            )
        }) { paddingValues ->
        Box(modifier = Modifier.padding(paddingValues)) {
            if (showModalSheet) {
                ModalBottomSheet(onDismissRequest = { showModalSheet = false }) {
                    Column() {
                        Text("test")
                        Text("test")
                        Text("test")
                        Text("test")
                        Text("test")
                        Text("test")
                    }
                }
            }
        }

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
    requestConnect: () -> Unit,
    onDisconnect: () -> Unit,
    showModalSheet: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        Modifier
            .padding(16.dp, bottom = 64.dp)
            .fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Button(onClick = showModalSheet) { Text("Change location") }
        Button(
            onClick = when (connectionStatus) {
                ConnectionStatus.Connected -> onDisconnect
                ConnectionStatus.Disconnected -> requestConnect
                ConnectionStatus.Unknown -> requestConnect
                else -> {
                    return
                }

            }, modifier = modifier
        ) {
            when (connectionStatus) {
                ConnectionStatus.Unknown -> Text("Unknown")
                ConnectionStatus.Connecting -> Text("Connecting")
                ConnectionStatus.Connected -> Text("Connected")
                ConnectionStatus.Disconnecting -> Text("Disconnecting")
                ConnectionStatus.Disconnected -> Text("Disconnected")
            }
        }
    }
}