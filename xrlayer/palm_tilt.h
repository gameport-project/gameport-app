// The palm pose of a game that follows the hand (Unity's palm pose, bound to the Steam Frame's grip_surface/pose): which pose of the device it is given, and the rotation the player
// may add to it. Pure logic, no OpenXR types, so that it is tested on the host (xrlayer/test/palm_tilt_test.cpp).
//
// Everything here is optional and fails safe: no setting, an unreadable setting or a value out of range means no rotation at all, and a pose that is not to be rotated is returned
// bit for bit as it came (nothing is computed on it).
#pragma once

#include <cmath>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <string>
#include <vector>

namespace gp {

struct Quat {
    float x = 0, y = 0, z = 0, w = 1;
};

inline bool IsFinite(const Quat& q) { return std::isfinite(q.x) && std::isfinite(q.y) && std::isfinite(q.z) && std::isfinite(q.w); }

inline Quat Multiply(const Quat& a, const Quat& b) {
    return {a.w * b.x + a.x * b.w + a.y * b.z - a.z * b.y, a.w * b.y - a.x * b.z + a.y * b.w + a.z * b.x, a.w * b.z + a.x * b.y - a.y * b.x + a.z * b.w,
            a.w * b.w - a.x * b.x - a.y * b.y - a.z * b.z};
}

inline Quat Conjugate(const Quat& q) { return {-q.x, -q.y, -q.z, q.w}; }

// Unit length; the identity for what cannot be made one (not finite, or no length).
inline Quat Normalized(const Quat& q) {
    if (!IsFinite(q)) return {};
    const float n = std::sqrt(q.x * q.x + q.y * q.y + q.z * q.z + q.w * q.w);
    if (!(n > 1e-6f)) return {};
    return {q.x / n, q.y / n, q.z / n, q.w / n};
}

// The rotation added to a palm pose, in degrees, about the axes of the grip's own frame (OpenXR: x to the right, y up, z toward the player): pitch about x, yaw about y, roll about z.
// The rotation is yaw, then pitch, then roll (R = Ry * Rx * Rz), the same order Euler() reads back.
struct Tilt {
    float pitch = 0, yaw = 0, roll = 0;
    bool IsZero() const { return pitch == 0.0f && yaw == 0.0f && roll == 0.0f; }
};

constexpr float kMaxTiltDegrees = 90.0f;

// "pitch,yaw,roll" in degrees, separated by commas, spaces or semicolons ("0,0,0", "-20 15 0"). Anything else (missing or extra values, text, a number that is not finite or beyond
// +-90 degrees, a text that is too long) is no tilt at all: false, and [out] is zero.
inline bool ParseTilt(const char* text, Tilt& out) {
    out = Tilt{};
    if (!text) return false;
    const size_t length = strnlen(text, 129);
    if (length == 0 || length > 128) return false;
    float values[3];
    int count = 0;
    const char* p = text;
    const char* end = text + length;
    while (p < end) {
        while (p < end && (*p == ',' || *p == ' ' || *p == ';' || *p == '\t')) p++;
        if (p >= end) break;
        if (count == 3) return false;
        char* stop = nullptr;
        const double value = std::strtod(p, &stop);
        if (stop == p || stop > end) return false;
        if (!std::isfinite(value) || std::fabs(value) > (double)kMaxTiltDegrees) return false;
        values[count++] = (float)value;
        p = stop;
        if (p < end && *p != ',' && *p != ' ' && *p != ';' && *p != '\t') return false;
    }
    if (count != 3) return false;
    out.pitch = values[0];
    out.yaw = values[1];
    out.roll = values[2];
    // A value that is only a negative zero is no tilt either.
    if (out.pitch == 0.0f) out.pitch = 0.0f;
    if (out.yaw == 0.0f) out.yaw = 0.0f;
    if (out.roll == 0.0f) out.roll = 0.0f;
    return true;
}

inline std::string FormatTilt(const Tilt& tilt) {
    char buffer[64];
    snprintf(buffer, sizeof(buffer), "%.1f,%.1f,%.1f", (double)tilt.pitch, (double)tilt.yaw, (double)tilt.roll);
    return buffer;
}

inline Quat FromTilt(const Tilt& tilt) {
    const float kRad = 3.14159265358979f / 180.0f;
    const float hp = tilt.pitch * kRad * 0.5f, hy = tilt.yaw * kRad * 0.5f, hr = tilt.roll * kRad * 0.5f;
    const Quat qx{std::sin(hp), 0, 0, std::cos(hp)};
    const Quat qy{0, std::sin(hy), 0, std::cos(hy)};
    const Quat qz{0, 0, std::sin(hr), std::cos(hr)};
    return Normalized(Multiply(Multiply(qy, qx), qz));
}

// The angles (degrees) of a rotation, the inverse of FromTilt.
inline Tilt ToTilt(const Quat& rotation) {
    const Quat q = Normalized(rotation);
    const float xx = q.x * q.x, yy = q.y * q.y, zz = q.z * q.z;
    const float r02 = 2 * (q.x * q.z + q.w * q.y), r12 = 2 * (q.y * q.z - q.w * q.x), r22 = 1 - 2 * (xx + yy), r10 = 2 * (q.x * q.y + q.w * q.z), r11 = 1 - 2 * (xx + zz);
    const float kDeg = 180.0f / 3.14159265358979f;
    Tilt t;
    float s = -r12;
    if (s > 1) s = 1;
    if (s < -1) s = -1;
    t.pitch = std::asin(s) * kDeg;
    t.yaw = std::atan2(r02, r22) * kDeg;
    t.roll = std::atan2(r10, r11) * kDeg;
    return t;
}

// The pose's orientation turned by [tilt] in its own frame (position untouched, so the hand turns about the grip). A pose that is not finite, or a tilt of zero, comes back as it was.
inline Quat ApplyLocal(const Quat& pose, const Tilt& tilt) {
    if (tilt.IsZero() || !IsFinite(pose)) return pose;
    return Normalized(Multiply(pose, FromTilt(tilt)));
}

// What is added to a palm pose: the constant that corrects the grip pose of a device that is given in place of a real palm pose ([viaGrip]), and the player's own tilt. Zero for both
// leaves the pose alone.
constexpr Tilt kGripFallbackTilt = {0.0f, 0.0f, 0.0f};  // no reliable value is known yet: the measurement (palm|... in xr_controller_usage.txt) tells what it should be

inline Tilt TotalTilt(const Tilt& user, bool viaGrip) {
    if (!viaGrip) return user;
    return Tilt{kGripFallbackTilt.pitch + user.pitch, kGripFallbackTilt.yaw + user.yaw, kGripFallbackTilt.roll + user.roll};
}

// The pose of a palm space, with the tilt of the case applied; unchanged (the very same bits) when there is nothing to apply.
inline Quat AdjustedPalm(const Quat& pose, const Tilt& user, bool viaGrip) { return ApplyLocal(pose, TotalTilt(user, viaGrip)); }

// Which pose of the device is bound to the palm action of a game.
enum class PalmPath { Palm, Surface, Grip };

// What a test file (xr_palm_path.txt) asks: "palm" (palm_ext/pose), "surface" (grip_surface/pose of the device), "grip" (the grip pose, as before the palm pose was looked for) or
// anything else, which leaves the choice automatic. Returns -1 for automatic.
inline int ForcedPalmPath(const std::string& text) {
    if (text == "palm") return (int)PalmPath::Palm;
    if (text == "surface") return (int)PalmPath::Surface;
    if (text == "grip") return (int)PalmPath::Grip;
    return -1;
}

// The pose bound to a palm action: when forced, what is asked (it is the tester's risk); else the first of palm_ext, grip_surface and grip that the device accepted
// ([palmOk], [surfaceOk] come from a trial binding), and the grip pose, which is always there, when the device accepted none of the others.
inline PalmPath ChoosePalmPath(int forced, bool palmOk, bool surfaceOk) {
    if (forced >= 0) return (PalmPath)forced;
    if (palmOk) return PalmPath::Palm;
    if (surfaceOk) return PalmPath::Surface;
    return PalmPath::Grip;
}

inline const char* PalmPathName(PalmPath path) { return path == PalmPath::Palm ? "palm_ext" : path == PalmPath::Surface ? "grip_surface" : "grip"; }

// The sub-path of a hand's input for a palm path ("grip/pose" for the fallback).
inline std::string PalmPathText(PalmPath path, const std::string& hand) {
    return "/user/hand/" + hand + "/input/" + (path == PalmPath::Palm ? "palm_ext/pose" : path == PalmPath::Surface ? "grip_surface/pose" : "grip/pose");
}

// The mean of the rotations seen (orientations of the palm space in the grip space): each one is put on the same side of the sphere as the first before it is added, so q and -q,
// which are the same rotation, do not cancel out.
class RotationMean {
public:
    void Add(const Quat& value) {
        if (!IsFinite(value)) return;
        Quat q = Normalized(value);
        if (count_ > 0 && (q.x * sum_.x + q.y * sum_.y + q.z * sum_.z + q.w * sum_.w) < 0) q = {-q.x, -q.y, -q.z, -q.w};
        sum_ = {sum_.x + q.x, sum_.y + q.y, sum_.z + q.z, sum_.w + q.w};
        if (count_ == 0) sum_ = q;
        count_++;
    }
    int Count() const { return count_; }
    Quat Mean() const { return count_ > 0 ? Normalized(sum_) : Quat{}; }

private:
    Quat sum_{0, 0, 0, 0};
    int count_ = 0;
};

}  // namespace gp
