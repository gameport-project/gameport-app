// The palm pose and its tilt (xrlayer/palm_tilt.h): rotation maths, parsing of the setting, the choice of the pose, and that an absent setting changes nothing.
#include <cmath>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <string>

#include "../palm_tilt.h"

#define CHECK(cond) do { if (!(cond)) { fprintf(stderr, "FAILED: %s (line %d)\n", #cond, __LINE__); exit(1); } } while (0)

static bool Near(float a, float b, float eps = 1e-3f) { return std::fabs(a - b) <= eps; }
static bool SameBits(const gp::Quat& a, const gp::Quat& b) { return memcmp(&a, &b, sizeof(gp::Quat)) == 0; }

int main() {
    using namespace gp;

    // Parsing: good values, separators, and everything else is no tilt.
    Tilt t;
    CHECK(ParseTilt("0,0,0", t) && t.IsZero());
    CHECK(ParseTilt("-20,15.5,3", t) && Near(t.pitch, -20) && Near(t.yaw, 15.5f) && Near(t.roll, 3));
    CHECK(ParseTilt(" 10 ; 20 ,30 ", t) && Near(t.pitch, 10) && Near(t.yaw, 20) && Near(t.roll, 30));
    CHECK(ParseTilt("90,-90,90", t));
    const char* bad[] = {nullptr, "", "   ", "abc", "1,2", "1,2,3,4", "1,2,x", "nan,0,0", "inf,0,0", "0,0,1e999", "91,0,0", "0,-91,0", "1;2;3junk", "1,2,3 4", "--1,0,0", ",,,", "1e5,0,0"};
    for (const char* text : bad) {
        t = Tilt{5, 5, 5};
        CHECK(!ParseTilt(text, t));
        CHECK(t.IsZero());  // a refused value leaves no tilt behind
    }
    std::string longText(300, '1');
    CHECK(!ParseTilt(longText.c_str(), t) && t.IsZero());
    // Negative zero is no tilt.
    CHECK(ParseTilt("-0,-0.0,0", t) && t.IsZero());

    // Absent setting, zero tilt: the pose comes back with the very same bits, for any pose, even a damaged one.
    const Quat poses[] = {{0, 0, 0, 1}, {0.1f, 0.2f, 0.3f, 0.927f}, {0.5f, 0.5f, 0.5f, 0.5f}, {0, 0, 0, 0}, {NAN, 0, 0, 1}, {1, 2, 3, 4}};
    for (const Quat& pose : poses) {
        CHECK(SameBits(ApplyLocal(pose, Tilt{}), pose));
        CHECK(SameBits(AdjustedPalm(pose, Tilt{}, false), pose));
        CHECK(SameBits(AdjustedPalm(pose, Tilt{}, true), pose));  // the fallback constant is zero: the grip pose is passed as it is
    }
    CHECK(kGripFallbackTilt.IsZero());
    CHECK(TotalTilt(Tilt{}, true).IsZero() && TotalTilt(Tilt{}, false).IsZero());
    // A pose that is not finite is not turned either.
    CHECK(SameBits(ApplyLocal(Quat{NAN, 0, 0, 1}, Tilt{10, 0, 0}), Quat{NAN, 0, 0, 1}));
    // The fallback constant is added only to a grip pose.
    CHECK(Near(TotalTilt(Tilt{1, 2, 3}, false).yaw, 2) && Near(TotalTilt(Tilt{1, 2, 3}, true).yaw, 2 + kGripFallbackTilt.yaw));

    // Rotation maths: a pitch of 90 degrees about x turns the grip's -z (forward) toward +y (up); the angles read back; composition is in the pose's own frame.
    const Quat identity{};
    Quat q = FromTilt(Tilt{90, 0, 0});
    CHECK(Near(q.x, std::sqrt(0.5f)) && Near(q.w, std::sqrt(0.5f)) && Near(q.y, 0) && Near(q.z, 0));
    Tilt back = ToTilt(FromTilt(Tilt{20, -35, 12}));
    CHECK(Near(back.pitch, 20, 0.01f) && Near(back.yaw, -35, 0.01f) && Near(back.roll, 12, 0.01f));
    // Independent of Multiply: the vector (0,0,-1) turned by the pitch of 90 lands on (0,1,0), by the yaw of 90 on (-1,0,0), and the order of the three angles matters.
    {
        auto turn = [](const Quat& r, float vx, float vy, float vz, float out[3]) {
            const float tx = 2 * (r.y * vz - r.z * vy), ty = 2 * (r.z * vx - r.x * vz), tz = 2 * (r.x * vy - r.y * vx);
            out[0] = vx + r.w * tx + (r.y * tz - r.z * ty);
            out[1] = vy + r.w * ty + (r.z * tx - r.x * tz);
            out[2] = vz + r.w * tz + (r.x * ty - r.y * tx);
        };
        float v[3];
        turn(FromTilt(Tilt{90, 0, 0}), 0, 0, -1, v);
        CHECK(Near(v[0], 0) && Near(v[1], 1) && Near(v[2], 0));
        turn(FromTilt(Tilt{0, 90, 0}), 0, 0, -1, v);
        CHECK(Near(v[0], -1) && Near(v[1], 0) && Near(v[2], 0));
        turn(FromTilt(Tilt{0, 0, 90}), 1, 0, 0, v);
        CHECK(Near(v[0], 0) && Near(v[1], 1) && Near(v[2], 0));
        const Quat a = FromTilt(Tilt{90, 90, 0}), b = FromTilt(Tilt{90, 0, 90});
        CHECK(!(Near(a.x, b.x) && Near(a.y, b.y) && Near(a.z, b.z) && Near(a.w, b.w)));
    }
    // A pose turned 90 degrees about y (world), then tilted by a pitch of 30 in its own frame: the same as the pose times the pitch.
    const Quat pose = FromTilt(Tilt{0, 90, 0});
    const Quat turned = ApplyLocal(pose, Tilt{30, 0, 0});
    const Quat expected = Normalized(Multiply(pose, FromTilt(Tilt{30, 0, 0})));
    CHECK(Near(turned.x, expected.x) && Near(turned.y, expected.y) && Near(turned.z, expected.z) && Near(turned.w, expected.w));
    // The result is a unit quaternion, and the opposite tilt gives the pose back.
    CHECK(Near(std::sqrt(turned.x * turned.x + turned.y * turned.y + turned.z * turned.z + turned.w * turned.w), 1.0f));
    const Quat undone = ApplyLocal(turned, Tilt{-30, 0, 0});
    CHECK(Near(std::fabs(undone.x * pose.x + undone.y * pose.y + undone.z * pose.z + undone.w * pose.w), 1.0f));
    // Relative rotation, as the measurement takes it: palm = grip * delta -> conj(grip) * palm = delta.
    const Quat grip = FromTilt(Tilt{10, 40, -5}), delta = FromTilt(Tilt{-25, 8, 3});
    const Tilt measured = ToTilt(Multiply(Conjugate(grip), Multiply(grip, delta)));
    CHECK(Near(measured.pitch, -25, 0.01f) && Near(measured.yaw, 8, 0.01f) && Near(measured.roll, 3, 0.01f));
    (void)identity;

    // The mean of rotations: q and -q are the same rotation and do not cancel; nothing seen is the identity.
    RotationMean mean;
    CHECK(mean.Count() == 0 && SameBits(mean.Mean(), Quat{}));
    const Quat a = FromTilt(Tilt{10, 20, 30});
    mean.Add(a);
    mean.Add(Quat{-a.x, -a.y, -a.z, -a.w});
    mean.Add(Quat{NAN, 0, 0, 0});  // refused
    CHECK(mean.Count() == 2);
    const Tilt m = ToTilt(mean.Mean());
    CHECK(Near(m.pitch, 10, 0.01f) && Near(m.yaw, 20, 0.01f) && Near(m.roll, 30, 0.01f));

    // The pose bound: automatic follows what the device accepted, grip when it accepted nothing (today's behaviour); a test file may force one; garbage forces nothing.
    CHECK(ForcedPalmPath("") == -1 && ForcedPalmPath("whatever") == -1 && ForcedPalmPath("PALM") == -1);
    CHECK(ChoosePalmPath(ForcedPalmPath(""), false, false) == PalmPath::Grip);
    CHECK(ChoosePalmPath(-1, true, true) == PalmPath::Palm);
    CHECK(ChoosePalmPath(-1, false, true) == PalmPath::Surface);
    CHECK(ChoosePalmPath(ForcedPalmPath("grip"), true, true) == PalmPath::Grip);
    CHECK(ChoosePalmPath(ForcedPalmPath("palm"), false, false) == PalmPath::Palm);
    CHECK(ChoosePalmPath(ForcedPalmPath("surface"), false, false) == PalmPath::Surface);
    CHECK(PalmPathText(PalmPath::Grip, "left") == "/user/hand/left/input/grip/pose");
    CHECK(PalmPathText(PalmPath::Palm, "right") == "/user/hand/right/input/palm_ext/pose");
    CHECK(PalmPathText(PalmPath::Surface, "left") == "/user/hand/left/input/grip_surface/pose");
    CHECK(FormatTilt(Tilt{1, -2.25f, 0}) == "1.0,-2.2,0.0" || FormatTilt(Tilt{1, -2.25f, 0}) == "1.0,-2.3,0.0");

    puts("palm_tilt_test: all checks passed");
}
