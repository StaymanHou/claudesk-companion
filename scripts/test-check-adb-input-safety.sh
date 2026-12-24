#!/usr/bin/env bash
# Self-test for scripts/check-adb-input-safety.sh (fixture scripts in a scratch root) and for
# scripts/lib-adb-guard.sh (guard / relaunch against a stub `adb` on PATH). No device. Exit 0 = all pass.
# The cases are split into groups that share nothing (each run has its own scratch folder), and with no argument all
# groups run at the same time: in series they took 57 s (2026-12-24). A group that leaves no tally fails the run.
#   scripts/test-check-adb-input-safety.sh [group]
set -uo pipefail

here="$(cd "$(dirname "$0")" && pwd)"
repo="$(cd "$here/.." && pwd)"
check="$here/check-adb-input-safety.sh"
pass=0 failn=0
scratch="$(mktemp -d "${TMPDIR:-/tmp}/check-adb-input-safety-test.XXXXXX")"
trap 'rm -rf "$scratch"' EXIT

expect() { # <name> <want-exit> <got-exit> [extra-condition-result, 0 = ok]
  if [[ "$2" == "$3" && "${4:-0}" == 0 ]]; then echo "ok   - $1"; pass=$((pass + 1)); else
    echo "FAIL - $1 (want exit $2, got $3${4:+, extra condition $4})"; failn=$((failn + 1)); fi
}

# ---------- the pins ----------
root="$scratch/root"
fresh() { # a minimal tree: the real lib + one input-sending script under probes/
  rm -rf "$root"; mkdir -p "$root/scripts" "$root/probes/x"
  cp "$repo/scripts/lib-adb-guard.sh" "$root/scripts/"
  cat >"$root/probes/x/drive.sh" <<'S'
#!/usr/bin/env bash
. "$(dirname "$0")/../../scripts/lib-adb-guard.sh"
sh() { adb shell "$@" </dev/null; }
relaunch "$pkg" --es probeClip x || exit 2
tap() { guard "$pkg"; sh input tap 1 2; }
guard "$pkg"
adb shell input motionevent DOWN 1 2 </dev/null
adb shell input motionevent MOVE 3 4 </dev/null
adb shell input motionevent UP 3 4 </dev/null
S
}
f="$root/probes/x/drive.sh"
add() { printf '%s\n' "$@" >>"$f"; }
run() { "$check" "$root" >"$scratch/out" 2>&1; }

# the HID-button fixtures
hid="$root/probes/x/hid.sh"
fresh6() {
  fresh; cp "$repo/scripts/lib-mac-focus.sh" "$root/scripts/"
  cat >"$hid" <<'S'
#!/usr/bin/env bash
. "$(dirname "$0")/../../scripts/lib-mac-focus.sh"
label='Type "hello"'
hid_tap "$pkg" 1 2
S
}
drv="$root/probes/x/dry.sh"
freshd() {
  fresh
  cat >"$drv" <<'S'
#!/usr/bin/env bash
. "$(dirname "$0")/../../scripts/lib-adb-guard.sh"
relaunch "$pkg" --ez hidDryRun true
dry_tap "$pkg" 1 2  # Launch Claudesk
S
}

# the stub adb and its helpers
bin="$scratch/bin"; mkdir -p "$bin"
cat >"$bin/adb" <<'S'
#!/usr/bin/env bash
echo "$*" >>"$STUB_LOG"
case "$*" in
  "shell dumpsys window")
    # STUB_WINDOW2 (if set) is what shows once a second `am start` was sent (a swallowed first intent).
    if [[ -n "${STUB_WINDOW2:-}" && $(grep -c 'am start' "$STUB_LOG") -ge 2 ]]; then cat "$STUB_WINDOW2"; else cat "$STUB_WINDOW"; fi ;;
  "shell settings get global heads_up_notifications_enabled") echo "${STUB_HUN:-1}" ;;
