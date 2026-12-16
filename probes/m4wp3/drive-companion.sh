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
#   probes/m4wp3/drive-companion.sh swipe <package> <out-dir>
#       (Phase 2) The Dictate/Send key, with `dry_drag` (banner-gated): a swipe up of 150 dp logs
#       `companion key=send` and two chords (⌘↵, then ⌘⇧K for the Docs tab: P2.5); 75 dp at the default 100 dp threshold logs `sendShort` and
#       sends nothing; a tap logs `dictate unavailable` and sends nothing; after `--ei sendSwipeDp 60`, the
#       same 75 dp sends. Ends with the default threshold.
#   probes/m4wp3/drive-companion.sh scroll <package> <out-dir>
#       (Phase 2) The scroll strip: a drag down it logs `companion key=scroll`, then the homing batch
#       (185 items: 64 + 60 pointer moves, 61 waits) and one pointer gesture of wheel reports only. Then the
#       margin decision's evidence: the same drag starting inside Android's back-gesture edge (strip flush with
#       the padding, `--ei stripInsetDp 0`) and outside it (default inset): each must scroll, and the app must
#       stay in front (no back navigation). Ends with the default inset. While the strip is off (until M5:
#       CompanionTuning.SCROLL_STRIP) it reports "skipped" and passes.
#   probes/m4wp3/drive-companion.sh usage <package> <out-dir>
#       (Phase 3) The usage record: opens ⋯ (the Usage sheet, which repeats the dry-run banner) and reads every
#       row ("Usage <name> <count>"), taps Workspace 2 twice and Type A once (`dry_tap`), reopens the sheet and
#       checks agent2 +2, tokA +1, every other count unchanged. Then Copy logs `companion usage copied
#       lines=<rows>` (a count, never the content), and the counts are on disk: the debug app's DataStore file
#       (`run-as`, read-only), decoded, holds the same non-zero counts as the sheet. No force-stop (the guard
#       rules), so the file stands in for a process restart.
#   probes/m4wp3/drive-companion.sh all <package> <out-dir>
#       dry, swipe, scroll, usage, then mode, then disabled.
# Every run ends by relaunching the app with the dry run off (its HID service stays stopped until Connect).
#
# Needs one adb device (ANDROID_SERIAL honoured), unlocked, the debug build installed. bash 3.2 compatible.
# Exit codes: 0 all checks passed, 1 a check failed, 2 usage / environment, 3 aborted by a guard (nothing sent).
set -uo pipefail

