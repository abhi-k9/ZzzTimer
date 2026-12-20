# Privacy policy

ZzzTimer has no Internet permission, advertising, analytics or automatic crash reporting.
The app stores settings and optional diagnostics in private storage and excludes them from Android backups
and device transfers. Uninstalling removes that private storage.

## What the app uses

- The running timer lives in an Android notification. Its countdown and controls can appear on the lock screen.
- The accelerometer measures motion during a shake test or while the timer listens for a shake. The app does
  not store raw sensor readings.
- With Notification access, the app can find a local player and compare its media item and position before and
  after a fade. It uses this information in memory to pause and request a rewind. It does not read notification content.
- Automation is on by default. Any local app can send timer commands. To disable them, turn off
  **Allow other apps to control the timer**. The receiver does not return your settings or diagnostics.

## Diagnostics and exports

**Record diagnostics** is off by default. When enabled, the app keeps about 512 KiB of recent events.
They can reveal when you use a timer, volume levels, whether audio is playing, alarm and service activity,
and error types. New entries omit player names, media identifiers, playback positions and exception messages.

**Export log** adds app and Android versions, elapsed time, permission and power status, time remaining,
and fade, warning and shake settings. You choose the destination. A cloud storage provider may upload the file.
Older entries recorded before an update may include device details, the playing app, media keys and more
detailed errors. Review a file before sharing it.

Turning recording off keeps existing entries. Use **Clear log** to remove them. Delete any exported copies
separately from the location where you saved them.

## Android permissions

| Permission | Purpose |
| --- | --- |
| Notifications | Display the timer, controls and test results. |
| Promoted notifications | Show the timer as a Live Update on supported devices from Android 16 QPR2. |
| Alarms & reminders | Trigger sleep on Android 17 and later and improve warning and bedtime timing. |
| Foreground service (media playback) | Fade and pause playback and listen for shakes near the deadline. |
| Vibration | Warn before the timer ends. |
| Run at startup | Schedule the next bedtime check after a reboot. |
| Notification access (optional) | Find the local playback session to pause and rewind. |

Use the [issue tracker](https://github.com/abhi-k9/ZzzTimer/issues) for questions. Issues are public.
