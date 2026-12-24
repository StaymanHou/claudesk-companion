# Code-quality findings

Full bodies of findings auto-backlogged by `feature-review-quality`. Each feature gets a `# <feature> — <date>` section; `backlog.md` carries one pointer per feature. On resolve, delete the body here **and** its pointer stub in `backlog.md`, in the same commit as the `**Backlog resolved:**` CHANGELOG line.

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

## SURFACE-2026-12-11-QUALITY-ENQUEUE-PARTIAL-NOTICE
- **Source:** feature:review-quality (ship 35d909d)
- **Severity:** MINOR
- **Location:** hid/HidService.kt:173
- **Summary:** `items.all { handler.post {…} }` stops at the first failed post; if the HID thread quits mid-batch, earlier items were taken, but `HidHub.send` shows NOT_RUNNING ("nothing sent").
- **Why it matters:** A rare inaccurate notice.
- **Suggested action:** Return how many items were taken, or word the notice for a partial send.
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

# m3-wp4-unlock-key — 2026-12-12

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

# m3-wp5-acceptance — 2026-12-13

## SURFACE-2026-12-13-QUALITY-NOTIFICATION-TITLE-NOT-APP-NAME
- **Source:** feature:review-quality (ship 478632e)
- **Severity:** MINOR
- **Location:** app/src/main/java/com/claudesk/companion/hid/HidService.kt:291
- **Summary:** The foreground notification title is hardcoded "Claudesk Companion", so the "Companion DEBUG" label stops at the launcher and both apps look alike in the notification shade (where Disconnect lives).
- **Why it matters:** The label exists so the operator can tell the apps apart and run one HID service at a time.
- **Suggested action:** Use `getString(R.string.app_name)` for the title.
- **Priority:** low
- **Status:** pending

# m4-wp5-dictation — 2026-12-16

## SURFACE-2026-12-16-QUALITY-DEBUG-HOOKS-IN-MAIN
- **Source:** feature:review-quality (ship 154d1c3)
- **Severity:** MINOR
- **Location:** app/src/main/java/com/claudesk/companion/hid/HidHub.kt (`debugDryRun`), companion/Dictation.kt (`DictationHub.audioOverride`), companion/CompanionTuning.kt (`debugFlingDpPerSec`)
- **Summary:** Two more debug-only switches live as public mutable vars in the main source set (only `src/debug` writes them; release has no writer), following the existing `debugDryRun` / `debugFakePairedMac` pattern.
- **Why it matters:** each one erodes the "debug extras go in src/debug" rule a little; a release-build writer could appear by accident.
- **Suggested action:** gather the debug switches into one `internal` debug-hook object whose setters only `src/debug` calls (or a build-config-gated holder), across HidHub and DictationHub at once.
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

# m5-wp8-dictation-over-the-link — 2026-12-23

## SURFACE-2026-12-23-QUALITY-LINK-STATE-RACES-RESULTS
- **Source:** feature:review-quality (M5 WP8)
- **Target level:** feature
- **Type:** tech-debt
- **Summary:** `LinkClaudeskActions.onLinkState` is collected on `Dispatchers.IO` while results arrive on the link's control thread, and it clears whatever is in flight when it runs.
- **Context:** after a drop with a key in flight and text queued, the text can be reported `Unconfirmed` before the engine's own answer, so the key says "May have arrived" for words that never left. A late "not up" could also discard work from a new connection. The window is narrow. Found by reading, not reproduced; the race predates WP8.
- **Suggested action:** hand the state change over on the thread that settles results, or tag queued work with its connection and clear only that connection's.
- **Priority:** low
- **Status:** pending
