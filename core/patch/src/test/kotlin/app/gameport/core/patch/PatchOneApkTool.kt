package app.gameport.core.patch

import java.io.File
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * Development tool, not a test: patches one APK with the current patcher and writes the result where it is asked, the way GamePort would when it
 * re-patches a game it did not download itself. Skipped unless the environment says what to patch:
 *
 *   GAMEPORT_TOOL_INPUT, GAMEPORT_TOOL_OUTPUT, GAMEPORT_TOOL_KEY (a p12 to sign with), GAMEPORT_TOOL_ACHIEVEMENTS, GAMEPORT_TOOL_EARNED,
 *   and the game's own values: GAMEPORT_TOOL_APPID, GAMEPORT_TOOL_NAME, GAMEPORT_TOOL_STEAMID, GAMEPORT_TOOL_PERSONA, GAMEPORT_TOOL_RENAMED,
 *   GAMEPORT_TOOL_OWNER, GAMEPORT_TOOL_PATCHVERSION, GAMEPORT_TOOL_FAMILY, GAMEPORT_TOOL_SDK, GAMEPORT_TOOL_VERSIONCODE.
 *
 * It is the values GamePort had on the device the game came from that must be given here: the game's shim bakes the account, the achievements and
 * the patch version into the APK, and a wrong one makes the game log in as nobody or show as out of date.
 */
class PatchOneApkTool {
    private val assets = File("src/main/assets")

    @Test
    fun patch() {
        val env = System.getenv()
        val input = env["GAMEPORT_TOOL_INPUT"]?.let(::File)
        val output = env["GAMEPORT_TOOL_OUTPUT"]?.let(::File)
        val key = env["GAMEPORT_TOOL_KEY"]?.let(::File)
        assumeTrue("set GAMEPORT_TOOL_INPUT, GAMEPORT_TOOL_OUTPUT and GAMEPORT_TOOL_KEY", input != null && output != null && key != null)

        ApkPatchEngine(SigningKeyStore(key!!)).patch(
            input = input!!,
            output = output!!,
            patches = PatchCatalog.recommended,
            context = PatchContext(
                steamAppId = env.getValue("GAMEPORT_TOOL_APPID").toInt(),
                steamId = env.getValue("GAMEPORT_TOOL_STEAMID").toLong(),
                personaName = env.getValue("GAMEPORT_TOOL_PERSONA"),
                isVr = true,
                gameName = env["GAMEPORT_TOOL_NAME"],
                installedVersionCode = env["GAMEPORT_TOOL_VERSIONCODE"]?.toLong(),
                // The game's large files are named after its version code: it must keep it.
                keepVersionCode = true,
                hasExpansionFiles = true,
                deviceFamily = env["GAMEPORT_TOOL_FAMILY"],
                deviceSdk = env["GAMEPORT_TOOL_SDK"]?.toInt(),
                renamedPackage = env["GAMEPORT_TOOL_RENAMED"],
                owner = env.getValue("GAMEPORT_TOOL_OWNER"),
                patchVersion = env["GAMEPORT_TOOL_PATCHVERSION"]?.toInt() ?: PatchVersioning.GENERATION * 1_000,
                achievementDefinitions = env["GAMEPORT_TOOL_ACHIEVEMENTS"]?.let { File(it).readText() },
                achievementsEarned = env["GAMEPORT_TOOL_EARNED"]?.let { File(it).readText() },
                // The library knew no DLC for this game: the shim keeps saying every DLC is there.
                ownedDlc = emptyList(),
                missingDlc = emptyList(),
            ),
            assets = PatchAssets(
                shim = BinarySource { File(assets, "shim/arm64-v8a/libsteamclient.so").inputStream() },
                threadKeys = BinarySource { File(assets, "shim/arm64-v8a/libgameport_keys.so").inputStream() },
                hookDex = BinarySource { File(assets, "hook/classes.dex").inputStream() },
                xrLayer = BinarySource { File(assets, "xrlayer/arm64-v8a/libXrApiLayer_gameport.so").inputStream() },
                xrLoader = BinarySource { File(assets, "xrloader/arm64-v8a/libopenxr_loader.so").inputStream() },
                ovrPlugin = BinarySource { File(assets, "ovrplugin/arm64-v8a/libOVRPlugin.so").inputStream() },
                gamePortIcon = BinarySource { File(assets, "branding/icon-512.png").inputStream() },
            ),
        )
        println("PATCHED ${output!!.length()} bytes -> $output")
    }
}
