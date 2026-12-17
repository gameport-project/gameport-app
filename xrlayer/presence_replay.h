// Tells a game that the headset was taken off and put back when it comes back to the front, for the games the option is on for.
//
// A game that listens to XR_EXT_user_presence can come back from the system menu believing nobody wears the headset, and then hides the hands and ignores the buttons until the
// headset is taken off and put on again (seen with a Unity game on a Quest): the runtime has nothing to announce, the wearer never left. Saying "present" again changes nothing
// for such a game, which already had that value: the layer says "absent", then "present", so the game sees the change it sees when the headset really goes off and on.
//
// Only when all of these hold: the runtime itself announced presence for this session and the latest it said is "present"; the session had the focus, lost it and got it back.
// A game told "absent" is always told "present" afterwards, on a later return if the focus is lost again in between.
// Pure logic, tested on the host (test/presence_replay_test.cpp).
#pragma once

#include <cstdint>

namespace gp {

class PresenceReplay {
public:
    // How long after the focus came back the game is told: after it has done whatever it does on its return.
    static constexpr int64_t kDelayMs = 1000;
    // Between "absent" and "present": long enough for a game to act on the first, over many of its frames.
    static constexpr int64_t kGapMs = 500;

    // What the runtime announced by itself. It always wins: nothing is left to say after it.
    void Presence(uint64_t session, bool present) {
        Follow(session);
        present_ = present;
        toldAbsent_ = false;
        dueMs_ = 0;
    }

    // A session state the game is told (XrSessionState: 4 visible, 5 focused).
    void State(uint64_t session, int state, int64_t nowMs) {
        Follow(session);
        if (state != 5) {
            if (focused_) lost_ = true;
            focused_ = false;
            dueMs_ = 0;
            return;
        }
        if (lost_ && present_) dueMs_ = nowMs + kDelayMs;
        focused_ = true;
        lost_ = false;
    }

    // The session or the instance is gone: nothing of it is said to the next one, even one given the same handle.
    void Reset() {
        session_ = 0;
        present_ = focused_ = lost_ = toldAbsent_ = false;
        dueMs_ = 0;
    }

    // True when the game is due to be told something: [present] is what, for the session it then gets in [session].
    bool Take(int64_t nowMs, uint64_t& session, bool& present) {
        if (dueMs_ == 0 || nowMs < dueMs_) return false;
        present = toldAbsent_;
        toldAbsent_ = !toldAbsent_;
        dueMs_ = toldAbsent_ ? nowMs + kGapMs : 0;
        session = session_;
        return true;
    }

private:
    void Follow(uint64_t session) {
        if (session == session_) return;
        session_ = session;
        present_ = focused_ = lost_ = toldAbsent_ = false;
        dueMs_ = 0;
    }

    uint64_t session_ = 0;
    bool present_ = false;
    bool focused_ = false;
    bool lost_ = false;
    bool toldAbsent_ = false;
    int64_t dueMs_ = 0;
};

}  // namespace gp
