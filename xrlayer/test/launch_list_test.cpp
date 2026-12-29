// Host test of the list of launches (xrlayer/launch_list.h). Run by scripts/test_xr_layer.sh.
#include "../launch_list.h"

#include <cstdio>

static int failures = 0;
#define CHECK(condition) \
    do { \
        if (!(condition)) { fprintf(stderr, "%s:%d: %s\n", __FILE__, __LINE__, #condition); failures++; } \
    } while (0)

int main() {
    using gp::LaunchList;
    std::string file;
    {
        LaunchList first("");
        CHECK(first.before().empty() && first.number() == 1);
        first.Begin("2026-01-02 03:04:05", 0xc000, 0x4000, 1000);
        CHECK(first.Text() == "launch 1, 2026-01-02 03:04:05, image flags asked 0xc000, given 0x4000, no image yet\n");
        // Written at the first image and the tenth, then every five seconds.
        CHECK(first.Frame(3000));
        for (int i = 2; i < 10; i++) CHECK(!first.Frame(3000 + i));
        CHECK(first.Frame(3100));
        CHECK(!first.Frame(8099));
        CHECK(first.Frame(8100));
        file = first.Text();
        CHECK(file == "launch 1, 2026-01-02 03:04:05, image flags asked 0xc000, given 0x4000, 12 images, alive 7 s after the start\n");
    }
    {
        // The next launch keeps the line of the one before as it is, and what is not a line of the list goes.
        LaunchList second("garbage\n" + file + "launch x\n");
        CHECK(second.before().size() == 1 && second.number() == 2);
        second.Begin("c", 0x4000, 0x4000, 0);
        CHECK(second.Text() == file + "launch 2, c, image flags asked 0x4000, given 0x4000, no image yet\n");
    }
    // The list is bounded, the numbers go on.
    std::string text;
    for (int i = 0; i < 100; i++) {
        LaunchList list(text);
        CHECK(list.number() == i + 1);
        list.Begin("c", 1, 1, 0);
        text = list.Text();
    }
    size_t lines = 0;
    for (char c : text) lines += c == '\n';
    CHECK(lines == LaunchList::kKept);
    CHECK(text.rfind("launch 61, ", 0) == 0 && text.find("launch 100, ") != std::string::npos);
    if (failures) return 1;
    printf("launch_list_test: all passed\n");
    return 0;
}
