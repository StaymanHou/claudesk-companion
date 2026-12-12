---
drive_mode: autopilot
---

# Feature: M3 WP3 — Biometric prompt and the Mac password sheet

**Workflow:** feature
**State:** verify-codify (phase 1 complete)
**Created:** 2026-12-12
**Entry:** plan (small/simple). The design is already fixed in `arch.md` → "Milestone 3 design detail" (Biometric prompt, UI) and in WBS 3.1–3.5, so a spec would repeat them.
**WBS:** Milestone 3, WP3. Depends on WP2 (shipped daab893). WP4 (Unlock key) consumes it.

## Problem Statement
WP2 built the vault with no caller. WP3 adds the first callers:
- the **biometric prompt** (`androidx.biometric` 1.4.0, launcher API, strong biometric only, no device-credential fallback, a "Try face again" retry);
- the **Mac password sheet**, which sets, replaces and deletes the stored password, with `FLAG_SECURE` on while it is open and Delete behind a dialog.

This covers stored-password condition 2 (a fresh strong biometric for every use) and shows conditions 1, 3 and 4 in use.

Before any of that calls the vault, the 4 WP2 review MAJORs are fixed (backlog "Code-quality findings — m3-wp2-password-vault-core"):
- Keystore failures escape unhandled;
- there is no single vault owner;
- errors are thrown, not returned as sealed results;
- `check-vault-selftest.sh` has no committed self-test.

The reviewer: "cheap now, expensive once WP3 wires biometric callbacks."

**Back-loop re-check (F9b from Phase 1 verify-self, 2026-12-12):** problem statement unchanged. The MAJOR was "Keystore failures escape unhandled". verify-self found more of the same class: cleanup paths (`discard`, `delete`, `exists`) and a reused session's `doFinal` could still throw, and `store`'s `Failed` branch had no test. The fix stays within the vault's error contract.
**2nd back-loop re-check (2026-12-12):** problem statement unchanged. The same class again: `facts` misses `ProviderException`, and a stale unlock session could clear a newer password. Both are inside the vault's contract.

**Third-party check:** `androidx.biometric` is a Google library, not a service. The WP4b probe (`probes.md` §Pixel 8a catch-up) proved on the Pixel that a crypto-bound `BiometricPrompt` (the legacy class) unlocks the per-use StrongBox key with fingerprint and with face. The **new launcher API** (`rememberAuthenticationLauncher` + `CryptoObject`) and its **custom fallback** ("Try face again") are unprobed: they have been stable for 10 days and have thin docs (research.md). So P2.1 checks them in place first, and the launcher-specific parts are **provisional**. The fallback is the WBS's own: the legacy `BiometricPrompt` with `MainActivity : FragmentActivity`, recorded in arch if taken.

**Rules for this WP (M3 rules, CLAUDE.md):**
- **The real password never reaches the agent**, a probe, a test, a log or a commit. Device checks use an obvious dummy. The agent can type a dummy itself (Gboard taps in the dry run); anything past the biometric is set by the operator, with a dummy.
- **Logs carry states and counts only:** no characters, no lengths of a password, no key usages.
- **The agent can't pass a biometric.** Prompt checks past "the prompt opened" are verify-human.
- **The agent never sends input to the Mac.** WP3 sends nothing over HID. Phone-side device checks run the **debug** app, launched with `--ez hidDisconnect true --ez hidDryRun true` in one intent, so its HID service never takes the link from the release app and every tap is banner-gated (`dry_tap`).
- Vault Keystore work runs **off the main thread** from here on (WP2 MINOR SURFACE-2026-12-12-QUALITY-VAULT-SELFTEST-MAIN-THREAD: "WP3 shouldn't copy the pattern").

**Out of scope:**
- the Unlock key, `UnlockKeys`, `HidItem.Secret`, the decrypt-to-HID path (WP4); WP3 builds the decrypt prompt's *gate* but nothing types;
- the WP2 MINORs other than the two folded in below (newer-by-mtime, the test idiom stay in the backlog).

## Work Tree

