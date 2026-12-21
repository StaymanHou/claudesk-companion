# Code-quality findings

Full bodies of findings auto-backlogged by `feature-review-quality`. Each feature gets a `# <feature> — <date>` section; `backlog.md` carries one pointer per feature. On resolve, delete the body here **and** its pointer stub in `backlog.md`, in the same commit as the `**Backlog resolved:**` CHANGELOG line.

# wp1-phone-bt-keyboard-probe — 2026-12-07

## SURFACE-2026-12-07-QUALITY-HYGIENE-SCAN-SCOPE
- **Source:** feature:review-quality (ship 1d84a88)
- **Severity:** MAJOR
- **Location:** probes/check-probes.sh:110-112
- **Summary:** The name-hygiene scan covers only `probes.md` and `probes/`; CLAUDE.md's convention also covers docs and commits. The WIP/archive and `backlog.md` (where raw `ioreg`/`bt-snapshot` output lands) and commit messages aren't scanned.
- **Why it matters:** WP3/WP4 will reuse this as "the hygiene guard"; a green OK overstates coverage.
- **Suggested action:** add `workflow-system/state/` (wip, archive, backlog*) to the targets, plus an optional `git log --format=%B` pass; extend `test-check-probes.sh`.
- **Priority:** medium
- **Status:** deferred — carry to next cycle (M1 closed 2026-12-09)

## SURFACE-2026-12-07-QUALITY-HYGIENE-FAIL-OPEN
- **Source:** feature:review-quality (ship 1d84a88)
- **Severity:** MINOR
- **Location:** probes/check-probes.sh:93-100
- **Summary:** If `jq` is missing or `system_profiler`/`tailscale` fails, the Bluetooth/Tailscale names silently drop out and the check still says OK.
- **Suggested action:** fail (or warn loudly) when a name source errors or returns nothing unexpectedly.
- **Priority:** low
- **Status:** deferred — carry to next cycle (M1 closed 2026-12-09)

## SURFACE-2026-12-07-QUALITY-HYGIENE-TAILSCALE-NAMES
- **Source:** feature:review-quality (ship 1d84a88)
- **Severity:** MINOR
- **Location:** probes/check-probes.sh:98-100
- **Summary:** Tailscale collects only `.Self.HostName`, not the tailnet/MagicDNS suffix or peer names.
- **Suggested action:** add `.MagicDNSSuffix` and peer `HostName`s before M7 relies on it.
- **Priority:** low
- **Status:** deferred — carry to next cycle (M1 closed 2026-12-09)

## SURFACE-2026-12-07-QUALITY-DIFF-CORPUS-SUBST-TAG
- **Source:** feature:review-quality (ship 1d84a88)
- **Severity:** MINOR
- **Location:** probes/wp1/diff-corpus.sh:48-55
- **Summary:** `substitution_like` considers only `replace` opcodes, so a line with a smart quote plus a doubled key is tagged `substitution?`; the case-flip rule isn't anchored to line start.
- **Suggested action:** tag only when every non-equal opcode is a known substitution pair (and case flips only at line/sentence start); add a self-test case. Fix before reusing it for M2 `KeyMapper`/`TypeResult` validation.
- **Priority:** low
- **Status:** deferred — carry to next cycle (M1 closed 2026-12-09)

## SURFACE-2026-12-07-QUALITY-CHECK-PROBES-USAGE-EXIT
- **Source:** feature:review-quality (ship 1d84a88)
- **Severity:** MINOR
- **Location:** probes/check-probes.sh:32
- **Summary:** `--complete` with no argument exits 1 (check failed) via `${2:?}` instead of 2 (usage).
- **Suggested action:** explicit arg check → exit 2; add to the self-test.
- **Priority:** low
- **Status:** deferred — carry to next cycle (M1 closed 2026-12-09)

## SURFACE-2026-12-07-QUALITY-BT-SNAPSHOT-MALFORMED-BASELINE
- **Source:** feature:review-quality (ship 1d84a88)
- **Severity:** MINOR
- **Location:** probes/wp1/bt-snapshot.sh:14-17,39
- **Summary:** A readable but malformed baseline makes `jq` fail inside a process substitution (not caught by `set -e`), so every device shows as new; a device without an address prints `XX:XX:XX:XX::`.
- **Suggested action:** validate the baseline with `jq -e` up front (exit 2); render a missing address as `(no address)`.
- **Priority:** low
- **Status:** deferred — carry to next cycle (M1 closed 2026-12-09)

# wp3-android-toolchain-and-harness — 2026-12-08

## SURFACE-2026-12-08-QUALITY-ADB-SERIAL-IN-WIP
- **Source:** feature:review-quality (ship df59a1f)
- **Severity:** MAJOR
- **Location:** WIP wp3-android-toolchain-and-harness (verify-self O4 and other evidence lines); commit df59a1f
- **Summary:** The test phone's real adb serial (a unique hardware identifier) was recorded verbatim. It was redacted to `<oneplus-serial>` in the WIP at finalize, but the ship commit df59a1f (local-only, never pushed) still contains it.
- **Why it matters:** the repo-hygiene convention (public-ready) bans device identifiers the same way it bans Bluetooth device names, and the hygiene scan doesn't cover the WIP (see SURFACE-2026-12-07-QUALITY-HYGIENE-SCAN-SCOPE).
- **Suggested action:** before any first push, rewrite or squash df59a1f (or accept it, since a phone serial is low-sensitivity). Widen the hygiene scan to the WIP/archive and add `adb get-serialno` to its runtime name sources.
- **Priority:** medium
- **Status:** deferred — carry to next cycle (M1 closed 2026-12-09)

## SURFACE-2026-12-08-QUALITY-HYGIENE-EXCLUDE-BY-NAME
- **Source:** feature:review-quality (ship df59a1f)
- **Severity:** MINOR
- **Location:** probes/check-probes.sh:147-149
- **Summary:** `--exclude-dir=build/.gradle/.kotlin` excludes by directory name, not by gitignore. A future tracked `build/` dir would be skipped silently, and the comment says "gitignored".
- **Suggested action:** build the corpus from `git ls-files -co --exclude-standard` (fold into SURFACE-2026-12-07-QUALITY-HYGIENE-SCAN-SCOPE).
- **Priority:** low
- **Status:** deferred — carry to next cycle (M1 closed 2026-12-09)

## SURFACE-2026-12-08-QUALITY-RUNTIMES-COLD-ENTRY
- **Source:** feature:review-quality (ship df59a1f)
- **Severity:** MINOR
- **Location:** runtimes.md:9
- **Summary:** The 144s "cold build" came from a first run that failed the AAR-metadata check after downloading everything, and the warm ~20s success isn't in History.
- **Suggested action:** add the 20s warm observation to History, label the 144s as cold-with-downloads (failed at AAR check), and re-measure a true cold build at M2 setup.
- **Priority:** low
- **Status:** deferred — carry to next cycle (M1 closed 2026-12-09)

# wp4-phone-platform-capabilities — 2026-12-08

## SURFACE-2026-12-08-QUALITY-SPEECH-FINISH-TIMEOUT-UNMARKED
- **Source:** feature:review-quality (ship 7720921)
- **Severity:** MINOR
- **Location:** (tag `m1-probe-harness`) probes/harness/app/src/main/java/com/claudesk/companion/probe/SpeechProbe.kt:111
- **Summary:** If the 4 s timeout after `next()` fires before the last segment's `onResults`, `finish(r, "none")` logs it exactly like a normal finish, so words lost that way score as recognizer deletions.
- **Why it matters:** the M3/M4 dictation reruns reuse this probe code (from tag `m1-probe-harness`, or ported into the product), and "dropped words" is the evidence behind never-auto-send.
- **Suggested action:** log `finishedBy=timeout|result` on the dictate line; carry the distinction into M4's continuous-capture code.
- **Priority:** low
- **Status:** deferred — carry to next cycle (M1 closed 2026-12-09)

## SURFACE-2026-12-08-QUALITY-CHECK-PROBES-WER-FORMAT-HELPER
- **Source:** feature:review-quality (ship 7720921)
- **Severity:** MINOR
- **Location:** probes/check-probes.sh:126, :146
- **Summary:** The scorer-to-percent conversion (`sed … wer=0\.([0-9])([0-9])([0-9]) … | sed 's/^0//'`) is duplicated and silently assumes WER < 1 and a three-digit "NN.N %" form in the doc.
- **Why it matters:** the M3/M4 reruns will add rows; a WER of 1.000 or a doc that writes "10 %" would mis-compare.
- **Suggested action:** one `wer_pct()` helper (awk `printf "%.1f"`), used by both checks, plus a self-test case for WER ≥ 1.
- **Priority:** low
- **Status:** deferred — carry to next cycle (M1 closed 2026-12-09)

