#!/usr/bin/env bash
# M4 WP4 device driver: a text run's progress, Stop and refusal of other input, checked on the Pixel in the
# debug dry run. PHONE ONLY: nothing reaches the Mac (the dry run walks the keys against a link that sends
# nothing, at real timing).
#
#   probes/m4wp4/drive-textrun.sh dry <package> <out-dir>
#       Relaunches the debug app in its dry run with its HID service stopped, selects Companion mode, then
#       seeds a 1,500-character text run (`--ei textRunDemo 1500`) and checks, from `adb logcat -d` (marked by
#       the phone's clock) and UI dumps:
#         - start: `HID dry-run: text: 1500 keys`;
#         - progress: the strip shows `Typing the prompt — n/1500` with a Stop button, and a later dump a
#           higher n; the strip sits inside the safe area (scripts/check-ui-safe-area.sh) mid-run;
#         - refusal: a `dry_tap` on Workspace 1 logs `HID input refused (typing the prompt, …)` and no dry-run send;
#         - Stop: a `dry_tap` on Stop logs `HID dry-run: text: stopped n/1500` (0 < n < 1500); the strip then shows
#           `Stopped after n of 1500 keys — the rest wasn't sent`, and no Stop or progress line;
#           (screenshots for the operator: <out-dir>/strip-midrun.png and strip-after-stop.png);
#         - full run: a 200-character seed ends `HID dry-run: text: typed 200/200`;
#         - hygiene: no log line since the first seed holds the seed's marker word.
# Every run ends by relaunching the app with the dry run off (its HID service stays stopped until Connect).
#
# Needs one adb device (ANDROID_SERIAL honoured), unlocked, the debug build installed. bash 3.2 compatible.
# The release app is refused before any adb call: its textRunDemo does nothing, and it must never be driven.
# Exit codes: 0 all checks passed, 1 a check failed, 2 usage / environment, 3 aborted by a guard (nothing sent).
set -uo pipefail

