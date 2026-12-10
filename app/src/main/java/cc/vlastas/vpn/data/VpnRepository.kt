package cc.vlastas.vpn.data

import com.wireguard.crypto.KeyPair
import kotlinx.coroutines.CancellationException
import okhttp3.CookieJar
import java.time.Instant

fun interface ApiFactory {
    fun create(origin: String, token: String, cookies: CookieJar): VpnApiRoutes
}

data class Snapshot(
    val account: Account, val server: ServerInfo, val device: Device?, val groups: List<Group>,
    val operations: List<Operation>, val identity: Identity?, val enrollmentMissing: Boolean,
    val preference: LocationPreference = LocationPreference(),
)

class VpnRepository(private val vault: Vault, private val factory: ApiFactory) {
    fun saved() = vault.read()
    fun session() = saved().session
    private fun api(session: Session = requireNotNull(session()) { "Sign in first" }) =
        factory.create(session.origin, session.token.token, CookieJar.NO_COOKIES)

    fun profile(session: Session = requireNotNull(session())): Profile = saved().profiles.firstOrNull {
        it.origin == session.origin && it.accountId == session.account.id
    } ?: Profile(session.origin, session.account.id)

    private fun saveProfile(profile: Profile) {
        val state = saved()
        vault.write(state.copy(profiles = state.profiles.filterNot { it.origin == profile.origin && it.accountId == profile.accountId } + profile))
    }

    suspend fun signIn(origin: String, username: String, password: String) {
        val temporary = factory.create(origin, "", SessionCookies())
        val account = temporary.login(LoginRequest(username, password))
        var issued: ApiToken? = null
        try {
            issued = temporary.issueToken(account.csrfToken, TokenRequest("Android companion"))
            require(issued.token.isNotBlank()) { "Backend did not return an API token" }
            val state = saved()
            vault.write(state.copy(session = Session(origin, account.copy(csrfToken = ""), issued), lastOrigin = origin))
        } catch (e: Exception) {
            // If persistence fails after issuance, revoke using the new token without logging it.
            issued?.let { token ->
                try { factory.create(origin, token.token, CookieJar.NO_COOKIES).logout() }
                catch (_: Exception) { /* Remote token can be revoked in the web UI. */ }
            }
            throw e
        } finally {
            try { temporary.logout(account.csrfToken) }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { /* The temporary session has a bounded server lifetime. */ }
        }
    }

    suspend fun signOut(): Boolean {
        var revoked = false
        try { if (session() != null) { api().logout(); revoked = true } }
        catch (e: CancellationException) { throw e }
        catch (_: Exception) { /* Local sign-out must still work offline. */ }
        val state = saved()
        vault.write(state.copy(session = null))
        return revoked
    }

    suspend fun refresh(): Snapshot {
        val session = requireNotNull(session()) { "Sign in first" }
        if (Instant.parse(session.token.expiresAt).isBefore(Instant.now())) throw ApiFailure(401, "Your API token expired; sign in again")
        val api = api(session)
        val account = api.me()
        require(account.id == session.account.id) { "Backend account identity changed; sign out and reconnect" }
        val server = api.server()
        val devices = api.devices()
        val groups = api.groups()
        val profile = profile(session)
        val identity = profile.identity
        val device = identity?.let { key -> devices.firstOrNull { it.publicKey == key.publicKey && it.ownerId == account.id } }
        if (device != null && (!identity.registered || identity.deviceId != device.id)) {
            saveProfile(profile.copy(identity = identity.copy(deviceId = device.id, registered = true)))
        }
        // Listing reconciles uncertain responses and operations started elsewhere; never resubmit a mutation.
        val operations = api.operations()
        val ids = operations.filterNot { it.terminal }.map { it.id }
        saveProfile(profile(session).copy(pending = ids))
        return Snapshot(account, server, device, groups, operations, profile(session).identity,
            identity?.registered == true && device == null, profile.locationPreference ?: LocationPreference())
    }

    suspend fun enroll(name: String, replace: Boolean = false) {
        require(name.isNotBlank()) { "Enter a device name" }
        val current = profile()
        var identity = current.identity
        if (replace || identity == null) {
            val pair = KeyPair()
            identity = Identity(pair.privateKey.toBase64(), pair.publicKey.toBase64())
            saveProfile(current.copy(identity = identity)) // Commit before any registration request.
        }
        val api = api()
        val existing = api.devices().firstOrNull { it.publicKey == identity.publicKey && it.ownerId == session()?.account?.id }
        if (existing != null) {
            saveProfile(profile().copy(identity = identity.copy(deviceId = existing.id, registered = true)))
            return
        }
        require(!identity.registered) { "This registration was revoked. Explicitly re-enroll this phone to create a new identity." }
        val device = api.register(RegisterDevice(name.trim(), identity.publicKey))
        saveProfile(profile().copy(identity = identity.copy(deviceId = device.id, registered = true)))
    }

    private fun remember(operation: Operation): Operation {
        require(operation.id.isNotBlank()) { "Backend omitted the operation ID; refresh before retrying" }
        val profile = profile()
        saveProfile(profile.copy(pending = (profile.pending + operation.id).distinct()))
        return operation
    }
    suspend fun move(deviceId: String, groupId: String) = remember(api().move(deviceId, MoveDevice(groupId)))
    suspend fun connect(deviceId: String, preference: LocationPreference): Operation? {
        val operation = try {
            api().connect(deviceId, ConnectDevice(preference.country, preference.hostname))
        } catch (error: retrofit2.HttpException) {
            // A plain 404 means the route is absent. JSON 404s identify missing resources.
            if (error.code() == 404 && error.response()?.errorBody()?.contentType()?.subtype != "json") return null
            throw error
        }
        return remember(operation)
    }

    suspend fun detachOnDisconnect(): Operation? {
        val identity = profile().identity ?: return null
        val api = api()
        val accountId = session()?.account?.id
        val device = api.devices().firstOrNull {
            it.publicKey == identity.publicKey && it.ownerId == accountId && it.groupId.isNotBlank()
        } ?: return null
        val operation = try {
            api.disconnect(device.id)
        } catch (error: retrofit2.HttpException) {
            if (error.code() != 404) throw error
            // Older servers can detach this phone and let their idle cleanup release the group.
            api.move(device.id, MoveDevice(""))
        }
        return remember(operation)
    }
    suspend fun catalog() = api().locations()
    fun saveLocationPreference(preference: LocationPreference) = saveProfile(profile().copy(locationPreference = preference))
    suspend fun operation(id: String) = api().operation(id)
    suspend fun pool() = api().pool()
    suspend fun create(name: String, hostname: String): CreatedGroup {
        val result = api().createGroup(CreateGroup(name.trim(), hostname))
        remember(result.operation)
        return result
    }
    suspend fun action(groupId: String, action: String, hostname: String = ""): Operation = remember(when (action) {
        "location" -> api().changeLocation(groupId, ChangeLocation(hostname))
        "start" -> api().start(groupId)
        "stop" -> api().stop(groupId)
        "delete" -> api().delete(groupId)
        else -> throw IllegalArgumentException("Unknown connection action")
    })
    suspend fun claim(groupId: String) { api().claim(groupId) }
    suspend fun rename(deviceId: String, name: String) { api().rename(deviceId, RenameDevice(name.trim())) }
}
