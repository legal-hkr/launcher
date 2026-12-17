# <img src="metadata/en-US/icon.png" width="42"/> Launcher

A private home screen for Android: pages of apps, folders and widgets, an app drawer with search, work profile and private space support, hidden apps and backups, with no Internet access.

**Current version**: v0.3.0

Source code and releases: [git.hnet.sh/hkr/launcher](https://git.hnet.sh/hkr/launcher)

Bug reports and feature requests: [github.com/legal-hkr/launcher](https://github.com/legal-hkr/launcher/issues)

## Overview

Launcher replaces your phone’s home screen. It lays out the apps you already have, their widgets and shortcuts, and helps find them quickly; web searches go to your default browser. It never connects to the Internet itself. No account, no ads, no analytics: the layout and the settings stay on the phone.

## Screenshots

<img src="metadata/en-US/images/phoneScreenshots/1.png" width="200"/> <img src="metadata/en-US/images/phoneScreenshots/2.png" width="200"/> <img src="metadata/en-US/images/phoneScreenshots/3.png" width="200"/> <img src="metadata/en-US/images/phoneScreenshots/4.png" width="200"/> <img src="metadata/en-US/images/phoneScreenshots/5.png" width="200"/> <img src="metadata/en-US/images/phoneScreenshots/6.png" width="200"/>

## Features

### Home screen

- **Pages and dock**: Apps, folders, widgets and pinned shortcuts on pages; a dock of up to six icons spread evenly; empty pages disappear on their own and come back with Undo
- **Arranging**: Touch and hold to move anything; icons make room as you drag, pages turn at the screen’s edge, and edit mode shows the pages side by side
- **Folders**: Drop an app onto another; folders get a name from the apps’ category, can be renamed and reordered, and their previews make room as an app joins
- **Widgets**: A picker with previews and search; add with a tap or drag a preview to its place, resize with handles, reconfigure them, or remove them with Undo
- **Requests from apps**: Apps can ask to add a shortcut or a widget to the home screen
- **Live icons**: A clock’s hands show the time and a calendar shows today’s date, for any app that offers such an icon, themed icons too
- **App states**: Suspended and archived apps grayed out (an archived app is restored with a tap), apps on a missing SD card faded, paused work apps grayed out, a lock on apps under the system’s App lock, and a progress ring around apps being installed

### App drawer and search

- **Drawer**: Apps A–Z with a fast scroller, recently opened apps on top, folders of its own, and apps being installed shown right away
- **Search**: Apps, their shortcuts and the web from one field; DuckDuckGo or the browser’s own search engine
- **App menu**: Shortcuts to drag out, the app’s newest notification and widgets, app info, hiding, removing or adding to the home screen, and uninstalling
- **Work profile**: Personal and Work side by side, with Pause and Resume

### Privacy

- **Hidden apps**: Hide any app’s icons, system apps included; the app keeps working and can be opened or shown again from Settings
- **Default apps**: When another app becomes the default for calls, SMS or the web, a card in the drawer offers to hide the system app it replaced
- **Private space**: The system’s separate profile with its own apps, behind a tile in the drawer that unlocks it and opens a panel with its apps, Install and Lock; search finds it even when its entry is hidden, and an app’s menu can install it there. Nothing of it reaches the home screen or a backup

### Settings

- **First run**: A wizard for the home screen role and notification dots, a backup to restore, the look and a starting layout with the Clock widget
- **Live preview**: The home screen as it will look, at the top of the Home screen and Icons pages while changing them
- **Backup and restore**: The layout and the settings in one file; widgets come back to be added again, and apps not installed yet take their places once they are
- **Home screen**: A 4 × 5 grid with medium icons or 5 × 6 with small ones, labels on one or two lines or none, the search field, new apps on the home screen, wallpaper scrolling, swipe down to search
- **Icons**: Four shapes for every icon and folder; themed icons in the phone’s colors, on the home screen only or in the drawer too; notification dots
- **Language**: English, Polish, German, Spanish, French, Japanese or Chinese, independent of the system language

## Permissions

- **Delete apps** (request only): Uninstalling from an app’s menu opens the system’s confirmation
- **See all apps**: Needed to show apps being installed or restored from the archive; the system tells a launcher about an installation only if the launcher can see the app
- **App lock**: Shows which apps are under the system’s App lock (granted with the home screen role)
- **Hidden profiles**: Lets the home screen show the private space (it works only for the default home screen app)
- **Notification access** (optional, in the system settings): Notification dots and the notification in an app’s menu; nothing leaves the phone
- No Internet permission

## Requirements

- Android 15 (API level 35) or higher

## Building

```bash
git clone https://git.hnet.sh/hkr/launcher.git
cd launcher
./gradlew assembleDebug
```

Set the Android SDK path in `local.properties` (`sdk.dir=…`) first. Unit tests run with `./gradlew test`.

## Contributing

Development happens on [git.hnet.sh](https://git.hnet.sh/hkr/launcher), where the releases are published too. The [GitHub repository](https://github.com/legal-hkr/launcher) is a read-only mirror, updated on every push, and the place to report problems:

- **Issues**: Open them on [GitHub](https://github.com/legal-hkr/launcher/issues), with the app version and your Android version
- **Pull requests**: Welcome on GitHub as well, but they can’t be merged there – accepted changes are applied on git.hnet.sh and reach the mirror from there, so the pull request itself ends up closed rather than merged

## Tech stack

- **Language**: Kotlin
- **Min SDK**: Android 15 (API 35), **target SDK**: API 37
- **UI**: Jetpack Compose with Material 3 Expressive
- **Data**: The system’s LauncherApps and app widget host, a layout file and DataStore

## License

[GPL-3.0](https://www.gnu.org/licenses/gpl-3.0.en.html)

## Acknowledgments

- [Claude](https://claude.ai) by Anthropic – AI assistant that provided valuable support during the development process, helping with code implementation, architecture decisions, and documentation
