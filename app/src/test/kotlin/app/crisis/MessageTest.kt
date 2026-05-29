package app.crisis.feature.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MessageTest {

    @Test fun userRoleVsAssistant() {
        val user = Message(Role.User, "hi")
        val assistant = Message(Role.Assistant, "hello")
        assertEquals(Role.User, user.role)
        assertEquals(Role.Assistant, assistant.role)
    }

    @Test fun inProgressDefaultsFalse() {
        val m = Message(Role.Assistant, "")
        assertTrue(!m.inProgress)
    }

    @Test fun inProgressOptIn() {
        val m = Message(Role.Assistant, "", inProgress = true)
        assertTrue(m.inProgress)
    }
}
