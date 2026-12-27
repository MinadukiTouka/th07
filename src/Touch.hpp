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
// TH15 action mask pushed from the on-screen buttons overlay (TouchButtonOverlay).
void SetOverlayActions(u32 mask);
} // namespace Touch
