package app.gameport.core.patch

import android.content.Context
import app.gameport.core.patch.patches.UnrealCompositorFadePatch
import app.gameport.core.patch.patches.AppLabelPatch
import app.gameport.core.patch.patches.CloudHookPatch
import app.gameport.core.patch.patches.PatchVersionPatch
import app.gameport.core.patch.patches.VersionCodePatch
import app.gameport.core.patch.patches.SteamShimPatch
import app.gameport.core.patch.patches.SteamFrameExtensionsPatch
import app.gameport.core.patch.patches.XrLayerPatch
import app.gameport.core.patch.patches.StorageTargetPatch
import app.gameport.core.patch.patches.MinSdkPatch
import app.gameport.core.patch.patches.UsesLibraryPatch
import app.gameport.core.patch.patches.MetaSupportedDevicesPatch
import app.gameport.core.patch.patches.AllFilesAccessPatch
import app.gameport.core.patch.patches.PicoDisguisePatch
import app.gameport.core.patch.patches.PicoMetadataPatch
import app.gameport.core.patch.patches.PicoStoreMarksPatch
import app.gameport.core.patch.patches.UnityMultiviewViewportsPatch
import app.gameport.core.patch.patches.UnityVertexInputDynamicStatePatch
import app.gameport.core.patch.patches.UnrealUnityPlayerStubPatch
import app.gameport.core.patch.patches.SteamFrameLoginPatch
import app.gameport.core.patch.patches.MetaLoaderStubPatch
import app.gameport.core.patch.patches.XrLoaderPatch
import app.gameport.core.patch.patches.UnrealTouchSticksPatch
import app.gameport.core.patch.patches.OvrPluginStandInPatch
import app.gameport.core.patch.patches.PassthroughFeaturePatch
import app.gameport.core.patch.patches.PackageRenamePatch
import app.gameport.core.patch.patches.VrGameActivityPatch
import app.gameport.core.patch.patches.VrLauncherPatch
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Patches a downloaded game so it runs as a Steam game under the signed-in account. */
@Singleton
class GamePatcher @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val keys = SigningKeyStore(File(context.filesDir, "patching/signing.p12"))
    private val engine = ApkPatchEngine(keys)

    /** Whether the installed [packageName] is signed with the key of this GamePort, and with it alone: nobody else can make such an app. */
    fun signedHere(packageName: String): Boolean = runCatching {
        val signers = context.packageManager.getPackageInfo(packageName, android.content.pm.PackageManager.GET_SIGNING_CERTIFICATES).signingInfo?.apkContentsSigners
        signers?.size == 1 && signers[0].toByteArray().contentEquals(keys.credentials().second.encoded)
    }.getOrDefault(false)

    suspend fun patch(
        input: File,
        output: File,
        patchContext: PatchContext,
        patches: List<ApkPatch> = PatchCatalog.recommended,
    ) = withContext(Dispatchers.IO) {
        engine.patch(
            input = input,
            output = output,
            patches = patches,
            context = patchContext.copy(patchVersion = PatchVersioning.current(context)),
            assets = PatchAssets(
                shim = BinarySource { context.assets.open(SHIM_ASSET) },
                threadKeys = BinarySource { context.assets.open(THREAD_KEYS_ASSET) },
                hookDex = BinarySource { context.assets.open(HOOK_ASSET) },
                xrLayer = BinarySource { context.assets.open(XR_LAYER_ASSET) },
                xrLoader = BinarySource { context.assets.open(XR_LOADER_ASSET) },
                ovrPlugin = BinarySource { context.assets.open(OVRPLUGIN_ASSET) },
                gamePortIcon = BinarySource { context.assets.open(GAMEPORT_ICON_ASSET) },
            ),
        )
    }

    private companion object {
        const val SHIM_ASSET = "shim/arm64-v8a/libsteamclient.so"
        const val THREAD_KEYS_ASSET = "shim/arm64-v8a/libgameport_keys.so"
        const val HOOK_ASSET = "hook/classes.dex"
        const val XR_LAYER_ASSET = "xrlayer/arm64-v8a/libXrApiLayer_gameport.so"
        const val XR_LOADER_ASSET = "xrloader/arm64-v8a/libopenxr_loader.so"
        const val OVRPLUGIN_ASSET = "ovrplugin/arm64-v8a/libOVRPlugin.so"
        const val GAMEPORT_ICON_ASSET = "branding/icon-512.png"
    }
}

/** Every patch GamePort knows, in the order they are applied. */
object PatchCatalog {
    val all: List<ApkPatch> = listOf(PackageRenamePatch, VrLauncherPatch, PicoMetadataPatch, PicoStoreMarksPatch, PicoDisguisePatch, MetaSupportedDevicesPatch, UnityMultiviewViewportsPatch, UnityVertexInputDynamicStatePatch, UnrealUnityPlayerStubPatch, UnrealTouchSticksPatch, UnrealCompositorFadePatch, VrGameActivityPatch, OvrPluginStandInPatch, PassthroughFeaturePatch, SteamShimPatch, CloudHookPatch, XrLayerPatch, SteamFrameExtensionsPatch, XrLoaderPatch, MetaLoaderStubPatch, StorageTargetPatch, AllFilesAccessPatch, MinSdkPatch, UsesLibraryPatch, SteamFrameLoginPatch, AppLabelPatch, VersionCodePatch, PatchVersionPatch)

    val recommended: List<ApkPatch> get() = all.filter { it.recommended }
}