- [x] Phase 1: Vault hardening (the 4 WP2 MAJORs) and one process-wide vault  <!-- status: done -->
  **Build-time adjustments (2026-12-12):**
  - The failure reasons are one enum, `VaultFailure` (`DEVICE_LOCKED` / `NO_BIOMETRIC` / `KEYSTORE` / `STORAGE`), carried by `VaultKeystoreError(failure)`. `STORAGE` was added for a blob write that fails.
  - `VaultKey` takes an `isDeviceLocked` lambda (`KeyguardManager.isDeviceLocked`, wired by `VaultHub`): the Keystore's own exceptions don't reliably say "locked".
  - A Refused or Failed `store` drops the session's new key at once (`abandon`), instead of leaving it for the next open, so a refused Replace keeps the old slot and nothing else.
  - An unreadable blob file (an `IOException` on read) reads as absent → `Invalidated`, the same as a malformed blob (the operator's WP2 decision).
  - The new self-test is wired into `probes/test-check-probes.sh` beside its siblings (the gate still doesn't run them: SURFACE-2026-12-09-QUALITY-GATE-SKIPS-GUARD-SELFTESTS).
  **Back-loop fix (F9b from verify-self P1.vs.2, 2026-12-12):**
  - `VaultKey.exists`/`delete` map `KeyStoreException` to `VaultKeystoreError`, so `generate`'s leading `delete` can't escape raw.
  - `PasswordVault.discard` is best-effort, never throws, and returns the failure. Cleanup paths (`abandon`, `invalidate`, `refresh`'s leftovers, the old slot after a Replace) ignore it, since a leftover is retried on the next open.
  - `clear()` returns `ClearResult` (`Cleared` / `Failed(reason)`) and re-reads the state when something stays, so it never shows "Not set" over a blob still on disk.
  - `FileBlobStore.clear` throws `IOException` when the delete fails, instead of returning silently.
  - `exists` lookups in `refresh`/`beginUnlock` sit inside the refusal catch: the password is kept.
  - **Sessions are single-use** (`used` flag): a second `store`/`withPassword` on the same session is `Failed(KEYSTORE)`. The Keystore already enforces this per biometric; the JDK fake allowed a reused decrypt, so the vault now mirrors it explicitly.
  - Tests: `FailingBlobStore` (write/clear failures), fake `refuseDoFinal`/`refuseExists`/`refuseDelete`, and 11 new cases (PasswordVaultTest 38/38).
  **2nd back-loop fix (F9b, 2026-12-12):**
  - `VaultKey` maps `ProviderException` in `facts` (`getKeySpec`), `key`, `exists` and `delete` as well, so every Keystore call leaves as our own type.
  - **Stale sessions are refused, never acted on:**
    - an `UnlockSession` whose slot isn't the stored one any more (a Replace or Delete happened since) → `Failed`, never `invalidate`;
    - a `StoreSession` begun before another Set/Replace/Delete completed (`base != current`) → `Failed`.
  - 5 new tests, plus a fake `refuseFacts` (PasswordVaultTest 43/43).
  **Observable outcomes:**
  - CLI: `zsh -lc './scripts/verify-auto.sh'` exits 0.
  - CLI: `zsh -lc './gradlew testDebugUnitTest --tests "com.claudesk.companion.secrets.*"'` exits 0. `PasswordVaultTest` covers, over fake modes added to `FakeVaultKeyStore`:
    - `beginStore()` returns `Ready(session)`, or `Failed(reason)` when key generation is refused (e.g. no biometric enrolled), and the state is unchanged;
    - `store(...)` returns `Stored`, `Refused(verdict)` for a password `PasswordRule` refuses (nothing generated or written), or `Failed(reason)`, and never throws;
    - `beginUnlock()` returns `Ready(session)` / `NothingStored` / `Invalidated` / `Failed(reason)`, and never returns null or throws;
    - **key vanished while open** (the alias is deleted under a live vault, e.g. the screen lock was removed): `beginUnlock()` → `Invalidated`, the vault is cleared, and there is no NPE;
    - **cipher init refused** (a `GeneralSecurityException` other than invalidation, e.g. the phone is locked): `beginUnlock()` → `Failed(DeviceLocked or Keystore)`, and the stored password is **kept**. At construction, the same refusal leaves the vault `Stored`, not crashed and not cleared;
    - `withPassword(...)` returns `Ok(value)`, or `Invalidated` for a tampered or unreadable blob (the vault is cleared). The password array is zeroed afterwards in every branch, including when the block throws.
  - CLI: `grep -n "as SecretKey" app/src/main/java/com/claudesk/companion/secrets/VaultKey.kt` finds no unchecked cast of a nullable `getKey`.
  - CLI: `grep -rn "PasswordVault(" app/src/main/java` finds exactly one construction site (the process-wide holder), and `grep -rn "VaultKey.vault(" app/src/main/java` finds none.
  - CLI: `bash scripts/test-check-vault-selftest.sh` exits 0. Its fixtures: good → 0; `unauthenticatedUse=allowed` → 1; `security=TEE` → 1; `refusedBy=` any exception other than `IllegalBlockSizeException`/`UserNotAuthenticatedException` → 1; no line → 2.
  - CLI (state-changing, debug app on the Pixel: a throwaway `vault-selftest` key is created and deleted, never the vault's slots): `bash scripts/check-vault-selftest.sh` exits 0 ("vault self-test: OK"), and the release app is back in focus afterwards.
  **Alignment questions:**
  - none. These are code-quality fixes behind the vault's API; the operator first sees their effect in Phase 2's sheet.
  - [x] P1.1 `VaultKey`: `key(alias)` returns null for a missing alias, and the cipher builders map it to `KeyInvalidated`. Any other `GeneralSecurityException` at cipher init or key generation becomes our own `VaultKeystoreError(kind)`, with `kind` = `DeviceLocked` (a `UserNotAuthenticatedException` or "locked" refusal under `setUnlockedDeviceRequired`) / `NoBiometric` (generation refused because none is enrolled) / `Other`. The cause is kept for logcat by class name only. `VaultKeyStore`'s KDoc names both exceptions.  <!-- status: done -->
  - [x] P1.2 `PasswordVault` returns sealed results (`BeginStore`, `StoreResult`, `BeginUnlock`, `UnlockResult<T>`, `VaultFailure`) in place of `require`, `IllegalStateException`, a rethrown `AEADBadTagException` and `null`. `beginUnlock` checks `exists()`. A refused init at `refresh()` keeps `Stored` (the stored password is fine; Unlock reports the refusal when it's tapped). `refresh()` becomes `internal`, and the public methods are `@Synchronized`.  <!-- status: done -->
  - [x] P1.3 `secrets/VaultHub.kt`: one process-wide vault (`VaultHub.vault(context)`, lazy, on `applicationContext`), like `HidHub`. It replaces `VaultKey.vault(context)`. Its KDoc states the single-instance rule: a second instance's `refresh()` would delete an in-flight Set's key.  <!-- status: done -->
  - [x] P1.4 `FakeVaultKeyStore` modes (`vanish(alias)`, `refuseInit(kind)`, `refuseGenerate(kind)`) and the `PasswordVaultTest` cases above. Existing cases are moved to the sealed results, not deleted.  <!-- status: done -->
  - [x] P1.5 `scripts/test-check-vault-selftest.sh` with saved-log fixtures under `scripts/fixtures/vault-selftest/` (or inline heredocs, as the sibling self-tests do). `check-vault-selftest.sh` also asserts `refusedBy=IllegalBlockSizeException|UserNotAuthenticatedException` (resolves MINOR SURFACE-2026-12-12-QUALITY-VAULT-SELFTEST-REFUSAL-TOO-BROAD, same file).  <!-- status: done -->
  - [x] verify-auto  <!-- status: done -->
    — evidence (re-run after the 2nd F9b fix): `zsh -lc './scripts/verify-auto.sh'` → exit 0, "verify-auto: OK" (7 s); all unit tests 511, 0 failures; PasswordVaultTest 43/43; every `GeneralSecurityException` catch in VaultKey.kt is paired with a `ProviderException` catch (5 sites)
    — evidence (re-run after the 1st F9b fix): `zsh -lc './scripts/verify-auto.sh'` → exit 0, "verify-auto: OK" (8 s); all unit tests 506, 0 failures; PasswordVaultTest 38/38; manifest guard 6 permissions OK; input-safety pins OK
    — evidence (first run, before the F9b fix): `zsh -lc './scripts/verify-auto.sh'` → exit 0, "verify-auto: OK" (7 s warm: ktlint, lintDebug, all unit tests, assembleDebug; manifest guard "checked 6 requested permission(s) … OK"; input-safety pins OK)
    — evidence: `gradlew testDebugUnitTest --tests "com.claudesk.companion.secrets.*"` → exit 0; PasswordVaultTest 27/27 (21 moved to sealed results + 6 new failure cases), PasswordRuleTest 8, VaultBlobTest 6, BackupRulesTest 2
    — evidence: `grep -n "as SecretKey" secrets/VaultKey.kt` → no match (exit 1; the cast is now `as? SecretKey` → `KeyInvalidated`)
    — evidence: `grep -rn "PasswordVault(" app/src/main/java` → one construction site, `VaultHub.kt:25`; `grep -rn "VaultKey.vault("` → none (exit 1)
    — evidence: `bash scripts/test-check-vault-selftest.sh` → exit 0, "13 passed, 0 failed"
  - [x] verify-self  <!-- status: done (3rd run, after two F9b fixes) -->
    Integration boundary: `VaultKey` is used by the debug app's `vaultSelfTest` launch option; driven through `scripts/check-vault-selftest.sh` on the Pixel (below).
    - [x] P1.vs.1 verify-auto.sh exits 0 — evidence: exit 0, "checked 6 requested permission(s) … OK", "verify-auto: OK"
    - [x] P1.vs.2 secrets tests cover every listed bullet, and no public vault method throws — evidence (3rd run): `gradlew testDebugUnitTest --tests "com.claudesk.companion.secrets.*" --rerun` → exit 0; PasswordVaultTest 43/43, PasswordRuleTest 8, VaultBlobTest 6, BackupRulesTest 2. Each bullet maps to tests:
      - beginStore → "key generation refused is a Failed result…", "encrypt cipher refused at beginStore…", "KeyInfo refused right after generation…";
      - store → "…Refused result…", "an encrypt refused at store…", "a blob write that fails at store is Failed(STORAGE)…", "a store session used twice…";
      - beginUnlock → NothingStored / Invalidated / Failed tests;
      - "a key that vanished under a live vault reads as Invalidated at unlock, not a crash";
      - "cipher init refused (phone locked)…", "…when the vault opens keeps it Stored";
      - tampered blob and zeroing tests.
      The runner's audit of `PasswordVault`/`VaultKey`/`BlobStore`: no public method or constructor throws on a real phone. Run-2 findings fixed: `ProviderException` mapped at all 6 Keystore call sites; stale sessions refused (pinned by "an unlock begun before a Replace…", "…before a Delete…", "a Set begun before another Set completed…").
      - (1st/2nd run history: `StoreResult.Failed` untested and cleanup paths throwing → fixed in the 1st F9b; `facts` `ProviderException` and stale unlock after Replace → fixed in the 2nd F9b.)
    - [x] P1.vs.3 no unchecked `as SecretKey` — evidence: grep exit 1; `as? SecretKey … ?: throw KeyInvalidated()` (VaultKey.kt:153–158)
    - [x] P1.vs.4 one `PasswordVault(` construction site (VaultHub.kt:25), no `VaultKey.vault(` — evidence: grep output
    - [x] P1.vs.5 `bash scripts/test-check-vault-selftest.sh` — evidence: exit 0, "13 passed, 0 failed"
    - [x] P1.vs.6 live vault self-test on the Pixel — evidence (3rd run, current debug build installed): `check-vault-selftest.sh` → exit 0, "vault self-test: OK", logcat "vault self-test security=STRONGBOX perUse=true authType=BIOMETRIC_STRONG invalidateOnEnroll=true unlockedDeviceRequired=true unauthenticatedUse=refused refusedBy=IllegalBlockSizeException deleted=true". The release-app focus restore wasn't exercised on run 3: the launcher, not the release app, was in front beforehand, so the script correctly left focus on the debug app (started with `hidDisconnect=true`, so no debug HID service). It was exercised and passed on runs 1 and 2 with the same, unchanged restore logic (`mCurrentFocus … com.claudesk.companion/…MainActivity` afterwards).
    - Audit notes (not failures; carried forward):
      - the unreadable-blob-at-`withPassword` branch (PasswordVault.kt:283) has no test of its own → verify-codify;
      - on keystore2, `getKey` for an invalidated key may surface as `UnrecoverableKeyException` (cause `KeyPermanentlyInvalidatedException`), which `VaultKey.key()` would report as `Failed(KEYSTORE)` instead of `Invalidated` (low confidence) → Phase 3 P3.2;
      - two Set/Replace sessions open at once on the same slot can leave a blob under a replaced key → Phase 2 P2.3 must allow one prompt at a time.
  - [x] verify-human  <!-- status: done --> — zero admissible leaves (F11)
  - [x] verify-codify  <!-- status: done -->
    Test scope: full — suite not long (runtimes.md `./scripts/verify-auto.sh` Last 53s cold; 3–8 s warm this phase)
    - **Coverage:** every Phase 1 behaviour is pinned by tests written during build and its two back-loops: PasswordVaultTest (sealed results, fake refusal modes, stale sessions, cleanup failures) and `scripts/test-check-vault-selftest.sh` (13 fixtures). Nothing is duplicated.
    - **Added:** "a blob that became unreadable between beginUnlock and withPassword clears the vault, and the block never runs", for the one branch verify-self found untested (PasswordVaultTest 44).
    - **Consuming surface (`vaultSelfTest` launch option → `check-vault-selftest.sh`):** the live script ran on the Pixel in all three verify-self runs. Its parser is pinned offline by the 13-fixture self-test, now registered in `probes/test-check-probes.sh`.
    — evidence: `zsh -lc './scripts/verify-auto.sh'` → exit 0, "verify-auto: OK"; all unit tests 512, 0 failures
    — evidence: `bash probes/test-check-probes.sh` → exit 0, "72 passed, 0 failed", incl. "ok - vault: test-check-vault-selftest.sh passes" (102 s; runtimes.md updated)

- [ ] Phase 2: Biometric library and the Mac password sheet (Set / Replace / Delete)  <!-- status: NOT-STARTED; depends on Phase 1 -->
  **Observable outcomes:**
  - CLI: `zsh -lc './scripts/verify-auto.sh'` exits 0. The merged-manifest guard passes with `USE_BIOMETRIC` added and **no `USE_FINGERPRINT`** (resolves SURFACE-2026-12-08-M2-BIOMETRIC-INJECTS-USE-FINGERPRINT).
  - CLI: `zsh -lc './gradlew testDebugUnitTest'` exits 0, and a pure `PasswordSheetModel` test covers:
    - the state line for `Empty` → "Not set", `Stored(STRONGBOX, t)` → "Stored, StrongBox, <date>", `Invalidated` → "Enrollment changed: set again";
    - Save is enabled only when `PasswordRule` says `Ok`, and a refusal shows its message ("Control character at position N" / "Not an ASCII character at position N" / empty / too long), naming positions, never characters;
    - the button reads Set when `Empty`/`Invalidated` and Replace when `Stored`;
    - prompt outcomes map to the strip: cancelled → nothing; lockout → "Too many tries. Use the PIN to unlock the phone's biometrics, then try again"; `Failed(DeviceLocked)` → an "unlock the phone" message; `Failed(NoBiometric)` → "Set up a fingerprint or face first".
  - Browser-equivalent (uiautomator, debug app, `--ez hidDisconnect true --ez hidDryRun true`, every tap a `dry_tap`):
    - the Mac panel shows a **Mac password** button, and tapping it opens the sheet with "Not set" (debug app, nothing stored), the dry-run banner, a secure field and a Set button;
    - with the field empty, Set is disabled;
    - the Delete button is absent or disabled when nothing is stored.
  - CLI: `adb shell dumpsys window` shows `FLAG_SECURE` (`SECURE` in the window's `fl=`) on the app's window and on the sheet's window while the sheet is open, and on neither after it closes.
  - CLI (state-changing, debug app: the agent types a dummy `aaa` on Gboard into the sheet's field via `dry_tap`, taps Set, and a Keystore key is generated in the free slot): `dumpsys window` shows the system biometric prompt in front. The agent then `relaunch`es the debug app (clear-task), which closes the prompt. Afterwards:
    - the sheet reads "Not set" (a cancelled Set stores nothing);
    - `run-as com.claudesk.companion.debug ls no_backup/` shows no `vault-*.bin`;
    - logcat has the line `vault key security=STRONGBOX perUse=true invalidateOnEnroll=true unlockedDeviceRequired=true` and no `aaa`, length or character anywhere.
  - CLI: `scripts/check-ui-safe-area.sh com.claudesk.companion.debug "Mac password"` passes with the sheet open, against the **display** size (fixed in P2.6), not the sheet window's.
  **Alignment questions:**
  - (decision) **Where the sheet opens from:** a **Mac password** button in the Mac panel (next to Pair / Forget), not a new key on the Keyboard & mouse surface. Reason: it's a rare settings action, and the main surface stays for input (`input-device-first`). WP4 adds a second door: the Unlock key opens the sheet when nothing is stored. OK?
  - Set a dummy password with **fingerprint**, then Replace it with **face**, then Delete it (one dialog). Does the sheet read and feel right: state line, reveal toggle, the field cleared after save, Delete's wording?
  - [ ] P2.1 Add `androidx.biometric:biometric` + `biometric-compose` **1.4.0** (exact pins) to the version catalog. Remove `USE_FINGERPRINT` in the manifest with `tools:node="remove"` and a comment saying why. **First, an in-place check (provisional gate):** `rememberAuthenticationLauncher` accepts `AuthenticationRequest.Biometric(Strength.Class3(CryptoObject(cipher)))` from a `ComponentActivity`, and the authenticated result hands back a cipher that `doFinal`s. If not, switch to the legacy `BiometricPrompt` + `MainActivity : FragmentActivity` and record why in arch → Key Decisions.  <!-- status: NOT-STARTED -->
  - [ ] P2.2 `secrets/BiometricGate.kt` (the prompt seam, so Phase 3 and WP4 reuse it): `authenticate(cipher, copy) → Authenticated(cipher) | Cancelled | Lockout | Error(code)`. Strong biometric only, no device credential. Prompt copy as in arch (Set: "Save the Mac password"; WP4's Unlock copy is defined here but not used yet).  <!-- status: NOT-STARTED -->
  - [ ] P2.3 `ui/password/MacPasswordSheet.kt` + pure `PasswordSheetModel`:
    - the state line;
    - Set/Replace: `OutlinedSecureTextField(TextFieldState)` + a reveal toggle → `PasswordRule` → `beginStore` → prompt → `store`. The field's state is cleared on save and on dismiss, and the password is copied to a `CharArray` that is zeroed after `store`, never a `String`;
    - Delete behind a confirmation dialog (`[PRIOR: confirm-destructive-actions]`; the dialog repeats the dry-run banner);
    - the dry-run banner repeated in the sheet.
    Vault calls run on `Dispatchers.Default` (off the main thread). **One Set/Replace at a time** (Phase 1 verify-self audit): Save is disabled while a prompt is open, so two `StoreSession`s on the same slot can't overlap.  <!-- status: NOT-STARTED -->
  - [ ] P2.4 `FLAG_SECURE` on the activity's window and on the sheet's window while the sheet is open, cleared on close (a `DisposableEffect`).  <!-- status: NOT-STARTED -->
  - [ ] P2.5 The **Mac password** button in the Mac panel. `VaultHub` logs the `vault key …` line from `KeyFacts` after each generate (booleans and the level only).  <!-- status: NOT-STARTED -->
  - [ ] P2.6 `check-ui-safe-area.sh` reads the display size from `wm size` (or the `dumpsys window` display frame), not the dump's first node, plus a dialog-rooted fixture in its self-test. Without this a bottom sheet can't be checked against the nav bar (resolves SURFACE-2026-12-11-SAFE-AREA-GUARD-DIALOG-ROOT).  <!-- status: NOT-STARTED -->
  - [ ] verify-auto  <!-- status: NOT-STARTED -->
  - [ ] verify-self  <!-- status: NOT-STARTED -->
  - [ ] verify-human  <!-- status: NOT-STARTED -->
  - [ ] verify-codify  <!-- status: NOT-STARTED -->

- [ ] Phase 3: "Try face again" and the enrollment-invalidation path  <!-- status: NOT-STARTED; depends on Phase 2 -->
  **Observable outcomes:**
  - CLI: `zsh -lc './scripts/verify-auto.sh'` exits 0.
  - CLI: `zsh -lc './gradlew testDebugUnitTest'` exits 0. The tests cover:
    - `BiometricGate`'s result mapping: `CustomFallbackSelected` → the gate re-initialises the cipher (a fresh `beginStore`/`beginUnlock` session; the old one is dropped) and relaunches once per tap;
    - the retry never falls back to a device credential;
    - an `Invalidated` result from the vault after the prompt shows "Fingerprint or face enrollment changed. Set the Mac password again." and the sheet reads "Enrollment changed: set again".
  - CLI (state-changing, debug app, as in Phase 2: dummy typed by the agent, prompt opened, then `relaunch`): uiautomator's dump of the system prompt window (`uiautomator dump --windows`, read only, no tap) shows a **"Try face again"** option next to Cancel. On API < 36.1 it would be absent (not testable here; the Pixel is API 37).
  - CLI: logcat across the run shows `prompt result=…` lines naming outcomes only (e.g. `fallback`, `cancelled`), with no password data.
  **Alignment questions:**
  - Use **"Try face again"** once during a Set (look away first, then tap it and look at the phone). Does face restart? If not, Plan B (decided here, per WBS 3.2): our own "Try again" button after the prompt closes.
  - **Optional** (WBS 3.5): enroll a test finger, see "Enrollment changed: set again", then remove the finger. The default evidence for condition 3 is the `KeyInfo` line plus WP4b; you decide whether that's enough.
  - [ ] P3.1 The custom fallback option "Try face again" in `AuthenticationRequest.Biometric` (`Fallback`). On `CustomFallbackSelected` the caller makes a fresh session and relaunches. Plan B is built only if verify-human shows the relaunch doesn't restart face.  <!-- status: NOT-STARTED -->
  - [ ] P3.2 The `Invalidated` path end to end in the sheet (state line + strip message), and the `prompt result=` log line (outcome names only). **Also** (Phase 1 verify-self audit, low confidence): make `VaultKey.refusal` walk the cause chain, so a `KeyPermanentlyInvalidatedException` wrapped in `UnrecoverableKeyException` by keystore2's `getKey` becomes `KeyInvalidated`, not `Failed(KEYSTORE)`. Confirm on the Pixel with the optional enrollment demo, or by reading the `vault key` failure line.  <!-- status: NOT-STARTED -->
  - [ ] verify-auto  <!-- status: NOT-STARTED -->
  - [ ] verify-self  <!-- status: NOT-STARTED -->
  - [ ] verify-human  <!-- status: NOT-STARTED -->
  - [ ] verify-codify  <!-- status: NOT-STARTED -->

## Current Node
- **Path:** Feature > Phase 2 > P2.1
- **Active scope:** P2.1 (androidx.biometric 1.4.0 + the in-place launcher/CryptoObject check)
- **Blocked:** none
- **Unvisited:** Phase 3 ("Try face again" + invalidation path)
- **Open discoveries:** none

## Discoveries
<!-- Format: [SURFACED-<date>] <target node> — <summary>
     Each entry is also logged to workflow-system/state/backlog.md -->
