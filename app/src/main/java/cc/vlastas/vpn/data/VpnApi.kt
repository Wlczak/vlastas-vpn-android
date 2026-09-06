package cc.vlastas.vpn.data

import retrofit2.http.GET

interface VpnApi {
    @GET("api/v1/getLocationList")
    suspend fun getLocationList(): LocationList
}

data class LocationList(
    val locations: List<ServerLocation>
)

data class ServerLocation(
    val id: String,
    val country: String,
    val city: String
)
