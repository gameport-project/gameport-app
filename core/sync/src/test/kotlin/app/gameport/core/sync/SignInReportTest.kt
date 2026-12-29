package app.gameport.core.sync

import java.util.zip.ZipInputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SignInReportTest {
    private fun read(zip: ByteArray) = ZipInputStream(zip.inputStream()).use { assertEquals("sign-in.txt", it.nextEntry!!.name); it.readBytes().decodeToString() }

    @Test
    fun `the steps come through as they were written`() {
        val steps = listOf(
            "2026-01-02 12:34:56.789 sign-in with a name and a password",
            "2026-01-02 12:34:56.789 Steam asks for: DeviceConfirmation, DeviceCode, a look every 5.0 s",
            "2026-01-02 12:34:56.789 log on: InvalidPassword, Invalid",
            "2026-01-02 12:34:56.789 no answer from Steam (1 in a row, ServiceUnavailable, connection lost)",
            "2026-01-02 12:34:56.789 a code was given: 5 characters typed, 5 sent, 31 s after it was asked for",
            "2026-01-02 12:34:56.789 the sign-in was accepted, but Steam gave no token",
            "2026-01-02 12:34:56.789 failed after Steam accepted it: AuthenticationException, InvalidPassword, NOT_FINISHED",
        ).joinToString("\n")
        val text = read(signInZip(steps, "network: Wi-Fi"))
        assertTrue(text, steps in text)
        assertTrue(text.startsWith("network: Wi-Fi\n"))
    }

    @Test
    fun `what would tell the player is taken out all the same`() {
        val text = read(signInZip("someone@mail.example 7656119" + "0123456789", ""))
        assertFalse("mail.example" in text)
        assertFalse("0123456789" in text)
    }
}
