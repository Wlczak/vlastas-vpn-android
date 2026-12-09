package cc.vlastas.vpn.updates

import com.google.gson.Gson
import com.google.gson.annotations.SerializedName
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

internal const val RELEASE_REPO = "Wlczak/vlastas-vpn-android"

internal data class ReleaseAsset(
    val name: String = "",
    @SerializedName("browser_download_url") val url: String = "",
    val size: Long = 0,
    val state: String = ""
)

internal data class GitHubRelease(
    @SerializedName("tag_name") val tag: String = "",
    val prerelease: Boolean = false,
    val draft: Boolean = false,
    val assets: List<ReleaseAsset> = emptyList()
) {
    // Match the universal APK produced by package-release.sh, never an arbitrary attachment.
    val apk: ReleaseAsset? get() = assets.singleOrNull {
        it.name == "vlastas-vpn-${tag.replace(Regex("[^A-Za-z0-9._-]"), "-")}.apk" && it.state == "uploaded"
    }
    val checksum: ReleaseAsset? get() = assets.singleOrNull { it.name == "${apk?.name}.sha256" && it.state == "uploaded" }
}

/** SemVer precedence, including numeric prerelease identifiers and ignoring build metadata. */
internal data class ReleaseVersion(val numbers: List<java.math.BigInteger>, val pre: List<String>) : Comparable<ReleaseVersion> {
    override fun compareTo(other: ReleaseVersion): Int {
        numbers.zip(other.numbers).forEach { (a, b) -> a.compareTo(b).let { if (it != 0) return it } }
        if (pre.isEmpty() || other.pre.isEmpty()) return when {
            pre == other.pre -> 0
            pre.isEmpty() -> 1
            else -> -1
        }
        pre.zip(other.pre).forEach { (a, b) ->
            val an = a.toBigIntegerOrNull(); val bn = b.toBigIntegerOrNull()
            val result = when {
                an != null && bn != null -> an.compareTo(bn)
                an != null -> -1
                bn != null -> 1
                else -> a.compareTo(b)
            }
            if (result != 0) return result
        }
        return pre.size.compareTo(other.pre.size)
    }
    companion object {
        fun parse(tag: String): ReleaseVersion? {
            val match = Regex("^v?(0|[1-9][0-9]*)\\.(0|[1-9][0-9]*)\\.(0|[1-9][0-9]*)(?:-([0-9A-Za-z-]+(?:\\.[0-9A-Za-z-]+)*))?(?:\\+[0-9A-Za-z-]+(?:\\.[0-9A-Za-z-]+)*)?$").matchEntire(tag) ?: return null
            val pre = match.groupValues[4].takeIf { it.isNotEmpty() }?.split('.') ?: emptyList()
            if (pre.any { it.all(Char::isDigit) && it.length > 1 && it.startsWith('0') }) return null
            return ReleaseVersion((1..3).map { match.groupValues[it].toBigInteger() }, pre)
        }
    }
}

internal fun selectUpdate(releases: List<GitHubRelease>, current: String, includePrereleases: Boolean): GitHubRelease? {
    val installed = ReleaseVersion.parse(current) ?: throw IOException("Installed version is not a supported release version: $current")
    return releases.filter { release ->
        val version = ReleaseVersion.parse(release.tag)
        !release.draft && (includePrereleases || (!release.prerelease && version?.pre?.isEmpty() == true)) &&
            version != null && version > installed && release.apk != null && release.checksum != null
    }.maxByOrNull { requireNotNull(ReleaseVersion.parse(it.tag)) }
}

internal class GitHubUpdates(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .followSslRedirects(false)
        .connectTimeout(20, TimeUnit.SECONDS).readTimeout(60, TimeUnit.SECONDS)
        .callTimeout(5, TimeUnit.MINUTES).build(),
    private val apiBase: String = "https://api.github.com"
) {
    fun check(current: String, includePrereleases: Boolean): GitHubRelease? {
        val releases = mutableListOf<GitHubRelease>()
        var page = 1
        do {
            val batch = client.newCall(Request.Builder()
                .url("$apiBase/repos/$RELEASE_REPO/releases?per_page=100&page=$page")
                .header("Accept", "application/vnd.github+json")
                .header("X-GitHub-Api-Version", "2026-03-10")
                .header("User-Agent", "Vlastas-VPN-Android").build()).execute().use { response ->
                if (!response.isSuccessful) throw IOException("GitHub update check failed (HTTP ${response.code}). Try again later.")
                Gson().fromJson(response.body?.string() ?: throw IOException("Empty GitHub response"), Array<GitHubRelease>::class.java).toList()
            }
            releases.addAll(batch)
            page++
        } while (batch.size == 100)
        return selectUpdate(releases, current, includePrereleases)
    }

    fun download(release: GitHubRelease, destination: File): File {
        val apk = requireNotNull(release.apk)
        val checksum = requireNotNull(release.checksum)
        val expected = getAsset(checksum).use { response ->
            val body = response.body ?: throw IOException("Empty checksum")
            val text = body.byteStream().use { input ->
                val bytes = ByteArray(4097)
                var length = 0
                while (length < bytes.size) {
                    val count = input.read(bytes, length, bytes.size - length)
                    if (count < 0) break
                    length += count
                }
                if (length > 4096) throw IOException("Invalid release checksum size")
                String(bytes, 0, length, Charsets.UTF_8)
            }
            val parts = text.trim().split(Regex("\\s+"), limit = 2)
            if (parts.size != 2 || parts[1].removePrefix("*") != apk.name || !parts[0].matches(Regex("[a-fA-F0-9]{64}"))) {
                throw IOException("Invalid release checksum")
            }
            parts[0]
        }
        destination.parentFile?.mkdirs()
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            var bytes = 0L
            getAsset(apk).use { response ->
                val body = response.body ?: throw IOException("Empty APK download")
                body.byteStream().use { input ->
                    destination.outputStream().use { output ->
                        val buffer = ByteArray(8192)
                        while (true) {
                            val count = input.read(buffer)
                            if (count < 0) break
                            bytes += count
                            if (bytes > apk.size || bytes > 200L * 1024 * 1024) throw IOException("APK download exceeds expected size")
                            digest.update(buffer, 0, count)
                            output.write(buffer, 0, count)
                        }
                    }
                }
            }
            val actual = digest.digest().joinToString("") { "%02x".format(it) }
            if (bytes != apk.size || !actual.equals(expected, ignoreCase = true)) throw IOException("APK checksum verification failed")
            return destination
        } catch (error: Exception) {
            destination.delete()
            throw error
        }
    }

    private fun getAsset(asset: ReleaseAsset): okhttp3.Response {
        require(asset.url.startsWith("https://github.com/$RELEASE_REPO/releases/download/")) { "Unexpected release download URL" }
        val response = client.newCall(Request.Builder().url(asset.url).build()).execute()
        if (!response.isSuccessful) {
            response.close()
            throw IOException("Release download failed (HTTP ${response.code})")
        }
        return response
    }
}
