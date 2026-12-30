// Host test of the check over a game's structure chain (xrlayer/next_chain.h). Run by scripts/test_xr_layer.sh.
#include <stdio.h>
#include <stdlib.h>

#include "../next_chain.h"

#define CHECK(x) do { if (!(x)) { fprintf(stderr, "FAIL line %d: %s\n", __LINE__, #x); exit(1); } } while (0)

int main() {
    using gp::ChainLink;
    using gp::CutBrokenChain;
    // A chain that ends is left alone, whatever its length.
    ChainLink last{1000059000u, nullptr}, view{41, &last};
    CHECK(!CutBrokenChain(&view) && view.next == &last && last.next == nullptr);
    ChainLink alone{41, nullptr};
    CHECK(!CutBrokenChain(&alone));
    // What was seen: the second structure's next holds what was left in memory, here text, which leads nowhere.
    last.next = reinterpret_cast<ChainLink*>(uintptr_t{0x00770065004e002c} & ~uintptr_t{7});
    CHECK(CutBrokenChain(&view) && view.next == &last && last.next == nullptr);
    // A misaligned value.
    last.next = reinterpret_cast<ChainLink*>(uintptr_t{0x3b333b});
    CHECK(CutBrokenChain(&view) && last.next == nullptr);
    // Readable memory that is not a structure.
    ChainLink junk{0x4e002c, nullptr};
    last.next = &junk;
    CHECK(CutBrokenChain(&view) && last.next == nullptr && view.next == &last);
    // A third structure that is one stays.
    ChainLink third{1000211000u, nullptr};
    last.next = &third;
    CHECK(!CutBrokenChain(&view) && last.next == &third);
    puts("next_chain_test passed");
    return 0;
}
