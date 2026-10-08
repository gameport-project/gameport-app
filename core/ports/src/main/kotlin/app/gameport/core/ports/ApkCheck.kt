package app.gameport.core.ports

/** Why a downloaded APK was refused. */
enum class ApkProblem { UNREADABLE, WRONG_PACKAGE, WRONG_SIGNER, CORRUPT }

/**
 * What an APK must be to be installed from the catalog: the package the manifest names, signed by the certificate the manifest names, and, when
 * the release says what its SHA-256 is, exactly that file. Anything else is refused and nothing is installed.
 */
object ApkCheck {
    fun problem(
        expectedPackage: String,
        expectedSigner: String,
        actualPackage: String?,
        actualSigners: List<String>,
        expectedFileSha256: String?,
        actualFileSha256: String,
    ): ApkProblem? = when {
        actualPackage == null || actualSigners.isEmpty() -> ApkProblem.UNREADABLE
        expectedFileSha256 != null && !expectedFileSha256.equals(actualFileSha256, ignoreCase = true) -> ApkProblem.CORRUPT
        actualPackage != expectedPackage -> ApkProblem.WRONG_PACKAGE
        // Every certificate of the APK must be the expected one: an APK signed by more than one is not what the manifest vouched for.
        actualSigners.any { !it.equals(expectedSigner, ignoreCase = true) } -> ApkProblem.WRONG_SIGNER
        else -> null
    }
}
