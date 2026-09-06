package cc.vlastas.vpn.data

import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory

object ApiClient {
    val vpnApi: VpnApiRoutes by lazy {
        Retrofit.Builder()
            .baseUrl("http://192.168.0.105:8080/api/v1/")
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(VpnApiRoutes::class.java)
    }
}