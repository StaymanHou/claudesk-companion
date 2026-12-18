# Architecture — revision log, M2 to M4 (archived)

Archived from `workflow-system/product/arch.md` at the M4 cycle close (2026-12-18), to keep arch.md under the entry skills' ~300-line size guard (backlog SURFACE-2026-12-16-ARCH-MD-SIZE-GUARD). These are the revision notes written from 2026-12-09 to 2026-12-16, newest first as they appeared. The text is as it stood at archiving; arch.md keeps the durable decisions, the security model and the latest milestone's design.

## Revision 2026-12-16 (M4 WP5 finalize: dictation as built)

WP5 settled arch's two open Dictation questions (show the untyped words after a drop, no retry; focus-moving keys disabled while dictating, so no re-focus) and added Send refused while dictating. As built: `DictationSession` (pure, a generation per dictation) over `RecognizerPort`/`AndroidRecognizer` (on-device first, our `AudioSource` into an audio-ended segmented session, no biasing, restart-per-segment not built); `VocabularyFixups` with a counts-only `fixups=N` log field; `ClaudeskActions.deliverText(text, onResult)` → one `HidItem.TextRun`; the view on the Dictate key's face; the mic stops on `onStop` and when Companion leaves composition. No new permission. Debug: `--es dictationAudio`, `--ez dictationDropNext`; driver `probes/m4wp5/drive-dictation.sh dry|drop|left|all`.

## Revision 2026-12-16 (M4: near-streaming dictation, applied)

The operator's 2026-12-15 correction (they fix dictation by speaking while watching the Mac) is applied across the M4 design: Dictation types each finished segment into the Prompt panel as it arrives (focus once at Dictate, segments in order, the final one after stop, Send by swipe-up on Dictate), partials stay on the phone, and the draft panel, Deliver, Discard and the 60 s "Send ⌘↵" offer are gone. `HidItem.TextRun` (WP4) keeps its loop, refusal, cancel and drop notice, but loses the strip's progress line and Stop. `deliverText` no longer focuses per call. Key Decisions, the data flow, the package layout and M4's verification are revised to match; backlog SURFACE-2026-12-15-M4-DICTATION-STREAM-TO-PROMPT is resolved by this revision.

## Revision 2026-12-13 (M4 WP2 finalize: the recognizer probe)

WP2's evidence (`probes.md` §M4 WP2) settles the Dictation adapter:
- the on-device recognizer first (the operator approved, and stays on-device even if their own voice later does better online);
- our own `AudioRecord` capture piped in as `EXTRA_AUDIO_SOURCE` in an audio-ended segmented session (the only mode holding one session across pauses), with restart-per-segment as a fallback;
- no biasing strings; the starting `VocabularyFixups` list;
- the `<queries>` entry for `RecognitionService`.

Resolves backlog SURFACE-2026-12-13-M4-DICTATION-CAPTURE-VIA-AUDIO-SOURCE. No change to permissions (`RECORD_AUDIO` was already allowed and is now declared), the security model or the milestone boundaries.

## Revision 2026-12-13 (Milestone 4 detail)

