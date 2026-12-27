#include "Touch.hpp"

#include <SDL3/SDL_events.h>
#include <SDL3/SDL_timer.h>
#include <atomic>
#include <cmath>
#include <set>

#include "../portable/input/TouchController.hpp"
#include "Controller.hpp"
#include "GameManager.hpp"
#include "GameWindow.hpp"
#include "Gui.hpp"
#include "Player.hpp"
#include "PortConfig.hpp"

#ifdef __ANDROID__
#include <jni.h>
#endif

namespace
{
// The standardized TH10/TH15 gesture policy (portable/input/TouchController.hpp).
// This file is only the TH07 adapter: it supplies game state and translates the
// policy's virtual keys and movement target into TH07's button bits / player
// delta interface. The previous TH07-only gesture implementation is gone.
touhou::input::TouchController g_Gestures;
std::set<int> g_Fingers;      // pointers currently down on the SDL surface
u64 g_FireUntil = 0;          // ms; 180 ms shot grace after the last finger lifts
u32 g_BombSerial = 0;         // dominant-hand black bar bomb taps
float g_TargetX = 0.0f;
float g_TargetY = 0.0f;
bool g_MotionActive = false;

bool g_UsedThisRun = false;
bool g_BombedWithTouch = false;
bool g_LeftHanded = false;
bool g_CheatMove = false;
bool g_SettingsLoaded = false;

// The optional on-screen buttons and the gesture system are two alternative
// control schemes (only one is active at a time). While the buttons are
// enabled (port menu -> Touch controls layout) every finger event on the SDL
// surface is ignored and the gesture policy is switched off completely.
std::atomic<bool> g_OverlayButtons{false};
// "Enable both control schemes": when false (default) the gesture system is
// switched off while the on-screen buttons are enabled. When true the gesture
// policy keeps running alongside the buttons (fingers on the buttons are
// consumed by the Java overlay; fingers on the SDL surface drive gestures).
std::atomic<bool> g_AllowBothControls{false};
// Whether the on-screen Shot (Z) button is currently shown/enabled. When both
// control schemes are on together and this Z button is enabled, the gesture
// policy must not auto-fire (Z shooting is the on-screen button's job then).
std::atomic<bool> g_OverlayShotEnabled{false};
// TH15 bit layout pushed from Java TouchButtonOverlay.current mask
// (Shot 1, Bomb 2, Focus 8, Up 0x10, Down 0x20, Left 0x40, Right 0x80,
// Pause 0x100, Skip 0x200, Confirm 0x80000).
std::atomic<u32> g_OverlayActions{0};

u16 OverlayButtonBits()
{
    const u32 mask = g_OverlayActions.load(std::memory_order_acquire);
    u16 buttons = 0;
    if (mask & 0x00001u) buttons |= TH_BUTTON_SHOOT;  // Z
    if (mask & 0x00002u) buttons |= TH_BUTTON_BOMB;   // X
    if (mask & 0x00008u) buttons |= TH_BUTTON_FOCUS;  // Shift
    if (mask & 0x00010u) buttons |= TH_BUTTON_UP;
    if (mask & 0x00020u) buttons |= TH_BUTTON_DOWN;
    if (mask & 0x00040u) buttons |= TH_BUTTON_LEFT;
    if (mask & 0x00080u) buttons |= TH_BUTTON_RIGHT;
    if (mask & 0x00100u) buttons |= TH_BUTTON_MENU;   // Esc / back
    if (mask & 0x00200u) buttons |= TH_BUTTON_SKIP;   // Ctrl
    if (mask & 0x80000u) buttons |= TH_BUTTON_ENTER;
    return buttons;
}

bool IsGameplayContext()
{
    return g_GameManager.notInMenu && !g_GameManager.isInPauseMenu &&
           !g_GameManager.isInRetryMenu && !g_GameManager.replay &&
           !g_Gui.HasCurrentMsgIdx();
}

bool ShiftHeld()
{
    const bool *keys = SDL_GetKeyboardState(nullptr);
    return keys && (keys[SDL_SCANCODE_LSHIFT] || keys[SDL_SCANCODE_RSHIFT]);
}

void GetWindowSize(i32 *w, i32 *h)
{
    *w = 640;
    *h = 480;
    if (g_GameWindow.window)
    {
        SDL_GetWindowSize(g_GameWindow.window, w, h);
    }
}

void GetContainedRenderRect(f32 *outX, f32 *outY, f32 *outW, f32 *outH, f32 *outScale)
{
    i32 winW, winH;
    GetWindowSize(&winW, &winH);

    f32 sx = (f32)winW / 640.0f;
    f32 sy = (f32)winH / 480.0f;
    f32 scale = sx < sy ? sx : sy;

    f32 rw = 640.0f * scale;
    f32 rh = 480.0f * scale;
    f32 rx = ((f32)winW - rw) * 0.5f;
    f32 ry = ((f32)winH - rh) * 0.5f;

    *outX = rx;
    *outY = ry;
    *outW = rw;
    *outH = rh;
    *outScale = scale;
}

void FingerToWindowPx(const SDL_TouchFingerEvent &f, f32 *px, f32 *py)
{
    i32 winW, winH;
    GetWindowSize(&winW, &winH);
    *px = f.x * (f32)winW;
    *py = f.y * (f32)winH;
}

// SDL reports touches normalised to the whole surface; the gesture policy
// wants the 640x480 picture. Deliberately not clamped: a drag may run into the
// black bar and must keep moving the target until the playfield bounds stop it.
bool FingerToPicture(const SDL_TouchFingerEvent &f, f32 *nx, f32 *ny)
{
    f32 px, py;
    FingerToWindowPx(f, &px, &py);
    f32 rx, ry, rw, rh, scale;
    GetContainedRenderRect(&rx, &ry, &rw, &rh, &scale);
    if (rw <= 0.0f || rh <= 0.0f)
    {
        return false;
    }
    *nx = (px - rx) / rw;
    *ny = (py - ry) / rh;
    return true;
}

bool IsBombZone(f32 px, f32 py)
{
    i32 winW, winH;
    GetWindowSize(&winW, &winH);

    f32 rx, ry, rw, rh, scale;
    GetContainedRenderRect(&rx, &ry, &rw, &rh, &scale);

    // TH10-style: only the black bar on the dominant-hand side bombs.
    if (rx > 1.0f)
    {
        return Touch::IsLeftHanded() ? (px < rx) : (px > (f32)winW - rx);
    }

    // Full-bleed screens have no black bars; keep a narrow edge strip.
    return Touch::IsLeftHanded() ? (px < (f32)winW * 0.12f)
                                 : (px > (f32)winW * 0.88f);
}

touhou::input::TouchState GetTouchState()
{
    touhou::input::TouchState s;
    s.instance = g_GameManager.currentStage;
    s.x = g_Player.pos.x;
    s.y = g_Player.pos.y;

    // The policy scales the drag target by slow/fast while focusing; TH07's
    // Player::HandlePlayerInputs then applies its own speed cap and bounds.
    s.fast = 1.0f;
    s.slow = 1.0f;
    if (g_Player.shooterData && g_Player.shooterData->speed > 0.0f)
    {
        s.fast = g_Player.shooterData->speed;
        s.slow = g_Player.shooterData->speedFocus > 0.0f ? g_Player.shooterData->speedFocus
                                                         : g_Player.shooterData->speed;
    }

    s.min_x = g_GameManager.playerMovementAreaTopLeftPos.x;
    s.min_y = g_GameManager.playerMovementAreaTopLeftPos.y;
    s.max_x = s.min_x + g_GameManager.playerMovementAreaSize.x;
    s.max_y = s.min_y + g_GameManager.playerMovementAreaSize.y;

    if (g_GameManager.replay)
    {
        s.context = 3;
        return s;
    }
    if (!g_GameManager.isInPauseMenu && !g_GameManager.isInRetryMenu &&
        g_Gui.HasCurrentMsgIdx())
    {
        s.context = 2;
        return s;
    }
    if (g_GameManager.notInMenu && !g_GameManager.isInPauseMenu &&
        !g_GameManager.isInRetryMenu)
    {
        s.context = 1;
        s.ready = g_Player.shooterData != nullptr &&
                  g_Player.playerState != PLAYER_STATE_DEAD &&
                  g_Player.playerState != PLAYER_STATE_SPAWNING;
        return s;
    }
    s.context = 0;
    return s;
}
} // namespace

