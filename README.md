# <img src="fastlane/metadata/android/en-US/images/icon.png" alt="" width="48" align="top"> ZzzTimer

[![CI](https://github.com/abhi-k9/ZzzTimer/actions/workflows/ci.yml/badge.svg)](https://github.com/abhi-k9/ZzzTimer/actions/workflows/ci.yml)

ZzzTimer is a sleep timer for Android 8.0 and later. Start a timer while listening to music or a podcast.
When time runs out, ZzzTimer gradually lowers the volume, pauses playback and restores the volume after the player stops.

[Download the latest release](https://github.com/abhi-k9/ZzzTimer/releases/latest) · [Verify the APK](#verifying-a-download) ·
[Build from source](#building) · [Follow a timer through the code](#follow-a-timer-through-the-code)

## Usage

- **App** — Choose a preset or enter up to 24 hours. **Set to** replaces a running timer.
  The editor keeps your draft across rotation. Tap the notification or long-press the tile to reopen the app.
- **Quick Settings tile and home screen widget** — Tap to start the default timer (initially 30 minutes).
  Tap again to stop. Resize the widget to see the end time.
- **Notification** — Extend, reduce or stop the timer. Dismissing the notification early cancels it
  on devices that allow dismissal.
- **Warning** — Choose a vibration strength, or turn vibration off. When vibration or shake detection is on,
  choose a lead time of 1–10 minutes. Only timers longer than that lead get a warning.
- **Shake to keep listening** — From the warning through the fade, a shake adds the configured extension
  or interrupts the fade and starts another timer. **Test the shake** helps you choose a strength.
  The test stops sampling when you leave the app. The real warning can listen with the screen locked.
- **Fade out** — Choose up to a minute (30 seconds by default) or turn it off for an immediate pause.
  If the player ignores the pause, the volume stays low.
- **Rewind to where the fade started** — Enable **Notification access** to let ZzzTimer find and pause a
  local player and request a rewind on seekable media. It does not read notification content.
  For a sideloaded APK, you may need to allow restricted settings in the app info menu (⋮) first.
- **Bedtime** — Optionally check for playback about every five minutes for three hours from your local bedtime
  (initially 23:00). If music is playing and no timer is running, the default timer starts. A skipped bedtime
  moves forward by the clock change. The window still lasts three elapsed hours.

Allow notifications. On Android 17 and later, also allow **Alarms & reminders**. Android can prevent a fade
when automation or bedtime starts a timer in the background. Playback can still pause. Adjusting the timer
from the notification lets the app request foreground access again. If playback continues past the deadline,
check battery restrictions, including Samsung's sleeping and deep sleeping apps lists.

## Automation

Any installed app can send explicit broadcasts while **Allow other apps to control the timer** is on
(the default). Turn it off if you do not use tools like Tasker or `adb`.

| Action after `io.github.abhik9.zzztimer.action.` | Effect |
| --- | --- |
| `START` | Start or replace a timer. Missing or zero duration uses the default. A negative value stops it. |
| `UPDATE` | Add signed seconds to the running timer. A resulting duration of zero or less stops it. |
| `INCREMENT` / `DECREMENT` | Use the configured steps. A reduction that would end the timer is ignored. |
| `TOGGLE` | Start the default timer or stop the running timer. |
| `STOP` | Stop the timer. |

`START` and `UPDATE` accept a `duration` extra in seconds as a `long` or `int`, clamped to ±24 hours.
Other types invalidate the request. To start a ten-minute timer in the release app, run

```sh
adb shell am broadcast -n io.github.abhik9.zzztimer/.automation.AutomationReceiver \
  -a io.github.abhik9.zzztimer.action.START --el duration 600
```

For debug builds, change the component after `-n` to
`io.github.abhik9.zzztimer.debug/io.github.abhik9.zzztimer.automation.AutomationReceiver`.
Keep the same action.

## Diagnostics

Turn on **Record diagnostics**, reproduce the issue and use **Export log**. Turn recording off when done.
Review the export before sharing it, especially after upgrading. **Clear log** removes the in-app copy.
The [privacy policy](PRIVACY.md) describes what is recorded and what the export adds.

## Follow a timer through the code

1. [ZzzTimerApp](app/src/main/kotlin/io/github/abhik9/zzztimer/ZzzTimerApp.kt) wires the Android adapters
   into one timer API. Entry points run timer commands on the main thread to keep changes in order.
2. [SleepTimer](core/src/main/kotlin/io/github/abhik9/zzztimer/core/SleepTimer.kt) checks permissions,
   arms the trigger and posts the notification. That notification holds the timer across process restarts.
   It disappears on reboot. The deadline uses elapsed time since boot, so clock corrections cannot move it.
   Callbacks use the deadline to identify the timer they belong to.
3. [AndroidSleepTrigger](app/src/main/kotlin/io/github/abhik9/zzztimer/timer/AndroidSleepTrigger.kt)
   uses notification timeout through Android 16. Android 17's
   [background audio restrictions](https://developer.android.com/about/versions/17/changes/bg-audio)
   require an exact alarm and a foreground service for the fade. Optional warning and bedtime alarms can
   fall back to inexact scheduling.
4. [SleepService](app/src/main/kotlin/io/github/abhik9/zzztimer/sleep/SleepService.kt) checks the deadline
   **before** replacing its foreground notification, which can remove the running timer.
   [ServiceLifecycle](core/src/main/kotlin/io/github/abhik9/zzztimer/core/ServiceLifecycle.kt) tracks the
   held notification, shake watch and active fades. The watch can outlive the notification during a fade.
5. [SleepRoutine](core/src/main/kotlin/io/github/abhik9/zzztimer/core/SleepRoutine.kt) runs on a worker.
   It compares media positions across the fade to account for playback speed. The rewind includes a 5% margin
   and is capped at three times the configured fade. It skips a changed media item or a player without seeking.
6. [MainViewModel](app/src/main/kotlin/io/github/abhik9/zzztimer/ui/MainViewModel.kt) rereads the
   notification on return, then combines timer changes, settings, permissions and diagnostic log size.
   Only the visible countdown needs a one-second tick.

## Building

1. Clone the project and enter its root directory.

   ```sh
   git clone https://github.com/abhi-k9/ZzzTimer.git
   cd ZzzTimer
   ```

2. Use JDK 25 to match CI. Set `JAVA_HOME` for terminal builds. If using Android Studio, open the repository root and
   select the same JDK under **Settings → Build Tools → Gradle → Gradle JDK**.
3. In the Android SDK Manager, install **Android SDK Platform 37.1** and **Android SDK Platform-Tools**. Set
   `ANDROID_HOME` to the SDK directory or put `sdk.dir=/absolute/path/to/sdk` in a local `local.properties` file.
4. Run the core and Android host tests and build the debug APK with the checked-in wrapper. On Windows, use `gradlew.bat` for these commands.

   ```sh
   ./gradlew :core:test :app:testDebugUnitTest :app:assembleDebug
   ```

The APK is at `app/build/outputs/apk/debug/app-debug.apk`. To try it, start an Android 8.0 (API 26) or newer emulator,
or connect a device with USB debugging enabled. The debug app installs alongside the release. With the SDK's
`platform-tools` directory on your `PATH`, these commands install and open the debug copy.

```sh
./gradlew :app:installDebug
adb shell am start -n io.github.abhik9.zzztimer.debug/io.github.abhik9.zzztimer.ui.MainActivity
```

For a first end-to-end check, allow notifications and, on Android 17 or newer, **Alarms & reminders** when prompted.
Start local media playback, then tap **Test the timer end** in ZzzTimer while the timer is idle. After the ten-second
timer and the configured fade, check the result notification for the fade, pause and optional rewind.

### Where to make a change

| If you are changing… | Start here |
| --- | --- |
| Timer rules, bedtime windows or fade behavior | [`:core` Kotlin sources](core/src/main/kotlin/io/github/abhik9/zzztimer/core) and the [corresponding JVM tests](core/src/test/kotlin/io/github/abhik9/zzztimer/core) |
| Alarm delivery, notification actions or playback on Android | [Timer adapters](app/src/main/kotlin/io/github/abhik9/zzztimer/timer) and the [sleep service and audio adapters](app/src/main/kotlin/io/github/abhik9/zzztimer/sleep) |
| Screen controls or preferences | [Compose screens and view model](app/src/main/kotlin/io/github/abhik9/zzztimer/ui), [settings storage](app/src/main/kotlin/io/github/abhik9/zzztimer/settings/SettingsStore.kt) and [UI strings](app/src/main/res/values/strings.xml) |
| Widget, tile or broadcast entry points | The [manifest](app/src/main/AndroidManifest.xml) lists each Android component. The [shared control logic](core/src/main/kotlin/io/github/abhik9/zzztimer/core/Control.kt) handles tile and widget taps. |

### Checking a change

Run a focused test suite during development, then the same Gradle tasks as CI before submitting a change.

```sh
./gradlew :core:test --tests '*SleepTimerTest*'
./gradlew assembleDebug assembleRelease test lint
```

The core tests use fake clocks, triggers and audio. Advance the elapsed clock independently of the wall clock
to test a deadline across a clock correction. The [Android integration tests](app/src/test/kotlin/io/github/abhik9/zzztimer/TimerIntegrationTest.kt)
run on Robolectric (API 35 and 37). The first run downloads both Android runtimes from Maven Central.
Open `core/build/reports/tests/test/index.html` and `app/build/reports/tests/testDebugUnitTest/index.html`
for details. Kotlin and Android lint warnings fail the build.

[CI](.github/workflows/ci.yml) runs ktlint and uses [runner-specific Gradle settings](.github/gradle-ci.sh)
for the same tasks. It caches dependencies separately from task outputs so a code edit only refreshes
the smaller cache. Gradle checks task inputs before reusing results. The [release workflow](RELEASING.md)
builds from scratch without restoring these caches. Workflow changes also run zizmor.

### Checking the timer on Android

- Use a narrow screen and increase the system font size. Start a 24-hour timer, then replace it with **Set to**.
  Check that the countdown fits on one line, **Stop** is readable and all theme and vibration options are reachable.
- Stop the timer and tap **Test the timer end**. The ten-second countdown should come into view. With TalkBack,
  focus the countdown to hear the time left. Start a timer from the tile while reading settings and check that
  the app keeps your place.
- Open **Test the shake**, adjust the strength, then leave and reopen the app. The dialog should resume sampling
  with the saved strength. A device without an accelerometer should show an explanation and no live meter.
- Enable **Shake to keep listening** with a one-minute warning. Start a two-minute timer and wait for the warning.
  Extend it from the notification. Shaking now should leave the new deadline alone until its own warning.
  Repeat with shake detection switched off after the warning. The countdown and fade should still work.

## Verifying a download

Compare the SHA-256 signing certificate shown by `apksigner verify --print-certs`, AppVerifier or Obtainium with
`95:E5:0C:F0:03:27:57:2F:5E:89:C2:25:AF:ED:42:FF:1A:06:3E:F1:2E:3E:ED:07:5F:F3:AB:4B:67:9C:F0:08`.
Substitute the release version for `X.Y.Z` and download both files to the same directory.

```sh
sha256sum --check ZzzTimer-vX.Y.Z.apk.sha256
gh attestation verify ZzzTimer-vX.Y.Z.apk --repo abhi-k9/ZzzTimer
```

## License

ZzzTimer is a rewrite of [Sleep Timer](https://github.com/SimonMarquis/SleepTimer) by Simon Marquis.
See the [Apache License 2.0](LICENSE) and [NOTICE](NOTICE).
