---
stage: wbs
state: complete
updated: 2026-12-13
---

# WBS — Milestone 3: Biometric login key

**Scope:** Milestone 3 only. Milestones 4–7 are tracked in `roadmap.md` and are decomposed just-in-time when M3 closes.

**Output of the whole milestone:** the Pixel stores the Mac password under the five stored-password conditions and types it at the FileVault screen over the M2 HID link when the operator taps Unlock and passes a fresh fingerprint or face check. It never presses Enter. **Exit (roadmap M3):** cold boot → FileVault unlocked from the phone over Bluetooth HID (Enter pressed separately) → desktop, with each of the five conditions demonstrated.

**Inputs:** `research.md` (M3) and `arch.md` → "Milestone 3 design detail" and "Security model". D1 = Bluetooth HID (2026-12-09). The WP4b Pixel evidence is in `probes.md` §Pixel 8a catch-up.

**Design priors consulted:**
- `[PRIOR: never-trade-mac-security-for-convenience]` agrees with:
  - checking each condition in the WP that builds it, not only at the end;
  - the probe changing nothing on the Mac;
  - an Unlock key that does less (no Enter, ASCII only) rather than more.
- `[PRIOR: confirm-destructive-actions]` agrees with Delete behind a dialog (WP3). Replace is a deliberate entry plus a biometric, so it gets no dialog.
- `[PRIOR: visible-block-over-silent-buffer]` agrees with the Unlock key being disabled until the link is ready, and with a dropped link stopping the run and saying how far it got (WP4). Nothing is queued for later.
- `[PRIOR: one-interface-no-app-switching]` agrees with the Unlock key living in Keyboard & mouse mode and the password managed in an in-app sheet, not in a separate settings app or screen flow.
- **Operator time** (memory `operator-time-lead-with-agent-evidence`): the FileVault probe (WP1) and the acceptance unlock (WP5) ride on **natural restarts** rather than scheduled sessions. Enrollment invalidation is argued from WP4b plus `KeyInfo`, and the operator may demonstrate it if they want (WP3, WP5).

**Hygiene (all WPs):**
- **The real password never reaches the agent, a probe, a test, a log or a commit.** Device checks use a dummy password the operator types.
- Logs carry counts only (`secret: N keys`), never characters or key usages.
- No real hostnames, device names or account names.

---

### WP1: Probe — our own app at the FileVault screen ✅ CLOSED 2026-12-13, provisional (with WP5, commit e57320c)
**Type:** probe
**Milestone:** 3
**Dependencies:** none (M2's release build is already on the phone)
**Size:** XS
**Learning objective:** M1 proved an off-the-shelf app types at the FileVault screen. Does **our** `HidService` (the app connects to the Mac by itself; ready 300 ms after CONNECTED) bring the link up at the pre-boot screen and type there?
**Timebox:** no agent time beyond the instructions; the operator's next natural restart (no scheduled reboot).
**Success criterion:** the operator reports a cold-boot unlock done by typing the password in the release app's Keyboard & mouse mode, then ⏎. The result is recorded in `probes.md` §M3 WP1 (works / didn't connect / connected but keys lost), plus the connect line if it's still in the phone's log buffer. If the link doesn't come up, M3 goes back to `/product-research` before WP4 (WP2 and WP3 don't depend on it).
**Tasks:**
- [x] 1.1 Write the operator's three-line instructions:
  - before the restart: release app installed and paired;
  - at the FileVault screen: open the app, wait for "ready", type the password with Gboard in Keyboard & mouse mode, press ⏎ on the modifier row;
  - afterwards: tell the agent "worked" or what happened.

  Put them where the operator will see them before a restart, as a short note in the chat and in the M3 WP1 WIP.
- [x] 1.2 After the operator reports, read `adb logcat -d -s 'Companion:*'` if the restart was recent, and record the verdict in `probes.md` §M3 WP1. No password, typed text or key usage is in any log (M2 rule), so the log is safe to quote by line type.

**Re-scoped at close (2026-12-13, operator):** 1.2's FileVault verdict was **not observed**: the operator accepted it without the restart ("I have faith in it. it will work. I'll just let you know later if it doesn't"), and backlog SURFACE-2026-12-13-M3-RESTART-UNLOCK-VERDICT carries it. The release app's real-password Unlock typed in full at a non-cold-boot (2026-12-13). Record in `probes.md` §M3 acceptance.

**Status (2026-12-12):** still waiting on a restart. The operator chose to build WP4 without the verdict, so WP1 now rides on the same restart as WP5: try the Unlock key first, then fall back to typing in Keyboard & mouse mode.

