package cc.vlastas.vpn

import androidx.test.platform.app.InstrumentationRegistry
import cc.vlastas.vpn.data.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class SecureVaultTest {
    @Test fun identityAndTokenAreEncryptedAndSurviveReopening() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val file = File(context.noBackupFilesDir, "client-vault")
        // Instrumentation uses an isolated install, never a user's production identity.
        assertFalse("Use a fresh test installation", file.exists())
        val state = SavedState(
            Session("https://vpn.example", Account("u1", "alice"), ApiToken("t1", "token-secret", "2099-01-01T00:00:00Z")),
            listOf(Profile("https://vpn.example", "u1", Identity("private-secret", "public-key"))),
        )
        try {
            SecureVault(context).write(state)
            assertEquals(state, SecureVault(context).read())
            val backup = File(file.path + ".bak")
            assertTrue(file.renameTo(backup))
            assertEquals("AtomicFile backup must recover after an interrupted write", state, SecureVault(context).read())
            val bytes = file.readBytes().toString(Charsets.ISO_8859_1)
            assertFalse(bytes.contains("private-secret"))
            assertFalse(bytes.contains("token-secret"))
        } finally { file.delete(); File(file.path + ".bak").delete() }
    }
}
