package cc.vlastas.vpn.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import cc.vlastas.vpn.services.ConnectionStatus

@Composable
fun ButtonBar(
    connectionStatus: ConnectionStatus,
    requestConnect: () -> Unit,
    onDisconnect: () -> Unit,
    showDialog: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        Modifier
            .padding(16.dp, bottom = 64.dp)
            .fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Button(onClick = showDialog) { Text("Change location") }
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