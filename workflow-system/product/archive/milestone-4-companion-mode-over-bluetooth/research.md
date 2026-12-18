---
stage: research
state: complete
updated: 2026-12-13
---

# Research

**Milestone Focus:** Milestone 4, Companion mode over Bluetooth (clustered). This covers agent keys 1–9, Prompt, Send, arrows, Enter, Esc and a **Dictate** key. Everything drives Claudesk's existing hotkeys over the M2 HID link, with **no Claudesk change** and no `INTERNET`. It also covers the dictation inputs carried in backlog SURFACE-2026-12-08-M4-DICTATION-DESIGN-INPUTS.

Inputs: `roadmap.md` M4, `vision.md`, `probes.md` §WP4 and §WP4b speech, the backlog item above, and the current Claudesk source (`../claudesk` at 0857e2b, read-only). The web searches were run on 2026-12-13; the references are below.

## Summary

- **No new library is needed for M4.** The platform `SpeechRecognizer`, Compose and the M2/M3 HID stack cover everything. The permission allow-list is unchanged: `RECORD_AUDIO` is already on it, and `INTERNET` stays forbidden.
- **Claudesk's hotkeys still match the roadmap,** but they have two focus behaviours that the companion's key sequences must design around. Both are in "Claudesk facts" below.
- **Dictation becomes a phone-side, streaming, editable draft.** It is typed over HID only when the operator delivers it, and Send stays a separate press.
- **Long prompts take a while to type over HID.** At the M2 key timing, a median prompt takes about 15 s and a long one up to a few minutes. The UI needs progress and a Stop.
- **The roadmap holds** (P5 → `/product-arch`).

## Claudesk facts (verified in `../claudesk`, 2026-12-13)

Source: `src/components/workspace/chordRegistry.ts`, `Workspace.tsx`, `prompt/PromptPanel.tsx`, `RightPanelHost.tsx`, `prompt/promptDictatedWrap.ts`.

| Chord | Effect | Companion use |
|---|---|---|
| ⌘⇧1–⌘⇧9 | Promote filmstrip tile N to center stage (app-level, fires whatever has focus; ⌘⇧0 is not a switch) | Agent keys 1–9 |
| ⌘⇧O | Show the Prompt panel (workspace-scoped) | Prompt key, Dictate delivery |
| ⌘↵ | Send the staged prompt **and submit it**. Only works while the Prompt panel is in front. | Send |
| ⇧⌘↵ | Put the staged prompt into CC's input **without submitting** | Optional "Stage" key (not in the roadmap; a candidate for the used/missed note) |
| ⌘⇧N | New workspace | Out of scope for the v1 key set (candidate) |

**Focus behaviour, the load-bearing finding:**
1. **Promoting a workspace focuses its left CC terminal.** `Workspace.tsx` (QoL-WP3) calls `ccPaneRef.focus()` on the visible edge, after one animation frame. So after an agent key, **arrows, Enter and Esc go to Claude Code**, which is exactly what answering an `AskUserQuestion` menu needs.
2. **⌘⇧O focuses the Prompt editor only when the panel was not already in front.** `PromptPanel` passes `autoFocus={visible && panelFront}` to `@uiw/react-codemirror`, whose effect calls `view.focus()` only when that value **changes** to true (`useCodeMirror.ts` l.156). Suppose the Prompt panel is already the front panel but focus is in the CC terminal, as it is right after (1). Then ⌘⇧O changes nothing, and **text typed next lands in CC's own input line**, not the Prompt panel. ⌘↵ then does nothing there, but the text is in CC's input, where a later ⏎ would submit it without review.
   - Workarounds with no Claudesk change: switch away and back (⌘⇧E or ⌘⇧D, then ⌘⇧O) so the edge fires, or click into the panel with the trackpad. ⌘⇧E has no Editor on a remote workspace (M17 WP6), so an away-and-back sequence must pick a panel every workspace has. **This must be probed on the Mac** (scratch workspace) before the Dictate delivery sequence is fixed: a WBS probe task.
   - The clean fix is Claudesk-side ("⌘⇧O always focuses the Prompt editor"). It is out of M4 scope (no Claudesk change), but it is a good candidate for a `note` / `feature-request` to Claudesk's inbox together with M5's request.
3. **Claudesk already marks Prompt-panel text as dictated.** The "mark as dictated" toggle (`promptDictatedWrap.ts`) defaults ON and wraps what is sent with a caveat, because macOS dictation leaves no DOM signal. Phone-dictated text typed over HID gets the same caveat for free, so CC is told it may contain mishearings.

