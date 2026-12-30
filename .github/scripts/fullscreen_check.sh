#!/usr/bin/env bash
# What the alarm does with the screen, measured in the states that matter:
#   1. locked, screen off            -> the ring screen must take the screen over the keyguard
#   2. unlocked, another app in front, no "appear over other apps" permission -> a banner only
#   3. the same, with the permission granted -> the ring screen must take the screen
# Then the timer tab, including the row that stops the media when the timer ends.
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
  adb shell dumpsys notification --noredact 2>/dev/null | grep -E "pkg=$PKG|importance=" | head -3
  echo "-- permissions:"
  echo "USE_FULL_SCREEN_INTENT: $(adb shell appops get "$PKG" USE_FULL_SCREEN_INTENT 2>&1 | tr -d '\r')"
  echo "SYSTEM_ALERT_WINDOW:    $(adb shell appops get "$PKG" SYSTEM_ALERT_WINDOW 2>&1 | tr -d '\r')"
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
adb shell dumpsys power 2>/dev/null | grep -E "mWakefulness=" | head -1 > "$OUT/locked-wake-before.txt"
wait_ring 150
sleep 3
adb exec-out screencap -p > "$SHOTS/20-locked-ring.png"
state > "$OUT/locked-state.txt"
adb shell dumpsys power 2>/dev/null | grep -E "mWakefulness=" | head -1 > "$OUT/locked-wake-after.txt"
{
  echo "before the alarm: $(cat "$OUT/locked-wake-before.txt")"
  echo "after the alarm:  $(cat "$OUT/locked-wake-after.txt")"
  echo "the screen woke by itself: $(grep -q "mWakefulness=Awake" "$OUT/locked-wake-after.txt" && echo True || echo False)"
} | tee "$OUT/locked-wake.txt"
cat "$OUT/locked-state.txt"
echo "== shot: $(stat -c%s "$SHOTS/20-locked-ring.png" 2>/dev/null) bytes"

adb shell am force-stop "$PKG" || true
wake
sleep 1
adb shell locksettings clear --old 1234 >/dev/null 2>&1 || true
adb shell wm dismiss-keyguard >/dev/null 2>&1 || true
sleep 2

echo "############ CASE 2: unlocked, another app in front, no overlay permission"
adb shell appops set "$PKG" SYSTEM_ALERT_WINDOW deny >/dev/null 2>&1 || true
# The device can still be locked from case 1: unlock it first, or the notice shot is a PIN pad.
wake
adb shell locksettings clear --old 1234 >/dev/null 2>&1 || true
adb shell wm dismiss-keyguard >/dev/null 2>&1 || true
sleep 2
adb shell input keyevent KEYCODE_WAKEUP >/dev/null 2>&1
adb shell am force-stop "$PKG" || true
adb shell am start -n "$PKG/.ui.MainActivity" >/dev/null 2>&1
sleep 5
# Prove the shot is the app and not a lock screen before taking it.
if ! adb shell dumpsys activity activities 2>/dev/null | grep -E "topResumedActivity" | grep -q "MainActivity"; then
  echo "== the alarm screen is not in front; unlocking once more"
  adb shell wm dismiss-keyguard >/dev/null 2>&1 || true
  adb shell am start -n "$PKG/.ui.MainActivity" >/dev/null 2>&1
  sleep 4
fi
adb exec-out screencap -p > "$SHOTS/24-overlay-notice.png"
echo "== notice shot: $(stat -c%s "$SHOTS/24-overlay-notice.png" 2>/dev/null) bytes"
# The member's own dismissal: the x on the row must hide it for good.
python3 - "$ROOT" "$SHOTS" <<'PY2'
import os, sys, time
root, shots = sys.argv[1], sys.argv[2]
sys.path.insert(0, os.path.join(root, ".github", "scripts"))
import shots as S
try:
    S.tap_text(None, desc="إخفاء")
    time.sleep(2)
    S.screenshot(os.path.join(shots, "24b-notice-dismissed.png"))
    tree = S.dump_nodes()
    gone = all("شاشة المنبه لا تفتح ملء الشاشة" not in (n.get("text") or "") for n in tree.iter("node"))
    print("notice row gone after dismissal:", gone)
    open(os.path.join(shots, "notice-dismissed.txt"), "w").write("gone after dismissal: %s\n" % gone)
