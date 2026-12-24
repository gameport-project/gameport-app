// A stand-in for Meta's OVRPlugin, for a game whose build carries Meta's mixed reality scripts but not the native library they call. Without it the game raises
// an exception (DllNotFoundException) at every update, some forty times a second, and stutters. This answers "not initialized" to the one question those scripts
// ask, which is what they would hear from the real library on a device that does not run Meta's own runtime; the mixed reality features then stay off.
// It also tells the name of the device, which some games ask once at the start to choose their camera rig: without an answer the exception ends the script that
// was to set the rig up, and the game stays on a black screen. The name is the one the system gives (maker and model, as the engine prints it).
// It holds no code of Meta's and exports nothing else: the names and the functions are what the game looks up.
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/system_properties.h>

int ovrp_GetInitialized(void) { return 0; }

// The layout the game marshals (OVRPlugin.ControllerState): returned by value, so its size must be exactly this.
typedef struct {
    uint32_t connected, buttons, touches, near_touches;
    float left_index, right_index, left_hand, right_hand;
    float left_stick[2], right_stick[2];
} ovrpControllerState;
_Static_assert(sizeof(ovrpControllerState) == 48, "ControllerState is 48 bytes");

// No controller of Meta's is connected: the game's input then comes from OpenXR alone.
ovrpControllerState ovrp_GetControllerState(uint32_t mask) {
    (void)mask;
    ovrpControllerState state = {0};
    return state;
}

// True, so that a game does not set its input aside as if the headset had taken the focus.
int ovrp_GetAppHasVrFocus(void) { return 1; }

const char* ovrp_GetSystemProductName(void) {
    // A game shown a Steam Frame (GamePort's workaround) hears the same name here as in android.os.Build.
    const char* workarounds = getenv("GAMEPORT_XR_WORKAROUNDS");
    if (workarounds && strstr(workarounds, "steam_frame_identity")) return "Lepton Lepton arm64 only Device";
    static char name[2 * PROP_VALUE_MAX + 2];
    char maker[PROP_VALUE_MAX] = "";
    char model[PROP_VALUE_MAX] = "";
    __system_property_get("ro.product.manufacturer", maker);
    __system_property_get("ro.product.model", model);
    snprintf(name, sizeof(name), "%s%s%s", maker, (maker[0] && model[0]) ? " " : "", model);
    return name;
}