## Recommended Stack

- **Speech: the platform `android.speech.SpeechRecognizer`, unchanged from arch.**
  - **On-device first:** `createOnDeviceSpeechRecognizer` when `isOnDeviceRecognitionAvailable`. WP4b found en-US installed for both recognizers on the Pixel. Fall back to the default recognizer and **record which one ran**.
  - **Long-form capture:** try `RecognizerIntent.EXTRA_SEGMENTED_SESSION` (API 33). It gives `onSegmentResults` per segment and `onEndOfSegmentedSession`, so one session spans pauses. The docs do **not** say whether the on-device recognizer honours it. If it doesn't, use the restart-per-segment loop proven on the `<oneplus>` (0–1.1 s of restart gap per prompt).
  - **Streaming:** `EXTRA_PARTIAL_RESULTS` → `onPartialResults`. Partial callbacks "may be called zero, one or multiple times… depending on the service", so the streaming view must work with sparse partials and must not assume the 216-per-prompt rate seen on the `<oneplus>`.
  - **Vocabulary:** `EXTRA_BIASING_STRINGS` (API 33) for product terms, plus a phone-side fix-up map (Claudesk, FileVault, Tailscale, adb, …). Biasing support on Pixel's on-device recognizer is undocumented, so the fix-up map is the guaranteed path.
  - **Support check:** `checkRecognitionSupport` on the default recognizer calls back three times (error 14, then `ok` twice; WP4b). Accept the first `ok` and ignore the rest.
  - **Threading:** main thread only, and `destroy()` on every exit path. A WP4b MINOR noted that the probe destroyed the recognizer on its first callback.
- **Dictation UX shape** (from the backlog item, operator-confirmed shapes 2026-12-08):
  - Tap to start, tap to stop. Capture is continuous, never one recognizer session.
  - The draft streams into a **bounded, auto-scrolling, editable** area on the phone. The partial text never streams to the Mac, because every revision would need backspace rewrites over HID.
  - Token keys `1`–`5`, `A`–`C`, `vh` and newline insert at the draft's caret. Newline is a literal line break and **never** Send.
  - **Deliver** = focus the Prompt panel (the probed sequence from finding 2), then type the draft over HID. **Send (⌘↵) stays its own press.**
  - A visible "offline: on-device / online / unavailable" state.
- **HID typing of the draft:** the existing `HidHub` text path and `KeyMapper` (ASCII + the U.S. Option layer; anything else named, never dropped). At `KEY_GAP_MS` = 12 ms (press, 12 ms, release, 12 ms) a character takes about 24 ms plus Bluetooth time. A median dictated prompt (~104 words, ~600 characters) takes about 15 s, the p75 (~248 words) about 36 s, and the longest observed (1,241 words) about 3 min. So delivery shows progress, can be stopped (any gesture loop cancels in a `finally`, M2 rule), and the companion's other keys are refused while it types ("Typing — nothing else sent", the same rule as `SecretRun`).
- **Companion UI:** Compose + Material 3 (already pinned). Haptics through `LocalHapticFeedback` with the built-in types (`VirtualKey`, `Confirm`, `Reject`), so no new dependency and no `VIBRATE` permission. *(To verify: the Compose `performHapticFeedback` path uses `View.performHapticFeedback`, which needs no permission. Check the merged manifest anyway; the guard does.)*
- **Keys → `ClaudeskActions`** (the existing seam): `focusWorkspace(n)` → ⌘⇧n, `focusPrompt()` → the probed sequence, `sendPrompt()` → ⌘↵, `deliverText(text)`, `arrow`, `enter`, `escape`. All of them go through the one serialized HID queue, and `HidClaudeskActions` sequences are pure and unit-tested (arch).
- **No new permissions.** Dictation runs only while the activity is visible, so no microphone foreground-service type (which would need `FOREGROUND_SERVICE_MICROPHONE`, not on the allow-list). Android 17's background-audio hardening applies to apps in the background and doesn't touch a visible activity.

## Concepts borrowed from the Codex Micro (reference, not a spec)

From OpenAI's Codex Micro docs:
- six agent keys that follow the most recently updated chats and light with their status;
- six remappable command keys (approve, decline, new chat, push-to-talk, send, fast mode);
- push-to-talk where hold = record, a double-tap within 350 ms = hands-free, and tap again to stop;
- a dial and a 4-way stick.

