package cc.vlastas.vpn

import android.content.Intent
import android.os.Build
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import cc.vlastas.vpn.data.Device
import cc.vlastas.vpn.data.Identity
import cc.vlastas.vpn.data.ServerInfo
import cc.vlastas.vpn.services.VpnConnectionService
import cc.vlastas.vpn.tunnel.TunnelPhase
import cc.vlastas.vpn.tunnel.buildTunnelConfig
import com.wireguard.android.backend.GoBackend
import com.wireguard.crypto.KeyPair
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

class TunnelLifecycleTest {
    @Test fun foregroundTunnelSurvivesActivityCloseAndDisconnectsThroughServiceAction() = runBlocking {
        // A synthetic full tunnel must never interrupt a developer's real phone traffic.
        assumeTrue(Build.HARDWARE == "ranchu" || Build.HARDWARE == "goldfish")
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val app = context.applicationContext as VpnApplication
        instrumentation.uiAutomation.executeShellCommand("appops set ${context.packageName} ACTIVATE_VPN allow").use {
            java.io.FileInputStream(it.fileDescriptor).readBytes()
        }
        assertNull("Test emulator must grant this package VPN consent", GoBackend.VpnService.prepare(context))
        val pair = KeyPair()
        val identity = Identity(pair.privateKey.toBase64(), pair.publicKey.toBase64())
        val config = buildTunnelConfig(
            ServerInfo(publicKey = KeyPair().publicKey.toBase64(), publicEndpoint = "127.0.0.1:51821"),
            Device(publicKey = identity.publicKey, address = "10.1.0.2", groupId = "synthetic"), identity,
        )
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        try {
            instrumentation.runOnMainSync {
                app.tunnel.request(config)
                context.startForegroundService(Intent(context, VpnConnectionService::class.java).setAction(VpnConnectionService.ACTION_CONNECT))
            }
            withTimeout(60_000) {
                app.tunnel.state.first { it.phase == TunnelPhase.Connected || it.error != null }
            }
            assertEquals(app.tunnel.state.value.error, TunnelPhase.Connected, app.tunnel.state.value.phase)
            scenario.close()
            delay(1_000)
            assertEquals(TunnelPhase.Connected, app.tunnel.state.value.phase)
            context.startService(Intent(context, VpnConnectionService::class.java).setAction(VpnConnectionService.ACTION_DISCONNECT))
            withTimeout(30_000) { app.tunnel.state.first { it.phase == TunnelPhase.Disconnected } }
        } finally {
            app.tunnel.disconnect()
            scenario.close()
            context.stopService(Intent(context, VpnConnectionService::class.java))
        }
    }
}
