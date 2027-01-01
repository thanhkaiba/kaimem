package io.github.thanhkaiba.kaimem

import io.github.thanhkaiba.kaimem.data.AppSettings
import io.github.thanhkaiba.kaimem.data.Credential
import io.github.thanhkaiba.kaimem.data.Vault
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** What the app makes of the key or token the person pastes. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ConnectionTest {
    /** The phone's keystore does not exist on the machine running the tests. */
    private object Reversed : Vault {
        override fun encrypt(plain: String) = plain.reversed()
        override fun decrypt(stored: String) = stored.reversed()
    }

    private var installed = false
    private val settings = AppSettings(RuntimeEnvironment.getApplication(), Reversed) { installed }

    @Test
    fun `nothing pasted is no connection`() {
        assertEquals(Credential.NONE, settings.state.value.credential)
        assertFalse(settings.state.value.aiReady)
        assertNull(settings.apiKey())
    }

    @Test
    fun `an API key is enough on its own`() {
        settings.setApiKey("  sk-ant-api03-made-up  ")
        assertEquals(Credential.API_KEY, settings.state.value.credential)
        assertTrue(settings.state.value.aiReady)
        assertEquals("sk-ant-api03-made-up", settings.apiKey())

        settings.setApiKey(null)
        assertEquals(Credential.NONE, settings.state.value.credential)
    }

    @Test
    fun `a Claude Code token also needs Claude Code on the phone`() {
        settings.setApiKey("sk-ant-oat01-made-up")
        assertEquals(Credential.CLAUDE_CODE, settings.state.value.credential)
        assertFalse(settings.state.value.aiReady)

        // The download finishes.
        installed = true
        settings.refresh()
        assertTrue(settings.state.value.aiReady)

        // Replacing the token with a key is told apart again.
        settings.setApiKey("sk-ant-api03-made-up")
        assertEquals(Credential.API_KEY, settings.state.value.credential)
    }
}
