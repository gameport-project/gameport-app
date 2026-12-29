package app.gameport.core.install

/**
 * The games whose APK carries a fingerprint check: the game hashes its own signing certificate and, when it does not match the published one, refuses to run or treats its
 * owner as someone without a licence. GamePort re-signs every patched APK, so this happens unless the hook gives the game back the original certificate (see
 * `app.gameport.hook.PackageManagerFacade`).
 *
 * A game listed here that has no original certificate recorded is sent back through [GameInstallRepository.repairMissingSignatures] at start, so a player whose install was
 * made before the certificate was kept is repaired without lifting a finger.
 */
object SignatureSensitiveGames {
    /**
     * - Vermillion (Steam appId 1608400). Reported on Quest 3 with alpha.30: `App.Controllers.SceneLoader.ApkFingerprintCheck -> FingerprintCheck.HashCheck -> [SceneLoader] Entitlement failed`.
     * - Sushi Ben (Steam appId 2419240). Seen on Pico 4 Ultra with 0.11.0: `UPlatformAgnosticFunctionLibrary::HectorDByrd` compares the hash code of the certificate it reads with
     *   GET_SIGNATURES. The game starts and plays, then calls its owner a pirate some 15 minutes later and opens its Steam store page.
     * - Sushi Ben Demo (Steam appId 2773840): its library holds the same function, which compares the hash code of the certificate with a fixed value. The message itself was not seen.
     */
    val APP_IDS: Set<Int> = setOf(1608400, 2419240, 2773840)
}
