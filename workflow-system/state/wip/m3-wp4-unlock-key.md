---
drive_mode: autopilot
---

# Feature: M3 WP4 — Unlock key and HidUnlocker

**Workflow:** feature
**State:** verify-codify (phase 2 complete)
**Created:** 2026-12-12
**Entry:** spec (complex feature)
**WBS:** `workflow-system/product/wbs.md` → WP4 (tasks 4.1–4.6). Design: `arch.md` → "Milestone 3 design detail" → Unlocker, UI; "Security model" condition 5.

## Problem Statement

The phone can store the Mac password (WP2 + WP3) but can't use it yet. At a cold-booted Mac's FileVault screen, with no keyboard, the operator needs one tap plus a fresh fingerprint or face check to type the stored password over the M2 Bluetooth HID link. The phone never presses Enter.

Two things come first, because the Unlock flow reuses them:
- **WP3's 2 review MAJORs.** `MacPasswordSheet`'s Set flow (begin → prompt → use, the "Try face again" retry, dispose cleanup) is untested procedural code inside the composable. If the sheet closes during `beginStore`, the Save copy of the password is never zeroed and the new key is never abandoned.
- **A tested controller.** Unlock needs the same begin → prompt → use sequence, so it should reuse a tested one rather than copy the untested one into the higher-stakes path.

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

- [ ] Phase 3: HidUnlocker and the Unlock key  <!-- status: in-progress -->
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
  - [ ] P3.1 `unlock/Unlocker` interface + `HidUnlocker`: `UnlockKeys.from(password)` → `HidHub.sendSecret` → map `SecretResult` to the strip text (typed / dropped after N of M / not ready / not running). It never adds Return  <!-- status: NOT-STARTED -->
  - [ ] P3.2 The controller gains the Unlock flow (`beginUnlock` → prompt `PromptCopy.UNLOCK` → `withPassword { unlocker.unlock(it) }`), with TryAgain, Cancelled, lockout, Invalidated / NothingStored → "open the sheet", and dispose  <!-- status: NOT-STARTED -->
  - [ ] P3.3 `UnlockKeyModel` (pure enable/route rule) + the Unlock button in `KeyboardMode` next to Launch Claudesk; it opens `MacPasswordSheet` when it routes to the sheet; the prompt only from `onClick`  <!-- status: NOT-STARTED -->
  - [ ] P3.4 Strip messages (typed, dropped, lockout, invalidated) via `HidHub.setNotice` or the strip's own notice path; counts only  <!-- status: NOT-STARTED -->
  - [ ] P3.5 Device driver `probes/m3wp4/drive-unlock.sh` (sources `lib-adb-guard.sh`, `dry_tap` only, no Mac focus): the empty-vault → sheet check, the disabled-when-down check, and a capture window for the operator's biometric dry-run unlock with a count-only log assertion. Pinned by `check-adb-input-safety.sh`  <!-- status: NOT-STARTED -->
  - [ ] P3.6 Unit tests (HidUnlocker, controller Unlock, UnlockKeyModel)  <!-- status: NOT-STARTED -->
  - [ ] verify-auto  <!-- status: NOT-STARTED -->
  - [ ] verify-self  <!-- status: NOT-STARTED -->
  - [ ] verify-human  <!-- status: NOT-STARTED -->
    - [ ] Dry-run Unlock on the phone: the operator sets a dummy password, taps Unlock, passes fingerprint or face, and sees "Password typed (N characters)…"  <!-- status: NOT-STARTED -->
    - [ ] **AC-3.8 lock-screen check** (~1 min):
      1. Dry run off, link ready, dummy stored. The operator locks the Mac themselves (⌃⌘Q).
      2. Unlock → biometric → N dots in the password field, nothing submitted.
      3. ⏎ on the modifier row → the field shakes.  <!-- status: NOT-STARTED -->
  - [ ] verify-codify  <!-- status: NOT-STARTED -->

## Current Node
- **Path:** Feature > Phase 3 > P3.1
- **Active scope:** P3.1 (Phase 2 complete 2026-12-12: verify-codify done)
- **Blocked:** none
- **Unvisited:** ship → review-quality → finalize (after Phase 3)
- **Open discoveries:** SURFACE-2026-12-12-DRIVE-KEYBOARD-ROW-CHECK-BEFORE-GBOARD resolved in Phase 2 (finalize to record and delete)

## Discoveries
- [SURFACED-2026-12-12] feature-spec — arch.md exceeds size guard (323 lines), truncated to first 100 (plus the targeted "Milestone 3 design detail" and "Security model" sections). Consider summarizing.
- [PLAN-AMEND-2026-12-12] Phase 2 verify-self — added the consuming-surface outcome (drive-keyboard.sh dry) the plan lacked for the integration boundary (HidHub.send / HidService.enqueue on the keyboard path), instead of an F9b back-loop that would only have added the same line.
- [SHORTCUT-2026-12-12] P2.4 — at HidHub's safety deadline the in-flight secret is now finished as NotRunning (keys zeroed), closing verify-self's finding that a secret queued to a HID thread that quits without running it was never zeroed. The fix extends P2.4's `typingSecretLocked`; HidHubTest's deadline test asserts the zeroing; re-verified by a fresh verify-self runner.
- [SURFACED-2026-12-12] Phase 2 verify-self — `drive-keyboard.sh dry`'s row check runs before Gboard is up and fails since M2 WP5 (driver stale, product fine) → backlog SURFACE-2026-12-12-DRIVE-KEYBOARD-ROW-CHECK-BEFORE-GBOARD.
- [RESOLVED-2026-12-12] SURFACE-2026-12-12-DRIVE-KEYBOARD-ROW-CHECK-BEFORE-GBOARD fixed in Phase 2 (operator: fix now). feature-finalize emits its `**Backlog resolved:**` line and deletes the backlog entry.