[[ $# -eq 3 ]] || { sed -n '2,42p' "$0" >&2; exit 2; }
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

# ---------------------------------------------------------------- swipe: the Dictate/Send key
px() { echo $(( $1 * $(adb shell wm density </dev/null | awk -F': ' '/density/ { d = $2 } END { print d + 0 }') / 160 )); }
control() { ui; python3 -I "$here/node_box.py" "$out/ui.xml" "$pkg" "$1"; }  # <desc> → "x1 y1 x2 y2"
settle_log() { sleep 1.5; since "$1" >"$out/$2.log"; }  # <mark> <name>

swipe_up() { # <dp> → a 400 ms drag up from the key's centre
  local b x1 y1 x2 y2 cx cy
  b="$(control Dictate)" || { no "no Dictate/Send key"; return 1; }
  read -r x1 y1 x2 y2 <<<"$b"
  cx=$(( (x1 + x2) / 2 )) cy=$(( (y1 + y2) / 2 ))
  dry_drag "$pkg" "$cx" "$cy" "$cx" $(( cy - $(px "$1") )) 400 10
}

swipe() {
  start_dry || return
  to_companion || return
  local m b x1 y1 x2 y2
  m="$(mark)"; swipe_up 150 || return; settle_log "$m" swipe-150
  if python3 -I "$here/logcheck.py" "$out/swipe-150.log" press send chord2 2>"$out/press.err"; then ok "swipe up 150 dp → companion key=send + two chords (⌘↵, then ⌘⇧K Docs)"; else no "swipe up 150 dp: $(cat "$out/press.err")"; fi
  m="$(mark)"; swipe_up 75 || return; settle_log "$m" swipe-75
  if grep -qF "companion key=sendShort" "$out/swipe-75.log" && python3 -I "$here/logcheck.py" "$out/swipe-75.log" quiet; then ok "swipe up 75 dp (threshold 100) → sendShort, nothing sent"; else no "swipe up 75 dp: not a clean sendShort (see $out/swipe-75.log)"; fi
  b="$(control Dictate)" || { no "no Dictate/Send key"; return; }
  read -r x1 y1 x2 y2 <<<"$b"
  m="$(mark)"; dry_tap "$pkg" $(( (x1 + x2) / 2 )) $(( (y1 + y2) / 2 )); settle_log "$m" swipe-tap
  if grep -qF "companion key=dictate unavailable" "$out/swipe-tap.log" && python3 -I "$here/logcheck.py" "$out/swipe-tap.log" quiet; then ok "tap → dictate unavailable, nothing sent"; else no "tap on Dictate/Send: not a clean 'dictate unavailable'"; fi
  m="$(mark)"
  relaunch "$pkg" --ez hidDryRun true --ez hidDisconnect true --ei sendSwipeDp 60 || { no "relaunch with sendSwipeDp 60 failed"; return; }
  wait_label "$BANNER" 16 || { no "no banner after the sendSwipeDp relaunch"; return; }
  since "$m" | grep -F "companion sendSwipeDp=60" >/dev/null && ok "debug extra: sendSwipeDp=60 logged" || no "no 'companion sendSwipeDp=60' line"
  m="$(mark)"; swipe_up 75 || return; settle_log "$m" swipe-75-tuned
  if python3 -I "$here/logcheck.py" "$out/swipe-75-tuned.log" press send chord2 2>"$out/press.err"; then ok "threshold 60 dp: swipe up 75 dp → send"; else no "threshold 60 dp, 75 dp: $(cat "$out/press.err")"; fi
  relaunch "$pkg" --ez hidDryRun true --ez hidDisconnect true --ei sendSwipeDp 0 >/dev/null 2>&1
}

# ---------------------------------------------------------------- scroll: the scroll strip
HOMING='HID dry-run: 185 items (keys=0 chords=0 waits=61 pointers=124)'  # PointerHoming.items(): 64 + 1 + 2 × 60
scroll_drag() { # <name> <x-offset px from the strip's left edge>: a drag down the strip, 800 ms
  local b x1 y1 x2 y2 x m g
  b="$(control "Scroll strip")" || { no "$1: no scroll strip"; return 1; }
  read -r x1 y1 x2 y2 <<<"$b"
  x=$(( x1 + $2 ))
  m="$(mark)"
  dry_drag "$pkg" "$x" $(( y1 + (y2 - y1) / 5 )) "$x" $(( y2 - (y2 - y1) / 5 )) 800 16
  settle_log "$m" "$1"
  g="$(grep -o 'HID dry-run: pointer gesture [0-9]* reports (buttons=[0-9]* motion=[0-9]* scroll=[0-9]*' "$out/$1.log" | head -n 1)"
  if grep -qF "companion key=scroll" "$out/$1.log" && grep -qF "$HOMING" "$out/$1.log" \
     && [[ "$g" =~ buttons=0\ motion=0\ scroll=([1-9][0-9]*) ]]; then
    ok "$1 (x=$x px): scroll logged, homing batch (185 items), wheel-only gesture (scroll=${BASH_REMATCH[1]})"
  else
    no "$1 (x=$x px): want companion key=scroll + '$HOMING' + a wheel-only gesture; got '${g:-no gesture line}'"
  fi
  if _main_focused "$pkg"; then ok "$1: the app stayed in front (no back gesture)"; else no "$1: the app left the front (back gesture?)"; relaunch "$pkg" --ez hidDryRun true --ez hidDisconnect true >/dev/null 2>&1; fi
}

scroll() {
  start_dry || return
  to_companion || return
  # The strip is off until M5 (CompanionTuning.SCROLL_STRIP; backlog SURFACE-2026-12-16-SCROLL-STRIP-DEFERRED-TO-M5).
  if ! control "Scroll strip" >/dev/null; then ok "scroll strip off (deferred to M5): skipped"; return; fi
  local zone edge
  zone="$(adb shell dumpsys window </dev/null | grep -m1 -E 'type=systemGestures .*sideHint=LEFT' | grep -oE 'frame=\[[0-9]+,[0-9]+\]\[[0-9]+,' | grep -oE '\]\[[0-9]+' | tr -d '][')"
  edge="${zone:-78}"
  echo "note: the left back-gesture zone ends at x=$edge px (dumpsys window systemGestures)"
  scroll_drag scroll-default 30 || return
  relaunch "$pkg" --ez hidDryRun true --ez hidDisconnect true --ei stripInsetDp 0 || { no "relaunch with stripInsetDp 0 failed"; return; }
  wait_label "$BANNER" 16 || { no "no banner after the stripInsetDp relaunch"; return; }
  local b x1
  b="$(control "Scroll strip")" && read -r x1 _ <<<"$b"
  if [[ -n "${x1:-}" && "$x1" -lt "$edge" ]]; then
    ok "stripInsetDp 0: the strip starts at x=$x1 px, inside the back-gesture zone (< $edge)"
    scroll_drag scroll-flush-in-zone $(( (edge - x1) / 2 ))
  else
    no "stripInsetDp 0: strip at x=${x1:-?} px, not inside the zone (< $edge)"
  fi
  relaunch "$pkg" --ez hidDryRun true --ez hidDisconnect true --ei stripInsetDp -1 >/dev/null 2>&1
}

# ---------------------------------------------------------------- usage: the usage record
sheet_counts() { # <file>: open ⋯ (fresh dry-run relaunch closes any sheet first) and write the sheet's rows
  start_dry || return 1
  to_companion || return 1
  local xy _
  ui; xy="$(at "More")" || { no "no ⋯ (More) key"; return 1; }
  dry_tap "$pkg" $xy
  for _ in 1 2 3 4 5 6 7 8; do
    ui
    python3 -I "$here/usage_counts.py" sheet "$out/ui.xml" "$pkg" >"$1" 2>/dev/null && return 0
    sleep 0.5
  done
  no "the Usage sheet didn't show its rows after tapping ⋯"; return 1
}

usage() {
  local m centres line x y n rows _
  sheet_counts "$out/usage-before.txt" || return
  rows="$(wc -l <"$out/usage-before.txt" | tr -d ' ')"
  if [[ "$rows" -eq 32 ]]; then ok "Usage sheet: 32 rows (every key, zeros included; scroll off until M5)"; else no "Usage sheet: $rows rows, want 32"; fi
  start_dry || return
  to_companion || return
  ui
  centres="$(python3 -I "$here/companion_nodes.py" "$out/ui.xml" "$pkg" "$KEYS" enabled 1 2>/dev/null)" || { no "keys not on screen"; return; }
  for n in agent2 agent2 tokA; do
    line="$(grep -E "^$n " <<<"$centres")" || { no "$n: not on screen"; return; }
    read -r _ x y <<<"$line"
    m="$(mark)"
    dry_tap "$pkg" "$x" "$y"
    for _ in 1 2 3 4 5 6 7 8; do since "$m" | grep -F "companion key=$n" >/dev/null && break; sleep 0.5; done
  done
  sheet_counts "$out/usage-after.txt" || return
  if python3 -I "$here/usage_counts.py" diff "$out/usage-before.txt" "$out/usage-after.txt" agent2=2 tokA=1 >"$out/usage-diff.txt"; then
    ok "after agent2 ×2 and tokA ×1: agent2 +2, tokA +1, the other $((rows - 2)) counts unchanged"
  else
    no "usage counts: $(tr '\n' ';' <"$out/usage-diff.txt")"
  fi
  local xy
  xy="$(at "Copy usage")" || { no "no Copy button on the Usage sheet"; return; }
  m="$(mark)"; dry_tap "$pkg" $xy; settle_log "$m" usage-copy
  if grep -qF "companion usage copied lines=$rows" "$out/usage-copy.log"; then ok "Copy → 'companion usage copied lines=$rows'"; else no "Copy: no 'companion usage copied lines=$rows' line"; fi
  # On disk: the debug app's DataStore file, read through run-as (read-only), holds the sheet's non-zero counts.
  adb exec-out run-as "$pkg" cat files/datastore/settings.preferences_pb </dev/null >"$out/settings.preferences_pb" 2>/dev/null
  if python3 -I "$here/usage_counts.py" store "$out/settings.preferences_pb" >"$out/usage-store.txt" 2>"$out/usage-store.err"; then
    awk '$2 > 0' "$out/usage-after.txt" | sort >"$out/usage-after-nonzero.txt"
    if diff -q "$out/usage-after-nonzero.txt" "$out/usage-store.txt" >/dev/null; then
      ok "DataStore file on disk holds the sheet's $(wc -l <"$out/usage-store.txt" | tr -d ' ') non-zero counts"
    else
      no "DataStore file differs from the sheet (see $out/usage-store.txt vs usage-after-nonzero.txt)"
    fi
  else
    no "DataStore file: $(cat "$out/usage-store.err")"
  fi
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
  swipe) swipe ;;
  scroll) scroll ;;
  usage) usage ;;
  all) dry; swipe; scroll; usage; modecheck; disabled ;;  # scroll skips itself while the strip is off
  *) sed -n '2,42p' "$0" >&2; exit 2 ;;
esac
echo "drive-companion $mode: $fails failure(s)"
[[ $fails -eq 0 ]]
