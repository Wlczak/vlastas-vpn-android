package cc.vlastas.vpn.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import okhttp3.Dns
import okhttp3.OkHttpClient
import java.io.IOException

/** Only management HTTPS bypasses the VPN, so draining an upstream cannot strand its controls. */
class ManagementTransport(context: Context) {
    private val connectivity = context.getSystemService(ConnectivityManager::class.java)
    private var lastNetwork: Network? = null
    private var lastClient: OkHttpClient? = null

    @Suppress("DEPRECATION") // Snapshot underlying networks, including when activeNetwork is a VPN.
    @Synchronized fun client(): OkHttpClient {
        val networks = connectivity.allNetworks.filter {
            connectivity.getNetworkCapabilities(it)?.let { caps ->
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                    caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
            } == true
        }
        val network = networks.firstOrNull { it == connectivity.activeNetwork }
            ?: networks.maxByOrNull {
                val caps = connectivity.getNetworkCapabilities(it)
                (if (caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true) 2 else 0) +
                    (if (caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true) 1 else 0)
            } ?: throw IOException("No underlying network is available")
        if (network != lastNetwork || lastClient == null) {
            lastClient?.connectionPool?.evictAll()
            lastNetwork = network
            lastClient = OkHttpClient.Builder().socketFactory(network.socketFactory)
                .dns(object : Dns {
                    override fun lookup(hostname: String) = network.getAllByName(hostname).toList()
                }).build()
        }
        return requireNotNull(lastClient)
    }
}
