# Comet TV

An anime app for the big screen, powered by [aniwaves.tv](https://aniwaves.tv). It's free and needs no account: your list and watch progress stay on your device.

## Screenshots

![Home](docs/screenshots/home.jpg)

| | |
| --- | --- |
| ![Show details](docs/screenshots/details.jpg) | ![Player](docs/screenshots/player.jpg) |
| ![Top anime](docs/screenshots/top-anime.jpg) | ![Search](docs/screenshots/search.jpg) |

![Home in dark theme](docs/screenshots/home-dark.jpg)

## Install

### Android TV and Fire TV

You need a device running Android 7.1 or newer. That includes Fire TV devices on Fire OS 6 and later.

1. Download the latest APK from the [Releases](../../releases/latest) page.
2. Turn on developer options on the TV:
   - **Fire TV:** go to Settings → My Fire TV → About and click the device name 7 times. Then go to Settings → My Fire TV → Developer options and turn on **ADB debugging**.
   - **Android TV / Google TV:** go to Settings → System → About and click **Android TV OS build** 7 times. Then go to Settings → System → Developer options and turn on **USB debugging**.
3. Find the TV's IP address under Settings → Network.
4. From a computer on the same network, install the APK:

   ```sh
   adb connect <tv-ip-address>
   adb install path/to/comet-tv-<version>.apk
   ```

Comet TV then shows up in the TV's app list. To update, install a newer APK the same way. Your list and progress are kept.

### Desktop

Coming soon.
