# Comet TV for Android TV

The Android TV and Fire TV app, built with Jetpack Compose for TV and driven entirely by the D-pad remote. See the [main README](../README.md) for the project overview.

There are no accounts. Your watchlist, resume points and settings are stored on the device.

## Features

- **Home**: a hero banner plus Trending, Recent Update, Subbed and Dubbed rails. Titles you've started can be resumed.
- **Latest**: a paged grid of recently updated titles, filterable by All, Sub or Dub.
- **Top Anime**: the most popular titles.
- **Search**: an on-screen keyboard with live results and a genre filter.
- **My List**: an on-device watchlist.
- **Random**: jumps to a random popular title.
- **Details**: synopsis, metadata, a season and franchise strip, and episodes with watched markers. Sub and dub are shown wherever the title has them.
- **Player**:
  - resumes from where you left off
  - shows intro and outro skip buttons, with optional auto-skip
  - can play the next episode automatically
  - has server and audio pickers, playback speed, and subtitle size and style
  - switches to another server automatically when one fails
- Light and dark themes.

## How it works

The UI talks to a single Retrofit interface, `TvApi`, which describes a JSON contract for a TV API (`/api/tv/v1`). That backend doesn't exist yet. Until it does, `LocalBackend` stands in for it:

```
Screens / ViewModels
        │
     TvApi (Retrofit)
        │
     OkHttp ──► LocalBackend (interceptor) ──► SiteClient ──► aniwaves.tv HTML / ajax
                      │
               Jsoup parsers (data/site/parse)
```

- `LocalBackend` sits first in the OkHttp chain. It answers `config`, `home`, `search`, `anime/{id}`, `anime/{id}/episodes` and `episodes/{id}/playback` on the device by reading the site's pages. It returns contract-shaped JSON, so the rest of the app can't tell the difference. Requests it doesn't recognise go to the network unchanged.
- `SiteClient` fetches pages with the app's own `CometTV/…` user agent. It retries once on server and network errors and keeps the site's cookies in a persistent cookie jar. A Cloudflare challenge is reported as an error and is never bypassed.
- The parsers in `data/site/parse` turn site markup into the models in `data/Models.kt`.
- Upstream responses are cached for 90 seconds. Playback URLs are never cached.

### Playback

A playback response carries one of these stream formats:

- `hls`, `dash` or `mp4`: played natively with Media3 ExoPlayer.
- `embed`: a server's web player page. Today every server returns this format. The page loads in a transparent WebView inside an iframe, and pop-ups and redirects are blocked. `EmbedBridge` injects a small script into every frame. The script finds the main `<video>` element (the longest one on the page, which skips ads), reports its state back to the app, and accepts play, pause, seek and speed commands. This lets the app's own controls, resume, skip buttons and auto-next work on embedded players too. If no server's player can be controlled, the app shows that server's own player with a small menu instead.

Both paths sit behind the `PlaybackEngine` interface. When playback fails, the player first re-requests the same server, then tries each other available server once. Each retry resumes from the same position.

### Local data

- `Library` is a SQLite database with the watchlist and per-episode progress. Anime cards are stored as JSON so the lists render offline. An episode counts as watched once you pass 92% of it.
- `Settings` is stored in SharedPreferences.

## Project layout

```
android/app/src/main/java/tv/aniwaves/app/
├── AniwaveApp.kt          Application + AppContainer (hand-rolled DI)
├── MainActivity.kt
├── data/                  TvApi, ApiClient, models, Library (SQLite), Settings, paging
│   └── site/              LocalBackend, SiteClient, cookie jar
│       └── parse/         Jsoup parsers for cards, details, episodes, servers, config
├── ui/
│   ├── navigation/        NavHost and routes
│   ├── components/        shared Compose components, focus helpers, theme pieces
│   ├── home/ latest/ top/ search/ list/ details/ settings/
│   └── player/            PlayerScreen, PlayerViewModel, ExoPlayer and WebView engines
└── util/                  device capability header, formatting
```

## Requirements

- JDK 17
- Android SDK with API 35
- A device or emulator running Android 7.1 (API 25) or newer. Fire OS 6 and later Fire TV devices are supported.

The Gradle wrapper (8.14.3) is included. Run every command below from this `android/` folder.

## Building

```sh
./gradlew :app:assembleDebug          # debug APK
./gradlew :app:installDebug           # install on a connected device / emulator
./gradlew :app:assembleRelease        # minified release APK
```

On a Fire TV, enable ADB debugging, run `adb connect <device-ip>`, and then run `installDebug`.

### Build options

| Gradle property | Default | Purpose |
| --- | --- | --- |
| `localBackend` | `true` | Serve the API on the device from the site (`LocalBackend`). Use `-PlocalBackend=false` to call a real `/api/tv/v1` backend instead. |
| `apiBaseUrl` | `http://10.0.2.2:4010/` | API base URL for debug builds. `10.0.2.2` is the host machine as seen from the emulator. |

Release builds use `https://aniwaves.tv/api/tv/v1/`.

### Release signing

Signing details are read from your user-level `~/.gradle/gradle.properties`, so no key material lives in this repository:

```properties
cometTvReleaseStoreFile=/path/to/keystore.jks
cometTvReleaseStorePassword=…
cometTvReleaseKeyAlias=…
cometTvReleaseKeyPassword=…
```

If any of these are missing, the release build is produced unsigned.

### Publishing a release

Pushing a tag like `v1.2.3` runs `.github/workflows/release-android.yml`. The workflow runs the tests and builds a signed APK with version name `1.2.3` and version code `10203`. It then publishes the APK as `comet-tv-1.2.3.apk` on a new GitHub Release.

```sh
git tag v0.1.0
git push origin v0.1.0
```

The workflow signs the APK with the keystore stored in these repository secrets: `ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS` and `ANDROID_KEY_PASSWORD`. If any of them is missing, it stops rather than publish an unsigned APK.

## Tests

```sh
./gradlew :app:testDebugUnitTest
```

- `ParsersTest` checks the parsers against saved pages in `app/src/test/resources/site/`.
- `LocalBackendTest` checks the local backend end to end against a `MockWebServer`.
- `LiveSiteTest` is a smoke test against the real site that catches markup changes the saved pages can't. It's skipped by default:

  ```sh
  SITE_LIVE=1 ./gradlew :app:testDebugUnitTest --tests '*LiveSiteTest'
  ```

## Notes

- The app depends on aniwaves.tv's current markup. If the site changes, the parsers in `data/site/parse` and their test pages are where to start.
- `TvApi` and the models in `data/Models.kt` define the API contract. Once the real `/api/tv/v1` backend ships, `LocalBackend` and `data/site/` can be removed.
