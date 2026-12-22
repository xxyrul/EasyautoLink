<p align="center">
  <img src="docs/logo.svg" alt="EasyautoLink logo" width="96" />
</p>

<h1 align="center">EasyautoLink</h1>

<p align="center">
  Android Auto on CarbitLink (EasyConnection) and QDLink car screens — English-only, ad-free, and donation-free.
</p>

<p align="center">
  <a href="https://github.com/xxyrul/EasyautoLink/releases/latest"><img src="https://img.shields.io/github/v/release/xxyrul/EasyautoLink?label=release&color=0F766E" alt="Latest release" /></a>
  <a href="https://github.com/xxyrul/EasyautoLink/releases/latest"><img src="https://img.shields.io/github/downloads/xxyrul/EasyautoLink/total?label=downloads&color=0F766E" alt="Downloads" /></a>
  <a href="https://github.com/xxyrul/EasyautoLink/stargazers"><img src="https://img.shields.io/github/stars/xxyrul/EasyautoLink?style=flat&color=0F766E" alt="Stars" /></a>
</p>

> **Fork notice (GPL-3.0):** EasyautoLink is a modified GPL-3.0 fork of [AA Bridge](https://github.com/alimorgaan/AA-Bridge) by Ali Morgan, which is originally based on [CarAALink](https://github.com/JObersi10/CarAALink) by JObersi10.

EasyautoLink runs on your phone, starts a local Android Auto session, and sends it to your car screen over a USB cable or wirelessly over Wi-Fi Direct. Touches on the car screen go back to Android Auto.

## What changed in this fork

- **No donations or payment prompts:** removed all pop-ups, banners, Settings rows, car-screen QR pages, payment assets, and funding configuration.
- **English-only UI and resources:** removed Arabic translations and hard-coded non-English copy.
- **Redesigned UI:** One UI–inspired large collapsing headers and grouped rounded cards, paired with Material 3 Expressive spring motion, organic morphing status badge, wavy progress indicator, dynamic color (Android 12+), and System / Light / Dark / AMOLED themes.
- **Connection health card on Home:** displays live FPS, Mbps bitrate, link type, and session timer while connected.
- **Android 16 Live Updates:** promoted ongoing notification with `ProgressStyle` stages, compact status bar chips (`Search`, `Pair`, `USB`, `Wi-Fi`, `Tap AA`), and Samsung Now Bar compatibility on One UI 8+.
- **Background wireless auto-start:** optional car Bluetooth trigger using `CompanionDeviceManager` (Android 12+) or Bluetooth ACL events (Android 10–11) with a 30-second disconnect grace period. USB always takes priority.
- **Built-in Software Update screen:** checks `xxyrul/EasyautoLink` releases, shows formatted release notes, supports resumable in-app downloads with Wi-Fi-only and beta channel options, and verifies both **SHA-256 checksum** and **APK signing certificate** before installing via `PackageInstaller`.
- **Distinct app ID (`io.github.xxyrul.easyautolink`):** installs cleanly alongside the original app.

> **Note if AA Bridge is also installed:** both apps match the same CarbitLink / QDLink USB accessories, so Android will ask which app to open when plugging in. Choose **EasyautoLink** and **Always**, or uninstall the original app.

## Download

Download `EasyautoLink.apk` from the [latest release](https://github.com/xxyrul/EasyautoLink/releases/latest). Android asks once to allow installs from your browser or file manager. Future updates are handled inside **Settings → Software update**.

## Compatibility

- **Tested upstream:** 2026 Geely Emgrand (head unit EC-KY-4350, CarbitLink cable & wireless, QDLink cable).
- **Reported working by owners upstream:** Geely Atlas Pro 2023 (CarbitLink, cable), Livan X3 Pro (CarbitLink), Chery Tiggo 8 (QDLink), BAIC BJ30, Changan CS35 Plus.
- **Likely to work:** Geely, Chery, Jetour, BAIC, JAC, GAC, and Proton head units featuring CarbitLink, EasyConnection, or QDLink.

## What you need

- An Android 10 (API 29) or newer phone with Android Auto installed
- A car screen with CarbitLink, EasyConnection, or QDLink
- A USB data cable, or Wi-Fi turned on for wireless (QDLink is cable-only)

## Setup

The app guides you through setup on first launch:

1. Allow notifications, location (for day/night sunset mode), and microphone permissions.
2. Turn on Android Auto developer mode (open Android Auto settings, tap **Version** 10 times).
3. Start Android Auto's head unit server (tap **⋮ → Start head unit server**).
4. Connect to your car:
   - **Cable:** plug in and choose **EasyautoLink → Always**.
   - **Wireless:** tap **Wireless** and pick your car while its phone-link page is open. Optionally link your car's Bluetooth in **Settings → Your car** to auto-start wirelessly in the background.

## Troubleshooting

- **"Android Auto needs a tap":** Android Auto stops its head unit server after a phone reboot. Tap the notification or **Open Android Auto**, then **⋮ → Start head unit server**.
- **Stuck on "Starting…":** go to **Settings → Apps → Android Auto → Force stop**, then start the server again.
- **Another mirroring app opens instead:** clear its **Open by default** setting, then plug in and choose **EasyautoLink**.
- **Can't find your car wirelessly:** ensure Wi-Fi is on, the car's phone-link screen is open, and your phone is close to the head unit.

## Building

Requires JDK 17 and the Android SDK (API 36).

```bash
./gradlew assembleDebug testDebugUnitTest lintDebug
```

Release builds are signed when `keystore.properties` (`storeFile`, `storePassword`, `keyAlias`, `keyPassword`) is present in the project root (gitignored). Pushing a `v*` tag triggers the GitHub Actions release workflow to build, checksum, and publish `EasyautoLink.apk` and `EasyautoLink.apk.sha256`.

## Credits

- Forked from [AA Bridge](https://github.com/alimorgaan/AA-Bridge) by Ali Morgan
- Originally based on [CarAALink](https://github.com/JObersi10/CarAALink) by JObersi10
- The Android Auto head unit certificate comes from aasdk; see [PROVENANCE.md](app/src/main/assets/aa/PROVENANCE.md)

## License

GNU General Public License v3.0 — see [LICENSE](LICENSE).

Android Auto is a trademark of Google LLC. EasyautoLink is not affiliated with Google or the makers of CarbitLink or QDLink.