What this means for M4:
- **Agent keys:** keep slots 1–9 as the roadmap says. Status and "follow recent" need M5's link.
- **Approve / decline:** in CC these are menu choices, i.e. arrows + Enter, and Esc (decline/interrupt). M4's arrows, Enter and Esc already cover them. Whether a dedicated "approve" key earns its place is a used/missed-note question, not an M4 build.
- **Push-to-talk:** the Micro's hold-plus-double-tap is a good fit for short utterances. The operator's dictation is long (median ~104 words), so **tap-to-toggle is the primary mode**. Hold-to-talk is optional, and arch decides whether it's in the first cut (the arch currently says "push-to-talk (hold) and tap-to-toggle").

## Trade-offs

- **Platform `SpeechRecognizer` vs ML Kit GenAI Speech Recognition** (`com.google.mlkit:genai-speech-recognition` 1.0.0-alpha2):
  - ML Kit's **Basic** mode "covers the basic functionality of the platform SpeechRecognizer API" (API 31+) and offers a clean streaming flow (`AudioSource.fromMic()`, partial → final).
  - Its **Advanced** (Gemini) mode is Pixel 10 only, not the 8a.
  - It is alpha, it goes through AICore, and its merged-manifest permissions are undocumented. The `INTERNET` ban makes that a hard gate.
  - **Platform for M4.** ML Kit Basic is the fallback only if the platform path fails on segmentation or streaming; the merged-manifest guard then decides.
- **Platform recognizer vs an embedded model** (whisper.cpp MIT, sherpa-onnx Apache-2.0, Moonshine):
  - Embedded models give full control (custom vocabulary, true offline, streaming transducers in sherpa-onnx).
  - The cost: native libraries via JNI, tens to hundreds of MB of model in the APK or side-loaded, our own audio pipeline and VAD, and no measured accuracy gain on this phone.
  - **Rejected for M4.** Revisit only if the Pixel's measured WER is clearly worse than the 12–14 % the operator accepted.
- **Gboard voice typing through the existing `InputConnection` vs our own Dictate:**
  - Gboard's voice typing would reuse the keyboard bridge. But it writes composing text that revises itself, which over HID would mean backspace rewrites on every revision. The visible-password variation Keyboard mode needs also hides Gboard's mic.
  - **Our own Dictate,** drafting on the phone.
- **Streaming partials to the Mac vs drafting on the phone:**
  - Live text on the Mac's screen looks like Mac dictation. But every revision costs backspaces, and a mid-stream link drop leaves half a prompt.
  - **Draft on the phone**, deliver once. The prior `visible-block-over-silent-buffer` agrees: nothing half-delivered.
- **`EXTRA_SEGMENTED_SESSION` vs restart-per-segment:** a segmented session has no restart gap and no lost words at the boundaries, but it is unverified on the on-device recognizer. Restart is proven but loses up to about 1 s per prompt. Probe the segmented session first and keep restart as the fallback.

## Risks

1. **⌘⇧O focus (above):** a dictated draft can land in CC's own input instead of the Prompt panel. Mitigation: a probed focus sequence, a visible "typing into: Prompt panel" assumption in the UI, and Send stays separate. **Probe before building delivery.**
2. **Long HID delivery time** (15 s to 3 min). If focus moves on the Mac mid-type, the rest lands elsewhere. Mitigation: progress, Stop, other input refused while typing, and an upper bound or warning for very long drafts. A real fix (paste-speed delivery) comes with M5's link.
3. **On-device recognizer behaviour on the Pixel is unmeasured:** WER, segmented-session support, partial frequency and biasing. Mitigation: re-measure with the `probes/wp4` scoring kit at the start of the Dictate work package. The operator's accuracy verdict (12–14 % is fine with streaming + a separate Send) is the bar.
4. **Non-ASCII in dictation** (curly quotes, en dashes, auto-punctuation): `KeyMapper` covers the U.S. Option layer, and anything else is named on the strip. Normalize common ones on the phone (curly → straight quotes, and so on) before typing.
5. **Workspace slot ≠ workspace identity:** without M5's status link, key N means "the Nth tile", which shifts as workspaces open and close. That's accepted for M4 (roadmap: "labelled by slot"). The used/missed note should record when it bit.
6. **Agent keys and Esc in CC are live input to yolo-mode sessions.** A stray Enter can pick a menu option. Mitigation: arch decides key sizing and spacing, and whether Enter needs a guard. The prior `confirm-destructive-actions` governs only actions that can't be undone in one tap, so it does **not** fire on Enter (over-infer guard). Common sense: big, separated keys.

