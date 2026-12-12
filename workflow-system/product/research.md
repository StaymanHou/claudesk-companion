---
stage: research
state: complete
updated: 2026-12-12
---

# Research

**Milestone Focus:** Milestone 3, the biometric login key. The phone types the Mac password, kept in a StrongBox key that each use unlocks with a fresh fingerprint or face, at the FileVault screen over the existing Bluetooth HID link, and never presses Enter (D1 = Bluetooth HID; roadmap M3; arch → Security model).

**What's already settled (not researched again):**
- The Pixel 8a meets conditions 1–3 (StrongBox granted; fingerprint and face both `BIOMETRIC_STRONG`; new enrollment invalidates the key). Source: `probes.md` §Pixel 8a catch-up.
- The phone types at the FileVault screen after a cold boot. WP1 proved it with an off-the-shelf app on this Mac, on the macOS version it still runs today (27.2.1).
- The manifest already has `allowBackup="false"`, `fullBackupContent="false"`, and `dataExtractionRules` that exclude every domain from both `<cloud-backup>` and `<device-transfer>` (M2 WP1).

### Recommended Stack

- **`androidx.biometric:biometric` 1.4.0 (stable 2026-12-02), using its new entry point, not the legacy `BiometricPrompt` class.**
  - The new launcher is `registerForAuthenticationResult()`, or `rememberAuthenticationLauncher` from `androidx.biometric:biometric-compose` 1.4.0.
  - The request is `AuthenticationRequest.Biometric` with `Strength.Class3(cryptoObject = BiometricPrompt.CryptoObject(cipher))`, and the result is an `AuthenticationResult`.
  - **Why:**
    - Since 1.4.0-alpha06 the new API takes a **`ComponentActivity`**, and our `MainActivity` is one. The legacy class needs a `FragmentActivity`, which would mean changing the activity's base class (the M1 harness had to).
    - It's the API the 1.4.0 line says replaces the legacy class and `biometric-ktx`.
    - `rememberAuthenticationLauncher` fits our Compose screens.
  - Its rc01 fix for a disposed launcher re-subscribing on `ON_START` matters for a prompt we may open twice in a row.
  - Class3 is the former `BIOMETRIC_STRONG`. Do **not** add the device-credential fallback: with a Class3 `CryptoObject` it is restricted, and the key requires a biometric anyway (condition 2).
- **"Try face again" as a custom fallback option in the prompt** (1.4.0, Android 36.1+; the Pixel is on API 37).
  - The prompt can show up to four custom fallback options in place of the single negative button (`AuthenticationRequest.Biometric.Fallback`). A click returns `AuthenticationResult.CustomFallbackSelected`.
  - One option, "Try face again", re-launches the prompt with a freshly initialized cipher. That covers SURFACE-2026-12-09-M3-FACE-PROMPT-TIMING inside the prompt, with no second screen.
  - Unverified, so probe it first: does a re-launch restart the face sensor? WP4b's retry suggests it does.
- **Key: AES-256-GCM in Android Keystore** (as arch says):
  - `setIsStrongBoxBacked(true)`; on `StrongBoxUnavailableException`, retry on TEE and record which one we got.
  - `setUserAuthenticationRequired(true)` + `setUserAuthenticationParameters(0, AUTH_BIOMETRIC_STRONG)`: timeout 0 means every operation needs a `CryptoObject`.
  - `setInvalidatedByBiometricEnrollment(true)` (the default, but set it explicitly).
  - **Add `setUnlockedDeviceRequired(true)`:** Keystore then refuses the key while the phone is locked. It costs nothing (the operator is looking at the unlocked phone when they tap Unlock) and it's one more layer under prior `never-trade-mac-security-for-convenience`.
  - Android 17's per-app key cap (50,000) is irrelevant: we hold one key.
- **Ciphertext storage: one small file in `Context.noBackupFilesDir`**, holding a version byte, the 12-byte GCM IV and the ciphertext. Not DataStore and not `EncryptedSharedPreferences`.
  - `androidx.security:security-crypto` (`EncryptedSharedPreferences`, `MasterKey`, `EncryptedFile`) is **deprecated**, and its docs point back to a plain Keystore `KeyGenerator` plus `File`, which is exactly this design.
  - DataStore adds nothing for one blob. A file we write ourselves can be overwritten and deleted precisely by `clear()`.
  - `noBackupFilesDir` sits outside Auto Backup on top of the manifest exclusions. The Keystore key never leaves the phone anyway, so a copied blob would be useless.
- **Password entry: Material 3 `OutlinedSecureTextField(state = TextFieldState)`** (Compose BOM 2026.12.00 has it).
  - Its defaults are `KeyboardType.Password` and no autocorrect, so Gboard doesn't learn the text.
  - It's single-line, blocks cut, copy and drag, and obscures the text, with an optional reveal toggle.
  - Set **`FLAG_SECURE`** on the window only while the set/replace screen is open, and clear it when the screen leaves (the flag covers the whole window). That blocks screenshots and the Recents thumbnail of the typed password.
