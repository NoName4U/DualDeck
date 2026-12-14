# DualDeck

Play the PC games you own on Steam, Epic, GOG and Amazon on a dual-screen Android handheld.

DualDeck is a personal fork of [GameNative](https://github.com/utkarshdalal/GameNative), rebuilt
around two screens: a 3DS-style home with the selected game on the top screen and your library on
the bottom one. It runs games the same way GameNative does, through Wine, Box64 and FEX.

## Devices

DualDeck is made for these handhelds:

- Retroid Pocket Duo
- Retroid Pocket Duo Lite / Lite+
- AYN Thor
- Anbernic RG DDS

It also runs on any 64-bit Android 10+ device. With only one screen it uses the single-screen
library.

## What's different from GameNative

- A dual-screen home and library, with an OLED black or a cream light theme
- Zen Mode: turn both screens off and keep the home music playing
- Updates come from this repository's releases, checked from inside the app
- No ads, analytics, accounts or memberships
- Shader caches are built and kept on the device
- No calls to the GameNative API (its compatibility ratings, community configs and play
  stats serve official GameNative builds only)

DualDeck uses its own app ID (`io.dualdeck.ds`), so it installs alongside GameNative.

## Install

Download `dualdeck-test.apk` from the latest
[release](https://github.com/NoName4U/DualDeck/releases) and install it. After that, the app
offers new versions itself.

## Build

```bash
./gradlew assembleModernDebug
```

The APK is written to `app/build/outputs/apk/modern/debug/`.

## License

GPL-3.0, like GameNative. See [LICENSE](LICENSE) and [THIRD_PARTY_NOTICES](THIRD_PARTY_NOTICES).
DualDeck is not affiliated with GameNative or any device maker.
