package cc.vlastas.vpn.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import cc.vlastas.vpn.BuildConfig
import cc.vlastas.vpn.updates.UpdateState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SettingsScreen(
    state: UpdateState,
    onPrereleases: (Boolean) -> Unit,
    onCheck: () -> Unit,
    onDownload: () -> Unit,
    onInstall: () -> Unit,
    onBack: () -> Unit,
    onConnectionDetails: () -> Unit,
    accountName: String,
    deviceName: String,
    backend: String,
    signingOut: Boolean,
    onSignOut: () -> Unit,
) {
    var confirmSignOut by rememberSaveable { mutableStateOf(false) }
    BackHandler(onBack = onBack)
    Scaffold(topBar = { TopAppBar(title = { Text("Settings") }, navigationIcon = { AppBackButton(onBack) }) }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Account and device", style = MaterialTheme.typography.titleLarge)
                    Text(listOf(accountName, deviceName).filter { it.isNotBlank() }.joinToString(" · "))
                    Text(backend, style = MaterialTheme.typography.bodyMedium)
                    TextButton(onClick = { confirmSignOut = true }, enabled = !signingOut) { Text("Sign out") }
                }
            }
            Text("App updates", style = MaterialTheme.typography.titleLarge)
            Text("Installed version: ${BuildConfig.VERSION_NAME}")
            Text("Checks GitHub automatically when you open the app, at most once every six hours. You can also check manually.")
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Include prereleases", modifier = Modifier.weight(1f))
                Switch(checked = state.includePrereleases, onCheckedChange = onPrereleases, enabled = !state.busy)
            }
            Text(if (state.includePrereleases) "Stable and prerelease versions. Prereleases may contain unfinished features or bugs."
                else "Stable releases only (default).")
            if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            state.message?.let { Text(it) }
            OutlinedButton(onClick = onCheck, enabled = !state.busy) { Text("Check for updates") }
            state.available?.let { release ->
                Text("${release.tag}${if (release.prerelease) " · Prerelease" else ""}", style = MaterialTheme.typography.titleMedium)
                if (state.ready == null) Button(onClick = onDownload, enabled = !state.busy) { Text("Download update") }
                else Button(onClick = onInstall, enabled = !state.busy) { Text("Install update") }
            }
            Text("Downloads come from Wlczak/vlastas-vpn-android on GitHub. Android asks you to approve installation; you may need to allow updates from this app first.",
                style = MaterialTheme.typography.bodySmall)
            HorizontalDivider()
            OutlinedButton(onClick = onConnectionDetails) { Text("Connection details") }
        }
    }
    if (confirmSignOut) {
        AlertDialog(onDismissRequest = { confirmSignOut = false },
            title = { Text("Sign out?") },
            text = { Text("Disconnect this phone and revoke this app’s access token. This phone stays registered.") },
            dismissButton = { TextButton(onClick = { confirmSignOut = false }) { Text("Cancel") } },
            confirmButton = { TextButton(onClick = {
                confirmSignOut = false
                onSignOut()
                onBack()
            }) { Text("Sign out") } })
    }
}
