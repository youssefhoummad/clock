# الساعة / Clock

تطبيق أندرويد بالكوتلن: منبه، ساعة عالمية، ساعة إيقاف، ومؤقت. الواجهة من اليمين إلى اليسار.

An Android app in Kotlin: alarms, world clock, stopwatch and timer. The interface is right-to-left.

## المزايا / Features

- **المنبه / Alarms**: add, edit and delete; on/off switch; repeat days (once, every day, weekdays, or chosen days); ringtone picker; vibrate; delete after ringing; label. Alarms use `setAlarmClock`, so they ring on time even in Doze mode, and they are rescheduled after a reboot. The ring screen has Snooze (limited per ring) and Stop.
- **الساعة العالمية / World clock**: analog face and digital time for each city, city search, time offset, saved between launches. Defaults: Riyadh and Casablanca.
- **ساعة الإيقاف / Stopwatch**: centiseconds, start, pause, laps, reset. Keeps running when the app is in the background.
- **المؤقت / Timer**: hours, minutes and seconds wheels, six recent durations, start, pause, cancel. Rings even when the app is closed.
- **الإعدادات / Settings** (three-dot button): silence duration, snooze duration and snooze count, ring volume, ringtones for alarms and timers, vibration, volume-key action, lock-screen display, pre-ring notification 10 minutes before an alarm, and the wheel tick sound. Each setting is saved and applied at once. A help screen covers battery optimisation, exact alarms, notifications and full-screen alerts.
- **تحديد متعدد / Multi-select**: long-press an alarm to select several, select all, then delete them from the bottom bar.
- **الوضع الداكن / Dark mode**: follows the system setting (true black page, dark grey cards).
- **Icons**: Tabler Icons (MIT), outline for unselected tabs and filled for the selected one. Licence in `licenses/Tabler-Icons-MIT.txt`.

## التثبيت / Install

1. Download `clock-android-0.1.10.apk` from the latest release.
2. Allow installs from this source (Settings, then Install unknown apps, then your browser or file manager).
3. Open the file and tap Install.
4. Open the app, then go to the menu (three dots) and open the help screen. Follow its advice on battery optimisation, exact alarms and notifications.

## البناء / Build

Requirements: JDK 17, Android SDK platform 34, build-tools 34.0.0, Gradle 8.7.

```
gradle testDebugUnitTest assembleDebug
```

Release builds are signed when these environment variables are set: `ANDROID_KEYSTORE_PATH`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD`. The keystore is never stored in this repository. CI reads it from encrypted secrets.

## CI

The GitHub Actions workflow (`.github/workflows/ci.yml`) runs unit tests, lint and builds. It then runs an Android 14 (API 34) emulator in Arabic: it takes screenshots of each tab, compares them with the design (`docs/reference/`), and runs a smoke test (an alarm one minute ahead and a 5 second timer). Any crash of the app fails the job. Tags `v*` publish a GitHub Release with the APK and the screenshots.

## الأيقونات / Icons

The tab and button icons (`app/src/main/res/drawable/ic_glyph_*.xml`) are converted from [Tabler Icons](https://tabler.io/icons) (MIT licence, copyright Paweł Kuna, see [licenses/Tabler-Icons-MIT.txt](licenses/Tabler-Icons-MIT.txt)). Outline icons are used for unselected tabs and filled ones for the selected tab. The launcher icon is based on the app's own design image, with its white background removed.

## الترخيص / License

MIT. See [LICENSE](LICENSE).

## ملاحظات / Notes

- Tested on an emulator only. Real phones differ by manufacturer; battery settings in particular may stop alarms. Use the in-app help screen.
