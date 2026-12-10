package cc.vlastas.vpn.data

import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.RecordedRequest
import okhttp3.mockwebserver.SocketPolicy
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import retrofit2.HttpException

class MemoryVault(@Volatile var value: SavedState = SavedState()) : Vault {
    val writes = mutableListOf<SavedState>()
    override fun read() = value
    override fun write(state: SavedState) { value = state; writes += state }
}

class VpnRepositoryTest {
    private lateinit var server: MockWebServer
    private lateinit var vault: MemoryVault
    private lateinit var repository: VpnRepository
    private val account = Account("u1", "alice")
    private val token = ApiToken("t1", "personal-secret", "2099-01-01T00:00:00Z")
    private val identity = Identity("private-secret", "public-value", "d1", true)
    @Before fun setup() {
        server = MockWebServer().apply { start() }
        vault = MemoryVault()
        repository = VpnRepository(vault, ApiFactory { origin, token, cookies -> createApi(origin, token, cookies = cookies) })
    }
    @After fun cleanup() { server.shutdown() }
    private fun response(body: String, status: Int = 200) = server.enqueue(MockResponse().setResponseCode(status).setHeader("Content-Type", "application/json").setBody(body))
    private fun signedIn(identity: Identity? = this.identity) {
        val origin = server.url("/").toString().removeSuffix("/")
        vault.value = SavedState(Session(origin, account, token), listOf(Profile(origin, account.id, identity)))
    }
    private fun snapshotResponses(devices: String = "[]", groups: String = "[]", operations: String = "[]") {
        response("""{"id":"u1","username":"alice","role":"user"}""")
        response("""{"public_key":"server-public","public_endpoint":"vpn.example:51821","listen_port":51821,"client_network":"10.1.0.0/24","mtu":1420}""")
        response(devices); response(groups); response(operations)
    }

    @Test fun loginExchangesSessionForBearerAndDoesNotPersistPassword() = runBlocking {
        server.enqueue(MockResponse().setHeader("Set-Cookie", "vvpn_session=temporary; Path=/; HttpOnly")
            .setBody("""{"id":"u1","username":"alice","role":"user","csrf_token":"csrf"}"""))
        response("""{"id":"t1","token":"personal-secret","expires_at":"2099-01-01T00:00:00Z"}""", 201)
        response("", 204)
        repository.signIn(server.url("/").toString().removeSuffix("/"), "alice", "password-never-save")
        val login = server.takeRequest()
        assertEquals("/api/v1/auth/login", login.path)
        assertNull(login.getHeader("Authorization"))
        val issuance = server.takeRequest()
        assertEquals("csrf", issuance.getHeader("X-CSRF-Token"))
        assertEquals("vvpn_session=temporary", issuance.getHeader("Cookie"))
        assertEquals("/api/v1/auth/logout", server.takeRequest().path)
        assertEquals("personal-secret", repository.session()?.token?.token)
        assertEquals("", repository.session()?.account?.csrfToken)
        assertFalse(apiGson.toJson(vault.value).contains("password-never-save"))
        response("""{"id":"u1","username":"alice"}""")
        createApi(server.url("/").toString().removeSuffix("/"), token.token).me()
        val authenticated = server.takeRequest()
        assertEquals("Bearer personal-secret", authenticated.getHeader("Authorization"))
        assertNull(authenticated.getHeader("Cookie"))
    }

    @Test fun tokenIssuanceFailureLeavesNoPersistentLogin() = runBlocking {
        response("""{"id":"u1","username":"alice","csrf_token":"csrf"}""")
        response("""{"error":{"message":"unavailable"}}""", 503)
        response("", 204)
        try {
            repository.signIn(server.url("/").toString().removeSuffix("/"), "alice", "password")
            fail("Expected token issuance failure")
        } catch (_: HttpException) { }
        assertNull(repository.session())
        repeat(2) { server.takeRequest() }
        assertEquals("/api/v1/auth/logout", server.takeRequest().path)
    }

    @Test fun registrationReconcilesPublicKeyInsteadOfCreatingDuplicate() = runBlocking {
        signedIn(identity.copy(deviceId = "", registered = false))
        response("""[{"id":"d1","owner_id":"u1","public_key":"public-value","address":"10.1.0.2","group_id":"g1"}]""")
        repository.enroll("Phone")
        assertEquals("GET", server.takeRequest().method)
        assertEquals(1, server.requestCount)
        assertEquals("d1", repository.profile().identity?.deviceId)
        assertTrue(repository.profile().identity!!.registered)
    }

