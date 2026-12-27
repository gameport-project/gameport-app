package app.gameport.core.install

/**
 * The games whose APK carries a fingerprint check: the game hashes its own signing certificate at start and refuses to run when it does not match the published one. GamePort
 * re-signs every patched APK, so the game stops with an entitlement failure unless the hook gives it back the original certificate (see
 * `app.gameport.hook.PackageManagerFacade`).
 *
 * A game listed here that has no original certificate recorded is sent back through [GameInstallRepository.repairMissingSignatures] at start, so a player whose install was
 * made before the certificate was kept is repaired without lifting a finger.
 */
object SignatureSensitiveGames {
    /** Vermillion (Steam appId 1608400). Reported on Quest 3 with alpha.30: `App.Controllers.SceneLoader.ApkFingerprintCheck -> FingerprintCheck.HashCheck -> [SceneLoader] Entitlement failed`. */
    val APP_IDS: Set<Int> = setOf(1608400)
}