except SystemExit as exc:
    print("dismiss step failed:", exc)
PY2

# Dismissing must not silence it for good: reopened while the permission is still missing, the row
# has to be there again.
adb shell am force-stop "$PKG" || true
adb shell am start -n "$PKG/.ui.MainActivity" >/dev/null 2>&1
sleep 5
adb exec-out screencap -p > "$SHOTS/24c-notice-returned.png"
python3 - "$ROOT" "$OUT" <<'PY2B'
import os, sys
root, out = sys.argv[1], sys.argv[2]
sys.path.insert(0, os.path.join(root, ".github", "scripts"))
import shots as S
try:
    tree = S.dump_nodes()
    back = any("شاشة المنبه لا تفتح ملء الشاشة" in (n.get("text") or "") for n in tree.iter("node"))
    print("notice row back while the permission is still missing:", back)
    open(os.path.join(out, "notice-returned.txt"), "w").write(
        "notice row back after reopening the app: %s\n" % back)
except SystemExit as exc:
    print("notice return step failed:", exc)
    open(os.path.join(out, "notice-returned.txt"), "w").write("dump failed: %s\n" % exc)
PY2B

# The help page that explains the same permission.
python3 - "$ROOT" "$SHOTS" <<'PY'
import os, sys, time
root, shots = sys.argv[1], sys.argv[2]
sys.path.insert(0, os.path.join(root, ".github", "scripts"))
import shots as S
try:
    S.tap_text(None, desc="القائمة")
    S.tap_text("الإعدادات")
    S.tap_text("البطارية والتنبيهات")
    time.sleep(1)
    S.screenshot(os.path.join(shots, "25-help.png"))
    S.tap_text(None, desc="رجوع")
    S.tap_text(None, desc="رجوع")
except SystemExit as exc:
    print("help page step failed:", exc)
PY

seed_alarm 2 9312 "منبه تجريبي 2"
adb shell svc power stayon true >/dev/null 2>&1 || true
adb shell input keyevent KEYCODE_HOME
sleep 1
adb shell am start -a android.settings.SETTINGS >/dev/null 2>&1
sleep 3
adb exec-out screencap -p > "$SHOTS/21-unlocked-before-ring.png"
state > "$OUT/unlocked-denied-before.txt"
# The card is a heads-up: photograph it the moment the notification is posted, not after it folds away.
posted=""
for i in $(seq 1 150); do
  sleep 1
  if adb shell dumpsys notification --noredact 2>/dev/null | grep -q "pkg=$PKG"; then posted=1; break; fi
done
echo "== the alarm notification appeared: ${posted:-no} after ${i}s"
# The heads-up folds away after a few seconds, so keep taking frames and let the report pick the one
# where the card is actually on screen.
for n in 1 2 3 4 5 6; do
  adb exec-out screencap -p > "$SHOTS/22-card-$n.png"
