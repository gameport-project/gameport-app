// An OpenXR structure chain as a game built it, checked before the runtime follows it: a game that fills a chained structure's type and leaves its next with whatever
// was in memory makes a runtime that walks the whole chain read that, and crash.
#pragma once

#include <fcntl.h>
#include <stdint.h>
#include <unistd.h>

#include <mutex>

namespace gp {

// The two fields every OpenXR structure starts with.
struct ChainLink {
    uint32_t type;
    ChainLink* next;
};

// Core types are small numbers, extension types are 1000000000 + (extension - 1) * 1000 + offset. 0 is XR_TYPE_UNKNOWN, which no chained structure has.
inline bool PlausibleStructureType(uint32_t type) {
    return (type > 0 && type < 1000) || (type >= 1000000000u && type < 1002000000u);
}

// Whether a structure's head can be read at [address], asked of the kernel (a pipe refuses an address it cannot read) so that nothing here can fault.
inline bool ReadableLink(const void* address) {
    static std::mutex mutex;
    static int ends[2] = {-1, -1};
    std::lock_guard<std::mutex> lock(mutex);
    if (ends[0] < 0) {
        if (pipe(ends) != 0) return true;  // nothing can be said: the chain is left as it is
        fcntl(ends[0], F_SETFD, FD_CLOEXEC);
        fcntl(ends[1], F_SETFD, FD_CLOEXEC);
    }
    char copy[sizeof(ChainLink)];
    const ssize_t written = write(ends[1], address, sizeof(copy));
    if (written > 0 && read(ends[0], copy, (size_t)written) != written) return false;
    return written == (ssize_t)sizeof(copy);
}

// Ends the chain of [head] at the first next that does not lead to a structure; [head] itself is the caller's to vouch for. True when something was cut.
inline bool CutBrokenChain(void* head) {
    ChainLink* link = static_cast<ChainLink*>(head);
    for (int depth = 0; link && link->next && depth < 32; depth++) {
        ChainLink* next = link->next;
        if (((uintptr_t)next & 7) != 0 || !ReadableLink(next) || !PlausibleStructureType(next->type)) {
            link->next = nullptr;
            return true;
        }
        link = next;
    }
    return false;
}

}  // namespace gp
