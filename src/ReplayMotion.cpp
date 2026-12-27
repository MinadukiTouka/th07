#include "ReplayMotion.hpp"

#include <cmath>
#include <cstdio>
#include <cstring>
#include <string>
#include <vector>

namespace
{
constexpr u32 SIDECAR_MAGIC = 0x564D3754; // "T7MV" little-endian
constexpr u16 SIDECAR_VERSION = 1;
constexpr f32 VELOCITY_SCALE = 16.0f; // 1/16 px per frame fits an i16
constexpr size_t MAX_FRAMES = 2 * 1024 * 1024;

struct MotionFrame
{
    i16 vx;
    i16 vy;
    u16 flags; // bit 0: this frame has an exact velocity
};
static_assert(sizeof(MotionFrame) == 6, "sidecar frame must stay 6 bytes");

std::vector<MotionFrame> g_Frames[ReplayMotion::STAGE_COUNT];

bool g_Recording = false;
i32 g_RecordStage = -1;

bool g_Playing = false;
i32 g_PlayStage = -1;
size_t g_PlayCursor = 0;

std::string SidecarPath(const char *replayPath)
{
    std::string path = replayPath ? replayPath : "";
    if (path.size() >= 4 && path.compare(path.size() - 4, 4, ".rpy") == 0)
    {
        path.resize(path.size() - 4);
    }
    path += ".rpyv";
    return path;
}

void ClearFrames()
{
    for (i32 i = 0; i < ReplayMotion::STAGE_COUNT; i++)
    {
        g_Frames[i].clear();
    }
}
} // namespace

namespace ReplayMotion
{
void Reset()
{
    ClearFrames();
    g_Recording = false;
    g_RecordStage = -1;
    g_Playing = false;
    g_PlayStage = -1;
    g_PlayCursor = 0;
}

// End of a run / leaving playback: Reset() only clears the vectors' sizes, so
// their capacity (the largest stage recording) would stay resident until the
// next run. Swap with empty vectors to actually free that memory.
void ReleaseMemory()
{
    Reset();
    for (i32 i = 0; i < STAGE_COUNT; i++)
    {
        std::vector<MotionFrame>().swap(g_Frames[i]);
    }
}

void BeginRecording()
{
    Reset();
    g_Recording = true;
}

void BeginStage(i32 stage)
{
    if (stage < 0 || stage >= STAGE_COUNT)
    {
        return;
    }
    if (g_Recording)
    {
        g_Frames[stage].clear();
        g_RecordStage = stage;
    }
}

void RecordFrame(i32 stage, f32 vx, f32 vy)
{
    if (!g_Recording || stage < 0 || stage >= STAGE_COUNT)
    {
        return;
    }
    g_RecordStage = stage;

    f32 scaledX = vx * VELOCITY_SCALE;
    f32 scaledY = vy * VELOCITY_SCALE;
    if (scaledX > 32767.0f)
    {
        scaledX = 32767.0f;
    }
    else if (scaledX < -32768.0f)
    {
        scaledX = -32768.0f;
    }
    if (scaledY > 32767.0f)
    {
        scaledY = 32767.0f;
    }
    else if (scaledY < -32768.0f)
    {
        scaledY = -32768.0f;
    }

    MotionFrame frame;
    frame.vx = (i16)lroundf(scaledX);
    frame.vy = (i16)lroundf(scaledY);
    frame.flags = 1;
    g_Frames[stage].push_back(frame);
}

bool HasRecording()
{
    for (i32 i = 0; i < STAGE_COUNT; i++)
    {
        if (!g_Frames[i].empty())
        {
            return true;
        }
    }
    return false;
}

void Save(const char *replayPath)
{
    if (!replayPath || !HasRecording())
    {
        return;
    }

    std::string path = SidecarPath(replayPath);
    u16 stageCount = 0;
    for (i32 i = 0; i < STAGE_COUNT; i++)
    {
        if (!g_Frames[i].empty())
        {
            stageCount++;
        }
    }

    std::FILE *file = std::fopen(path.c_str(), "wb");
    if (!file)
    {
        return;
    }

    u32 magic = SIDECAR_MAGIC;
    u16 version = SIDECAR_VERSION;
    bool ok = std::fwrite(&magic, sizeof(magic), 1, file) == 1 &&
              std::fwrite(&version, sizeof(version), 1, file) == 1 &&
              std::fwrite(&stageCount, sizeof(stageCount), 1, file) == 1;

    for (i32 i = 0; ok && i < STAGE_COUNT; i++)
    {
        if (g_Frames[i].empty())
        {
            continue;
        }
        u8 stage = (u8)i;
        u8 reserved = 0;
        u32 count = (u32)g_Frames[i].size();
        ok = std::fwrite(&stage, 1, 1, file) == 1 && std::fwrite(&reserved, 1, 1, file) == 1 &&
             std::fwrite(&count, sizeof(count), 1, file) == 1 &&
             std::fwrite(g_Frames[i].data(), sizeof(MotionFrame), count, file) == count;
    }

    std::fclose(file);
    if (!ok)
    {
        std::remove(path.c_str());
    }
}

void BeginPlayback(const char *replayPath)
{
    Reset();
    g_Playing = true;

    if (!replayPath)
    {
        return;
    }
    std::string path = SidecarPath(replayPath);
    std::FILE *file = std::fopen(path.c_str(), "rb");
    if (!file)
    {
        return;
    }

    u32 magic = 0;
    u16 version = 0;
    u16 stageCount = 0;
    bool ok = std::fread(&magic, sizeof(magic), 1, file) == 1 &&
              std::fread(&version, sizeof(version), 1, file) == 1 &&
              std::fread(&stageCount, sizeof(stageCount), 1, file) == 1 && magic == SIDECAR_MAGIC &&
              version == SIDECAR_VERSION && stageCount <= STAGE_COUNT;

    for (i32 i = 0; ok && i < (i32)stageCount; i++)
    {
        u8 stage = 0;
        u8 reserved = 0;
        u32 count = 0;
        ok = std::fread(&stage, 1, 1, file) == 1 && std::fread(&reserved, 1, 1, file) == 1 &&
             std::fread(&count, sizeof(count), 1, file) == 1 && stage < STAGE_COUNT &&
             count <= MAX_FRAMES;
        if (!ok)
        {
            break;
        }
        g_Frames[stage].resize(count);
        if (count != 0 && std::fread(g_Frames[stage].data(), sizeof(MotionFrame), count, file) != count)
        {
            ok = false;
        }
    }

    std::fclose(file);
    if (!ok)
    {
        ClearFrames();
    }
}

bool NextFrame(i32 stage, f32 *vx, f32 *vy)
{
    if (!g_Playing || stage < 0 || stage >= STAGE_COUNT)
    {
        return false;
    }
    if (stage != g_PlayStage)
    {
        g_PlayStage = stage;
        g_PlayCursor = 0;
    }
    if (g_PlayCursor >= g_Frames[stage].size())
    {
        return false;
    }

    MotionFrame frame = g_Frames[stage][g_PlayCursor++];
    if ((frame.flags & 1) == 0)
    {
        return false;
    }
    *vx = (f32)frame.vx / VELOCITY_SCALE;
    *vy = (f32)frame.vy / VELOCITY_SCALE;
    return true;
}
} // namespace ReplayMotion