    @Test fun registrationSendsOnlyPublicKeyAndReusesPersistedPendingIdentity() = runBlocking {
        signedIn(identity.copy(deviceId = "", registered = false))
        response("[]")
        response("""{"id":"d2","owner_id":"u1","public_key":"public-value","address":"10.1.0.3"}""", 201)
        repository.enroll("My phone")
        server.takeRequest()
        val registration = server.takeRequest()
        assertEquals("POST", registration.method)
        val json = registration.body.readUtf8()
        assertTrue(json.contains("public-value"))
        assertFalse(json.contains("private"))
        assertFalse(json.contains("group_id"))
        assertEquals("private-secret", repository.profile().identity?.privateKey)
        assertEquals("d2", repository.profile().identity?.deviceId)
    }

    @Test fun revokedIdentityRequiresExplicitReplacement() = runBlocking {
        signedIn(); response("[]")
        try { repository.enroll("Phone"); fail("Must require re-enrollment") }
        catch (e: IllegalArgumentException) { assertTrue(e.message!!.contains("revoked")) }
        assertEquals(identity, repository.profile().identity)
        assertEquals(1, server.requestCount)
    }

    @Test fun mutationReturnsOperationAndDoesNotOptimisticallyChangeAssignment() = runBlocking {
        signedIn()
        response("""{"id":"o1","kind":"move","device_id":"d1","group_id":"g1","target":"g2","phase":"draining","remaining_flows":3}""", 202)
        val operation = repository.move("d1", "g2")
        assertFalse(operation.terminal)
        assertEquals("draining", operation.phase)
        assertEquals(listOf("o1"), repository.profile().pending)
        val request = server.takeRequest()
        assertEquals("/api/v1/devices/d1/group", request.path)
        assertEquals("""{"group_id":"g2"}""", request.body.readUtf8())
    }

    @Test fun automaticConnectSendsLocationAndTracksAssignment() = runBlocking {
        signedIn()
        response("""{"id":"o1","kind":"connect","device_id":"d1","target":"g2","phase":"waiting"}""", 202)
        val operation = repository.connect("d1", LocationPreference("au", "Australia"))
        assertEquals("g2", operation?.target)
        assertEquals(listOf("o1"), repository.profile().pending)
        val request = server.takeRequest()
        assertEquals("/api/v1/devices/d1/connect", request.path)
        assertEquals("""{"country":"au","hostname":""}""", request.body.readUtf8())
    }

    @Test fun automaticConnectOnlyFallsBackWhenRouteIsMissing() = runBlocking {
        signedIn()
        server.enqueue(MockResponse().setResponseCode(404).setBody("404 page not found"))
        assertNull(repository.connect("d1", LocationPreference()))
        response("""{"error":{"message":"device not found"}}""", 404)
        try {
            repository.connect("d1", LocationPreference())
            fail("A missing device should surface the backend error")
        } catch (error: HttpException) {
            assertEquals(404, error.code())
        }
        assertEquals(2, server.requestCount)
    }

    @Test fun refreshReconcilesMissingOperationsAndRevokedDevice() = runBlocking {
        signedIn()
        vault.value = vault.value.copy(profiles = listOf(repository.profile().copy(pending = listOf("lost-operation"))))
        snapshotResponses()
        val snapshot = repository.refresh()
        assertTrue(snapshot.enrollmentMissing)
        assertNull(snapshot.device)
        assertEquals("vpn.example:51821", snapshot.server.publicEndpoint)
        assertTrue(repository.profile().pending.isEmpty())
        assertEquals(5, server.requestCount)
    }

    @Test fun deviceMoveKeepsAddressAndIdentityAndDoesNotReplayPost() = runBlocking {
        signedIn()
        snapshotResponses(
            """[{"id":"d1","owner_id":"u1","public_key":"public-value","address":"10.1.0.2","group_id":"g2"}]""",
            """[{"id":"g2","name":"Australia","phase":"connected","pending":false}]""",
            """[{"id":"o1","kind":"move","phase":"completed"}]""",
        )
        val snapshot = repository.refresh()
        assertEquals("g2", snapshot.device?.groupId)
        assertEquals("10.1.0.2", snapshot.device?.address)
        assertEquals(identity, snapshot.identity)
        repeat(5) { assertEquals("GET", server.takeRequest().method) }
    }

