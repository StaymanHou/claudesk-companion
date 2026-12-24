#!/usr/bin/env bash
# Milestone-1 probe-notes check (read-only). Two jobs:
#
#  1. STRUCTURE: workflow-system/product/probes.md has the sections each WP needs,
#     and, for each phase named with --complete, its verdict lines. wp5-p3 also reads
#     scripts/ (the guards moved there). wp5-p2 checks the D1/minSdk wording in arch.md,
#     roadmap.md and CLAUDE.md; those are living docs, so wp5-p2 is NOT listed in
#     probes/completed-phases and runs only on request (--complete wp5-p2).
#  2. HYGIENE: this machine's real names (computer/host name, account, full name,
#     paired Bluetooth device names, the tailnet's machines, attached phones' serials) appear in no
#     file git tracks or would track, and in no commit message. A source that can't be read fails.
#     The names are read at RUNTIME, so they are never written into the repo.
#     A hit prints file:line only, never the matched value.
#     Generic strings that collide with a real name (e.g. a device whose name is
#     just its model name) can be allowed one per line in probes/.hygiene-allow.
#     LICENSE is left out: its copyright line names the author on purpose.
#
#   probes/check-probes.sh                       # structure + hygiene + every phase in probes/completed-phases
#   probes/check-probes.sh --complete wp1-p2     # also require a phase not yet listed there
#   probes/check-probes.sh --pushing <rev>       # also every line added by <rev>'s commits that no remote has yet: a name
#                                                # added in one commit and removed in the next is published all the same
#                                                # (scripts/git-hooks/pre-push). May be given more than once.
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
pushing=()

