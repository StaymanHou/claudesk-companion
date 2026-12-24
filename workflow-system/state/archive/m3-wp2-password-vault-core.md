---
drive_mode: autopilot
---

# Feature: M3 WP2 — PasswordVault core (key, blob, rule, state)

**Workflow:** feature
**State:** Completed 2026-12-12 (ship 53c9a3e / 7124209)
**Created:** 2026-12-12
**Entry:** plan (small/simple. The design is fixed in `arch.md` → "Milestone 3 design detail" → PasswordVault, and the tasks come from WBS 2.1–2.6.)
**WBS:** Milestone 3, WP2. No dependencies; runs alongside WP1, the FileVault probe, which waits on the operator's next natural restart.

## Problem Statement
M3 needs a place to keep the Mac password that meets stored-password conditions 1, 3 and 4 (arch → Security model):
- an AES-256-GCM Android Keystore key that is StrongBox-backed, needs a strong biometric on every use, is invalidated by new enrollment, and works only while the phone is unlocked;
- the ciphertext in one file in `noBackupFilesDir`;
- nothing backed up.

WP2 builds that store **with no UI and no biometric prompt** (WP3 adds those). It has four parts:
- **`PasswordRule`:** printable ASCII only, so no Return or Tab can ever come from the password (condition 5's groundwork).
- **`VaultBlob`:** the file format.
- **`VaultKey`:** the Keystore key.
- **`PasswordVault`:** the `Empty` / `Stored` / `Invalidated` state machine.

The pure parts and the state machine are unit-tested over fakes, because the agent can't pass a biometric. On the Pixel, a debug-only self-test proves the key's properties: key *creation* needs no authentication, and an unauthenticated *use* must be refused.

**No third-party dependency:** platform Keystore and JDK crypto only. `androidx.biometric` arrives in WP3.

**Rules for this WP:**
- **No real password anywhere**, not in tests, logs or commits. Test values are obvious dummies.
- **Plaintext is never a `String`:** `CharArray` in and out, and byte buffers zeroed in `finally`. Log lines carry states and booleans, never lengths of the plaintext or characters.
- **The agent never sends input to the Mac.** WP2 sends nothing over HID at all.

**Out of scope:**
- the prompt, the sheet, `FLAG_SECURE` (WP3);
- `UnlockKeys`, `HidItem.Secret`, the Unlock key (WP4);
- backlog items.

## Work Tree

- [x] Phase 1: The pure parts — PasswordRule, VaultBlob, and a backup-rules guard  <!-- status: done -->
  **Observable outcomes:**
  - CLI: `zsh -lc './scripts/verify-auto.sh'` exits 0 with the new tests in the run.
  - CLI: `zsh -lc './gradlew testDebugUnitTest --tests "com.claudesk.companion.secrets.*"'` exits 0. The tests cover:
    - `PasswordRuleTest`: every control character U+0000–U+001F and U+007F is refused with `ControlCharacter(index)`; a non-ASCII letter and an emoji (surrogate pair) are refused as `NotAscii(index)`; empty and 129 characters are refused; all 95 printable ASCII characters in one 95-character password are accepted.
    - `VaultBlobTest`: round trip; truncated input, wrong version and IV length ≠ 12 are each rejected as a distinct `Malformed` reason.
    - `BackupRulesTest`: it parses `app/src/main/res/xml/data_extraction_rules.xml` and asserts that both `<cloud-backup>` and `<device-transfer>` exclude `root`, `file`, `database`, `sharedpref` and `external` with `path="."`, and that the manifest still says `allowBackup="false"`.
  - CLI: `grep -rn "toString()\|String(" app/src/main/java/com/claudesk/companion/secrets/PasswordRule.kt` finds no conversion of the password to a `String`.
  **Alignment questions:**
  - none (the rule's behaviour is fixed in arch, and the operator sees it in WP3's sheet)
  - [x] P1.1 `secrets/PasswordRule.kt` (pure): `check(password: CharArray): Verdict`, returning `Ok` / `Empty` / `TooLong(max = 128)` / `ControlCharacter(index)` / `NotAscii(index)`. The first problem wins. No `String` is built from the input, and verdicts carry indices, never characters.  <!-- status: done -->
  - [x] P1.2 `secrets/VaultBlob.kt` (pure): `encode(iv, ciphertext): ByteArray` = `[1][12][iv][ct+tag]`; `decode(bytes): Decoded | Malformed(reason)`. Constants `VERSION = 1` and `IV_LENGTH = 12`.  <!-- status: done -->
  - [x] P1.3 `BackupRulesTest`: a JVM test (working directory = the module) that reads the extraction rules XML and `AndroidManifest.xml`. A later edit that loosens either one turns the gate red (WBS 2.5).  <!-- status: done -->
  - [x] P1.4 `PasswordRuleTest`, `VaultBlobTest` as listed in the outcomes.  <!-- status: done -->
  - [x] verify-auto  <!-- status: done -->
    — evidence: `zsh -lc './scripts/verify-auto.sh'` → exit 0, "verify-auto: OK" (8 s warm: ktlint, lintDebug, all unit tests, assembleDebug, manifest guard 6 permissions, input-safety pins)
    — evidence: `gradlew testDebugUnitTest --tests "com.claudesk.companion.secrets.*"` → exit 0; PasswordRuleTest 8/8, VaultBlobTest 6/6, BackupRulesTest 2/2
    — evidence: `grep -n "toString()\|String(" secrets/PasswordRule.kt` → no match (exit 1)
  - [x] verify-self  <!-- status: done -->
    No integration boundary: the phase adds isolated new artifacts only (nothing imports `secrets/` yet).
    - [x] verify-auto.sh exits 0 with the new tests in the run — evidence: exit 0, "verify-auto: OK"; a fresh unfiltered `testDebugUnitTest`: 468 tests, 0 failures, including the 3 `secrets` suites
    - [x] the `secrets.*` tests cover every listed case — evidence: exit 0; BackupRulesTest 2, PasswordRuleTest 8, VaultBlobTest 6, all green; the runner read each assertion. Mutation replay: dropping device-transfer's `sharedpref` exclude → the set-equality check fails (missing=['sharedpref'])
    - [x] no password → `String` conversion in PasswordRule.kt — evidence: grep exit 1; only a KDoc mention
  - [x] verify-human  <!-- status: done --> — zero admissible leaves (F11)
  - [x] verify-codify  <!-- status: done -->
    Test scope: full — suite not long (runtimes.md `./scripts/verify-auto.sh` Last 53s cold, 8 s warm this phase)
    — coverage: no integration boundary (phase adds isolated new artifacts only). The behaviours are pure functions, so the unit tests written at build time (PasswordRuleTest 8, VaultBlobTest 6, BackupRulesTest 2) are the highest-level tests that reach them and already pin every outcome. No duplicates added.
    — evidence: `zsh -lc './scripts/verify-auto.sh'` → exit 0, "verify-auto: OK"

- [x] Phase 2: VaultKey, the PasswordVault state machine, and the on-device key self-test  <!-- status: done -->
  **Relevance check (before Phase 2):**
  - Requester still needs this: yes. The operator said "start wp2", and WP3/WP4 build on the vault.
  - Requirements unchanged: yes. Arch → M3 design detail → PasswordVault is unchanged since the plan.
  - Solution still feasible: yes. Phase 1's pure parts are in. `KeyInfo.isUnlockedDeviceRequired()` exists from API 36.1 (`api-versions.xml`), so the self-test can read the flag instead of reporting `requested`.
  - No superior alternative discovered: yes.
  **Verdict:** proceed
  **Build-time plan adjustments (recorded at P2.1–P2.3, 2026-12-12):**
  - **Two key/file slots (`mac-password-a` + `vault-a.bin`, `mac-password-b` + `vault-b.bin`)** replace the single alias `mac-password-v1`. A Replace writes the other slot and deletes the old one only after the new blob is on disk, so a Replace cancelled at the prompt keeps the old password. With one alias, generating the new key would have destroyed the old password before the operator confirmed.
  - **P2.3 dropped: no new `CompanionSettings` fields.** The security level is read live from `KeyInfo`, and "stored at" is the blob file's modification time. That's one source of truth instead of two that can drift.
  - **`PasswordVault` has no Android imports.** `VaultKey` (the Keystore implementation) maps `KeyPermanentlyInvalidatedException` to our own `KeyInvalidated`, so the vault and `FileBlobStore` run in plain JVM tests. `FileBlobStore` is tested against a real temp directory.
  **Observable outcomes:**
  - CLI: `zsh -lc './scripts/verify-auto.sh'` exits 0. The merged-manifest guard is unchanged: no new permission.
  - CLI: `zsh -lc './gradlew testDebugUnitTest --tests "com.claudesk.companion.secrets.PasswordVaultTest"'` exits 0. It runs over a fake key store, which hands out JDK `AES/GCM/NoPadding` ciphers with a software key, and a fake blob store. It covers:
    - a fresh vault is `Empty`;
    - `store` → `Stored(securityLevel, storedAt)`, and the blob decodes;
    - `withPassword` returns the same characters, and the `CharArray` handed to the block is all zeros after it returns, **including when the block throws**;
    - when the key store's decrypt-cipher init throws `KeyPermanentlyInvalidatedException`, the vault deletes the blob and the key and becomes `Invalidated`;
    - `clear()` from `Stored` leaves no blob and no key, giving `Empty`;
    - `store` of a password that `PasswordRule` refuses throws before touching the key or the file;
    - a malformed blob on disk reads as `Invalidated`-like "set again", not a crash (decided below);
    - the plaintext byte buffer passed to `doFinal` is zeroed after `store`.
  - CLI (state-changing, debug app on the Pixel only: creates and deletes a throwaway Keystore key under a separate alias, `vault-selftest`):
    - `adb shell am start -n com.claudesk.companion.debug/com.claudesk.companion.MainActivity --ez vaultSelfTest true`, then `adb logcat -d -s 'Companion:*'`, shows one line `vault self-test security=STRONGBOX perUse=true authType=BIOMETRIC_STRONG invalidateOnEnroll=true unlockedDeviceRequired=true unauthenticatedUse=refused refusedBy=<Exception> deleted=true`; [Revised 2026-12-12 at build: `KeyInfo.isUnlockedDeviceRequired()` exists from API 36.1, so the flag is read, not `requested`; `refusedBy=` names the exception]
    - `unauthenticatedUse=refused` means an encrypt `doFinal` without a biometric threw (`UserNotAuthenticatedException` or `IllegalBlockSizeException` caused by it): per-use authentication is enforced;
    - the self-test never touches the vault's slots (`mac-password-a`/`-b`, `vault-a.bin`/`vault-b.bin`).
  - CLI: on the same device, `adb shell run-as com.claudesk.companion.debug ls no_backup/` shows no `vault-a.bin` or `vault-b.bin` (nothing stored by the self-test).
  - CLI: `adb logcat -d -s 'Companion:*'` across the self-test contains no line with a plaintext length or ciphertext bytes. Only the self-test line and the debug-override line appear.
  **Alignment questions:**
  - (decision) A malformed or unreadable `vault.bin` (e.g. a future format, or a truncated write that somehow survived the rename) is treated as **"Enrollment changed: set again"-like: the vault clears itself and reports `Invalidated`**, instead of a separate "Corrupt" state. Reason: the remedy is the same (set the password again), and a fourth state would need its own UI copy in WP3. OK?
  - [x] P2.1 `secrets/VaultKey.kt`, behind a `VaultKeyStore` interface so the state machine is testable:
    - `generate(alias)` uses StrongBox and retries on TEE after `StrongBoxUnavailableException`, with the arch flags (`setUserAuthenticationRequired(true)`, `setUserAuthenticationParameters(0, AUTH_BIOMETRIC_STRONG)`, `setInvalidatedByBiometricEnrollment(true)`, `setUnlockedDeviceRequired(true)`);
    - `encryptCipher(alias)`, `decryptCipher(alias, iv)`, `delete(alias)`, `exists(alias)`;
    - `info(alias): KeyFacts` with security level, per-use, auth type and invalidate-on-enroll, read from `KeyInfo`. `KeyInfo` has no getter for unlocked-device-required, so the self-test reports it as `requested` (check at build; if a getter exists, use it).  <!-- status: done -->
  - [x] P2.2 `secrets/PasswordVault.kt`: the states `Empty` / `Stored(securityLevel, storedAt)` / `Invalidated`, over `VaultKeyStore` + `BlobStore` (the `noBackupFilesDir/vault.bin` implementation: temp file + `renameTo`, and `clear()` zero-overwrites before delete) + a clock.
    - `cipherForEncrypt()` makes a new key for every set.
    - `cipherForDecrypt()` handles invalidation.
    - `store(cipher, CharArray)` checks `PasswordRule` first. It encodes ASCII chars to bytes with no `String`, and zeroes the buffer.
    - `withPassword(cipher, block: (CharArray) -> T): T` zeroes in a `finally`.
    - `clear()`.
    - `state: StateFlow<VaultState>`, loaded from disk plus settings at construction.  <!-- status: done -->
  - [x] P2.3 `CompanionSettings`: `vaultSecurityLevel` (string) and `passwordStoredAt` (epoch ms), written on store and removed on clear. Not secret.  <!-- status: dropped (build-time adjustment: security level read live from KeyInfo, storedAt = the blob file mtime) -->
  - [x] P2.4 `DebugOverrides`: `--ez vaultSelfTest true` (debug builds only). It generates `vault-selftest`, logs the `KeyFacts`, tries one unauthenticated encrypt `doFinal` on a dummy byte (expecting a refusal), deletes the alias, and logs the single result line. Document the extra in the KDoc header.  <!-- status: done -->
  - [x] P2.5 `PasswordVaultTest` as listed, with `FakeVaultKeyStore` and `FakeBlobStore` in `src/test`.  <!-- status: done -->
  - [x] verify-auto  <!-- status: done -->
    — evidence: `zsh -lc './scripts/verify-auto.sh'` → exit 0, "verify-auto: OK" (after one ktlint fix: FakeVaultKeyStore's `KeyFacts(...)` call was over 140 chars; lint accepts the `SDK_INT >= 37` guard on `KeyInfo.isUnlockedDeviceRequired`). Manifest guard unchanged: 6 permissions
    — evidence: `gradlew testDebugUnitTest --tests "com.claudesk.companion.secrets.*"` → exit 0; PasswordVaultTest 21/21, PasswordRuleTest 8, VaultBlobTest 6, BackupRulesTest 2
    — evidence: `grep "^import android"` in PasswordVault.kt and BlobStore.kt → none (exit 1); `grep "Log.|println"` across `secrets/` → none (exit 1): the vault itself logs nothing
  - [x] verify-self  <!-- status: done -->
    Integration boundary: `DebugOverrides`, the existing set of debug launch options, gains `vaultSelfTest`. The consuming surface is driven below (`am start … --ez vaultSelfTest true`).
    - [x] verify-auto.sh exits 0, manifest unchanged — evidence: exit 0, "checked 6 requested permission(s) … OK", "verify-auto: OK"; no USE_BIOMETRIC / USE_FINGERPRINT / INTERNET
    - [x] PasswordVaultTest covers every listed case — evidence: exit 0, 21/21; the runner read each assertion. Note: the test "…zeroed after store and after unlock" checks only store's buffer, since unlock's doFinal input is ciphertext. Rename it at codify.
    - [x] the consuming surface: `am start -n com.claudesk.companion.debug/com.claudesk.companion.MainActivity -f 0x10008000 --ez hidDisconnect true --ez vaultSelfTest true` → logcat "vault self-test security=STRONGBOX perUse=true authType=BIOMETRIC_STRONG invalidateOnEnroll=true unlockedDeviceRequired=true unauthenticatedUse=refused refusedBy=IllegalBlockSizeException deleted=true"; keystore2 at the same moment: "Error::Km(KEY_USER_NOT_AUTHENTICATED) for AppUid(10390)" (the debug app). The debug HID service never started (`dumpsys activity services` → nothing); the release app (same pid) was brought back to the front.
    - [x] nothing stored — evidence: `run-as com.claudesk.companion.debug ls no_backup/` → "No such file or directory"; no vault-*.bin anywhere in the data dir
    - [x] logcat clean — evidence: after `logcat -c`, Companion lines: "debug hidDisconnect=true", the self-test line, plus one release-app line ("IME closeConnection()", another uid). No lengths, bytes or ciphertext.
    - [x] align (decision): a malformed/unreadable blob → the vault clears itself → `Invalidated` — evidence: PasswordVaultTest "a malformed blob on disk reads as Invalidated and is cleared", "a tampered blob fails its tag and clears the vault" (also rethrows AEADBadTagException to the caller), "a blob whose key is gone reads as Invalidated"
  - [x] verify-human  <!-- status: done -->
    - [x] P2.verify-human.1 (decision) unreadable vault file → the vault clears itself and reports `Invalidated` ("set again"), with no separate "Corrupt" state  <!-- status: done — operator 2026-12-12: "Same as re-enroll (Recommended)" -->
  - [x] verify-codify  <!-- status: done -->
    Test scope: full — last phase
    - **Coverage:** the vault's behaviours are pinned by PasswordVaultTest (21, written at build), including the operator's decision (P2.verify-human.1: malformed, tampered or keyless → `Invalidated`).
    - **Consuming surface (`DebugOverrides` → `vaultSelfTest`):** new `scripts/check-vault-selftest.sh`. It launches the debug app with `hidDisconnect` + `vaultSelfTest` in one intent, polls logcat for the app's own line, asserts the 7 fields, and brings the release app back if it had focus. Its `--check-log` mode is self-tested offline: good → 0; `unauthenticatedUse=allowed` → 1; `security=TEE` → 1; no line → 2.
    - **Rename:** "…zeroed after store and after unlock" → "…at store is zeroed afterwards". It checked store only (flagged by verify-self).
    - Fixed in passing: the script first piped into `grep -q` under pipefail (the CLAUDE.md rule), and now greps a variable.
    — evidence: `bash scripts/check-vault-selftest.sh` (live, Pixel) → exit 0, 7× ok, "vault self-test: OK"; release app back in focus
    — evidence: `zsh -lc './scripts/verify-auto.sh'` → exit 0, "verify-auto: OK" (4 s warm); PasswordVaultTest 21/21

## Current Node
- **Path:** Feature > finalize (done)
- **Active scope:** none (archived)
- **Blocked:** none
- **Unvisited:** none
- **Open discoveries:** none

## Ship
- Full suite: reused the last-phase codify run (`Test scope: full — last phase`, verify-auto OK, PasswordVaultTest 21/21); nothing changed since.
- Linters and guards: `verify-auto.sh` re-run at ship → exit 0, "verify-auto: OK".
- Cleanup: working tree clean; no TODO/FIXME in `secrets/`, its tests or `check-vault-selftest.sh`.
- Release: commits 6df231f (Phase 1) and 53c9a3e (Phase 2) on local `main`. The repo has no remote. The first push waits on the adb-serial decision (commit 3e96d8c, a wp3 quality MAJOR).

## Code-Quality Review — m3-wp2-password-vault-core

Reviewed range 6df231f^..7124209 (ship 7124209). drive_mode=autopilot: 0 CRITICAL; the 4 MAJORs and 5 MINORs were auto-backlogged to `backlog-quality-findings.md` → `# m3-wp2-password-vault-core — 2026-12-12` (pointer in `backlog.md`).

### Strengths
- The seams (`VaultKeyStore`, `BlobStore`) are well placed, and `KeyPermanentlyInvalidatedException` is mapped to the app's own `KeyInvalidated`, so the whole state machine runs as a plain JVM test against a real temp directory.
- Plaintext handling is disciplined: never a `String`, buffers zeroed in `finally` (even when the block throws), and the recording `CipherSpi` proves the store-side zeroing.
- The two-slot Replace fixes a real flaw in the planned single-alias design; it is recorded in the WIP and pinned by a cancelled-Replace test.
- `PasswordRule` and `VaultBlob` return sealed results, and verdicts never leak characters (a `toString()` test pins this).
- `BackupRulesTest` turns condition 4 into a gate check.

### Issues
**CRITICAL**
- (none)

**MAJOR**
- [VaultKey.kt:67, :97; PasswordVault.kt:78, :131] Keystore failures other than invalidation escape raw: a vanished key gives a nullable-cast NPE in `beginUnlock()`, and an init refused while the phone is locked can crash `init → refresh()`. → SURFACE-2026-12-12-QUALITY-VAULT-KEYSTORE-FAILURES-ESCAPE
- [PasswordVault.kt:66-72; VaultKey.kt:107] No single vault owner: a second instance's `refresh()` deletes another's in-flight key. → SURFACE-2026-12-12-QUALITY-VAULT-SINGLE-OWNER
- [scripts/check-vault-selftest.sh] No committed `test-check-vault-selftest.sh` (the repo pattern). → SURFACE-2026-12-12-QUALITY-VAULT-SELFTEST-SCRIPT-NO-SELFTEST
- [PasswordVault.kt:106, :143-155] Failures are thrown or signalled by `null`, not sealed results (CLAUDE.md style). → SURFACE-2026-12-12-QUALITY-VAULT-ERRORS-NOT-SEALED

**MINOR**
- [PasswordVault.kt:68] Newer-blob-by-mtime ties and clock changes. → …-VAULT-NEWER-BY-MTIME
- [VaultSelfTest.kt:25; check-vault-selftest.sh:26] Any exception counts as `refused`; `refusedBy=` isn't asserted. → …-VAULT-SELFTEST-REFUSAL-TOO-BROAD
- [DebugOverrides.kt:65] The self-test generates a key on the main thread. → …-VAULT-SELFTEST-MAIN-THREAD
- [arch.md:95, :121, :194] arch's API and file names drifted from the build. → …-VAULT-ARCH-API-DRIFT
- [PasswordVaultTest.kt:198] The `vault().let { keys.aliases() }` idiom. → …-VAULT-TEST-REOPEN-IDIOM

### Assessment
A well-built, carefully scoped foundation. The debt sits at the boundary WP3 crosses first: Keystore failures outside the one translated exception crash instead of reporting `Invalidated`; nothing stops two vault instances from deleting each other's in-flight key; and the API throws JCA exceptions instead of using sealed results. All three are cheap to fix before any caller exists. The missing committed self-test for `check-vault-selftest.sh` should come with that work.

### If you disagree
Mark a finding `[DISMISSED]` in this section before `feature-finalize` archives the WIP.

## Discoveries
<!-- Format: [SURFACED-<date>] <target node> — <summary>
     Each entry is also logged to workflow-system/state/backlog.md -->

## Retrospect
- **What changed in our understanding:** the single-alias design in arch would have destroyed the stored password as soon as a Replace began, before the operator passed the biometric. Two key/file slots fix it. Also, `KeyInfo` reports unlocked-device-required from API 36.1, so the flag can be proven on the phone rather than asserted.
- **Assumptions that held:** creating a per-use key needs no authentication, and an unauthenticated use is refused (keystore2 logs `KEY_USER_NOT_AUTHENTICATED`). That gave an agent-only on-device proof of conditions 1–3's key flags. StrongBox granted, as in WP4b. A JDK `CipherSpi` wrapper made the plaintext-zeroing claim testable on the JVM.
- **Assumptions that were wrong:** the plan put "stored at" and the security level in `CompanionSettings`; reading them live (file time, `KeyInfo`) removed a second source of truth. The review found the vault's edges thinner than its core: Keystore failures other than invalidation, multiple instances, thrown versus sealed errors. All are backlogged for the start of WP3.
- **Approach delta:** two slots instead of one alias; no settings fields; the vault split from Android behind `VaultKeyStore`/`BlobStore`; an extra on-device check script (`check-vault-selftest.sh`) as the codified consuming-surface test.

**Closure (Requester = operator — closure notice for self-record):** **Feature complete:** M3 WP2, PasswordVault core, has shipped. The phone can now keep one password, encrypted under a StrongBox key that needs a fresh fingerprint or face on every use, is wiped by a new enrollment, and is unusable while the phone is locked. There is no UI yet. `scripts/check-vault-selftest.sh` shows the key's properties on the Pixel.
