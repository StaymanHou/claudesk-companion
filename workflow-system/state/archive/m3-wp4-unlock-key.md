---
drive_mode: autopilot
---

# Feature: M3 WP4 — Unlock key and HidUnlocker

**Workflow:** feature
**State:** finalized — Completed 2026-12-12
**Created:** 2026-12-12
**Entry:** spec (complex feature)
**WBS:** `workflow-system/product/wbs.md` → WP4 (tasks 4.1–4.6). Design: `arch.md` → "Milestone 3 design detail" → Unlocker, UI; "Security model" condition 5.

## Problem Statement

The phone can store the Mac password (WP2 + WP3) but can't use it yet. At a cold-booted Mac's FileVault screen, with no keyboard, the operator needs one tap plus a fresh fingerprint or face check to type the stored password over the M2 Bluetooth HID link. The phone never presses Enter.

Two things come first, because the Unlock flow reuses them:
- **WP3's 2 review MAJORs.** `MacPasswordSheet`'s Set flow (begin → prompt → use, the "Try face again" retry, dispose cleanup) is untested procedural code inside the composable. If the sheet closes during `beginStore`, the Save copy of the password is never zeroed and the new key is never abandoned.
- **A tested controller.** Unlock needs the same begin → prompt → use sequence, so it should reuse a tested one rather than copy the untested one into the higher-stakes path.

- [Updated 2026-12-12: P3.verify-human.3] The root problem is unchanged (one tap + a fresh biometric types the password; the phone never presses Enter by itself). Verify-human showed the step after it costs too much: ⏎ sits two taps away (Type here → the modifier row). The operator chose that the Unlock key turns into "⏎ Log in" for 60 s after a fully typed password, so the separate, deliberate press is one tap where the thumb already is.

## User Stories

- As the operator at a cold-booted Mac's FileVault screen, I tap **Unlock**, pass a fingerprint or face check, and the password's dots appear on the Mac. Then I press ⏎ myself on the modifier row.
- As the operator, if the link drops mid-password, I'm told how far it got ("Link dropped after N of M characters. Clear the field on the Mac."). Nothing is retried or queued for later.
- As the operator, I can't start an Unlock while the link isn't ready: the key is disabled. With no password stored, the key opens the Mac password sheet instead.
- As the operator, a password typed into the sheet never outlives the sheet, however the sheet is closed.

## Acceptance Criteria

### Phase 1: a tested vault-flow controller (WP3's 2 MAJORs)
- **AC-1.1** A plain Kotlin controller (no Compose) owns the begin → prompt → use sequence for **Set**, with the gate and the vault behind small interfaces. `MacPasswordSheet` becomes a thin view over it, and no flow logic stays in the composable.
- **AC-1.2** Unit tests drive the Set flow over fakes. They cover: success; Cancelled; each failure outcome; "Try face again" (a fresh `beginStore`, the same pending password, which is not zeroed between tries); a second Save while busy is ignored; **dispose during `beginStore`**; dispose while the prompt is open.
- **AC-1.3** **On every path the Save copy is zeroed exactly when it's no longer needed**, including cancellation while `beginStore` is running (try/finally around the suspend point). Tests assert this through a captured reference to the array.
- **AC-1.4** A Set that is cancelled or disposed **abandons its session**. The vault gains a public `cancel(session)` (finding VAULT-NO-PUBLIC-ABANDON), so the new key is deleted at once and doesn't wait for the next process start.
- **AC-1.5** No write happens during composition (finding SHEET-COMPOSITION-SIDE-EFFECT, dropped with `GateRef`).
- **AC-1.6** A reused or stale session reports a distinct `STALE` failure with its own message, not `KEYSTORE` (finding VAULT-STALE-REUSE-REPORTED-AS-KEYSTORE). Unlock callers would hit this one.
- **AC-1.7** The sheet behaves as before on the Pixel (`probes/m3wp3/drive-sheet.sh sheet` still passes, and so does `check-ui-safe-area.sh` on the sheet).

### Phase 2: UnlockKeys and HidItem.Secret (pure + HID thread)
- **AC-2.1** `UnlockKeys` (pure) turns a password `CharArray` into a packed key array via `KeyMapper`, and refuses anything `PasswordRule` refuses, without echoing the character. Unit test: none of the 95 allowed characters yields Return, Tab, Escape or any key outside letters, digits, space and punctuation (± Shift). `\n`, `\r`, `\t`, DEL and non-ASCII are refused.
- **AC-2.2** `HidItem.Secret` is one queue item:
  - it's **not a data class**: its `toString` is redacted and it has no structural equality over the keys;
  - it sends each key as press → 12 ms → release → 12 ms, then waits **40 ms** before the next key;
  - it checks the link before every key and stops at the first failed or down link, reporting `sent`/`total`.
- **AC-2.3** **The key array is zeroed after the run on every path:**
  - sent in full;
  - dropped part-way;
  - refused at dequeue (link not ready);
  - `enqueue` returns false (service gone);
  - the dry run.
- **AC-2.4** The result goes back to the caller as a value (`Typed(total)` / `Dropped(sent, total)` / `Refused`), so the strip can say what happened. Nothing else listens for that result.
- **AC-2.5** **Logs carry counts only:**
  - dry run: `HID dry-run: secret: N keys`;
  - live: `HID secret: sent N/M`.

  No usages, characters or modifiers, anywhere.
- **AC-2.6** While a Secret run is in progress, any other input that reaches `HidHub` is **refused with a visible notice**, not queued behind it (prior `visible-block-over-silent-buffer`). Without that, a Gboard tap or trackpad move during the ~1.5–8 s run would arrive late, in the middle of the password field.
- **AC-2.7** Unit tests cover:
  - the step sequence and pacing;
  - redaction (`toString`, the dry-run summary);
  - stop-on-drop over a fake link;
  - zeroing on each path in AC-2.3;
  - refusal of input during a run.

### Phase 3: HidUnlocker and the Unlock key
- **AC-3.1** `Unlocker` interface + `HidUnlocker`: `withPassword` → `UnlockKeys` → enqueue one `HidItem.Secret` → the plaintext is zeroed by the vault. **It never enqueues Return**, and a test asserts it.
- **AC-3.2** The Phase 1 controller also runs **Unlock**: `beginUnlock` → prompt (`PromptCopy.UNLOCK`: "Unlock the Mac" / "Types your Mac password. No Enter.") → `withPassword`. It also handles "Try face again", cancel, dispose, `NothingStored`, `Invalidated` and lockout. All are unit-tested over fakes.
- **AC-3.3** The **Unlock key** sits in Keyboard & mouse mode, next to Launch Claudesk:
  - vault `Stored` + link ready → enabled;
  - vault `Stored` + link not ready → disabled;
  - vault `Empty` or `Invalidated` → enabled, and a tap opens the Mac password sheet (no prompt).