**WP1 → WP2 rationale:** WP1 is the riskiest premise (our app at pre-boot) and costs nothing to start, so it starts first. Its result only gates WP4 (the Unlocker). WP2 and WP3 build the vault and its UI, which are needed whatever the delivery path, so they don't wait for a restart.

### WP2: PasswordVault core (key, blob, rule, state) ✅ SHIPPED 2026-12-12 (commit 53c9a3e)
**Description:** the secret store with no UI. The Keystore key, the blob file, the allowed-character rule and the vault's state machine, all unit-tested apart from the Keystore calls. Covers conditions 1, 3 and 4.
**Milestone:** 3
**Dependencies:** none (parallel with WP1)
**Size:** M
**As built:** two key/file slots (`mac-password-a/-b`, `vault-a/-b.bin`) instead of one alias, so a cancelled Replace keeps the old password; 2.4's `CompanionSettings` fields dropped (the security level is read live from `KeyInfo`, "stored at" is the blob's file time); an unreadable blob reads as `Invalidated` (operator). 4 review MAJORs are backlogged to fix at the start of WP3.
**Tasks:**
- [x] 2.1 `PasswordRule` (pure): printable ASCII U+0020–U+007E, length 1–128. Its results name the problem (`ControlCharacter(index)`, `NotAscii(index)`, `Empty`, `TooLong`) without echoing the character. Unit tests cover every control character (incl. `\n`, `\r`, `\t`, U+007F), a non-ASCII letter, an emoji (surrogate pair), and the bounds.
- [x] 2.2 `VaultBlob` (pure): encode/decode version `1` | IV length | IV | ciphertext+tag. Unit tests: round trip; truncated; wrong version; IV length ≠ 12.
- [x] 2.3 `VaultKey`: alias `mac-password-v1`, AES-256 GCM/NoPadding, with:
  - StrongBox first, TEE on `StrongBoxUnavailableException`;
  - `setUserAuthenticationRequired(true)` + `setUserAuthenticationParameters(0, AUTH_BIOMETRIC_STRONG)`;
  - `setInvalidatedByBiometricEnrollment(true)`;
  - `setUnlockedDeviceRequired(true)`.

  It reads `KeyInfo` after generation and logs one line: `vault key security=<STRONGBOX|TEE> perUse=<bool> invalidateOnEnroll=<bool> unlockedDeviceRequired=<bool>`.
- [x] 2.4 `PasswordVault`:
  - states `Empty` / `Stored(securityLevel, storedAt)` / `Invalidated`;
  - `cipherForEncrypt()` (a new key each set) and `cipherForDecrypt()` (`KeyPermanentlyInvalidatedException` → `clear()` → `Invalidated`);
  - `store(cipher, CharArray)`: atomic temp + rename in `noBackupFilesDir`, plaintext bytes zeroed;
  - `withPassword(cipher) { CharArray -> }`: zeroed in a `finally`;
  - `clear()`: zero-overwrite, delete the file and the alias.

  The state machine is unit-tested over a fake cipher/key store. `securityLevel` and `passwordStoredAt` go in `CompanionSettings` (not secret).
- [x] 2.5 Backup check (condition 4): the manifest exclusions from M2 WP1 stay, and `noBackupFilesDir` is used. Agent-side, `adb shell bmgr` isn't needed: assert in a JVM test, or the gate, that `data_extraction_rules.xml` excludes every domain in both sections, so a later edit can't loosen it.
- [x] 2.6 A debug-only hook, `--ez vaultSelfTest true`, creates the key, logs the `KeyInfo` line, and deletes it again, so the agent can prove conditions 1 and 3's key properties on the Pixel without a biometric (key **creation** needs no auth). verify-self reads that line.

**WP2 → WP3 rationale:** the prompt and sheet need a working vault to drive. Building the vault headless first puts its maths and state machine under unit tests before any biometric UI exists to test through.