esac
[[ "$1" == pull ]] && cp "${STUB_DUMP:-/dev/null}" "$3"
exit 0
S
chmod +x "$bin/adb"
# The lib's waits count tries, not time, so its sleeps are stubbed (they made this test take 40 s).
printf '#!/bin/sh\nexit 0\n' >"$bin/sleep"; chmod +x "$bin/sleep"
export STUB_LOG="$scratch/adb.log" STUB_WINDOW="$scratch/window.txt"
win() { # <focused package> <keyguard true|false>
  printf '  mCurrentFocus=Window{abc u0 %s/com.claudesk.companion.MainActivity}\n  isKeyguardShowing=%s\n' "$1" "$2" >"$STUB_WINDOW"
  : >"$STUB_LOG"
}
lib() { PATH="$bin:$PATH" bash -c ". '$repo/scripts/lib-adb-guard.sh'; $1; echo reached" >"$scratch/out" 2>&1; }
P=com.claudesk.companion.debug

banner='Dry run — nothing reaches the Mac'
dump() { printf '<hierarchy><node text="%s" package="%s" bounds="[0,0][1,1]" /></hierarchy>\n' "$1" "$2" >"$scratch/dump.xml"; }
export STUB_DUMP="$scratch/dump.xml"
H=heads_up_notifications_enabled
cover() { # <overlay package>: our banner, plus a node of <pkg> over (7,8)
  printf '<hierarchy><node text="%s" package="%s" bounds="[0,0][1,1]" /><node text="" package="%s" bounds="[0,0][100,300]" /></hierarchy>\n' "$banner" $P "$1" >"$scratch/dump.xml"
}

group_pins() {
"$check" >"$scratch/out" 2>&1; expect "the real tree passes" 0 $?
grep -q 'check-adb-input-safety: [1-9][0-9]* input-sending' "$scratch/out"; expect "the real tree has input-sending scripts to check" 0 $?
fresh; run; expect "a guarded fixture passes (same-line and previous-line guard; MOVE/UP unguarded)" 0 $?
fresh; add 'sh input tap 5 6'; run; expect "unguarded 'sh input tap' caught" 1 $?
grep -q '^probes/x/drive.sh:10: ' "$scratch/out"; expect "the hit names file:line" 0 $?
fresh; add 'adb shell input tap 5 6 </dev/null'; run; expect "unguarded 'adb shell input tap' caught (any prefix)" 1 $?
fresh; add 'adb -s SERIAL shell input tap 5 6'; run; expect "unguarded 'adb -s X shell input tap' caught" 1 $?
fresh; add 'sh input motionevent DOWN 5 6'; run; expect "unguarded touch-down caught" 1 $?
fresh; add 'guard "$pkg"' '' 'adb shell input tap 5 6'; run; expect "guard on the previous non-blank line passes" 0 $?
fresh; add 'guard "$pkg"' '# a comment between' 'sh input tap 5 6'; run; expect "a comment line between guard and tap is skipped" 0 $?
fresh; add 'guard "$pkg"; sleep 1; sh input tap 5 6'; run; expect "guard not the statement right before the tap caught" 1 $?
fresh; add 'guarded=1; sh input tap 5 6'; run; expect "a word starting with guard is not a guard" 1 $?
fresh; add 'if true; then guard "$pkg"; sh input tap 5 6; fi'; run; expect "'then guard …;' right before the tap passes" 0 $?
fresh; add 'f() { echo guard; sh input tap 5 6; }'; run; expect "'echo guard' is not a guard" 1 $?
fresh; add '# sh input tap 5 6'; run; expect "a commented-out tap is ignored" 0 $?
fresh; add 'guard "$pkg"; sh input text "hello"'; run; expect "text injection caught (even guarded)" 1 $?
fresh; add 'guard "$pkg"; adb shell input keyevent 66'; run; expect "key injection caught" 1 $?
fresh; add 'adb shell input swipe 1 2 3 4'; run; expect "swipe caught" 1 $?
fresh; add 'adb shell am force-stop "$pkg"'; run; expect "force-stop caught" 1 $?
fresh; add 'sh am start -a android.settings.SETTINGS'; run; expect "another activity caught" 1 $?
fresh; sed -i '' '/lib-adb-guard.sh/d' "$f"; run; expect "not sourcing the lib caught" 1 $?
fresh; add 'guard() { :; }'; run; expect "a local guard() caught" 1 $?
fresh; printf '%s\n' 'adb shell am start -n com.example/.Main' >>"$root/scripts/lib-adb-guard.sh"; run
expect "another activity in the lib itself caught" 1 $?
fresh; printf '%s\n' 'printf "%s\n" "sh input text x" >>"$f"' >"$root/scripts/test-fixture.sh"; run
expect "test-*.sh fixture files are not scanned" 0 $?
fresh; rm "$f"; printf '%s\n' 'echo "default_input_method"; dumpsys input' >"$root/scripts/other.sh"; run
rc=$?; grep -q ' 0 input-sending' "$scratch/out"; expect "a script that sends no input is not scanned" 0 $rc $?
}