# wp4b-pixel-8a-catch-up-probes — 2026-12-09

## SURFACE-2026-12-09-QUALITY-SITTING-LOG-HAND-TRANSCRIBED
- **Source:** feature:review-quality (ship 2eb97e5)
- **Severity:** MAJOR
- **Location:** probes/wp4b/biometric-sitting.sh:38,66; probes/wp4b/results-2026-12-09.log:26-45; probes/check-probes.sh (wp4b-p2 `# END` parse)
- **Summary:** The Phase 2 part of the raw log is a hand-written transcript. The driver prints `[HH:MM:SS] START/END …` to stdout and saves nothing, so the `# START` / `# after A:` / `# END` counter lines were typed in. `wp4b-p2` checks probes.md's `acceptCrypto` values against that typed `# END` line.
- **Why it matters:** the modality evidence (fingerprint vs face) is checked against text the agent wrote, not tool output. The driver is meant for re-runs (M3), but its output isn't in a form the checker reads.
- **Suggested action:** have the driver `tee` a machine-readable log (e.g. `probes/wp4b/sitting-<date>.log`: the PROBE lines plus `COUNTERS step=<A|B|C|D|END> fp=<n> face=<n>` lines) and make `wp4b-p2` parse that. The current hand-written transcript can stay as a note, with the counters cross-checked against the live `dumpsys` values recorded in verify-self.
- **Priority:** medium
- **Status:** deferred — carry to next cycle (M1 closed 2026-12-09)

## SURFACE-2026-12-09-QUALITY-SPEECH-SUPPORT-DESTROY-ON-FIRST-CALLBACK
- **Source:** feature:review-quality (ship 2eb97e5)
- **Severity:** MINOR
- **Location:** (tag `m1-probe-harness`) probes/harness/app/src/main/java/com/claudesk/companion/probe/SpeechProbe.kt:137,143
- **Summary:** `rec.destroy()` runs in every `checkRecognitionSupport` callback, including the default recognizer's leading `CANNOT_CHECK_SUPPORT` error, so the recognizer is destroyed before the real `ok` arrives, and then destroyed twice more.
- **Why it matters:** it's throwaway harness code, but it's the opposite of the lesson probes.md records ("accept the first `ok`, ignore the rest"). Copied into M4's `Dictation`, it would tear the recognizer down on the leading error.
- **Suggested action:** at M4 (`speech/Dictation`), take the first `ok` result, treat a leading error as provisional, and destroy once. Note it in M4 planning; don't fix the harness.
- **Priority:** low
- **Status:** deferred — carry to next cycle (M1 closed 2026-12-09)

## SURFACE-2026-12-09-QUALITY-SPEECH-QUOTE-NOT-VERBATIM
- **Source:** feature:review-quality (ship 2eb97e5)
- **Severity:** MINOR
- **Location:** workflow-system/product/probes.md (Pixel 8a catch-up → Speech, default recognizer); probes/check-probes.sh (wp4b-p1 speech-support match)
- **Summary:** the default-recognizer quote `enUS=installed installed=3 supported=34` drops `pending=0 online=0` and has no `…`, so the raw-log check neither matches nor skips it on purpose. The same goes for the backticked values in table cells.
- **Why it matters:** the "offline expected on both recognizers" claim rests partly on the line the guard doesn't check.
- **Suggested action:** quote the default line in full (`result=ok enUS=installed installed=3 pending=0 supported=34 online=0`) or mark it with `…`.
- **Priority:** low
- **Status:** deferred — carry to next cycle (M1 closed 2026-12-09)

## SURFACE-2026-12-09-QUALITY-WP4B-P2-GUARD-GAPS
- **Source:** feature:review-quality (ship 2eb97e5)
- **Severity:** MINOR
- **Location:** probes/check-probes.sh (wp4b-p2); probes/test-check-probes.sh (4g)
- **Summary:** a missing raw log is reported as "lacks the sitting's END counters line", not "missing file". The face pattern `→ $face` has no closing anchor (`→ 60` passes for 6), and no self-test covers a missing or changed `# END` line.
- **Why it matters:** small gaps in the guard's error messages and coverage.
- **Suggested action:** add a missing-file branch, anchor the face match (`→ $face[^0-9]`), and add a self-test case. Best folded into the QUALITY-SITTING-LOG-HAND-TRANSCRIBED fix.
- **Priority:** low
- **Status:** deferred — carry to next cycle (M1 closed 2026-12-09)

# m2-wp1-app-scaffold — 2026-12-09

## SURFACE-2026-12-09-QUALITY-GATE-SKIPS-GUARD-SELFTESTS
- **Source:** feature:review-quality (ship 24ed201)
- **Severity:** MAJOR
- **Location:** scripts/verify-auto.sh:15-18; probes/test-check-probes.sh:174-175
- **Summary:** The gate doesn't run the self-tests for its own guards: `test-verify-auto.sh`, `test-check-ui-safe-area.sh` and `test-check-manifest-permissions.sh` run only as cases inside the M1 probe self-test runner, `probes/test-check-probes.sh`.
- **Why it matters:** CLAUDE.md says `verify-auto.sh` is the gate and is the one command to run, so the checks that would notice the gate being weakened (e.g. the guard call dropped) never run day to day.
- **Suggested action:** Add a `scripts/` self-test step to `verify-auto.sh` (they are file-only and fast), or give them a documented entry point outside `probes/`.
- **Priority:** medium
- **Status:** pending

## SURFACE-2026-12-09-QUALITY-SAFE-AREA-SIDE-INSETS
- **Source:** feature:review-quality (ship 24ed201)
- **Severity:** MINOR
- **Location:** scripts/check-ui-safe-area.sh:58-64, :78
- **Summary:** Only top and bottom insets are kept; left/right insets (a cutout or nav bar on the side in landscape, the side gesture zones) and the dump's `rotation` are ignored, and left/right are checked against the screen edges only.
- **Why it matters:** In landscape a control under a side cutout passes with OK; the trackpoint WP may use landscape.
- **Suggested action:** Collect side-hinted frames (`sideHint=LEFT/RIGHT`) for cutout/navigationBars too, and test a landscape fixture. **Also (seen at WP1 verify-self):** Compose's selectable/toggleable controls report `clickable="false"` in a uiautomator dump (the mode switcher's SegmentedButton is a RadioButton with clickable=false), so an unlabelled toggle (e.g. an icon-only sticky modifier key in WP4) would be skipped. Also count `checkable="true"` / `selected` nodes.
- **Priority:** low
- **Status:** pending

## SURFACE-2026-12-09-QUALITY-SAFE-AREA-EXIT-CONTRACT
- **Source:** feature:review-quality (ship 24ed201)
- **Severity:** MINOR
- **Location:** scripts/check-ui-safe-area.sh:26, :53, :78
- **Summary:** A node without `bounds` makes `box()` return None and crashes Python (exit 1 = 'layout fail' instead of 2); with several adb devices and no `ANDROID_SERIAL`, stderr is suppressed and it says 'adb: no device'.
- **Why it matters:** The script's value is a clear diagnosis; several devices is a documented real setup (CLAUDE.md).
- **Suggested action:** Skip nodes without bounds (or exit 2); check `adb get-state` and report 'more than one device: set ANDROID_SERIAL'.
- **Priority:** low
- **Status:** pending

## SURFACE-2026-12-09-QUALITY-MODE-FROMNAME-UNUSED
- **Source:** feature:review-quality (ship 24ed201)
- **Severity:** MINOR
- **Location:** app/src/main/java/com/claudesk/companion/ui/Mode.kt:17
- **Summary:** `Mode.fromName` has no production caller; `CompanionApp` saves the enum via `rememberSaveable`, and only `ModeTest` calls it.
- **Why it matters:** A speculative hook for the DataStore 'last mode' setting, whose fallback may need reshaping when the setting arrives.
- **Suggested action:** Wire it when the 'last mode' DataStore setting lands (WP3 or later), or drop it until then.
- **Priority:** low
- **Status:** pending

# m2-wp2-ime-bridge-probe — 2026-12-09

## SURFACE-2026-12-09-QUALITY-PROBE-HOOKS-IN-MAIN
- **Source:** feature:review-quality (ship 646a112)
- **Severity:** MINOR
- **Location:** ProbeClip.kt:23, ui/keyboard/KeyboardMode.kt:47
- **Summary:** The probe hook and debug switches live in `src/main`, gated by a runtime `FLAG_DEBUGGABLE` check duplicated in two places, rather than in a `src/debug` source set or behind `BuildConfig.DEBUG`.
- **Why it matters:** Release ships a dead hook, and the check is copy-pasted; a debug source set fits the security-minimal posture.
- **Suggested action:** Move ProbeClip (and any surviving probe UI) to `src/debug`, or one shared `isDebuggable()` helper.
- **Priority:** low
- **Status:** pending

