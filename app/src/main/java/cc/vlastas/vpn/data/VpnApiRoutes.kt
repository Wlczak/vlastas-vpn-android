package cc.vlastas.vpn.data

import retrofit2.http.*

data class Account(val id: String = "", val username: String = "", val role: String = "user", val csrfToken: String = "")
data class LoginRequest(val username: String, val password: String)
data class TokenRequest(val name: String)
data class ApiToken(val id: String = "", val token: String = "", val expiresAt: String = "")
data class ServerInfo(val publicKey: String = "", val publicEndpoint: String = "", val listenPort: Int = 0, val clientNetwork: String = "", val mtu: Int = 1420)
data class Device(val id: String = "", val ownerId: String = "", val name: String = "", val publicKey: String = "", val address: String = "", val groupId: String = "")
data class RegisterDevice(val name: String, val publicKey: String)
data class RenameDevice(val name: String)
data class MoveDevice(val groupId: String)
data class ConnectDevice(val country: String, val hostname: String)
data class Group(
    val id: String = "", val name: String = "", val ownerId: String = "",
    val location: String = "", val appliedLocation: String = "", val enabled: Boolean = false,
    val phase: String = "", val pending: Boolean = false, val pendingPhase: String = "",
    val claimable: Boolean = false, val claimableAt: String = "", val cleanupAt: String = "",
    val assignedDevices: Int = 0, val activeDevices: Int = 0, val error: String = "",
) {
    val ready: Boolean get() = phase == "connected" && !pending
}
data class Relay(val hostname: String = "", val countryCode: String = "", val countryName: String = "", val cityName: String = "")
data class Catalog(val locations: List<Relay> = emptyList(), val fetchedAt: String = "", val stale: Boolean = false, val error: String = "")
data class CredentialPool(val available: Int = 0, val total: Int = 0)
data class CreateGroup(val name: String, val hostname: String)
data class ChangeLocation(val hostname: String)
data class Operation(
    val id: String = "", val kind: String = "", val groupId: String = "", val deviceId: String = "",
    val createdAt: String = "", val target: String = "", val phase: String = "", val error: String = "", val deadline: String = "", val remainingFlows: Int = 0,
) {
    val terminal: Boolean get() = phase == "completed" || phase == "failed"
}
data class CreatedGroup(val group: Group = Group(), val operation: Operation = Operation())
data class ApiErrorBody(val error: ApiErrorMessage = ApiErrorMessage())
data class ApiErrorMessage(val message: String = "Request failed")

interface VpnApiRoutes {
    @POST("auth/login") suspend fun login(@Body request: LoginRequest): Account
    @POST("auth/tokens") suspend fun issueToken(@Header("X-CSRF-Token") csrf: String, @Body request: TokenRequest): ApiToken
    @POST("auth/logout") suspend fun logout(@Header("X-CSRF-Token") csrf: String = "")
    @GET("auth/me") suspend fun me(): Account
    @GET("server") suspend fun server(): ServerInfo
    @GET("devices") suspend fun devices(): List<Device>
    @POST("devices") suspend fun register(@Body request: RegisterDevice): Device
    @PATCH("devices/{id}") suspend fun rename(@Path("id") id: String, @Body request: RenameDevice)
    @POST("devices/{id}/group") suspend fun move(@Path("id") id: String, @Body request: MoveDevice): Operation
    @POST("devices/{id}/connect") suspend fun connect(@Path("id") id: String, @Body request: ConnectDevice): Operation
    @POST("devices/{id}/disconnect") suspend fun disconnect(@Path("id") id: String): Operation
    @GET("groups") suspend fun groups(): List<Group>
    @GET("locations") suspend fun locations(): Catalog
    @GET("credential-pool") suspend fun pool(): CredentialPool
    @POST("groups") suspend fun createGroup(@Body request: CreateGroup): CreatedGroup
    @POST("groups/{id}/location") suspend fun changeLocation(@Path("id") id: String, @Body request: ChangeLocation): Operation
    @POST("groups/{id}/start") suspend fun start(@Path("id") id: String): Operation
    @POST("groups/{id}/stop") suspend fun stop(@Path("id") id: String): Operation
    @DELETE("groups/{id}") suspend fun delete(@Path("id") id: String): Operation
    @POST("groups/{id}/claim") suspend fun claim(@Path("id") id: String): Group
    @GET("operations") suspend fun operations(): List<Operation>
    @GET("operations/{id}") suspend fun operation(@Path("id") id: String): Operation
}
