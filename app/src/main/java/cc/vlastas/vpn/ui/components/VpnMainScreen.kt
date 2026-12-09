package cc.vlastas.vpn.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import cc.vlastas.vpn.data.*
import cc.vlastas.vpn.model.ScreenState
import cc.vlastas.vpn.model.VpnViewModel
import cc.vlastas.vpn.tunnel.TunnelPhase
import cc.vlastas.vpn.tunnel.TunnelState

@Composable
fun VpnMainScreen(state: ScreenState, tunnel: TunnelState, model: VpnViewModel, requestConnect: () -> Unit) {
    var name by remember { mutableStateOf("Android phone") }
    Scaffold { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Vlasta's VPN", style = MaterialTheme.typography.headlineMedium)
            if (state.busy || state.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
            state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            state.notice?.let { Text(it) }
            Text("Phone tunnel: ${tunnel.phase}")
            tunnel.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            if (tunnel.phase != TunnelPhase.Disconnected) Button(onClick = model::disconnect, enabled = !state.busy) { Text("Disconnect") }
            else Button(onClick = requestConnect, enabled = !state.busy && !state.needsSignIn && state.snapshot?.device?.let { device -> state.snapshot.groups.any { it.id == device.groupId && it.ready } } == true) { Text("Connect") }
            Text("Tunnel readiness does not verify internet access.")

            if (state.needsSignIn) {
                SignInPanel(state.origin, state.account?.username.orEmpty(), !state.busy && !state.loading, model::signIn)
                Text("Create an account or reset your password in the web interface.")
                if (state.account != null) TextButton(onClick = model::signOut, enabled = !state.busy) { Text("Sign out locally") }
            } else {
                Text("Signed in as ${state.account?.username} at ${state.origin}")
                TextButton(onClick = model::signOut, enabled = !state.busy) { Text("Sign out") }
                OutlinedButton(onClick = model::refresh, enabled = !state.busy) { Text("Refresh") }
                val snapshot = state.snapshot
                val device = snapshot?.device
                if (snapshot != null && device == null) {
                    Text("Register this phone. Its private key stays encrypted locally.")
                    if (snapshot.enrollmentMissing) Text("Registration was removed. Re-enrollment creates a new key and address; revoke old records in the web UI.")
                    OutlinedTextField(name, { name = it }, label = { Text("Device name") })
                    var replace by remember { mutableStateOf(false) }
                    if (snapshot.enrollmentMissing) Row {
                        Checkbox(replace, { replace = it }); Text("I want to create a new identity")
                    }
                    Button(onClick = { model.enroll(name, snapshot.enrollmentMissing) }, enabled = !state.busy && name.isNotBlank() && (!snapshot.enrollmentMissing || replace)) { Text("Register this phone") }
                }
                if (device != null) {
                    Text("${device.name} · ${device.address}")
                    if (device.groupId.isNotBlank()) OutlinedButton(onClick = { model.move("") }, enabled = !state.busy && !state.pending) { Text("Leave connection") }
                    Text("Ready shared connections")
                    if (snapshot.groups.isEmpty()) Text("Create a connection in the web interface first.")
                    snapshot.groups.forEach { group ->
                        Text("${group.name}: ${group.pendingPhase.ifBlank { group.phase }}")
                        if (group.id == device.groupId) Text("This phone's connection")
                        else Button(onClick = { model.move(group.id) }, enabled = !state.busy && !state.pending && group.ready) { Text("Join ${group.name}") }
                    }
                    snapshot.operations.filter { !it.terminal || it.phase == "failed" }.forEach { Text("${it.kind}: ${it.phase} ${it.error}") }
                }

            }
        }
    }
}

@Composable
internal fun SignInPanel(origin: String, username: String, enabled: Boolean, onSignIn: (String, String, String) -> Unit) {
    var backend by remember(origin) { mutableStateOf(origin) }
    var user by remember(username) { mutableStateOf(username) }
    // Password is deliberately neither saved across recreation nor persisted.
    var password by remember { mutableStateOf("") }
    Text("Sign in", style = MaterialTheme.typography.titleLarge)
    OutlinedTextField(backend, { backend = it }, label = { Text("Backend URL") }, placeholder = { Text("https://vpn.example.com") }, enabled = enabled, singleLine = true, modifier = Modifier.fillMaxWidth())
    OutlinedTextField(user, { user = it }, label = { Text("Username") }, enabled = enabled, singleLine = true, modifier = Modifier.fillMaxWidth())
    OutlinedTextField(password, { password = it }, label = { Text("Password") }, visualTransformation = PasswordVisualTransformation(), enabled = enabled, singleLine = true, modifier = Modifier.fillMaxWidth())
    Button(onClick = { val supplied = password; password = ""; onSignIn(backend, user, supplied) }, enabled = enabled && backend.isNotBlank() && user.isNotBlank() && password.isNotEmpty()) { Text("Sign in") }
}
