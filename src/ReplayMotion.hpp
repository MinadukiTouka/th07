#pragma once

#include "inttypes.hpp"

// Port-only replay sidecar: one entry per player update, holding the exact
// per-frame velocity that was applied to the player. The .rpy itself keeps the
// original format (input words only); touch-drag movement is not representable
// there, so it lives next to the replay as "<name>.rpyv".
//
// Playback without a sidecar (original replays, keyboard-only runs) falls back
// to the recorded 8-way input bits.
namespace ReplayMotion
{
constexpr i32 STAGE_COUNT = 7;

// Same mapping the replay format uses: stage 7 (Phantasm) shares slot 6.
inline i32 MapStage(i32 currentStage)
{
    i32 stage = currentStage - 1;
    if (stage < 0 || stage >= STAGE_COUNT)
    {
        stage = 6;
    }
    return stage;
}

void Reset();
void ReleaseMemory();

// Recording.
void BeginRecording();
void BeginStage(i32 stage);
void RecordFrame(i32 stage, f32 vx, f32 vy);
bool HasRecording();

// Playback.
void BeginPlayback(const char *replayPath);
bool NextFrame(i32 stage, f32 *vx, f32 *vy);

// Writes "<replayPath minus .rpy>.rpyv" when a recording exists.
void Save(const char *replayPath);
} // namespace ReplayMotion
