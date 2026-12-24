#pragma once
#include <aaudio/AAudio.h>
#include <cstdint>
#include <vector>
struct FakeAAudio {
    int64_t clockNs = 1'000'000'000;
    int opens = 0, xruns = 0, mode = 0, usage = 0, content = 0, session = -1, pendingSession = -1;
    bool refuseOpen = false, noStamp = false;
    std::vector<uint8_t> queue;
    std::vector<uint8_t> advance(int frames);
    void disconnect();
};
extern FakeAAudio fake;
