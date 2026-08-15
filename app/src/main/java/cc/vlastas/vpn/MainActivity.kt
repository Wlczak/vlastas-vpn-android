package cc.vlastas.vpn

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.PreviewScreenSizes
import androidx.compose.ui.unit.dp
import androidx.window.embedding.EmbeddingBounds
import cc.vlastas.vpn.ui.theme.VlastasVPNTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            VlastasVPNTheme {
                VlastasVPNApp()
            }
        }
    }
}

@PreviewScreenSizes
@Composable
fun VlastasVPNApp() {
    var currentDestination by rememberSaveable { mutableStateOf(AppDestinations.HOME) }
    Scaffold(bottomBar = { ButtonBar() }) { paddingValues ->
        Box(modifier = Modifier.padding(paddingValues))
    }
}

enum class AppDestinations(
    val label: String,
    val icon: Int,
) {
    HOME("Home", R.drawable.ic_home)
}

@Composable
fun ButtonBar(modifier: Modifier = Modifier) {
    var counter by remember { mutableIntStateOf(0) }
    Box(
        Modifier
            .padding(16.dp, bottom = 64.dp)
            .fillMaxWidth(),
        contentAlignment = Alignment.Center
    ) {
        Button({
            ++counter
        }, modifier, content = { Text(counter.toString()) })
    }
}