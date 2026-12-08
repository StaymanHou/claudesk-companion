#!/usr/bin/env bash
# Milestone-1 probe-notes check (read-only). Two jobs:
#
#  1. STRUCTURE: workflow-system/product/probes.md has the sections each WP needs,
#     and, for each phase named with --complete, its verdict lines.
#  2. HYGIENE: this machine's real names (computer/host name, account, full name,
#     paired Bluetooth device names) appear nowhere in probes.md or probes/.
#     The names are read at RUNTIME, so they are never written into the repo.
#     A hit prints file:line only, never the matched value.
#     Generic strings that collide with a real name (e.g. a device whose name is
#     just its model name) can be allowed one per line in probes/.hygiene-allow.
#
#   probes/check-probes.sh                       # structure + hygiene + every phase in probes/completed-phases
#   probes/check-probes.sh --complete wp1-p2     # also require a phase not yet listed there
#
# probes/completed-phases lists (one per line) the phases whose evidence is
# approved; it is appended to at each phase's verify-codify, so evidence once
# recorded can't be silently dropped. CHECK_PROBES_ROOT overrides the repo root
# (used by probes/test-check-probes.sh to run against a scratch copy).
#
# Exit codes: 0 ok, 1 check failed, 2 usage.
set -uo pipefail

root="${CHECK_PROBES_ROOT:-$(cd "$(dirname "$0")/.." && pwd)}"
notes="$root/workflow-system/product/probes.md"
allow="$root/probes/.hygiene-allow"
fail=0
complete=()

while [[ $# -gt 0 ]]; do
  case "$1" in
    --complete) complete+=("${2:?--complete needs a phase id}"); shift 2 ;;
    *) echo "usage: $0 [--complete wp1-p1|wp1-p2|wp1-p3|wp3-p1|wp3-p2|wp3-p3|wp4-p1|wp4-p2|wp4-p3]..." >&2; exit 2 ;;
  esac
done

err() { echo "FAIL: $*"; fail=1; }

