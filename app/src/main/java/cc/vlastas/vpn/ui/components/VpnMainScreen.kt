package cc.vlastas.vpn.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
fun VpnMainScreen(message: String) {
    Scaffold { padding ->
        Column(Modifier.padding(padding).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Vlasta's VPN", style = MaterialTheme.typography.headlineMedium)
            Text(message)
            Button(onClick = {}, enabled = false) { Text("Connect") }
        }
    }
}
