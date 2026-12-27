# th07

> **Touhou 7 (Perfect Cherry Blossom) SDL3 Android Port**
>
> This is an unofficial, non-profit technical research project. It is not affiliated with Team Shanghai Alice or ZUN in any way.
>
> Touhou 7 ~ Perfect Cherry Blossom is © Team Shanghai Alice / ZUN. This project claims no rights over the original game data. Users must legally own the original game and may use this project only for personal, non-commercial purposes. Do not upload, host, share, or distribute the original game data in any form.

> **东方妖妖梦 SDL3 安卓移植**
>
> 本项目为非官方、非盈利的技术研究项目，与上海爱丽丝幻乐团及 ZUN 无任何关联。
>
> 《东方妖妖梦 ～ Perfect Cherry Blossom.》的著作权归上海爱丽丝幻乐团及 ZUN 所有。本项目不声称对原作游戏数据拥有任何权利，使用者必须合法持有原作游戏，并仅可在个人、非商业环境中使用本项目；不得利用本项目在互联网上上传、托管、共享或以任何形式分发原版游戏数据。

> **東方妖々夢 SDL3 Android 移植**
>
> 本プロジェクトは非公式・非営利の技術研究プロジェクトであり、上海アリス幻樂団および ZUN とは一切関係ありません。
>
> 『東方妖々夢 ～ Perfect Cherry Blossom.』の著作権は上海アリス幻樂団および ZUN に帰属します。本プロジェクトは原作ゲームデータに関するいかなる権利も主張しません。利用者は原作ゲームを合法的に所持している必要があり、本プロジェクトは個人的・非商業的な環境でのみ使用できます。原作ゲームデータをインターネット上にアップロード、ホスト、共有、またはいかなる形式でも配布してはなりません。

---

## 免责 / Disclaimer / 免責

本项目按“现状”提供，不提供任何明示或暗示的担保。
This project is provided "as is", without warranty of any kind, express or implied.
本プロジェクトは「現状のまま」提供され、明示・暗示を問わずいかなる保証も行いません。

若权利人认为本项目侵犯其权益，请联系 3658949146@qq.com，我将立即配合处理。
If any rights holder believes this project infringes their rights, please contact 3658949146@qq.com and I will cooperate immediately.
権利者が本プロジェクトによって権利を侵害されたと考える場合は、3658949146@qq.com までご連絡ください。直ちに対応いたします。

---

A cross-platform port of 東方妖々夢　～ Perfect Cherry Blossom 1.00b by Team Shanghai Alice using SDL3 and OpenGL ES.

This is the reallyportable branch of the Touhou 7 decompilation. This is where changes go that I thought were too big for the standard portable branch, like migrating to SDL3, web support, mobile support, decoupling render speed from logic speed, etc.

Compared to the portable branch, this branch:
- Supports building for web using Emscripten
- Includes touch screen controls for any device with a touch screen (controls see below)
- Uses SDL3 as opposed to SDL2
- macOS/iOS support
- Android support
- High framerate support

This is a (sometimes) drop-in replacement for the original Touhou 7 binary that plays identically to the original, but is more portable to other platforms outside of Windows. There are a few bugs/incompatibilities though, namely:

- You cannot load into stages on big endian machines. This is because the way ecl files, stg files, etc. are loaded in the original game is not endian independent, resulting in it breaking on any system not on little endian.
- Text rendering looks off. To be clear it does "work" but the text looks too big.
- Some features that the original game had, like 16 bit color mode, midi output, etc. are outright unimplemented. This may or may not be "fixed" later, but the focus currently is to produce a playable game.

Work is currently being done to transition the game over to being more platform-independent.

## Building

### Dependencies

- cmake
- SDL3 (SDL3, SDL3_ttf, and SDL3_image)
- OpenGL ES 3.0+
- A compiler that supports C++17
- A little endian machine

#### Desktop

Run cmake on this repo, then build with whatever generator you chose.

You will also need to add a copy of `msgothic.ttc` into your game directory if you are not running this on Windows or otherwise don't have the "ＭＳ ゴシック" font installed.

If you are using macOS and NOT building in standalone mode, you will need to create a directory named "assets", then move `th07.dat`, `thbgm.dat` and `msgothic.ttc` into it at build time, since it's compiled as an app bundle instead of a standalone executable.

#### Standalone mode