### WP3: Biometric prompt and the Mac password sheet ✅ SHIPPED 2026-12-12 (commit b4a9064)
**Description:** `androidx.biometric` 1.4.0 (+ `biometric-compose`) with the launcher API, and the sheet that sets, replaces and deletes the stored password. Covers condition 2 and demonstrates 1, 3 and 4 in use.
**Milestone:** 3
**Dependencies:** WP2
**Size:** M
**As built:**
- Phase 1 fixed WP2's 4 review MAJORs first: sealed results, one process-wide `VaultHub`, Keystore failures classified (cause chain walked), and the self-test's own self-test.
- The launcher API worked: no FragmentActivity fallback.
- The sheet opens from a "Mac password" button in the Mac panel (operator).
- On API 37.2, "Try face again" sits behind the system's "Verify another way", and the system's own icon is the one-tap face retry (operator: keep as is; Plan B not built).
- Condition 3's evidence is the `KeyInfo` line (`invalidateOnEnroll=true`) plus WP4b (operator skipped the enrollment demo).
- The safe-area guard now measures against the display.
- 2 review MAJORs (an un-zeroed copy if the sheet closes mid-`beginStore`, and an inline untested Set controller) are backlogged to fix at the start of WP4.

**Tasks:**
- [x] 3.1 Add `androidx.biometric:biometric` + `biometric-compose` 1.4.0 (exact pins). Remove the injected `USE_FINGERPRINT` with `tools:node="remove"`, and confirm the merged-manifest guard passes (resolves SURFACE-2026-12-08-M2-BIOMETRIC-INJECTS-USE-FINGERPRINT). `MainActivity` stays a `ComponentActivity`. If the launcher API can't take a `CryptoObject` in practice, switch to the legacy `BiometricPrompt` + `FragmentActivity` and record why in arch.
- [x] 3.2 `rememberAuthenticationLauncher` with `AuthenticationRequest.Biometric(Strength.Class3(CryptoObject(cipher)))`, no device-credential fallback, and a custom fallback **"Try face again"** that re-initialises the cipher and relaunches. Plan B, if a relaunch doesn't restart face: our own "Try again" button after the prompt closes (decided at this WP's verify-human). Map the errors (cancel, lockout, invalidated) to the strip, as in arch.
- [x] 3.3 Mac password sheet:
  - **state line:** Not set / Stored, StrongBox, <date> / Enrollment changed: set again;
  - **Set / Replace:** `OutlinedSecureTextField` + reveal toggle → `PasswordRule` → prompt → `store`, and the field is cleared on save and on dismiss;
  - **Delete:** behind a confirmation dialog;
  - **`FLAG_SECURE`** while the sheet is open, cleared on close;
  - the dry-run banner repeated in the sheet (M2 rule).
