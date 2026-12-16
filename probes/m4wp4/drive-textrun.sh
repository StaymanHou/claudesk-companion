#!/usr/bin/env bash
# M4 WP4 device driver: a text run (one dictated segment, in WP5) checked on the Pixel in the debug dry run.
# PHONE ONLY: nothing reaches the Mac (the dry run walks the keys against a link that sends nothing, at real timing).
#
#   probes/m4wp4/drive-textrun.sh dry <package> <out-dir>
#       Relaunches the debug app in its dry run with its HID service stopped, selects Companion mode, then
#       seeds a 600-character text run (`--ei textRunDemo 600`, about 15 s) and checks, from `adb logcat -d`
#       (marked by the phone's clock) and UI dumps:
#         - start: `HID dry-run: text: 600 keys`;
#         - no progress UI (near-streaming, operator 2026-12-16): mid-run, no `Typing the prompt — n/N` line
#           and no Stop button on screen;
#         - refusal: a `dry_tap` on Workspace 1 logs `HID input refused (typing the prompt, …)` and no dry-run
#           send (the strip's notice isn't checked: the driver runs Off, which shows only a run's stop/drop notice);
#         - the run ends by itself: `HID dry-run: text: typed 600/600`;
#         - input flows again: Workspace 1 then logs one dry-run send;
#         - seed guard: with the dry run off (and the HID service stopped), `textRunDemo` is refused, no run starts;
#         - hygiene: no log line since the seed holds the seed's marker word.
# Every run ends by relaunching the app with the dry run off (its HID service stays stopped until Connect).
#
# Needs one adb device (ANDROID_SERIAL honoured), unlocked, the debug build installed. bash 3.2 compatible.
# The release app is refused before any adb call: its textRunDemo does nothing, and it must never be driven.
# Exit codes: 0 all checks passed, 1 a check failed, 2 usage / environment, 3 aborted by a guard (nothing sent).
set -uo pipefail

[[ $# -eq 3 ]] || { sed -n '2,22p' "$0" >&2; exit 2; }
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
N=600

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
  local first m xy
  first="$(mark)"
  seed "$N" || return
  if wait_log "$first" "HID dry-run: text: $N keys" 10; then ok "seed: 'HID dry-run: text: $N keys' logged"; else no "seed: no 'HID dry-run: text: $N keys' line within 5 s (see $out/last.log)"; return; fi

  ui
  if ! progress >/dev/null && ! has "Stop"; then ok "no progress UI mid-run: no 'Typing the prompt — n/$N' line, no Stop"; else no "mid-run: a progress line or a Stop button is on screen (near-streaming has none)"; fi

  xy="$(at "Workspace 1")" || { no "no Workspace 1 key"; return; }
  m="$(mark)"
  dry_tap "$pkg" $xy
  if wait_log "$m" "HID input refused (typing the prompt" 8; then
    if grep -E 'HID dry-run: [0-9]+ items' "$out/last.log" >/dev/null; then no "refusal: Workspace 1 was refused but also logged a dry-run send"; else ok "refusal: Workspace 1 during the run → 'HID input refused (typing the prompt, …)', nothing sent"; fi
  else
    no "refusal: no 'HID input refused (typing the prompt' line for Workspace 1 (see $out/last.log)"
  fi
  # The strip's "Typing the prompt — nothing else sent" can't be read here: the driver runs with the HID service
  # stopped (Off), and Off shows only a run's stop/drop notice. In real use a run needs the link on, and the
  # notice shows (StripViewTest, HidHubTest). The log line above is the refusal's evidence.

  if wait_log "$first" "HID dry-run: text: typed $N/$N" 60; then ok "the run ends by itself: 'HID dry-run: text: typed $N/$N'"; else no "no 'typed $N/$N' within 30 s (see $out/last.log)"; return; fi

  xy="$(at "Workspace 1")" || { no "no Workspace 1 key after the run"; return; }
  m="$(mark)"
  dry_tap "$pkg" $xy
  if wait_log "$m" "HID dry-run: 1 items" 8; then ok "input flows again: Workspace 1 → one dry-run send"; else no "after the run: Workspace 1 logged no dry-run send (see $out/last.log)"; fi

  # The seed's own guard: with the dry run off it must refuse (it would type on the Mac). The HID service is
  # stopped in the same start, so even a broken guard couldn't reach the Mac (it would end NotRunning).
  m="$(mark)"
  relaunch "$pkg" --ez hidDryRun false --ez hidDisconnect true --ei textRunDemo 50 || { no "relaunch for the refusal check failed"; return; }
  if wait_log "$m" "companion textRunDemo refused (dry run off)" 10; then
    if grep -E 'HID (dry-run: )?text' "$out/last.log" >/dev/null; then no "seed guard: refused, but a text run line was logged too"; else ok "seed guard: with the dry run off, textRunDemo is refused and no run starts"; fi
  else
    no "seed guard: no 'companion textRunDemo refused (dry run off)' line (see $out/last.log)"
  fi

  since "$first" >"$out/all.log"
  if grep -F "$MARKER" "$out/all.log" >/dev/null; then no "hygiene: a log line holds the seeded text's marker word"; else ok "hygiene: no log line since the seed holds the seeded text ($(wc -l <"$out/all.log" | tr -d ' ') lines read)"; fi
}

trap 'relaunch "$pkg" --ez hidDryRun false >/dev/null 2>&1' EXIT
case "$mode" in
  dry) dry ;;
  *) sed -n '2,22p' "$0" >&2; exit 2 ;;
esac
echo "drive-textrun $mode: $fails failure(s)"
[[ $fails -eq 0 ]]