done
wait_ring 5
sleep 1
adb exec-out screencap -p > "$SHOTS/22a-unlocked-ring-denied.png"
state > "$OUT/unlocked-denied-state.txt"
cat "$OUT/unlocked-denied-state.txt"
echo "== shot: $(stat -c%s "$SHOTS/22-unlocked-ring-denied.png" 2>/dev/null) bytes"
# The alarm card while he is inside another app: its line, and that its own buttons answer it.
# The card is a RemoteViews view: dumpsys carries its layout id and the action count, never the
# text, so the sentence is read from the UI tree once the shade is open.
adb shell dumpsys notification --noredact 2>/dev/null | grep -A8 "pkg=$PKG" | head -40 > "$OUT/denied-notification.txt"
cat "$OUT/denied-notification.txt"
echo "== the card has actions: $(grep -o "actions=[0-9]*" "$OUT/denied-notification.txt" | head -1)" > "$OUT/permission-line.txt"
adb shell cmd statusbar expand-notifications >/dev/null 2>&1
sleep 2
adb exec-out screencap -p > "$SHOTS/22b-denied-shade.png"
# The action must open this app's own «appear over other apps» page, not the general settings list.
python3 - "$ROOT" "$SHOTS" "$OUT" <<'PY4'
import os, sys, time
root, shots, out = sys.argv[1], sys.argv[2], sys.argv[3]
sys.path.insert(0, os.path.join(root, ".github", "scripts"))
import shots as S
try:
    tree = S.dump_nodes()
    said = any("الإذن بالظهور فوق التطبيقات غير مسموح" in (n.get("text") or "") for n in tree.iter("node"))
    node = S.find(tree, text="فتح الإعداد") or S.find(tree, desc="فتح الإعداد")
    with open(os.path.join(out, "permission-line.txt"), "a") as f:
        f.write("the card says the permission is missing: %s\nthe card carries the setting action: %s\n"
                % (said, node is not None))
    print("sentence on the card:", said, "action:", node is not None)
    if node is None:
        raise SystemExit("the card has no setting action in the shade")
    S.tap_node(node)
    time.sleep(3)
    S.screenshot(os.path.join(shots, "22d-overlay-setting.png"))
    focus = S.adb("shell", "dumpsys", "window").decode("utf-8", "replace")
    lines = [l.strip() for l in focus.splitlines() if "mCurrentFocus" in l]
    top = S.adb("shell", "dumpsys", "activity", "activities").decode("utf-8", "replace")
    resumed = [l.strip() for l in top.splitlines() if "topResumedActivity" in l or "ResumedActivity" in l]
    shade = any("NotificationShade" in l for l in lines)
    open(os.path.join(out, "overlay-setting.txt"), "w").write(
        "setting action tapped\nthe shade is still in front: %s\n" % shade
        + "\n".join(lines[:3]) + "\n" + "\n".join(resumed[:3]) + "\n")
    print("setting action ->", lines[:1], resumed[:1])
except SystemExit as exc:
    print("setting action step failed:", exc)
    open(os.path.join(out, "overlay-setting.txt"), "w").write("failed: %s\n" % exc)
PY4
adb shell input keyevent KEYCODE_BACK >/dev/null 2>&1
sleep 2
adb shell cmd statusbar expand-notifications >/dev/null 2>&1
sleep 2
python3 - "$ROOT" "$SHOTS" "$OUT" <<'PY3'
import os, sys, time
root, shots, out = sys.argv[1], sys.argv[2], sys.argv[3]
sys.path.insert(0, os.path.join(root, ".github", "scripts"))
import shots as S
try:
    node = S.find(S.dump_nodes(), desc="إيقاف")
    if node is None:
        raise SystemExit("the card has no stop button")
    S.tap_node(node)
    time.sleep(2)
    S.screenshot(os.path.join(shots, "22c-card-stop-tapped.png"))
    services = S.adb("shell", "dumpsys", "activity", "services").decode("utf-8", "replace")
    notes = S.adb("shell", "dumpsys", "notification").decode("utf-8", "replace")
    stopped = "RingService" not in services
    gone = "com.yousser.clock" not in notes
    open(os.path.join(out, "card-stop.txt"), "w").write(
        "stop button tapped\nring service stopped: %s\nnotification gone: %s\n" % (stopped, gone))
    print("stop button:", stopped, gone)
except SystemExit as exc:
    print("card button step failed:", exc)
PY3
adb shell cmd statusbar collapse >/dev/null 2>&1
sleep 1
adb logcat -d 2>/dev/null | grep -iE "background activity|Abort background|BAL " | tail -20 > "$OUT/bal.txt" || true

adb shell am force-stop "$PKG" || true
wake
adb shell wm dismiss-keyguard >/dev/null 2>&1 || true
sleep 2

echo "############ CASE 3: unlocked, another app in front, overlay permission granted"
adb shell appops set "$PKG" SYSTEM_ALERT_WINDOW allow >/dev/null 2>&1 || true
echo "== SYSTEM_ALERT_WINDOW now: $(adb shell appops get "$PKG" SYSTEM_ALERT_WINDOW 2>&1 | tr -d '\r')"
seed_alarm 2 9313 "منبه تجريبي 3"
adb shell svc power stayon true >/dev/null 2>&1 || true
adb shell input keyevent KEYCODE_HOME
sleep 1
adb shell am start -a android.settings.SETTINGS >/dev/null 2>&1
sleep 3
adb exec-out screencap -p > "$SHOTS/26-unlocked-granted-before-ring.png"
state > "$OUT/unlocked-granted-before.txt"
wait_ring 150
sleep 3
adb exec-out screencap -p > "$SHOTS/27-unlocked-ring-granted.png"
sleep 8
adb exec-out screencap -p > "$SHOTS/27b-unlocked-ring-granted-settled.png"
state > "$OUT/unlocked-granted-state.txt"
cat "$OUT/unlocked-granted-state.txt"
echo "== shot: $(stat -c%s "$SHOTS/27-unlocked-ring-granted.png" 2>/dev/null) bytes"
{
  echo "-- ring screen resumed over the other app:"
  adb shell dumpsys activity activities 2>/dev/null | grep -E "topResumedActivity|ResumedActivity" | head -3
  echo "-- the notification's channel while the screen is up:"
  adb shell dumpsys notification --noredact 2>/dev/null | grep -o "channel=[a-z_]*" | head -3
} | tee "$OUT/granted-ring.txt"
adb logcat -d 2>/dev/null | grep -iE "background activity|Abort background|BAL " | tail -20 > "$OUT/bal-granted.txt" || true
cat "$OUT/bal-granted.txt"