If you prefer to build the game in standalone mode (for example, you plan to redistribute the executable, or for some reason don't have the assets at build time), pass `-DTH_EXTERNAL_ASSETS=ON` to cmake. This will have different effects depending on the OS.

- Linux and Windows: No effect, since they're already running in standalone mode.
- macOS: Builds the game as a standalone binary without any prepacked assets. You're expected to have all assets in the same directory as the application at runtime.
- iOS: Builds the game as a bundle without any prepacked assets. You are expected to have the assets `th07.dat`, `thbgm.dat`, and `msgothic.ttc` available in the Documents directory of the game (the folder available in Files), otherwise the game won't start.
- Android: Builds the game as a bundle without any prepacked assets. The assets `th07.dat`, `thbgm.dat`, and `msgothic.ttc` should be available in the externally available storage, otherwise the game won't start. This folder is available somewhere like `/storage/sdcard0/Android/data/com.zun.th07/files`.

#### Non-desktop

Usually these will require using the vendored SDL modules and prepacked assets. This is because they require, for example, being ran as part of a bundle instead of desktop platforms that run as standalone binaries. Clone the repo recursively with submodules.

Afterwards, create a directory named "assets" in the root of the repo, and move the files `th07.dat` and `thbgm.dat` from the original game, as well as a copy of `msgothic.ttc` for text rendering. This is not required if you are building the game standalone as described earlier.

On mobile platforms specifically, you might want it to have the icon of the original game. In order to do this, you'll need to extract the ico from the original `th07.exe`, and place it into the mipmap icon folders of the android project. You can use `icoextract` to do this.

Firstly, you have to install `icoextract`. You can do this using `pip`, as in `pip install icoextract`.

Afterwards, get an original copy of `th07.exe`. Then run `icoextract -i 105 th07.exe ic_launcher.ico`. Convert that ico file into a png file using imagemagick or whatever.

Or you could just get it from the [touhou wiki](https://en.touhouwiki.net/wiki/File:Icon_th07.png) who really cares anyways

##### Android

Before building the game, you'll want it to have the icon of the original game. The build will fail if you don't have an icon (since there isn't any bundled).

Move that png from earlier over to `android/app/src/main/res/mipmap-mdpi`.

Open the `android` folder in Android Studio, and build.

For a redistributable build, pass `-PTH_EXTERNAL_ASSETS` to Gradle. The resulting
APK bundles the font and the two translation diff packs but no official game
data; players put `th07.dat` and `thbgm.dat` under
`/storage/emulated/0/Android/data/com.zun.th07/files/` before the first launch.
Without the flag the build bundles the game data as well, which is only
acceptable for personal use.

On Android the app opens on a small start screen (the same pattern as the TH08 /
TH095 ports): it shows the data directory and the status of the files, offers
"Import th07.dat / thbgm.dat" through the system document picker, and only
starts the game once `th07.dat` is present (or bundled in a full build). The
font is always bundled and copied to the data directory on first launch. The
start button stays pinned to the bottom of the screen; quitting the game returns
to this screen instead of closing the app.

Game data language: the Japanese 1.00b `th07.dat` is the base; the Chinese and
English releases are stored as diff packs (`th07_zh.dat`, `th07_en.dat`, only
the entries that differ from the base) and both are bundled in the APK. Pick
the language on the start screen; the archive is read with the base first and
the diff pack overlaid on top.

##### iOS

Generate the project with `cmake -G Xcode -DCMAKE_SYSTEM_NAME=iOS ..`. Then, find the generated xcodeproj and open it up in Xcode. Set your Development Team and build.

You'll also need to upscale your png from earlier to 1024x1024 so that it can be included as a valid app icon in the asset catalog, if you do plan to have an icon.

##### Emscripten

In the build directory, run `emcmake` and build as usual. You'll find the built webpage in the directory as your build directory. 

## Controls

Controls are identical to the original game for non-touch users.

For touch users there are two alternative control schemes and only one is active
at a time: the gesture system and the optional on-screen buttons. The gesture
system is the same standardized TH10/TH15 policy (`portable/input/TouchController.hpp`):

On menus, swipe in any direction to move the select cursor, tap for select and
tap with two fingers for back. During gameplay, hold any finger to shoot, drag
to move (the target follows the finger; focusing slows it), hold a second finger
to focus, and bomb by tapping the black bar on your dominant-hand side (right
side by default). Four fingers send Esc. Tap during dialogue to advance or hold
to fast-forward. The start screen can flip the handedness and enable cheat
movement (1:1 drag without the focus speed limit).

Tap the ≡ menu key (Android KEYCODE_MENU also works) to open the port menu.
The corner Esc + ≡ pair uses TH15's style and relative position; Esc only sends
Esc. The game is held and its audio paused while the menu is open. The menu's
On-screen touch buttons page turns on the optional touch overlay (OFF by
default). The buttons and their layout editor are copied from the TH15 port
(the same module as TH10): the revised set of six controls is Z (Shot), B
(Bomb), Shift (Focus), a joystick (movement, replacing four arrow buttons),
Enter (Confirm, hidden by default) and Skip (Ctrl, hidden by default). The
overlay is a full-screen canvas drawn over the game; hidden controls remain as
dim outlines in edit mode. The top floating editor bar shows the selected
control's size/opacity/visibility and offers Smaller / Larger / Show / Hide /
Less opaque / More opaque / Done; above it the touch page toggles the main
switch, edits the layout, restores the default layout and shows/hides each
control. Only the selected-control highlight colour differs from TH15/TH10: it
is sakura pink (#FFB7C5) instead of TH15's #FFF6D9 or TH10's green. Pause/Back
is not a touch button: it stays the fixed corner Esc + ≡ pair (not movable or
customizable). Short Esc still pauses/goes back as usual.
**While the on-screen buttons are enabled the gesture system is switched off
completely** (no drag movement, menu swipes, second-finger focus, black-bar bomb,
dialogue tap/hold or four-finger Esc); only those buttons, the joystick and the
fixed corner Esc/≡ pair act on touch. Turn the buttons off to get gestures back.
The touch settings page has an opt-in switch "Allow both control schemes"
(OFF by default): when it is on, enabling the on-screen buttons keeps the TH10
gesture system active as well, so the canvas buttons and surface gestures work
side by side.
If that switch is on and the on-screen Z (Shot) button is enabled/shown, the
gesture scheme's auto-fire is turned off: dragging on the surface still moves,
but holding a finger there no longer shoots — use the Z button for shooting.
Hiding the Z button (or turning the both-schemes switch off) restores auto-fire.

Frame pacing uses real vsync: Android requests a 60 Hz display mode
(`preferredDisplayModeId` plus `Surface.setFrameRate(60, FIXED_SOURCE)`) and the
GL swap interval is 1. The old sleep-based 60 fps limiter is only a fallback for
platforms that report swap interval 0.

The port menu's Physical keys page keeps the extra keyboard/controller remap:
bind Shoot, Bomb, Focus, Pause, Skip or a direction to a keyboard key or pad
button; old defaults of a rebound action stop acting and defaults can be
restored.

Touch-drag movement is also written to a port-only `.rpyv` sidecar next to the
replay (the same approach as the TH08 and TH10 ports). The `.rpy` file keeps the
original format and additionally records 8-way direction bits, so it still
plays with a keyboard and in the original game; the sidecar restores the exact
touch movement on this port. Replays without a sidecar fall back to those bits.

## Todo

- Try to get the text rendering closer to the original
- Make the game endian independent

## License

The port code in this repository is released under the MIT License (see
[LICENSE](LICENSE)). It is derived from [some100/th07](https://github.com/some100/th07),
which is dedicated to the public domain under CC0-1.0.

Vendored SDL3, SDL_image and SDL_ttf remain under their upstream zlib licenses.
The original game data (`th07.dat`, `thbgm.dat`, `msgothic.ttc`) is not part of
this repository and is not covered by the MIT license; it is © Team Shanghai
Alice / ZUN and must not be redistributed.

## Credits

- The earlier [decompilation for th06](https://github.com/GensokyoClub/th06), used as a source of shared types, function names, file names, source organization, basically everything. Because EoSD and PCB are so similar architecturally, the pre-existing th06 decompilation could be used as a direct reference for reverse engineering th07.

- The [decompilation for th08](https://github.com/GensokyoClub/th08) for the complete and actually readable LZSS implementation. Basically nothing changed from th07 to th08 at least in this regard, so it made it much simpler.

- EstexNT for porting the [var_order pragma](https://gist.github.com/EstexNT/e98a1384b906a3eedaaa3eeb7e58cd9d) to MSVC 7, which is used extensively throughout this project.