## Known unknowns (to settle in arch or as WBS probes)

- Does the Pixel's **on-device** recognizer honour `EXTRA_SEGMENTED_SESSION`, `EXTRA_PARTIAL_RESULTS` (and how often) and `EXTRA_BIASING_STRINGS`? *(LOW confidence either way: undocumented.)*
- Pixel WER for on-device vs default, online and in airplane mode, on the WP4 prompt set.
- The exact **⌘⇧O focus sequence** that works from every starting state: CC terminal focused, Prompt already in front, another panel in front, and a remote workspace without an Editor.
- Whether `LocalHapticFeedback` types feel distinct enough on the Pixel 8a's actuator (operator check at verify-human).

## Confidence

- Claudesk chord and focus facts: **HIGH**, read from source at 0857e2b. The runtime behaviour of finding 2 is **MED** until probed.
- Platform API facts (segmented session at API 33, partials "zero or more", biasing at API 33, on-device factory): **HIGH**, from the official reference.
- ML Kit GenAI modes and device support: **MED**, since the docs vary by locale (alpha1 vs alpha2).
- Embedded-model trade-offs: **MED**, from READMEs and blog posts, with no benchmark on this phone.
- HID delivery-time estimates: **MED**, from `KEY_GAP_MS` and the word counts. Bluetooth time per report is not included, so the real times are likely somewhat longer.

## Roadmap check

The roadmap holds:
- The deliverables (agent keys 1–9, Prompt, arrows, Enter, Esc, a Dictate key typed into the Prompt panel after focusing it, and the used/missed note) are buildable with no Claudesk change.
- The exit criterion stands.
- The focus finding changes *how* "after focusing it" is done (arch/WBS), not *what* M4 delivers.

→ **P5: `/product-arch`.**

### References

- Android `SpeechRecognizer`: https://developer.android.com/reference/android/speech/SpeechRecognizer
- Android `RecognitionListener` (`onSegmentResults`, `onEndOfSegmentedSession`, `onPartialResults`): https://developer.android.com/reference/android/speech/RecognitionListener
- Android `RecognizerIntent` (`EXTRA_SEGMENTED_SESSION`, `EXTRA_BIASING_STRINGS`): https://developer.android.com/reference/android/speech/RecognizerIntent
- API 33 `RecognizerIntent` diff: https://developer.android.com/sdk/api_diff/33/changes/android.speech.RecognizerIntent
- Meta's on-device recognizer notes (guard `createOnDeviceSpeechRecognizer`; en-US default): https://developers.meta.com/vr/documentation/android-apps/speech-recognition/
- ML Kit GenAI Speech Recognition: https://developers.google.com/ml-kit/genai/speech-recognition/android
- ML Kit GenAI overview: https://developers.google.com/ml-kit/genai
- ML Kit speech recognition package reference: https://developers.google.com/android/reference/kotlin/com/google/mlkit/genai/speechrecognition/package-summary
- Gemini Nano / AICore (model downloads via Private Compute Services): https://developer.android.com/ai/aicore
- Google AI Edge Gallery, on-device ASR: https://developers.googleblog.com/en/on-device-speech-recognition-and-text-to-speech-in-google-ai-edge-gallery/
- whisper.cpp with Android `AudioRecord`: https://dev.to/software_mvp-factory/wiring-whispercpp-to-androids-audiorecord-api-hjo
- sherpa-onnx (streaming models, Moonshine): https://pkg.go.dev/github.com/csukuangfj/sherpa-onnx@v1.12.33
- Scrib (whisper.cpp + sherpa-onnx Android app): https://raw.githubusercontent.com/23rd/Scrib/master/README.md
- Android 17 background-audio hardening: https://developer.android.com/about/versions/17/changes/bg-audio
- Compose `HapticFeedbackType`: https://developer.android.com/reference/kotlin/androidx/compose/ui/hapticfeedback/HapticFeedbackType
- Codex Micro docs: https://learn.chatgpt.com/docs/features/codex-micro
- Codex Micro press (Axios): https://www.axios.com/2026/07/15/openai-keyboard-codex-agents
- Claudesk source (read-only, local): `../claudesk/src/components/workspace/chordRegistry.ts`, `Workspace.tsx` (QoL-WP3 focus), `prompt/PromptPanel.tsx` (`autoFocus`), `node_modules/@uiw/react-codemirror/src/useCodeMirror.ts` l.156