void Touch::LoadSettings()
{
    g_SettingsLoaded = true;
    PortConfig::Load();
    g_LeftHanded = PortConfig::LeftHanded();
    g_CheatMove = PortConfig::CheatMove();
}

bool Touch::IsLeftHanded()
{
    if (!g_SettingsLoaded)
    {
        LoadSettings();
    }
    return g_LeftHanded;
}

bool Touch::IsCheatMove()
{
    if (!g_SettingsLoaded)
    {
        LoadSettings();
    }
    return g_CheatMove;
}

void Touch::ResetRunUsage()
{
    LoadSettings();
    g_UsedThisRun = false;
    g_BombedWithTouch = false;
}

bool Touch::WasUsedThisRun()
{
    return g_UsedThisRun;
}

bool Touch::UsedTouchToBomb()
{
    return g_BombedWithTouch;
}

void Touch::SetOverlayButtonsEnabled(bool enabled)
{
    g_OverlayButtons.store(enabled, std::memory_order_release);
}

void Touch::SetAllowBothControls(bool allow)
{
    g_AllowBothControls.store(allow, std::memory_order_release);
}

void Touch::SetOverlayShotEnabled(bool enabled)
{
    g_OverlayShotEnabled.store(enabled, std::memory_order_release);
}

void Touch::SetOverlayActions(u32 mask)
{
    g_OverlayActions.store(mask, std::memory_order_release);
}

