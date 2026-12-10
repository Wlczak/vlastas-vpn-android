package cc.vlastas.vpn.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import cc.vlastas.vpn.BuildConfig
import cc.vlastas.vpn.R
import cc.vlastas.vpn.updates.UpdateState

@Composable
internal fun SettingsScreen(
    updateAvailable: Boolean,
    onAccount: () -> Unit,
    onUpdates: () -> Unit,
    onConnectionDetails: () -> Unit,
    onNotifications: () -> Unit,
    onBack: () -> Unit,
) {
    SettingsPage("Settings", onBack) {
        SettingsLink("Account and device", R.drawable.ic_account_box, onAccount)
        HorizontalDivider()
        SettingsLink("Connection details", R.drawable.ic_vpn, onConnectionDetails)
        HorizontalDivider()
        SettingsLink("VPN notifications", R.drawable.ic_vpn, onNotifications, "Show connection status and Disconnect")
        HorizontalDivider()
        SettingsLink("App updates", R.drawable.ic_update, onUpdates, if (updateAvailable) "Update available" else null)
    }
}

@Composable
internal fun AccountSettingsScreen(
    accountName: String,
    deviceName: String,
    backend: String,
    signingOut: Boolean,
    onSignOut: () -> Unit,
    onBack: () -> Unit,
) {
    var confirmSignOut by rememberSaveable { mutableStateOf(false) }
    SettingsPage("Account and device", onBack) {
        AccountValue("Username", accountName)
        AccountValue("Device name", deviceName)
        AccountValue("Backend URL", backend)
        HorizontalDivider()
        Box(Modifier.padding(16.dp)) {
            OutlinedButton(onClick = { confirmSignOut = true }, enabled = !signingOut) { Text("Sign out") }
        }
    }
    if (confirmSignOut) {
        AlertDialog(
            onDismissRequest = { confirmSignOut = false },
            title = { Text("Sign out?") },
            text = { Text("Disconnect this phone and revoke this app’s access token. This phone stays registered.") },
            dismissButton = { TextButton(onClick = { confirmSignOut = false }) { Text("Cancel") } },
            confirmButton = {
                TextButton(onClick = {
                    confirmSignOut = false
                    onSignOut()
                }) { Text("Sign out") }
            },
        )
    }
}

@Composable
internal fun UpdateSettingsScreen(
    state: UpdateState,
    onPrereleases: (Boolean) -> Unit,
    onCheck: () -> Unit,
    onDownload: () -> Unit,
    onInstall: () -> Unit,
    onBack: () -> Unit,
) {
    SettingsPage("App updates", onBack) {
        ListItem(
            headlineContent = { Text("Include prereleases") },
            supportingContent = { Text("Get early versions that may contain bugs") },
            trailingContent = {
                Switch(
                    checked = state.includePrereleases,
                    onCheckedChange = onPrereleases,
                    enabled = !state.busy,
                    modifier = Modifier.semantics { contentDescription = "Include prereleases" },
                )
            },
        )
        HorizontalDivider()
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Installed version: ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.bodyMedium)
            if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            state.message?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
            state.available?.let { release ->
                Text("${release.tag}${if (release.prerelease) " · Prerelease" else ""}",
                    style = MaterialTheme.typography.titleMedium)
                if (state.ready == null) Button(onClick = onDownload, enabled = !state.busy) { Text("Download update") }
                else Button(onClick = onInstall, enabled = !state.busy) { Text("Install update") }
            }
            OutlinedButton(onClick = onCheck, enabled = !state.busy) { Text("Check for updates") }
        }
    }
}

@Composable
private fun SettingsLink(title: String, icon: Int, onClick: () -> Unit, summary: String? = null) {
    ListItem(
        modifier = Modifier.clickable(role = Role.Button, onClick = onClick),
        headlineContent = { Text(title) },
        supportingContent = summary?.let { { Text(it) } },
        leadingContent = { Icon(painterResource(icon), null, Modifier.size(24.dp)) },
        trailingContent = { Icon(painterResource(R.drawable.ic_chevron_right), null) },
    )
}

@Composable
private fun AccountValue(label: String, value: String) {
    if (value.isNotBlank()) {
        ListItem(headlineContent = { Text(label) }, supportingContent = { Text(value) })
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingsPage(title: String, onBack: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    BackHandler(onBack = onBack)
    Scaffold(topBar = { TopAppBar(title = { Text(title) }, navigationIcon = { AppBackButton(onBack) }) }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()), content = content)
    }
}