- **No new permission.** `USE_BIOMETRIC` is already allowed. Keep removing the injected `USE_FINGERPRINT` with `tools:node="remove"` (backlog SURFACE-2026-12-08-M2-BIOMETRIC-INJECTS-USE-FINGERPRINT).
  - The 1.4.0 notes don't mention the permission. The library still ships a pre-28 fingerprint path (minSdk 23), so it presumably still injects it.
  - The merged-manifest guard will tell us either way at the first build.

### Trade-offs

- **New launcher API vs. legacy `BiometricPrompt`.**
  - For the new API: no `FragmentActivity`, Compose-native, current.
  - Against it: Google's biometric guide still shows only the legacy class, so samples are thin, and the 1.4.0 line only went stable on 2026-12-02.
  - Lean new. The fallback is cheap: the legacy class plus `FragmentActivity`, which the M1 harness used without trouble.
- **Custom "Try face again" fallback vs. our own retry button after a cancel.**
  - The fallback keeps the retry inside the prompt.
  - Our own button works on any API level, but needs an extra screen state.
  - Lean the fallback, with our own button as the plan B if the probe shows the fallback doesn't restart face.
- **`setUnlockedDeviceRequired(true)`.**
  - For it: a stolen, locked phone can't use the key even through a Keystore bug path.
  - Against it: none for our flow. The prompt only ever opens from the unlocked app.
- **A file in `noBackupFilesDir` vs. DataStore.**
  - For the file: exact, auditable deletion and no serializer.
  - Against it: a few lines of our own I/O code.
  - The settings (StrongBox vs TEE, "stored on <date>") stay in the existing `CompanionSettings` DataStore, because they aren't secret.
- **The password in memory.** `PasswordVault.withPassword` hands out a `CharArray` that is zeroed afterwards (arch). Two places can still hold copies:
  - `TextFieldState` keeps the entered text as a `CharSequence` we can't wipe;
  - the HID text path builds `HidItem`s from a `CharSequence`.

  Zeroing narrows the window; it doesn't close it on a garbage-collected runtime. Accept the residual risk (an unlocked, in-hand phone; the key needs a fresh biometric), but keep the plaintext out of `String`s and out of logs, and send it as its own queue item that zeroes its buffer once sent.

### Risks