adb shell svc power stayon false >/dev/null 2>&1 || true
adb shell am force-stop "$PKG" || true
wake
adb shell wm dismiss-keyguard >/dev/null 2>&1 || true
sleep 2

echo "############ CASE 4: the permission is granted, the start refused anyway"
# A phone can hold the permission and still refuse the start: Android 14 background activity rules,
# and MIUI's own battery saving. The emulator is not MIUI, so each knob Android does expose is tried
# and reported, and the case where the start fails outright is photographed.
adb shell appops set "$PKG" SYSTEM_ALERT_WINDOW allow >/dev/null 2>&1 || true
echo "== SYSTEM_ALERT_WINDOW: $(adb shell appops get "$PKG" SYSTEM_ALERT_WINDOW 2>&1 | tr -d '\r')"
# 4a: the background-activity knob, if this build of Android knows it.
adb shell appops set "$PKG" START_ACTIVITIES_FROM_BACKGROUND deny 2>&1 | tee "$OUT/bal-appop.txt" || true
# 4b: restricted standby bucket, the closest this emulator gets to a phone's battery saving.
adb shell am set-standby-bucket "$PKG" restricted >/dev/null 2>&1 || true
echo "== standby bucket: $(adb shell am get-standby-bucket "$PKG" 2>&1 | tr -d '\r')"
seed_alarm 2 9314 "منبه تجريبي 4"
adb shell svc power stayon true >/dev/null 2>&1 || true
adb shell input keyevent KEYCODE_HOME
sleep 1
adb shell am start -a android.settings.SETTINGS >/dev/null 2>&1
sleep 3
adb exec-out screencap -p > "$SHOTS/32-refused-before-ring.png"
wait_ring 90
sleep 6
adb exec-out screencap -p > "$SHOTS/33-refused-ring.png"
state > "$OUT/refused-state.txt"
cat "$OUT/refused-state.txt"
adb shell dumpsys notification --noredact 2>/dev/null | grep -A8 "pkg=$PKG" | head -40 > "$OUT/refused-notification.txt"
adb shell cmd statusbar expand-notifications >/dev/null 2>&1
sleep 2
adb exec-out screencap -p > "$SHOTS/33b-refused-shade.png"
python3 - "$ROOT" "$OUT" <<'PY5'
import os, sys
root, out = sys.argv[1], sys.argv[2]
sys.path.insert(0, os.path.join(root, ".github", "scripts"))
import shots as S
try:
    tree = S.dump_nodes()
    said = any("لم تظهر شاشة المنبه" in (n.get("text") or "") for n in tree.iter("node"))
    print("4b the card says the screen did not open:", said)
    open(os.path.join(out, "refused-line.txt"), "w").write("card says the screen did not open: %s\n" % said)
except SystemExit as exc:
    print("4b shade step failed:", exc)
    open(os.path.join(out, "refused-line.txt"), "w").write("dump failed: %s\n" % exc)
PY5
adb shell cmd statusbar collapse >/dev/null 2>&1
sleep 1
adb logcat -d 2>/dev/null | grep -iE "background activity|Abort background|BAL |refus" | tail -20 > "$OUT/bal-refused.txt" || true
cat "$OUT/bal-refused.txt"
adb shell am set-standby-bucket "$PKG" active >/dev/null 2>&1 || true
adb shell appops set "$PKG" START_ACTIVITIES_FROM_BACKGROUND allow >/dev/null 2>&1 || true
adb shell am force-stop "$PKG" || true
wake
adb shell wm dismiss-keyguard >/dev/null 2>&1 || true
sleep 2

