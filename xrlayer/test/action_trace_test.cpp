// Host test of action_trace.h: scripts/test_xr_layer.sh. No framework; a failed check prints and the exit code is 1.
#include <cstdio>
#include <string>

#include "../action_trace.h"

static int failures = 0;
#define CHECK(cond) do { if (!(cond)) { std::printf("FAILED line %d: %s\n", __LINE__, #cond); failures++; } } while (0)

static bool Has(const std::string& text, const char* part) { return text.find(part) != std::string::npos; }

int main() {
    // A button pressed twice, a trigger pulled, a stick moved, and an action that never answers active.
    {
        gp::ActionTrace trace;
        trace.Register(1, "leftappmenu");
        trace.Register(2, "righttrigger");
        trace.Register(3, "move");
        trace.Register(4, "lefttool");
        trace.Bind(1, "/user/hand/left/input/view/click", false);
        trace.Bind(1, "/user/hand/left/input/menu/click", true);
        trace.Bind(1, "/user/hand/left/input/menu/click", true);  // once only
        for (int i = 0; i < 3; i++) trace.Note(1, 'b', true, 0.0f);
        trace.Note(1, 'b', true, 1.0f);
        trace.Note(1, 'b', true, 1.0f);
        trace.Note(1, 'b', true, 0.0f);
        trace.Note(2, 'f', true, 0.0f);
        trace.Note(2, 'f', true, 0.02f);  // under the step: not a change
        trace.Note(2, 'f', true, 0.9f);
        trace.Note(3, 'v', true, 0.0f);
        trace.Note(3, 'v', true, 0.5f);
        for (int i = 0; i < 4; i++) trace.Note(4, 'b', false, 0.0f);
        const std::string text = trace.Format();
        CHECK(Has(text, "actions=4|shown=4\n"));
        CHECK(Has(text, "action=leftappmenu|kind=b|reads=6|active=6|changes=2|first=0.00|last=0.00|max=1.00|game=left/view/click|device=left/menu/click\n"));
        CHECK(Has(text, "action=righttrigger|kind=f|reads=3|active=3|changes=1|first=0.00|last=0.90|max=0.90|game=-|device=-\n"));
        CHECK(Has(text, "action=move|kind=v|reads=2|active=2|changes=1|first=0.00|last=0.50|max=0.50"));
        CHECK(Has(text, "action=lefttool|kind=b|reads=4|active=0|changes=0|first=-|last=-|max=-|game=-|device=-\n"));
    }
    // The device's side is rebuilt each time the table is given again.
    {
        gp::ActionTrace trace;
        trace.Register(7, "a");
        trace.Bind(7, "/user/hand/right/input/a/click", true);
        trace.ClearDevice(7);
        trace.Bind(7, "/user/hand/left/input/y/click", true);
        trace.Note(7, 'b', true, 1.0f);
        const std::string text = trace.Format();
        CHECK(Has(text, "device=left/y/click\n"));
        CHECK(!Has(text, "right/a/click"));
    }
    // A game with more actions than the file shows: the first ones are kept, the others counted once each, however often they answer.
    {
        gp::ActionTrace trace;
        for (uint64_t id = 1; id <= 80; id++) {
            trace.Register(id, "action" + std::to_string(id));
            for (int i = 0; i < 3; i++) trace.Note(id, 'b', true, 1.0f);
        }
        CHECK(trace.Shown() == gp::ActionTrace::kMaxActions);
        CHECK(Has(trace.Format(), "actions=80|shown=60\n"));
        CHECK(!Has(trace.Format(), "action=action61|"));
        CHECK(Has(trace.Format(), "action=action60|"));
    }
    // Actions the game created but never reads (poses, vibrations) take no place: 70 created, 10 read, 10 shown, and the ones read are all there with their names and bindings.
    {
        gp::ActionTrace trace;
        for (uint64_t id = 1; id <= 70; id++) {
            trace.Register(id, "created" + std::to_string(id));
            trace.Bind(id, "/user/hand/left/input/x/click", false);
        }
        for (uint64_t id = 61; id <= 70; id++) trace.Note(id, 'b', true, 1.0f);
        CHECK(trace.Shown() == 10);
        const std::string text = trace.Format();
        CHECK(Has(text, "actions=70|shown=10\n"));
        for (uint64_t id = 61; id <= 70; id++) CHECK(Has(text, ("action=created" + std::to_string(id) + "|kind=b|reads=1|active=1").c_str()));
        CHECK(Has(text, "action=created61|kind=b|reads=1|active=1|changes=0|first=1.00|last=1.00|max=1.00|game=left/x/click|device=-\n"));
        CHECK(!Has(text, "action=created1|"));
    }
    // A name given after the first answer still reaches the line, and the table of names is limited.
    {
        gp::ActionTrace trace;
        trace.Note(5, 'b', true, 1.0f);
        trace.Register(5, "late");
        CHECK(Has(trace.Format(), "action=late|kind=b|reads=1"));
        gp::ActionTrace many;
        for (uint64_t id = 1; id <= gp::ActionTrace::kMaxKnown + 50; id++) many.Register(id, "n");
        CHECK(Has(many.Format(), ("actions=" + std::to_string(gp::ActionTrace::kMaxKnown) + "|shown=0\n").c_str()));
    }
    // A new instance in the same process starts from nothing: counters, names and the places taken are gone.
    {
        gp::ActionTrace trace;
        for (uint64_t id = 1; id <= 80; id++) {
            trace.Register(id, "first" + std::to_string(id));
            trace.Note(id, 'b', true, 1.0f);
        }
        CHECK(trace.Shown() == gp::ActionTrace::kMaxActions);
        trace.Reset();
        CHECK(trace.Shown() == 0);
        CHECK(trace.Format() == "actions=0|shown=0\n");
        trace.Register(900, "second");
        trace.Note(900, 'b', true, 1.0f);
        const std::string text = trace.Format();
        CHECK(Has(text, "actions=1|shown=1\n"));
        CHECK(Has(text, "action=second|kind=b|reads=1|active=1"));
        CHECK(!Has(text, "action=first"));
    }
    // An answer for an action the game never named still counts, under "?", and a name is cleaned of the characters the format uses.
    {
        gp::ActionTrace trace;
        trace.Note(9, 'b', true, 1.0f);
        trace.Register(10, "a|b;c\nd");
        trace.Note(10, 'b', true, 1.0f);
        const std::string text = trace.Format();
        CHECK(Has(text, "action=?|kind=b|reads=1|active=1"));
        CHECK(Has(text, "action=a_b_c_d|"));
    }
    if (failures == 0) std::printf("all checks passed\n");
    return failures == 0 ? 0 : 1;
}