    @Test fun signOutClearsOnlyAuthenticationAndRetainsEnrollment() = runBlocking {
        signedIn(); response("", 204)
        assertTrue(repository.signOut())
        assertNull(repository.session())
        assertEquals(identity, vault.value.profiles.single().identity)
    }

    @Test fun failedRemoteLogoutStillClearsLocalToken() = runBlocking {
        signedIn(); response("", 503)
        assertFalse(repository.signOut())
        assertNull(repository.session())
        assertEquals(identity, vault.value.profiles.single().identity)
    }

    @Test fun profilesAreIsolatedByBackendAndAccount() = runBlocking {
        signedIn()
        snapshotResponses()
        assertEquals(LocationPreference(), repository.refresh().preference)
        val preferred = LocationPreference("br", "Brazil", "br-sao-wg-005")
        repository.saveLocationPreference(preferred)
        snapshotResponses()
        assertEquals(preferred, repository.refresh().preference)
        assertEquals(identity, repository.profile().identity)
        val session = vault.value.session!!
        vault.value = vault.value.copy(session = session.copy(account = Account("u2", "bob")))
        assertNull(repository.profile().identity)
        assertNull(repository.profile().locationPreference)
        vault.value = vault.value.copy(session = session.copy(origin = "https://different.example"))
        assertNull(repository.profile().identity)
        assertNull(repository.profile().locationPreference)
        vault.value = vault.value.copy(session = session)
        assertEquals(preferred, repository.profile().locationPreference)
    }

    @Test fun transientRefreshFailureDoesNotEraseCredentialsOrEnrollment() = runBlocking {
        signedIn(); val before = vault.value
        response("", 503)
        try { repository.refresh(); fail("Expected backend failure") } catch (_: HttpException) { }
        assertEquals(before, vault.value)
    }

    @Test fun conflictIsNotReplayed() = runBlocking {
        signedIn(); response("""{"error":{"message":"another user's device is active"}}""", 409)
        try { repository.action("g1", "stop"); fail("Expected conflict") }
        catch (e: HttpException) {
            val failure = readableFailure(e) as ApiFailure
            assertEquals(409, failure.status)
            assertEquals("another user's device is active", failure.message)
        }
        assertEquals(1, server.requestCount)
        assertTrue(repository.profile().pending.isEmpty())
    }
    @Test fun lostRegistrationResponseRecoversAcrossRepositoryRestartWithoutAnotherPost() = runBlocking {
        signedIn(null)
        val registeredPublicKey = java.util.concurrent.atomic.AtomicReference<String>()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val pendingIdentity = vault.value.profiles.single().identity
                assertNotNull("Key must be persisted before any registration request", pendingIdentity)
                if (request.method == "POST") {
                    val body = request.body.readUtf8()
                    assertFalse(body.contains(pendingIdentity!!.privateKey))
                    registeredPublicKey.set(pendingIdentity.publicKey)
                    return MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AFTER_REQUEST)
                }
                val body = registeredPublicKey.get()?.let { key ->
                    """[{"id":"recovered","owner_id":"u1","public_key":"$key","address":"10.1.0.2"}]"""
                } ?: "[]"
                return MockResponse().setBody(body)
            }
        }
        try { repository.enroll("Phone"); fail("Response must be lost") } catch (_: java.io.IOException) { }
        val savedKey = vault.value.profiles.single().identity!!.privateKey
        val restarted = VpnRepository(vault, ApiFactory { origin, token, cookies -> createApi(origin, token, cookies = cookies) })
        restarted.enroll("Phone")
        assertEquals("recovered", restarted.profile().identity!!.deviceId)
        assertEquals(savedKey, restarted.profile().identity!!.privateKey)
        assertEquals(3, server.requestCount)
        val methods = List(3) { server.takeRequest().method }
        assertEquals(listOf("GET", "POST", "GET"), methods)
    }

    @Test fun groupCreationUsesAutomaticCredentialAllocationAndTracksStartup() = runBlocking {
        signedIn()
        response("""{"group":{"id":"g3","name":"Prague","owner_id":"u1","location":"cz-prg-wg-001"},"operation":{"id":"o3","group_id":"g3","kind":"create","phase":"starting"}}""", 202)
        val created = repository.create(" Prague ", "cz-prg-wg-001")
        assertEquals("g3", created.group.id)
        assertEquals(listOf("o3"), repository.profile().pending)
        val request = server.takeRequest()
        assertEquals("/api/v1/groups", request.path)
        val body = request.body.readUtf8()
        assertTrue(body.contains("Prague"))
        assertFalse(body.contains("credential_id"))
    }

}
