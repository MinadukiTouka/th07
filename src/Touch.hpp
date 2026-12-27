#pragma once

#include "inttypes.hpp"
#include <SDL3/SDL.h>

namespace Touch
{
constexpr i32 DEATHBOMB_TOLERANCE = 5;

void FingerDown(const SDL_TouchFingerEvent &f);
void FingerUp(const SDL_TouchFingerEvent &f);
void FingerMotion(const SDL_TouchFingerEvent &f);

u16 GetButtonBits();

bool IsFocus();

bool GetPlayerDelta(f32 *dx, f32 *dy);
void SetPlayerDelta(f32 dx, f32 dy);
void ConsumePlayerDelta(f32 dx, f32 dy);

bool WasUsedThisRun();
bool UsedTouchToBomb();
bool IsLeftHanded();
bool IsCheatMove();
void LoadSettings();
void ResetRunUsage();
void CancelTouches();

// The optional on-screen buttons and the gesture system are alternatives:
// while the buttons are enabled the TH10 gesture policy is switched off.
void SetOverlayButtonsEnabled(bool enabled);
// Optional escape hatch: allow the gesture policy and the on-screen buttons
// to run at the same time (default off, i.e. the two schemes are isolated).
void SetAllowBothControls(bool allow);
// TH15 action mask pushed from the on-screen buttons overlay (TouchButtonOverlay).
void SetOverlayActions(u32 mask);
} // namespace Touch
