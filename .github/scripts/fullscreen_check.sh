#!/usr/bin/env bash
# What the alarm does with the screen, in the two states that matter: the phone locked with the
# screen off, and the phone unlocked with another app in front. Each case records a frame and the
# window state, so a claim about the full-screen alarm is measured instead of eyeballed.
set -uo pipefail
ROOT="$PWD"
OUT="$ROOT/out"
SHOTS="$OUT/shots"
mkdir -p "$SHOTS"
PKG=com.yousser.clock

wake() { adb shell input keyevent KEYCODE_WAKEUP >/dev/null 2>&1; }

seed_alarm() { # $1 minutes ahead, $2 alarm id, $3 label
  local h m total nh nm
  h=$(adb shell date +%H | tr -d '\r')
  m=$(adb shell date +%M | tr -d '\r')
  total=$(( (10#$h * 60 + 10#$m + $1) % 1440 ))
  nh=$(( total / 60 ))
  nm=$(( total % 60 ))
  echo "== device time $h:$m, alarm $2 set for $nh:$nm"
  cat > "$OUT/prefs-$2.xml" <<XML
<?xml version='1.0' encoding='utf-8' standalone='yes' ?>
<map>
    <string name="alarms">[{"id":$2,"h":$nh,"m":$nm,"on":true,"days":0,"ring":"","vib":true,"del":false,"label":"$3"}]</string>
</map>
XML
  adb shell am force-stop "$PKG" || true
  adb shell run-as "$PKG" mkdir -p shared_prefs || true
  adb shell "run-as $PKG sh -c 'cat > shared_prefs/clock_store.xml'" < "$OUT/prefs-$2.xml" || echo "seed failed"
  adb shell am start -n "$PKG/.ui.MainActivity" >/dev/null 2>&1
  sleep 5
}

wait_ring() { # $1 seconds to wait
  local i
  for i in $(seq 1 "$1"); do
    sleep 1
    if adb shell dumpsys activity activities 2>/dev/null | grep -E "topResumedActivity|ResumedActivity" | grep -q "RingActivity"; then
      echo "== the ring screen is the resumed activity after ${i}s"
      return 0
    fi
  done
  echo "== the ring screen never became the resumed activity within $1s"
  return 1
}

state() {
  echo "-- window:"
  adb shell dumpsys window 2>/dev/null | grep -E "mAwake=|mScreenOnFully|isKeyguardShowing|mKeyguardOccluded" | head -6
  echo "-- resumed:"
  adb shell dumpsys activity activities 2>/dev/null | grep -E "topResumedActivity|ResumedActivity" | head -3
  echo "-- ring notification:"
  adb shell dumpsys notification --noredact 2>/dev/null | grep -E "pkg=$PKG|fullScreenIntent|importance=" | head -8
  echo "-- permission:"
  adb shell appops get "$PKG" USE_FULL_SCREEN_INTENT 2>&1 | tr -d '\r'
}

echo "############ CASE 1: locked, screen off"
wake
adb shell wm dismiss-keyguard >/dev/null 2>&1
sleep 1
seed_alarm 2 9311 "منبه تجريبي"
adb shell locksettings set-pin 1234 >/dev/null 2>&1 || echo "could not set a pin"
adb shell locksettings set-disabled false >/dev/null 2>&1 || true
adb shell input keyevent KEYCODE_SLEEP
sleep 3
state > "$OUT/locked-before.txt"
wait_ring 150
sleep 3
adb exec-out screencap -p > "$SHOTS/20-locked-ring.png"
state > "$OUT/locked-state.txt"
cat "$OUT/locked-state.txt"
echo "== shot: $(stat -c%s "$SHOTS/20-locked-ring.png" 2>/dev/null) bytes"

adb shell am force-stop "$PKG" || true
wake
sleep 1
adb shell locksettings clear --old 1234 >/dev/null 2>&1 || true
adb shell wm dismiss-keyguard >/dev/null 2>&1 || true
sleep 2

echo "############ CASE 2: unlocked, screen on, another app in front"
seed_alarm 2 9312 "منبه تجريبي 2"
adb shell svc power stayon true >/dev/null 2>&1 || true
adb shell input keyevent KEYCODE_HOME
sleep 1
adb shell am start -a android.settings.SETTINGS >/dev/null 2>&1
sleep 3
adb exec-out screencap -p > "$SHOTS/21-unlocked-before-ring.png"
state > "$OUT/unlocked-before.txt"
wait_ring 150
sleep 3
adb exec-out screencap -p > "$SHOTS/22-unlocked-ring.png"
state > "$OUT/unlocked-state.txt"
cat "$OUT/unlocked-state.txt"
echo "== shot: $(stat -c%s "$SHOTS/22-unlocked-ring.png" 2>/dev/null) bytes"
adb logcat -d 2>/dev/null | grep -iE "background activity|Abort background|BAL " | tail -20 > "$OUT/bal.txt" || true
cat "$OUT/bal.txt"

adb shell svc power stayon false >/dev/null 2>&1 || true
adb shell am force-stop "$PKG" || true
wake
adb shell wm dismiss-keyguard >/dev/null 2>&1 || true
sleep 2

echo "############ The timer tab"
adb shell am start -n "$PKG/.ui.MainActivity" >/dev/null 2>&1
sleep 5
python3 - "$ROOT" "$SHOTS" <<'PY'
import os, sys, time
root, shots = sys.argv[1], sys.argv[2]
sys.path.insert(0, os.path.join(root, ".github", "scripts"))
import shots as S

S.tap_text("المؤقت")
time.sleep(2)
S.screenshot(os.path.join(shots, "23-timer-tab.png"))
# The stop-media row, when this build has it: capture it off, then on, then a running timer with it on.
node = None
try:
    node = S.find(S.dump_nodes(), text="إيقاف الوسائط عند انتهاء المؤقت")
except Exception as exc:
    print("timer option not found:", exc)
if node is not None:
    S.screenshot(os.path.join(shots, "24-timer-option-off.png"))
    S.tap_node(node)
    time.sleep(1)
    S.screenshot(os.path.join(shots, "25-timer-option-on.png"))
    # Start a short timer so the running state with the option on is captured too.
    try:
        S.tap_text(None, desc="بدء المؤقت")
        time.sleep(2)
        S.screenshot(os.path.join(shots, "26-timer-running-option-on.png"))
    except SystemExit as exc:
        print("could not start the timer:", exc)
PY
adb shell am force-stop "$PKG" || true
echo "############ done"