[[ $# -eq 3 ]] || { sed -n '2,23p' "$0" >&2; exit 2; }
mode="$1" pkg="$2" out="$3"
[[ "$pkg" == *.debug ]] || { echo "drive-textrun: debug app only (got '$pkg'); nothing run" >&2; exit 2; }
here="$(cd "$(dirname "$0")" && pwd)"
root="$(cd "$here/../.." && pwd)"
# shellcheck source=../../scripts/lib-adb-guard.sh
. "$root/scripts/lib-adb-guard.sh"  # guard, relaunch, dry_tap
mkdir -p "$out" || exit 2
fails=0
ok() { echo "ok   - $1"; }
no() { echo "FAIL - $1"; fails=$((fails + 1)); }
BANNER="Dry run — nothing reaches the Mac"
MARKER="zebrafinch"  # CompanionDebugExtras.DEMO_MARKER: in every seeded sentence, never in a log line
N=1500

ui() { # fresh dump of every window → $out/ui.xml (a failed dump leaves the old file, so delete it first)
  local w
  w="$(adb shell dumpsys window </dev/null 2>/dev/null)"  # a variable, not a pipe into grep -q (pipefail + SIGPIPE)
  grep -q 'isKeyguardShowing=true' <<<"$w" && { echo "the phone is locked" >&2; exit 2; }
  rm -f "$out/ui.xml"
  adb shell rm -f /sdcard/drive-textrun.xml </dev/null >/dev/null 2>&1
  adb shell uiautomator dump --windows /sdcard/drive-textrun.xml </dev/null >/dev/null 2>&1
  adb pull /sdcard/drive-textrun.xml "$out/ui.xml" </dev/null >/dev/null 2>&1
  [[ -s "$out/ui.xml" ]] || : >"$out/ui.xml"
}
at() { python3 -I "$root/probes/m2wp4/ui_nodes.py" "$out/ui.xml" "$pkg" exact "$1" 2>/dev/null; }  # <label> → "x y"
has() { at "$1" >/dev/null; }
progress() { python3 -I "$here/strip_text.py" "$out/ui.xml" "$pkg" progress "$N"; }  # → n, exit 1 if no progress line
wait_label() { # <label> <tries of 0.5 s>
  local _
  for _ in $(seq 1 "$2"); do ui; has "$1" && return 0; sleep 0.5; done
  return 1
}

# Log marks by the phone's clock (CLAUDE.md): a line-count mark skips lines once the ring buffer wraps.
mark() { adb shell "date +'%m-%d %H:%M:%S.%N'" </dev/null | cut -c1-18; }
since() { adb logcat -d -s 'Companion:*' -T "$1" </dev/null 2>/dev/null; }  # <mark>
wait_log() { # <mark> <fixed text> <tries of 0.5 s> → the log since <mark> in $out/last.log; 0 when it holds the text
  local _
  for _ in $(seq 1 "$3"); do
    since "$1" >"$out/last.log"
    grep -F "$2" "$out/last.log" >/dev/null && return 0
    sleep 0.5
  done
  return 1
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

seed() { # <chars>: a text run of generated text, through the debug extra (dry run only; the app refuses it otherwise)
  relaunch "$pkg" --ez hidDryRun true --ez hidDisconnect true --ei textRunDemo "$1" || { no "relaunch with textRunDemo $1 failed"; return 1; }
}

dry() {
  start_dry || return
  to_companion || return
  local first m n1 n2 xy n
  first="$(mark)"
  seed "$N" || return
  if wait_log "$first" "HID dry-run: text: $N keys" 10; then ok "seed: 'HID dry-run: text: $N keys' logged"; else no "seed: no 'HID dry-run: text: $N keys' line within 5 s (see $out/last.log)"; return; fi

  ui
  adb exec-out screencap -p >"$out/strip-midrun.png" 2>/dev/null </dev/null  # the alignment evidence (read-only)
  if n1="$(progress)" && has "Stop"; then ok "progress: strip shows 'Typing the prompt — $n1/$N' with Stop"; else no "progress: no 'Typing the prompt — n/$N' line with a Stop button"; return; fi
  if "$root/scripts/check-ui-safe-area.sh" "$pkg" "Stop" >"$out/safe-area.txt" 2>&1; then ok "safe area: the strip's progress row and Stop are inside the safe area (mid-run)"; else no "safe area: $(tail -n 3 "$out/safe-area.txt" | tr '\n' ';')"; fi
  sleep 1.5
  ui
  if n2="$(progress)" && [[ "$n2" -gt "$n1" ]]; then ok "progress moves: $n1 → $n2"; else no "progress didn't move ($n1 → ${n2:-none})"; fi

  ui
  xy="$(at "Workspace 1")" || { no "no Workspace 1 key"; return; }
  m="$(mark)"
  dry_tap "$pkg" $xy
  if wait_log "$m" "HID input refused (typing the prompt" 8; then
    if grep -E 'HID dry-run: [0-9]+ items' "$out/last.log" >/dev/null; then no "refusal: Workspace 1 was refused but also logged a dry-run send"; else ok "refusal: Workspace 1 during the run → 'HID input refused (typing the prompt, …)', nothing sent"; fi
  else
    no "refusal: no 'HID input refused (typing the prompt' line for Workspace 1 (see $out/last.log)"
  fi

  ui
  xy="$(at "Stop")" || { no "Stop: no Stop button (did the run end already?)"; return; }
  m="$(mark)"
  dry_tap "$pkg" $xy
  if wait_log "$m" "HID dry-run: text: stopped " 8; then
    n="$(grep -oE "HID dry-run: text: stopped [0-9]+/$N" "$out/last.log" | head -n 1 | grep -oE '[0-9]+/' | tr -d /)"
    if [[ -n "$n" && "$n" -gt 0 && "$n" -lt "$N" ]]; then ok "Stop → 'HID dry-run: text: stopped $n/$N'"; else no "Stop: want stopped n/$N with 0 < n < $N, got '${n:-none}'"; fi
  else
    no "Stop: no 'HID dry-run: text: stopped' line within 4 s (see $out/last.log)"; return
  fi
  sleep 0.5
  ui
  adb exec-out screencap -p >"$out/strip-after-stop.png" 2>/dev/null </dev/null  # the stop notice, for the decision
  if ! has "Stop" && ! progress >/dev/null && has "Stopped after $n of $N keys — the rest wasn't sent"; then
    ok "after Stop: no progress line, no Stop; notice 'Stopped after $n of $N keys — the rest wasn't sent'"
  else
    no "after Stop: want no progress/Stop and the 'Stopped after $n of $N keys' notice (see $out/ui.xml)"
  fi

  m="$(mark)"
  seed 200 || return
  if wait_log "$m" "HID dry-run: text: typed 200/200" 30; then ok "full run: 'HID dry-run: text: typed 200/200'"; else no "full run: no 'typed 200/200' within 15 s (see $out/last.log)"; fi

  since "$first" >"$out/all.log"
  if grep -F "$MARKER" "$out/all.log" >/dev/null; then no "hygiene: a log line holds the seeded text's marker word"; else ok "hygiene: no log line since the first seed holds the seeded text ($(wc -l <"$out/all.log" | tr -d ' ') lines read)"; fi
}

trap 'relaunch "$pkg" --ez hidDryRun false >/dev/null 2>&1' EXIT
case "$mode" in
  dry) dry ;;
  *) sed -n '2,23p' "$0" >&2; exit 2 ;;
esac
echo "drive-textrun $mode: $fails failure(s)"
[[ $fails -eq 0 ]]
