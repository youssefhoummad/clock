#!/usr/bin/env bash
# Proves the full-screen alarm: an alarm fires while the screen is off and the device is locked,
# and the ring screen must come up over the lock screen. Then it denies the Android 14
# full-screen permission and photographs the in-app row that explains how to allow it.
set -uo pipefail
ROOT="$PWD"
OUT="$ROOT/out"
mkdir -p "$OUT/shots"
PKG=com.yousser.clock

adb wait-for-device
adb shell input keyevent KEYCODE_WAKEUP >/dev/null 2>&1
adb shell wm dismiss-keyguard >/dev/null 2>&1
sleep 1

echo "== permission state before"
adb shell appops get "$PKG" USE_FULL_SCREEN_INTENT 2>&1 | tr -d '\r' || true

# An alarm two minutes ahead, written into the debug build's preferences, then armed by opening the app.
H=$(adb shell date +%H | tr -d '\r')
M=$(adb shell date +%M | tr -d '\r')
TOTAL=$(( (10#$H * 60 + 10#$M + 2) % 1440 ))
NH=$(( TOTAL / 60 ))
NM=$(( TOTAL % 60 ))
echo "== device time $H:$M, alarm at $NH:$NM"
cat > "$OUT/ring-prefs.xml" <<XML
<?xml version='1.0' encoding='utf-8' standalone='yes' ?>
<map>
    <string name="alarms">[{"id":9301,"h":$NH,"m":$NM,"on":true,"days":0,"ring":"","vib":true,"del":false,"label":"منبه تجريبي"}]</string>
</map>
XML
adb shell am force-stop "$PKG" || true
adb shell run-as "$PKG" mkdir -p shared_prefs || true
adb shell "run-as $PKG sh -c 'cat > shared_prefs/clock_store.xml'" < "$OUT/ring-prefs.xml" || echo "seed failed"
adb shell am start -n "$PKG/.ui.MainActivity" >/dev/null 2>&1
sleep 4

# A real lock screen: the emulator image has none by default, so the ring would come up on an
# unlocked device and prove nothing about the keyguard.
adb shell locksettings set-pin 1234 >/dev/null 2>&1 || echo "could not set a pin"
adb shell locksettings set-disabled false >/dev/null 2>&1 || true
adb shell input keyevent KEYCODE_SLEEP
sleep 2
adb shell dumpsys window 2>/dev/null | grep -E "mAwake|mScreenOn|isKeyguardShowing" | head -4
echo "== screen off, waiting for the alarm"
for i in $(seq 1 40); do
  sleep 5
  if adb shell dumpsys activity activities 2>/dev/null | grep -q "com.yousser.clock/.alarm.RingActivity"; then
    echo "== ring screen is up after $((i * 5))s"
    break
  fi
done
sleep 3
adb exec-out screencap -p > "$OUT/shots/14-lock-ring.png"
adb shell dumpsys window 2>/dev/null | grep -E "mDreamingLockscreen|isKeyguardShowing|mShowingLockscreen|mKeyguardOccluded|mAwake" | head -6
adb shell dumpsys activity activities 2>/dev/null | grep -E "ResumedActivity|topResumedActivity" | head -3
echo "== ring shot: $(stat -c%s "$OUT/shots/14-lock-ring.png") bytes"

# Leave the ring, then take the PIN off so the next shot is an unlocked phone.
adb shell am force-stop "$PKG" || true
adb shell input keyevent KEYCODE_WAKEUP >/dev/null 2>&1
sleep 1
adb shell locksettings clear --old 1234 >/dev/null 2>&1 || true
adb shell wm dismiss-keyguard >/dev/null 2>&1 || true
sleep 2
adb shell dumpsys window 2>/dev/null | grep -E "isKeyguardShowing" | head -2

# Deny the Android 14 full-screen permission and photograph the row that explains it.
adb shell appops set "$PKG" USE_FULL_SCREEN_INTENT deny 2>&1 | tr -d '\r' || true
echo "== permission state after deny"
adb shell appops get "$PKG" USE_FULL_SCREEN_INTENT 2>&1 | tr -d '\r' || true
adb shell am force-stop "$PKG" || true
adb shell am start -n "$PKG/.ui.MainActivity" >/dev/null 2>&1
sleep 5
adb exec-out screencap -p > "$OUT/shots/15-full-screen-notice.png"
echo "== notice shot: $(stat -c%s "$OUT/shots/15-full-screen-notice.png") bytes"
adb shell appops set "$PKG" USE_FULL_SCREEN_INTENT allow >/dev/null 2>&1 || true
adb shell locksettings clear --old 1234 >/dev/null 2>&1 || true
adb shell am force-stop "$PKG" || true
