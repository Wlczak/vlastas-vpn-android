package cc.vlastas.vpn

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import cc.vlastas.vpn.data.Group
import cc.vlastas.vpn.ui.components.GroupCard
import cc.vlastas.vpn.ui.components.SignInPanel
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class ClientUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun signInRequiresInputsAndClearsPasswordAfterSubmission() {
        var submitted: Triple<String, String, String>? = null
        compose.setContent { MaterialTheme { Column { SignInPanel("", "", true) { url, user, password -> submitted = Triple(url, user, password) } } } }
        compose.onNode(hasText("Sign in") and hasClickAction()).assertIsNotEnabled()
        compose.onNodeWithText("Backend URL").performTextInput("https://vpn.example")
        compose.onNodeWithText("Username").performTextInput("alice")
        compose.onNodeWithText("Password").performTextInput("password12345")
        compose.onNode(hasText("Sign in") and hasClickAction()).performClick()
        compose.runOnIdle { assertEquals(Triple("https://vpn.example", "alice", "password12345"), submitted) }
        compose.onNode(hasText("Sign in") and hasClickAction()).assertIsNotEnabled()
    }

    @Test fun startingGroupCannotBeJoinedAndNonOwnerCannotManageIt() {
        compose.setContent { MaterialTheme {
            GroupCard(Group(id = "g1", ownerId = "other", name = "Prague", phase = "starting"), "me", false, false, true, true, {}, {}, {})
        } }
        compose.onNodeWithText("Join").assertIsNotEnabled()
        compose.onNodeWithText("Change location").assertDoesNotExist()
        compose.onNodeWithText("Delete").assertDoesNotExist()
    }
}
