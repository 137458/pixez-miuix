# PixEz MIUIX

<img src="../compose-miuix/shared/src/main/res/drawable-nodpi/ic_pixez_logo.png" alt="PixEz MIUIX logo" width="112" height="112" align="right" />

A third-party Pixiv client for Android phones and tablets, built with Kotlin and Jetpack Compose. Choose between HyperOS (MIUIX) and ColorOS (COUI) interfaces. Requires Android 12 (API 31) or later.

[中文](../README.md) | English | [Bahasa Indonesia](README_id.md) | [User Guide & FAQ (Chinese)](FAQ.md) | [Changelog (Chinese)](../CHANGELOG.md) | [Releases](https://github.com/137458/pixez-miuix/releases)

## Download & Installation

1. Open [GitHub Releases](https://github.com/137458/pixez-miuix/releases) and download the Android APK named `PixEz-MIUIX-v*.apk`.
2. Install the APK on an Android 12 or later device. Allow installation from the downloading app if Android asks.
3. Open PixEz MIUIX and sign in through Pixiv authorization, or use the credential input on the login screen.

Android is the only maintained platform. Desktop packages in historical releases do not indicate current desktop support. Release notes describe published packages; the source tree may also contain changes listed under Unreleased in the [changelog](../CHANGELOG.md).

## Features

- **Two interfaces**: switch between HyperOS and ColorOS, choose light/dark themes and dynamic colors, customize layout, and use adaptive grids on phones and tablets. Includes 13 interface languages, with Persian RTL support.
- **Browse and discover**: recommendations, search, rankings, following feed, artist profiles, manga series watchlists, comments, Pixivision articles, and SauceNAO reverse image search. Lists support refresh and pagination.
- **Artwork viewing**: multi-page illustrations and manga, zoomable full-screen viewing, and Ugoira playback with adjustable speed.
- **Novel reading**: search and bookmarks, embedded illustrations, and saved reading progress.
- **Bookmarks and filters**: bookmark tags, tag/artist/artwork muting, NSFW masking, AI filtering, and optional bookmark/download automation.
- **Downloads**: original images and Ugoira ZIP archives, failed-task retry, system gallery or a selected folder, and configurable file names. Supports 1 to 6 concurrent tasks, with a default of 2. Individual downloads are limited to 256 MiB.
- **Accounts and settings**: multiple accounts, Pixiv authorization, compatibility and standard network modes, and import/export of selected local data.
- **System integration**: home-screen widgets, a Quick Settings search tile, in-app updates, and system card transitions on supported devices.

Compatibility mode uses DNS-over-HTTPS (DoH), while standard mode uses system DNS; image sources can also be configured. Availability depends on the actual network environment. See the [network guide (Chinese)](FAQ.md#网络连接) for settings and troubleshooting.

## Preview

| Browsing | Artwork Details |
| :---: | :---: |
| <img src="preview/2.jpg" alt="Browsing preview" width="320" /> | <img src="preview/1.jpg" alt="Artwork details preview" width="320" /> |

## Using the App

Browse recommendations, search, rankings, the following feed, and Pixivision from the main navigation. ColorOS provides a separate search action. Open an artwork to view pages, bookmark, save, or visit its artist.

Settings group theme/language/layout options, download options, content filters, and network options. The [user guide](FAQ.md) provides the exact Chinese menu paths, download behavior, and backup scope.

For bug reports, use [GitHub Issues](https://github.com/137458/pixez-miuix/issues) or [email](mailto:PxezFeedBack@outlook.com). Include the app version, Android version, device model, reproduction steps, and the displayed error. Remove credentials and other private information from attachments.

## Development

The Android Gradle project is in `compose-miuix/`. Read the [project constraints](../AGENTS.md#development-rules) and [Build and Test](../AGENTS.md#build-and-test) for prerequisites, platform-specific Wrapper commands, signing, and verification limits.

## Contributors & Thanks

Code, interface, and translation contributions are welcome through pull requests. Please follow the project constraints and run the relevant checks.

| Contributor | Contribution |
| :--- | :--- |
| [137458 (Rosemary)](https://github.com/137458) | Code and interface |
| [Perol_Notsfsssf](https://github.com/Notsfsssf) | Original PixEz code |
| [Skimige](https://xyx.moe) | Documentation |
| [Tragic Life](https://github.com/TragicLifeHu) | Traditional Chinese translation |
| [karin722](http://ivtune.net) | Japanese translation |
| [Romani-Archman](http://archman.fun) | Documentation |
| [Xian](https://github.com/itzXian) | English translation |
| [Reiki Aigawara](https://github.com/ReikiAigawara) | Indonesian translation |

Thanks to [pixez-flutter](https://github.com/Notsfsssf/pixez-flutter) for the original PixEz client, [MIUIX](https://github.com/compose-miuix-ui/miuix) for the HyperOS-style Compose components, and [COUI](https://github.com/itoseo/coui-kit) for the ColorOS-style components.

## Unofficial Client & License

PixEz MIUIX is an independent project and is not affiliated with or endorsed by pixiv Inc. Artwork and other content remain the property of their respective owners. Respect creators' rights and Pixiv's terms when accessing or saving content.

The source code is licensed under [GPL-3.0](../LICENSE).