group_hid() {
# rule 6: HID-sending buttons go through hid_tap (Mac-side focus guard)
fresh6; run; rc=$?; grep -q ' 1 HID-button script' "$scratch/out"; expect "rule 6: a driver tapping through hid_tap passes" 0 $rc $?
fresh6; printf '%s\n' 'guard "$pkg"; adb shell input tap 1 2' >>"$hid"; run; expect "rule 6: a direct (even guarded) tap in an HID-button driver caught" 1 $?
fresh6; sed -i '' '/lib-mac-focus.sh/d' "$hid"; run; expect "rule 6: an HID-button driver not sourcing lib-mac-focus caught" 1 $?
fresh6; sed -i '' "s/label='Type \"hello\"'/label='⌘↵'/" "$hid"; printf '%s\n' 'adb shell input tap 1 2' >>"$hid"; run
expect "rule 6: the ⌘↵ label counts too" 1 $?
fresh6; sed -i '' '/^  mac_guard$/d' "$root/scripts/lib-mac-focus.sh"; run; expect "rule 6: lib-mac-focus tap without mac_guard caught" 1 $?
fresh6; printf '%s\n' "need_line '⌘⇧O.*focus' 'a doc check'" >"$root/probes/x/doccheck.sh"; run; rc=$?
grep -q ' 1 HID-button script' "$scratch/out"; expect "rule 6: a doc checker that only mentions a label (sends nothing) is not a driver" 0 $rc $?
fresh6; printf '%s\n' '# Type "hello" in a comment only' >"$hid"; run; rc=$?; grep -q ' 0 HID-button script' "$scratch/out"
expect "rule 6: a label only in a comment doesn't count" 0 $rc $?
# rule 6 (WP4): dry_tap is the other allowed way to tap an HID-sending control
freshd; run; rc=$?; grep -q ' 1 HID-button script' "$scratch/out"; expect "rule 6: a Launch Claudesk driver tapping only through dry_tap passes (no lib-mac-focus needed)" 0 $rc $?
freshd; printf '%s\n' 'guard "$pkg"; adb shell input tap 3 4  # Type here' >>"$drv"; run; expect "rule 6: a direct tap on Type here (Gboard types on the Mac) caught" 1 $?
fresh; printf '%s\n' '. "$(dirname "$0")/../../scripts/lib-adb-guard.sh"' 'x="⇧ armed"' 'guard "$pkg"; adb shell input tap 3 4' >"$root/probes/x/shift.sh"; run
expect "rule 6: a driver naming only another modifier (⇧ armed) and tapping directly caught" 1 $?
freshd; printf '%s\n' 'adb shell am force-stop "$pkg"' >>"$drv"; run; expect "rules 1-4 apply to a dry_tap-only script (force-stop caught)" 1 $?
freshd; sed -i '' '/lib-adb-guard.sh/d' "$drv"; run; expect "a dry_tap caller that doesn't source the lib caught" 1 $?
freshd; awk 'BEGIN{d=0} /^dry_tap\(\)/{d=1} d && /^  guard "\$1"$/{next} {print}' "$root/scripts/lib-adb-guard.sh" >"$scratch/lib" && cp "$scratch/lib" "$root/scripts/lib-adb-guard.sh"
run; expect "lib: dry_tap's tap without a guard line before it caught" 1 $?
}

