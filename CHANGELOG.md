# Changelog

## 1.2.0 - 2026-12-27

- Android: TH08-style in-game **port menu**. The corner overlay now has TH15's
  pair of buttons: a thin transparent ≡ menu key and a round outlined Esc key,
  same sizes/order/alignment as TH15. A tap on ≡ (or Android KEYCODE_MENU)
  opens the port menu; Esc itself is only Esc (pause / back). The game loop and
  audio engine are suspended while the menu is open and resumed on close.
- Android: the old TH07-only gesture implementation in `src/Touch.cpp` is
  deleted and replaced by the shared TH10/TH15 gesture policy
  (`portable/input/TouchController.hpp`). The adapter follows TH10: any held
  finger shoots, a second finger focuses, dragging moves a bounded target that
  the player follows at the normal/focus speed, the dominant-hand black bar
  bombs, four fingers send Esc, menus use tap/swipe gestures, dialogue advances
  on tap and fast-forwards on hold, and left-handed/cheat-move settings still
  apply.
- Android: the optional on-screen buttons and the gesture system are now
  **mutually exclusive**. While the buttons are enabled (port menu -> Touch
  controls layout) a JNI flag switches the gesture policy off completely: no
  drag movement, menu swipes, second-finger focus, black-bar bomb, dialogue
  gesture or four-finger Esc. Only the on-screen buttons and the fixed corner
  Esc/≡ pair act on touch. Turning the buttons off restores gestures.
- Android: new port-menu button **"Allow both control schemes"**
  (`同时启用两种操纵方案`), OFF by default. While off, the on-screen buttons and
  the TH10 gesture system stay isolated exactly as above. While on, enabling
  the on-screen buttons no longer switches the gesture policy off: fingers on
  the canvas buttons drive the buttons, fingers on the SDL surface drive the
  gesture policy, and both contribute to the same frame's input. Stored in the
  `port` prefs as `touch_allow_both` and pushed to native through
  `nativeSetAllowBothControls`.
- Android: with **both control schemes on** and the on-screen **Z (Shot)**
  button enabled/shown, the gesture scheme's auto-fire is disabled: dragging on
  the surface still moves/focuses (and menus/dialogue gestures still work), but
  holding a surface finger no longer shoots; shooting comes from the on-screen
  Z button (or other keys). Java computes this from the touch main switch plus
  `TouchButtons.SHOT.visible` and pushes it via
  `nativeSetOverlayShotEnabled`; hiding the Z button or turning "both" off
  restores gesture auto-fire.
- Android: frame pacing switched from the software 60 fps sleep to real vsync:
  the GL swap interval is 1 on Android, and the activity asks the panel for a
  60 Hz mode (`preferredDisplayModeId`, plus `Surface.setFrameRate` at 60 Hz on
  API 30+). `GameWindow::Render` no longer sleeps when vsync is active; the old
  `SDL_DelayNS` limiter is only a fallback when swap interval is 0.
- Android: port-menu main UI is now aligned item-for-item with TH08
  `src/platform/portmenu.rs`: full-screen black alpha-150 dim, centered
  `Frame::popup` (16 pt inner margin, dark window fill/border, 6 pt radius),
  heading → 4 → weak paused → 12 → strong "  Resume  " → 4 → touch layout →
  4 → (TH07 extra: physical keys) → 4 → small weak key-back hint → 8 →
  Controller line → 4 → small weak version line; sizes use the TH08 zoom
  (640x480 reference) and neutral egui dark buttons (no pink accent).
- Android: optional **on-screen touch buttons** (OFF by default, enabled from
  the port menu). The custom-layout module is now copied from the TH15/TH10
  ports: `TouchButtons.java` (TH15's revised six-control set: Z Shot, B Bomb,
  Shift Focus, joystick movement, Enter Confirm hidden by default, Skip hidden
  by default; normalized centres, dp diameters, 0..1 opacity, 40-132 dp,
  8 dp size step, 0.10 opacity step, disabled opacity 0.20) and
  `TouchButtonOverlay.java` (full-screen Canvas overlay; every finger maps to
  its own control; edit mode dims the screen with 0x66000000, shows hidden
  controls as ghosts, drags the selected control and sends no game bits). The
  top floating editor bar is TH15's: selected status "Selected: label · N dp ·
  N% · Shown/Hidden" plus Smaller, Larger, Show / Hide, Less opaque, More
  opaque and Done; the touch page has the main switch, "Edit buttons and
  layout…", "Restore default layout" and one show/hide row per control. The
  touch page follows the launcher UI language (en / zh / ja) with TH15's
  strings. Only the selected-control highlight colour differs: sakura pink
  `0xFFFFB7C5` instead of TH15's `0xFFFFF6D9` / TH10's green. The same TH15
  action mask is pushed to native through `nativeSetOverlayActions` and mapped
  to TH07's buttons (Shot, Bomb, Focus, Up/Down/Left/Right, Enter, Skip, Esc).
  Layout is stored in the `port` prefs (`touch_button_layout`), enabled state
  keeps the existing `touch_buttons` pref. Pause/Back stays the fixed corner
  Esc + ≡ pair, not movable or customizable.