void Touch::CancelTouches()
{
    g_Gestures.reset();
    g_Fingers.clear();
    g_FireUntil = 0;
    g_BombSerial = 0;
    g_MotionActive = false;
    g_BombedWithTouch = false;
}

void Touch::FingerDown(const SDL_TouchFingerEvent &f)
{
    if (g_OverlayButtons.load(std::memory_order_acquire) &&
        !g_AllowBothControls.load(std::memory_order_acquire))
    {
        return;
    }

    f32 px, py;
    FingerToWindowPx(f, &px, &py);

    g_Fingers.insert((int)f.fingerID);
    g_FireUntil = SDL_GetTicks() + 180;

    if (IsGameplayContext())
    {
        g_UsedThisRun = true;
        // TH10 scheme: a tap on the dominant-hand black bar is Bomb. The
        // other bar stays drag space and this finger is not forwarded.
        if (IsBombZone(px, py))
        {
            ++g_BombSerial;
            return;
        }
    }

    f32 nx, ny;
    if (!FingerToPicture(f, &nx, &ny))
    {
        return;
    }
    g_Gestures.pointer(0, (int)f.fingerID, nx, ny, SDL_GetTicks(), GetTouchState(),
                       ShiftHeld());
}

void Touch::FingerUp(const SDL_TouchFingerEvent &f)
{
    if (g_OverlayButtons.load(std::memory_order_acquire) &&
        !g_AllowBothControls.load(std::memory_order_acquire))
    {
        return;
    }

    g_Fingers.erase((int)f.fingerID);
    if (!g_Fingers.empty())
    {
        g_FireUntil = SDL_GetTicks() + 180;
    }

    f32 nx, ny;
    if (!FingerToPicture(f, &nx, &ny))
    {
        return;
    }
    g_Gestures.pointer(2, (int)f.fingerID, nx, ny, SDL_GetTicks(), GetTouchState(),
                       ShiftHeld());
}

void Touch::FingerMotion(const SDL_TouchFingerEvent &f)
{
    if (g_OverlayButtons.load(std::memory_order_acquire) &&
        !g_AllowBothControls.load(std::memory_order_acquire))
    {
        return;
    }

    f32 nx, ny;
    if (!FingerToPicture(f, &nx, &ny))
    {
        return;
    }
    g_Gestures.pointer(1, (int)f.fingerID, nx, ny, SDL_GetTicks(), GetTouchState(),
                       ShiftHeld());
}