group_hid_keys() {
# rule 6 (M4 WP3): every Companion key sends HID input ("Workspace N", "Type 1", "Arrow up", "Esc key", "Shortcut ⌘Tab")
for lbl in 'Workspace 3' 'Type A' 'Arrow up' 'Esc key' 'Shortcut ⌘Tab'; do
  fresh; printf '%s\n' '. "$(dirname "$0")/../../scripts/lib-adb-guard.sh"' "x=\"$lbl\"" 'guard "$pkg"; adb shell input tap 3 4' >"$root/probes/x/comp.sh"; run
  expect "rule 6: a direct tap in a driver naming the Companion key '$lbl' caught" 1 $?
done
fresh; printf '%s\n' '. "$(dirname "$0")/../../scripts/lib-adb-guard.sh"' 'relaunch "$pkg" --ez hidDryRun true' 'dry_tap "$pkg" 1 2  # Workspace 3' >"$root/probes/x/comp.sh"; run; rc=$?
grep -q ' 1 HID-button script' "$scratch/out"; expect "rule 6: a Companion driver tapping only through dry_tap passes" 0 $rc $?
# rule 6 (WP5): the pointer pad's labels send HID input too; dry_drag is an allowed way to drive them
fresh; printf '%s\n' '. "$(dirname "$0")/../../scripts/lib-adb-guard.sh"' 'relaunch "$pkg" --ez hidDryRun true' 'dry_drag "$pkg" 1 2 3 4 1000  # Trackpad' >"$root/probes/x/nub.sh"; run; rc=$?
grep -q ' 1 HID-button script' "$scratch/out"; expect "rule 6: a Trackpad driver dragging only through dry_drag passes" 0 $rc $?
fresh; printf '%s\n' '. "$(dirname "$0")/../../scripts/lib-adb-guard.sh"' 'x="Left click"' 'guard "$pkg"; adb shell input tap 3 4' >"$root/probes/x/click.sh"; run
expect "rule 6: a direct tap on Left click caught" 1 $?
fresh; printf '%s\n' '. "$(dirname "$0")/../../scripts/lib-adb-guard.sh"' 'x="Unlock"' 'guard "$pkg"; adb shell input tap 3 4' >"$root/probes/x/unlock.sh"; run
expect "rule 6 (M3 WP4): a direct tap on the Unlock key caught" 1 $?
fresh; printf '%s\n' '. "$(dirname "$0")/../../scripts/lib-adb-guard.sh"' 'x="⏎ Log in"' 'guard "$pkg"; adb shell input tap 3 4' >"$root/probes/x/login.sh"; run
expect "rule 6 (M3 WP4): a direct tap on '⏎ Log in' caught" 1 $?
fresh; printf '%s\n' 'dry_drag "$pkg" 1 2 3 4 500  # Trackpad' >"$root/probes/x/scroll.sh"; run
expect "a dry_drag caller that doesn't source the lib caught" 1 $?
fresh; awk 'BEGIN{d=0} /^dry_drag\(\)/{d=1} d && /^  guard "\$1"$/{next} {print}' "$root/scripts/lib-adb-guard.sh" >"$scratch/lib" && cp "$scratch/lib" "$root/scripts/lib-adb-guard.sh"
run; expect "lib: dry_drag's touch-down without a guard line before it caught" 1 $?
"$check" a b >/dev/null 2>&1; expect "usage: two arguments exit 2" 2 $?
"$check" "$scratch/nowhere" >/dev/null 2>&1; expect "usage: a root without scripts/ exits 2" 2 $?
}

