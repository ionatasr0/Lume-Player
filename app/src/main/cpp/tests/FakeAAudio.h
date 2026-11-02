#pragma once
#include <vector>
namespace fake {
extern bool failAll,rejectFloat,rejectExclusive;
extern int live,maximum,opens,latencyFrames;
std::vector<float> pump(int frames);
void disconnect();
void reset();
}