# m2-wp3-hidservice — 2026-12-11

## SURFACE-2026-12-11-QUALITY-HOSTPOLICY-PAIRING-REMEMBERED-ADDRESS
- **Source:** feature:review-quality (ship 6ef70a4)
- **Severity:** MAJOR
- **Location:** hid/HostPolicy.kt:29; hid/HidService.kt:465-485
- **Summary:** During a pairing window, `pairing && connected && isComputer -> Adopt` doesn't check whether the connecting host is already the remembered Mac. If the old Mac reconnects within the 120 s, it uses up the window and shows "Paired with the Mac.", and the new Mac is then rejected. `onConnected` also replaces `host` without disconnecting a previously connected host.
- **Why it matters:** A behavioural gap in Pair a Mac when switching Macs; HostPolicyTest doesn't cover it.
- **Suggested action:** Accept (don't consume the window) when the address is the remembered one; disconnect any earlier host when adopting a new one; add the test cases.
- **Priority:** medium
- **Status:** pending

## SURFACE-2026-12-11-QUALITY-LINKCONTROLLER-TIMEOUT-SNAPSHOT
- **Source:** feature:review-quality (ship 6ef70a4)
- **Severity:** MINOR
- **Location:** hid/LinkController.kt:82-86,120
- **Summary:** `requestConnect` schedules the final tick from the timeout read at the start, but `onTick` reads `timeoutMs()` again; raising the setting mid-connect leaves the link stuck in Connecting.
- **Why it matters:** Latent: no UI changes that setting yet.
- **Suggested action:** Store the timeout at the start of the connect.
- **Priority:** low
- **Status:** pending

## SURFACE-2026-12-11-QUALITY-STRIPVIEW-NOTICE-STRING-MATCH
- **Source:** feature:review-quality (ship 6ef70a4)
- **Severity:** MINOR
- **Location:** ui/StripView.kt:36; hid/HidHub.kt:18-21,141-145
- **Summary:** `stripView` chooses Reconnect by comparing the notice text to `HidHub.CONNECT_FAILED`.
- **Why it matters:** Changing the wording would silently remove the button.
- **Suggested action:** A typed notice enum, with its text taken from a label (as `HidState.label()` does).
- **Priority:** low
- **Status:** pending

# m2-wp4-keyboard-mode — 2026-12-11

## SURFACE-2026-12-11-QUALITY-LAUNCH-KDOC-INTERLEAVE
- **Source:** feature:review-quality (ship 35d909d)
- **Severity:** MINOR
- **Location:** ui/keyboard/Modifiers.kt:149
- **Summary:** The `LaunchClaudesk` KDoc says "one run of queue items, so nothing else interleaves", but since WP4 P1.1 each item is its own HID-thread message: Bluetooth callbacks or a link drop can run between ⌘Space, the letters and Return.
- **Why it matters:** A reader may rely on stronger atomicity than the queue gives.
- **Suggested action:** Reword the KDoc (main-thread sends don't interleave; a link drop mid-run refuses the rest).
- **Priority:** low
- **Status:** pending

## SURFACE-2026-12-11-QUALITY-ENQUEUE-PARTIAL-NOTICE
- **Source:** feature:review-quality (ship 35d909d)
- **Severity:** MINOR
- **Location:** hid/HidService.kt:173
- **Summary:** `items.all { handler.post {…} }` stops at the first failed post; if the HID thread quits mid-batch, earlier items were taken, but `HidHub.send` shows NOT_RUNNING ("nothing sent").
- **Why it matters:** A rare inaccurate notice.
- **Suggested action:** Return how many items were taken, or word the notice for a partial send.
- **Priority:** low
- **Status:** pending

## SURFACE-2026-12-11-QUALITY-IMETRANSLATOR-LIFETIME-KDOC
- **Source:** feature:review-quality (ship 35d909d)
- **Severity:** MINOR
- **Location:** ui/keyboard/ImeTranslator.kt:34
- **Summary:** The KDoc says "one instance per text input session", but `HidImeSink` keeps one translator for the screen's lifetime; it's correct only because SessionStart/SessionEnd reset `composing`.
- **Why it matters:** The documented lifetime doesn't match the real one.
- **Suggested action:** Say it is reset at session boundaries.
- **Priority:** low
- **Status:** pending

## SURFACE-2026-12-11-QUALITY-SETSTATEIFNOSERVICE-PUBLIC
- **Source:** feature:review-quality (ship 35d909d)
- **Severity:** MINOR
- **Location:** hid/HidHub.kt:183
- **Summary:** `setStateIfNoService` is public while the hub's other state mutators are `internal`.
- **Why it matters:** A wider API than needed.
- **Suggested action:** Make it `internal` (MainActivity is in the same module).
- **Priority:** low
- **Status:** pending

## SURFACE-2026-12-11-QUALITY-MOD-DESCRIPTION-CONSTANTS
- **Source:** feature:review-quality (ship 35d909d)
- **Severity:** MINOR
- **Location:** ui/keyboard/ModifierRow.kt:81
- **Summary:** Content descriptions come from `state.name.lowercase()` ("⌘ off/armed/locked"), and `check-adb-input-safety.sh` HID_LABELS and `drive-keyboard.sh` match those exact strings; renaming an enum constant would silently break both.
- **Why it matters:** Hidden coupling between Kotlin enum names and shell pins.
- **Suggested action:** Explicit description constants, like `DRY_RUN_BANNER`, and one source for `check-adb-input-safety.sh`'s HID_LABELS. While there, give the row keys unambiguous descriptions (e.g. "Esc key", "Left arrow key") and add them to HID_LABELS. The WP4 refactor added all four modifiers × three states, but left the bare row-key words out because they would match unrelated scripts (the remainder of review MAJOR "HID_LABELS coverage").
- **Priority:** low
- **Status:** pending

## SURFACE-2026-12-11-QUALITY-KEYMAPPERTEST-RELATIVE-PATHS
- **Source:** feature:review-quality (ship 35d909d)
- **Severity:** MINOR
- **Location:** test KeyMapperTest.kt:103,170
- **Summary:** The unit test reads `../probes/m2wp4/us-option-layer.tsv` and writes `build/keymap/keymap.tsv` relative to Gradle's working directory.
- **Why it matters:** Implicit coupling to the working directory, and a side-effect artifact.
- **Suggested action:** A system property set in app/build.gradle.kts, or a comment stating the contract.
- **Priority:** low
- **Status:** pending

# m2-wp5-trackpoint — 2026-12-12

## SURFACE-2026-12-12-QUALITY-TRACKPOINT-NAMES-REMAIN
- **Source:** feature:review-quality (ship 219ba33)
- **Severity:** MINOR
- **Location:** pointer/PointerController.kt:10, hid/PointerSink.kt:6, scripts/test-check-adb-input-safety.sh:108, scripts/check-ui-safe-area.sh:5
- **Summary:** Names and comments from the rejected trackpoint remain: "The trackpoint's gestures", the method `push`, "a nub push", the fixture `probes/x/nub.sh`, "trackpoint WPs".
- **Why it matters:** Readers will look for a nub that no longer exists.
- **Suggested action:** Rename (`push` → `track` or `move`) and fix the comments.
- **Priority:** low
- **Status:** pending

## SURFACE-2026-12-12-QUALITY-SPEED-MODE-RESTORE
- **Source:** feature:review-quality (ship 219ba33)
- **Severity:** MINOR
- **Location:** probes/m2wp5/drive-pointer.sh:22 (speedrun)
- **Summary:** The `speed` mode says the pointer speed is "restored at the end", but it resets to 1.00× rather than the previous value, and only on the success path; an early `return` leaves 0.25× or 4× saved (the EXIT trap only turns the dry run off).
- **Why it matters:** A failed check quietly leaves the operator's trackpad at an extreme speed.
- **Suggested action:** Read the panel's value first and restore it from the EXIT trap, or correct the comment.
- **Priority:** low
- **Status:** pending

## SURFACE-2026-12-12-QUALITY-TOUCH-STREAM-DUPLICATION
- **Source:** feature:review-quality (ship 219ba33)
- **Severity:** MINOR
- **Location:** scripts/lib-adb-guard.sh:103 (dry_drag), scripts/lib-mac-focus.sh:87 (hid_move); drive-pointer.sh dp offsets ×3
- **Summary:** `dry_drag` and `hid_move` repeat the argument check, pause calculation and interpolated MOVE loop; drive-pointer.sh computes the density offset in three places.
- **Why it matters:** A later fix to the touch stream (e.g. adb per-call latency) has to be made twice.
- **Suggested action:** A shared post-guard helper, with the rule-5 pin taught about it; one `dp()` helper in the driver.
- **Priority:** low
- **Status:** pending

# m3-wp2-password-vault-core — 2026-12-12

## SURFACE-2026-12-12-QUALITY-VAULT-NEWER-BY-MTIME
- **Source:** feature:review-quality (ship 7b897e8)
- **Severity:** MINOR
- **Location:** app/src/main/java/com/claudesk/companion/secrets/PasswordVault.kt:68
- **Summary:** "Newer blob wins" uses file mtimes: equal times keep slot A (maybe the older one), and a phone clock change can flip the order. Crash recovery only; worst case the old password survives.
- **Suggested action:** a generation counter in the blob header (a v2 format) makes the choice deterministic.
- **Priority:** low
- **Status:** pending

## SURFACE-2026-12-12-QUALITY-VAULT-TEST-REOPEN-IDIOM
- **Source:** feature:review-quality (ship 7b897e8)
- **Severity:** MINOR
- **Location:** app/src/test/java/com/claudesk/companion/secrets/PasswordVaultTest.kt:198
- **Summary:** `vault().let { keys.aliases() }` hides that building a new vault runs the cleanup.
- **Suggested action:** a named local, e.g. `vault() // reopen runs refresh`.
- **Priority:** low
- **Status:** pending

# m3-wp3-biometric-prompt-and-sheet — 2026-12-12

## SURFACE-2026-12-12-QUALITY-VAULTKEY-GENERATE-BROAD-NO-BIOMETRIC
- **Source:** feature:review-quality (ship e90ee31)
- **Severity:** MINOR
- **Location:** app/src/main/java/com/claudesk/companion/secrets/VaultKey.kt:44-48
- **Summary:** `generate` maps every `InvalidAlgorithmParameterException` and `IllegalStateException` to `NO_BIOMETRIC` (or `DEVICE_LOCKED`), bypassing `KeystoreFailures.classify`.
- **Why it matters:** Other parameter or state failures tell the operator to "Set up a fingerprint or face first", and the classification is split between two places.
- **Suggested action:** Route these through `classify` with a no-biometric predicate (e.g. `BiometricManager.canAuthenticate`) so `NO_BIOMETRIC` is reported only when it is true.
- **Priority:** low
- **Status:** pending

## SURFACE-2026-12-12-QUALITY-INVALIDATED-COPY-TOO-NARROW
- **Source:** feature:review-quality (ship e90ee31)
- **Severity:** MINOR
- **Location:** app/src/main/java/com/claudesk/companion/ui/password/PasswordSheetModel.kt:21,31
- **Summary:** "Enrollment changed: set again" also shows for a key that is gone (screen lock removed), an unreadable blob, and a partly failed Delete (`clear()` → `refresh()` → `invalidate()`).
- **Why it matters:** The state line misleads the operator in those cases.
- **Suggested action:** Use neutral copy ("Can't be read any more: set it again"), or carry a cause on `Invalidated`.
- **Priority:** low
- **Status:** pending

## SURFACE-2026-12-12-QUALITY-GATE-NO-CRYPTO-DOUBLE-MEANING
- **Source:** feature:review-quality (ship e90ee31)
- **Severity:** MINOR
- **Location:** app/src/main/java/com/claudesk/companion/secrets/BiometricGate.kt:38,60,63
- **Summary:** `NO_CRYPTO = -1` stands for both a success with no cipher and an error with no code, and both show as "error -1".
- **Why it matters:** The two causes can't be told apart in logcat.
- **Suggested action:** Use two distinct sentinels, or a distinct `PromptOutcome`.
- **Priority:** low
- **Status:** pending

## SURFACE-2026-12-12-QUALITY-DRIVE-SHEET-RUNAS-FAILURE-PASSES
- **Source:** feature:review-quality (ship e90ee31)
- **Severity:** MINOR
- **Location:** probes/m3wp3/drive-sheet.sh:208-209
- **Summary:** The no-blob check reports `ok` whenever the `run-as … ls` output lacks `vault-`, including when `run-as` itself fails.
- **Why it matters:** An environment failure reads as a pass.
- **Suggested action:** Check `run-as`'s exit code, or that `no_backup/` is listed.
- **Priority:** low
- **Status:** pending

# m3-wp4-unlock-key — 2026-12-12

## SURFACE-2026-12-12-QUALITY-PROMPTFLOW-DEAD-COMPLETING-FIELD
- **Source:** feature:review-quality (ship 694c032)
- **Severity:** MINOR
- **Location:** app/src/main/java/com/claudesk/companion/secrets/PromptFlow.kt:106
- **Summary:** `Run.completing` is set in `complete()` and never read; `dispose()` relies on `run !== r`.
- **Why it matters:** A reader looks for the branch that uses it.
- **Suggested action:** Delete the field (keep the comment's reasoning).
- **Priority:** low
- **Status:** pending

## SURFACE-2026-12-12-QUALITY-GATEPORT-NULL-GATE-SILENT
- **Source:** feature:review-quality (ship 694c032)
- **Severity:** MINOR
- **Location:** app/src/main/java/com/claudesk/companion/secrets/BiometricGate.kt:94
- **Summary:** `GatePort.launch` does nothing when `gate` is null, so the run stays busy holding its session (and a Set's password copy) until dispose; WP3's code zeroed and cleared busy in that case.
- **Why it matters:** Unreachable today (the `SideEffect` sets the gate before any tap), but if it happens it is a silent stuck state.
- **Suggested action:** Log it and end the run (e.g. return false from `launch` and let `PromptFlow` finish the run).
- **Priority:** low
- **Status:** pending

## SURFACE-2026-12-12-QUALITY-DEADLINE-MESSAGE-WRONG-IF-LATE
- **Source:** feature:review-quality (ship 694c032)
- **Severity:** MINOR
- **Location:** app/src/main/java/com/claudesk/companion/hid/HidHub.kt:175
- **Summary:** A deadline expiry on a secret whose HID thread is merely late reports "Keyboard service not running" and unblocks input while the run may still send the rest as zeroed (usage 0) reports.
- **Why it matters:** Rare (deadline size × 200 ms + 10 s vs ~size × 64 ms real), but the strip message would be wrong.
- **Suggested action:** A distinct result/message for the deadline (e.g. `TimedOut`), or have the HID thread skip a secret already finished.
- **Priority:** low
- **Status:** pending

## SURFACE-2026-12-12-QUALITY-PACKEDPRINTABLE-ALLOCATES-KEY
- **Source:** feature:review-quality (ship 694c032)
- **Severity:** MINOR
- **Location:** app/src/main/java/com/claudesk/companion/hid/KeyMapper.kt:51
- **Summary:** `packedPrintable` goes through `ascii(c)`, allocating an un-zeroable `HidItem.Key` per password character.
- **Why it matters:** Small next to the JVM's own copies, but inconsistent with the zeroing care elsewhere.
- **Suggested action:** A non-allocating lookup straight to the packed Int.
- **Priority:** low
- **Status:** pending

## SURFACE-2026-12-12-QUALITY-UNLOCKKEYMODEL-FILE-AND-TEST-PLACEMENT
- **Source:** feature:review-quality (ship 694c032)
- **Severity:** MINOR
- **Location:** app/src/main/java/com/claudesk/companion/ui/keyboard/UnlockKey.kt:49
- **Summary:** The pure `UnlockKeyModel` lives in the composable's file and is tested from `unlock/UnlockFlowTest.kt`, unlike WP3's `PasswordSheetModel.kt` + its own test.
- **Why it matters:** Harder to find; the test layout no longer mirrors the source.
- **Suggested action:** Move it to `ui/keyboard/UnlockKeyModel.kt` with `UnlockKeyModelTest` beside it.
- **Priority:** low
- **Status:** pending

## SURFACE-2026-12-12-QUALITY-PROMPTFLOW-WIRING-DUPLICATED
- **Source:** feature:review-quality (ship 694c032)
- **Severity:** MINOR
- **Location:** UnlockKey.kt:161; MacPasswordSheet.kt:89
- **Summary:** `GatePort` + `PromptFlow` + `rememberBiometricGate` + `SideEffect { port.gate = gate }` + dispose on leave is copied in both composables.
- **Why it matters:** The ordering and the dispose are easy to get wrong on a third screen.
- **Suggested action:** A `rememberPromptFlow(...)` helper.
- **Priority:** low
- **Status:** pending

## SURFACE-2026-12-12-QUALITY-HIDHUBTEST-RESET-LEAVES-SECRET-IN-FLIGHT
- **Source:** feature:review-quality (ship 694c032)
- **Severity:** MINOR
- **Location:** app/src/test/java/com/claudesk/companion/hid/HidHubTest.kt:41
- **Summary:** `reset()` doesn't clear `secretInFlight`; each secret test finishes its own secret.
- **Why it matters:** If one fails before that, later tests see refused input and fail confusingly (the clock never expires it).
- **Suggested action:** An internal reset hook for tests (or advance the clock past the deadline in `reset()`).
- **Priority:** low
- **Status:** pending

# m3-wp5-acceptance — 2026-12-13

## SURFACE-2026-12-13-QUALITY-SENDREPORT-FALSE-OVERSTATES-DROP
- **Source:** feature:review-quality (ship 478632e)
- **Severity:** MINOR
- **Location:** app/src/main/java/com/claudesk/companion/hid/SecretRun.kt:31; workflow-system/product/arch.md (Unlocker → "What stops a dropped run")
- **Summary:** "A drop shows up as `sendReport` returning false" overstates it: `sendReport` returns false only once the stack has marked the device disconnected, so reports sent during the supervision window return true and are lost. `Typed(N)` means handed to the stack, not received by the Mac.
- **Why it matters:** The real backstop for a silent mid-run loss is the operator's dot count; a reader may treat `Typed` as delivery proof.
- **Suggested action:** Add "once the stack has noticed the drop" and a note that `Typed` isn't delivery proof.
- **Priority:** low
- **Status:** pending

## SURFACE-2026-12-13-QUALITY-SECRETLINK-NULL-BRANCH-SILENT
- **Source:** feature:review-quality (ship 478632e)
- **Severity:** MINOR
- **Location:** app/src/main/java/com/claudesk/companion/hid/HidService.kt:583
- **Summary:** `secretLink.send` returns false on a null `hid`/`host` with no log, `dropLink()` or notice, unlike the `sendReport`-failure path below it and `sendItem`'s commented defensive branch.
- **Why it matters:** Unreachable under the dispatch invariant, but nothing says so; a broken invariant would be invisible.
- **Suggested action:** A "Defensive: unreachable" comment, or route it through the same drop handling.
- **Priority:** low
- **Status:** pending

## SURFACE-2026-12-13-QUALITY-SECRETRUN-DROP-TESTS-OVERLAP
- **Source:** feature:review-quality (ship 478632e)
- **Severity:** MINOR
- **Location:** app/src/test/java/com/claudesk/companion/hid/SecretRunTest.kt:94
- **Summary:** The new drop test and `a failed press stops before counting that key` cover the same branch; only the event-sequence assertion differs.
- **Why it matters:** Two tests for one branch.
- **Suggested action:** Fold the event-sequence assertion into one test, or rename to show the distinction.
- **Priority:** low
- **Status:** pending

## SURFACE-2026-12-13-QUALITY-NOTIFICATION-TITLE-NOT-APP-NAME
- **Source:** feature:review-quality (ship 478632e)
- **Severity:** MINOR
- **Location:** app/src/main/java/com/claudesk/companion/hid/HidService.kt:291
- **Summary:** The foreground notification title is hardcoded "Claudesk Companion", so the "Companion DEBUG" label stops at the launcher and both apps look alike in the notification shade (where Disconnect lives).
- **Why it matters:** The label exists so the operator can tell the apps apart and run one HID service at a time.
- **Suggested action:** Use `getString(R.string.app_name)` for the title.
- **Priority:** low
- **Status:** pending

# m4-wp2-recognizer-probe — 2026-12-13

## SURFACE-2026-12-13-QUALITY-PROBE-FAIL-NO-START-LINE
- **Source:** feature:review-quality (ship 63b5b13)
- **Severity:** MINOR
- **Location:** app/src/debug/java/com/claudesk/companion/debugprobe/SpeechProbe.kt:163-166
- **Summary:** `fail()` (`no-mic-permission`, `ondevice-unavailable`) logs `done=0/0` but no `start=` line, so `run-probe.sh` exits 4 with "the probe never started".
- **Why it matters:** It hides the real setup failure.
- **Suggested action:** Log the `start=` line before the precondition checks, or have the driver also match `err=` on the run's label.
- **Priority:** low
- **Status:** pending

## SURFACE-2026-12-13-QUALITY-CAPS-DESTROY-CANCELLED
- **Source:** feature:review-quality (ship 63b5b13)
- **Severity:** MINOR
- **Location:** app/src/debug/java/com/claudesk/companion/debugprobe/SpeechProbe.kt:136,157
- **Summary:** `support()` schedules `rec.destroy()` 5 s later on `main`; a dictate within 5 s calls `stop()` → `removeCallbacksAndMessages(null)`, which cancels it, and both caps recognizers leak.
- **Why it matters:** It contradicts the file's "destroyed on every path" claim.
- **Suggested action:** Keep the caps recognizers in a list and destroy them in `stop()`, or post the destroy on a separate handler.
- **Priority:** low
- **Status:** pending

## SURFACE-2026-12-13-QUALITY-SCORE-ALL-KEYERROR
- **Source:** feature:review-quality (ship 63b5b13)
- **Severity:** MINOR
- **Location:** probes/m4wp2/score-all.sh:41-49
- **Summary:** The embedded Python indexes `segments`/`partials`/`audioMs`/`firstPartialMs` without a default; an error line that matches `idx=` but lacks them (`no-audio-file`) raises `KeyError`, and `set -e` kills the scorer and the `m4wp2-p2` guard.
- **Why it matters:** Fragile parsing of a line shape the probe itself emits.
- **Suggested action:** Use `.get(...)` with defaults and count such lines as errors.
- **Priority:** low
- **Status:** pending

## SURFACE-2026-12-13-QUALITY-M4WP2-GUARD-CACHE-AND-REGEX
- **Source:** feature:review-quality (ship 63b5b13)
- **Severity:** MINOR
- **Location:** probes/check-probes.sh:297-299
- **Summary:** If the scorer fails after printing part of the table, the partial output is still cached under the content key, so later runs report "row doesn't match" instead of "score-all.sh failed". The row regex `^\| [a-z]+-[a-z-]+ \| ` skips labels with digits or capitals.
- **Why it matters:** A misleading diagnostic, and coverage can quietly shrink with new labels.
- **Suggested action:** Cache only on scorer success; widen the regex to `[A-Za-z0-9-]+`.
- **Priority:** low
- **Status:** pending

## SURFACE-2026-12-13-QUALITY-M4WP2-PROSE-FIGURES-UNGUARDED
- **Source:** feature:review-quality (ship 63b5b13)
- **Severity:** MINOR
- **Location:** workflow-system/product/probes.md §M4 WP2 (the "Partials per prompt" bullet)
- **Summary:** The prose figures (192/160 partials per prompt, the first-partial ranges and medians, "70 prompt runs") aren't covered by the row-equality guard.
- **Why it matters:** They can drift from the logs unnoticed.
- **Suggested action:** Add a partials-per-prompt column to `score-all.sh`'s table (guarded) and cut the prose to a pointer, or accept as is.
- **Priority:** low
- **Status:** pending

# m4-wp3-companion-keys — 2026-12-16

## SURFACE-2026-12-16-QUALITY-POPUPS-RESTORE-TRAP-ORDER
- **Source:** feature:review-quality (ship 246a76d)
- **Severity:** MINOR
- **Location:** scripts/lib-adb-guard.sh:54-80 (`_popups_hold` / `_popups_release`)
- **Summary:** The heads-up pop-up restore is chained by `eval`-ing `trap -p EXIT`, and re-chained only on the next `guard` call. A driver that sets its own EXIT trap after its last `guard` overwrites the restore. Latent: every current driver sets its trap first.
- **Why it matters:** the failure is silent and changes a global phone setting (heads-up notifications stay off); the self-test doesn't cover "trap set after the final guard".
- **Suggested action:** restore from the lib's own trap helper that drivers call instead of `trap … EXIT`, or have the self-test pin "trap set after the last guard" as a refused shape.
- **Priority:** low

## SURFACE-2026-12-16-QUALITY-SENDOUTCOME-SENT-TEST-ONLY
- **Source:** feature:review-quality (ship 246a76d)
- **Severity:** MINOR
- **Location:** app/src/main/java/com/claudesk/companion/hid/HidHub.kt:379
- **Summary:** `SendOutcome.sent` is used only by `HidHubTest`; production (`HidClaudeskActions.sendOrNot`) maps each outcome explicitly.
- **Why it matters:** a second definition of "sent" that can drift from `Press.sent`.
- **Suggested action:** drop it and assert the outcome directly in `HidHubTest`, or use it in `sendOrNot`.
- **Priority:** low

## SURFACE-2026-12-16-QUALITY-COMPANION-TUNING-LOCATION
- **Source:** feature:review-quality (ship 246a76d)
- **Severity:** MINOR
- **Location:** app/src/main/java/com/claudesk/companion/companion/SendSwipe.kt:65
- **Summary:** `CompanionTuning` (mode-wide tuning, incl. the `SCROLL_STRIP` switch and the strip inset) lives in the swipe file.
- **Why it matters:** hard to find; someone looking for the strip's on/off switch (M5) won't look in `SendSwipe.kt`.
- **Suggested action:** move it to its own `CompanionTuning.kt` when M5 touches the strip.
- **Priority:** low

# m4-wp4-text-run — 2026-12-16

## SURFACE-2026-12-16-QUALITY-RUN-END-NOTICE-BY-PREFIX
- **Source:** feature:review-quality (ship 0b5d015)
- **Severity:** MINOR
- **Location:** app/src/main/java/com/claudesk/companion/hid/HidHub.kt (`isRunEndNotice`), ui/StripView.kt (the Off branch)
- **Summary:** The strip's Off state keeps a text run's stop or drop notice by matching its wording (prefix "Stopped after " / "Link dropped after "), so the Off-state rule depends on the text of two messages.
- **Why it matters:** rewording either notice silently changes what the Off state keeps (StripViewTest builds its inputs from the same helpers, so it wouldn't catch it).
- **Suggested action:** give the hub a typed notice (e.g. a `Notice(text, kind)`), or have the strip compare against the hub's stored `runEndNotice`, when WP5 touches the strip or the notices.
- **Priority:** low

# m4-wp5-dictation — 2026-12-16

## SURFACE-2026-12-16-QUALITY-DEBUG-HOOKS-IN-MAIN
- **Source:** feature:review-quality (ship 154d1c3)
- **Severity:** MINOR
- **Location:** app/src/main/java/com/claudesk/companion/hid/HidHub.kt (`debugDropNextTextRun`, `droppingLink`), companion/Dictation.kt (`DictationHub.audioOverride`)
- **Summary:** Two more debug-only switches live as public mutable vars in the main source set (only `src/debug` writes them; release has no writer), following the existing `debugDryRun` / `debugFakePairedMac` pattern.
- **Why it matters:** each one erodes the "debug extras go in src/debug" rule a little; a release-build writer could appear by accident.
- **Suggested action:** gather the debug switches into one `internal` debug-hook object whose setters only `src/debug` calls (or a build-config-gated holder), across HidHub and DictationHub at once.
- **Priority:** low

# m4-wp7-plain-text-field — 2026-12-17

## SURFACE-2026-12-17-QUALITY-IME-OVERRIDE-LIFETIME-DOC
- **Source:** feature:review-quality (ship 04aedea)
- **Severity:** MINOR
- **Location:** app/src/main/java/com/claudesk/companion/ui/keyboard/EditorFlags.kt:36-43, app/src/debug/java/com/claudesk/companion/CompanionDebugExtras.kt:30-32
- **Summary:** The KDocs say the `imeInputType`/`imeOptions` override applies to "the next text input session"; it persists for every session until the process dies or a negative value resets it (`relaunch` keeps the process).
- **Why it matters:** a forgotten probe override silently changes the debug app's flags (check-ime-bridge would at least name it).
- **Suggested action:** say "until reset with a negative value or the process restarts".
- **Priority:** low

## SURFACE-2026-12-17-QUALITY-SESSIONSTART-FIXTURE-MIXED-FLAGS
- **Source:** feature:review-quality (ship 04aedea)
- **Severity:** MINOR
- **Location:** app/src/test/java/com/claudesk/companion/ui/keyboard/ImeTranslatorTest.kt:152
- **Summary:** `SessionStart(0x80001, 0x11000001)` pairs the new inputType with the old, now-rejected imeOptions.
- **Why it matters:** harmless to the translator, but reads as a typo against the pinned pair.
- **Suggested action:** use `EditorFlags.INPUT_TYPE` / `EditorFlags.IME_OPTIONS`.
- **Priority:** low

## SURFACE-2026-12-17-QUALITY-VOICE-KEY-MATCH-UNPINNED
- **Source:** feature:review-quality (ship 04aedea)
- **Severity:** MINOR
- **Location:** scripts/test-check-ime-bridge.sh:51-52
- **Summary:** No offline case for the voice-key match; the disabled label starts with the enabled one, so the check relies on `find_node`'s exact match. The incognito fixture also lacks the "names what it saw" assertion its siblings have.
- **Why it matters:** a future switch to substring matching would let a disabled mic pass silently.
- **Suggested action:** a one-node dump fixture with the disabled label expecting `--find` exit 1; add the "saw instead" assertion to the incognito case.
- **Priority:** low

## SURFACE-2026-12-17-QUALITY-TAB-TAP-ABORTS-RETRY-LOOP
- **Source:** feature:review-quality (ship 04aedea)
- **Severity:** MINOR
- **Location:** scripts/check-ime-bridge.sh:131-134
- **Summary:** The new "Keyboard & mouse" tab tap sits inside the retry loop, but `dry_tap` exits the script with 3 when the dry-run banner isn't seen yet, so a cold start or a blank dump aborts with "another window had focus" instead of retrying.
- **Why it matters:** misleading exit code; the retry loop is defeated on exactly the case it exists for.
- **Suggested action:** wait for the banner (as `drive-*` drivers do) before the tab tap, or run the tap in a subshell and retry on 3.
- **Priority:** low

## SURFACE-2026-12-17-QUALITY-IME-CHECK-LEAVES-DEBUG-HID-LIVE
- **Source:** feature:review-quality (ship 04aedea)
- **Severity:** MINOR
- **Location:** scripts/check-ime-bridge.sh:126 (exit trap)
- **Summary:** The exit trap relaunches the debug app with the dry run off, so its HID service is live afterwards; CLAUDE.md says one HID service at a time. Pre-existing, hit twice in WP7's runbook.
- **Why it matters:** the next device check (or the release app) inherits a live debug HID service unknowingly.
- **Suggested action:** end with `--ez hidDisconnect true` (or restore the previous link state) instead of a live relaunch.
- **Priority:** low

# m4-wp9-dictate-colour-swipe-send-punctuation — 2026-12-18

## SURFACE-2026-12-18-QUALITY-NO-ERROR-TONE
- **Source:** feature:review-quality (ship abdf013)
- **Severity:** MINOR
- **Location:** app/src/main/java/com/claudesk/companion/ui/companion/DictateFace.kt:82-104 (`DictateTone`, `dictateTone`)
- **Summary:** there's no error tone. A recognizer failure (face "Recognizer error: …") shows the Idle colour, while the plan's D6 named "not typed/error" and the palette doc says "red is for errors".
- **Why it matters:** adding an error tone later means reworking the precedence and the palette test; today a recognizer error reads as idle at a glance.
- **Suggested action:** an `Error` tone (red edge, like NotTyped) for `DictationView.error != null`, after NotTyped in the precedence; update the palette test and the driver's tag list. Check with the operator that a recognizer error should be red.
- **Priority:** low

## SURFACE-2026-12-18-QUALITY-DICTATESEND-COUNTS-ARMS
- **Source:** feature:review-quality (ship abdf013)
- **Severity:** MINOR
- **Location:** app/src/main/java/com/claudesk/companion/companion/CompanionKeys.kt:158-163; speech/DictationSession.kt:110 (`armSend` returns true when already armed)
- **Summary:** `stopAndSend` returns `Press.Sent` for an arm, so `dictateSend` counts arms (not sends) and the swipe gives the Confirm haptic even if the send is later cancelled. A second swipe while already armed is counted and logged again.
- **Why it matters:** the WP6 usage record slightly over-counts `dictateSend`; `send` is still accurate.
- **Suggested action:** a distinct result for "already armed" (record nothing), and perhaps a lighter haptic for the arm than for the send.
- **Priority:** low

## SURFACE-2026-12-18-QUALITY-DUPLICATE-PUNCTUATION-SETS
- **Source:** feature:review-quality (ship abdf013)
- **Severity:** MINOR
- **Location:** app/src/main/java/com/claudesk/companion/speech/DictationSession.kt:322-325
- **Summary:** `CLOSING_PUNCTUATION` (the join rule) and `MARKS` (the log count) are two constants with the same `".,;:?!"`.
- **Why it matters:** editing one (adding `)` or `…`) silently splits the join rule from the log count.
- **Suggested action:** one constant, or derive one from the other.
- **Priority:** low

## SURFACE-2026-12-18-QUALITY-DROPSEND-STREAM-ORPHAN
- **Source:** feature:review-quality (ship abdf013)
- **Severity:** MINOR
- **Location:** probes/m4wp5/drive-dictation.sh:361 (`dropsend`'s `adb logcat … &`)
- **Summary:** the background logcat stream is killed on the function's return paths but not by the EXIT trap. A guard abort (exit 3) inside `swipe_up` → `dry_drag` orphans it.
- **Why it matters:** a stray `adb logcat` keeps writing into the out-dir until killed.
- **Suggested action:** a script-level `spid` that the EXIT trap kills, pinned in the self-test.
- **Priority:** low

## SURFACE-2026-12-18-QUALITY-TAPCANCEL-RING-BUFFER
- **Source:** feature:review-quality (ship abdf013)
- **Severity:** MINOR
- **Location:** probes/m4wp5/drive-dictation.sh:395 (`tapcancel`'s final logcheck)
- **Summary:** `tapcancel` runs at 6× and can wait up to 160 s, but its logcheck reads `logcat -d -T <mark>`, which `dropsend` showed can lose the leg's start to the ring buffer.
- **Why it matters:** a flaky FAIL on a busy phone (missing tap/start lines), like `dropsend`'s on 2026-12-18.
- **Suggested action:** stream the leg as `dropsend` does (a shared helper for both), or lower the scale. Related: SURFACE-2026-12-12-DRIVERS-READ-UNFLUSHED-LOGCAT-FILE.
- **Priority:** low

## SURFACE-2026-12-18-QUALITY-TONE-SAMPLES-STALE
- **Source:** feature:review-quality (ship abdf013)
- **Severity:** MINOR
- **Location:** probes/m4wp5/drive-dictation.sh:147-158 (`tone_shot`, `tone_compare`)
- **Summary:** `tone_compare` compares every `tone-*.rgb` in `$out`, including files from an earlier run into the same out-dir. `tone_shot` discards `screencap`/`sips` errors, so a failed capture just drops its pairs.
- **Why it matters:** a standalone `tapcancel` can pass or fail against stale samples.
- **Suggested action:** remove `tone-*.rgb` at each mode's start (or stamp them with a run id), and fail a tone check whose capture didn't produce a sample.
- **Priority:** low

# m5-wp4-link-core — 2026-12-19

## SURFACE-2026-12-19-QUALITY-LINK-HUB-SWALLOWED-EXCEPTIONS
- **Source:** feature:review-quality (ship 346a578)
- **Severity:** MAJOR
- **Location:** app/src/main/java/com/claudesk/companion/link/LinkHub.kt:65-66, 247-287
- **Summary:** Any exception on LinkHub's control thread vanishes: `newSingleThreadScheduledExecutor().execute{}` stores it in an unread future. In `connect()`, `LinkStore.pins()` (DataStore corruption), `LinkKey.privateKey()`/`certificate()` (unchecked `as` cast on a missing key) and `PinnedTls.context` run outside the `try` that guards only `LinkKey.ensure()`; a throw in the heartbeat's `scheduleWithFixedDelay` cancels every later tick; a throwing request callback stops `settleAll` midway; a `RuntimeException` inside `LinkConnection.open` (leg thread) never posts `onLegResult`, so the race never settles. Debug `linkForget` deletes the key on its own thread while `connect()` may run.
- **Why it matters:** The hub's state machine is only correct if every task completes; a silent stall reads "connecting…" forever with no log line.
- **Suggested action:** Wrap each control task in a try/catch that logs the exception class (`link: control error err=<Class>`) and settles state (Off + retry), and `runCatching` around each leg thread's body posting a `Failure.Network` result; a JVM test with a throwing fake would pin it.
- **Priority:** medium
- **Status:** pending

## SURFACE-2026-12-19-QUALITY-LINK-FIRST-READ-SSL-AS-PIN-MISMATCH
- **Source:** feature:review-quality (ship 346a578)
- **Severity:** MAJOR
- **Location:** app/src/main/java/com/claudesk/companion/link/LinkConnection.kt:140-147
- **Summary:** Every `SSLException` on the first read is classified `PinMismatch` → sticky `Refused(pair_again)`. Right for Claudesk's certificate alert, but Conscrypt also reports plain socket errors during `SSL_read` (a reset because Claudesk restarted mid-hello, a cellular hiccup) as `SSLException`. It also bypasses `classify()`, so its `handshook ->` branch is unreachable from `open()`: the tested classifier and the real path drifted.
- **Why it matters:** A transient glitch would stop retries and tell the operator to "pair again", pushing them to undo a working pairing.
- **Suggested action:** Treat only an alert (`SSLProtocolException`, or the certificate-alert class in the cause chain) as a rejection; route the rest through `classify` (→ Network, retried). Extend `LinkConnectionTest` with a reset-shaped `SSLException`. Do before WP5 (pairing leans on `pair_again`).
- **Priority:** medium
- **Status:** pending

## SURFACE-2026-12-19-QUALITY-LOCAL-NETWORK-ALLOW-NO-SETTINGS-FALLBACK
- **Source:** feature:review-quality (ship 346a578)
- **Severity:** MAJOR
- **Location:** app/src/main/java/com/claudesk/companion/MainActivity.kt:50-54, 68
- **Summary:** The strip's local-network Allow has no fallback once the system stops showing the dialog: `askLocalNetwork` only logs `grant=no`, while the HID Allow beside it (`onPermissionResult`) opens the app's settings page after a second denial.
- **Why it matters:** After a denial (of Nearby devices, since the grant rides that group: probes.md §M5 WP4) the Allow button does nothing and the Wi-Fi leg can't be turned on from the app.
- **Suggested action:** Mirror the HID pattern: a second `grant=no` from the strip opens `ACTION_APPLICATION_DETAILS_SETTINGS`.
- **Priority:** medium
- **Status:** pending

## SURFACE-2026-12-19-QUALITY-LINK-SEND-FAIL-DROPS-ALL-EXPIRY
- **Source:** feature:review-quality (ship 346a578)
- **Severity:** MINOR
- **Location:** app/src/main/java/com/claudesk/companion/link/LinkHub.kt:536-539
- **Summary:** When one `send` fails, `l.requests.dropAll()` removes every in-flight request from expiry tracking but settles only the current callback; the others wait for the reader to end (up to the 25 s silence drop) and `KeyHold` never sees their outcome.
- **Why it matters:** WP6's keys will hang their feedback on these callbacks.
- **Suggested action:** A per-id remove on `Requests`, or close the connection on a send failure so `onDropped` settles everything.
- **Priority:** low
- **Status:** pending

## SURFACE-2026-12-19-QUALITY-LINK-HUB-STALE-LOG-COMMENT
- **Source:** feature:review-quality (ship 346a578)
- **Severity:** MINOR
- **Location:** app/src/main/java/com/claudesk/companion/link/LinkHub.kt:62
- **Summary:** The comment says "tests swap it" about `log`, but no test touches `LinkHub`.
- **Why it matters:** Misleads readers.
- **Suggested action:** Drop or correct the comment (or add the JVM tests the first MAJOR suggests).
- **Priority:** low
- **Status:** pending

## SURFACE-2026-12-19-QUALITY-LINK-CLAUDESK-VERSION-PLACEMENT
- **Source:** feature:review-quality (ship 346a578)
- **Severity:** MINOR
- **Location:** app/src/main/java/com/claudesk/companion/link/LinkHub.kt:559-562, 593
- **Summary:** `claudeskVersion` (public, used only by the debug stand-in guard) is declared mid-requests and set as a side effect of `setState`.
- **Why it matters:** Hard to find.
- **Suggested action:** Set it beside `_identity` in `onUp`/`onDropped`.
- **Priority:** low
- **Status:** pending

## SURFACE-2026-12-19-QUALITY-KEYHOLD-RESET-DEAD
- **Source:** feature:review-quality (ship 346a578)
- **Severity:** MINOR
- **Location:** app/src/main/java/com/claudesk/companion/link/Requests.kt:110-113
- **Summary:** `KeyHold.reset()` is called only from tests; production makes a new `KeyHold` per `Live`.
- **Why it matters:** Dead code with a doc comment implying use.
- **Suggested action:** Remove it (and its test) or use it.
- **Priority:** low
- **Status:** pending

## SURFACE-2026-12-19-QUALITY-LINK-FORMATTER-WRAPPED-CONDITIONS
- **Source:** feature:review-quality (ship 346a578)
- **Severity:** MINOR
- **Location:** app/src/main/java/com/claudesk/companion/link/LinkProtocol.kt:112-119; ClaudeskView.kt:22-28
- **Summary:** Conditions like `if (hello.protocol ==\n VERSION\n)` are wrapped by the formatter.
- **Why it matters:** Cosmetic; slows reading.
- **Suggested action:** An expression body or a local val.
- **Priority:** low
- **Status:** pending

## SURFACE-2026-12-19-QUALITY-LINK-DEBUG-THREAD-NO-CATCH
- **Source:** feature:review-quality (ship 346a578)
- **Severity:** MINOR
- **Location:** app/src/debug/java/com/claudesk/companion/CompanionDebugExtras.kt:176-211
- **Summary:** The `link-debug` thread has no catch: `LinkKey.ensure()` on a locked key or a `writeText` failure crashes the debug app mid-run.
- **Why it matters:** Drivers see "app never answered" instead of a logged refusal.
- **Suggested action:** `runCatching` + `link: debug error err=<Class>`.
- **Priority:** low
- **Status:** pending

## SURFACE-2026-12-19-QUALITY-DRIVE-LINK-BOTH-LOSER-CHECK-LOOSE
- **Source:** feature:review-quality (ship 346a578)
- **Severity:** MINOR
- **Location:** probes/m5wp4/drive-link.sh:272-273
- **Summary:** "both: the losing leg was closed at once" falls back to `|| grep -F 'link: leg failed'`, and `closes -ge 1` counts any close.
- **Why it matters:** It passes whenever either leg failed, so a loser left open goes unseen.
- **Suggested action:** Require `link: leg lost leg=<loser>` after the winner's `state=up`, and a stand-in close on the loser's listener.
- **Priority:** low
- **Status:** pending

## SURFACE-2026-12-19-QUALITY-PROBE-BUILD-RECOVERY-DOC-DRIFT
- **Source:** feature:review-quality (ship 346a578)
- **Severity:** MINOR
- **Location:** CLAUDE.md:178 vs probes/m5wp1/drive-link.sh:4-8
- **Summary:** Two recovery recipes for the removed probe build: CLAUDE.md says `git checkout ee2f77c -- app/src/probe` only; the driver says `9ab054a` and also restoring the build type and the `probeImplementation` line.
- **Why it matters:** Two instructions for one task.
- **Suggested action:** Make CLAUDE.md point at the driver's fuller recipe.
- **Priority:** low
- **Status:** pending

# m5-wp5-pairing — 2026-12-21

## SURFACE-2026-12-21-QUALITY-PAIRING-CANCEL-DOESNT-STOP-THREAD
- **Source:** feature:review-quality (ship 9d76a92)
- **Severity:** MAJOR
- **Location:** app/src/main/java/com/claudesk/companion/link/LinkHub.kt:685-702, 735-743
- **Summary:** `cancelPairing` (and a superseding `pairUri`) only bumps `pairingGen` and closes `pairingSocket`; the `link-pairing` thread never checks either. A cancel during the tailnet attempt (before `pair`) makes it fail as `NetworkBeforePair`, so `PairingFlow` moves on to the Wi-Fi leg (when the QR has `lan=` and the grant): a new socket (written into a `pairingSocket` that may belong to a newer attempt) sends `pair`, spending the code and making Claudesk ask "Pair this phone?" after the operator cancelled; a confirm is then discarded. `LinkHubTest`'s cancel case only covers a cancel after `pair`, with no `lan=`.
- **Why it matters:** breaks "cancel: nothing changes" and "every attempt spends the code"; latent only while Claudesk's QR is tailnet-only (its dev `hello` now carries `lan`, so its QR may soon too).
- **Suggested action:** a per-attempt cancelled flag (or the generation) checked by the pairing thread before each `Connect` step, `pairingSocket` set only for the current generation; a `LinkHubTest` case: cancel during the tailnet attempt with `lan=` → no Wi-Fi attempt.
- **Priority:** medium
- **Status:** pending

## SURFACE-2026-12-21-QUALITY-PANEL-PAIRED-FROM-LINK-STATE
- **Source:** feature:review-quality (ship 9d76a92)
- **Severity:** MAJOR
- **Location:** app/src/main/java/com/claudesk/companion/ui/ClaudeskPanelModel.kt:42 (and LinkHub.kt:673 `setState(Connecting)` in `startPairing`)
- **Summary:** `paired = link != LinkState.NotPaired` infers "paired" from the link state, but a first pairing sets `LinkState.Connecting` with no pins stored, so the panel reads "Paired with Claudesk" beside "Click Pair on the Mac to finish." (and `onControlError`'s `setState(Off)` briefly does the same). The busy-state test passes `link = Connecting` and never checks `status`.
- **Why it matters:** the feature's core screen shows the wrong status at the moment that matters.
- **Suggested action:** the engine exposes `paired: StateFlow<Boolean>` from the pins (set on store/clear) and the panel model takes it; a test for the first-pairing busy state's status.
- **Priority:** medium
- **Status:** pending

## SURFACE-2026-12-21-QUALITY-PAIRING-ESCAPES-CONTROL-RECOVERY
- **Source:** feature:review-quality (ship 9d76a92)
- **Severity:** MAJOR
- **Location:** app/src/main/java/com/claudesk/companion/link/LinkHub.kt:229-240, 666-684, 720-726
- **Summary:** `onControlError` resets the race and the live connection but not the pairing fields. If `deps.pairOpener`/`PairingFlow(...)` throws after `pairingActive = true`, every later `connect()` returns early (the link stays "connecting" until Cancel); if `deps.storePins` throws in `endPairing`, `_pairing` stays `AwaitingConfirm`, Cancel is a no-op (`!pairingActive`) and the opened connection is never closed.
- **Why it matters:** Phase 1's "never stalls silently" guarantee doesn't cover the pairing path.
- **Suggested action:** in the recovery, `pairingActive = false; pairingGen++; closePairingSocket(); setPairing(Failed(Other))`, and close a pending pairing connection; a throwing-fake `LinkHubTest` case for each.
- **Priority:** medium
- **Status:** pending

## SURFACE-2026-12-21-QUALITY-PAIRING-END-STATE-STICKS
- **Source:** feature:review-quality (ship 9d76a92)
- **Severity:** MINOR
- **Location:** app/src/main/java/com/claudesk/companion/link/LinkHub.kt:723, 729, 788
- **Summary:** Terminal pairing states never return to `Idle`, so "Paired." or an old failure message stays in the panel, even beside a later "Claudesk no longer accepts this phone"; `finishUnpair` writes `_pairing.value` directly, the one pairing change with no `pair: state=` line.
- **Why it matters:** stale text in the panel; an uneven log trail.
- **Suggested action:** clear the end state on the next link state change (or when the panel closes); route `finishUnpair` through `setPairing`.
- **Priority:** low
- **Status:** pending

## SURFACE-2026-12-21-QUALITY-PAIRING-CONNECT-SKIPS-HOLD
- **Source:** feature:review-quality (ship 9d76a92)
- **Severity:** MINOR
- **Location:** app/src/main/java/com/claudesk/companion/link/LinkHub.kt:726, 730, 742
- **Summary:** `endPairing` and `cancelPairing` call `connect()` without the `held` / `presence.visible` checks every other caller makes, e.g. a failed pair undoes a debug `linkOff` hold.
- **Why it matters:** inconsistent call sites; a driver relying on the hold gets surprises.
- **Suggested action:** one `reconnectIfAllowed()` helper used by every caller.
- **Priority:** low
- **Status:** pending

## SURFACE-2026-12-21-QUALITY-OPEN-PAIRING-DUPLICATES-HANDSHAKE
- **Source:** feature:review-quality (ship 9d76a92)
- **Severity:** MINOR
- **Location:** app/src/main/java/com/claudesk/companion/link/LinkConnection.kt:158-237 vs 248-305
- **Summary:** `openPairing` repeats `open()`'s socket/connect/TLS 1.3/handshake setup and re-derives the exception-chain names `classify` already builds.
- **Why it matters:** WP4's MAJOR was exactly this kind of drift between two copies of the TLS path.
- **Suggested action:** a shared `handshake(leg, to, tls, timeout)` helper both use.
- **Priority:** low
- **Status:** pending

## SURFACE-2026-12-21-QUALITY-UNUSED-SEAMS
- **Source:** feature:review-quality (ship 9d76a92)
- **Severity:** MINOR
- **Location:** app/src/main/java/com/claudesk/companion/ui/ConnectionStrip.kt:50; app/src/main/java/com/claudesk/companion/link/LinkHub.kt:20
- **Summary:** `StripActions.scanQr` defaults to a silent no-op (no other action has a default) and `LinkHub.engine` is an `internal var` nothing reassigns.
- **Why it matters:** a missed wiring fails silently; `var` suggests a swap point that doesn't exist.
- **Suggested action:** drop the default; make `engine` a `val`.
- **Priority:** low
- **Status:** pending

## SURFACE-2026-12-21-QUALITY-CLAUDE-MD-WP5-STATUS-DRIFT
- **Source:** feature:review-quality (ship 9d76a92)
- **Severity:** MINOR
- **Location:** CLAUDE.md:187, 190
- **Summary:** CLAUDE.md says "Phases 1–2 shipped on `main`" though Phase 3 shipped too, and gives `drive-pair.sh all` as "~1–2 min" while the script's header says ~4 min.
- **Why it matters:** the next session reads the wrong status and timing.
- **Suggested action:** fix at WP5's finalize (it rewrites the WP5 line anyway).
- **Priority:** low
- **Status:** pending
