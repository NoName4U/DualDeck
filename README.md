# DualDeck

Play the PC games you own on Steam, Epic, GOG and Amazon on a dual-screen Android handheld.

DualDeck is a personal fork of [GameNative](https://github.com/utkarshdalal/GameNative), rebuilt
around two screens: a home screen styled after the 3DS, with the selected game on the top screen and
your library on the bottom one. It runs games the same way GameNative does, through Wine, Box64 and FEX.

> **Status: no longer actively developed.** The code is here as it stands, for anyone who wants to
> fork it. All of the work is on the
> [`claude/dual-screen-library`](https://github.com/NoName4U/dualdeck/tree/claude/dual-screen-library)
> branch; `master` is older.

## Screenshots

Top and bottom screen, as on a Retroid Pocket Duo. These were rendered from the app's code with
stand-in games, so the cover art shows as plain tiles; on a device it comes from the stores.

| Home, dark | Home, light |
| --- | --- |
| ![Home screen, dark theme](docs/screenshots/home-dark.png) | ![Home screen, light theme](docs/screenshots/home-light.png) |

| Downloading | Keyboard on the bottom screen | First-run setup |
| --- | --- | --- |
| ![Download scene](docs/screenshots/download.png) | ![On-screen keyboard](docs/screenshots/keyboard.png) | ![Setup](docs/screenshots/setup.png) |

## Devices

DualDeck was made for these handhelds:

- Retroid Pocket Duo
- Retroid Pocket Duo Lite / Lite+
- AYN Thor
- Anbernic RG DDS

It also runs on any 64-bit Android 10+ device. With only one screen it uses the single-screen
library.

## What's different from GameNative

**Two screens**

- A home screen styled after the 3DS. The top screen shows the selected game; the bottom screen
  shows your library as a grid of tiles. There's a black (OLED) theme and a cream light theme.
- A keyboard on the bottom screen whenever a text field needs one. You can type with the
  controller (D-pad to move, A to type, B or X to delete).
- First-run setup on both screens: sign in to your stores (the Steam QR code or password shows
  on the top screen) and choose where games install.
- A download screen where colored gems drop into the game's tile as it fills, with soft sounds
  you can mute. Tap a game in the queue to download it first.
- Zen Mode: turn both screens off and keep the home music playing.

**Under the hood**

- Retroid Pocket Duo (Adreno 722): the Turnip Duo graphics driver is the default and installs
  itself on first launch. The system driver showed a black screen in some games.
- Faster loading from SD cards is on by default. Without it, Portal took 5–10 minutes to reach
  its menu from an SD card.
- Install games on the device, an SD card or any folder you choose (Settings → Storage).
- Steam games launch the game's real program, not a modding tool that ships next to it.
- DXVK settings reach older DXVK versions (1.x) too, and DirectX 9 games have a
  **Lower memory use** switch.
- Save logcat (Settings → Debug) includes Android's reason for the app's last few closes and a
  memory reading every 2 seconds from the last game, so low-memory kills are easy to spot.
- Updates come from this repository's releases and are checked and installed from inside the app.
- No ads, analytics, accounts or memberships, and no calls to the GameNative API.
- Shader caches are built and kept on the device.

DualDeck uses its own app ID (`io.dualdeck.ds`), so it installs alongside GameNative.

## What was tested on a Retroid Pocket Duo

- **Balatro:** runs with the Turnip Duo driver (black screen with the system driver).
- **Portal:** runs at 60 FPS. The first load is slow from an SD card, much faster with
  faster SD loading on.
- **A Hat in Time:** does not run. Android closes the app for low memory during the first
  load. This was being investigated when development stopped.

The first-run setup, the folder picker and the download queue were built and tested in an
emulator, not on a device.

## Install

Download `dualdeck-test.apk` from the
[latest branch test build](https://github.com/NoName4U/dualdeck/releases/tag/test-branch) and
install it. After that, the app offers new versions itself.

## Build

```bash
./gradlew assembleModernDebug
```

The APK is written to `app/build/outputs/apk/modern/debug/`. Every push runs the
"DualDeck test build" workflow, which posts the APK as a pre-release: pushes to `master` go to
`test-latest`, every other branch to `test-branch`. The app's updater follows the channel it was
built for.

If you fork this, change the app ID (`applicationId` in `app/build.gradle.kts`) and the update
source (`REPO` in `UpdateChecker.kt`) so your builds don't update from this repository. The signing
key in the repository (`dualdeck-debug.keystore`) is a test key; use your own for anything you
share.

## License

GPL-3.0, like GameNative. See [LICENSE](LICENSE) and [THIRD_PARTY_NOTICES](THIRD_PARTY_NOTICES).
DualDeck is not affiliated with GameNative, Nintendo or any device maker.
