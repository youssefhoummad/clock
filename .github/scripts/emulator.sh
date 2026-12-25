#!/usr/bin/env bash
# Runs on the API 34 emulator: installs the app, takes screenshots (light, dark, multi-select,
# settings, home screen), checks the dark bottom rows, runs the smoke test and checks for crashes.
set -uo pipefail
ROOT="$PWD"
OUT="$ROOT/out"
mkdir -p "$OUT/shots" "$OUT/compare"
PKG=com.yousser.clock

adb wait-for-device
until [ "$(adb shell getprop sys.boot_completed | tr -d '\r')" = "1" ]; do sleep 3; done
adb shell settings put global window_animation_scale 0
adb shell settings put global transition_animation_scale 0
adb shell settings put global animator_duration_scale 0
# Arabic locale for the system UI (best effort; the app forces right-to-left layout itself).
adb root >/dev/null 2>&1 && adb wait-for-device || true
adb shell settings put system system_locales ar-EG >/dev/null 2>&1 || true

adb install -r "$ROOT/app/build/outputs/apk/debug/app-debug.apk"
adb install -r -t "$ROOT/app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk"
adb shell pm grant "$PKG" android.permission.POST_NOTIFICATIONS || true
adb logcat -c

# Two switched-off alarms so the list, the multi-select bar and the settings have content.
# The debug build is debuggable, so the list is written straight into its preferences
# (the app is stopped here, so it reads the file when it starts).
cat > "$OUT/seed-prefs.xml" <<'XML'
<?xml version='1.0' encoding='utf-8' standalone='yes' ?>
<map>
    <string name="alarms">[{"id":9201,"h":6,"m":30,"on":false,"days":0,"ring":"","vib":true,"del":false,"label":"منبه تجريبي 1"},{"id":9202,"h":7,"m":15,"on":false,"days":31,"ring":"","vib":true,"del":false,"label":"منبه تجريبي 2"}]</string>
</map>
XML
adb shell am force-stop "$PKG" || true
adb shell run-as "$PKG" mkdir -p shared_prefs || echo "seed: mkdir failed"
adb shell "run-as $PKG sh -c 'cat > shared_prefs/clock_store.xml'" < "$OUT/seed-prefs.xml" || echo "seed step failed"
adb shell run-as "$PKG" cat shared_prefs/clock_store.xml > "$OUT/seed-check.txt" 2>&1 || echo "seed check failed"

adb shell am start -n "$PKG/.ui.MainActivity"
sleep 4
python3 -I "$ROOT/.github/scripts/shots.py" "$OUT/shots" || echo "screenshot step failed"

# Dark mode must not leave a bright strip at the bottom (the white strip bug).
PIXEL_PY="$HOME/pixel-venv/bin/python"
[ -x "$PIXEL_PY" ] || PIXEL_PY=python3
"$PIXEL_PY" -I "$ROOT/.github/scripts/pixel_check.py" 40 60 \
  "$OUT/shots/9-dark-alarm.png" "$OUT/shots/11-dark-settings.png" \
  || { echo "Pixel check failed: bright bottom rows in dark mode, or Pillow missing"; exit 1; }

# Smoke test: alarm one minute ahead, and a 5 second timer.
adb shell am instrument -w -e class com.yousser.clock.SmokeTest,com.yousser.clock.alarm.MediaStopTest "$PKG.test/androidx.test.runner.AndroidJUnitRunner" \
  | tee "$OUT/instrument.txt"
# The verdict is checked in its own workflow step, after the full-screen checks have run: a failing
# test must not cost the frames that show what the alarm actually did.
if grep -q "OK (" "$OUT/instrument.txt"; then
  echo "ok" > "$OUT/instrument-verdict.txt"
else
  echo "failed" > "$OUT/instrument-verdict.txt"
  echo "Instrumented tests failed (see out/instrument.txt)"
fi

# Fail on any crash or ANR of the app during the run.
adb logcat -d > "$OUT/logcat.txt"
if grep -q "FATAL EXCEPTION" "$OUT/logcat.txt" && grep -B2 -A12 "FATAL EXCEPTION" "$OUT/logcat.txt" | grep -q "$PKG"; then
  echo "Crash detected in $PKG"
  exit 1
fi
if grep -q "ANR in $PKG" "$OUT/logcat.txt"; then
  echo "ANR detected in $PKG"
  exit 1
fi

python3 -I "$ROOT/.github/scripts/compare.py" "$OUT/shots" "$ROOT/docs/reference" "$OUT/compare" || echo "comparison failed"
ls -la "$OUT/shots" "$OUT/compare"
