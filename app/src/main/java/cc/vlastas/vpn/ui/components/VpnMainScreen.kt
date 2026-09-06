package cc.vlastas.vpn.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import cc.vlastas.vpn.AppDestinations
import cc.vlastas.vpn.Server
import cc.vlastas.vpn.services.ConnectionStatus

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VpnMainScreen(
    connectionStatus: ConnectionStatus,
    requestConnect: () -> Unit,
    onDisconnect: () -> Unit,
) {
    var currentDestination by rememberSaveable { mutableStateOf(AppDestinations.HOME) }
    var showDialog by remember { mutableStateOf(false) }
    Scaffold(
        bottomBar = {
            ButtonBar(
                connectionStatus, requestConnect, onDisconnect, { showDialog = true })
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
                        val dummyServers = listOf(
                            Server(
                                name = "Frankfurt #1", country = "Germany", host = "de1.vlastas.cc"
                            ),
                            Server(
                                name = "Frankfurt #2", country = "Germany", host = "de2.vlastas.cc"
                            ),
                            Server(
                                name = "Berlin #1", country = "Germany", host = "de3.vlastas.cc"
                            ),
                            Server(
                                name = "Prague #1",
                                country = "Czech Republic",
                                host = "cz1.vlastas.cc"
                            ),
                            Server(
                                name = "Prague #2",
                                country = "Czech Republic",
                                host = "cz2.vlastas.cc"
                            ),
                            Server(
                                name = "Amsterdam #1",
                                country = "Netherlands",
                                host = "nl1.vlastas.cc"
                            ),
                            Server(
                                name = "Amsterdam #2",
                                country = "Netherlands",
                                host = "nl2.vlastas.cc"
                            ),
                            Server(
                                name = "Stockholm #1", country = "Sweden", host = "se1.vlastas.cc"
                            ),
                            Server(
                                name = "Zurich #1", country = "Switzerland", host = "ch1.vlastas.cc"
                            ),
                            Server(
                                name = "Vienna #1", country = "Austria", host = "at1.vlastas.cc"
                            ),
                        )

                        val dummyCountries = dummyServers.map { it.country }.distinct()
                        LocationPickerContent(dummyCountries, dummyServers) { }
                    }
                }
            }
        }

    }
}