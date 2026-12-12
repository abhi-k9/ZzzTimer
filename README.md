# <img src="fastlane/metadata/android/en-US/images/icon.png" alt="" width="48" align="top"> ZzzTimer

[![CI](https://github.com/abhi-k9/ZzzTimer/actions/workflows/ci.yml/badge.svg)](https://github.com/abhi-k9/ZzzTimer/actions/workflows/ci.yml)

ZzzTimer helps you fall asleep while listening to music or podcasts: when the timer ends, the media volume is gradually
lowered, playback is paused, then the volume is restored.

Download it from the [latest release](https://github.com/abhi-k9/ZzzTimer/releases/latest) (see
[verifying a download](#verifying-a-download)). It is a rewrite of [Sleep Timer](https://github.com/SimonMarquis/SleepTimer)
by Simon Marquis, see [NOTICE](NOTICE).

New to the codebase? [Build and run the debug app](#building), then [follow a timer through the code](#follow-a-timer-through-the-code).

## Usage

- **Quick Settings tile**: tap to start a timer of the default duration, tap again to stop it.
- **Home screen widget**: the same as the tile, and shows until when the timer runs. 1×1 by default, resizable.
- **Notification**: extend, reduce or stop the timer. Dismissing it (possible since Android 14) stops the timer.
- **App** (launcher, notification tap, or long press on the tile): pick a preset or enter hours and minutes
  for a timer of up to 24 hours. **Set to** replaces the running timer. The editor keeps your draft across rotation.
  Starting, replacing or testing a timer in the app brings the countdown into view. A screen reader gives the
  time left in seconds during the final minute.

**Before the timer ends**:
- **Vibrate**: a small vibration warns that the fade starts soon (light by default, up to strong, or off), 1 to 10
  minutes before (1 by default). The **Test** button vibrates right away.
- **Shake to keep listening** (optional): from the warning until the end of the fade, shaking the phone extends the
  timer by the `+` step, or stops the fade: playback goes on at its volume, with a new timer. The shake strength has five
  levels. **Test the shake** shows how hard you shake against the selected threshold. The test pauses when you leave
  the app. A running timer can still listen for shakes after its warning, including while the screen is locked.
  You can change the strength while it listens. Turning the feature off or changing the timer deadline ends
  that listening session.

The warning lead time appears when vibration or shake detection is on. Adjusting a slider saves its value when you release it.
The timer must run longer than the lead time to get a warning. For example, a two-minute timer with a one-minute
lead gives you a minute to shake the phone before the fade. A one-minute timer with the same lead skips the warning.

**When the timer ends**:
- **Fade out**: how long the volume takes to go down, whatever the volume: 30 seconds by default, up to a minute, or off
  to pause right away. The steps get longer as it gets quiet.
- **Test the timer end**: play something and start a 10 second timer (the screen can be locked): ZzzTimer then reports
  whether it could lower the volume, pause and rewind.

**Bedtime** (optional): from bedtime (23:00 by default) and for 3 hours, playing something without a timer starts one of
the default duration. Bedtime follows local time. If the clocks skip the selected time, that night's start moves forward
by the length of the clock change. The listening window lasts three elapsed hours.

**Rewind to where the fade started** (optional): once paused, playback goes back to where the volume started to fade,
plus 5% of the fade, and at most the fade played at 3× speed. It needs *Notification access*, only to find the playing
media: ZzzTimer never reads notifications. If the APK was installed from a browser or a file manager, Android may first
ask to allow *restricted settings*, from ZzzTimer's App info menu (⋮). With it, ZzzTimer also pauses the playing app
directly, rather than the app that played last.

If Android restricts ZzzTimer in the background (battery usage *Restricted*, Samsung's *Deep sleeping apps*), the app
warns that the timer may not pause playback. On Samsung phones, also keep ZzzTimer out of *Sleeping apps*.

## Automation

Tools like [Tasker](https://tasker.joaoapps.com/) or `adb` can control the timer with explicit broadcasts to
`io.github.abhik9.zzztimer/.automation.AutomationReceiver`. For debug builds, use
`io.github.abhik9.zzztimer.debug/io.github.abhik9.zzztimer.automation.AutomationReceiver`. The action strings are the same in both builds.
This can be turned off in the app settings.

| Action (`io.github.abhik9.zzztimer.action.…`) | Effect                                                              |
|-----------------------------------------------|---------------------------------------------------------------------|
| `START`                                       | Starts a timer of `duration` seconds, or of the default duration    |
| `UPDATE`                                      | Adds `duration` seconds (can be negative) to the running timer      |
| `INCREMENT` / `DECREMENT`                     | Extends / reduces the running timer by the configured step          |
| `TOGGLE`                                      | Starts the default timer, or stops the running one                  |
| `STOP`                                        | Stops the running timer                                             |

`duration` is a `long` or `int` extra, capped to 24 hours:

```bash
adb shell am broadcast -n io.github.abhik9.zzztimer/.automation.AutomationReceiver \
  -a io.github.abhik9.zzztimer.action.START --el duration 600
```

## Diagnostics

To investigate an issue, turn on **Record diagnostics** in the app settings, reproduce it, then **Export log** to a file.
The log records what the timer does and why (timer operations, alarms, deadlines, the warning, shakes, bedtime, the
fade out and its report, the sleep service, automation, permissions, crashes), and the export starts with a snapshot of
the app and device state. It is off by
default, capped at about 512 KB, and never leaves the device unless exported (see the [privacy policy](PRIVACY.md)).

## How it works

- The ongoing notification is the timer's source of truth: the timer exists only while it is posted, and the system
  removes it at the deadline ([`setTimeoutAfter`](https://developer.android.com/reference/android/app/Notification.Builder#setTimeoutAfter(long))).
  Nothing about it is persisted, so there is nothing to clean up after a reboot.
- The deadline is tracked on the monotonic `elapsedRealtime` clock: changing the time or time zone doesn't affect it.
- When the timer ends, a service fades out and pauses playback (the system may stop it about a minute later, hence the
  maximum fade). Up to Android 16, the notification
  [`deleteIntent`](https://developer.android.com/reference/android/app/Notification.Builder#setDeleteIntent(android.app.PendingIntent))
  starts it. Since Android 17, [background audio hardening](https://developer.android.com/about/versions/17/changes/bg-audio)
  requires a foreground service, which an exact alarm starts instead (hence the *Alarms & reminders* permission). Only a
  service started while you use ZzzTimer (app, tile, widget or notification) may lower the volume, so it is started with
  the timer, and kept running with its notification until it ends. Timers started in the background (automation,
  bedtime) pause without fading, unless extended or reduced from the notification.
- The warning before the end is another alarm, exact when allowed. When shaking is on, it also starts the sleep service,
  which watches the accelerometer in the foreground until the sleep is done.
- Bedtime is an alarm checking about every 5 minutes during the window whether media plays, scheduled again after a
  reboot, an update, or a time or time zone change.
- A signal received well before the deadline means the notification was dismissed: the timer is cancelled instead.
- To rewind, the service reads the position of the playing [media session](https://developer.android.com/reference/android/media/session/MediaController)
  when the fade starts and when it ends, then seeks back. Positions are in media time, so the playback speed is
  accounted for. Players that can't seek (e.g. live streams) are only paused. The Notification access listener is only
  there to be enabled: it unbinds itself right away, and never receives notifications.

### Follow a timer through the code

1. Start in [ZzzTimerApp.kt](app/src/main/kotlin/io/github/abhik9/zzztimer/ZzzTimerApp.kt).
   The `Context.sleepTimer()` factory gives every entry point the same Android adapters. Receivers and the activity
   call timer operations on the main thread so starts, stops and adjustments run in order.
2. [SleepTimer.kt](core/src/main/kotlin/io/github/abhik9/zzztimer/core/SleepTimer.kt) checks permissions, arms the
   trigger, posts the notification and sends the resulting timer to the screen, tile and widgets. A settings refresh
   preserves the monotonic deadline. When a callback arrives, the deadline identifies which timer it belongs to.
3. [AndroidSleepTrigger.kt](app/src/main/kotlin/io/github/abhik9/zzztimer/timer/AndroidSleepTrigger.kt) selects
   the notification timeout or exact alarm for the device. The service checks for a replacement timer **before**
   changing its foreground notification. Changing that notification can remove the running timer from Android's
   active notification list.
4. [SleepService.kt](app/src/main/kotlin/io/github/abhik9/zzztimer/sleep/SleepService.kt) owns the foreground
   notification and shake sensor. [ServiceLifecycle](core/src/main/kotlin/io/github/abhik9/zzztimer/core/ServiceLifecycle.kt)
   tracks the timer hold, shake watch and active fades by deadline. A new deadline cancels the old watch.
   A cleared notification can mean the fade just started, so the watch stays active until the matching fade finishes.
   `SleepRoutine` runs the fade, pause and optional rewind on a worker dispatcher. If a shake interrupts the fade,
   it restores the volume and keeps playing. If a player ignores a pause request, the volume stays low.
5. [MainViewModel.kt](app/src/main/kotlin/io/github/abhik9/zzztimer/ui/MainViewModel.kt) reads the posted timer on
   subscription and on return to the activity. While the screen is open it receives changes from timer operations,
   preferences and the diagnostics writer. Only the visible countdown needs a one-second tick.

Start with the JVM tests when changing timer rules.
[SleepTimerTest.kt](core/src/test/kotlin/io/github/abhik9/zzztimer/core/SleepTimerTest.kt) uses a fake display, trigger
and two clocks. Advance the elapsed clock to exercise a deadline and change the wall clock independently to exercise
a clock correction. Service ownership and audio cleanup have their own suites in the same directory.

For bedtime changes, [BedtimeTest.kt](core/src/test/kotlin/io/github/abhik9/zzztimer/core/BedtimeTest.kt) covers a
clock change in Nuuk that shifts a 23:30 bedtime into the next calendar day.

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
4. Run the JVM tests and build the debug APK with the checked-in wrapper. On Windows, use `gradlew.bat` for these commands.

   ```sh
   ./gradlew :core:test :app:assembleDebug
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

Open `core/build/reports/tests/test/index.html` for individual test results. Kotlin and Android lint warnings fail
the build. CI also runs ktlint, and the workflow checks run zizmor. See the [CI workflow](.github/workflows/ci.yml)
for tool versions and commands, and the [release guide](RELEASING.md) for signing and publication.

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

- Signing certificate (SHA-256), checked by `apksigner verify --print-certs`, AppVerifier or Obtainium:
  `95:E5:0C:F0:03:27:57:2F:5E:89:C2:25:AF:ED:42:FF:1A:06:3E:F1:2E:3E:ED:07:5F:F3:AB:4B:67:9C:F0:08`
- Build provenance: `gh attestation verify ZzzTimer-vX.Y.Z.apk --repo abhi-k9/ZzzTimer`
- Checksum: `sha256sum --check ZzzTimer-vX.Y.Z.apk.sha256`

## License

[Apache License 2.0](LICENSE). No Internet permission, no data collected: see the [privacy policy](PRIVACY.md).
