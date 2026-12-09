package cc.vlastas.vpn.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import cc.vlastas.vpn.R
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VpnMainScreen(state: ScreenState, tunnel: TunnelState, model: VpnViewModel, requestConnect: () -> Unit, onSettings: () -> Unit = {}, updateAvailable: Boolean = false, advanced: Boolean = false, recoveringLocation: Boolean = false, onBack: () -> Unit = {}) {
    var showPreferences by rememberSaveable { mutableStateOf(false) }
    var confirmation by remember { mutableStateOf<Confirmation?>(null) }
    var showRelays by remember { mutableStateOf(false) }
    var relayTarget by remember { mutableStateOf<String?>(null) }
    var deviceName by remember { mutableStateOf("Android phone") }
    val snapshot = state.snapshot
    val device = snapshot?.device
    val enabled = !state.busy && !state.needsSignIn
    fun confirm(title: String, message: String, action: () -> Unit) { confirmation = Confirmation(title, message, action) }
    fun chooseRelay(group: String?) { relayTarget = group; showRelays = true; model.loadCatalog() }

    val assigned = snapshot?.groups?.firstOrNull { it.id == device?.groupId }
    val picking = showPreferences && !state.needsSignIn && device != null && !advanced
    BackHandler(picking || advanced) {
        if (picking) showPreferences = false else onBack()
    }
    Scaffold(topBar = {
        val title = when {
            picking -> "Choose location"
            recoveringLocation -> "Shared connections"
            advanced -> "Connection details"
            else -> "Vlasta’s VPN"
        }
        TopAppBar(title = { Text(title) }, navigationIcon = {
            if (picking || advanced) AppBackButton {
                if (picking) showPreferences = false else onBack()
            }
        }, actions = {
            if (!picking && !advanced && !state.needsSignIn && device != null) {
                IconButton(onClick = onSettings) {
                    BadgedBox(badge = { if (updateAvailable) Badge() }) {
                        Icon(painterResource(R.drawable.ic_settings), if (updateAvailable) "Settings, update available" else "Settings")
                    }
                }
            }
        })
    }) { padding ->
        if (picking) {
            PreferencePicker(state, Modifier.padding(padding), model::loadLocations) {
                showPreferences = false
                model.saveLocationPreference(it)
            }
        } else Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (state.loading || state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            state.error?.takeUnless { recoveringLocation && it == state.locationRecovery }
                ?.let { MessageCard(it, true, model::dismissMessage) }
            state.notice?.let { MessageCard(it, false, model::dismissMessage) }
            tunnel.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            if (state.needsSignIn) {
                SignInPanel(state.origin, state.account?.username.orEmpty(), !state.busy && !state.loading, model::signIn)
                Text("Create an account or reset your password in your backend's web interface.",
                    style = MaterialTheme.typography.bodyMedium)
                if (tunnel.phase != TunnelPhase.Disconnected) {
                    OutlinedButton(onClick = model::disconnect, enabled = !state.busy && tunnel.phase != TunnelPhase.Disconnecting) {
                        Text("Disconnect")
                    }
                }
                if (state.account != null) TextButton(onClick = model::signOut, enabled = !state.busy) { Text("Sign out locally") }
            } else if (snapshot == null) {
                if (!state.busy) Text("Backend state is unavailable. Refresh to retry.")
                OutlinedButton(onClick = model::refresh, enabled = enabled) { Text("Refresh") }
                if (tunnel.phase != TunnelPhase.Disconnected) {
                    OutlinedButton(onClick = model::disconnect, enabled = !state.busy && tunnel.phase != TunnelPhase.Disconnecting) {
                        Text("Disconnect")
                    }
                }
                TextButton(onClick = model::signOut, enabled = enabled) { Text("Sign out") }
            } else if (device == null && !advanced) {
                Text("Register this phone", style = MaterialTheme.typography.titleLarge)
                Text(if (snapshot.enrollmentMissing) "This phone's registration was removed. Re-enrollment creates a new key and address." else
                    "Your private key stays encrypted on this phone. Existing devices are managed in the web interface.")
                OutlinedTextField(deviceName, { deviceName = it }, label = { Text("Device name") },
                    singleLine = true, enabled = enabled, modifier = Modifier.fillMaxWidth())
                Button(enabled = enabled && deviceName.isNotBlank(), onClick = {
                    if (snapshot.enrollmentMissing) confirm("Re-enroll this phone?", "Create a new local identity. Any old device record can be revoked in the web interface.") {
                        model.enroll(deviceName, true)
                    } else model.enroll(deviceName, false)
                }) { Text(if (snapshot.enrollmentMissing) "Re-enroll" else "Register this phone") }
                if (tunnel.phase != TunnelPhase.Disconnected) {
                    OutlinedButton(onClick = model::disconnect, enabled = enabled && tunnel.phase != TunnelPhase.Disconnecting) {
                        Text("Disconnect")
                    }
                }
                TextButton(onClick = model::signOut, enabled = enabled) { Text("Sign out") }
            } else if (!advanced) {
                val relay = state.catalog?.locations?.firstOrNull { it.hostname == assigned?.appliedLocation }
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(painterResource(R.drawable.ic_vpn), null, Modifier.size(32.dp))
                        Text(tunnel.phase.name, style = MaterialTheme.typography.headlineMedium)
                        if (tunnel.phase == TunnelPhase.Connected && assigned?.ready == true) {
                            relay?.let { Text("${it.countryName} · ${it.cityName}", textAlign = TextAlign.Center) }
                            Text(assigned.appliedLocation, style = MaterialTheme.typography.bodyMedium)
                        } else {
                            Text(if (tunnel.phase == TunnelPhase.Connected) "No ready upstream connection" else
                                if (state.busy) "Working…" else "Your VPN tunnel is off.",
                                style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
                        }
                    }
                }
                OutlinedCard(onClick = { showPreferences = true; model.loadLocations() },
                    enabled = enabled, modifier = Modifier.fillMaxWidth()) {
                    ListItem(headlineContent = { Text(snapshot.preference.title) },
                        overlineContent = { Text("Preferred location") },
                        trailingContent = { Icon(painterResource(R.drawable.ic_chevron_right), null) })
                }
                if (tunnel.phase == TunnelPhase.Disconnected) {
                    Button(onClick = requestConnect, enabled = enabled, modifier = Modifier.fillMaxWidth()) { Text("Connect") }
                } else {
                    OutlinedButton(onClick = model::disconnect, enabled = !state.busy && tunnel.phase != TunnelPhase.Disconnecting,
                        modifier = Modifier.fillMaxWidth()) { Text("Disconnect") }
                }
            } else {
                if (recoveringLocation) {
                    Text("Preferred location: ${snapshot.preference.title}", style = MaterialTheme.typography.titleLarge)
                    state.locationRecovery?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    Text("Manage a shared connection below, or go back to choose another location.")
                    Button(
                        onClick = {
                            if (tunnel.phase == TunnelPhase.Connected) model.retryConnectedLocation() else requestConnect()
                        },
                        enabled = enabled && !state.pending
                    ) { Text("Retry preferred location") }
                } else {
                    Text("${state.account?.username.orEmpty()} · ${state.origin}", style = MaterialTheme.typography.bodySmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = model::refresh, enabled = enabled) { Text("Refresh") }
                        TextButton(onClick = { confirm("Sign out?", "Disconnect this phone and revoke this app's access token. The device enrollment will be retained.", model::signOut) }, enabled = !state.busy) { Text("Sign out") }
                    }
                    if (device != null) {
                        Text(device.name.ifBlank { "This phone" }, style = MaterialTheme.typography.titleLarge)
                        Text("VPN address: ${device.address}")
                        var rename by remember(device.id, device.name) { mutableStateOf(device.name) }
                        OutlinedTextField(rename, { rename = it }, label = { Text("Device name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        TextButton(onClick = { model.rename(rename) }, enabled = enabled && rename.isNotBlank() && rename.trim() != device.name) { Text("Rename") }
                        if (device.groupId.isBlank()) Text("Choose a ready connection. If an unused connection was cleaned up, your phone remains registered and needs a new assignment.")
                        else OutlinedButton(onClick = { confirm("Leave connection?", "This phone's existing traffic will drain before it becomes unassigned. Its tunnel stays open but will have no internet route.") { model.move("") } }, enabled = enabled && !state.pending) { Text("Leave connection") }
                    }
                }
                if (!recoveringLocation) Text("Shared connections", style = MaterialTheme.typography.titleLarge)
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
internal fun AppBackButton(onBack: () -> Unit) {
    IconButton(onClick = onBack) { Icon(painterResource(R.drawable.ic_arrow_back), "Back") }
}

@Composable
private fun PreferencePicker(state: ScreenState, modifier: Modifier, retry: () -> Unit, save: (LocationPreference) -> Unit) {
    var selectedCountry by rememberSaveable { mutableStateOf(state.snapshot?.preference?.country.orEmpty()) }
    var selectedLabel by rememberSaveable { mutableStateOf(state.snapshot?.preference?.label.orEmpty()) }
    var selectedHost by rememberSaveable { mutableStateOf(state.snapshot?.preference?.hostname.orEmpty()) }
    fun select(country: String, label: String, hostname: String = "") {
        selectedCountry = country
        selectedLabel = label
        selectedHost = hostname
    }

    Column(modifier.fillMaxSize().padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        RelayPicker(
            state = state, modifier = Modifier.weight(1f), selectedHost = selectedHost,
            selectedCountry = selectedCountry, retry = retry,
            onCountry = { country, label -> select(country, label) },
            onRelay = { select(it.countryCode, it.countryName.ifBlank { it.countryCode.uppercase() }, it.hostname) },
        )
        Button(onClick = { save(LocationPreference(selectedCountry, selectedLabel, selectedHost)) },
            enabled = !state.busy, modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)) { Text("Save location") }
    }
}

@Composable
private fun RelayPicker(
    state: ScreenState,
    modifier: Modifier,
    selectedHost: String,
    retry: () -> Unit,
    onRelay: (Relay) -> Unit,
    selectedCountry: String = "",
    onCountry: ((String, String) -> Unit)? = null,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var expanded by rememberSaveable { mutableStateOf(listOf(selectedCountry).filter { selectedHost.isNotBlank() }) }
    val countries = state.catalog?.locations.orEmpty().filter {
        it.hostname.isNotBlank() && (onCountry == null || it.countryCode.isNotBlank()) &&
            listOf(it.countryName, it.countryCode, it.cityName, it.hostname).any { value -> value.contains(query.trim(), ignoreCase = true) }
    }.groupBy { it.countryCode.ifBlank { it.countryName } }.entries.sortedBy { it.value.first().countryName }

    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        if (state.catalog?.stale == true) Text("Showing cached relay locations.")
        OutlinedTextField(query, { query = it }, modifier = Modifier.fillMaxWidth(),
            label = { Text("Search countries or servers") }, singleLine = true)
        LazyColumn(Modifier.weight(1f)) {
            item {
                if (onCountry != null) {
                    ListItem(headlineContent = { Text("Any location") },
                        supportingContent = { Text("Use a shared connection when available.") },
                        leadingContent = { RadioButton(selectedCountry.isBlank(), onClick = null) },
                        modifier = Modifier.clickable { onCountry("", "") })
                    HorizontalDivider()
                }
                Text("Countries", Modifier.padding(vertical = 12.dp), style = MaterialTheme.typography.titleMedium)
                if (!state.busy && countries.isEmpty()) {
                    Text(if (state.catalog == null) "Relay locations are unavailable." else "No matching countries or servers.")
                    if (state.catalog == null) TextButton(onClick = retry) { Text("Reload") }
                }
            }
            items(countries, key = { it.key }) { (country, relays) ->
                val label = relays.first().countryName.ifBlank { country.uppercase().ifBlank { "Unknown country" } }
                val open = country in expanded
                val toggle = { expanded = if (open) expanded - country else expanded + country }
                ListItem(
                    headlineContent = { Text(label) },
                    supportingContent = if (onCountry != null) ({ Text("Any server") }) else null,
                    leadingContent = if (onCountry != null) ({
                        RadioButton(selectedCountry == country && selectedHost.isBlank(), onClick = null)
                    }) else null,
                    trailingContent = {
                        IconButton(onClick = toggle) {
                            Icon(painterResource(if (open) R.drawable.ic_expand_less else R.drawable.ic_expand_more),
                                if (open) "Hide servers in $label" else "Show servers in $label")
                        }
                    },
                    modifier = Modifier.clickable {
                        if (onCountry == null) toggle() else onCountry(country, label)
                    },
                )
                if (open) relays.distinctBy { it.hostname }.sortedWith(compareBy({ it.cityName }, { it.hostname })).forEach { relay ->
                    ListItem(headlineContent = { Text(relay.hostname) }, supportingContent = { Text(relay.cityName) },
                        leadingContent = { RadioButton(selectedHost == relay.hostname, onClick = null) },
                        modifier = Modifier.padding(start = 24.dp).clickable { onRelay(relay) })
                }
                HorizontalDivider()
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
    OutlinedTextField(backend, { backend = it }, label = { Text("Backend URL") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri), placeholder = { Text("https://vpn.example.com") }, enabled = enabled, singleLine = true, modifier = Modifier.fillMaxWidth())
    OutlinedTextField(user, { user = it }, label = { Text("Username") }, enabled = enabled, singleLine = true, modifier = Modifier.fillMaxWidth())
    OutlinedTextField(password, { password = it }, label = { Text("Password") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password), visualTransformation = PasswordVisualTransformation(), enabled = enabled, singleLine = true, modifier = Modifier.fillMaxWidth())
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
    var name by rememberSaveable { mutableStateOf("") }
    var selectedHost by rememberSaveable { mutableStateOf("") }
    val selected = state.catalog?.locations?.firstOrNull { it.hostname == selectedHost }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize().padding(12.dp), shape = MaterialTheme.shapes.large) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(if (changing) "Change location" else "Create connection", style = MaterialTheme.typography.titleLarge)
                if (!changing) {
                    OutlinedTextField(name, { name = it }, label = { Text("Connection name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    state.pool?.let { Text("${it.available} of ${it.total} upstream credentials available") }
                }
                RelayPicker(
                    state = state, modifier = Modifier.weight(1f), selectedHost = selectedHost,
                    retry = onRetry, onRelay = { selectedHost = it.hostname },
                )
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