if [[ -f "$root/probes/completed-phases" ]]; then
  while IFS= read -r c; do
    [[ -z "$c" || "$c" == \#* ]] && continue
    complete+=("$c")
  done <"$root/probes/completed-phases"
fi

# ---------- 1. structure ----------
if [[ ! -f "$notes" ]]; then
  err "missing workflow-system/product/probes.md"
else
  need_heading() { grep -qE "^#{2,4} $1\$" "$notes" || err "probes.md lacks heading '$1'"; }
  need_line() { grep -qE "$1" "$notes" || err "probes.md lacks: $2"; }

  need_heading "Environment"
  need_heading "WP1: .*"
  for h in "App" "Pairing" "FileVault screen" "Lock screen after sleep" \
           "Text fidelity" "Hotkeys" "Reconnect" "Soak" "Pointer baseline" "WP1 verdicts"; do
    need_heading "$h"
  done

  # Backticks in the patterns below are literal Markdown code spans, not expansions.
  # shellcheck disable=SC2016
  for c in "${complete[@]+"${complete[@]}"}"; do
    case "$c" in
      wp1-p1)
        need_line '^\*\*FileVault verdict:\*\* (control passes, phone passes|control passes, phone fails|control fails)$' \
          "a FileVault verdict line (one of the three WBS verdicts)"
        need_line '^\*\*WP2:\*\* (skipped|required)' "the WP2 consequence line"
        need_line '^\*\*Lock-screen verdict:\*\* (pass|fail)' "the lock-screen-after-sleep verdict line"
        need_line '^\*\*Live HID capture.*\(1,6\) keyboard' "the live HID capture line (keyboard usage seen)"
        need_line '^\| \(iii\) Unlocked with \| travel keyboard' "the unlock-device row (travel keyboard)"
        ;;
      wp1-p2)
        need_line '^\*\*Text-fidelity verdict:\*\* (go|no-go|workaround)' "the text-fidelity verdict line"
        need_line '^\*\*Hotkeys verdict:\*\* (go|no-go|workaround)' "the hotkeys verdict line"
        need_line '⌘⇧O.*focus' "a ⌘⇧O row stating editor focus"
        ;;
      wp1-p3)
        need_line '^\*\*Reconnect verdict:\*\* (go|no-go|workaround)' "the reconnect verdict line"
        need_line '^\*\*Soak:\*\* (disconnects=[0-9]+ .*per hour|deferred to M2)' "the soak line (numbers, or an explicit deferral)"
        need_line '^\*\*WP1 verdict:\*\* (go|no-go|workaround)' "the WP1 summary verdict line"
        ;;
      wp3-p1)
        need_line '^- \*\*Toolchain:\*\* \(recorded [0-9]{4}-[0-9]{2}-[0-9]{2}' "a recorded Toolchain line (not the WP3.1 stub)"
        need_line '^  - JDK: OpenJDK [0-9]+\.' "the JDK version line"
        need_line '^  - SDK packages: `platforms;android-[0-9.]+`.*`build-tools;[0-9.]+`.*`platform-tools` [0-9.]+' "the SDK packages line (platform, build-tools, platform-tools)"
        need_line '^  - adb transport to the `<(oneplus|pixel)>`: USB, and Wi-Fi' "the adb transport line (USB + Wi-Fi)"
        need_line '^- \*\*Test phone:\*\* `<oneplus>`.*Android [0-9]+ \(API [0-9]+\)' "the test-phone line with Android version + API level"
        ;;
      wp3-p2)
        need_heading "WP3: .*"
        need_heading "Harness"
        need_heading "Build and run .*"
        need_line '^- \*\*Identity:\*\* application id `com\.claudesk\.companion\.probe`' "the harness identity line (never the product id)"
        need_line '\*\*No `INTERNET`\.\*\*' "the merged-manifest permissions line stating no INTERNET"
        need_line 'I Companion: harness started version=' "the harness start log line"
        need_line '^  - Gradle / AGP / Kotlin \(probe harness, WP3\.3\): Gradle [0-9.]+' "the recorded Gradle/AGP/Kotlin versions"
        ;;
      wp3-p3)
        need_heading "Release signing .*"
        need_line '^- \*\*Certificate SHA-256 \(public\):\*\* `([0-9A-F]{2}:){31}[0-9A-F]{2}`' "the release certificate SHA-256 line"
        need_line '^- \*\*Backup:\*\* the operator confirmed' "the operator-confirmed backup line"
        need_line '^- \*\*Install on `<oneplus>`:\*\*.*`Success`' "the release-install line"
        pin="$(tr -d '[:space:]' <"$root/probes/harness/release-cert.sha256" 2>/dev/null | tr '[:lower:]' '[:upper:]' | sed -E 's/(..)/\1:/g; s/:$//')"
        grep -qF "$pin" "$notes" || err "probes.md's release fingerprint differs from probes/harness/release-cert.sha256"
        ;;
      wp4-p1)
        need_heading "WP4: .*"
        need_heading "Scope .*"
        need_heading "Keystore and biometrics .*"
        need_line '^- \*\*`<oneplus>`, [0-9]{4}-[0-9]{2}-[0-9]{2}:\*\* `PROBE keystore sdk=[0-9]+ canAuthStrong=[A-Z_]+ featStrongbox=(true|false) .*result=' \
          "the <oneplus> raw PROBE keystore line"
        need_line '^- \*\*Pixel 8a:\*\* deferred to Milestone 3' "the Pixel row deferred to Milestone 3"
        need_line '`uses-permission-sdk-23:`' "the permission-guard sdk-23 note"
        need_line 'USE_FINGERPRINT.*tools:node="remove"' "the USE_FINGERPRINT injection note"
        ;;
      wp4-p2)
        need_heading "Speech recognition .*"
        need_line '^- \*\*Offline \(airplane mode.*\*\*no\.\*\*.*LANGUAGE_UNAVAILABLE' "the offline verdict line (no, LANGUAGE_UNAVAILABLE)"
        need_line '^\| Default recognizer, online \| 10 \| [0-9]+ \| [0-9]+ \| \*\*[0-9.]+ %\*\* \| \*\*[0-9.]+ %\*\*' "the online dictation table row (raw + lenient WER)"
        need_line 'never auto-send' "the dropped-words / never-auto-send line"
        # The table's WERs must be what the scorer computes from the saved raw lines.
        prompts="$root/probes/wp4/assets/dictation-prompts.txt" results="$root/probes/wp4/results-2026-12-08.log"
        if [[ -f "$prompts" && -f "$results" ]]; then
          for mode in raw lenient; do
            flag=(); [[ $mode == lenient ]] && flag=(--lenient)
            wer="$("$root/probes/wp4/score-dictation.sh" "${flag[@]+"${flag[@]}"}" "$prompts" "$results" | sed -nE 's/^condition=online .* wer=0\.([0-9])([0-9])([0-9]).*/\1\2.\3/p' | sed 's/^0//')"
            row="$(grep -E '^\| Default recognizer, online \|' "$notes")"
            [[ -n "$wer" && "$row" == *"**$wer %**"* ]] || err "probes.md's $mode online WER differs from score-dictation.sh on the saved results (scorer: ${wer:-none} %)"
          done
        else
          err "missing probes/wp4 dictation prompts or saved results"
        fi
        ;;
      wp4-p3)
        need_heading "HID from our own code .*"
        need_line 'no `HidDeviceService`' "the <oneplus> no-HID-device-service finding"
        need_heading "Streaming dictation .*"
        need_line '^- \*\*Verdict:\*\* \*\*(go|no-go|workaround)\.\*\*' "the streaming verdict line"
        need_heading "WP4 capability table"
        need_line '^\| Capability \| `<oneplus>`.*\| Pixel 8a.*\| Pixel 7a' "the capability table header (<oneplus> / Pixel 8a / Pixel 7a)"
        need_line '^\| Bluetooth HID device role \| \*\*not\*\*' "the HID device role row"
        need_heading "WP5 inputs .*"
        # The streaming WER quoted in probes.md must be what the scorer computes from the saved line.
        sres="$root/probes/wp4/results-2026-12-08-streaming.log"
        if [[ -f "$sres" ]]; then
          swer="$("$root/probes/wp4/score-dictation.sh" --lenient "$root/probes/wp4/assets/dictation-prompts.txt" "$sres" | sed -nE 's/^condition=online .* wer=0\.([0-9])([0-9])([0-9]).*/\1\2.\3/p' | sed 's/^0//')"
          grep -qF "lenient WER $swer %" "$notes" || err "probes.md's streaming WER differs from score-dictation.sh on the saved line (scorer: ${swer:-none} %)"
        else
          err "missing probes/wp4/results-2026-12-08-streaming.log"
        fi
        ;;
      *) echo "unknown phase id: $c" >&2; exit 2 ;;
    esac
  done
