package cc.vlastas.vpn.updates

import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException

class GitHubUpdatesTest {
    private fun release(tag: String, prerelease: Boolean = false, draft: Boolean = false): GitHubRelease {
        val name = "vlastas-vpn-$tag.apk"
        return GitHubRelease(tag, prerelease, draft, listOf(
            ReleaseAsset(name, "https://github.com/$RELEASE_REPO/releases/download/$tag/$name", 12, "uploaded"),
            ReleaseAsset("$name.sha256", "https://github.com/$RELEASE_REPO/releases/download/$tag/$name.sha256", 100, "uploaded")
        ))
    }

    @Test fun stableIsDefaultAndPrereleasesAreOptIn() {
        val stable = release("v1.1.0")
        val beta = release("v1.2.0-beta.1", prerelease = true)
        val releases = listOf(beta, stable, release("v2.0.0", draft = true))
        assertEquals(stable, selectUpdate(releases, "v1.0.0", false))
        assertEquals(beta, selectUpdate(releases, "v1.0.0", true))
        // A semver prerelease is excluded even when GitHub's prerelease flag is missing.
        assertNull(selectUpdate(listOf(release("v3.0.0-beta.1")), "v1.0.0", false))
    }

    @Test fun versionsUseSemverPrecedenceAndNeverOfferDowngrades() {
        val tags = listOf("v1.0.0-alpha", "v1.0.0-alpha.1", "v1.0.0-alpha.beta", "v1.0.0-beta", "v1.0.0-beta.2", "v1.0.0-beta.11", "v1.0.0-rc.1", "v1.0.0")
        tags.zipWithNext().forEach { (a, b) -> assertTrue(ReleaseVersion.parse(a)!! < ReleaseVersion.parse(b)!!) }
        assertTrue(ReleaseVersion.parse("v1.10.0")!! > ReleaseVersion.parse("v1.9.9")!!)
        assertEquals(ReleaseVersion.parse("1.0.0+build.2"), ReleaseVersion.parse("v1.0.0"))
        assertNull(selectUpdate(listOf(release("v1.0.0")), "v1.0.0", true))
        assertNull(selectUpdate(listOf(release("v1.0.0")), "v2.0.0-beta.1", false))
        assertEquals("v2.0.0", selectUpdate(listOf(release("v2.0.0")), "v2.0.0-beta.1", false)?.tag)
        listOf("v01.0.0", "v1.0", "nightly", "v1.0.0-beta.01").forEach { assertNull(ReleaseVersion.parse(it)) }
    }

    @Test fun skipsIncompleteUnsignedOrUnrelatedAttachments() {
        val stable = release("v1.1.0")
        val pending = release("v1.2.0").copy(assets = emptyList())
        val unsigned = release("v1.3.0").let { it.copy(assets = it.assets.take(1)) }
        val unrelated = release("v1.4.0").let { it.copy(assets = it.assets.map { asset -> asset.copy(name = "other-${asset.name}") }) }
        val uploading = release("v1.5.0").let { it.copy(assets = it.assets.map { asset -> asset.copy(state = "new") }) }
        assertEquals(stable, selectUpdate(listOf(pending, unsigned, unrelated, uploading, stable), "v1.0.0", true))
    }

    @Test fun followsReleasePaginationAndSetsApiHeaders() {
        MockWebServer().use { server ->
            val gson = com.google.gson.Gson()
            server.enqueue(MockResponse().setBody(gson.toJson(List(100) { release("v0.1.0") })))
            server.enqueue(MockResponse().setBody(gson.toJson(listOf(release("v1.2.0")))))
            val api = GitHubUpdates(OkHttpClient(), server.url("/").toString().trimEnd('/'))
            assertEquals("v1.2.0", api.check("v1.0.0", false)?.tag)
            val first = server.takeRequest()
            assertEquals("/repos/$RELEASE_REPO/releases?per_page=100&page=1", first.path)
            assertEquals("application/vnd.github+json", first.getHeader("Accept"))
            assertEquals("/repos/$RELEASE_REPO/releases?per_page=100&page=2", server.takeRequest().path)
        }
    }

    @Test fun reportsRateLimitsInsteadOfClaimingTheAppIsCurrent() {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setResponseCode(403).setBody("{}"))
            val api = GitHubUpdates(OkHttpClient(), server.url("/").toString().trimEnd('/'))
            try {
                api.check("v1.0.0", false)
                fail("Expected a failed check")
            } catch (error: IOException) { assertTrue(error.message!!.contains("403")) }
        }
    }

    private fun assetClient(apk: String, checksum: String) = OkHttpClient.Builder().addInterceptor { chain ->
        Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK")
            .body((if (chain.request().url.encodedPath.endsWith(".sha256")) checksum else apk).toResponseBody()).build()
    }.build()

    @Test fun downloadChecksHashAndSizeAndDeletesRejectedFiles() {
        val release = release("v1.1.0").let { it.copy(assets = it.assets.map { asset ->
            if (asset.name.endsWith(".apk")) asset.copy(size = 5) else asset
        }) }
        val hash = "2cf24dba5fb0a30e26e83b2ac5b9e29e1b161e5c1fa7425e73043362938b9824"
        val checksum = "$hash  ${release.apk!!.name}\n"
        val directory = java.nio.file.Files.createTempDirectory("update-test").toFile()
        val file = java.io.File(directory, "update.apk")
        try {
            GitHubUpdates(assetClient("hello", checksum)).download(release, file)
            assertEquals("hello", file.readText())
            listOf("jello", "truncated", "hi").forEach { content ->
                try {
                    GitHubUpdates(assetClient(content, checksum)).download(release, file)
                    fail("Must reject corrupt or incorrectly sized downloads")
                } catch (_: IOException) { assertFalse(file.exists()) }
            }
        } finally { directory.deleteRecursively() }
    }

    @Test fun rejectsChecksumForAnotherAssetAndUnexpectedDownloadHosts() {
        val release = release("v1.1.0")
        val directory = java.nio.file.Files.createTempDirectory("update-test").toFile()
        val file = java.io.File(directory, "update.apk")
        try {
            try {
                GitHubUpdates(assetClient("hello", "${"0".repeat(64)}  other.apk")).download(release, file)
                fail("Must reject checksum for another asset")
            } catch (_: IOException) { assertFalse(file.exists()) }
            val untrusted = release.copy(assets = release.assets.map { it.copy(url = "https://example.com/${it.name}") })
            try {
                GitHubUpdates().download(untrusted, file)
                fail("Must reject downloads outside the release repository")
            } catch (_: IllegalArgumentException) { assertFalse(file.exists()) }
        } finally { directory.deleteRecursively() }
    }

}
