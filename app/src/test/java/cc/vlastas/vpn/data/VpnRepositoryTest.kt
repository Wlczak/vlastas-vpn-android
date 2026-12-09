package cc.vlastas.vpn.data

import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import retrofit2.HttpException

class MemoryVault(var value: SavedState = SavedState()) : Vault {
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

    @Test fun profilesAreIsolatedByBackendAndAccount() {
        signedIn()
        val original = repository.profile()
        vault.value = vault.value.copy(session = vault.value.session!!.copy(account = Account("u2", "bob")))
        assertNull(repository.profile().identity)
        vault.value = vault.value.copy(session = vault.value.session!!.copy(origin = "https://different.example", account = account))
        assertNull(repository.profile().identity)
        assertEquals(identity, original.identity)
    }

    @Test fun transientRefreshFailureDoesNotEraseCredentialsOrEnrollment() = runBlocking {
        signedIn(); val before = vault.value
        response("", 503)
        try { repository.refresh(); fail("Expected backend failure") } catch (_: HttpException) { }
        assertEquals(before, vault.value)
    }


}
