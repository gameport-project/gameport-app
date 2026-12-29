// Host test of XR_META_performance_metrics, which Valve's Unreal plugin for the Steam Frame may require and whose functions it calls without a check: where the runtime lacks the
// extension the layer keeps it from the runtime and answers the functions; elsewhere nothing changes. The instance is made against a fake runtime. Run by scripts/test_xr_layer.sh
// when the OpenXR headers are there; each case runs in its own process.
#include "emulate_fixture.h"

namespace {

using namespace fixture;

const char* const kNames[] = {"xrEnumeratePerformanceMetricsCounterPathsMETA", "xrSetPerformanceMetricsStateMETA", "xrGetPerformanceMetricsStateMETA",
                              "xrQueryPerformanceMetricsCounterMETA"};

bool g_runtimeHasMetrics = false;
std::vector<std::string> g_passedOn;

XrResult XRAPI_CALL RuntimeMetrics() { return XR_SUCCESS; }

XrResult XRAPI_CALL FakeExtensions(const char*, uint32_t capacity, uint32_t* count, XrExtensionProperties* properties) {
    *count = g_runtimeHasMetrics ? 2 : 1;
    if (capacity >= *count) {
        snprintf(properties[0].extensionName, sizeof(properties[0].extensionName), "XR_KHR_vulkan_enable");
        if (g_runtimeHasMetrics) snprintf(properties[1].extensionName, sizeof(properties[1].extensionName), "XR_META_performance_metrics");
    }
    return XR_SUCCESS;
}

XrResult XRAPI_CALL FakeGetProc(XrInstance, const char* name, PFN_xrVoidFunction* function) {
    *function = nullptr;
    if (strcmp(name, "xrEnumerateInstanceExtensionProperties") == 0) *function = reinterpret_cast<PFN_xrVoidFunction>(FakeExtensions);
    if (g_runtimeHasMetrics) for (const char* known : kNames) if (strcmp(name, known) == 0) *function = reinterpret_cast<PFN_xrVoidFunction>(RuntimeMetrics);
    return *function ? XR_SUCCESS : XR_ERROR_FUNCTION_UNSUPPORTED;
}

XrResult XRAPI_CALL FakeCreate(const XrInstanceCreateInfo* info, const XrApiLayerCreateInfo*, XrInstance* instance) {
    g_passedOn.assign(info->enabledExtensionNames, info->enabledExtensionNames + info->enabledExtensionCount);
    *instance = reinterpret_cast<XrInstance>(static_cast<uintptr_t>(1));
    return XR_SUCCESS;
}

// The game makes its instance with [extensions], on a runtime that has the counters or not.
void MakeInstance(bool runtimeHasMetrics, std::vector<const char*> extensions) {
    Reset(Family::Pico);
    g_runtimeHasMetrics = runtimeHasMetrics;
    XrApiLayerNextInfo next{};
    next.nextGetInstanceProcAddr = FakeGetProc;
    next.nextCreateApiLayerInstance = FakeCreate;
    XrApiLayerCreateInfo layer{};
    layer.nextInfo = &next;
    XrInstanceCreateInfo info{XR_TYPE_INSTANCE_CREATE_INFO};
    info.enabledExtensionCount = (uint32_t)extensions.size();
    info.enabledExtensionNames = extensions.data();
    XrInstance instance = XR_NULL_HANDLE;
    CHECK(XR_SUCCEEDED(Layer_xrCreateApiLayerInstance(&info, &layer, &instance)));
}

bool PassedOn(const char* name) {
    for (const std::string& e : g_passedOn) if (e == name) return true;
    return false;
}

PFN_xrVoidFunction Ask(const char* name) {
    PFN_xrVoidFunction function = nullptr;
    const XrResult result = Layer_xrGetInstanceProcAddr(g_instance, name, &function);
    CHECK(XR_SUCCEEDED(result) == (function != nullptr));
    return function;
}

void WithoutTheRuntimesTheLayerAnswers() {
    MakeInstance(false, {"XR_KHR_vulkan_enable", "XR_VALVE_frame_controller_interaction", "XR_EXT_dpad_binding", "XR_META_performance_metrics", "XR_META_foveation_eye_tracked"});
    CHECK(PassedOn("XR_KHR_vulkan_enable"));
    CHECK(!PassedOn("XR_META_foveation_eye_tracked"));
    CHECK(Ask("xrGetFoveationEyeTrackedStateMETA") != nullptr);
    CHECK(!PassedOn("XR_META_performance_metrics"));
    CHECK(!PassedOn("XR_EXT_dpad_binding"));
    for (const char* name : kNames) CHECK(Ask(name) != nullptr);

    uint32_t count = 7;
    CHECK(reinterpret_cast<PFN_xrEnumeratePerformanceMetricsCounterPathsMETA>(Ask(kNames[0]))(g_instance, 0, &count, nullptr) == XR_SUCCESS);
    CHECK(count == 0);

    XrPerformanceMetricsStateMETA state{XR_TYPE_PERFORMANCE_METRICS_STATE_META};
    state.enabled = XR_TRUE;
    CHECK(reinterpret_cast<PFN_xrSetPerformanceMetricsStateMETA>(Ask(kNames[1]))(XR_NULL_HANDLE, &state) == XR_SUCCESS);
    state.enabled = XR_FALSE;
    CHECK(reinterpret_cast<PFN_xrGetPerformanceMetricsStateMETA>(Ask(kNames[2]))(XR_NULL_HANDLE, &state) == XR_SUCCESS);
    CHECK(state.enabled == XR_TRUE);

    XrPerformanceMetricsCounterMETA counter{XR_TYPE_PERFORMANCE_METRICS_COUNTER_META};
    CHECK(reinterpret_cast<PFN_xrQueryPerformanceMetricsCounterMETA>(Ask(kNames[3]))(XR_NULL_HANDLE, 1, &counter) == XR_ERROR_PATH_UNSUPPORTED);
}

void TheRuntimesOwnFunctionsWin() {
    MakeInstance(true, {"XR_META_performance_metrics"});
    CHECK(PassedOn("XR_META_performance_metrics"));
    for (const char* name : kNames) CHECK(Ask(name) == reinterpret_cast<PFN_xrVoidFunction>(RuntimeMetrics));
}

void AGameThatDidNotAskGetsNothing() {
    MakeInstance(false, {"XR_KHR_vulkan_enable", "XR_EXT_dpad_binding"});
    for (const char* name : kNames) CHECK(Ask(name) == nullptr);
}

}  // namespace

int main(int argc, char** argv) {
    return fixture::RunCases(argc, argv,
                             {{"WithoutTheRuntimesTheLayerAnswers", WithoutTheRuntimesTheLayerAnswers},
                              {"TheRuntimesOwnFunctionsWin", TheRuntimesOwnFunctionsWin},
                              {"AGameThatDidNotAskGetsNothing", AGameThatDidNotAskGetsNothing}});
}