# 4c: a start that fails outright (the ring screen cannot be opened at all).
adb shell pm disable --user 0 "$PKG/.alarm.RingActivity" 2>&1 | tee "$OUT/ring-activity-disabled.txt" || true
adb shell dumpsys package "$PKG" 2>/dev/null | grep -A4 "alarm.RingActivity" | grep -iE "enabled=|disabled" | head -3 | tee -a "$OUT/ring-activity-disabled.txt"
seed_alarm 2 9315 "منبه تجريبي 5"
adb shell svc power stayon true >/dev/null 2>&1 || true
adb shell input keyevent KEYCODE_HOME
sleep 1
adb shell am start -a android.settings.SETTINGS >/dev/null 2>&1
sleep 3
adb exec-out screencap -p > "$SHOTS/34-start-failed-before.png"
wait_ring 150
sleep 8
adb exec-out screencap -p > "$SHOTS/35-start-failed-ring.png"
state > "$OUT/start-failed-state.txt"
cat "$OUT/start-failed-state.txt"
adb shell dumpsys notification --noredact 2>/dev/null | grep -A8 "pkg=$PKG" | head -40 > "$OUT/start-failed-notification.txt"
adb shell cmd statusbar expand-notifications >/dev/null 2>&1
sleep 2
adb exec-out screencap -p > "$SHOTS/35b-start-failed-shade.png"
python3 - "$ROOT" "$OUT" <<'PY6'
import os, sys
root, out = sys.argv[1], sys.argv[2]
sys.path.insert(0, os.path.join(root, ".github", "scripts"))
import shots as S
try:
    tree = S.dump_nodes()
    said = any("لم تظهر شاشة المنبه" in (n.get("text") or "") for n in tree.iter("node"))
    act = S.find(tree, text="فتح الإعداد") or S.find(tree, desc="فتح الإعداد")
    print("4c the card says the screen did not open:", said, "action:", act is not None)
    open(os.path.join(out, "start-failed-line.txt"), "w").write(
        "card says the screen did not open: %s\nsetting action: %s\n" % (said, act is not None))
except SystemExit as exc:
    print("4c shade step failed:", exc)
    open(os.path.join(out, "start-failed-line.txt"), "w").write("dump failed: %s\n" % exc)
PY6
adb shell cmd statusbar collapse >/dev/null 2>&1
sleep 1
adb logcat -d 2>/dev/null | grep -iE "ActivityNotFound|background activity|Abort background" | tail -10 > "$OUT/bal-start-failed.txt" || true
cat "$OUT/bal-start-failed.txt"
adb shell pm enable "$PKG/.alarm.RingActivity" >/dev/null 2>&1 || true
adb shell svc power stayon false >/dev/null 2>&1 || true
adb shell am force-stop "$PKG" || true
wake
adb shell wm dismiss-keyguard >/dev/null 2>&1 || true
sleep 2

echo "############ CASE 6: the alarm card at a large font, in Arabic"
# His phone runs Arabic at a large font. The card must show the name, the time and the note without
# clipping the text or the two round buttons, in the heads-up and in the shade.
adb shell settings put system font_scale 1.3 >/dev/null 2>&1 || true
adb shell appops set "$PKG" SYSTEM_ALERT_WINDOW deny >/dev/null 2>&1 || true
adb shell appops set "$PKG" USE_FULL_SCREEN_INTENT allow >/dev/null 2>&1 || true
seed_alarm 2 9317 "منبه تجريبي 7"
adb shell svc power stayon true >/dev/null 2>&1 || true
adb shell input keyevent KEYCODE_HOME
sleep 1
adb shell am start -a android.settings.SETTINGS >/dev/null 2>&1
sleep 3
for i in $(seq 1 150); do
  sleep 1
  if adb shell dumpsys notification --noredact 2>/dev/null | grep -q "pkg=$PKG"; then break; fi
done
for n in 1 2 3; do
  adb exec-out screencap -p > "$SHOTS/37-card-large-font-$n.png"
