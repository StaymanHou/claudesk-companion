#!/usr/bin/env bash
# M4 WP3 device driver: Companion mode's keys, checked on the Pixel. PHONE ONLY: nothing reaches the Mac.
#
#   probes/m4wp3/drive-companion.sh dry <package> <out-dir>
#       Relaunches the debug app in its dry run with its HID service stopped (`--ez hidDryRun true
#       --ez hidDisconnect true`: the keys are enabled by the dry run, and the release app keeps the link),
#       selects Companion mode, and checks from UI dumps and `adb logcat -d`:
#         - all 29 keys (keys.tsv) are on screen, clickable, enabled, at least 48 dp tall;
#         - each key, tapped with `dry_tap` (banner-gated), logs `companion key=<name>` and exactly one
#           dry-run line of its kind (an agent key or shortcut: one chord; a token, ⏎, an arrow, Esc: one key);
#         - a tap on Dictate sends nothing and logs `companion key=dictate unavailable` (its 2.5 s hint).
#   probes/m4wp3/drive-companion.sh mode <package> <out-dir>
#       Mode memory: select Keyboard & mouse, relaunch → it opens there; select Companion, relaunch → it
#       opens in Companion. Ends in Companion.
#   probes/m4wp3/drive-companion.sh disabled <package> <out-dir>
#       With the dry run off and the HID service stopped (no link), Companion's 29 keys are all disabled.
#       Taps nothing.
#   probes/m4wp3/drive-companion.sh all <package> <out-dir>
#       dry, then mode, then disabled.
# Every run ends by relaunching the app with the dry run off (its HID service stays stopped until Connect).
#
# Needs one adb device (ANDROID_SERIAL honoured), unlocked, the debug build installed. bash 3.2 compatible.
# Exit codes: 0 all checks passed, 1 a check failed, 2 usage / environment, 3 aborted by a guard (nothing sent).
set -uo pipefail

[[ $# -eq 3 ]] || { sed -n '2,23p' "$0" >&2; exit 2; }
mode="$1" pkg="$2" out="$3"
here="$(cd "$(dirname "$0")" && pwd)"
root="$(cd "$here/../.." && pwd)"
# shellcheck source=../../scripts/lib-adb-guard.sh
. "$root/scripts/lib-adb-guard.sh"  # guard, relaunch, dry_tap
mkdir -p "$out" || exit 2
fails=0
ok() { echo "ok   - $1"; }
no() { echo "FAIL - $1"; fails=$((fails + 1)); }
BANNER="Dry run — nothing reaches the Mac"
KEYS="$here/keys.tsv"

ui() { # fresh dump of every window → $out/ui.xml (a failed dump leaves the old file, so delete it first)
  local w
  w="$(adb shell dumpsys window </dev/null 2>/dev/null)"  # a variable, not a pipe into grep -q (pipefail + SIGPIPE)
  grep -q 'isKeyguardShowing=true' <<<"$w" && { echo "the phone is locked" >&2; exit 2; }
  rm -f "$out/ui.xml"
  adb shell rm -f /sdcard/drive-companion.xml </dev/null >/dev/null 2>&1
  adb shell uiautomator dump --windows /sdcard/drive-companion.xml </dev/null >/dev/null 2>&1
  adb pull /sdcard/drive-companion.xml "$out/ui.xml" </dev/null >/dev/null 2>&1
  [[ -s "$out/ui.xml" ]] || : >"$out/ui.xml"
}
at() { python3 -I "$root/probes/m2wp4/ui_nodes.py" "$out/ui.xml" "$pkg" exact "$1" 2>/dev/null; }  # <label> → "x y"
has() { at "$1" >/dev/null; }
wait_label() { # <label> <tries of 0.5 s>
  local _
  for _ in $(seq 1 "$2"); do ui; has "$1" && return 0; sleep 0.5; done
  return 1
}

# Log marks by the phone's clock (CLAUDE.md): a line-count mark skips lines once the ring buffer wraps.
mark() { adb shell "date +'%m-%d %H:%M:%S.%N'" </dev/null | cut -c1-18; }
since() { adb logcat -d -s 'Companion:*' -T "$1" </dev/null 2>/dev/null; }  # <mark>

px48() {
  local dpi
  dpi="$(adb shell wm density </dev/null | awk -F': ' '/density/ { d = $2 } END { print d + 0 }')"
  echo $(( 48 * dpi / 160 ))
}

start_dry() { # relaunch in the dry run, HID service stopped; wait for the banner
  relaunch "$pkg" --ez hidDryRun true --ez hidDisconnect true || { echo "cannot start $pkg" >&2; exit 2; }
  wait_label "$BANNER" 16 || { no "no dry-run banner within 8 s of the relaunch"; return 1; }
}

to_companion() { # select Companion mode (a mode tab sends nothing, but dry_tap is the only tap this driver uses)
  ui; has "Workspace 1" && return 0
  local xy
  xy="$(at "Companion")" || { no "no Companion tab in the mode switcher"; return 1; }
  dry_tap "$pkg" $xy
  wait_label "Workspace 1" 8 || { no "Companion mode didn't show its keys after tapping the tab"; return 1; }
}

# ---------------------------------------------------------------- dry: every key's dry-run send
dry() {
  start_dry || return
  to_companion || return
  local px centres usage x y kind desc m rc line _
  px="$(px48)"
  ui
  if centres="$(python3 -I "$here/companion_nodes.py" "$out/ui.xml" "$pkg" "$KEYS" enabled "$px" 2>"$out/nodes.err")"; then
    ok "29 Companion keys: clickable, enabled in the dry run, >= 48 dp ($px px)"
  else
    no "keys: $(tr '\n' ';' <"$out/nodes.err")"
  fi
  while IFS=$'\t' read -r usage desc kind; do
    line="$(grep -E "^$usage " <<<"$centres")" || { no "$usage: not on screen, not tapped"; continue; }
    read -r _ x y <<<"$line"
    m="$(mark)"
    dry_tap "$pkg" "$x" "$y"
    rc=3
    for _ in 1 2 3 4 5 6 7 8; do
      since "$m" >"$out/press-$usage.log"
      python3 -I "$here/logcheck.py" "$out/press-$usage.log" press "$usage" "$kind" 2>"$out/press.err"; rc=$?
      [[ $rc -ne 3 ]] && break
      sleep 0.5
    done
    case $rc in
      0) ok "$desc → companion key=$usage + one $kind" ;;
      3) no "$desc: no 'companion key=$usage' line within 4 s" ;;
      *) no "$desc: $(cat "$out/press.err")" ;;
    esac
  done <"$KEYS"

  ui
  local xy
  xy="$(at "Dictate")" || { no "no Dictate key"; return; }
  m="$(mark)"; dry_tap "$pkg" $xy; sleep 1.5
  since "$m" >"$out/dictate.log"
  python3 -I "$here/logcheck.py" "$out/dictate.log" quiet && ok "Dictate tap sends nothing" || no "Dictate tap sent something"
  # The on-screen hint lasts 2.5 s, less than a UI dump takes, so the check reads the app's log line instead.
  grep -qF "companion key=dictate unavailable" "$out/dictate.log" && ok "Dictate tap → 'companion key=dictate unavailable' (the WP5 hint)" || no "Dictate tap: no 'dictate unavailable' line"
}

