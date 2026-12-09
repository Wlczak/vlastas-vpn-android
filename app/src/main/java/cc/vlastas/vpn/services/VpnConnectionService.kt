package cc.vlastas.vpn.services

import android.app.*
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import com.wireguard.android.backend.GoBackend
import cc.vlastas.vpn.MainActivity
import cc.vlastas.vpn.R
import cc.vlastas.vpn.VpnApplication
import cc.vlastas.vpn.tunnel.TunnelPhase
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.withLock

/** Started foreground owner: activity unbinding cannot destroy the active tunnel. */
class VpnConnectionService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val app get() = application as VpnApplication
    private var connectionJob: Job? = null
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_DISCONNECT) {
            // The service can stop as soon as the tunnel is down. Let the detach finish in app scope.
            val application = app
            application.appScope.launch {
                try {
                    application.managementMutex.withLock { application.disconnectManually() }
                } catch (error: CancellationException) {
                    throw error
                } catch (_: Exception) {
                    application.tunnel.fail("VPN disconnected. Could not detach this phone from its shared connection.")
                }
            }
            return START_NOT_STICKY
        }
        if (intent?.action != ACTION_CONNECT) { stopSelf(); return START_NOT_STICKY }
        if (GoBackend.VpnService.prepare(this) != null) {
            app.tunnel.fail("VPN permission was revoked; tap Connect to grant it again")
            stopSelf()
            return START_NOT_STICKY
        }
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL, "VPN connection", NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val disconnect = PendingIntent.getService(this, 1, Intent(this, VpnConnectionService::class.java).setAction(ACTION_DISCONNECT), PendingIntent.FLAG_IMMUTABLE)
        val notification = Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_vpn)
            .setContentTitle("Vlasta's VPN").setContentText("VPN active or connecting; open for connection status")
            .setContentIntent(open).setOngoing(true)
            .addAction(Notification.Action.Builder(null, "Disconnect", disconnect).build()).build()
        try {
            if (Build.VERSION.SDK_INT >= 34) startForeground(1, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SYSTEM_EXEMPTED)
            else startForeground(1, notification)
        } catch (_: Exception) {
            app.tunnel.fail("Android could not start the VPN foreground service. Grant VPN permission and try again.")
            stopSelf()
            return START_NOT_STICKY
        }
        if (connectionJob?.isActive != true) connectionJob = scope.launch {
            app.tunnel.connectRequested()
            app.tunnel.state.first { it.phase == TunnelPhase.Disconnected }
            stopSelf()
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        // Also handles permission revocation/takeover and teardown during connection startup.
        app.appScope.launch { app.tunnel.disconnect() }
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }
    companion object {
        const val ACTION_CONNECT = "cc.vlastas.vpn.CONNECT"
        const val ACTION_DISCONNECT = "cc.vlastas.vpn.DISCONNECT"
        private const val CHANNEL = "vpn"
    }
}