done
adb shell cmd statusbar expand-notifications >/dev/null 2>&1
sleep 2
adb exec-out screencap -p > "$SHOTS/37b-card-large-font-shade.png"
python3 - "$ROOT" "$OUT" <<'PY8'
import os, sys
root, out = sys.argv[1], sys.argv[2]
sys.path.insert(0, os.path.join(root, ".github", "scripts"))
import shots as S
try:
    tree = S.dump_nodes()
    texts = [n.get("text") or "" for n in tree.iter("node")]
    said = {
        "name": any("منبه تجريبي 7" in t for t in texts),
        "note": any("الإذن بالظهور فوق التطبيقات غير مسموح" in t or "الظهور فوق التطبيقات" in t for t in texts),
        "action": any("فتح الإعداد" in t for t in texts),
    }
    print("large font card:", said)
    open(os.path.join(out, "card-large-font.txt"), "w").write(
        "at font_scale 1.3 the card shows: %s\n" % said)
except SystemExit as exc:
    print("large font step failed:", exc)
    open(os.path.join(out, "card-large-font.txt"), "w").write("dump failed: %s\n" % exc)
PY8
adb shell cmd statusbar collapse >/dev/null 2>&1
adb shell am force-stop "$PKG" || true
adb shell settings put system font_scale 1.0 >/dev/null 2>&1 || true
adb shell svc power stayon false >/dev/null 2>&1 || true
adb shell appops set "$PKG" SYSTEM_ALERT_WINDOW allow >/dev/null 2>&1 || true
wake
adb shell wm dismiss-keyguard >/dev/null 2>&1 || true
sleep 2

echo "############ The timer tab"
# Three durations he used before, so the suggestions row is on screen; the first one matches the
# wheels and must read as selected by its outline, not by a filled blue pill.
cat > "$OUT/timer-prefs.xml" <<XML
<?xml version='1.0' encoding='utf-8' standalone='yes' ?>
<map>
    <string name="recent_timers">[300000,600000,900000]</string>
</map>
XML
adb shell am force-stop "$PKG" || true
adb shell "run-as $PKG sh -c 'cat > shared_prefs/clock_store.xml'" < "$OUT/timer-prefs.xml" || echo "timer seed failed"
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
node = None
try:
    node = S.find(S.dump_nodes(), text="إيقاف الوسائط عند انتهاء المؤقت")
except Exception as exc:
    print("timer option not found:", exc)
if node is not None:
    S.screenshot(os.path.join(shots, "28-timer-option-on.png"))
    S.tap_node(node)
    time.sleep(1)
    S.screenshot(os.path.join(shots, "29-timer-option-off.png"))
    S.tap_node(S.find(S.dump_nodes(), text="إيقاف الوسائط عند انتهاء المؤقت"))
    time.sleep(1)
    try:
        S.tap_text(None, desc="بدء المؤقت")
        time.sleep(2)
        S.screenshot(os.path.join(shots, "30-timer-running.png"))
    except SystemExit as exc:
        print("could not start the timer:", exc)
PY
adb shell am force-stop "$PKG" || true

echo "############ The health row on launch"
# Four things the alarm needs; take three of them away and open the app as he would.
adb shell appops set "$PKG" USE_FULL_SCREEN_INTENT deny >/dev/null 2>&1 || true
adb shell appops set "$PKG" SYSTEM_ALERT_WINDOW deny >/dev/null 2>&1 || true
adb shell pm revoke "$PKG" android.permission.POST_NOTIFICATIONS >/dev/null 2>&1 || true
adb shell dumpsys deviceidle whitelist -"$PKG" >/dev/null 2>&1 || true
cat > "$OUT/empty-prefs.xml" <<XML
<?xml version='1.0' encoding='utf-8' standalone='yes' ?>
<map>
    <string name="alarms">[{"id":9401,"h":6,"m":30,"on":false,"days":0,"ring":"","vib":true,"del":false,"label":"منبه تجريبي 1"}]</string>