fi

# ---------- 2. hygiene ----------
names=()
add() { local v; v="$(printf '%s' "$1" | tr -d '\r')"; [[ ${#v} -ge 3 ]] && names+=("$v"); }
add "$(scutil --get ComputerName 2>/dev/null)"
add "$(scutil --get LocalHostName 2>/dev/null)"
add "$(scutil --get HostName 2>/dev/null)"
add "$(id -un)"
add "$(id -F 2>/dev/null)"
while IFS= read -r n; do add "$n"; done < <(
  system_profiler SPBluetoothDataType -json 2>/dev/null | jq -r '
    .SPBluetoothDataType[0]
    | ((.device_connected // []) + (.device_not_connected // []))[]
    | keys[]')
if command -v tailscale >/dev/null 2>&1; then
  add "$(tailscale status --json 2>/dev/null | jq -r '.Self.HostName // empty')"
fi

if [[ -f "$allow" ]]; then
  filtered=()
  for n in "${names[@]+"${names[@]}"}"; do
    grep -qixF -- "$n" "$allow" || filtered+=("$n")
  done
  names=("${filtered[@]+"${filtered[@]}"}")
fi

targets=()
[[ -f "$notes" ]] && targets+=("$notes")
targets+=("$root/probes")

# Every line of every target as "file:line:text", with <placeholder> tokens removed
# first: a placeholder like <mac-mini> is allowed even when it happens to equal a
# generic default host name.
# Gitignored build output (Gradle's build/, .gradle/, .kotlin/ and local.properties) is
# skipped: it holds absolute paths with the account name, never enters git, and is
# regenerated by every build. Binary files (-I; e.g. gradle-wrapper.jar) are skipped too:
# grep would report them as "Binary file <path> matches", and the path holds the account name.
corpus="$(grep -rnHI --exclude=.hygiene-allow --exclude=local.properties \
  --exclude-dir=build --exclude-dir=.gradle --exclude-dir=.kotlin \
  '' "${targets[@]}" 2>/dev/null | sed -E 's/<[^<>[:space:]]+>//g')"

hits=0
for n in "${names[@]+"${names[@]}"}"; do
  while IFS= read -r loc; do
    [[ -z "$loc" ]] && continue
    echo "FAIL: a real machine/account/device name appears at ${loc#"$root"/}"
    hits=1
  # Match the line TEXT only (not the file path, which contains the account name).
  done < <(printf '%s\n' "$corpus" | NAME="$n" awk '
    BEGIN { needle = tolower(ENVIRON["NAME"]) }
    {
      i = index($0, ":"); f = substr($0, 1, i - 1); rest = substr($0, i + 1)
      j = index(rest, ":"); l = substr(rest, 1, j - 1); text = substr(rest, j + 1)
      if (index(tolower(text), needle)) print f ":" l
    }')
done
[[ $hits -eq 1 ]] && fail=1

echo "checked ${#names[@]} runtime names against probes.md + probes/"
[[ $fail -eq 0 ]] && echo "OK" || echo "check-probes: FAILED"
exit "$fail"