# ---------------------------------------------------------------- mode: the mode is remembered
modecheck() {
  start_dry || return
  local xy
  ui; xy="$(at "Keyboard & mouse")" || { no "no Keyboard & mouse tab"; return; }
  dry_tap "$pkg" $xy
  wait_label "Type here" 8 || { no "Keyboard & mouse didn't show after tapping its tab"; return; }
  start_dry || return
  wait_label "Type here" 8 && ok "Keyboard & mouse selected → a relaunch opens Keyboard & mouse" || no "relaunch didn't reopen Keyboard & mouse"
  to_companion || return
  start_dry || return
  wait_label "Workspace 1" 8 && ok "Companion selected → a relaunch opens Companion" || no "relaunch didn't reopen Companion"
}

# ---------------------------------------------------------------- disabled: no link, no keys
disabled() {
  relaunch "$pkg" --ez hidDryRun false --ez hidDisconnect true || { echo "cannot start $pkg" >&2; exit 2; }
  # A cold process can connect for ~0.5–0.8 s before hidDisconnect lands (backlog
  # SURFACE-2026-12-12-DEBUG-HID-CONNECTS-BEFORE-HIDDISCONNECT): let it settle first.
  sleep 3
  wait_label "Workspace 1" 8 || { no "the app didn't open in Companion mode (run 'mode' or 'dry' first)"; return; }
  ui
  if python3 -I "$here/companion_nodes.py" "$out/ui.xml" "$pkg" "$KEYS" disabled 1 >/dev/null 2>"$out/nodes.err"; then
    ok "no link: all 29 Companion keys disabled"
  else
    no "no link: $(tr '\n' ';' <"$out/nodes.err")"
  fi
}

trap 'relaunch "$pkg" --ez hidDryRun false >/dev/null 2>&1' EXIT
case "$mode" in
  dry) dry ;;
  mode) modecheck ;;
  disabled) disabled ;;
  all) dry; modecheck; disabled ;;
  *) sed -n '2,23p' "$0" >&2; exit 2 ;;
esac
echo "drive-companion $mode: $fails failure(s)"
[[ $fails -eq 0 ]]