Added "Milestone 4 design detail" from the M4 research pass (`research.md`):
- two probes first: the Prompt-focus sequence on the Mac (a bare ⌘⇧O doesn't refocus a Prompt panel already in front, and an agent key focuses the CC terminal), and long HID text runs plus the Pixel's recognizer (segmented session, partials, biasing, file input, WER);
- `Mode.Companion` with a remembered last mode;
- the agent-key grid, nav cluster and Prompt/Dictate/Send row, with link-ready gating, haptics and a usage record;
- `HidItem.TextRun` on a shared `KeyRun` loop (progress, Stop, other input refused);
- dictation as a phone-side streaming, editable draft with `VocabularyFixups`, token keys and Deliver → "Send ⌘↵" under the thumb;
- the M4 verification additions.

Revised in place: `ClaudeskActions`' `focusPrompt`/`deliverText`, the `Dictation` component (tap to toggle; deliver on demand, not "final text → deliver"), the package layout and the data flow. No change to the security model, the permission allow-list (`INTERNET` stays forbidden; no `VIBRATE`, no microphone service), M1–M3, or the forward-compatibility seams, except a note for M5's request.

Design priors: `[PRIOR: visible-block-over-silent-buffer]` (keys disabled until ready, input refused while a run types), `[PRIOR: next-step-under-the-thumb]` (Deliver becomes "Send ⌘↵" for 60 s), `[PRIOR: confirm-destructive-actions]` (discarding a draft asks), `[PRIOR: one-interface-no-app-switching]` (Dictate lives in Companion mode, not in Gboard's voice typing). Each agrees with the common-sense default; flag if wrong. One backlog wording overridden, disclosed: "offline: unavailable" becomes "which recognizer + its named errors", since connectivity isn't visible without `ACCESS_NETWORK_STATE`.

## Revision 2026-12-09 (Milestone 2 detail)

Added "Milestone 2 design detail" from the M2 research pass (`research.md`):
- the toolchain moves to AGP 9.5 with built-in Kotlin, Compose BOM 2026.08, ktlint-gradle 15, and plain JUnit Jupiter;
- `HidService` thread confinement, atomic key items, and wake-on-demand buffering with a 3 s timeout and a wake log for the soak;
- the descriptor's mouse report shape;
- `KeyMapper`'s Option-sequence table;
- the `InputConnection` soft-keyboard bridge (spike first);
- the trackpoint's plateau curve with optional negative inertia;
- edge-to-edge insets;
- M2's verify additions.

Decision: HID code provenance is our own code + Apache-2.0 WearMouse, no GPL (operator). No change to M1–M4's boundaries, the security model, the permission allowlist or the forward-compatibility seams. `androidx.biometric` waits for M3.

## Revision 2026-12-12 (M2 WP5: trackpad)

The M2 trackpoint (TransferCurve plateau, optional negative inertia, a nub and a scroll strip) is replaced by a **trackpad**: position control with a mild speed-based gain and a 1€ filter, two-finger scroll, no tap action, and dedicated Left/Right buttons. This was the operator's call at WP5 verify-human, after they tried the trackpoint on the Pixel. Pointer reports are unchanged (same descriptor, same queue item), and so are the stop rules and the per-gesture logging. Settings: `pointerSpeed` replaces the trackpoint parameters and the negative-inertia switch. See "Trackpad" in Milestone 2 design detail and the Key Decision.

## Revision 2026-12-13 (M3 cycle close: resync to the code)

`product-finalize` checked this doc against the M3 build. No design changed. Recorded: the per-key link check was removed and a password run stops at the first failed `sendReport` (the WP4 MAJOR, fixed before the release build); WP1's FileVault probe and WP5's cold boot closed **not observed**, accepted on trust by the operator (go, provisional); the verify-self key line includes `authType=BIOMETRIC_STRONG`; and the real password's sent count is its length, so it is never recorded. No change to the five conditions, the permission allowlist or the milestone boundaries.

## Revision 2026-12-12 (M2 cycle close: resync to the code)

`product-finalize` checked this doc against the built app. No design changed. The edits record what the code shows: `HidHub`/`HidItem` and the pure link classes (`LinkController`, `HostPolicy`, `IdleStopPolicy`, `UiPresence`) in the package layout; the `settings/` package; `HidState.Connected` carries no device; the gate's input-safety pins; the 10-minute idle stop; the click hold lasting until lift (WP6); the soak re-scoped to wakes after forced drops; and that our link stays up rather than idling off.

## Revision 2026-12-12 (M3 WP4 finalize: resync to the code)

Unlocker and UI resynced to the WP4 build:
- `PromptFlow` / `SetSteps` / `UnlockSteps` on `VaultThreads`;
- `HidItem.Secret` + `SecretRun` + `HidHub.sendSecret`, which refuses other input while typing and has a safety deadline;
- the Unlock key's rules;
- the operator's "⏎ Log in" (a deliberate press after a fully typed password, never automatic);
- the per-key link check's real limit, backlogged before WP5.

No change to the security model's five conditions, the permission allowlist or the milestone boundaries.

## Revision 2026-12-12 (M3 WP3 finalize: resync to the code)

Biometric prompt and UI resynced to the WP3 build:
- the launcher API is kept (no FragmentActivity fallback);
- the two custom options, and their placement behind "Verify another way" on API 37.2 (operator: keep; Plan B not built);
- the sheet's entry point in the Mac panel;
- Set-flow messages shown in the sheet;
- the vault's sealed-result contract, `VaultHub`, and `KeystoreFailures`.

## Revision 2026-12-12 (Milestone 3 detail)

Added "Milestone 3 design detail" from the M3 research pass (`research.md`): a probe of our own app at the FileVault screen, riding on the operator's next natural restart, and a paced (40 ms/key) unlock burst instead of a burst probe; `PasswordVault` with a StrongBox per-use key plus `setUnlockedDeviceRequired`, a versioned blob file in `noBackupFilesDir`, and an `Invalidated` state; `androidx.biometric` 1.4.0's launcher API with a "Try face again" fallback; `PasswordRule` (printable ASCII only, so no Return or Tab can come from the password); `HidItem.Secret` (one redacted, zeroed queue item); the Unlock key and the Mac password sheet (`FLAG_SECURE`, Delete behind a dialog); M3's verify additions. Security model: condition 1 gains `setUnlockedDeviceRequired`, condition 5 the character rule. No change to the milestone boundaries, the permission allowlist or the forward-compatibility seams.

## Revision 2026-12-18 (M4 cycle close)

M4 closed **go, provisional**. "Milestone 4 design detail" is resynced through WBS WP7–WP9:
- **WP7:** the plain text field (Key Decisions).
- **WP8:** the New workspace tile, ⌘⇧N.
- **WP9:** swipe while dictating = stop + send, with five cancel reasons; the key's colour by state, red for errors only; punctuation from `EXTRA_ENABLE_FORMATTING`.
- **Archived:** the closed milestones' design detail and the revision log, to meet the size guard. Earlier revisions are in `archive/milestone-4-companion-mode-over-bluetooth/arch-revisions-m2-to-m4.md`.