</map>
XML
adb shell "run-as $PKG sh -c 'cat > shared_prefs/clock_store.xml'" < "$OUT/empty-prefs.xml" || echo "seed failed"
wake
adb shell wm dismiss-keyguard >/dev/null 2>&1 || true
adb shell am start -n "$PKG/.ui.MainActivity" >/dev/null 2>&1
sleep 5
adb exec-out screencap -p > "$SHOTS/31-health.png"
echo "== health shot: $(stat -c%s "$SHOTS/31-health.png" 2>/dev/null) bytes"
python3 - "$ROOT" "$OUT" <<'PY7'
import os, sys
root, out = sys.argv[1], sys.argv[2]
sys.path.insert(0, os.path.join(root, ".github", "scripts"))
import shots as S
try:
    tree = S.dump_nodes()
    texts = [n.get("text") or "" for n in tree.iter("node")]
    items = [name for name in ("ملء الشاشة", "الإشعارات", "قيود البطارية", "الظهور فوق التطبيقات")
             if any(t == name for t in texts)]
    title = any("إعداد مطلوب" in t for t in texts)
    print("health row on launch:", title, "items:", items)
    open(os.path.join(out, "health.txt"), "w").write(
        "the health row is shown: %s\nthe missing items it names: %s\n" % (title, ", ".join(items)))
except SystemExit as exc:
    print("health row step failed:", exc)
    open(os.path.join(out, "health.txt"), "w").write("dump failed: %s\n" % exc)
PY7
adb shell appops set "$PKG" USE_FULL_SCREEN_INTENT allow >/dev/null 2>&1 || true
adb shell appops set "$PKG" SYSTEM_ALERT_WINDOW allow >/dev/null 2>&1 || true
adb shell pm grant "$PKG" android.permission.POST_NOTIFICATIONS >/dev/null 2>&1 || true
adb shell dumpsys deviceidle whitelist +"$PKG" >/dev/null 2>&1 || true
adb shell am force-stop "$PKG" || true

echo "############ CASE 5: the full-screen alarm withdrawn, screen off, then the phone is picked up"
# MIUI takes this permission away on its own. The alarm must still ring, and the ring screen must be
# there the moment the screen comes on, without the member unlocking anything else.
adb shell appops set "$PKG" USE_FULL_SCREEN_INTENT deny >/dev/null 2>&1 || true
adb shell appops set "$PKG" SYSTEM_ALERT_WINDOW allow >/dev/null 2>&1 || true
wake
adb shell locksettings clear --old 1234 >/dev/null 2>&1 || true
adb shell wm dismiss-keyguard >/dev/null 2>&1 || true
sleep 1
seed_alarm 2 9316 "منبه تجريبي 6"
adb shell locksettings set-pin 1234 >/dev/null 2>&1 || true
adb shell input keyevent KEYCODE_SLEEP
sleep 3
adb shell dumpsys power 2>/dev/null | grep -E "mWakefulness=" | head -1 > "$OUT/fsi-withdrawn-sleeping.txt"
# The ring itself: the notification must be there even though the screen stayed off.
for i in $(seq 1 150); do
  sleep 1
  if adb shell dumpsys notification --noredact 2>/dev/null | grep -q "pkg=$PKG"; then break; fi
done
adb exec-out screencap -p > "$SHOTS/36-fsi-withdrawn-asleep.png"
adb shell dumpsys power 2>/dev/null | grep -E "mWakefulness=" | head -1 > "$OUT/fsi-withdrawn-after-ring.txt"
# He picks the phone up: the screen comes on, and the ring screen must be the thing he sees.
adb shell input keyevent KEYCODE_WAKEUP >/dev/null 2>&1
sleep 4
adb exec-out screencap -p > "$SHOTS/36b-fsi-withdrawn-woken.png"
{
  echo "the screen while the alarm rang, untouched: $(cat "$OUT/fsi-withdrawn-sleeping.txt") -> $(cat "$OUT/fsi-withdrawn-after-ring.txt")"
  echo "-- the ring screen after the screen came on:"
  adb shell dumpsys activity activities 2>/dev/null | grep -E "topResumedActivity" | head -2
  echo "ring screen resumed: $(adb shell dumpsys activity activities 2>/dev/null | grep -E "topResumedActivity" | grep -q RingActivity && echo True || echo False)"
} | tee "$OUT/fsi-withdrawn.txt"
adb shell input keyevent KEYCODE_BACK >/dev/null 2>&1 || true
adb shell am force-stop "$PKG" || true
wake
adb shell locksettings clear --old 1234 >/dev/null 2>&1 || true
adb shell wm dismiss-keyguard >/dev/null 2>&1 || true
adb shell appops set "$PKG" USE_FULL_SCREEN_INTENT allow >/dev/null 2>&1 || true
sleep 2
echo "############ done"
