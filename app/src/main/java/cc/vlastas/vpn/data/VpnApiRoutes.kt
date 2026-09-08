package cc.vlastas.vpn.data

import com.google.gson.annotations.SerializedName
import retrofit2.http.GET
import retrofit2.http.POST

interface VpnApiRoutes {
    @GET("getLocationList")
    suspend fun getLocationList(): List<MullvadServerLocation>

    @POST("setLocation")
    suspend fun setServerLocation(val): MullvadServerLocation
}

data class ServerCountry(
    val countryName: String,
    val countryCode: String,
    val countryServers: MutableList<MullvadServerLocation>
) {
    companion object {
        fun getEmptyServerCountry(): ServerCountry = ServerCountry("", "", mutableListOf())
    }
}

data class MullvadServerLocation(
    @SerializedName("hostname") val hostname: String,

    @SerializedName("country_code") val countryCode: String,

    @SerializedName("country_name") val countryName: String,

    @SerializedName("city_code") val cityCode: String,

    @SerializedName("city_name") val cityName: String,

    @SerializedName("active") val active: Boolean,

    @SerializedName("owned") val owned: Boolean,

    @SerializedName("provider") val provider: String,

    @SerializedName("ipv4_addr_in") val ipv4AddrIn: String,

    @SerializedName("ipv6_addr_in") val ipv6AddrIn: String,

    @SerializedName("network_port_speed") val networkPortSpeedGbit: Int,

    @SerializedName("type") val type: String,

    @SerializedName("status_messages") val statusMessages: List<String>,

    @SerializedName("pubkey") val pubkey: String,

    @SerializedName("daita") val daita: Boolean
) {
    companion object {
        fun getEmptyServerLocation(): MullvadServerLocation = MullvadServerLocation(
            "", "", "", "", "", false, false, "", "", "", 0, "", emptyList(), "", false
        )
    }
}


data class ServerLocation(
    val id: String, val country: String, val city: String
)
