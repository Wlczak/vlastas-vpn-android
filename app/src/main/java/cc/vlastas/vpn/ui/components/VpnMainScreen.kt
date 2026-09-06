package cc.vlastas.vpn.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import cc.vlastas.vpn.AppDestinations
import cc.vlastas.vpn.data.ApiClient
import cc.vlastas.vpn.data.MullvadServerLocation
import cc.vlastas.vpn.data.ServerCountry
import cc.vlastas.vpn.services.ConnectionStatus
import java.util.concurrent.CancellationException

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VpnMainScreen(
    connectionStatus: ConnectionStatus,
    requestConnect: () -> Unit,
    onDisconnect: () -> Unit,
    onChangeLocation: (MullvadServerLocation) -> Unit,
) {
    var currentDestination by rememberSaveable { mutableStateOf(AppDestinations.HOME) }
    var showDialog by remember { mutableStateOf(false) }
    Scaffold(
        bottomBar = {
            ButtonBar(connectionStatus, requestConnect, onDisconnect, { showDialog = true })
        }) { paddingValues ->
        Box(modifier = Modifier.padding(paddingValues)) {
            if (showDialog) {
                Dialog(
                    onDismissRequest = { showDialog = false },
                    properties = DialogProperties(usePlatformDefaultWidth = false)
                ) {
                    Surface(
                        modifier = Modifier.fillMaxSize(),
                        color = MaterialTheme.colorScheme.surface,
                    ) {
                        var servers by remember {
                            mutableStateOf<List<MullvadServerLocation>>(emptyList())
                        }
                        var loading by remember { mutableStateOf(true) }
                        var error by remember { mutableStateOf<String?>(null) }

                        LaunchedEffect(Unit) {
                            try {
                                servers = ApiClient.vpnApi.getLocationList()
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                error = e.message ?: "Could not load locations"
                            } finally {
                                loading = false
                            }
                        }

                        val countries = hashMapOf<String, ServerCountry>()
                        servers.forEach {
                            if (!countries.containsKey(it.countryCode)) {
                                countries[it.countryCode] =
                                    ServerCountry(it.countryName, it.countryCode, mutableListOf(it))
                            } else {
                                countries[it.countryCode]?.countryServers?.add(it)
                            }
                        }

                        when {
                            loading -> CircularProgressIndicator()
                            error != null -> Text(error!!)
                            else -> LocationPickerContent(servers, countries, onChangeLocation, onDismissDialog = {showDialog = false})
                        }
                        //LocationPickerContent(servers) { }
                    }
                }
            }
        }
    }
}
