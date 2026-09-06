package cc.vlastas.vpn.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemColors
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import cc.vlastas.vpn.data.MullvadServerLocation
import cc.vlastas.vpn.data.ServerCountry

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LocationPickerContent(
    servers: List<MullvadServerLocation>,
    countries: HashMap<String, ServerCountry>,
    onChangeLocation: (MullvadServerLocation) -> Unit,
    onDismissDialog: () -> Unit
) {
    var selectedServer by remember {
        mutableStateOf(
            servers.firstOrNull() ?: MullvadServerLocation.getEmptyServerLocation()
        )
    }
    var selectedCountry by remember {
        mutableStateOf(
            ServerCountry.getEmptyServerCountry()
        )
    }
    var expanded by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
    ) {

        ExposedDropdownMenuBox(
            expanded = expanded, onExpandedChange = { expanded = it }) {
            TextField(
                value = selectedCountry.countryName,
                onValueChange = {},
                readOnly = true,
                label = { Text("Country") },
                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
                modifier = Modifier
                    .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                    .fillMaxWidth()
            )
            ExposedDropdownMenu(
                expanded = expanded, onDismissRequest = { expanded = false }) {
                countries.values.sortedBy { it.countryName }.forEach { country ->
                    DropdownMenuItem(text = { Text(country.countryName) }, onClick = {
                        selectedCountry = country
                        expanded = false
                    })
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        val filteredServers = servers.filter { it.countryCode == selectedCountry.countryCode }

        LazyColumn(modifier = Modifier.fillMaxSize()) {
            items(filteredServers) { server ->
                ListItem(
                    headlineContent = {
                        if (selectedServer == server) {
                            Text(server.cityName + " (selected)")
                        } else {
                            Text(server.cityName)
                        }
                    },
                    supportingContent = { Text(server.hostname) },
                    modifier = Modifier.clickable {
                        onChangeLocation(server)
                        selectedServer = server
                        onDismissDialog()
                    })
            }
        }
    }
}