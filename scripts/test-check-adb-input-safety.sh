#!/usr/bin/env bash
# Self-test for scripts/check-adb-input-safety.sh (fixture scripts in a scratch root) and for
# scripts/lib-adb-guard.sh (guard / relaunch against a stub `adb` on PATH). No device. Exit 0 = all pass.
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
"$check" a b >/dev/null 2>&1; expect "usage: two arguments exit 2" 2 $?
"$check" "$scratch/nowhere" >/dev/null 2>&1; expect "usage: a root without scripts/ exits 2" 2 $?

# ---------- the guard library, against a stub adb ----------
bin="$scratch/bin"; mkdir -p "$bin"
cat >"$bin/adb" <<'S'
#!/usr/bin/env bash
echo "$*" >>"$STUB_LOG"
case "$*" in
  "shell dumpsys window") cat "$STUB_WINDOW" ;;
esac
exit 0
S
chmod +x "$bin/adb"
export STUB_LOG="$scratch/adb.log" STUB_WINDOW="$scratch/window.txt"
win() { # <focused package> <keyguard true|false>
  printf '  mCurrentFocus=Window{abc u0 %s/com.claudesk.companion.MainActivity}\n  isKeyguardShowing=%s\n' "$1" "$2" >"$STUB_WINDOW"
  : >"$STUB_LOG"
}
lib() { PATH="$bin:$PATH" bash -c ". '$repo/scripts/lib-adb-guard.sh'; $1; echo reached" >"$scratch/out" 2>&1; }
P=com.claudesk.companion.debug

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
win com.example.chat false; lib "relaunch $P || exit 9"; expect "relaunch: focus never arrives -> non-zero" 9 $?

echo "test-check-adb-input-safety: $pass passed, $failn failed"
[[ $failn -eq 0 ]]