- Android: physical **keyboard / controller button remapping** (kept as an
  additional v1.2.0 feature): the port menu's Physical keys page binds Shoot,
  Bomb, Focus, Pause, Skip and the four directions to a keyboard key or pad
  button; a rebound action's old default keys stop acting (short Esc still
  pauses/goes back) and defaults can be restored.
- End of every stage: an explicit release sweep covers the stage-owned ANM
  slots (background, stage enemies/effects/text/faces), drops the finished
  stage's preloaded BGM buffers, and asks the Android allocator to return free
  pages (`mallopt(M_PURGE)` when available). The replay-motion sidecar vectors
  release their capacity when the run ends and its replay has been handled.
- Logic/perf cleanup: the focused Bomb resolves its homing target once per
  frame instead of rescanning the enemy list for every orb; opening the port
  menu cancels held on-screen keys before hiding the touch view (no stuck key
  state); saved touch-button centres are clamped inside the screen after a
  resize; Esc cannot be taken over by another action in the physical remap.
- Released versionName 1.2.0 / versionCode 10200.

## 1.1.1 - 2026-12-23

- Fix Reimu A's focused bomb homing onto Reimu instead of enemies: resolve the
  homing target from the live enemy list (nearest boss horizontally, otherwise
  the lowest enemy), skipping non-hittable and bomb-invisible enemies. Only
  fall back to the player's position when no targetable enemy is present.
- versionName 1.1.1, versionCode 10102 (v1.1.0 was 10101).

## 1.1.0 - 2026-12-13

- License: the port code is now MIT (was CC0-1.0 inherited from the upstream
  decompilation). Upstream remains CC0; vendored SDL3 / SDL_image / SDL_ttf keep
  their zlib licenses.
- Android: the redistributable build bundles the font and the two translation
  diff packs; the player supplies `th07.dat` (and optionally `thbgm.dat`) under
  `/sdcard/Android/data/com.zun.th07/files/`.
- Android: version name/code and ABI list can be set with `-Pth07.versionName`,
  `-Pth07.versionCode` and `-Pth07.abis`; the default remains arm64-v8a.
- Android: optional release signing through `android/keystore.properties`
  (ignored by git).
- Build: NDK pinned to `27.1.12297006` to match the maintained Windows
  toolchain (the 1.0.0 build used r28c).
- Replays: runs played with touch controls can be saved again. The exact
  per-frame drag movement goes into a port-only `<replay>.rpyv` sidecar, while
  the `.rpy` keeps the original format and records 8-way direction bits as a
  fallback for playback without the sidecar.
- Android: added a TH095-style start screen (data status, SAF import for
  `th07.dat` / `thbgm.dat`, start button, controls help). The
  SDL activity is no longer exported; the launcher is the only entry point.
- Fix: `TH_EXTERNAL_ASSETS` builds appended the game data path without a
  separator (`.../filesth07.dat`). `FileSystem::GetBasePath` now inserts the
  missing `/`, so external data is actually found.
- Touch controls follow the TH10 port: handedness setting (Esc corner and bomb
  bar side), bomb only on the dominant-hand bar, a round Esc overlay button,
  and a cheat-movement option (1:1 drag, no focus speed limit). Esc now also
  backs out of menus.
- `msgothic.ttc` is bundled in both the public and the full package. The
  launcher copies it into the external data directory on first launch; the
  public APK therefore needs only `th07.dat` (and optionally `thbgm.dat`).
- Launcher: language switch, handedness and cheat-movement toggles, a "check
  again" button, and the site label is now "官网" / "Official site".
- Game data language (TH08-style diff packs): Japanese `th07.dat` is the base,
  `th07_zh.dat` / `th07_en.dat` hold only the entries that differ (40 and 32
  entries, about 3 MB each). The launcher selects the language and the game
  overlays the pack at load time; missing packs fall back to Japanese.
- The font and both translation diff packs are bundled in the public package
  too; only `th07.dat` / `thbgm.dat` are imported. The start screen keeps a
  persistent pink start button at the bottom, and quitting the game returns to
  the start screen instead of closing the app.
- Fix Chinese dialogue mojibake: the Chinese 1.00b data stores text as GBK, not
  Shift-JIS. `TextHelper` now converts GBK to UTF-8 when the selected data
  language is Chinese (generated table in `src/gbk2utf8.cpp`).
- Keep bundled `.dat`/`.ttc` assets uncompressed (`androidResources.noCompress`).
  The game reopens and seeks inside `th07.dat` for every file, and seeking in a
  compressed APK asset is O(size); this removes the long startup and the
  multi-second hitch when a spell card loads.
- Dialogue advances with a normal tap instead of a 500 ms hold.
