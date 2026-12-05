# LockGo

LockGo is an Android app for lending your phone. It can lock selected apps, hide notifications, silence the phone, and lock the screen after a set time. All data stays on the device. LockGo has no internet permission and sends no data.

The application ID is `com.pavluu.lockgo`. LockGo supports Android 11 (API 30) and later.

## Features

- **App lock.** Opening a locked app requires the device PIN, pattern, or fingerprint. Notifications from locked apps are also hidden.
- **Notification hiding.** Hide notifications from selected apps or from all apps except your exceptions. Calls, alarms, and navigation remain visible. At the end of the session, LockGo shows a count of the hidden notifications.
- **Silence phone.** Turn on Do Not Disturb during lending while allowing alarms.
- **Timer.** Lock the screen automatically when the timer runs out.
- **Profiles.** Save separate configurations, such as Lending to a friend or Kids mode.
- **Secure gallery.** Show only the photos and videos you add.
- **Quick controls.** Start or end a lending session from the Quick Settings tile or home screen widget.

## Language

LockGo follows the phone’s primary system language by default. It supports US English, Czech, and German, and falls back to US English for any other language. To select a language manually or return to automatic selection, open **Settings → Language**.

## Build

Use JDK 17 or later and install Android SDK 37.1 and Build Tools 37.0.0.

```bash
./gradlew :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Configure your signing key for release builds.

## Privacy

See [PRIVACY.md](PRIVACY.md).

## License

LockGo is free software under the GNU General Public License, version 3 or later. See [LICENSE](LICENSE).

The icons come from Material Symbols. Its Apache 2.0 license is included in [licenses](licenses/). AndroidX, Jetpack Compose, Material 3, Media3, Coil, and kotlinx.serialization are also licensed under Apache 2.0.