while [[ $# -gt 0 ]]; do
  case "$1" in
    --complete) [[ $# -ge 2 ]] || { echo "--complete needs a phase id" >&2; exit 2; }; complete+=("$2"); shift 2 ;;
    --pushing) [[ $# -ge 2 ]] || { echo "--pushing needs a revision" >&2; exit 2; }; pushing+=("$2"); shift 2 ;;
    *) echo "usage: $0 [--pushing <rev>]... [--complete wp1-p1|wp1-p2|wp1-p3|wp3-p1|wp3-p2|wp3-p3|wp4-p1|wp4-p2|wp4-p3|wp4b-p1|wp4b-p2|wp5-p1|wp5-p2|wp5-p3|m2wp2-p2|m4wp2-p2|m5wp1-p5]..." >&2; exit 2 ;;
  esac
done

err() { echo "FAIL: $*"; fail=1; }
wer_pct() { awk '/^condition=online / && match($0, /wer=[0-9.]+/) { printf "%.1f\n", 100 * substr($0, RSTART + 4, RLENGTH - 4) }'; }  # scorer output → "14.2"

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
        pin="$(tr -d '[:space:]' <"$root/scripts/release-cert.sha256" 2>/dev/null | tr '[:lower:]' '[:upper:]' | sed -E 's/(..)/\1:/g; s/:$//')"
        if [[ ${#pin} -ne 95 ]]; then err "scripts/release-cert.sha256 is missing or isn't a 64-hex SHA-256"
        else grep -qF "$pin" "$notes" || err "probes.md's release fingerprint differs from scripts/release-cert.sha256"; fi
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
            wer="$("$root/probes/wp4/score-dictation.sh" "${flag[@]+"${flag[@]}"}" "$prompts" "$results" | wer_pct)"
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
          swer="$("$root/probes/wp4/score-dictation.sh" --lenient "$root/probes/wp4/assets/dictation-prompts.txt" "$sres" | wer_pct)"
          grep -qF "lenient WER $swer %" "$notes" || err "probes.md's streaming WER differs from score-dictation.sh on the saved line (scorer: ${swer:-none} %)"
        else
          err "missing probes/wp4/results-2026-12-08-streaming.log"
        fi
        ;;
      wp4b-p1)
        need_heading "Pixel 8a catch-up .*"
        need_line '^- \*\*Device:\*\* Pixel 8a, \*\*Android [0-9]+ \(API [0-9]+\)\*\*, security patch \*\*[0-9]{4}-[0-9]{2}-[0-9]{2}\*\*' "the Pixel 8a device line (Android, API, patch)"
        need_line '^- \*\*Keystore \(old 4\.1\):\*\* `PROBE keystore sdk=[0-9]+ .*result=' "the Pixel 8a raw PROBE keystore line"
        need_line '^  - \*\*Verdict:\*\* en-US is \*\*installed on the device\*\*' "the Pixel 8a offline-speech verdict"
        need_line '\*\*Our code gets the HID device role on the Pixel 8a\.\*\*' "the Pixel 8a HID-role verdict"
        need_line '^- \*\*Release install, developer verification \(old 4\.5\):\*\*.*\*\*No prompt\*\*' "the release-install / developer-verification line"
        # Every PROBE value quoted in the WP4b section must be in the saved raw lines.
        braw="$root/probes/wp4b/results-2026-12-09.log"
        if [[ -f "$braw" ]]; then
          sect="$(sed -n '/^### Pixel 8a catch-up/,/^### /p' "$notes")"
          while IFS= read -r q; do
            [[ "$q" == *…* ]] && continue # an elided quote, not a raw value
            grep -qF -- "${q#PROBE }" "$braw" || err "probes.md's WP4b value '$q' isn't in probes/wp4b/results-2026-12-09.log"
          done < <(printf '%s\n' "$sect" | grep -oE '`PROBE [^`]+`' | tr -d '`')
          while IFS= read -r q; do
            grep -qF -- "$q" "$braw" || err "probes.md's WP4b speech-support value '$q' isn't in probes/wp4b/results-2026-12-09.log"
          done < <(printf '%s\n' "$sect" | grep -oE '`result=ok enUS=[^`]+`' | tr -d '`')
        else
          err "missing probes/wp4b/results-2026-12-09.log"
        fi
        ;;
      wp4b-p2)
        need_line '^- \*\*Biometric sitting \(old 4\.1/4\.2, operator, [0-9]{4}-[0-9]{2}-[0-9]{2}\):\*\*' "the Pixel 8a biometric-sitting bullet"
        need_line '^\| Capability \| `<oneplus>`.*\| Pixel 8a \(dev phone, .*measured in WP4b\) \| Pixel 7a \(plan dropped' "the capability table header (Pixel 8a measured, Pixel 7a dropped)"
        need_line '^\| Key invalidated by new enrollment \|.*\*\*supported\*\* \(`KeyPermanentlyInvalidatedException`' "the enrollment-invalidation row"
        need_line '^\| Face as `BIOMETRIC_STRONG` \|[^|]*\| \*\*supported\*\*' "the Pixel 8a face-strong cell"
        need_line '^- \*\*Stored-password conditions on the Pixel 8a \(WP4b\):\*\*' "the WP5 stored-password-conditions input"
        tbl="$(sed -n '/^### WP4 capability table/,/^### /p' "$notes")"
        printf '%s\n' "$tbl" | grep -E '^\| ' | awk -F'|' '$4 ~ /deferred to M3/' | grep . >/dev/null \
          && err "the capability table's Pixel 8a column still says 'deferred to M3'"
        # The acceptCrypto counters quoted in probes.md must match the sitting's END line. That line was typed in from
        # live `dumpsys` readings (the log says so), so this catches a slip between the two, not a misreading.
        braw="$root/probes/wp4b/results-2026-12-09.log"
        [[ -f "$braw" ]] || err "missing probes/wp4b/results-2026-12-09.log"
        endl="$(grep -E '^# END fingerprints=' "$braw" 2>/dev/null)"
        fp="$(sed -nE 's/.*fpAcceptCrypto=([0-9]+).*/\1/p' <<<"$endl")" face="$(sed -nE 's/.*faceAcceptCrypto=([0-9]+).*/\1/p' <<<"$endl")"
        if [[ ! -f "$braw" ]]; then
          :
        elif [[ -n "$fp" && -n "$face" ]]; then
          grep -qE "acceptCrypto\` [0-9]+ → $fp\)" "$notes" || err "probes.md's final fingerprint acceptCrypto differs from the raw log's END line ($fp)"
          grep -qE "face \`acceptCrypto\` [0-9]+ → $face([^0-9]|\$)" "$notes" || err "probes.md's face acceptCrypto differs from the raw log's END line ($face)"
        else
          err "probes/wp4b/results-2026-12-09.log lacks the sitting's END counters line"
        fi
        ;;
      wp5-p1)
        need_heading "Milestone 1 verdicts"
        need_line '^\*\*Milestone 1 verdict: (go|no-go|workaround)\.\*\*' "the overall Milestone 1 verdict line"
        head -5 "$notes" | grep -x 'state: complete' >/dev/null || err "probes.md frontmatter isn't 'state: complete'"
        vl="$(grep -n '^## Milestone 1 verdicts$' "$notes" | head -1 | cut -d: -f1)"
        wl="$(grep -n '^## WP1: ' "$notes" | head -1 | cut -d: -f1)"
        [[ -n "$vl" && -n "$wl" && "$vl" -lt "$wl" ]] || err "the Milestone 1 verdicts section isn't above ## WP1"
        vsect="$(sed -n '/^## Milestone 1 verdicts$/,/^## [^M]/p' "$notes")"
        rows="$(printf '%s\n' "$vsect" | grep -E '^\| [0-9]+ \|')"
        [[ "$(printf '%s\n' "$rows" | grep -c .)" -eq 11 ]] || err "the verdict table doesn't have one row per roadmap-M1 premise (11)"
        # Verdict vocabulary: go (optionally qualified), no-go, workaround, or not run (conditional, not triggered).
        printf '%s\n' "$rows" | awk -F'|' '{print $4}' | while IFS= read -r v; do
          grep -qE '^ \*\*(go( \(by (inference|equivalence)\))?|no-go|workaround|not run \(conditional, not triggered\))\*\* $' <<<"$v" \
            || echo "FAIL: verdict-table verdict outside the vocabulary:$v"
        done | grep . && fail=1
        # Every #anchor in the section must resolve to a probes.md heading (GitHub slug rule).
        slugs="$(grep -E '^#{1,6} ' "$notes" | sed -E 's/^#+ //' | tr '[:upper:]' '[:lower:]' | LC_ALL=C sed -E 's/[^a-z0-9 _-]//g; s/ /-/g')"
        while IFS= read -r a; do
          grep -qxF -- "$a" <<<"$slugs" || err "verdict-table link #$a has no matching probes.md heading"
        done < <(printf '%s\n' "$vsect" | grep -oE '\]\(#[^)]+\)' | sed -E 's/^\]\(#//; s/\)$//' | sort -u)
        ;;
      wp5-p2)
        # D1 + product minSdk are decided and recorded consistently (arch, roadmap, CLAUDE.md).
        arch="$root/workflow-system/product/arch.md" road="$root/workflow-system/product/roadmap.md" cmd="$root/CLAUDE.md"
        sed -n '/^## Open decisions/,/^## [^O]/p' "$arch" | grep 'D1' >/dev/null && err "arch.md still lists D1 under Open decisions"
        grep -qE '^- \*\*D1 — FileVault unlock path: Bluetooth HID\*\* \(operator, [0-9]{4}-[0-9]{2}-[0-9]{2}' "$arch" \
          || err "arch.md Key Decisions lacks the dated D1 = Bluetooth HID decision"
        grep -qE '^- \*\*Product minSdk 31, kept\*\* \(operator, ' "$arch" || err "arch.md Key Decisions lacks the minSdk decision"
        grep -qE '^- \*\*Build:\*\*.*\*\*minSdk 31\*\*' "$arch" || err "arch.md Tech Stack minSdk isn't 31"
        grep -qE '^- \*\*Kotlin\*\*.*\*\*minSdk 31\*\*' "$cmd" || err "CLAUDE.md Tech Stack minSdk isn't 31"
        grep -qE '\*\*Path \(D1\): Bluetooth HID\.\*\*' "$road" || err "roadmap.md M3 doesn't name the D1 path"
        grep -qE '^- \*\*D1 = Bluetooth HID\*\*' "$cmd" || err "CLAUDE.md Key Decisions lacks the D1 line"
        # No text may still make INTERNET (or an SSH unlocker) conditional on an open D1.
        grep -nE 'unless (arch )?D1|only if D1|SshUnlocker|DongleUnlocker' "$arch" "$road" "$cmd" >/dev/null \
          && err "a doc still treats D1 as open (unless/only-if D1, SSH or dongle unlocker)"
        ;;
      wp5-p3)
        # The harness is archived behind a tag; the guards M2 reuses live in scripts/.
        need_heading "Harness archived \(WP5\.4, [0-9]{4}-[0-9]{2}-[0-9]{2}\)"
        need_line '^- \*\*Tag:\*\* `m1-probe-harness`' "the archive tag line"
        need_line 'git checkout m1-probe-harness -- probes/harness' "the recover command"
        # The Gradle project marker, not any file under probes/harness (test 2b plants scratch fixtures there).
        [[ -e "$root/probes/harness/settings.gradle.kts" ]] && err "probes/harness/ is back in the tree (it's archived at tag m1-probe-harness)"
        for s in check-manifest-permissions.sh test-check-manifest-permissions.sh check-release-signing.sh; do
          [[ -x "$root/scripts/$s" ]] || err "scripts/$s is missing or not executable"
        done
        ;;
      m2wp2-p2)
        # M2 WP2: the soft-keyboard bridge probe. The section, its verdict, one table row per WBS
        # keystroke, and every call the table quotes must appear in the raw log.
        need_heading "M2 WP2: Soft-keyboard bridge \(Gboard, Pixel 8a\)"
        need_line '^\*\*Verdict:\*\* (design A works|fall back to B)\.' "the M2 WP2 verdict line (design A works | fall back to B)"
        tsect="$(sed -n '/^### Call-log table$/,/^### /p' "$notes")"
        [[ -n "$tsect" ]] || err "probes.md lacks the M2 WP2 call-log table"
        for k in 'letters' 'digits' 'symbols' 'space' 'Backspace with text' 'Backspace on an empty editor' \
                 'Enter' 'long-press alternate' 'emoji' 'glide' 'paste from the clipboard bar'; do
          printf '%s\n' "$tsect" | grep -E "^\| $k" >/dev/null || err "the M2 WP2 call-log table has no '$k' row"
        done
        mraw="$root/probes/m2wp2/calls-2026-12-09.log"
        if [[ -f "$mraw" ]]; then
          grep -qE '^# Gboard [0-9]' "$mraw" || err "probes/m2wp2/calls-2026-12-09.log lacks its '# Gboard <version>' header"
          # A quoted call is a code span that starts with a method name and an opening parenthesis.
          while IFS= read -r q; do
            grep -qF -- "IME $q" "$mraw" || err "the M2 WP2 table quotes '$q', which isn't in probes/m2wp2/calls-2026-12-09.log"
          done < <(printf '%s\n' "$tsect" | grep -oE '`[a-zA-Z]+\([^`]*\)`' | tr -d '`' | sort -u)
        else
          err "missing probes/m2wp2/calls-2026-12-09.log"
        fi
        need_line '^\*\*Operator \([0-9]{4}-[0-9]{2}-[0-9]{2}, WP2 verify-human\):\*\* (A|B)' "the operator's WP2 verdict decision line"
        # Driver safety (2026-12-09 incident: injected keystrokes reached a chat app that came to the front):
        # the pins (no text or key injection, no other app launched, every tap / touch-down guarded) are
        # scripts/check-adb-input-safety.sh's, which covers every script under scripts/ and probes/ that sends input.
        drv="$root/probes/m2wp2/drive-gboard.sh"
        [[ -f "$drv" ]] || err "missing probes/m2wp2/drive-gboard.sh"
        safety="$root/scripts/check-adb-input-safety.sh"
        if [[ -x "$safety" ]]; then
          # A pass is remembered under a hash of every script it reads (names and contents), since this check runs dozens of
          # times in the self-test; a failure never is.
          key="$( (cd "$root" && find scripts probes -type f -name '*.sh' -print0 | sort -z | xargs -0 shasum -a 256) | shasum -a 256 | cut -c1-16)"
          cache="${TMPDIR:-/tmp}/check-probes-safety-$key.ok"
          if [[ ! -e "$cache" ]]; then
            if sout="$("$safety" "$root")"; then : >"$cache"; else
              err "the input-safety pins fail: $(printf '%s' "$sout" | grep -v '^check-adb-input-safety' | tr '\n' ' ')"
            fi
          fi
        else
          err "scripts/check-adb-input-safety.sh is missing or not executable"
        fi
        ;;
      m4wp2-p2)
        # M4 WP2: the Pixel's recognizer. The section, the three WP5 choices and the silent verify-self
        # verdict; and every matrix row quoted in probes.md must equal the row score-all.sh recomputes
        # from the committed raw logs, so a figure can't drift from its evidence.
        need_heading "M4 WP2: the Pixel's recognizer \(2026-12-13\)"
        for k in recognizer capture biasing; do
          need_line "^\*\*Choice for WP5 — $k:\*\* " "the M4 WP2 'Choice for WP5 — $k' line"
        done
        need_line '^\*\*Silent verify-self for WP5:\*\* \*\*(yes|no)' "the M4 WP2 silent verify-self verdict"
        msect="$(sed -n "/^## M4 WP2: the Pixel's recognizer/,/^## /p" "$notes")"
        scorer="$root/probes/m4wp2/score-all.sh"
        if [[ -f "$scorer" && -d "$root/probes/m4wp2/results" ]]; then
          # Re-scoring takes ~2 s and this guard runs on every check (dozens of times in the self-test),
          # so the table is cached under a hash of everything it's computed from: any change to a raw
          # log, the scorers or the prompts re-scores.
          key="$(cat "$root"/probes/m4wp2/results/*.log "$scorer" "$root/probes/wp4/score-dictation.sh" \
            "$root/probes/wp4/assets/dictation-prompts.txt" 2>/dev/null | shasum -a 256 | cut -c1-16)"
          cache="${TMPDIR:-/tmp}/check-probes-m4wp2-$key.txt"
          if [[ -s "$cache" ]]; then
            fresh="$(cat "$cache")"
          else
            # Cached only when the scorer finished: half a table would read as "row doesn't match" on every later run.
            if fresh="$(bash "$scorer" "$root/probes/m4wp2/results" 2>/dev/null)" && [[ -n "$fresh" ]]; then
              printf '%s\n' "$fresh" >"$cache"
            else
              err "probes/m4wp2/score-all.sh failed"
            fi
          fi
          rows="$(printf '%s\n' "$msect" | grep -E '^\| [A-Za-z0-9]+-[A-Za-z0-9-]+ \| ' || true)"
          [[ -n "$rows" ]] || err "the M4 WP2 section has no matrix rows"
          while IFS= read -r row; do
            [[ -z "$row" ]] && continue
            grep -qxF -- "$row" <<<"$fresh" || err "M4 WP2 matrix row doesn't match the raw logs: ${row%% |*} |"
          done <<<"$rows"
          # The prose figures: score-all.sh prints each config's as "PROSE <config> <mean> <first>–<last> <median>".
          bullet="$(grep -F -- '- **Partials per prompt**' <<<"$msect")"
          while read -r _ cfg mean range median; do
            case "$cfg" in
              ondevice-seg-nobias) want="on-device **$mean**, first at $range ms (median $median ms)" ;;
              default-seg-nobias) want="default **$mean**, at $range ms (median $median ms)" ;;
              reed-ondevice-seg-nobias) want="With Reed: on-device $mean at $range ms" ;;
              reed-default-seg-nobias) want="; default $mean at $range ms" ;;
              *) continue ;;
            esac
            grep -qF -- "$want" <<<"$bullet" || err "M4 WP2's 'Partials per prompt' differs from the raw logs (want: $want)"
          done < <(grep '^PROSE ' <<<"$fresh")
        else
          err "missing probes/m4wp2/score-all.sh or probes/m4wp2/results/"
        fi
        ;;
      m5wp1-p5)
        # M5 WP1: the link probe's verdicts, which WP4/WP5/WP8 build on. The section, its six numbered
        # verdict lines (each a go), and the facts the link core depends on. The raw runs are gitignored
        # (they hold a listener key), so the figures are pinned by the recount at verify-self, not here.
        need_heading "M5 WP1: the link's network legs, Keystore TLS, Bonjour, the code scanner, zh-CN \(2026-12-18\)"
        wsect="$(sed -n "/^## M5 WP1: /,/^## /p" "$notes")"
        nv="$(grep -cE '^[1-6]\. \*\*[^*]+: go' <<<"$wsect" || true)"
        [[ "$nv" == 6 ]] || err "the M5 WP1 section has $nv go verdicts (want 6)"
        grep -qF '**The tailnet leg doesn'"'"'t**' <<<"$wsect" || err "the M5 WP1 verdicts lack 'the tailnet leg doesn't need ACCESS_LOCAL_NETWORK'"
        grep -qF '**`cmn-Hans-CN`**' <<<"$wsect" || err "the M5 WP1 verdicts lack the recognizer's Mandarin tag cmn-Hans-CN"
        grep -qF 'Bonjour first' <<<"$wsect" || err "the M5 WP1 verdicts lack the operator's Wi-Fi address order (Bonjour first)"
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
# A source that can't be read fails the check: an OK that skipped the device names would say more than it checked.
if bt="$(system_profiler SPBluetoothDataType -json 2>/dev/null)" && bt="$(jq -r '
    .SPBluetoothDataType[0]
    | ((.device_connected // []) + (.device_not_connected // []))[]
    | keys[]' <<<"$bt" 2>/dev/null)"; then
  while IFS= read -r n; do add "$n"; done <<<"$bt"
else
  err "can't read this Mac's Bluetooth device names (system_profiler or jq failed), so they weren't checked"
fi
if command -v tailscale >/dev/null 2>&1; then
  # This Mac's name, the tailnet's own suffix and every other machine on it.
  if ts="$(tailscale status --json 2>/dev/null)" && ts="$(jq -r '
      .Self.HostName, .MagicDNSSuffix, ((.Peer // {})[] | .HostName) | select(. != null and . != "")' <<<"$ts" 2>/dev/null)"; then
    while IFS= read -r n; do add "$n"; done <<<"$ts"
  else
    err "can't read the tailnet's names (is Tailscale running on this Mac?), so they weren't checked"
  fi
fi
# The serial number of any phone attached now. No phone (or no adb) is normal: nothing to add.
if command -v adb >/dev/null 2>&1; then
  while read -r n _; do add "$n"; done < <(adb devices 2>/dev/null </dev/null | sed 1d)
fi

if [[ -f "$allow" ]]; then
  filtered=()
  for n in "${names[@]+"${names[@]}"}"; do
    grep -qixF -- "$n" "$allow" || filtered+=("$n")
  done
  names=("${filtered[@]+"${filtered[@]}"}")
fi

# Everything that is, or would be, in git: tracked files, new files git doesn't ignore (docs, code, notes, WIP, inbox), and
# the commit messages. Gitignored files (build output, local.properties, raw captures) never enter git. Binary files are
# skipped (-I). Prints "file:line:text" for lines that hold a name.
needles="$(printf '%s\n' "${names[@]+"${names[@]}"}")"
suspects() {
  (cd "$root" && git ls-files -co --exclude-standard -z | xargs -0 grep -nHIiF -e "$needles" -- /dev/null 2>/dev/null | grep -vE '^(probes/\.hygiene-allow|LICENSE):')
  git -C "$root" log --format='%x01%h%n%B' 2>/dev/null |
    awk '/^\001/ { h = substr($0, 2); n = 0; next } { n++; print "commit " h ":" n ":" $0 }' | grep -iF -e "$needles"
  [[ ${#pushing[@]} -eq 0 ]] || pushed_lines | grep -iF -e "$needles"
}
# "commit <id> <file>:<line>:<text>" for each line the commits being pushed add; an annotated tag's own text too.
pushed_lines() {
  local r
  git -C "$root" log -p -m --no-color --no-ext-diff --format='%x01%h' "${pushing[@]}" --not --remotes 2>/dev/null | awk '
    /^\001/ { h = substr($0, 2); hdr = 1; next }
    /^diff --git / { hdr = 1; next }
    hdr && /^\+\+\+ / { f = substr($0, 7); next }
    /^@@ / { hdr = 0; split($3, a, ","); n = substr(a[1], 2) - 1; next }
    hdr { next }
    /^\+/ { n++; if (f != "probes/.hygiene-allow" && f != "LICENSE") print "commit " h " " f ":" n ":" substr($0, 2); next }
    /^ / { n++ }'
  for r in "${pushing[@]}"; do
    [[ "$(git -C "$root" cat-file -t "$r")" == tag ]] && git -C "$root" cat-file tag "$r" | awk -v r="${r:0:7}" '{ print "tag " r ":" NR ":" $0 }'
  done
}
for r in "${pushing[@]+"${pushing[@]}"}"; do
  git -C "$root" rev-parse -q --verify "$r^{commit}" >/dev/null || err "--pushing: '$r' isn't a commit here, so what it publishes wasn't checked"
done

hits=0
if ! git -C "$root" rev-parse --git-dir >/dev/null 2>&1; then
  err "$root is not a git repository, so the name scan has no file list"
elif [[ ${#names[@]} -gt 0 ]]; then
  while IFS= read -r loc; do
    [[ -z "$loc" ]] && continue
    echo "FAIL: a real machine/account/device name appears at $loc"
    hits=1
  # <placeholder> tokens are removed first: one like <mac-mini> is allowed even when it equals a generic host name.
  # Then the line TEXT is matched, not the path.
  # So is the owner in a GitHub link: it is public by being there.
  done < <(suspects | sed -E 's/<[^<>[:space:]]+>//g; s#github\.com/[A-Za-z0-9-]+/#github.com/#g' | NAMES="$needles" awk '
    BEGIN { n = split(tolower(ENVIRON["NAMES"]), needle, "\n") }
    {
      i = index($0, ":"); f = substr($0, 1, i - 1); rest = substr($0, i + 1)
      j = index(rest, ":"); l = substr(rest, 1, j - 1); text = tolower(substr(rest, j + 1))
      for (k = 1; k <= n; k++) if (needle[k] != "" && index(text, needle[k])) { print f ":" l; break }
    }')
fi
[[ $hits -eq 1 ]] && fail=1

echo "checked ${#names[@]} runtime names against every file git tracks or would track, and the commit messages${pushing[0]:+, and every line being pushed}"
[[ $fail -eq 0 ]] && echo "OK" || echo "check-probes: FAILED"
exit "$fail"