group_guard() {
# ---------- the guard library, against a stub adb ----------
win $P false; lib "guard $P"; rc=$?; grep -q reached "$scratch/out"
expect "guard: our window focused, unlocked -> continues" 0 $rc $?
win com.example.chat false; lib "guard $P"; rc=$?; grep -q reached "$scratch/out"; r=$?
expect "guard: another app focused -> exit 3, script stops" 3 $rc $((r == 0))
grep -q 'com.example.chat' "$scratch/out"; expect "guard: the abort names the focused window" 0 $?
win $P true; lib "guard $P"; expect "guard: keyguard showing -> exit 3" 3 $?
win "${P}x" false; lib "guard $P"; expect "guard: a package that only starts with ours is not ours" 3 $?
win com.example.chat false; lib "guard $P"; grep -q 'input' "$STUB_LOG"; r=$?
expect "guard sends no input itself" 0 $((r == 0))
lib "guard"; expect "guard: no package is a usage error (exit 2)" 2 $?
win $P false; lib "relaunch $P --es probeClip x"; rc=$?
grep -q -- "shell am start -W -f 0x10008000 -n $P/com.claudesk.companion.MainActivity --es probeClip x" "$STUB_LOG"
expect "relaunch: clear-task start with the extra args, then focus -> 0" 0 $rc $?
grep -q 'force-stop' "$STUB_LOG"; r=$?; expect "relaunch never force-stops" 0 $((r == 0))
# dry_tap: taps only while OUR window shows the dry-run banner
win $P false; dump "$banner" $P; lib "dry_tap $P 7 8"; rc=$?; grep -q 'shell input tap 7 8' "$STUB_LOG"
expect "dry_tap: banner shown + focus -> the tap is sent" 0 $rc $?
win $P false; dump "Type here" $P; lib "dry_tap $P 7 8"; rc=$?; grep -q 'input' "$STUB_LOG"; r=$?
expect "dry_tap: no banner -> exit 3, no tap" 3 $rc $((r == 0))
grep -q "dry-run banner" "$scratch/out"; expect "dry_tap: the abort says why" 0 $?
win $P false; dump "$banner" com.example.other; lib "dry_tap $P 7 8"; rc=$?; grep -q 'input' "$STUB_LOG"; r=$?
expect "dry_tap: the banner in another app doesn't count" 3 $rc $((r == 0))
win com.example.chat false; dump "$banner" $P; lib "dry_tap $P 7 8"; rc=$?; grep -q 'input tap' "$STUB_LOG"; r=$?
expect "dry_tap: banner but another window focused -> exit 3, no tap" 3 $rc $((r == 0))
lib "dry_tap $P 7"; expect "dry_tap: missing coordinates is a usage error (exit 2)" 2 $?
win com.example.chat false; lib "relaunch $P || exit 9"; expect "relaunch: focus never arrives -> non-zero" 9 $?
# M4 WP3: a probe activity of the same package holding focus isn't MainActivity; the start is re-sent once.
printf '  mCurrentFocus=Window{abc u0 %s/com.claudesk.companion.debugprobe.HidProbeActivity}\n  isKeyguardShowing=false\n' $P >"$STUB_WINDOW"; : >"$STUB_LOG"
lib "relaunch $P || exit 9"; rc=$?; n=$(grep -c 'am start' "$STUB_LOG")
expect "relaunch: our probe activity in front isn't MainActivity -> three starts, then non-zero" 9 $rc $(( n == 3 ? 0 : 1 ))
printf '  mCurrentFocus=Window{abc u0 %s/com.claudesk.companion.MainActivity}\n  isKeyguardShowing=false\n' $P >"$scratch/window2.txt"
printf '  mCurrentFocus=Window{abc u0 %s/com.claudesk.companion.debugprobe.HidProbeActivity}\n  isKeyguardShowing=false\n' $P >"$STUB_WINDOW"; : >"$STUB_LOG"
STUB_WINDOW2="$scratch/window2.txt" lib "relaunch $P"; expect "relaunch: a swallowed first intent -> the second start brings MainActivity -> 0" 0 $?
# dry_drag (WP5): a guarded touch stream, only with the banner
win $P false; dump "$banner" $P; lib "dry_drag $P 10 20 50 20 80 4"; rc=$?
grep -q 'shell input motionevent DOWN 10 20' "$STUB_LOG" && grep -q 'shell input motionevent MOVE 30 20' "$STUB_LOG" && grep -q 'shell input motionevent UP 50 20' "$STUB_LOG"
expect "dry_drag: banner shown -> DOWN, interpolated MOVEs, UP at the end" 0 $rc $?
n=$(grep -c 'motionevent MOVE' "$STUB_LOG"); [[ $n -eq 4 ]]; expect "dry_drag: [steps] MOVEs (4)" 0 $?
grep -q 'input swipe' "$STUB_LOG"; r=$?; expect "dry_drag never swipes" 0 $((r == 0))
win $P false; dump "Type here" $P; lib "dry_drag $P 10 20 50 20 80"; rc=$?; grep -q 'input' "$STUB_LOG"; r=$?
expect "dry_drag: no banner -> exit 3, nothing sent" 3 $rc $((r == 0))
lib "dry_drag $P 1 2 3"; expect "dry_drag: missing arguments is a usage error (exit 2)" 2 $?
}