- **⚠️ Newline or tab in the password means Enter or Tab.** `KeyMapper.ascii` maps `'\n'` (and `'\r'`) to **ENTER** and `'\t'` to **TAB**.
  - Ordinary text needs that, but a password that contained one would break condition 5 ("never followed by an automatic Enter").
  - Fix: `HidUnlocker` refuses any control character (and anything `KeyMapper` can't type) **at set time**, with a visible message, and checks again before typing. It never uses the text path's newline handling.
  - Unit-test it.
- **The password is typed into whatever the Mac has focused.** HID can't tell whether the Mac is at the FileVault screen or at a logged-in desktop.
  - If the operator taps Unlock on a logged-in Mac, the password lands in the focused field. That could be a chat box or another agent's prompt (the operator works alongside other agents on this Mac).
  - No Enter means it isn't submitted, but it's visible and may persist.
  - Mitigations for arch to choose between:
    - a pre-prompt line, "Use only at the Mac's login screen";
    - only offering Unlock in the first N seconds after the link comes up from a cold Mac. Not detectable reliably, so probably copy only.
  - This is a product-design question for arch/WBS, not a blocker.
- **The FileVault screen's Bluetooth is fragile across macOS updates.**
  - Reports through 2025–26 (macOS 26 "Tahoe") say third-party Bluetooth keyboards stop working at the FileVault or login screen after some updates. One 2026 guide says the pre-boot environment generally doesn't support Bluetooth at all.
  - WP1 proved it works on this Mac at macOS 27.2.1, which it still runs. A future update could break it.
  - Mitigations:
    - M3's exit check is a real cold boot on the macOS version current at that time;
    - re-check after each major macOS update (a note in the M3 docs);
    - fallbacks stay as recorded in arch: SSH pre-boot over Remote Login (rejected under the prior, but documented), or typing it by hand.
  - This doesn't change the roadmap.
- **Our own app at the FileVault screen is unproven.** WP1 used an off-the-shelf app. Our `HidService` connects to the Mac itself and counts the link ready 300 ms after CONNECTED. Unknowns:
  - whether the pre-boot Mac accepts that connection the way it accepted the old app's;
  - whether it drops reports at our typing speed.

  The first M3 WP should be a **cold-boot probe of our own app typing a dummy string** at the FileVault screen (one wrong-password attempt is harmless). It's operator-run, since it reboots the agent's host. Do it before building the vault UI around it.
- **Keyboard layout at FileVault.** Apple forums report that the login and FileVault screen falls back to the US ("ABC") layout regardless of the user's choice. That matches our US ANSI `KeyMapper`, so the risk is low for this operator. The dummy-string probe should include the password's character classes (symbols, shifted punctuation), written as a non-secret look-alike.
- **Face sensor timing.** One WP4b observation: the face sensor had stopped while the prompt waited on fingerprint. The custom-fallback retry and opening the prompt on an explicit tap (already planned) cover it. Whether a re-launch restarts face is unverified.
- **The new API's maturity.** biometric 1.4.0 has been stable for 10 days, with thin docs and samples. The legacy class plus `FragmentActivity` is the fallback.
- **`KeyPermanentlyInvalidatedException`** after a new enrollment, or after all biometrics are removed. Per arch, the vault deletes its blob and key and asks for the password again. Test it the WP4b way: enroll a test finger, then remove it.

### Roadmap check

- **Nothing here invalidates the roadmap.** M3's deliverables and exit criteria stand as written.
- New for arch:
  - the control-character rule;
  - the wrong-focus risk;
  - `setUnlockedDeviceRequired`;
  - the new launcher API with a custom-fallback retry;
  - the file-based blob;
  - `FLAG_SECURE` on the set screen;
  - a first WP that cold-boot-probes our own app at FileVault.

**Next:** `/product-arch` (P5).

### References

- androidx.biometric release notes (1.4.0 stable 2026-12-02; `registerForAuthenticationResult`, `biometric-compose`/`rememberAuthenticationLauncher`, `ComponentActivity`, custom fallbacks on 36.1, rc01 launcher fix): https://developer.android.com/jetpack/androidx/releases/biometric
- `AuthenticationRequest.Biometric.Strength.Class3` (`cryptoObject` parameter): https://developer.android.com/reference/androidx/biometric/AuthenticationRequest.Biometric.Strength.Class3
- `AuthenticationRequest` (crypto + credential-fallback limits): https://developer.android.com/reference/androidx/biometric/AuthenticationRequest
- Biometric auth guide (legacy `BiometricPrompt` + `CryptoObject` sample; no `CryptoObject` with device-credential fallback): https://developer.android.com/identity/sign-in/biometric-auth
- `KeyGenParameterSpec.Builder` (`setUnlockedDeviceRequired`, `setUserAuthenticationParameters`, StrongBox): https://developer.android.com/reference/android/security/keystore/KeyGenParameterSpec.Builder
- Android Keystore system (StrongBox algorithms, `StrongBoxUnavailableException` fallback, AES-GCM example): https://developer.android.com/privacy-and-security/keystore
- Keystore features (UNLOCKED_DEVICE_REQUIRED enforced by Keystore): https://source.android.com/security/keystore/features
- Android 17 behavior changes, all apps (per-app key cap; nothing biometric): https://developer.android.com/about/versions/17/behavior-changes-all
- security-crypto deprecation (`EncryptedSharedPreferences`, `MasterKey`, `EncryptedFile` → `KeyGenerator` + `File`): https://developer.android.com/reference/androidx/security/crypto/package-summary
- Migration guide away from EncryptedSharedPreferences (2026): https://proandroiddev.com/goodbye-encryptedsharedpreferences-a-2026-migration-guide-4b819b4a537a
- Auto Backup and `dataExtractionRules` (device-transfer needs its own excludes on Android 12+): https://developer.android.com/identity/data/autobackup
- Backup security best practices (`allowBackup=false` doesn't stop D2D on 12+): https://developer.android.com/privacy-and-security/risks/backup-best-practices
- Material 3 `OutlinedSecureTextField`: https://developer.android.com/reference/kotlin/androidx/compose/material3/OutlinedSecureTextField.composable
- Material 3 `SecureTextField`: https://developer.android.com/reference/kotlin/androidx/compose/material3/SecureTextField.composable
- Secure sensitive activities (`FLAG_SECURE`): https://developer.android.com/security/fraud-prevention/activities
- Third-party Bluetooth at the macOS 26 login/FileVault screen: https://discussions.apple.com/thread/256151756 ; https://www.macobserver.com/tips/how-to/macos-tahoe-26-bluetooth-issue-with-third-party-devices/ ; https://macos-tahoe.com/blog/bluetooth-keyboard-mouse-not-working-login-screen-macos-tahoe-fix-2026/
- The login/FileVault screen falls back to the US/ABC layout: https://discussions.apple.com/thread/254662704 ; https://community.jamf.com/t5/jamf-pro/show-keyboard-input-menu-on-filevault-encrypted-mac/m-p/88927
- Apple Platform Security, FileVault unlock over SSH on macOS 26+ (the recorded fallback): https://support.apple.com/en-bh/guide/security-pdf/sec8447f5049/web
