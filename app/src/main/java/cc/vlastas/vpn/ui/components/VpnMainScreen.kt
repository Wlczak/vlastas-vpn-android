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

@Composable
fun VpnMainScreen(state: ScreenState, model: VpnViewModel) {
    var name by remember { mutableStateOf("Android phone") }
    Scaffold { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Vlasta's VPN", style = MaterialTheme.typography.headlineMedium)
            if (state.busy || state.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
            state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            state.notice?.let { Text(it) }
            Button(onClick = {}, enabled = false) { Text("Connect") }
            if (state.needsSignIn) {
                SignInPanel(state.origin, state.account?.username.orEmpty(), !state.busy && !state.loading, model::signIn)
                Text("Create an account or reset your password in the web interface.")
                if (state.account != null) TextButton(onClick = model::signOut, enabled = !state.busy) { Text("Sign out locally") }
            } else {
                Text("Signed in as ${state.account?.username} at ${state.origin}")
                TextButton(onClick = model::signOut, enabled = !state.busy) { Text("Sign out") }
                OutlinedButton(onClick = model::refresh, enabled = !state.busy) { Text("Refresh") }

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