group_popups() {
# M4 WP3 (operator 2026-12-16): a heads-up pop-up drew over the app without taking focus, and a guarded
# tap opened it. guard pauses pop-ups for the script and restores the operator's value at exit; the dry_*
# taps refuse a point another app's node covers.
win $P false; lib "guard $P"; grep -n "settings put global $H" "$STUB_LOG" >"$scratch/hun"
[[ "$(sed -n 1p "$scratch/hun")" == *"$H 0" && "$(sed -n 2p "$scratch/hun")" == *"$H 1" ]]
expect "guard: pop-ups off (0), then the operator's value (1) restored at exit" 0 $?
win $P false; lib "trap 'echo mytrap' EXIT; guard $P"; grep -q mytrap "$scratch/out"; r1=$?; grep -q "$H 1" "$STUB_LOG"; r2=$?
expect "guard: the script's own EXIT trap still runs, and the restore too" 0 $((r1 + r2))
win $P false; lib "guard $P; trap 'echo late' EXIT; guard $P"; grep -q late "$scratch/out"; r1=$?; grep -q "$H 1" "$STUB_LOG"; r2=$?
expect "guard: a trap set after the first guard is re-chained (restore + the late trap)" 0 $((r1 + r2))
win $P false; lib "guard $P; trap 'echo late' EXIT"; grep -q late "$scratch/out"; r1=$?; grep -q "$H 1" "$STUB_LOG"; r2=$?
expect "guard: a trap set after the LAST guard keeps the restore (pop-ups were left off this way)" 0 $((r1 + r2))
win $P false; lib "trap 'guard $P' EXIT; guard $P"; [[ "$(grep "settings put global" "$STUB_LOG" | tail -1)" == *"$H 1" ]]
expect "guard: a cleanup that calls guard still ends with the pop-ups restored" 0 $?
win $P false; lib "guard $P; x=\"\$(trap 'true' EXIT; guard $P)\"; echo sub >>\"\$STUB_LOG\""; n=$(sed '/^sub$/q' "$STUB_LOG" | grep -c "$H 1"); [[ $n -eq 0 ]]
expect "guard: a subshell doesn't restore the pop-ups early" 0 $?
win $P false; lib "log_since ''"; rc=$?; ! grep -q reached "$scratch/out" && ! grep -q logcat "$STUB_LOG"
expect "log_since: no usable mark stops the script (an absence check can't pass on nothing)" 143 $rc $?
win $P false; lib "log_since '12-24 10:00:00.123'"; grep -q -- "logcat -d -s Companion:\* -T 12-24 10:00:00.123" "$STUB_LOG"
expect "log_since: reads the phone's buffer from the mark" 0 $?
win $P false; lib "guard $P; guard $P"; n=$(grep -c "settings put global $H 0" "$STUB_LOG"); [[ $n -eq 1 ]]
expect "guard: pop-ups paused once per script" 0 $?
win $P false; STUB_HUN=0 lib "guard $P"; grep -q "settings put" "$STUB_LOG"; r=$?
expect "guard: pop-ups already off -> no setting written" 0 $((r == 0))
win $P false; STUB_HUN=null lib "guard $P"; grep -q "settings delete global $H" "$STUB_LOG"
expect "guard: an unset value is restored by deleting it" 0 $?
win $P false; cover com.example.chat; lib "dry_tap $P 7 8"; rc=$?; grep -q 'input tap' "$STUB_LOG"; r=$?
expect "dry_tap: another app's node over the point -> exit 3, no tap" 3 $rc $((r == 0))
grep -q 'com.example.chat' "$scratch/out"; expect "dry_tap: the abort names the covering app" 0 $?
win $P false; cover com.android.systemui; lib "dry_tap $P 7 8"; rc=$?; grep -q 'input tap' "$STUB_LOG"; r=$?
expect "dry_tap: a system-UI pop-up over the point -> exit 3, no tap" 3 $rc $((r == 0))
win $P false; cover com.google.android.inputmethod.latin; lib "dry_tap $P 7 8"; rc=$?; grep -q 'input tap 7 8' "$STUB_LOG"
expect "dry_tap: Gboard over the point is allowed (drivers tap its keys)" 0 $rc $?
win $P false; cover com.example.chat; lib "dry_tap $P 150 8"; rc=$?; grep -q 'input tap 150 8' "$STUB_LOG"
expect "dry_tap: another app's node elsewhere doesn't block" 0 $rc $?
win $P false; cover com.example.chat; lib "dry_drag $P 7 8 50 8 80"; rc=$?; grep -q 'input' "$STUB_LOG"; r=$?
expect "dry_drag: a covered start point -> exit 3, nothing sent" 3 $rc $((r == 0))
win $P false; cover com.example.chat; lib "dry_hold $P 7 8 100"; rc=$?; grep -q 'input' "$STUB_LOG"; r=$?
expect "dry_hold: a covered point -> exit 3, nothing sent" 3 $rc $((r == 0))

# M5 WP7: dry_tap2, two guarded taps behind one banner check
win $P false; dump "$banner" $P; lib "dry_tap2 $P 7 8"; rc=$?; n=$(grep -c 'input tap 7 8' "$STUB_LOG"); [[ $n -eq 2 ]]
expect "dry_tap2: with the banner -> two taps" 0 $rc $?
win $P false; dump "Type here" $P; lib "dry_tap2 $P 7 8"; rc=$?; grep -q 'input tap' "$STUB_LOG"; r=$?
expect "dry_tap2: no banner -> exit 3, no tap" 3 $rc $((r == 0))
}

