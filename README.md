# Photo Frame

A photo frame built from an old tablet (Lenovo TAB 2 A8-50LC, Android 5.1) and a Synology NAS.
It shows an endless slideshow from a local cache, pulls new photos from the NAS on its own,
writes its logs to the NAS and can be updated remotely.

It consists of three modules:

| Module | Purpose |
|---|---|
| `app` (`dev.photoframe`) | Slideshow + photo sync + reporting. Acts as the Home screen |
| `updater` (`dev.photoframe.updater`) | Looks for a new `app` version on the NAS, installs it, and checks that `app` is alive |
| `common` | TLS (Conscrypt), File Station client, event log, crash handler |

Secrets never go into the repository: `.env` and the signing key live outside git.

## How it works

```
NAS (Synology)                                    tablet
/photo-frame/            photos (read-only)    ->  app: cache in files/photos, slideshow
/photo-frame/_app/       version.json + APK    ->  updater: checks every 15 min
/home/frame-logs/frame/    <- logs, status.json <-  app
/home/frame-logs/updater/  <- logs, status.json <-  updater
```

- **Photos.** `app` mirrors the `NAS_FOLDER` folder (sub-folders are supported, folders starting with `_`
  are skipped). New files are downloaded, files deleted on the NAS are removed locally. Runs every
  `SYNC_MINUTES` (60) and on every start. A failed sync deletes nothing and is retried after 1, 2, 4, 8, 16
  minutes. Without network the frame keeps showing the cache.
- **Logs.** Events are written locally (JSON lines, one file per UTC day, kept for 14 days) and uploaded to the
  NAS every `REPORT_MINUTES` (15) together with `status.json` (version, battery, network, photo count, result
  of the last sync). Without network they pile up and are uploaded later. Crashes are logged with a stack trace.
- **Updates.** `updater` reads `version.json`, downloads the APK, verifies its SHA-256 and the package name and
  version inside the APK, then asks the system installer to install it. The "Install"/"Done" buttons are
  pressed by an accessibility service, but only inside the installer window and only for 3 minutes after
  the updater itself requested the install. Android refuses an APK signed with a different key, so a file
  planted on the NAS cannot replace the frame.
- **Resilience.** `app` is a Home application (the Home button returns to the frame, and it starts right after
  boot); it restarts itself after a crash and starts on `MY_PACKAGE_REPLACED` after an update; every 5 minutes
  `updater` checks that the `app` process exists and launches it if it does not.
- **TLS.** Android 5.1 has neither TLS 1.3 nor the ISRG (Let's Encrypt) roots. We ship Conscrypt and bundle the
  ISRG X1/X2 roots in the app. Certificate and host name verification stay fully enabled.

## NAS setup

1. A user (`photo-frame` in the examples) with **read-only** access to the shared folder with photos and access
   to File Station.
2. A sub-folder `_app` in that shared folder, where you put releases (your account writes there, not the tablet).
3. The user needs write access to its own home folder (`/home/frame-logs/...` is created automatically).
4. 2FA is disabled for this user. The HTTPS port is reachable from the internet.

## Configuration (`.env` in the project root, not committed)

```
NAS_URL=https://nas.example.com:5001
NAS_USER=photo-frame
NAS_PASSWORD=...
NAS_FOLDER=/photo-frame          # shared folder with photos
SLIDE_SECONDS=30                 # slide duration
SYNC_MINUTES=60                  # photo sync interval
LOG_FOLDER=/home/frame-logs      # where logs are written on the NAS
REPORT_MINUTES=15                # log and status.json upload interval
APP_FOLDER=/photo-frame/_app     # releases
UPDATE_MINUTES=15                # update check interval
```

The values are baked into both APKs at build time. **Do not change the password without physical access to
the tablet**: neither `app` nor `updater` could log in afterwards, and there would be nothing left to update them
remotely.

## Signing key

It lives outside the repository: `~/.photoframe-keys/photoframe-release.jks` and `keystore.properties`.
It was created once (`keytool -genkeypair ... -keyalg RSA -keysize 4096`). **Back it up.**
If the key is lost, the apps on the tablet can no longer be updated, only uninstalled and installed again.

## Building and releasing

Requirements: JDK 11, Android SDK (platform 33, build-tools 33.0.1), Gradle 7.6.x, `rsvg-convert` for icons.

```sh
GRADLE=/path/to/gradle-7.6.4/bin/gradle ./scripts/make-release.sh
```

The script builds and signs both APKs and creates a `release/` folder:
`frame-<versionCode>.apk`, `version.json`, `updater.apk`.

To publish a new `app` version:

1. Raise `versionCode` (and `versionName`) in `app/build.gradle`. It must strictly increase.
2. Run `./scripts/make-release.sh`.
3. Copy `frame-N.apk` and then `version.json` to `APP_FOLDER` on the NAS (in this order).
4. Within ~15 minutes the updater picks it up. To speed up: open Frame Updater and press "Update".

A broken release is fixed by publishing a new one with a higher `versionCode` (there is no automatic rollback).
The `updater` itself is not updated remotely: install it over USB (`adb install -r release/updater.apk`).

Icons: `scripts/make-icons.sh` renders `icons-src/*.svg` to all required sizes.

## Initial tablet setup (over USB)

```sh
adb install release/updater.apk
adb install release/frame-N.apk
adb shell am start -n dev.photoframe.updater/.StatusActivity

# accessibility service that confirms installs
adb shell settings put secure enabled_accessibility_services dev.photoframe.updater/dev.photoframe.updater.AutoInstallService
adb shell settings put secure accessibility_enabled 1
adb shell settings put secure install_non_market_apps 1

# without this, Play Protect intercepts installs with confirmation dialogs
adb shell settings put global package_verifier_enable 0
adb shell settings put global verifier_verify_adb_installs 0
adb shell pm hide com.android.vending

# keep the screen on while charging, keep Wi-Fi awake
adb shell settings put global stay_on_while_plugged_in 3
adb shell settings put global wifi_sleep_policy 2
```

Then press Home and choose **Photo Frame -> Always**. Disable the pattern/screen lock.
To bring back a hidden app: `adb shell pm unhide <package>`; the list of hidden packages is in `hidden-packages.txt`.

On Android 5.1 `adb shell` cannot disable apps (`pm disable-user`), but it can hide them (`pm hide`) and
uninstall them for the user (`pm uninstall -k --user 0`, **irreversible without a factory reset**).

## Troubleshooting

- **Frame Updater screen** (the icon with the refresh badge): installed version, version on the server,
  accessibility service state, result of the last check, and the log (times are UTC).
- **On the NAS:** `/home/frame-logs/<app>/<app>-YYYY-MM-DD.log` and `status.json`
  (if `status.json` has not been updated for a long time, the frame is off or offline).
- **Events:** `sync_ok`/`sync_fail`, `crash`, `watchdog_start_frame`, `update_check`,
  `install_requested`, `update_ok`/`update_failed`, `decode_fail`, `report_fail`.
- **Over USB:** `adb logcat -s FrameLog:V`.

Typical reasons an update is not installed: the accessibility service is off (visible on the updater screen and
in the updater's `status.json`), Play Protect kicked in or the Play Store is back, `versionCode` is not greater
than the installed one, or the SHA-256 in `version.json` does not match the file (upload the APK first,
`version.json` last).

## Limitations

- Android 5.1: the updater can only work through the system install dialog, so the accessibility service is required.
- There is no automatic rollback and no alert when the frame goes silent.
- Photo formats: JPG, PNG, WebP, BMP, GIF (HEIC is not supported).
- The tablet has to stay plugged in.
