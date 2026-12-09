package cc.vlastas.vpn.updates

import android.app.Application
import android.content.pm.PackageManager
import androidx.core.content.edit
import androidx.core.content.pm.PackageInfoCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import cc.vlastas.vpn.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

internal data class UpdateState(
    val includePrereleases: Boolean = false,
    val busy: Boolean = false,
    val available: GitHubRelease? = null,
    val ready: File? = null,
    val message: String? = null
)

internal class UpdateViewModel(application: Application) : AndroidViewModel(application) {
    private val preferences = application.getSharedPreferences("app_updates", 0)
    private val updates = GitHubUpdates()
    private val mutableState = MutableStateFlow(UpdateState(includePrereleases = preferences.getBoolean("include_prereleases", false)))
    val state = mutableState.asStateFlow()
    private var lastAttempt = 0L

    fun setIncludePrereleases(value: Boolean) {
        if (state.value.busy || value == state.value.includePrereleases) return
        preferences.edit { putBoolean("include_prereleases", value) }
        mutableState.value = UpdateState(includePrereleases = value)
        check()
    }

    fun checkAutomatically() {
        // Retry on a later foreground entry, without polling or waking a sleeping phone.
        if (android.os.SystemClock.elapsedRealtime() - lastAttempt >= 6 * 60 * 60 * 1000L || lastAttempt == 0L) check()
    }

    fun check() {
        if (state.value.busy) return
        lastAttempt = android.os.SystemClock.elapsedRealtime()
        mutableState.value = state.value.copy(busy = true, message = "Checking GitHub releases…")
        val includePrereleases = state.value.includePrereleases
        viewModelScope.launch {
            try {
                val release = withContext(Dispatchers.IO) { updates.check(BuildConfig.VERSION_NAME, includePrereleases) }
                mutableState.value = state.value.copy(busy = false, available = release, ready = null,
                    message = if (release == null) "No newer downloadable release is available." else "${release.tag} is available.")
            } catch (error: CancellationException) { throw error }
            catch (error: Exception) {
                mutableState.value = state.value.copy(busy = false, message = error.message ?: "Unable to check for updates.")
            }
        }
    }

    fun download() {
        val release = state.value.available ?: return
        if (state.value.busy) return
        mutableState.value = state.value.copy(busy = true, ready = null, message = "Downloading and verifying ${release.tag}…")
        viewModelScope.launch {
            try {
                val file = withContext(Dispatchers.IO) {
                    val destination = File(getApplication<Application>().cacheDir, "updates/update.apk")
                    updates.download(release, destination)
                    try { verifyPackage(destination, release.tag) }
                    catch (error: Exception) { destination.delete(); throw error }
                    destination
                }
                mutableState.value = state.value.copy(busy = false, ready = file, message = "Update verified. Tap Install update to continue.")
            } catch (error: CancellationException) { throw error }
            catch (error: Exception) {
                mutableState.value = state.value.copy(busy = false, message = error.message ?: "Unable to download update.")
            }
        }
    }

    @Suppress("DEPRECATION") // GET_SIGNATURES also supports the app's Android 8 minimum.
    private fun verifyPackage(file: File, tag: String) {
        val context = getApplication<Application>()
        val manager = context.packageManager
        val archive = manager.getPackageArchiveInfo(file.absolutePath, PackageManager.GET_SIGNATURES)
            ?: error("Downloaded file is not a valid APK.")
        val installed = manager.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES)
        require(archive.packageName == context.packageName && archive.versionName == tag) { "APK does not match this app and release." }
        require(PackageInfoCompat.getLongVersionCode(archive) > PackageInfoCompat.getLongVersionCode(installed)) {
            "This APK cannot upgrade the installed version. Its version code must be higher."
        }
        val expected = installed.signatures?.toSet().orEmpty()
        require(expected.isNotEmpty() && archive.signatures?.toSet() == expected) {
            "Update signing identity does not match this installation. Install the signed GitHub release first if using a debug build."
        }
    }

    fun reportInstallError(message: String) { mutableState.value = state.value.copy(message = message) }
}
