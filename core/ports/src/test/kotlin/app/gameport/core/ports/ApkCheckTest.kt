package app.gameport.core.ports

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ApkCheckTest {
    private val signer = "b".repeat(64)
    private val file = "c".repeat(64)

    private fun check(
        pkg: String? = "com.example.port",
        signers: List<String> = listOf(signer),
        expectedFile: String? = file,
        actualFile: String = file,
    ) = ApkCheck.problem("com.example.port", signer, pkg, signers, expectedFile, actualFile)

    @Test
    fun `the right package signed by the right certificate is accepted`() {
        assertNull(check())
        assertNull("a fingerprint in capitals is the same", check(signers = listOf(signer.uppercase())))
    }

    @Test
    fun `an APK that cannot be read is refused`() {
        assertEquals(ApkProblem.UNREADABLE, check(pkg = null))
        assertEquals(ApkProblem.UNREADABLE, check(signers = emptyList()))
    }

    @Test
    fun `another package or another certificate is refused`() {
        assertEquals(ApkProblem.WRONG_PACKAGE, check(pkg = "com.other.app"))
        assertEquals(ApkProblem.WRONG_SIGNER, check(signers = listOf("d".repeat(64))))
        assertEquals("one wrong certificate among the right one", ApkProblem.WRONG_SIGNER, check(signers = listOf(signer, "d".repeat(64))))
    }

    @Test
    fun `a file that is not the one the release announced is refused, and no announcement is no check`() {
        assertEquals(ApkProblem.CORRUPT, check(actualFile = "e".repeat(64)))
        assertNull(check(expectedFile = null, actualFile = "e".repeat(64)))
    }
}