- **AC-3.4** The prompt opens **only on the Unlock tap** (resolves SURFACE-2026-12-09-M3-FACE-PROMPT-TIMING's WP4 remainder). Nothing opens it on resume, on link-ready or on recomposition.
- **AC-3.5** Strip messages:
  - typed: "Password typed (N characters). Press ⏎ to log in.";
  - drop: "Link dropped after N of M characters. Clear the field on the Mac.";
  - lockout: "Too many tries. Use the PIN to unlock the phone's biometrics, then try again";
  - invalidated: the arch's "set again" message;
  - cancelled: nothing.
- **AC-3.6** **verify-self, phone only, dry run, no Mac focus:**
  - uiautomator shows Unlock disabled with the link down, and showing the sheet when tapped with the vault empty;
  - with a **dummy** password the operator sets in the debug app, a dry-run Unlock (the operator passes the biometric) logs exactly one `HID dry-run: secret: N keys` line and no other line about the password;
  - `check-ui-safe-area.sh` passes in Keyboard & mouse mode;
  - verify-auto is green.
- **AC-3.7** **No live Unlock on an unlocked Mac** at any point: the password would land in whatever has focus (WBS 4.6, arch "mis-aimed Unlock"). The agent never runs a live Unlock.
- **AC-3.8** **verify-human, lock-screen check (operator, ~1 min, decided 2026-12-12):**
  1. With a **dummy** password stored in the debug app, the operator locks the Mac themselves (⌃⌘Q).
  2. They tap Unlock and pass the biometric.
  3. The dots appear in the lock screen's password field, one per character, and nothing is submitted.
  4. They press ⏎ on the modifier row: the field shakes (wrong password), proving Enter came only from their press.

  This tests the live chain (prompt → vault → `HidItem.Secret` → the Mac) without a reboot. A dummy that reaches the wrong window is harmless.

## Out of Scope

- **Enter.** Never pressed by the app, including after the run.
- Any live Unlock on an unlocked Mac (AC-3.7). The one live check is the operator's lock-screen check with a dummy password (AC-3.8).
- The release build, the real password and the cold-boot acceptance (WP5).
- The other 5 WP3 MINORs (BROAD-NO-BIOMETRIC, INVALIDATED-COPY-TOO-NARROW, GATE-NO-CRYPTO-DOUBLE-MEANING, DRIVE-SHEET-RUNAS-FAILURE-PASSES, VAULT-NEWER-BY-MTIME) stay backlogged unless the refactor touches their exact lines anyway.
- SURFACE-2026-12-12-DEBUG-HID-CONNECTS-BEFORE-HIDDISCONNECT (pre-existing M2 debug-launch race; WP4's device checks run in the dry run, so it doesn't block them).
- Cancelling a Secret run mid-way (≤ ~8 s at 128 characters).
- Non-ASCII passwords or Option-layer characters at the FileVault screen.

## Technical Constraints

- **No 3rd-party service.** `androidx.biometric` 1.4.0 is already probed and in use (WP3). The FileVault-screen behaviour of our own HID link is WP1's probe (see Asked).
- `PasswordVault.withPassword` holds the vault lock while its block runs, so the block only builds the key array and enqueues it. The plaintext `CharArray` is zeroed by the vault. The packed key array is the only copy that leaves, and the HID thread zeroes it.
- `HidService.sendItem` runs an item's `steps()` eagerly as a `List<HidStep>`. Secret needs its own execution path on the HID thread: it builds each report per key, checks the link before each, and keeps no list of usages, because a `List` of reports would be an un-zeroable copy.
- `LinkController.onInput` / `reportCount()` call `steps()` for refusal counts, so for Secret they need a count that doesn't materialise usages.
- `HidHub.send` in the dry run returns before the service, so the Secret's dry-run branch must zero the array and report a result there too.
- Prior `one-interface-no-app-switching`: the Unlock key lives in Keyboard & mouse mode, and a missing password opens the in-app sheet.
- Every device-check tap goes through `dry_tap` / `dry_hold` (banner-gated). The Unlock key's prompt is a system window, so the operator passes it, never the agent.
- **CLAUDE.md M3 rules:** the real password never reaches the agent, a probe, a test, a log or a commit; logs carry counts only; never test Unlock on the logged-in Mac.

## Open Questions
- [x] WP1 gate: resolved (see Asked).

## Asked
- **WP1 gate.** WBS WP4 depends on "WP1 (verdict: works)", and WP1 is still waiting for a restart. Should WP4 be built now, or should part of it wait?
  - **Operator (2026-12-12):** build all of WP4 now, plus a lock-screen check with a dummy password at verify-human (AC-3.8).
  - The next natural restart (or a power-on after a shutdown) then serves WP1 and WP5 together. Try Unlock first; if it fails, type the password in Keyboard & mouse mode (WP1's test).
  - Why the lock screen isn't enough: it runs inside normal macOS (M1 row 4: go). FileVault runs before macOS starts, with its own Bluetooth stack, so only a cold start proves that part.

## Assumed (defaults taken without asking; flag any that are wrong)
- **Phase 1 is a refactor with Set behaviour unchanged.** One controller serves both Set and Unlock (one tested sequence, not two).
- MINORs folded in only where the refactor touches the same code: public `cancel(session)`, `STALE`, and no composition-time write. The other 5 stay backlogged.
- Input during a Secret run is **refused with a notice**, not queued. Proposed notice: "Typing the password — nothing else sent".
- In the dry run, an Unlock still shows the "Password typed (N characters)…" strip (under the dry-run banner), so verify-self can see the flow end.
- Unlock with the vault `Invalidated` opens the sheet, like `Empty` (the sheet's state line says "set again").
- No in-run progress UI and no mid-run cancel. The run is at most ~8 s, and the drop message carries the count.
- The pacing stays at **40 ms** between keys (arch), as one tunable constant.
- The secret's keys are packed as `usage | mods << 8` in an `IntArray` (zeroable). Internal detail, cheap to change.
- Phases: 1 controller refactor → 2 `UnlockKeys` + `HidItem.Secret` → 3 `HidUnlocker` + the Unlock key + device checks (the plan may adjust).

## Work Tree

- [x] Phase 1: A tested vault-flow controller (WP3's 2 MAJORs)
  **Observable outcomes:**
  - CLI: `./scripts/verify-auto.sh` exits 0. A new JVM test class for the controller covers:
    - Set success, Cancelled, each failure outcome, TryAgain (a fresh begin, the same array, not zeroed between tries);
    - a second Save while busy is ignored;
    - dispose during `beginStore` and dispose while the prompt is open;
    - on every path, the captured Save array is all `\u0000` at the end, and the session is cancelled when it isn't stored.
  - CLI: `PasswordVaultTest` covers `cancel(session)` (the key is deleted and the state unchanged) and `STALE` for a reused or stale session (store and withPassword).
  - CLI: `grep -nE "PendingStore|GateRef|beginStore\(" app/src/main/java/com/claudesk/companion/ui/password/MacPasswordSheet.kt` prints nothing (the flow logic has left the composable).
  - CLI (device, state-changing: `installDebug` on the Pixel, debug app only, dry run): `probes/m3wp3/drive-sheet.sh sheet com.claudesk.companion.debug <out>` passes. `scripts/check-ui-safe-area.sh` passes on the sheet. Logcat across the run has no `prompt result=` line other than outcome names.
  **Alignment questions:**
  - none (a refactor: the Set behaviour is unchanged)
  - [x] P1.1 `PasswordVault.cancel(session)` (deletes the free slot's new key; no-op for a used or stale session) + a `VaultFailure.STALE` reason for reused or stale sessions in `store` / `withPassword`, with its message in `PasswordSheetModel`
  - [x] P1.2 Controller (`ui/password/` or `secrets/`, plain Kotlin): `VaultPort` (the vault calls it uses) + `PromptPort` (launch(cipher, copy), cancel) interfaces; a coroutine scope and dispatcher injected; exposes `busy` / `message` as StateFlows; `save(CharArray)`, `onOutcome(PromptOutcome)`, `dispose()`. try/finally around the `beginStore` suspend point; the array is zeroed unless handed to the pending store; abandon via `cancel(session)` on Cancelled, failure and dispose
  - [x] P1.3 `MacPasswordSheet` becomes a thin view: it remembers the controller, wires `rememberBiometricGate` to `onOutcome` (no `GateRef`, no composition-time write; `SideEffect` / a stable lambda), `DisposableEffect` → `controller.dispose()` + the field cleared
  - [x] P1.4 Controller unit tests over fakes (the outcomes above); a fake dispatcher, so "dispose during `beginStore`" is deterministic
  - [x] verify-auto — evidence (2026-12-12):
    - `zsh -lc './scripts/verify-auto.sh'` → exit 0, "verify-auto: OK" (ktlintCheck, lintDebug, testDebugUnitTest, assembleDebug, merged-manifest guard OK, input-safety pins OK)
    - `PromptFlowTest`: 13 tests, 0 failures; `PasswordVaultTest`: 47 tests, 0 failures (incl. 3 new `cancel` cases and STALE for reuse and stale sessions)
    - `grep -nE "PendingStore|GateRef|beginStore\(" …/ui/password/MacPasswordSheet.kt` → exit 1 (no match: the flow logic has left the composable)
  - [x] verify-self — runner subagent, 2026-12-12. The first run was stopped partway when the operator needed the phone; the rerun is recorded here.
    - [x] verify-auto.sh + PromptFlowTest coverage — evidence: `zsh -lc './scripts/verify-auto.sh'` → exit 0 "verify-auto: OK"; PromptFlowTest tests="13" failures="0", with a named test for each listed path, every path asserting the array is zeroed and no key is left
    - [x] PasswordVaultTest cancel + STALE — evidence: tests="47" failures="0"; 3 cancel tests; STALE asserted for store (reused and stale) and withPassword (reused and stale)
    - [x] the flow logic has left the composable — evidence: `grep -nE "PendingStore|GateRef|beginStore\(" …/MacPasswordSheet.kt` → exit 1, no output
    - [x] device: the sheet unchanged (integration boundary: the Mac panel's "Mac password" → sheet) — evidence: `bash probes/m3wp3/drive-sheet.sh sheet com.claudesk.companion.debug /private/tmp/claude-501/s/856219695648/scratchpad/m3wp4-p1-rerun/sheet` → exit 0 "drive-sheet: OK", 18 ok lines incl.:
      - safe area: 14 nodes inside y 121–2337;
      - FLAG_SECURE on 2 windows;
      - the biometric prompt took focus;
      - `prompt result=dropped (closed)`;
      - no vault-*.bin;
      - logcat carries no dummy characters or length.
      The logcat has exactly one `prompt result=` line (an outcome name), and `grep -c aaa` → 0.
    - Driver updated this phase: `probes/m3wp3/drive-sheet.sh` now expects `prompt result=dropped (closed)` (the flow's log line, shared with Unlock; was `dropped (sheet closed)`).
  - [x] verify-human (operator pass, 2026-12-12)
    - [x] P1.verify-human.1 (needs you, biometric): in the debug app, Mac panel → Mac password, set a **dummy** password with a fingerprint. The sheet says "Saved" and the state line reads "Stored, StrongBox, <date>". This is the one path no agent can drive (a real biometric through the new flow on the phone's vault thread). The dummy stays stored for Phase 3's dry-run Unlock. — operator: pass; logcat `vault key security=STRONGBOX …` (logged from the vault thread), `prompt result=authenticated`; `run-as ls no_backup` → `vault-a.bin`
    - (The plan's "swipe the sheet down mid-save" check was dropped as a leaf: it is a sad path covered by PromptFlowTest's dispose-during-begin, before-begin and during-re-begin tests, plus the driver's close-while-prompt-open check.)
  - [x] verify-codify
    Test scope: full — suite not long (runtimes.md: `./scripts/verify-auto.sh` Last 53s cold)
    - Added: `PasswordSheetModel.endMessage` / `clearsField` (the sheet's last inline mapping, moved out of the composable) + 2 tests (a run's end → message/field clear; STALE has its own message). The flow itself was already pinned by PromptFlowTest (13) and PasswordVaultTest (cancel, STALE).
    - Consuming surface (the sheet): `probes/m3wp3/drive-sheet.sh` stays the device-level check (updated for `prompt result=dropped (closed)`); the composable has no JVM test harness.
    - evidence: `zsh -lc './scripts/verify-auto.sh'` → exit 0 "verify-auto: OK"; unit tests total=552 failures=0; PasswordSheetModelTest tests=10 failures=0

- [x] Phase 2: UnlockKeys and HidItem.Secret
  **Relevance check (before Phase 2):**
  - Requester still needs this: yes (the operator chose to build all of WP4 now, 2026-12-12)
  - Requirements unchanged: yes
  - Solution still feasible: yes (Phase 1's flow is in place; the HID queue's shape is as the spec assumed)
  - No superior alternative discovered: yes
  **Verdict:** proceed
  **As built (P2.1–P2.5):**
  - `KeyMapper.packedPrintable` (printable ASCII only, so no \n/\t → Return/Tab), `unlock/UnlockKeys`;
  - `HidItem.Secret` (plain class; `finish()` zeroes and reports once; `steps()` refuses it, `reportCount` = 2×size) + `SecretResult` (Typed / Dropped / Refused / NotRunning);
  - `hid/SecretRun` over `SecretLink`;
  - `HidService.execSecret` (refused → finished as Refused; a failed send drops the link as `sendItem` does; log `HID secret: sent N/M`);
  - `HidHub.sendSecret` (dry run → `HID dry-run: secret: N keys`, reported as Typed). While a secret is in flight, `send` / `sendText` / the pointer sink refuse with "Typing the password — nothing else sent"; a second secret is refused; a safety deadline (size × 200 ms + 10 s) unblocks input if a result never comes.
  **Observable outcomes:**
  - (No user-facing surface: the HID-layer pieces. The device-level checks of the run are in Phase 3.)
  - CLI: `./scripts/verify-auto.sh` exits 0, including the new tests:
    - `UnlockKeysTest`: all 95 printable ASCII characters map to keys with no Return/Tab/Escape/non-character usage; `\n`, `\r`, `\t`, U+007F, a non-ASCII letter and an emoji are refused by index, with no echo;
    - Secret tests: the step order and pacing (press, 12 ms, release, 12 ms, 40 ms); `toString` and the dry-run summary contain no usage; stop-on-drop at key k reports `Dropped(k, total)`; the key array is zeroed after a full run, a drop, a dequeue refusal, an `enqueue` = false, and the dry run;
    - `HidHub`: input sent while a Secret run is in progress is refused with the notice and not delivered.
  - CLI: `grep -n "data class Secret" app/src/main/java/com/claudesk/companion/hid/HidItem.kt` prints nothing.
  - CLI (device, state-changing: `installDebug`; debug app only, dry run; added at verify-self for the integration boundary: `HidHub.send` and `HidService.enqueue` are on the existing keyboard input path): `bash probes/m2wp4/drive-keyboard.sh dry com.claudesk.companion.debug <out>` passes. The keyboard mode's keys, chords, repeat and Launch Claudesk still reach `HidHub.send` as before.
  **Alignment questions:**
  - none
  - [x] P2.1 `KeyMapper`: a per-character lookup that returns one packed key (`usage | mods << 8`) or none, with no `List<HidItem.Key>` built for the secret path. `UnlockKeys.from(CharArray): UnlockKeysResult` (`Keys(IntArray)` / `Refused(index, reason)`), checked against `PasswordRule` first
  - [x] P2.2 `HidItem.Secret(keys: IntArray, onResult: (SecretResult) -> Unit)`: a plain class, redacted `toString`, `zero()`, `size`. `SecretResult` = `Typed(total)` / `Dropped(sent, total)` / `Refused(total)` / `NotRunning(total)`. A pure `SecretRun` stepper (per key: link check → press → 12 ms → release → 12 ms → 40 ms) over a small `SecretLink` interface (isReady, send(report), sleep), so pacing and stop-on-drop are unit-tested
  - [x] P2.3 `HidService`: route `Secret` to the stepper on the HID thread (not via the eager `steps()` list). Refusal at dequeue → `Refused`; zero in a `finally`; log `HID secret: sent N/M`. `LinkController.onInput` / `reportCount()` count a Secret's reports without materialising usages
  - [x] P2.4 `HidHub.sendSecret(secret)`: dry run → log `HID dry-run: secret: N keys`, zero, report `Typed(N)`; no service or `enqueue` false → zero, report `NotRunning`. A `secretInFlight` flag is set on enqueue and cleared on result; while it is set, `send(...)`, `sendText` and the pointer sink refuse with the notice "Typing the password — nothing else sent"
  - [x] P2.5 Unit tests (UnlockKeys, SecretRun, HidHub secret paths, the summary)
  - [x] verify-auto — evidence (2026-12-12):
    - `zsh -lc './scripts/verify-auto.sh'` → exit 0 "verify-auto: OK" (after `ktlintFormat` fixed one import order in HidHubTest). The one compiler warning, in KeyMapperTest:171, predates this phase.
    - UnlockKeysTest tests=5, SecretRunTest tests=9, HidHubTest tests=18 (5 new), HidItemTest 9, PromptFlowTest 13: all failures=0
    - `grep -n "data class Secret" app/src/main/java/com/claudesk/companion/hid/HidItem.kt` → exit 1 (none)
  - [x] verify-self — runner subagent, then a fresh runner re-check of the in-place fix (2026-12-12)
    - [x] scope: no user-facing surface — evidence: `git diff --quiet HEAD -- app/src/main/java/com/claudesk/companion/ui/` → ui/ unchanged
    - [x] verify-auto.sh + the new tests — evidence: the gate → exit 0 "verify-auto: OK"; forced `testDebugUnitTest --rerun-tasks` → 571 tests in 40 suites, 0 failures (UnlockKeysTest 5, SecretRunTest 9, HidHubTest 18). Each listed sub-point has an asserting test. The dequeue-refusal zeroing is covered by `finish` always zeroing (SecretRunTest) plus `execSecret`'s refusal branch calling `finish(Refused)`, which is checked by reading the code only.
    - [x] in-place fix: the runner found a secret queued to a HID thread that never runs it was never zeroed. The safety deadline now finishes it as NotRunning (zeroed), asserted by HidHubTest's deadline test, and a fresh runner re-checked it (PASS: zeroed exactly once at deadline+1 ms, no deadlock). Following that runner's note, results at the deadline and on a refused second secret are now reported after the hub's lock is released (`expireLocked`); gate re-run → exit 0, HidHubTest 18/0 (fresh). See [SHORTCUT-2026-12-12].
    - [x] `data class Secret` absent — evidence: grep → exit 1, no output
    - [x] device, the integration boundary (the keyboard path through `HidHub.send`): `drive-keyboard.sh dry` → first run exit 1 on its stale row check only (FAILED-cosmetic). Fixed per P2.verify-human.1; the rerun → exit 0, "drive-keyboard dry: 0 failure(s)", 11 ok lines incl. "12 row keys + Launch Claudesk: clickable, ≥ 48 dp (126 px at 420 dpi)"
      - The row check runs before Gboard is up, but since M2 WP5 the row is drawn only while Gboard is visible (driver stale; ui/ untouched by this phase). The same `ui_nodes.py check-row 126` on the driver's Gboard-up dump passes all 13.
      - Every input-path check passed: "Launch Claudesk: 12 items", "⌘ + Gboard s → one chord", "locked ⌘: two Gboard s → two chords", "hold ← 1 s → 15 keys (≈ 13 expected)".
      - No "secret" or "typing the password" line in logcat.
      - Output: /private/tmp/claude-501/s/856219695648/scratchpad/m3wp4-p2/drive-keyboard.out. Backlog: SURFACE-2026-12-12-DRIVE-KEYBOARD-ROW-CHECK-BEFORE-GBOARD.
  - [x] verify-human (operator, 2026-12-12)
    - [x] P2.verify-human.1 (decision): the stale row check in `drive-keyboard.sh dry`: fix now or backlog? Operator: **fix now**. Done: the row check moved after `keyboard_up` (the row exists only while Gboard is up, since M2 WP5); the header was updated; rerun → exit 0, 0 failures.
  - [x] verify-codify
    Test scope: full — suite not long (runtimes.md: `./scripts/verify-auto.sh` Last 53s cold)
    - Added:
      - `SecretRun.dispatch` (the HID thread's refused-vs-typed decision, moved out of `HidService.execSecret` so it is testable) + 2 SecretRunTest cases: a link not ready → refused, zeroed, never typed, with the refusal's log/notice/connect actions still run; a link ready → typed, only the non-send actions run.
      - HidHubTest: results are reported outside the hub's lock (another thread can take it from inside the callback), at the deadline and for a refused second secret.
    - Consuming surface (keyboard input path): `probes/m2wp4/drive-keyboard.sh dry` (row check fixed; exit 0).
    - evidence: `zsh -lc './scripts/verify-auto.sh'` → exit 0 "verify-auto: OK"; unit tests total=574 failures=0 (SecretRunTest 11, HidHubTest 19)

- [x] Phase 3: HidUnlocker and the Unlock key
  **Relevance check (before Phase 3):**
  - Requester still needs this: yes
  - Requirements unchanged: yes
  - Solution still feasible: yes (Phases 1–2 in place)
  - No superior alternative discovered: yes
  **Verdict:** proceed
  **As built (P3.1–P3.6):**
  - `unlock/Unlocker` + `HidUnlocker` (send/notice injectable) + `UnlockMessages` (counts only, "1 character" singular);
  - `unlock/UnlockSteps` + `UnlockEnd` over Phase 1's `PromptFlow`;
  - `ui/keyboard/UnlockKey.kt`: `UnlockKeyModel` (pure) + the `UnlockKey` composable next to Launch Claudesk. The dry run does not enable it: a dry-run unlock needs the link up, like a real one.
  - `GatePort` moved to `secrets/BiometricGate.kt` (shared by the sheet and the key).
  - `probes/m3wp4/drive-unlock.sh keys|capture` + its offline self-test (wired into `probes/test-check-probes.sh`).
  - `Unlock` added to the input-safety pins' HID labels (+ a pin self-test case).
  - UnlockFlowTest (14).
  **Observable outcomes:**
  - CLI: `./scripts/verify-auto.sh` exits 0, including:
    - `HidUnlockerTest`: no Return/Enter usage in anything enqueued, for every allowed character; a refused password enqueues nothing and reports why;
    - the controller's Unlock tests over fakes: success → one Secret; TryAgain → a fresh `beginUnlock`; Cancelled → nothing sent; NothingStored / Invalidated → the sheet is requested; lockout → the lockout message; dispose mid-flow → nothing sent;
    - `UnlockKeyModel` (pure): Stored + ready → enabled; Stored + not ready → disabled; Empty / Invalidated → enabled, opens the sheet.
  - CLI (device, state-changing: `installDebug`, dry run on, debug app only, vault empty, link down via `--ez hidDisconnect true`): a uiautomator dump in Keyboard & mouse mode shows an "Unlock" node next to "Launch Claudesk". A banner-gated `dry_tap` on it opens the sheet (its title is in the dump), and no `prompt result=` line is logged (no prompt opened).
  - CLI (device, dry run, link down, the operator's dummy password stored): the "Unlock" node is `enabled=false`.
  - CLI (device, dry run, link ready, the operator passes the biometric): the capture has exactly one `HID dry-run: secret: N keys` line (N = the dummy's length, which the operator tells the agent) and `prompt result=authenticated`; the dummy string appears nowhere in logcat; the strip node reads "Password typed (N characters). Press ⏎ to log in."
  - CLI: `scripts/check-ui-safe-area.sh com.claudesk.companion.debug "Unlock"` exits 0.
  - CLI (device): logcat has no `prompt` line from resume, link-ready or recomposition alone (the prompt opens only on the tap): relaunch the app with a password stored, then wait 5 s, and no prompt line appears.
  **Alignment questions:**
  - The Unlock key next to Launch Claudesk, and an empty or "set again" vault opening the sheet, in action: still what you want?
  - No progress display during the run (up to ~8 s for 128 characters), and in the dry run the strip still says "Password typed…": fine as is?
  - [x] P3.1 `unlock/Unlocker` interface + `HidUnlocker`: `UnlockKeys.from(password)` → `HidHub.sendSecret` → map `SecretResult` to the strip text (typed / dropped after N of M / not ready / not running). It never adds Return
  - [x] P3.2 The controller gains the Unlock flow (`beginUnlock` → prompt `PromptCopy.UNLOCK` → `withPassword { unlocker.unlock(it) }`), with TryAgain, Cancelled, lockout, Invalidated / NothingStored → "open the sheet", and dispose
  - [x] P3.3 `UnlockKeyModel` (pure enable/route rule) + the Unlock button in `KeyboardMode` next to Launch Claudesk; it opens `MacPasswordSheet` when it routes to the sheet; the prompt only from `onClick`
  - [x] P3.4 Strip messages (typed, dropped, lockout, invalidated) via `HidHub.setNotice` or the strip's own notice path; counts only
  - [x] P3.5 Device driver `probes/m3wp4/drive-unlock.sh` (sources `lib-adb-guard.sh`, `dry_tap` only, no Mac focus): the empty-vault → sheet check, the disabled-when-down check, and a capture window for the operator's biometric dry-run unlock with a count-only log assertion. Pinned by `check-adb-input-safety.sh`
  - [x] P3.6 Unit tests (HidUnlocker, controller Unlock, UnlockKeyModel)
  - [x] verify-auto — evidence (2026-12-12; run after the last edit):
    - `zsh -lc './scripts/verify-auto.sh'` → exit 0 "verify-auto: OK" (ktlint, lint, unit tests incl. UnlockFlowTest 14/0, build, manifest guard, input-safety pins: "7 input-sending script(s) checked, 5 HID-button script(s)")
    - `bash probes/m3wp4/test-drive-unlock.sh` → 5 passed, 0 failed (usage exits; the release app is refused before any adb call)
    - `bash scripts/test-check-adb-input-safety.sh` → 80 passed (new: a direct tap on the Unlock key is caught)
    - `bash probes/test-check-probes.sh` → exit 0, 74 passed, 0 failed (114 s)
    - Re-run after the P3.verify-human.3 back-loop ("⏎ Log in", 2026-12-12): `verify-auto.sh` → exit 0 "verify-auto: OK" (UnlockFlowTest 18/0, HidHubTest 20/0); `test-drive-unlock.sh` → 6 passed; `test-check-adb-input-safety.sh` → 81 passed (a direct tap on '⏎ Log in' is caught); `test-check-probes.sh` → exit 0, 74 passed
  - [x] verify-self — runner subagent (run 1 interrupted when the operator used the phone) + a drive-unlock keys re-run (2026-12-12). The operator-biometric capture is surfaced to verify-human.
    - [x] gate + UnlockFlowTest coverage — evidence: `verify-auto.sh` → exit 0; UnlockFlowTest 14/0, each sub-point asserted (L72 success, L97 TryAgain, L111 Cancelled/Lockout/Error, L124/L134 NothingStored/Invalidated → sheet, L157 dispose, L168 no Return for all 95, L177 refusal, L214 the key's view table). Gap: `UnlockKeyModel.endMessage(PromptClosed(Lockout))` is untested (the pieces are tested) → add at codify.
    - [x] Unlock disabled with a dummy stored and the link down — evidence: drive-unlock keys "ok - a password stored, the link down: Unlock is disabled"; ui.xml Unlock [508,425][768,551] enabled="false"
    - [x] Unlock next to Launch Claudesk — evidence: "ok - Unlock sits next to Launch Claudesk (same row)"
    - [x] safe area — evidence: `check-ui-safe-area.sh com.claudesk.companion.debug "Unlock"` → exit 0, 17 nodes inside y 121–2337
    - [x] no self-opening prompt — evidence: relaunch with the dummy stored and the link up ("Connected to the Mac"), ~8 s: logcat 0 "prompt" lines; /private/tmp/claude-501/s/856219695648/scratchpad/m3wp4-p3/keyboard-mode.png shows no prompt
    - [x] Keyboard & mouse regression — evidence: `drive-keyboard.sh dry` → exit 0, 0 failures (row + Launch Claudesk ≥ 48 dp, chords, lock, repeat)
    - [x] align (CAPTURED): Unlock next to Launch Claudesk — evidence: /private/tmp/claude-501/s/856219695648/scratchpad/m3wp4-p3/keyboard-mode.png (top row [Launch Claudesk] [Unlock] [Speed]; strip "Connected to the Mac")
    - [x] drive-unlock keys (re-run with the phone idle, operator's "go") — evidence: `bash probes/m3wp4/drive-unlock.sh keys com.claudesk.companion.debug /private/tmp/claude-501/s/856219695648/scratchpad/m3wp4-p3/unlock-run2` → exit 0 "drive-unlock keys: OK", 14 ok lines incl.:
      - "the link up: Unlock becomes enabled";
      - "no prompt opened by itself in the 5 s after the link was ready";
      - "a tap on Unlock opens the biometric prompt: Window{… BiometricPrompt}";
      - "the prompt shows 'Unlock the Mac'" / "'Types your Mac password. No Enter.'";
      - "logcat: prompt result=dropped (closed)";
      - "no secret sent without a biometric";
      - "deleted the dummy (debug app)";
      - "nothing stored: a tap on Unlock opens the Mac password sheet ('Not set')";
      - "no prompt with nothing stored";
      - "logcat carries no length".
    - [x] align (CAPTURED): an empty vault → Unlock opens the sheet — evidence: the ok line above; /private/tmp/claude-501/s/856219695648/scratchpad/m3wp4-p3/unlock-run2/ui.xml (the sheet opened from Unlock, "Not set")
    - [x] dry-run unlock with the operator's biometric — evidence: P3.verify-human.1 and .3 captures (one `secret: 6 keys` line each, `prompt result=authenticated`, strip "Password typed (6 characters). Press ⏎ to log in.", no length in logcat)
    - [x] Re-run after the "⏎ Log in" back-loop, with the fixed buffer-reading driver (runner subagent, 2026-12-12):
      - `drive-unlock.sh keys` → exit 0, incl.:
        - "a password stored, the link down: Unlock is disabled";
        - safe area 18 nodes;
        - "no prompt opened by itself in the 5 s after the link was ready" (buffer-read; the run's only prompt line is the `dropped (closed)` after the tap);
        - "no '⏎ Log in' offer with nothing typed";
        - the prompt shows "Unlock the Mac" / "Types your Mac password. No Enter.";
        - `dropped (closed)`;
        - "no secret sent without a biometric".
      - `drive-keyboard.sh dry` → exit 0.
      - The dummy is kept (vault-a.bin).
      - Logs: /private/tmp/claude-501/s/856219695648/scratchpad/m3wp4-p3b/
    - [x] "⏎ Log in" after a dry-run Unlock: one Return, then "Unlock" again — evidence: the operator's capture run (P3.verify-human.3)
  - [x] verify-human (operator, 2026-12-12; one back-loop for "⏎ Log in")
    - [x] P3.verify-human.1 (happy path, needs you: biometric): set a dummy again in the debug app, then a dry-run Unlock with fingerprint or face while `drive-unlock.sh capture` watches. Expect one `secret: N keys` line, and the strip "Password typed (N characters). Press ⏎ to log in." Alignment: the key's place next to Launch Claudesk (keyboard-mode.png), an empty vault opening the sheet (driver run 2), no progress display during the run, and the dry run still saying "Password typed…": still what you want? — operator: pass ("all good"); logcat 19:51:29 `prompt result=authenticated` → `HID dry-run: secret: 6 keys`, nothing else about the password (capture driver FAIL was its own unflushed-file bug, see Discoveries). UX follow-up: ⏎ is two taps away after the password is typed (Type here → ⏎).
    - [x] P3.verify-human.2 (AC-3.8, needs you: the Mac's lock screen): dry run off, link ready, dummy stored. You lock the Mac (⌃⌘Q) → Unlock → biometric → N dots, nothing submitted → ⏎ on the modifier row → the field shakes. — operator: pass ("all good", 2026-12-12)
    - [x] P3.verify-human.3 (operator UX change, 2026-12-12): ⏎ is two taps away after the password is typed (Type here → ⏎ on the modifier row). — re-verified: operator "yes, it's good" (they tapped ⏎ Log in themselves). Capture logcat:
      - 20:09:33.992 `prompt result=authenticated`;
      - 20:09:34.043 `HID dry-run: secret: 6 keys`;
      - 20:09:36.667 `HID dry-run: 1 items (keys=1 chords=0 waits=0 pointers=0)` (the operator's ⏎ Log in tap: one Return);
      - then the key read "Unlock" again.
      - The capture driver's own "⏎ Log in" check raced the operator's tap and reported FAIL (the key had already reverted): fixed at codify.
      - **Built (back-loop):**
        - `UnlockKeyModel.loginOffered` (60 s window, no other input since: `HidHub.inputSeq`, which counts send + pointer gestures but never secrets; link ready) + the `LogIn` action / "⏎ Log in" label. `HidUnlocker.onTyped` arms it on `Typed` only.
        - The key's tap sends `HidItem.Key(ENTER)` and ends the offer. The strip copy stays "Press ⏎ to log in.".
        - "⏎ Log in" is added to the input-safety HID labels.
        - `drive-unlock.sh`: `keys` keeps the dummy and checks there is no offer with nothing typed; a new `empty` mode does the delete → sheet check; `capture` taps ⏎ Log in (dry run) and checks one Return, then "Unlock" again.
        - Tests: UnlockFlowTest 18 (+4), HidHubTest 20 (+1), driver self-test 6, pins self-test 81.
      - **Decision (operator):** "Unlock becomes ⏎". After a `Typed` result the Unlock key turns into "⏎ Log in" for 60 s. One tap sends Return, still a separate, deliberate press (condition 5 forbids an automatic Enter only).
      - It reverts to Unlock after that tap, after 60 s, on any other input, or on a link drop.
      - Rejected options: a ⏎ button in the strip; an always-on ⏎ key; keep as is.
      - Design prior recorded (operator: "record the prior"): `next-step-under-the-thumb` in design-priors.md.
  - [x] verify-codify
    Test scope: full — last phase
    - Already codified during the phase: UnlockFlowTest 18 (the Unlock flow, HidUnlocker never Return, the key's rules incl. "⏎ Log in"'s window, input and link-drop ends, lockout message), HidHubTest 20 (the input count), the pins (a direct tap on Unlock / '⏎ Log in' is caught), the drive-unlock self-test 6.
    - Consuming surface (Keyboard & mouse mode): `probes/m3wp4/drive-unlock.sh keys|empty|capture` + `drive-keyboard.sh dry`. This codify:
      - fixed `capture`'s race with an operator's own ⏎ Log in tap (one Return after the secret, key back to "Unlock" → ok);
      - ran `empty` → exit 0: the dummy was deleted; with nothing stored Unlock opens the sheet; no prompt. The debug vault is now empty.
    - evidence:
      - `zsh -lc './scripts/verify-auto.sh'` → exit 0 "verify-auto: OK"; unit total=593 failures=0;
      - `bash probes/test-check-probes.sh` → exit 0, 74 passed, 0 failed;
      - `bash probes/m3wp4/drive-unlock.sh empty …` → "drive-unlock empty: OK" (/private/tmp/claude-501/s/856219695648/scratchpad/m3wp4-p3b/empty).

## Ship
- **Shipped:** 2026-12-12, local `main` (no remote). Phase commits c963e3e (Phase 1), 593bb95 (Phase 2), fd92357 (Phase 3).
- **Cleanup:** the tree was clean; no TODO/FIXME or debug output in the changed files (only `mktemp` name templates).
- **Full suite:** reused the last-phase codify run (`Test scope: full — last phase`, unit total=593 failures=0; `test-check-probes.sh` 74/0). Nothing changed since. Gate re-run at ship → "verify-auto: OK".

## Current Node
- **Path:** Feature > finalized (archived 2026-12-12)
- **Active scope:** none
- **Blocked:** none
- **Unvisited:** none (next: session-reflect)
- **Open discoveries:** none for this feature. Carried in the backlog: SURFACE-2026-12-12-DRIVERS-READ-UNFLUSHED-LOGCAT-FILE and the WP4 code-quality pointer (its MAJOR to fix before WP5).

## Code-Quality Review

_Reviewer subagent, ship 118de65 (window c963e3e^..118de65), 2026-12-12. drive_mode=autopilot → the MAJOR and the MINORs are auto-backlogged to `backlog-quality-findings.md` → `# m3-wp4-unlock-key — 2026-12-12` (pointer in `backlog.md`)._

### Strengths
- `PromptFlow` + `PromptSteps` + `FlowThreads` take the begin → prompt → use sequence out of Compose, on threads that don't belong to a screen. This fixes both WP3 MAJORs. Disposal is tested at every stage, and `SetSteps.release()` is the single place the password copy is zeroed.
- `HidItem.Secret`:
  - is deliberately not a data class, with a redacted `toString`;
  - `finish()` zeroes every time and reports once;
  - `steps()` refuses it, and `reportCount()` counts without expanding.
- `HidHub.sendSecret` / `typingSecret` report outside the lock (pinned by `hubLockFree()`), have a deadline safety net, and refuse other input visibly instead of buffering it.
- `UnlockKeys` checks `PasswordRule` and then a printable-only mapper, so no Return, Tab or Esc can come from the password. A test pins it for every allowed character.
- The shell side follows the conventions:
  - the pins are extended for `Unlock` / `⏎ Log in`;
  - the driver refuses the release package before any adb call, proven with a stub `adb`;
  - here-string greps throughout.
- `VaultFailure.STALE` tells a caller race apart from a Keystore refusal.

### Issues
**CRITICAL**
- (none)

**MAJOR**
- [SecretRun.kt:76, HidService.kt:576] The per-key `link.ready()` check can't see a drop during a run: the Bluetooth callbacks are posted to the same HID thread that `SecretRun.run` blocks. In practice the guard is `sendReport` failing. The KDocs and a fake-link test overstate the check. Fix: reword the docs, or make the check real with a volatile flag written straight from the callback. → SURFACE-2026-12-12-QUALITY-LINK-CHECK-CANT-SEE-MIDRUN-DROP

**MINOR**
- [PromptFlow.kt:106] Dead `Run.completing` field. → …-PROMPTFLOW-DEAD-COMPLETING-FIELD
- [BiometricGate.kt:94] `GatePort.launch` is silent on a null gate, which leaves the run stuck busy (WP3 handled this case). → …-GATEPORT-NULL-GATE-SILENT
- [HidHub.kt:175] If the HID thread is only late, a deadline expiry shows "Keyboard service not running", and input is unblocked while the rest of the run may still send zeroed reports. → …-DEADLINE-MESSAGE-WRONG-IF-LATE
- [KeyMapper.kt:51] `packedPrintable` allocates an un-zeroable `HidItem.Key` per character. → …-PACKEDPRINTABLE-ALLOCATES-KEY
- [UnlockKey.kt:49] `UnlockKeyModel` lives in the composable's file and is tested from `unlock/`. → …-UNLOCKKEYMODEL-FILE-AND-TEST-PLACEMENT
- [UnlockKey.kt:161, MacPasswordSheet.kt:89] The GatePort/PromptFlow/gate/SideEffect/dispose wiring is copied into both screens; a `rememberPromptFlow` helper would hold it in one place. → …-PROMPTFLOW-WIRING-DUPLICATED
- [HidHubTest.kt:41] `reset()` leaves `secretInFlight` set if a test fails early. → …-HIDHUBTEST-RESET-LEAVES-SECRET-IN-FLIGHT

### Assessment
A solid feature that leaves the codebase better. The `PromptFlow` extraction fixes WP3's two MAJORs properly, and the password path is defensive as the M3 rules require:
- one atomic secret item;
- logs and messages carry counts only;
- Return is impossible by construction;
- the release package is refused by the driver;
- the pins are extended.

The one real weak point is a claim, not a bug: the per-key link check can't see a drop during a run, and the actual protection is `sendReport` failing. The rest is polish.

### If you disagree
Mark a finding `[DISMISSED]` here before `feature-finalize` archives this WIP.

## Retrospect
- **What changed in our understanding:**
  - The WP3 cleanup bug came from tying cleanup to a screen's coroutine scope. Moving the sequence to process-wide threads fixed it structurally, not by adding a `finally`.
  - `adb logcat >file &` can hold quiet lines unflushed. That can make an absence check pass vacuously, which is a driver-wide risk, not a one-off.
  - The per-key link check can't see a drop during a run, because the callbacks share the blocked HID thread (review MAJOR).
- **Assumptions that held:** one `PromptFlow` serves Set and Unlock; a single `Secret` queue item keeps other input out; the dry run plus phone-only drivers covered everything but the biometric and the Mac's lock screen; 40 ms pacing typed 6 characters cleanly at the lock screen.
- **Assumptions that were wrong:**
  - "Press ⏎ on the modifier row" was assumed one tap away. It is two (Type here, then ⏎), because the row shows only with Gboard up. The operator chose the "⏎ Log in" key.
  - "WP4 must wait for WP1": the operator preferred building now and checking at the lock screen.
- **Approach delta:**
  - A lock-screen check with a dummy password (AC-3.8) replaced "no live check until WP5".
  - `drive-unlock.sh` gained `empty` (the delete step moved out of `keys`) and buffer-read waits.
  - One verify-human back-loop added "⏎ Log in" and the prior `next-step-under-the-thumb`.
  - Two in-place verify-self fixes in Phase 2: secret zeroing at the deadline, and results reported outside the lock.

## Closure
> **Feature complete:** M3 WP4 (Unlock key + HidUnlocker) has shipped. In Keyboard & mouse mode, Unlock plus a fresh fingerprint or face types the stored Mac password over Bluetooth, never pressing Enter, and then offers "⏎ Log in" for 60 s for a separate deliberate tap. Seen in action at the Mac's lock screen with a dummy password; the FileVault test rides on the next natural restart (WP1 + WP5).

Requester = operator — closure notice for self-record.

## Discoveries
- [SURFACED-2026-12-12] feature-spec — arch.md exceeds size guard (323 lines), truncated to first 100 (plus the targeted "Milestone 3 design detail" and "Security model" sections). Consider summarizing.
- [PLAN-AMEND-2026-12-12] Phase 2 verify-self — added the consuming-surface outcome (drive-keyboard.sh dry) the plan lacked for the integration boundary (HidHub.send / HidService.enqueue on the keyboard path), instead of an F9b back-loop that would only have added the same line.
- [SHORTCUT-2026-12-12] P2.4 — at HidHub's safety deadline the in-flight secret is now finished as NotRunning (keys zeroed), closing verify-self's finding that a secret queued to a HID thread that quits without running it was never zeroed. The fix extends P2.4's `typingSecretLocked`; HidHubTest's deadline test asserts the zeroing; re-verified by a fresh verify-self runner.
- [SURFACED-2026-12-12] Phase 2 verify-self — `drive-keyboard.sh dry`'s row check runs before Gboard is up and fails since M2 WP5 (driver stale, product fine) → backlog SURFACE-2026-12-12-DRIVE-KEYBOARD-ROW-CHECK-BEFORE-GBOARD.
- [RESOLVED-2026-12-12] SURFACE-2026-12-12-DRIVE-KEYBOARD-ROW-CHECK-BEFORE-GBOARD fixed in Phase 2 (operator: fix now). feature-finalize emits its `**Backlog resolved:**` line and deletes the backlog entry.
- [SURFACED-2026-12-12] Phase 3 verify-human — `drive-unlock.sh capture` missed its one `HID dry-run: secret: 6 keys` line: `adb logcat -s … >file &` left the few quiet lines unflushed until the stream was stopped. The line was in the phone's buffer, followed `prompt result=authenticated` at 19:51:29, and the product was fine. Fixed in the driver: waits and `since` read `adb logcat -d` (the buffer) instead of the streamed file. Consequence: drive-unlock keys run 2's absence checks ("no prompt by itself", "no secret without a biometric", "no prompt with nothing stored") may have read an unflushed file → re-run keys with the fixed driver after the lock-screen check (it deletes the dummy). drive-sheet.sh and drive-keyboard.sh use the same streamed-file pattern: same risk for their absence checks → backlog.