u16 Touch::GetButtonBits()
{
    const bool overlay = g_OverlayButtons.load(std::memory_order_acquire);
    const bool allowBoth = g_AllowBothControls.load(std::memory_order_acquire);
    const u64 now = SDL_GetTicks();

    g_BombedWithTouch = false;

    if (overlay && !allowBoth)
    {
        // On-screen buttons own the touch input: no gesture actions at all.
        g_Gestures.enabled = false;
        g_Gestures.reset();
        g_Fingers.clear();
        g_FireUntil = 0;
        g_BombSerial = 0;
        g_MotionActive = false;
        if (IsGameplayContext())
        {
            g_UsedThisRun = true;
        }
        return OverlayButtonBits();
    }

    g_Gestures.enabled = true;
    g_Gestures.unlimited = g_CheatMove;

    const bool shift = ShiftHeld();
    const bool slow = g_Fingers.size() > 1 || shift;
    // Both schemes on + the on-screen Z (Shot) button enabled: the gesture
    // scheme must not auto-fire. Dragging still moves; Z is the shot button.
    const bool overlayShot = g_OverlayShotEnabled.load(std::memory_order_acquire);
    const bool suppressGestureFire = overlay && allowBoth && overlayShot;
    const bool firing = !suppressGestureFire && (!g_Fingers.empty() || now < g_FireUntil);
    g_Gestures.controls(firing, slow, g_BombSerial, 0, 0.0f, 0.0f);

    const bool *keyState = SDL_GetKeyboardState(nullptr);
    const bool arrows = keyState &&
                        (keyState[SDL_SCANCODE_UP] || keyState[SDL_SCANCODE_DOWN] ||
                         keyState[SDL_SCANCODE_LEFT] || keyState[SDL_SCANCODE_RIGHT]);
    const touhou::input::TouchState state = GetTouchState();
    const touhou::input::TouchSample sample = g_Gestures.sample(state, now, shift, arrows);

    g_MotionActive = sample.motion != 0 && state.context == 1 && state.ready;
    g_TargetX = sample.x;
    g_TargetY = sample.y;

    u16 buttons = 0;
    if (sample.keys[90]) buttons |= TH_BUTTON_SHOOT;   // Z (shoot / confirm)
    if (sample.keys[88]) buttons |= TH_BUTTON_BOMB;    // X (bomb)
    if (sample.keys[16]) buttons |= TH_BUTTON_FOCUS;   // Shift (focus)
    if (sample.keys[27]) buttons |= TH_BUTTON_MENU;    // Esc (pause / back)
    if (sample.keys[17]) buttons |= TH_BUTTON_SKIP;    // Ctrl (fast dialogue)
    if (sample.keys[37]) buttons |= TH_BUTTON_LEFT;
    if (sample.keys[38]) buttons |= TH_BUTTON_UP;
    if (sample.keys[39]) buttons |= TH_BUTTON_RIGHT;
    if (sample.keys[40]) buttons |= TH_BUTTON_DOWN;
    if (sample.keys[88])
    {
        g_BombedWithTouch = true;
    }
    return buttons | OverlayButtonBits();
}

bool Touch::IsFocus()
{
    // Focus is carried by TH_BUTTON_FOCUS; no code uses this query any more.
    return false;
}

bool Touch::GetPlayerDelta(f32 *dx, f32 *dy)
{
    if (!g_MotionActive)
    {
        *dx = 0.0f;
        *dy = 0.0f;
        return false;
    }
    // Target-based policy translated to TH07's delta interface: the remaining
    // movement is always the distance from the player to the policy's target.
    *dx = g_TargetX - g_Player.pos.x;
    *dy = g_TargetY - g_Player.pos.y;
    return true;
}

void Touch::SetPlayerDelta(f32 dx, f32 dy)
{
    // TH07's old delta scratch state is gone: the policy's target is
    // authoritative and GetPlayerDelta recomputes the remainder each tick.
    (void)dx;
    (void)dy;
}

void Touch::ConsumePlayerDelta(f32 dx, f32 dy)
{
    (void)dx;
    (void)dy;
}

#ifdef __ANDROID__
// Called from PerfectCherryBlossom when the optional on-screen buttons are
// enabled/disabled (port menu). While enabled the gesture system is off.
extern "C" JNIEXPORT void JNICALL
Java_com_zun_th07_PerfectCherryBlossom_nativeSetTouchButtons(JNIEnv *, jclass, jboolean enabled)
{
    Touch::SetOverlayButtonsEnabled(enabled != 0);
}

// TH15-style action mask from the on-screen buttons overlay (TouchButtonOverlay).
extern "C" JNIEXPORT void JNICALL
Java_com_zun_th07_PerfectCherryBlossom_nativeSetOverlayActions(JNIEnv *, jclass, jint mask)
{
    Touch::SetOverlayActions((u32)mask);
}

extern "C" JNIEXPORT void JNICALL
Java_com_zun_th07_PerfectCherryBlossom_nativeSetAllowBothControls(JNIEnv *, jclass,
                                                                  jboolean allow)
{
    Touch::SetAllowBothControls(allow != 0);
}

extern "C" JNIEXPORT void JNICALL
Java_com_zun_th07_PerfectCherryBlossom_nativeSetOverlayShotEnabled(JNIEnv *, jclass,
                                                                   jboolean enabled)
{
    Touch::SetOverlayShotEnabled(enabled != 0);
}
#endif
