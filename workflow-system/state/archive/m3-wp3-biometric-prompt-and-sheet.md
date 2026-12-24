---
drive_mode: autopilot
---

# Feature: M3 WP3 — Biometric prompt and the Mac password sheet

**Workflow:** feature
**State:** Completed 2026-12-12 (ship b4a9064 / 402abb6; review 733bfba)
**Created:** 2026-12-12
**Entry:** plan (small/simple). The design is already fixed in `arch.md` → "Milestone 3 design detail" (Biometric prompt, UI) and in WBS 3.1–3.5, so a spec would repeat them.
**WBS:** Milestone 3, WP3. Depends on WP2 (shipped 53c9a3e). WP4 (Unlock key) consumes it.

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

- [x] Phase 2: Biometric library and the Mac password sheet (Set / Replace / Delete)  <!-- status: done -->
  **Relevance check (before Phase 2):**
  - Requester still needs this: yes. WP3 is on M3's critical path (WP4 needs the prompt and a stored password).
  - Requirements unchanged: yes. Arch → Biometric prompt / UI is unchanged; Phase 1 only hardened the vault underneath.
  - Solution still feasible: yes. `androidx.biometric` 1.4.0 + `biometric-compose` resolve, and the launcher API compiles against a `ComponentActivity`.
  - No superior alternative discovered: yes.
  **Verdict:** proceed
  **Build-time adjustments (2026-12-12):**
  - **P2.1 in-place check, from the jars' bytecode:**
    - `rememberAuthenticationLauncher(AuthenticationResultCallback)` exists, and so do `AuthenticationRequest.Biometric.Builder(title, vararg Fallback)`, `Strength.Class3(CryptoObject)`, `AuthenticationResult.Success.crypto`, `CustomOption` and `CustomFallbackSelected`.
    - `Fallback.DefaultCancel` is Kotlin-internal. With no fallback given, the library adds the system's own "Cancel" (`android.R.string.cancel`) itself, so the Set prompt passes none: still no device-PIN fallback.
    - The error codes are read as `BiometricPrompt.ERROR_*`, because `BiometricConstants` is package-private.
    - At runtime, verify-self checks that the prompt opens with the CryptoObject. Only a real biometric can prove the authorised `doFinal`, so that is verify-human.
    - **Launcher API kept; no FragmentActivity fallback needed.**
  - **Messages show in the sheet, not on the strip:** the operator is looking at the sheet. The strip mapping stays WP4's, for the Unlock key.
  - **The Mac panel (also a bottom sheet) now repeats the dry-run banner**, so `dry_tap` can reach its "Mac password" button (M2 rule for sheets a device check touches).
  - **`PasswordRule.check(CharSequence)`:** Save's enabled state is checked against the live field text char by char, with no `CharArray` copy per keystroke. A copy is made only at Save and zeroed after `store` or a cancel.
  - **The `prompt result=<outcome>` log line** (planned for P3.2) is in from Phase 2, because the driver reads it.
  - **New device driver `probes/m3wp3/drive-sheet.sh sheet <pkg> <out>`:** phone only, banner-gated `dry_tap`s, passes `check-adb-input-safety.sh`. It drives this phase's sheet outcomes end to end.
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
  - [x] P2.1 Add `androidx.biometric:biometric` + `biometric-compose` **1.4.0** (exact pins) to the version catalog. Remove `USE_FINGERPRINT` in the manifest with `tools:node="remove"` and a comment saying why. **First, an in-place check (provisional gate):** `rememberAuthenticationLauncher` accepts `AuthenticationRequest.Biometric(Strength.Class3(CryptoObject(cipher)))` from a `ComponentActivity`, and the authenticated result hands back a cipher that `doFinal`s. If not, switch to the legacy `BiometricPrompt` + `MainActivity : FragmentActivity` and record why in arch → Key Decisions.  <!-- status: done -->
  - [x] P2.2 `secrets/BiometricGate.kt` (the prompt seam, so Phase 3 and WP4 reuse it): `authenticate(cipher, copy) → Authenticated(cipher) | Cancelled | Lockout | Error(code)`. Strong biometric only, no device credential. Prompt copy as in arch (Set: "Save the Mac password"; WP4's Unlock copy is defined here but not used yet).  <!-- status: done -->
  - [x] P2.3 `ui/password/MacPasswordSheet.kt` + pure `PasswordSheetModel`:
    - the state line;
    - Set/Replace: `OutlinedSecureTextField(TextFieldState)` + a reveal toggle → `PasswordRule` → `beginStore` → prompt → `store`. The field's state is cleared on save and on dismiss, and the password is copied to a `CharArray` that is zeroed after `store`, never a `String`;
    - Delete behind a confirmation dialog (`[PRIOR: confirm-destructive-actions]`; the dialog repeats the dry-run banner);
    - the dry-run banner repeated in the sheet.
    Vault calls run on `Dispatchers.Default` (off the main thread). **One Set/Replace at a time** (Phase 1 verify-self audit): Save is disabled while a prompt is open, so two `StoreSession`s on the same slot can't overlap.  <!-- status: done -->
  - [x] P2.4 `FLAG_SECURE` on the activity's window and on the sheet's window while the sheet is open, cleared on close (a `DisposableEffect`).  <!-- status: done -->
  - [x] P2.5 The **Mac password** button in the Mac panel. `VaultHub` logs the `vault key …` line from `KeyFacts` after each generate (booleans and the level only).  <!-- status: done -->
  - [ ] Debug HID service connects on a cold launch before the intent's hidDisconnect applies  <!-- status: SURFACED: pre-existing M2 behaviour; backlog SURFACE-2026-12-12-DEBUG-HID-CONNECTS-BEFORE-HIDDISCONNECT -->
  - [x] P2.6 `check-ui-safe-area.sh` reads the display size from `wm size` (or the `dumpsys window` display frame), not the dump's first node, plus a dialog-rooted fixture in its self-test. Without this a bottom sheet can't be checked against the nav bar (resolves SURFACE-2026-12-11-SAFE-AREA-GUARD-DIALOG-ROOT).  <!-- status: done -->
  - [x] verify-auto  <!-- status: done -->
    — evidence: `zsh -lc './scripts/verify-auto.sh'` → exit 0, "verify-auto: OK" (34 s: new dependencies). ktlint and lintDebug clean; all unit tests 525, 0 failures (PasswordSheetModelTest 7, PromptOutcomeTest 5, PasswordRuleTest 9, PasswordVaultTest 44)
    — evidence: manifest guard "checked 7 requested permission(s) … OK". `aapt2 dump permissions` on the debug APK: BLUETOOTH_CONNECT, BLUETOOTH_ADVERTISE, FOREGROUND_SERVICE, FOREGROUND_SERVICE_CONNECTED_DEVICE, POST_NOTIFICATIONS, **USE_BIOMETRIC**, plus the APK's own DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION. **No USE_FINGERPRINT**, no INTERNET
    — evidence: `bash scripts/test-check-ui-safe-area.sh` → "18 passed, 0 failed" (incl. the dialog- and sheet-rooted fixtures); `check-adb-input-safety.sh` → "6 input-sending script(s) checked … OK" (incl. the new drive-sheet.sh)
  - [x] verify-self  <!-- status: done (one in-place shortcut, re-verified by a fresh runner) -->
    Integration boundary: the existing Mac panel (`ConnectionStrip.MacPanel`) gains the "Mac password" button and the dry-run banner. Driven through `probes/m3wp3/drive-sheet.sh` on the Pixel (below).
    - [x] P2.vs.1 verify-auto.sh exit 0; merged manifest has USE_BIOMETRIC and no USE_FINGERPRINT — evidence: "checked 7 requested permission(s) … OK"; `grep -c FINGERPRINT` on the merged debug manifest → 0
    - [x] P2.vs.2 the model and outcome tests cover every bullet — evidence: `gradlew testDebugUnitTest` → exit 0; PasswordSheetModelTest 7/7, PromptOutcomeTest 5/5. State line, Save rule, refusals by 1-based position with no character, Set/Replace, and Lockout / NoBiometric / DEVICE_LOCKED copy are all pinned. The recorded drift (refusal wording; messages shown in the sheet) is as noted at build.
    - [x] P2.vs.3 the Mac panel's "Mac password" opens the sheet: banner, title, "Not set", secure field (EditText password=true, Show toggle), Set disabled and Delete disabled — evidence: `drive-sheet.sh` runs 1+2, "ok - the Mac panel's 'Mac password' button opens the sheet", "ok - Set is disabled with the field empty", "ok - Delete is disabled with nothing stored"
    - [x] P2.vs.4 FLAG_SECURE — evidence: "ok - FLAG_SECURE on 2 windows of com.claudesk.companion.debug while the sheet is open", "ok - no window … keeps FLAG_SECURE after the sheet closed"; manual dumpsys afterwards: MainActivity fl= without SECURE
    - [x] P2.vs.5 Set with a dummy, prompt in front, cancelled Set stores nothing — evidence:
      - "ok - the biometric prompt took focus: Window{… u0 BiometricPrompt}" (the launcher opens with the CryptoObject);
      - logcat "vault key security=STRONGBOX perUse=true authType=BIOMETRIC_STRONG invalidateOnEnroll=true unlockedDeviceRequired=true";
      - after the relaunch the sheet still reads "Not set"; no vault-*.bin in no_backup/;
      - no `aaa`/length in logcat.
    - [x] P2.vs.6 safe area with the sheet open, against the display — evidence: "checked 14 node(s) of com.claudesk.companion.debug against safe area y 121-2337 (screen 1080x2400)" / OK
    - [x] P2.vs.7 driver exits 0 — evidence (fresh runner, after the shortcut fix): `bash probes/m3wp3/drive-sheet.sh sheet com.claudesk.companion.debug …/drive-sheet-rerun1` → exit 0, "drive-sheet: OK" (15/15); logcat "prompt result=dropped (sheet closed)" and the vault key line; `grep -c aaa` → 0; debug HidService count 0 afterwards
      — run 1+2: the driver's own extra check `prompt result=cancelled` failed. The clear-task relaunch disposes the sheet, and with it the launcher's callback, so no library result follows. Fix: the sheet's onDispose logs `prompt result=dropped (sheet closed)` when a Set was pending, and the driver expects that.
    - [x] align (decision) where the sheet opens from — evidence: the Mac panel, top to bottom: dry-run banner, "Mac", "Off — keyboard link stopped", then Connect (filled), Pair a Mac, Forget this Mac, **Mac password** (outlined). The Keyboard & mouse surface has no password key. Screenshot: `/private/tmp/claude-501/s/233928181343/scratchpad/sheet-run2/mac-panel.png`, dump `…/sheet-run2/mac-panel.xml`
    - [x] align Set with fingerprint, Replace with face, Delete — evidence: the sheet (nothing stored) reads banner / "Mac password" / "Not set" / secure field "Mac password" + "Show" / Set (disabled) / Delete (disabled) / footer "The Unlock key types it at the Mac's FileVault screen after a fingerprint or face check. It never presses Enter." Dump `/private/tmp/claude-501/s/233928181343/scratchpad/sheet-run2/ui.xml`. The biometric path itself is operator-only.
    - Finding (pre-existing, not this phase): on a cold process the debug HID service connected before the intent's `hidDisconnect` applied: ~0.5 s on run 1 and ~0.8 s on the re-run (both right after `installDebug`; run 2 on a warm process didn't). Nothing was sent → backlog SURFACE-2026-12-12-DEBUG-HID-CONNECTS-BEFORE-HIDDISCONNECT.
  - [x] verify-human  <!-- status: done -->
    - [x] P2.verify-human.1 Happy path with a real biometric (dummy password): Set with fingerprint, Replace with face, try Show, Delete through its dialog. Does the sheet read and feel right?  <!-- status: done — operator 2026-12-12: "all good" -->
      — evidence (read-only, after the operator's run): logcat `vault key security=STRONGBOX … unlockedDeviceRequired=true` → `prompt result=authenticated` (16:12:31 / 35, Set), and again (16:12:51 / 53, Replace). The authorised cipher's `doFinal` stored the password, which proves the launcher's CryptoObject path end to end. `run-as … ls no_backup/` is empty after Delete.
    - [x] P2.verify-human.2 (decision) The sheet opens from a "Mac password" button in the Mac panel, not a key on the Keyboard & mouse surface  <!-- status: done — operator 2026-12-12: "go with your recommendation" (Mac panel) -->
  - [x] verify-codify  <!-- status: done -->
    Test scope: full — suite not long (runtimes.md `./scripts/verify-auto.sh` 13 s this run; guard self-tests 112 s)
    - **Coverage:**
      - unit tests pin the sheet's words and rules (PasswordSheetModelTest 7), the prompt outcome mapping and the key log line (PromptOutcomeTest 5), and the CharSequence rule (PasswordRuleTest 9);
      - the safe-area guard's dialog- and sheet-rooted fixtures are in its self-test (18).
    - **Consuming surface (the Mac panel → the sheet):** `probes/m3wp3/drive-sheet.sh` drives it end to end on the Pixel. Its `FLAG_SECURE` counter moved to `probes/m3wp3/secure_windows.py` and is pinned offline by the new `probes/m3wp3/test-drive-sheet.sh` (8: two windows counted; none after close; exact package match both ways; a prefix-sharing package not counted; SECURE as a whole flag; SECURE outside fl= ignored; usage exits). That self-test is registered in `probes/test-check-probes.sh`.
    - **Biometric success path:** operator-only (verify-human.1). Its evidence is the two `prompt result=authenticated` lines after `vault key …`; not codifiable without a biometric.
    — evidence: `bash probes/m3wp3/drive-sheet.sh sheet com.claudesk.companion.debug …/codify-sheet` (after the refactor) → exit 0, "drive-sheet: OK" (15/15)
    — evidence: `zsh -lc './scripts/verify-auto.sh'` → exit 0, "verify-auto: OK"; `bash probes/test-check-probes.sh` → exit 0, "73 passed, 0 failed" incl. "ok - m3wp3: test-drive-sheet.sh passes" (112 s; runtimes.md updated)

- [x] Phase 3: "Try face again" and the enrollment-invalidation path  <!-- status: done -->
  **Relevance check (before Phase 3):**
  - Requester still needs this: yes. The face-timing finding (SURFACE-2026-12-09-M3-FACE-PROMPT-TIMING) is why "Try face again" exists, and the operator has approved Phase 2.
  - Requirements unchanged: yes (WBS 3.2, arch → Biometric prompt).
  - Solution still feasible: yes. `CustomOption` / `CustomFallbackSelected` are in 1.4.0, and the Pixel is API 37.
  - No superior alternative discovered: yes.
  **Verdict:** proceed
  **Build-time adjustments (2026-12-12):**
  - **The prompt's options are two `CustomOption`s, "Cancel" then "Try face again"** (`PromptOptions`). The library shows all fallbacks only from API 36.1 and with more than one; otherwise it keeps the first. Its own `DefaultCancel` is internal and is added only when no fallback is given. So Cancel comes first, is always present, and arrives as `CustomFallbackSelected("Cancel")` → `Cancelled`.
  - **Retry:** on `TryAgain` the sheet calls `beginStore()` again, which gives a fresh key and cipher in the same free slot. The pending dummy stays (not zeroed) and the prompt relaunches. It's still one Set at a time: Save stays disabled throughout.
  - **P3.2's invalidation** now reaches the vault through `KeystoreFailures.classify` (pure, unit-tested). The cause chain is walked, so a `KeyPermanentlyInvalidatedException` wrapped by keystore2's `getKey` becomes `KeyInvalidated`. `discard` also absorbs a `KeyInvalidated` from `exists`/`delete`.
  - **The Invalidated notice** "Fingerprint or face enrollment changed. Set the Mac password again." shows in the sheet until the next action's message (`PasswordSheetModel.notice`).
  - **The `prompt result=` line** went in with Phase 2; outcome names only: authenticated, cancelled, fallback, lockout…
  - **`drive-sheet.sh`** also reads the open prompt's window (read-only, no tap): title, "Cancel", "Try face again" (prompt.xml).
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
  - [x] P3.1 The custom fallback option "Try face again" in `AuthenticationRequest.Biometric` (`Fallback`). On `CustomFallbackSelected` the caller makes a fresh session and relaunches. Plan B is built only if verify-human shows the relaunch doesn't restart face.  <!-- status: done -->
  - [x] P3.2 The `Invalidated` path end to end in the sheet (state line + strip message), and the `prompt result=` log line (outcome names only). **Also** (Phase 1 verify-self audit, low confidence): make `VaultKey.refusal` walk the cause chain, so a `KeyPermanentlyInvalidatedException` wrapped in `UnrecoverableKeyException` by keystore2's `getKey` becomes `KeyInvalidated`, not `Failed(KEYSTORE)`. Confirm on the Pixel with the optional enrollment demo, or by reading the `vault key` failure line.  <!-- status: done -->
  - [x] verify-auto  <!-- status: done -->
    — evidence: `zsh -lc './scripts/verify-auto.sh'` → exit 0, "verify-auto: OK" (8 s). ktlint and lint clean; all unit tests 534, 0 failures. New: KeystoreFailuresTest 6 (incl. "an invalidation wrapped by keystore2 (getKey's UnrecoverableKeyException) is still KeyInvalidated"); PromptOutcomeTest 7 (options order Cancel → Try face again; option → outcome); PasswordSheetModelTest 8 (Invalidated notice)
    — evidence: manifest guard "checked 7 requested permission(s) … OK" (unchanged); `check-adb-input-safety.sh` OK; `test-drive-sheet.sh` 8/8
  - [x] verify-self  <!-- status: done (one outcome UNVERIFIED: undrivable → verify-human decision) -->
    Integration boundary: the Phase 2 sheet's prompt (existing since Phase 2) gains the two options and the retry. Driven through `probes/m3wp3/drive-sheet.sh` on the Pixel (below).
    - [x] P3.vs.1 verify-auto.sh exit 0 — evidence: "verify-auto: OK"; manifest guard 7 permissions OK; input-safety pins (6 scripts) OK
    - [x] P3.vs.2 unit tests — evidence: `gradlew testDebugUnitTest` → exit 0. PromptOutcomeTest 7 (options order Cancel → Try face again; option text → TryAgain/Cancelled; log names), PasswordSheetModelTest 8 (both Invalidated strings via `notice` and `stateLine`), KeystoreFailuresTest 6. `grep -E "DeviceCredential|Credential|DEVICE_CREDENTIAL|setAllowedAuthenticators" app/src/main` → none: no device-credential fallback anywhere.  <!-- status: FAILED-cosmetic: no unit test drives the TryAgain relaunch (MacPasswordSheet's `begin(v, p.password)` → fresh `beginStore()` + one `gate.launch` per result, read in code); no Compose UI test harness in the project -->
    - [ ] P3.vs.3 the prompt shows "Try face again" next to Cancel  <!-- status: UNVERIFIED: undrivable — on API 37.2 the system prompt's first screen (com.android.systemui) shows title "Save the Mac password", an X close_button (content-desc "Cancel"), the biometric icon (content-desc "Try again", not clickable while the dump ran), "Face not recognized. Use fingerprint instead.", and a clickable "Verify another way". There is no "Try face again" node; it most likely sits behind "Verify another way" (the platform's 36.1+ fallback list). The agent may not tap a system window (input guard), so whether it's reachable, and whether the system's own icon retries face, is the operator's to see. -->
      — evidence: `drive-sheet.sh` twice → exit 1, the only FAILs "the prompt doesn't show 'Try face again'" / "…'Cancel'" (Cancel exists as the X's content-desc, not as text); dumps `/private/tmp/claude-501/s/233928181343/scratchpad/drive1/prompt.xml`, `…/drive2/prompt.xml` (identical)
    - [x] P3.vs.4 `prompt result=` lines carry outcome names only — evidence: both runs "prompt result=dropped (sheet closed)" (no option tapped); `grep -ciE 'aaa|length|len='` → 0; `fallback`/`cancelled` names pinned by PromptOutcomeTest
    - [x] align "Try face again" restarts face? — evidence: prompt.xml node list (above), top to bottom: title [190,1418][890,1556], X "Cancel" [912,1250][1017,1355], icon "Try again" [438,1619][642,1823], "Face not recognized. Use fingerprint instead." [63,1886][1017,1949], "Verify another way" [63,2190][452,2316]
    - [x] align (optional) enrollment invalidation — evidence: logcat "vault key security=STRONGBOX perUse=true authType=BIOMETRIC_STRONG invalidateOnEnroll=true unlockedDeviceRequired=true" (drive1 16:21:44, drive2 16:23:10)
  - [x] verify-human  <!-- status: done -->
    - [x] P3.verify-human.1 During a Set with a dummy, let face fail, then find and try the retry: the system's own icon, and "Verify another way" → "Try face again". Does face restart, and how many taps?  <!-- status: done — operator 2026-12-12: "icon retries" (the system's own biometric icon restarts face in one tap) -->
    - [x] P3.verify-human.2 (decision) Keep "Try face again" (A) / our own "Try again" button after the prompt closes (B) / rely on the system's own face retry and drop our options (C)  <!-- status: done — operator 2026-12-12: "keep as is. good enough" (A: our options stay behind "Verify another way"; the icon is the one-tap retry). Plan B not built. -->
    - [x] P3.verify-human.3 (decision) Accept that no automated test drives the TryAgain relaunch (no Compose UI harness)  <!-- status: done — operator 2026-12-12: accept -->
    - [x] P3.verify-human.4 (optional) Enrollment invalidation demo, or accept the KeyInfo line + WP4b as condition 3's evidence  <!-- status: done — operator 2026-12-12: skip; condition 3's evidence = `invalidateOnEnroll=true` (KeyInfo) + WP4b -->
    - Resolves P3.vs.3 (UNVERIFIED: undrivable): on API 37.2 the prompt shows the system's X (Cancel), its face-retry icon and "Verify another way", with our "Cancel" / "Try face again" behind the latter. The operator accepted this as is. **Finalize:** resync arch → Biometric prompt ("Try face again" sits behind "Verify another way" on API 37.2; the system icon is the one-tap face retry) and drop the "Plan B decided at verify-human" open point.
  - [x] verify-codify  <!-- status: done -->
    Test scope: full — last phase
    - **Coverage:**
      - unit tests pin the options and their order, the option → outcome mapping and the log names (PromptOutcomeTest 7), the Invalidated wording (PasswordSheetModelTest 8), and the cause-chain classification (KeystoreFailuresTest 6);
      - the relaunch on "Try face again" has no automated test (no Compose UI harness; the operator accepted this at vh3; their vh1 run is the evidence).
    - **Consuming surface (the sheet's prompt):** `drive-sheet.sh` was updated per two triage entries (see `## Test Triage`):
      - it asserts the prompt's real first screen on API 37.2: title, Cancel, "Verify another way";
      - it clears a stored debug dummy through the sheet's own Delete dialog before its checks, so the Delete dialog is now agent-driven too;
      - every label tap fails cleanly when the label is missing.
    — evidence: `bash probes/m3wp3/drive-sheet.sh sheet com.claudesk.companion.debug …/codify3b` → exit 0, "drive-sheet: OK" (19/19, incl. "cleared a stored dummy first (debug app): the sheet reads 'Not set'", "the prompt shows 'Verify another way'", "the prompt offers Cancel"); debug HidService count 0 afterwards
    — evidence: `zsh -lc './scripts/verify-auto.sh'` → exit 0 (534 unit tests, 0 failures); `bash probes/test-check-probes.sh` → exit 0, "73 passed, 0 failed" (114 s; runtimes.md updated)

## Ship
- **Full suite:** reused the last-phase codify run (`Test scope: full — last phase`: verify-auto OK with 534 unit tests, 0 failures; guard self-tests 73/73; drive-sheet.sh 19/19). Nothing changed since.
- **Linters and guards:** `verify-auto.sh` re-run at ship → exit 0, "verify-auto: OK". `probes/check-probes.sh` (hygiene) → exit 0, "checked 9 runtime names … OK".
- **Cleanup:** working tree clean; no TODO/FIXME/debug prints in the feature's diff (the only `XXX` hits are `mktemp` templates).
- **Release:** commits a36b447 (Phase 1), f1f3331 (Phase 2), b4a9064 (Phase 3) on local `main`. The repo has no remote. The first push waits on the adb-serial decision (commit 3e96d8c, a wp3 quality MAJOR).
- **Phone:** the debug app is in front, with its HID service off and its vault empty. The release app has no process: the operator taps it to get the keyboard link back.

## Code-Quality Review
*m3-wp3-biometric-prompt-and-sheet — ship b4a9064, range a36b447^..b4a9064, 2026-12-12. 0 CRITICAL / 2 MAJOR / 7 MINOR; all auto-backlogged (drive_mode=autopilot).*


### Strengths
- `PasswordVault` no longer throws for expected failures. It returns sealed results (`BeginStore` / `StoreResult` / `BeginUnlock` / `UnlockResult` / `ClearResult`), and `FakeVaultKeyStore`'s `refuse*`/`vanish`/`invalidate` knobs drive about 30 new tests through every failure path. This fully settles the WP2 review MAJORs and follows CLAUDE.md's "errors as sealed results" rule.
- Stale-session guards: `StoreSession.base`, the `used` flag, and "refuse rather than invalidate" when the session's slot isn't the current one. Each race (Unlock before Replace, Unlock before Delete, Set before Set) has its own test.
- `KeystoreFailures.classify` is a pure classifier that walks the cause chain, is capped against cause cycles, and is tested for keystore2's wrapped invalidation. A key nobody can decrypt is never kept by mistake.
- The plaintext is never a `String`. `PasswordRule.check(CharSequence)` checks the live field with no copy, logs carry only `logName`, and the `LoggingKeyStore` wrapper keeps logcat-facing code out of `VaultKey`. `VaultHub` is the single vault owner, with the reason written down.
- Disciplined device and script tooling:
  - `drive-sheet.sh` makes every tap through `dry_tap`, deletes a stored dummy only in a `.debug` package, and has an offline self-test (`test-drive-sheet.sh`, `secure_windows.py`) wired into `test-check-probes.sh`;
  - the safe-area guard now handles dumps rooted at a dialog or sheet, with regression cases.

### Issues
**CRITICAL**
- (none)

**MAJOR**
- [app/src/main/java/com/claudesk/companion/ui/password/MacPasswordSheet.kt:91-112] `begin()` has no `try/finally` around `withContext(Dispatchers.Default) { v.beginStore() }`. If the sheet is closed during `beginStore` (StrongBox keygen, or the "Try face again" re-begin), the coroutine resumes with `CancellationException`: the `password` CharArray copied at Save is never zeroed, and the new key in the free slot is never abandoned. `onDispose` can't catch it because `pending.put` hasn't run yet. — *Why it matters: the security rule is that the plaintext copy is "zeroed when done". This is a realistic window (tap Save, then swipe the sheet down) on the one path the unit tests can't reach, and the fix is cheap: zero in `finally` unless the array was handed to `pending`.*
- [app/src/main/java/com/claudesk/companion/ui/password/MacPasswordSheet.kt:85-160] The Set flow's controller is untested procedural code inside the composable: `busy`, `PendingStore` take/put, the `GateRef` re-entry, retry vs. zero vs. store, and the dispose cleanup. `PasswordSheetModel` holds only strings and predicates, and the WIP records "no unit test drives the TryAgain relaunch" (P3.vs.2). — *Why it matters: CLAUDE.md says "pure logic stays pure and unit-tested", and this is the logic that guards zeroization (see above). WP4's Unlock flow (begin → prompt → `withPassword`) needs the same choreography. Pulling it into a plain controller class now, with the gate and the vault as interfaces, avoids copying an untested pattern into the higher-stakes Unlock path.*

**MINOR**
- [app/src/main/java/com/claudesk/companion/secrets/PasswordVault.kt:207,210,278,282] A reused or stale session returns `Failed(VaultFailure.KEYSTORE)`, so the UI shows "The phone's key store refused. Try again" for what is really a race or misuse in the caller. — *Why it matters: a dedicated `STALE` reason would keep the message accurate and make WP4 caller bugs easy to see in logs.*
- [app/src/main/java/com/claudesk/companion/secrets/VaultKey.kt:44-48] `generate` maps every `InvalidAlgorithmParameterException` and `IllegalStateException` to `NO_BIOMETRIC` (or `DEVICE_LOCKED`), bypassing `KeystoreFailures.classify`. — *Why it matters: any other parameter or state failure tells the operator to "Set up a fingerprint or face first", and the classification is split between two places.*
- [app/src/main/java/com/claudesk/companion/ui/password/PasswordSheetModel.kt:21,31] The `Invalidated` copy says "Enrollment changed", but `VaultState.Invalidated` also covers a key that is gone (screen lock removed), an unreadable blob, and a partly failed Delete (`clear()` → `refresh()` → `invalidate()`, PasswordVault.kt:320). — *Why it matters: in those cases the state line misleads the operator.*
- [app/src/main/java/com/claudesk/companion/secrets/BiometricGate.kt:38,60,63] `NO_CRYPTO = -1` stands for two things: a success with no cipher, and an error with no code. Both show as "error -1". — *Why it matters: the two causes can't be told apart in logcat when it happens.*
- [app/src/main/java/com/claudesk/companion/secrets/PasswordVault.kt (abandon)] There is no public way to abandon a `StoreSession` after the prompt is cancelled. Its new key stays in the Keystore until the next process start, because `refresh()` now runs only at construction. — *Why it matters: harmless today (the next `beginStore` regenerates that alias), but it contradicts the class doc ("a key with no blob … is deleted"); a `cancel(session)` would also simplify the sheet's cleanup.*
- [app/src/main/java/com/claudesk/companion/ui/password/MacPasswordSheet.kt:144] `gateRef.gate = gate` writes a field during composition. — *Why it matters: a side effect in the composition body. `SideEffect { … }` is the idiom, and the indirection disappears with the controller extraction above.*
- [probes/m3wp3/drive-sheet.sh:208-209] The no-blob check reports `ok` whenever the `run-as … ls` output lacks `vault-`, including when `run-as` itself fails. — *Why it matters: an environment failure reads as a pass. Check the exit code or that the directory is present.*

### Assessment
A well-built feature that leaves `secrets/` better than it found it. The vault's failure surface is now explicit, exhaustive and tested, the Keystore classification is pure and reasoned, and the stale-session guards close real concurrency holes before WP4 adds a second caller. The security discipline (no `String`, counts and states only in logs, `FLAG_SECURE` on every window, deletion only in the debug package) is consistent across the app and the device driver.

The debt is in the UI layer. `MacPasswordSheet` holds a small but security-relevant state machine inline in the composable, with no tests. Its one concrete gap is the unzeroed copy when the sheet closes during `beginStore`, and WP4 is likely to copy the pattern. Extracting that controller before WP4 is the main refactor worth doing; the rest are small accuracy fixes to messages and error codes.

### If you disagree
Operator: dismiss any finding by editing this section in the WIP file and marking the line `[DISMISSED]` before `feature-finalize` archives the WIP.

## Test Triage — drive-sheet.sh "the prompt shows 'Try face again'" / "the prompt shows 'Cancel'"
Classification: Obsolete test. The operator's P3.verify-human.2 decision ("keep as is") supersedes the plan's expectation that the options show as text on the prompt's first screen.
Confidence: high
Evidence: both Phase 3 verify-self runs' prompt.xml (API 37.2) show the title, an X with content-desc "Cancel", and "Verify another way", with our options behind it. The operator saw this and accepted it on 2026-12-12.
Action: the driver now asserts what the first screen actually offers: the title "Save the Mac password", a Cancel (as text or content-desc), and "Verify another way" (the way to our "Try face again"). It no longer expects "Try face again" as first-screen text.

## Test Triage — drive-sheet.sh "missing in the sheet: 'Not set' 'Set'" (+3 dependent FAILs, exit 2)
Classification: Obsolete test. The driver assumed an empty debug vault, and the operator's Phase 3 verify-human run legitimately left a dummy stored ("Stored, StrongBox, 12 Dec 2026", "Replace"). The driver then passed an empty coordinate to `dry_tap` (usage exit 2) instead of failing cleanly.
Confidence: high
Evidence: codify3/ui.xml shows "Stored, StrongBox, 12 Dec 2026" and "Replace", and the run ended with "dry_tap: usage: dry_tap <pkg> <x> <y>".
Action: the driver now starts from a known state. In a `.debug` package only (never release), when the sheet reads "Stored", it deletes the dummy through the sheet's own Delete → confirm dialog (banner-gated `dry_tap`, declared state change on the debug app's own vault) and checks "Not set". Every tap on a looked-up label goes through `tap_label`, which records a FAIL and stops when the label is missing.

## Current Node
- **Path:** Feature > finalize (done)
- **Active scope:** none (archived)
- **Blocked:** none
- **Unvisited:** none
- **Open discoveries:** none

## Discoveries
<!-- Format: [SURFACED-<date>] <target node> — <summary>
     Each entry is also logged to workflow-system/state/backlog.md -->
[SHORTCUT-2026-12-12] P2.vs.7 — the driver's prompt-cancel check failed because a clear-task relaunch disposes the sheet with the launcher's callback, so no library result follows. Extended P2.3's sheet onDispose to log `prompt result=dropped (sheet closed)` when a Set was pending, and the driver to expect it. Re-verified by a freshly spawned verify-self runner: drive-sheet.sh exit 0, 15/15.
[SURFACED-2026-12-12] Phase 2 — the debug HID service connects on a cold launch before the intent's `hidDisconnect` applies (twice, ~0.5–0.8 s, nothing sent) → backlog SURFACE-2026-12-12-DEBUG-HID-CONNECTS-BEFORE-HIDDISCONNECT.

## Retrospect
- **What changed in our understanding:**
  - `androidx.biometric` 1.4.0's launcher API works with a `CryptoObject` from a `ComponentActivity`, but its prompt model differs from the docs' picture. `DefaultCancel` is internal and is added only with no fallback. Below API 36.1 only the first fallback survives. On API 37.2 the platform puts custom options behind "Verify another way", next to its own one-tap face-retry icon.
  - Reading the library's bytecode (`javap`) answered each of these faster than the docs could.
- **Assumptions that held:**
  - The vault's seam (`VaultKeyStore` + `BlobStore`) let every failure path be unit-tested.
  - `FLAG_SECURE` on the activity plus the sheet's own window (`securePolicy`) covers screenshots and Recents.
  - The cancelled-Set path stores nothing.
  - The operator's real-biometric Set/Replace/Delete worked first time.
- **Assumptions that were wrong:**
  - "Fix the 4 MAJORs" took three verify-self runs. Each audit found another throw path (cleanup, then `ProviderException`, then stale sessions).
  - The plan expected "Try face again" next to Cancel on the prompt's first screen.
  - The driver assumed an empty debug vault, but the operator's hand check legitimately left a dummy.
  - `--ez hidDisconnect true` in the launch intent doesn't stop a cold debug process from connecting first (new backlog item).
- **Approach delta:**
  - Messages show in the sheet rather than the strip.
  - The `prompt result=` log arrived in Phase 2 instead of Phase 3.
  - `PasswordRule` gained a `CharSequence` check so the live field is never copied.
  - The safe-area guard was fixed in passing (it needed it to check a sheet).
  - Plan B was not built (operator kept the system's layout).
  - The phone-side driver grew a Delete-dialog path and fails cleanly on a missing label.

## Closure
> **Feature complete:** M3 WP3 (biometric prompt + Mac password sheet) has shipped. The phone can now set, replace and delete the stored Mac password from the Mac panel's **Mac password** sheet, each save behind a fresh fingerprint or face check (StrongBox key, no PIN fallback, `FLAG_SECURE`). To see it: **Mac → Mac password** in the app, or `probes/m3wp3/drive-sheet.sh` for the phone-side check.

Requester = operator — closure notice for self-record.