- [x] 3.4 verify-self:
  - uiautomator: the sheet's states and the Delete dialog;
  - `dumpsys window` shows `FLAG_SECURE` while the sheet is open;
  - the `vault key …` line;
  - no password, length or character in logcat across a set done by the operator with a **dummy** password (the agent can't pass a biometric);
  - `check-ui-safe-area.sh` on the sheet.
- [x] 3.5 verify-human (operator; keep it short):
  - set a dummy password with fingerprint, replace it with face, use "Try face again" once, delete it;
  - **optional:** enrollment invalidation. Enroll a test finger, see "Enrollment changed: set again", remove it.

  The default evidence for condition 3 is WP4b's run with the same key flags plus the `KeyInfo` line (memory `operator-time-lead-with-agent-evidence`). The operator decides whether that's enough.

**WP3 → WP4 rationale:** the Unlocker consumes the decrypted password, so the vault and its prompt must exist first. WP4 also waits on WP1: no point wiring the HID path until our app is known to work at the FileVault screen.

### WP4: Unlock key and HidUnlocker ✅ SHIPPED 2026-12-12 (commit fd92357)
**Description:** the Unlock key in Keyboard & mouse mode, `HidUnlocker`, `UnlockKeys` and the redacted, paced `HidItem.Secret`. Covers condition 5.
**Milestone:** 3
**Dependencies:** WP1 (verdict: works), WP3. **Operator, 2026-12-12:** built without waiting for WP1. A lock-screen check stood in for the live test, and the next natural restart covers WP1 and WP5 together.
**Size:** M
**As built:**
- **Phase 1** fixed WP3's 2 review MAJORs with `secrets/PromptFlow`, a tested begin → prompt → use sequence on `VaultThreads` shared by Set and Unlock. It also added `PasswordVault.cancel(session)` and `VaultFailure.STALE`.
- **Phase 2:** `unlock/UnlockKeys`, `HidItem.Secret` + `hid/SecretRun`, and `HidHub.sendSecret`, which refuses other input while a secret types and has a safety deadline.
- **Phase 3:** `HidUnlocker`, `UnlockSteps`, and the Unlock key next to Launch Claudesk.
- **Operator change at verify-human:** after a fully typed password the key becomes **"⏎ Log in"** for 60 s, and the operator's tap sends Return (prior `next-step-under-the-thumb`; never automatic).
- 4.6 was replaced by the operator's **lock-screen check with a dummy password** (⌃⌘Q → Unlock → dots → ⏎ shakes): it passed.
- The review MAJOR (the per-key link check can't see a drop during a run; the real guard is a failed send) is backlogged to fix before WP5's release build.
**Tasks:**
- [x] 4.1 `UnlockKeys` (pure): password `CharArray` → `KeyMapper` key items; refuses anything `PasswordRule` refuses. Unit test: for each of the 95 allowed characters, the items contain no Return, Tab, Escape or other non-character key.
- [x] 4.2 `HidItem.Secret(keys)`:
  - one queue item; 40 ms between keys;
  - checks the link before each key and stops if it drops, reporting sent/total;
  - redacted `toString` and a dry-run summary `secret: N keys`;
  - the key array is zeroed after the run.

  Unit tests: steps, redaction, and stop-on-drop over a fake link.
- [x] 4.3 `HidUnlocker : Unlocker`: `withPassword` → `UnlockKeys` → enqueue → zero.
  - On completion the strip says "Password typed (N characters). Press ⏎ to log in."
  - On a drop it says "Link dropped after N of M characters. Clear the field on the Mac."
  - It never enqueues Return.
- [x] 4.4 Unlock key in Keyboard & mouse mode, next to Launch Claudesk:
  - enabled only when the vault is `Stored` and the link is ready;
  - with no password, a tap opens the sheet;
  - prompt title "Unlock the Mac", subtitle "Types your Mac password. No Enter.";
  - opens the prompt only on an explicit tap.
- [x] 4.5 verify-self (phone only, dry run; no Mac focus):
  - Unlock disabled with no vault, and with the link down;
  - with an operator-set **dummy** password, a dry-run unlock logs exactly one `secret: N keys` line and nothing else about it;
  - `check-ui-safe-area.sh`.
- [x] 4.6 verify-human: one live unlock **on the logged-in Mac** is deliberately **not** planned, because the password would land in whatever has focus (arch: mis-aimed Unlock). The live check is WP5's FileVault unlock.

**WP4 → WP5 rationale:** acceptance needs the whole chain in a release build. Everything before it is checked on the phone alone, so the one Mac-side moment is the real FileVault screen.

### WP5: Acceptance — cold-boot unlock (release build) ✅ SHIPPED 2026-12-13 (commit e57320c)
**Description:** the M3 exit criterion in the operator's normal use. Release build on the phone, then the next natural restart is unlocked with the Unlock key.
**Milestone:** 3
**Dependencies:** WP4
**Size:** S
**Tasks:**
- [x] 5.1 Release build. `check-release-signing.sh`, the merged-manifest guard (still the M2 allowlist, no `USE_FINGERPRINT`), install over adb, and the release app re-adopts the bonded Mac. The operator sets the **real** password in the sheet themselves. The agent never sees it.
- [x] 5.2 Operator instructions for the next natural restart: open the app at the FileVault screen → wait for ready → Unlock → fingerprint or face → the dots appear → press ⏎ on the modifier row → desktop. Report "worked" or what happened (e.g. a short dot count means raise the 40 ms pace).
- [x] 5.3 Record the five conditions in `probes.md` §M3 acceptance, each with its evidence:
  1. the `KeyInfo` line;
  2. the prompt on every Unlock;
  3. WP4b + `KeyInfo`, or the operator's WP3 demo;
  4. the extraction rules + `noBackupFilesDir`;
  5. the unit tests + "Enter pressed separately".

  The verdict is provisional until the restart unlock is reported, as M2's was until dogfood (a backlog item carries it if the restart hasn't happened by close).

**Closed 2026-12-13:** 5.1 and 5.3 done (`probes.md` §M3 acceptance: five conditions go). 5.2's restart report is re-scoped like WP1 1.2: accepted by the operator, carried by SURFACE-2026-12-13-M3-RESTART-UNLOCK-VERDICT. **M3: go, provisional.**

---

## Dependency map

```
WP1 (probe, rides on a restart) ─────────────┐
WP2 (vault core) → WP3 (prompt + sheet) ─────┴→ WP4 (Unlock key + HidUnlocker) → WP5 (acceptance, rides on a restart)
```

- **Critical path:** WP2 → WP3 → WP4 → WP5. WP1 runs alongside, and its verdict gates WP4.
- **Parallel:** WP1 needs no agent work until the operator reports, so WP2 starts at once.
- **Operator touch points:** two natural restarts (WP1, WP5), and one short sheet check with a dummy password (WP3, plus the optional enrollment demo). Nothing types on the logged-in Mac.