group_mac() {
# ---------- the Mac-side focus library, against stub osascript + adb ----------
cat >"$bin/osascript" <<'S'
#!/usr/bin/env bash
case "$*" in
  *frontmost*) echo "$STUB_FRONT" ;;
  *"name of front document"*) echo "$STUB_DOC" ;;
esac
S
chmod +x "$bin/osascript"
mac() { PATH="$bin:$PATH" MAC_GREENLIGHT=1 bash -c ". '$repo/scripts/lib-mac-focus.sh'; MAC_SCRATCH_NAME=hid-scratch.txt; $1; echo reached" >"$scratch/out" 2>&1; }
win $P false
STUB_FRONT=TextEdit STUB_DOC=hid-scratch.txt mac "mac_guard"; rc=$?; grep -q reached "$scratch/out"
expect "mac_guard: the scratch document in front -> continues" 0 $rc $?
export STUB_FRONT=claudesk STUB_DOC=x
mac "mac_guard"; rc=$?; grep -q 'claudesk' "$scratch/out"; expect "mac_guard: another app in front -> exit 3, names it" 3 $rc $?
STUB_FRONT=TextEdit STUB_DOC=notes.txt mac "mac_guard"; expect "mac_guard: another TextEdit document in front -> exit 3" 3 $?
STUB_FRONT=TextEdit STUB_DOC=hid-scratch.txt PATH="$bin:$PATH" bash -c ". '$repo/scripts/lib-mac-focus.sh'; mac_guard; echo reached" >"$scratch/out" 2>&1
expect "mac_guard: no scratch document set up -> exit 3" 3 $?
: >"$STUB_LOG"; mac "hid_tap $P 1 2"; rc=$?; grep -q 'input' "$STUB_LOG"; r=$?
expect "hid_tap: Mac guard fails -> exit 3, the phone gets no tap" 3 $rc $((r == 0))
win $P false; STUB_FRONT=TextEdit STUB_DOC=hid-scratch.txt mac "hid_tap $P 1 2"; rc=$?; grep -q 'shell input tap 1 2' "$STUB_LOG"
expect "hid_tap: both guards pass -> the tap is sent" 0 $rc $?
nogo() { PATH="$bin:$PATH" MAC_GREENLIGHT= bash -c ". '$repo/scripts/lib-mac-focus.sh'; MAC_SCRATCH_NAME=hid-scratch.txt; $1; echo reached" >"$scratch/out" 2>&1; }
: >"$STUB_LOG"; win $P false; STUB_FRONT=TextEdit STUB_DOC=hid-scratch.txt nogo "hid_tap $P 1 2"; rc=$?; grep -q 'input' "$STUB_LOG"; r=$?
expect "hid_tap: no MAC_GREENLIGHT -> exit 4, no tap" 4 $rc $((r == 0))
# hid_move (WP5): the Mac guard, the phone guard, then a one-finger stream; refused without a greenlight
: >"$STUB_LOG"; win $P false; STUB_FRONT=TextEdit STUB_DOC=hid-scratch.txt mac "hid_move $P 10 20 50 20 80 4"; rc=$?
grep -q 'shell input motionevent DOWN 10 20' "$STUB_LOG" && grep -q 'shell input motionevent UP 50 20' "$STUB_LOG"
expect "hid_move: both guards pass -> DOWN, MOVEs, UP" 0 $rc $?
: >"$STUB_LOG"; mac "hid_move $P 10 20 50 20 80 4"; rc=$?; grep -q 'input' "$STUB_LOG"; r=$?
expect "hid_move: Mac guard fails -> exit 3, nothing sent" 3 $rc $((r == 0))
: >"$STUB_LOG"; STUB_FRONT=TextEdit STUB_DOC=hid-scratch.txt nogo "hid_move $P 10 20 50 20 80 4"; rc=$?; grep -q 'input' "$STUB_LOG"; r=$?
expect "hid_move: no MAC_GREENLIGHT -> exit 4, nothing sent" 4 $rc $((r == 0))
fresh6; sed -i '' '/^hid_move()/,/^}/{/^  mac_guard$/d;}' "$root/scripts/lib-mac-focus.sh"; run; expect "rule 6: lib-mac-focus hid_move touch-down without mac_guard caught" 1 $?
fresh; printf '%s\n' 'hid_move "$pkg" 1 2 3 4 500  # Trackpad' >"$root/probes/x/mv.sh"; run
expect "a hid_move caller that doesn't source lib-mac-focus caught" 1 $?
cat >"$bin/open" <<'S'
#!/usr/bin/env bash
echo "open $*" >>"$STUB_LOG"
S
chmod +x "$bin/open"; : >"$STUB_LOG"
nogo "mac_focus_scratch '$scratch/hid-scratch.txt'"; rc=$?; grep -q '^open' "$STUB_LOG"; r=$?
expect "mac_focus_scratch: no MAC_GREENLIGHT -> exit 4, nothing opened on the Mac" 4 $rc $((r == 0))
grep -q 'greenlight' "$scratch/out"; expect "the refusal says to ask for a greenlight" 0 $?
}

GROUPS_ALL=(pins hid hid_keys guard popups mac)
if [[ $# -eq 0 ]]; then
  for g in "${GROUPS_ALL[@]}"; do "$here/$(basename "$0")" "$g" >"$scratch/$g.log" 2>&1 & done
  wait
  for g in "${GROUPS_ALL[@]}"; do
    tally="$(sed -n 's/^group-tally: //p' "$scratch/$g.log")"
    if [[ "$tally" =~ ^([0-9]+)\ ([0-9]+)$ && "${BASH_REMATCH[1]}" -gt 0 ]]; then
      pass=$((pass + BASH_REMATCH[1])); failn=$((failn + BASH_REMATCH[2]))
    else
      echo "FAIL - group $g left no tally"; failn=$((failn + 1))
    fi
    grep -v '^group-tally: ' "$scratch/$g.log"
  done
  echo "test-check-adb-input-safety: $pass passed, $failn failed"
  [[ $failn -eq 0 ]]; exit
fi
[[ " ${GROUPS_ALL[*]} " == *" $1 "* ]] || { echo "usage: $0 [pins|hid|hid_keys|guard|popups|mac]" >&2; exit 2; }
"group_$1"
echo "group-tally: $pass $failn"
[[ $failn -eq 0 ]]
