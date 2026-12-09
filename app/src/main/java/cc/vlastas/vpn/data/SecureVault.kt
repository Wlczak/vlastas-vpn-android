package cc.vlastas.vpn.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

interface Vault {
    fun read(): SavedState
    fun write(state: SavedState)
}

data class Session(val origin: String, val account: Account, val token: ApiToken)
data class Identity(val privateKey: String, val publicKey: String, val deviceId: String = "", val registered: Boolean = false)
data class Profile(
    val origin: String, val accountId: String, val identity: Identity? = null,
    val pending: List<String> = emptyList(), val locationPreference: LocationPreference? = null,
)

data class LocationPreference(val country: String = "", val label: String = "", val hostname: String = "") {
    val title: String get() = when {
        hostname.isNotBlank() -> "$label · $hostname"
        label.isNotBlank() -> label
        else -> "Any location"
    }
}
data class SavedState(val session: Session? = null, val profiles: List<Profile> = emptyList(), val lastOrigin: String = "")

/** Entire payload is encrypted and written atomically, outside Android backup/transfer. */
class SecureVault(context: Context) : Vault {
    private val file = AtomicFile(File(context.noBackupFilesDir, "client-vault"))
    private val alias = "vlastas-client-vault"
    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(alias, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        }.generateKey()
    }
    @Synchronized override fun read(): SavedState {
        if (!file.baseFile.exists() && !File(file.baseFile.path + ".bak").exists()) return SavedState()
        val bytes = file.readFully()
        require(bytes.size > 12) { "Local identity storage is damaged; do not overwrite it" }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes.copyOfRange(0, 12)))
        return apiGson.fromJson(String(cipher.doFinal(bytes.copyOfRange(12, bytes.size)), Charsets.UTF_8), SavedState::class.java)
    }
    @Synchronized override fun write(state: SavedState) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val encrypted = cipher.iv + cipher.doFinal(apiGson.toJson(state).toByteArray(Charsets.UTF_8))
        val output = file.startWrite()
        try { output.write(encrypted); file.finishWrite(output) }
        catch (e: Exception) { file.failWrite(output); throw e }
    }
}
