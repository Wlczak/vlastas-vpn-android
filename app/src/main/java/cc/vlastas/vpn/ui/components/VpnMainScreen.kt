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

private data class Confirmation(val title: String, val message: String, val action: () -> Unit)

@Composable
fun VpnMainScreen(state: ScreenState, tunnel: TunnelState, model: VpnViewModel, requestConnect: () -> Unit, onSettings: () -> Unit = {}, updateAvailable: Boolean = false) {
    var confirmation by remember { mutableStateOf<Confirmation?>(null) }
    var showRelays by remember { mutableStateOf(false) }
    var relayTarget by remember { mutableStateOf<String?>(null) }
    var deviceName by remember { mutableStateOf("Android phone") }
    val snapshot = state.snapshot
    val device = snapshot?.device
    val enabled = !state.busy && !state.needsSignIn
    fun confirm(title: String, message: String, action: () -> Unit) { confirmation = Confirmation(title, message, action) }
    fun chooseRelay(group: String?) { relayTarget = group; showRelays = true; model.loadCatalog() }

    Scaffold { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Vlasta's VPN", style = MaterialTheme.typography.headlineMedium)
            TextButton(onClick = onSettings) { Text(if (updateAvailable) "Settings · Update available" else "Settings") }
            if (state.loading || state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            state.error?.let { MessageCard(it, true, model::dismissMessage) }
            state.notice?.let { MessageCard(it, false, model::dismissMessage) }
            tunnel.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Phone tunnel: ${tunnel.phase}", style = MaterialTheme.typography.titleMedium)
                    val group = snapshot?.groups?.firstOrNull { it.id == device?.groupId }
                    Text("Connection: ${group?.name ?: "Unassigned"}")
                    if (group != null) Text("Backend: ${group.pendingPhase.ifBlank { group.phase }}")
                    Text("Tunnel and backend readiness do not verify internet access.", style = MaterialTheme.typography.bodySmall)
                    if (tunnel.phase != TunnelPhase.Disconnected) {
                        Button(onClick = model::disconnect, enabled = !state.busy && tunnel.phase != TunnelPhase.Disconnecting) { Text("Disconnect") }
                    } else {
                        Button(onClick = requestConnect, enabled = enabled && device != null && group?.ready == true) { Text("Connect") }
                    }
                }
            }
            if (state.needsSignIn) {
                SignInPanel(state.origin, state.account?.username.orEmpty(), !state.busy && !state.loading, model::signIn)
                Text("Create an account or reset your password in your backend's web interface.")
                if (state.account != null) TextButton(onClick = model::signOut, enabled = !state.busy) { Text("Sign out locally") }
            } else {
                Text("${state.account?.username.orEmpty()} · ${state.origin}", style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = model::refresh, enabled = enabled) { Text("Refresh") }
                    TextButton(onClick = { confirm("Sign out?", "Disconnect this phone and revoke this app's access token. The device enrollment will be retained.", model::signOut) }, enabled = !state.busy) { Text("Sign out") }
                }
                if (snapshot == null) {
                    Text("Backend state is unavailable. Refresh to retry.")
                } else if (device == null) {
                    Text("Register this phone", style = MaterialTheme.typography.titleLarge)
                    Text(if (snapshot.enrollmentMissing) "This phone's registration was removed. Re-enrollment creates a new key and address." else "Your private key stays encrypted on this phone. Existing devices are managed in the web interface.")
                    OutlinedTextField(deviceName, { deviceName = it }, label = { Text("Device name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Button(enabled = enabled && deviceName.isNotBlank(), onClick = {
                        if (snapshot.enrollmentMissing) confirm("Re-enroll this phone?", "Create a new local identity. Any old device record can be revoked in the web interface.") { model.enroll(deviceName, true) }
                        else model.enroll(deviceName, false)
                    }) { Text(if (snapshot.enrollmentMissing) "Re-enroll" else "Register this phone") }
                } else {
                    Text(device.name.ifBlank { "This phone" }, style = MaterialTheme.typography.titleLarge)
                    Text("VPN address: ${device.address}")
                    var rename by remember(device.id, device.name) { mutableStateOf(device.name) }
                    OutlinedTextField(rename, { rename = it }, label = { Text("Device name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    TextButton(onClick = { model.rename(rename) }, enabled = enabled && rename.isNotBlank() && rename.trim() != device.name) { Text("Rename") }
                    if (device.groupId.isBlank()) Text("Choose a ready connection. If an unused connection was cleaned up, your phone remains registered and needs a new assignment.")
                    else OutlinedButton(onClick = { confirm("Leave connection?", "This phone's existing traffic will drain before it becomes unassigned. Its tunnel stays open but will have no internet route.") { model.move("") } }, enabled = enabled && !state.pending) { Text("Leave connection") }
                }
                if (snapshot != null) {
                    Text("Shared connections", style = MaterialTheme.typography.titleLarge)
                    Button(onClick = { chooseRelay(null) }, enabled = enabled && !state.pending) { Text("Create connection") }
                    if (snapshot.groups.isEmpty()) Text("No connections exist yet. Create one, or ask an administrator to configure the credential pool in the web interface.")
                    snapshot.groups.forEach { group ->
                        GroupCard(group, state.account?.id.orEmpty(), state.account?.role == "admin", device?.groupId == group.id,
                            enabled && !state.pending, device != null,
                            onJoin = { model.move(group.id) },
                            onRelay = { chooseRelay(group.id) },
                            onAction = { action ->
                                val description = when (action) {
                                    "stop" -> "Drain and stop this shared connection. All assigned devices lose internet routing."
                                    "delete" -> "Drain and delete this shared connection. All assigned devices remain registered but become unassigned."
                                    "claim" -> "Take ownership of this shared connection without changing its traffic."
                                    else -> "Start or retry this shared connection at its requested location."
                                }
                                confirm("${action.replaceFirstChar { it.uppercase() }} connection?", description) {
                                    if (action == "claim") model.claim(group.id) else model.groupAction(group.id, action)
                                }
                            })
                    }
                    val operations = snapshot.operations.sortedByDescending { it.createdAt }.take(8)
                    if (operations.isNotEmpty()) {
                        Text("Recent operations", style = MaterialTheme.typography.titleLarge)
                        operations.forEach { operation ->
                            Text("${operation.kind}: ${operation.phase}" + if (!operation.terminal) " · ${operation.remainingFlows} flows remaining" else "")
                            if (operation.error.isNotBlank()) Text(operation.error, color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
                Text("IPv4 VPN. IPv6 is blocked while connected. After reboot or process loss, open the app and connect again.", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
    confirmation?.let { question ->
        AlertDialog(onDismissRequest = { confirmation = null }, title = { Text(question.title) }, text = { Text(question.message) },
            confirmButton = { TextButton(onClick = { confirmation = null; question.action() }, enabled = !state.busy) { Text("Confirm") } },
            dismissButton = { TextButton(onClick = { confirmation = null }) { Text("Cancel") } })
    }
    if (showRelays && !state.needsSignIn) {
        RelayDialog(state, relayTarget != null, onDismiss = { showRelays = false }, onRetry = model::loadCatalog) { name, relay ->
            val target = relayTarget
            showRelays = false
            if (target == null) model.createGroup(name, relay.hostname)
            else confirm("Change shared location?", "Switch this connection to ${relay.hostname}. Existing traffic may drain for up to 30 seconds; this affects every assigned device.") {
                model.groupAction(target, "location", relay.hostname)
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

@Composable
internal fun GroupCard(group: Group, accountId: String, admin: Boolean, assigned: Boolean, enabled: Boolean, enrolled: Boolean,
                       onJoin: () -> Unit, onRelay: () -> Unit, onAction: (String) -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(group.name + if (assigned) " · This phone" else "", style = MaterialTheme.typography.titleMedium)
            Text("${group.phase}" + if (group.pending) " · ${group.pendingPhase}" else "")
            Text("Location: ${group.appliedLocation.ifBlank { "Not applied" }}")
            if (group.location != group.appliedLocation) Text("Requested: ${group.location}")
            Text("${group.assignedDevices} devices · ${group.activeDevices} active")
            if (group.ownerId == accountId) Text("You own this connection")
            if (group.error.isNotBlank()) Text(group.error, color = MaterialTheme.colorScheme.error)
            if (!assigned) Button(onClick = onJoin, enabled = enabled && enrolled && group.ready) { Text("Join") }
            if (group.ownerId == accountId || admin) {
                OutlinedButton(onClick = onRelay, enabled = enabled) { Text("Change location") }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (group.phase != "connected") TextButton(onClick = { onAction("start") }, enabled = enabled) { Text("Start / retry") }
                    if (group.enabled) TextButton(onClick = { onAction("stop") }, enabled = enabled) { Text("Stop") }
                    TextButton(onClick = { onAction("delete") }, enabled = enabled) { Text("Delete") }
                }
            }
            if (assigned && group.claimable && group.ownerId != accountId) OutlinedButton(onClick = { onAction("claim") }, enabled = enabled) { Text("Claim ownership") }
        }
    }
}

@Composable
private fun MessageCard(message: String, error: Boolean, onDismiss: () -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = if (error) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer)) {
        Column(Modifier.padding(12.dp)) {
            Text(message)
            TextButton(onClick = onDismiss) { Text("Dismiss") }
        }
    }
}

@Composable
private fun RelayDialog(state: ScreenState, changing: Boolean, onDismiss: () -> Unit, onRetry: () -> Unit, onSelect: (String, Relay) -> Unit) {
    var query by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf<Relay?>(null) }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize().padding(12.dp), shape = MaterialTheme.shapes.large) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(if (changing) "Change location" else "Create connection", style = MaterialTheme.typography.titleLarge)
                state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                if (!changing) {
                    OutlinedTextField(name, { name = it }, label = { Text("Connection name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    state.pool?.let { Text("${it.available} of ${it.total} upstream credentials available") }
                }
                if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                state.catalog?.let { catalog ->
                    if (catalog.stale) Text("Showing a stale relay catalog. ${catalog.error}")
                    OutlinedTextField(query, { query = it }, label = { Text("Search country, city or relay") }, modifier = Modifier.fillMaxWidth())
                    val relays = catalog.locations.filter { "$it".contains(query, ignoreCase = true) }.sortedWith(compareBy({ it.countryName }, { it.cityName }, { it.hostname }))
                    androidx.compose.foundation.lazy.LazyColumn(Modifier.weight(1f)) {
                        items(relays.size, key = { relays[it].hostname }) { index ->
                            val relay = relays[index]
                            TextButton(onClick = { selected = relay }, modifier = Modifier.fillMaxWidth()) {
                                Column {
                                    Text("${relay.countryName} · ${relay.cityName}")
                                    Text(relay.hostname + if (selected == relay) " · Selected" else "")
                                }
                            }
                        }
                    }
                    if (relays.isEmpty()) Text("No matching relays")
                } ?: Spacer(Modifier.weight(1f))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = onDismiss) { Text("Cancel") }
                    TextButton(onClick = onRetry, enabled = !state.busy) { Text("Reload") }
                    Button(onClick = { selected?.let { onSelect(name, it) } }, enabled = !state.busy && selected != null &&
                        (changing || (name.isNotBlank() && (state.pool?.available ?: 0) > 0))) { Text(if (changing) "Change" else "Create") }
                }
            }
        }
    }
}
