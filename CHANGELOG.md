# Changelog

## 2026-12-26

- **Feature shipped:** M8 WP2, Retry Wi-Fi: whenever Claudesk can't be reached, the phone's link line offers a retry that starts at once, on one row like the Bluetooth line, with Scan code and Use tailnet moved into the Claudesk panel.
- **Backlog resolved:** SURFACE-2026-12-25-LINK-RETRY-WIFI-WHEN-UNREACHABLE — Retry Wi-Fi is offered as soon as Wi-Fi fails, not only after the tailnet has failed.
- **Milestone:** M8 WP2: Retry Wi-Fi whenever Claudesk can't be reached

## 2026-12-24

- **Feature shipped:** M5 WP9, the real Claudesk — an unpaired client gets nothing from Claudesk on any address, and the phone now finds the Mac on Wi-Fi by its own name wherever it is, using Tailscale only when the operator taps it.
- **Backlog resolved:** SURFACE-2026-12-23-SHOW-DOCS-AFTER-SEND-AWAITS-CLAUDESK — a Send from the phone brings up the workspace's Docs tab in the real Claudesk dev build, with another app in front.
- **Milestone:** M5 WP9: Integration with the real Claudesk listener
- **Backlog resolved:** SURFACE-2026-12-24-ADDRESS-ONLY-CODE-AWAITS-CLAUDESK — with a phone paired, Claudesk's dev build shows an address-only code, and the phone reconnected from a scan of it with no new pairing.
- **Feature shipped:** M5 WP10 acceptance, provisionally passed: the phone's release app is paired with the installed Claudesk 0.12.1 over Wi-Fi for daily use, with a read-only recorder of how the link behaves; the full working day is still to be reported.
- **Milestone:** M5 WP10: Acceptance — a working day on the link (release build)
- **Product cycle complete:** Milestone 5, the Claudesk link: Companion talks to Claudesk directly over a paired, encrypted Wi-Fi or Tailscale link, with live names and status dots, dictation in English and 中文, Send, Clear, Restore, short replies and scrolling; closed go, provisional, with the full working day carried in the backlog.
- **Task closed:** Backlog paydown WP1: four findings the code had already settled were deleted, and the stored-password file-order finding was buried as not worth a format change.
- **Backlog resolved:** SURFACE-2026-12-09-QUALITY-MODE-FROMNAME-UNUSED — the app restores its last mode through `Mode.fromName`, so it is no longer unused.
- **Backlog resolved:** SURFACE-2026-12-09-QUALITY-SPEECH-SUPPORT-DESTROY-ON-FIRST-CALLBACK — the language-model check holds an early recognizer error and waits for the real answer; the probe that had the bug is archived.
- **Backlog resolved:** SURFACE-2026-12-08-QUALITY-SPEECH-FINISH-TIMEOUT-UNMARKED — dictation logs its own `end timeout` line, so words lost to the timeout can be told from a normal finish.
- **Backlog resolved:** SURFACE-2026-12-08-QUALITY-RUNTIMES-COLD-ENTRY — the entry measures the archived probe harness and already says it is only a first estimate.
- **Task closed:** Backlog paydown WP2: the verify-auto gate now also runs its own guards' self-tests (about 4 s, from about 60 s), refuses pipes into an early-exit grep, and its layout guard covers landscape side insets.
- **Backlog resolved:** SURFACE-2026-12-09-QUALITY-GATE-SKIPS-GUARD-SELFTESTS — the gate runs every `scripts/test-*.sh` side by side, so a weakened guard fails it.
- **Backlog resolved:** SURFACE-2026-12-13-PIPE-INTO-GREP-Q-NEEDS-A-PIN — `check-early-exit-pipes.sh` runs in the gate; the 18 pipes it found are fixed, one of which could have blanked a permission check.
- **Backlog resolved:** SURFACE-2026-12-09-QUALITY-SAFE-AREA-SIDE-INSETS — the layout guard keeps controls clear of side cutouts and button bars, and checks unlabelled toggles too.
- **Backlog resolved:** SURFACE-2026-12-09-QUALITY-SAFE-AREA-EXIT-CONTRACT — a node without bounds is reported as a malformed dump, and several attached phones are named as the problem.
- **Backlog resolved:** SURFACE-2026-12-11-FLAKY-HYGIENE-FIXTURE-2B — each case of the probe self-test now starts from a truly empty folder, dot-directories included, and nothing in it pipes into an early-exit grep.
- **Task closed:** Backlog paydown WP3: the phone test scripts always put the phone's pop-ups back, never touch the Mac without a go-ahead, and read their log checks from the phone itself, so a check can't pass on nothing.
- **Backlog resolved:** SURFACE-2026-12-16-QUALITY-POPUPS-RESTORE-TRAP-ORDER — a script that sets its own exit trap late, or calls the guard while cleaning up, no longer leaves the phone's pop-ups off.
- **Backlog resolved:** SURFACE-2026-12-12-DRIVE-KEYBOARD-TRAP-BEFORE-GREENLIGHT — `drive-keyboard.sh` asks for the greenlight before anything else, so a refused run can't start TextEdit.
- **Backlog resolved:** SURFACE-2026-12-15-DRIVE-UNLOCK-LINE-COUNT-LOG-MARKS — log marks use the phone's clock through the shared `log_mark` / `log_since`, and an unusable mark stops the run.
- **Backlog resolved:** SURFACE-2026-12-12-DRIVERS-READ-UNFLUSHED-LOGCAT-FILE — every mid-run check in the keyboard, pointer and password-sheet drivers reads the phone's own log buffer.
- **Backlog resolved:** SURFACE-2026-12-12-QUALITY-DRIVE-SHEET-RUNAS-FAILURE-PASSES — a failed `run-as` is a failed check, not a pass.
- **Backlog resolved:** SURFACE-2026-12-12-QUALITY-SPEED-MODE-RESTORE — a pointer-speed run that stops early puts the debug app back to 1.00×.
- **Backlog resolved:** SURFACE-2026-12-12-QUALITY-TOUCH-STREAM-DUPLICATION — `dry_drag` and `hid_move` share one touch stream, and the pointer driver has one `dp` helper.
- **Backlog resolved:** SURFACE-2026-12-17-QUALITY-VOICE-KEY-MATCH-UNPINNED — a self-test pins that a disabled Gboard mic key doesn't pass as the enabled one.
- **Backlog resolved:** SURFACE-2026-12-17-QUALITY-TAB-TAP-ABORTS-RETRY-LOOP — `check-ime-bridge.sh` waits for the dry-run banner before it taps, so a cold start retries.
- **Backlog resolved:** SURFACE-2026-12-17-QUALITY-IME-CHECK-LEAVES-DEBUG-HID-LIVE — `check-ime-bridge.sh` ends with the debug app's Bluetooth service stopped.
- **Backlog resolved:** SURFACE-2026-12-21-QUALITY-STANDIN-PAIR-REPLACE-FLAKY — the case waits for the old phone's `hello` instead of sleeping a second.
- **Task closed:** Backlog paydown WP4: the real-name scan now covers every file git tracks or would track and all commit messages, and the 25 account-name mentions it found in saved messages are gone.
- **Backlog resolved:** SURFACE-2026-12-07-QUALITY-HYGIENE-SCAN-SCOPE — notes, code, docs, the inbox and commit messages are all scanned, not only `probes/`.
- **Backlog resolved:** SURFACE-2026-12-07-QUALITY-HYGIENE-FAIL-OPEN — a name source that can't be read fails the check and says which one.
- **Backlog resolved:** SURFACE-2026-12-07-QUALITY-HYGIENE-TAILSCALE-NAMES — the tailnet's suffix and its other machines count as real names, and so does an attached phone's serial.
- **Backlog resolved:** SURFACE-2026-12-08-QUALITY-HYGIENE-EXCLUDE-BY-NAME — the file list comes from git, so a tracked file under a build folder is scanned.
- **Task closed:** Backlog paydown WP5: the probe scorers and note checks no longer stop on an error line, mistake a lost key for a text substitution, or leave quoted figures unchecked.
- **Backlog resolved:** SURFACE-2026-12-09-QUALITY-SITTING-LOG-HAND-TRANSCRIBED — the biometric log and its script now say which lines were typed in from live readings; the script needs the archived harness, so it wasn't rebuilt.
- **Backlog resolved:** SURFACE-2026-12-09-QUALITY-WP4B-P2-GUARD-GAPS — a missing log is named as missing, and a longer number no longer matches a shorter one.
- **Backlog resolved:** SURFACE-2026-12-09-QUALITY-SPEECH-QUOTE-NOT-VERBATIM — the default recognizer's line is quoted in full, so the check compares it with the raw log.
- **Backlog resolved:** SURFACE-2026-12-07-QUALITY-DIFF-CORPUS-SUBST-TAG — a line is tagged a substitution only when every difference in it is one.
- **Backlog resolved:** SURFACE-2026-12-07-QUALITY-CHECK-PROBES-USAGE-EXIT — `--complete` without a phase is a usage error (exit 2).
- **Backlog resolved:** SURFACE-2026-12-07-QUALITY-BT-SNAPSHOT-MALFORMED-BASELINE — a malformed baseline is refused, and a device without an address says so.
- **Backlog resolved:** SURFACE-2026-12-08-QUALITY-CHECK-PROBES-WER-FORMAT-HELPER — one helper turns the scorer's word error rate into a percentage, 100 % and above included.
- **Backlog resolved:** SURFACE-2026-12-13-QUALITY-PROBE-FAIL-NO-START-LINE — the speech probe logs its start line first, so a missing permission is reported as that.
- **Backlog resolved:** SURFACE-2026-12-13-QUALITY-CAPS-DESTROY-CANCELLED — the speech probe's stop also releases the recognizers its capability check left waiting.
- **Backlog resolved:** SURFACE-2026-12-13-QUALITY-SCORE-ALL-KEYERROR — an error line without figures counts as an error instead of stopping the scorer.
- **Backlog resolved:** SURFACE-2026-12-13-QUALITY-M4WP2-GUARD-CACHE-AND-REGEX — the scorer's table is remembered only when it finished, and labels with digits or capitals are checked.
- **Backlog resolved:** SURFACE-2026-12-13-QUALITY-M4WP2-PROSE-FIGURES-UNGUARDED — the partials-per-prompt figures in `probes.md` are compared with the raw logs.
- **Task closed:** Backlog paydown WP6: eighteen review leftovers in the app are tidied, with no change in what it does: comments match the code, dead code is gone, and the Unlock key's rules have their own file and test.
- **Backlog resolved:** SURFACE-2026-12-11-QUALITY-LAUNCH-KDOC-INTERLEAVE — the Launch Claudesk comment says what the queue really guarantees.
- **Backlog resolved:** SURFACE-2026-12-11-QUALITY-IMETRANSLATOR-LIFETIME-KDOC — the comment gives the translator's real lifetime.
- **Backlog resolved:** SURFACE-2026-12-11-QUALITY-SETSTATEIFNOSERVICE-PUBLIC — it is `internal`, like the hub's other state changes.
- **Backlog resolved:** SURFACE-2026-12-11-QUALITY-MOD-DESCRIPTION-CONSTANTS — modifier states and row keys have explicit descriptions ("Left arrow key"), and a unit test pins the safety check's list to them.
- **Backlog resolved:** SURFACE-2026-12-11-QUALITY-KEYMAPPERTEST-RELATIVE-PATHS — tests find repo files through a root set in the build file.
- **Backlog resolved:** SURFACE-2026-12-12-QUALITY-TRACKPOINT-NAMES-REMAIN — the trackpad's code and fixtures no longer speak of a trackpoint or nub.
- **Backlog resolved:** SURFACE-2026-12-12-QUALITY-VAULT-TEST-REOPEN-IDIOM — the test says that reopening the vault runs the clean-up.
- **Backlog resolved:** SURFACE-2026-12-12-QUALITY-PROMPTFLOW-DEAD-COMPLETING-FIELD — the unread field is gone.
- **Backlog resolved:** SURFACE-2026-12-12-QUALITY-PACKEDPRINTABLE-ALLOCATES-KEY — the password lookup allocates nothing per character.
- **Backlog resolved:** SURFACE-2026-12-12-QUALITY-UNLOCKKEYMODEL-FILE-AND-TEST-PLACEMENT — `UnlockKeyModel` has its own file, with its own test.
- **Backlog resolved:** SURFACE-2026-12-12-QUALITY-PROMPTFLOW-WIRING-DUPLICATED — both screens use one `rememberPromptFlow`.
- **Backlog resolved:** SURFACE-2026-12-12-QUALITY-HIDHUBTEST-RESET-LEAVES-SECRET-IN-FLIGHT — the test reset runs out any secret a failed test left typing.
- **Backlog resolved:** SURFACE-2026-12-13-QUALITY-SENDREPORT-FALSE-OVERSTATES-DROP — the comment says "typed" means handed to the Bluetooth stack, not received by the Mac.
- **Backlog resolved:** SURFACE-2026-12-13-QUALITY-SECRETLINK-NULL-BRANCH-SILENT — the unreachable branch says so and logs if it is ever reached.
- **Backlog resolved:** SURFACE-2026-12-13-QUALITY-SECRETRUN-DROP-TESTS-OVERLAP — one test covers a drop at a key's press.
- **Backlog resolved:** SURFACE-2026-12-16-QUALITY-SENDOUTCOME-SENT-TEST-ONLY — the test-only property is gone.
- **Backlog resolved:** SURFACE-2026-12-17-QUALITY-IME-OVERRIDE-LIFETIME-DOC — the debug override's comments say it lasts until reset.
- **Backlog resolved:** SURFACE-2026-12-17-QUALITY-SESSIONSTART-FIXTURE-MIXED-FLAGS — the fixture uses the app's own flags.
- **Task closed:** Backlog paydown WP7: a quick arrow or delete tap always sends its key, the Claudesk panel moves on once Allow is tapped, and a recognizer failure gives the Dictate key a red edge.
- **Backlog resolved:** SURFACE-2026-12-16-KEYREPEAT-QUICK-TAP-CAN-DROP-THE-PRESS — a repeating key's first press goes out on touch-down, before any coroutine can be cancelled.
- **Backlog resolved:** SURFACE-2026-12-24-ALLOW-LOCAL-NETWORK-LOOKS-DEAD-AFTER-THE-GRANT — after the grant the panel says "Allowed. Scan the code again." and offers the scan.
- **Backlog resolved:** SURFACE-2026-12-13-QUALITY-NOTIFICATION-TITLE-NOT-APP-NAME — the notification carries the app's own name, so the debug app's reads "Companion DEBUG".
- **Backlog resolved:** SURFACE-2026-12-12-QUALITY-INVALIDATED-COPY-TOO-NARROW — a stored password that can't be read says just that, whatever the cause.
- **Backlog resolved:** SURFACE-2026-12-18-QUALITY-DICTATESEND-COUNTS-ARMS — a second swipe while a send is already waiting is no longer counted.
- **Backlog resolved:** SURFACE-2026-12-11-QUALITY-STRIPVIEW-NOTICE-STRING-MATCH — Reconnect depends on the notice's own flag, not on its wording.
- **Backlog resolved:** SURFACE-2026-12-11-QUALITY-ENQUEUE-PARTIAL-NOTICE — when the keyboard service stops partway, the strip says only part was sent.
- **Backlog resolved:** SURFACE-2026-12-18-QUALITY-NO-ERROR-TONE — a recognizer failure gives the Dictate key a red edge; plain silence still goes back to idle.
- **Task closed:** Backlog paydown WP9: pairing a second Mac works even if the old one reconnects first, dictated text caught by a dropped link is reported correctly, and a password run that is too late stops and says so.
- **Backlog resolved:** SURFACE-2026-12-11-QUALITY-HOSTPOLICY-PAIRING-REMEMBERED-ADDRESS — the remembered Mac reconnecting no longer uses up the pairing window, and adopting a new Mac disconnects the old one.
- **Backlog resolved:** SURFACE-2026-12-23-QUALITY-LINK-STATE-RACES-RESULTS — Companion hears a link drop after the answers to everything it asked for, so words that never left aren't shown as "May have arrived".
- **Backlog resolved:** SURFACE-2026-12-11-QUALITY-LINKCONTROLLER-TIMEOUT-SNAPSHOT — a connect attempt keeps the timeout it started with.
- **Backlog resolved:** SURFACE-2026-12-12-QUALITY-DEADLINE-MESSAGE-WRONG-IF-LATE — a password run past its deadline stops at the next key and says it took too long.
- **Backlog resolved:** SURFACE-2026-12-12-QUALITY-GATEPORT-NULL-GATE-SILENT — a prompt that can't open ends the run and zeroes the password copy.
- **Backlog resolved:** SURFACE-2026-12-12-QUALITY-GATE-NO-CRYPTO-DOUBLE-MEANING — a success without a cipher, an end without a code and a missing prompt have different codes.
- **Backlog resolved:** SURFACE-2026-12-12-QUALITY-VAULTKEY-GENERATE-BROAD-NO-BIOMETRIC — "Set up a fingerprint or face first" is said only when none is enrolled.
- **Task closed:** Backlog paydown WP8: the release app no longer contains the debug hooks, and installing the debug app no longer makes it connect to the Mac by itself.
- **Backlog resolved:** SURFACE-2026-12-09-QUALITY-PROBE-HOOKS-IN-MAIN — the clipboard hook, the debug extras, the key self-test and the debug typing panel live in `src/debug` only.
- **Backlog resolved:** SURFACE-2026-12-16-QUALITY-DEBUG-HOOKS-IN-MAIN — every debug switch sits in one `DebugHooks` object that `src/main` may only read, which the gate checks.
- **Backlog resolved:** SURFACE-2026-12-12-DEBUG-HID-CONNECTS-BEFORE-HIDDISCONNECT — Android's own empty relaunch after an install was the cause; the debug app now stays off the Bluetooth link on such a start (`scripts/check-debug-install-quiet.sh`).
- **Backlog resolved:** SURFACE-2026-12-11-FAKE-PAIRED-MAC-KEEPS-LIVE-LINK — a stand-in Mac drops a live link to the real one at once.
- **Task closed:** `CLAUDE.md` was cut from 61k to 29k characters: the rules stay, and the detail moved to `docs/lessons/` and `docs/reference/`.
- **Backlog resolved:** SURFACE-2026-12-16-CLAUDE-MD-OVER-40K — the file is under the 40k limit, with closed milestones, the code map and the testing gotchas in their own documents.
- **Backlog resolved:** SURFACE-2026-12-09-M6-SESSION-VIA-CLAUDE-APP-REMOTE-CONTROL — a trial on the Pixel showed Remote Control plus a `claude://` link opens the exact session in the Claude app, so Milestone 6 uses it instead of building a session view.
- **Feature shipped:** M6 WP2, the RC key: one tap in Companion turns on Remote Control for the center-stage workspace and opens that session in the Claude app, checked on the Pixel against the stand-in Claudesk; it stays hidden until Claudesk ships its half.
- **Milestone:** M6 WP2: The RC key, against the stand-in
- **Task closed:** The four minor review findings on the RC key are fixed, with tests for an app launch that throws.
- **Backlog resolved:** SURFACE-2026-12-24-QUALITY-RC-PUSH-LISTENER-UNGUARDED — a listener that throws on a pushed session no longer closes the link, and a failed open shows a notice.
- **Backlog resolved:** SURFACE-2026-12-24-QUALITY-RC-TIMER-DEFAULT-NOOP — the RC key's timer and opener are required, so no call site can lose the 25 s limit.
- **Backlog resolved:** SURFACE-2026-12-24-QUALITY-RC-ONLINKDOWN-THREE-LOCKS — a link drop reads the wait's state only after ending it, so it can't change underneath.
- **Backlog resolved:** SURFACE-2026-12-24-QUALITY-RC-DRIVER-ID-CHECK-SKIPS-LINES — the RC driver takes out only the app's own word before looking for a session ID, never the whole line.
- **Task closed:** The RC key opens a session only for the push that names its own request, checked on the Pixel with a late push arriving while the next tap waited.
- **Backlog resolved:** SURFACE-2026-12-24-RC-PUSH-NAMES-NO-REQUEST — Claudesk's push carries the `req_id` it answers and the phone ignores any other, so a late one can't end the next tap's wait.
- **Feature shipped:** M6 WP3: the RC key works against the real Claudesk (Remote Control off, on, busy, after `/clear`, after a disconnect, over an open question) and is in the installed release app.
- **Milestone:** M6 WP3: Real Claudesk, end to end, and release
- **Product cycle complete:** Milestone 6, session handoff to the Claude app: one tap in Companion opens a workspace's live Claude Code session in the Claude app; Milestone 7 (remote use) closed with it, needing no build of its own.
- **Backlog resolved:** SURFACE-2026-12-08-QUALITY-ADB-SERIAL-IN-WIP — the retired test phone's serial was removed from the one early commit that held it; every commit from there on has a new ID, and the IDs quoted in the repo were updated to match.

## 2026-12-23

- **Feature shipped:** M5 WP7 link-only keys: Companion gets Clear (two taps), Restore, eight short-reply keys counted from the operator's own messages, project picking with the arrows, and a scroll strip with momentum for both of Claudesk's panels, all over the link in a new one-screen layout.
- **Milestone:** WP7: New link-only keys — Clear, Restore, scroll both panels, project picker; the button set
- **Backlog resolved:** SURFACE-2026-12-21-QUALITY-LEGRACE-DEAD-RACE-AND-STALE-DOCS — the race code is gone: `LinkEngine` holds one connection attempt at a time, with `LegFailure` for its verdict.
- **Backlog resolved:** SURFACE-2026-12-21-QUALITY-PINS-BACKUP-NOT-IDEMPOTENT — a second pins save keeps the first backup, and a driver whose restore isn't confirmed warns loudly with the recovery.
- **Backlog resolved:** SURFACE-2026-12-21-QUALITY-ASKLEG-STALE-AFTER-NETWORK-CHANGE-AWAY — a network change while the app is away clears the Wi-Fi question, so the return tries Wi-Fi first.
- **Backlog resolved:** SURFACE-2026-12-21-QUALITY-ADOPT-DOESNT-RESET-LEG-CHOICE — a new pairing resets the leg choice, so Wi-Fi is tried again.
- **Backlog resolved:** SURFACE-2026-12-21-QUALITY-KEYS-INFLIGHT-NO-SAFETY-NET — the keys queue clears whenever the link leaves `Up`, so a lost answer can't block it.
- **Backlog resolved:** SURFACE-2026-12-21-QUALITY-SHORTCUTS-LIST-CONTAINS-LINK-ESC — the list is now `SHORTCUT_ROW_LAYOUT`, a layout and not a claim about the carrier.
- **Backlog resolved:** SURFACE-2026-12-21-QUALITY-LASTAGENT-OUTLINE-DEAD-CODE — the unused last-sent-tile code was removed.
- **Backlog resolved:** SURFACE-2026-12-21-QUALITY-SHORTCUTS-DEFAULT-HIDES-HID-DEP — `CompanionController.shortcuts` is a required parameter.
- **Backlog resolved:** SURFACE-2026-12-21-QUALITY-FOCUSWORKSPACE-DOC-STALE — the `focusWorkspace` doc describes the link request.
- **Backlog resolved:** SURFACE-2026-12-21-QUALITY-DRIVE-PANEL-CONFIRM-LOOP-LEAKS — `drive-panel.sh`'s confirm loop ends with its stand-in.
- **Backlog resolved:** SURFACE-2026-12-21-QUALITY-GATE-SOURCE-TEST-BRITTLE — the gate source test says what it pins and why.
- **Backlog resolved:** SURFACE-2026-12-21-QUALITY-STANDIN-ONE-CONNECTION-DOC-PLACEMENT — the stand-in's `--one-connection` doc sits with its options.
- **Backlog resolved:** SURFACE-2026-12-16-QUALITY-COMPANION-TUNING-LOCATION — `CompanionTuning` has its own file, without the retired strip switches.
- **Backlog resolved:** SURFACE-2026-12-21-LINK-DRIVERS-DONT-RESTORE-PAIRING — every link driver sets the operator's real pairing aside and puts it back (`lib-link-pins.sh`); modes that delete the link key refuse without `ALLOW_REPAIR=1`.
- **Backlog resolved:** SURFACE-2026-12-16-SCROLL-STRIP-DEFERRED-TO-M5 — the scroll strip is back, over the link with no pointer jump, 2.5 times faster and with momentum.
- **Backlog resolved:** SURFACE-2026-12-16-SCROLL-THE-RIGHT-PANEL-TOO — a ◧/◨ toggle picks the panel the strip scrolls (on Docs, Claudesk still moves the list until it ships our request).
- **Backlog resolved:** SURFACE-2026-12-18-GUARD-SUITE-NEAR-BASH-CAP — the guard suite runs its self-tests in parallel: 568 s → 117 s.
- **Backlog resolved:** SURFACE-2026-12-17-M5-BUTTON-SET-FINDINGS (partly) — the M5 layout and key set are chosen and built; what the dogfood day shows is still open.
- **Backlog resolved:** SURFACE-2026-12-23-DOCS-SCROLL-AWAITS-CLAUDESK — Claudesk's dev build scrolls the open document on the Docs tab instead of the document list, confirmed with a flick on the phone.
- **Feature shipped:** M5 WP8 dictation over the link: Dictate and Send go over the Claudesk link into the workspace dictation started in, whatever has the Mac's focus and without Bluetooth, in English or 中文 (hold Dictate to switch), and a sent prompt is followed by that workspace's Docs tab.
- **Milestone:** WP8: Dictation over the link + 中文
- **Backlog resolved:** SURFACE-2026-12-17-DICTATION-OTHER-LANGUAGES-ZH — a long press on Dictate switches between English and 中文, recognized on the phone and delivered over the link.
- **Backlog resolved:** SURFACE-2026-12-23-LINKHUBTEST-LOG-RACE — `LinkHubTest` waits for its log lines, and passed 25 runs in a row.
- **Backlog resolved:** SURFACE-2026-12-23-QUALITY-SCROLL-GESTURE-UNTESTED-IN-COMPOSABLE — the scroll strip's gesture and fling decisions are `ScrollGesture`, a pure class with tests.
- **Backlog resolved:** SURFACE-2026-12-23-QUALITY-PHRASE-SWAP-NOT-ONE-LINE — a short reply's cap, description and action come from its `Phrase`, and the drivers read `keys.tsv`; a swap is two lines that a test holds together.
- **Backlog resolved:** SURFACE-2026-12-23-QUALITY-SCROLL-REFUSAL-NOT-PER-TARGET — a refused scroll affects only its own workspace and panel.
- **Backlog resolved:** SURFACE-2026-12-23-QUALITY-CLEAR-TARGET-REREAD — a confirmed Clear runs only on the workspace it was armed for.
- **Backlog resolved:** SURFACE-2026-12-23-QUALITY-PINS-BACKUP-SURVIVES-REPAIR — a real re-pair replaces a leftover pairing backup, and a stand-in's doesn't.
- **Backlog resolved:** SURFACE-2026-12-23-QUALITY-COMPANIONMODE-KDOC-STALE — `CompanionMode`'s doc names the link keys and the one HID row.
- **Backlog resolved:** SURFACE-2026-12-23-QUALITY-BOTH-LEGS-WORDING-LEFT — the last "both legs" comments say one leg at a time.
- **Backlog resolved:** SURFACE-2026-12-23-QUALITY-GATE-SOURCE-TEST-STRIP-HID — the source test pins that the HID flag reaches nothing but the per-key rule.
- **Backlog resolved:** SURFACE-2026-12-23-QUALITY-ARCH-ENABLE-RULE-SIGNATURE — arch.md gives the enable rule with its `KeyContext`.
- **Backlog resolved:** SURFACE-2026-12-16-QUALITY-RUN-END-NOTICE-BY-PREFIX — text runs and their notices are gone with the HID text path.
- **Backlog resolved:** SURFACE-2026-12-18-QUALITY-DUPLICATE-PUNCTUATION-SETS — the join rule and the log count share `Joining.CLOSING_MARKS`.
- **Backlog resolved:** SURFACE-2026-12-18-QUALITY-DROPSEND-STREAM-ORPHAN — the Bluetooth dictation driver and its background log stream are gone.
- **Backlog resolved:** SURFACE-2026-12-18-QUALITY-TAPCANCEL-RING-BUFFER — the new link driver's `tapcancel` run is short enough for the phone's log buffer.
- **Backlog resolved:** SURFACE-2026-12-18-QUALITY-TONE-SAMPLES-STALE — the driver that compared colour samples across runs is gone; the new one reads the key's tone tag.

## 2026-12-21

- **Feature shipped:** M5 WP5 pairing: the phone pairs with Claudesk by scanning its Pair Phone QR, the same TLS connection becomes the link, and a Claudesk panel on the strip offers Pair, Pair again and a confirmed Unpair (verified for real against Claudesk's dev build).
- **Milestone:** WP5: Pairing — QR scan, `PairingFlow`, Unpair
- **Backlog resolved:** SURFACE-2026-12-19-QUALITY-LINK-HUB-SWALLOWED-EXCEPTIONS — every `LinkHub` control task, scheduled task and heartbeat tick now runs guarded and logs `link: control error err=<Class>` before a retry, leg and reader threads that throw settle as network failures, and `LinkHubTest` pins it on the JVM.
- **Backlog resolved:** SURFACE-2026-12-19-QUALITY-LINK-FIRST-READ-SSL-AS-PIN-MISMATCH — a first-read TLS error is "pair again" only when Claudesk sent an alert; a reset is the network and is retried (`drive-link.sh reset`).
- **Backlog resolved:** SURFACE-2026-12-19-QUALITY-LOCAL-NETWORK-ALLOW-NO-SETTINGS-FALLBACK — the strip's Wi-Fi Allow opens the app's settings page once Android stops showing the dialog (`LocalNetworkAsk`, `drive-allow.sh denied`).
- **Backlog resolved:** SURFACE-2026-12-19-QUALITY-LINK-SEND-FAIL-DROPS-ALL-EXPIRY — a failed send now closes the connection, so every request in flight settles as dropped.
- **Backlog resolved:** SURFACE-2026-12-19-QUALITY-LINK-HUB-STALE-LOG-COMMENT — the log hook is a constructor parameter that `LinkHubTest` really uses.
- **Backlog resolved:** SURFACE-2026-12-19-QUALITY-LINK-CLAUDESK-VERSION-PLACEMENT — `claudeskVersion` is set beside the identity when a connection comes up and cleared when it ends.
- **Backlog resolved:** SURFACE-2026-12-19-QUALITY-KEYHOLD-RESET-DEAD — the unused `KeyHold.reset()` and its test were removed.
- **Backlog resolved:** SURFACE-2026-12-19-QUALITY-LINK-FORMATTER-WRAPPED-CONDITIONS — the formatter-wrapped conditions in `LinkProtocol` and `ClaudeskView` were rewritten to read on one line.
- **Backlog resolved:** SURFACE-2026-12-19-QUALITY-LINK-DEBUG-THREAD-NO-CATCH — the debug `link-debug` thread logs `link: debug error err=<Class>` instead of crashing the app.
- **Backlog resolved:** SURFACE-2026-12-19-QUALITY-DRIVE-LINK-BOTH-LOSER-CHECK-LOOSE — `drive-link.sh both` now requires the losing leg by name to be closed or to have failed first.
- **Backlog resolved:** SURFACE-2026-12-19-QUALITY-PROBE-BUILD-RECOVERY-DOC-DRIFT — CLAUDE.md now points at the one recovery recipe in `probes/m5wp1/drive-link.sh`.
- **Backlog resolved:** SURFACE-2026-12-21-WORKSPACES-SLOT-NULL-DROPS-SNAPSHOT — a `workspaces` item with `slot: null` (the 10th tile on) is now kept, and the stand-in sends it too (`many.json`).
- **Backlog resolved:** SURFACE-2026-12-21-QUALITY-CLAUDE-MD-WP5-STATUS-DRIFT — CLAUDE.md records WP5 as done and gives `drive-pair.sh all` its measured time.
- **Feature shipped:** M5 WP6 Companion over the link: the agent tiles show each Claudesk workspace's live name and status dot, and New, Focus Claudesk and the tokens/⏎/arrows/Esc are link requests that work with Claudesk behind other apps; the link opens one leg at a time (Wi-Fi first, then it asks before using the tailnet).
- **Milestone:** WP6: Companion over the link — live tiles, keys, Focus Claudesk
- **Backlog resolved:** SURFACE-2026-12-21-QUALITY-PAIRING-CANCEL-DOESNT-STOP-THREAD — the pairing thread checks its generation before each leg, so a cancel never goes on to the Wi-Fi leg or sends `pair`.
- **Backlog resolved:** SURFACE-2026-12-21-QUALITY-PANEL-PAIRED-FROM-LINK-STATE — the Claudesk panel's "Paired" comes from the stored pins (`LinkHub.paired`), so a first pairing reads "Not paired" until the Mac confirms.
- **Backlog resolved:** SURFACE-2026-12-21-QUALITY-PAIRING-ESCAPES-CONTROL-RECOVERY — a control error also ends a pairing as failed and closes its socket and any unadopted connection, so the link connects again.
- **Backlog resolved:** SURFACE-2026-12-21-QUALITY-PAIRING-END-STATE-STICKS — an ended pairing clears when the panel closes or the link is refused, and Unpair's idle state is logged like every other pairing state.
- **Backlog resolved:** SURFACE-2026-12-21-QUALITY-PAIRING-CONNECT-SKIPS-HOLD — every reconnect outside the UI's return goes through one `reconnectIfAllowed()` that respects the debug hold and the UI being away.
- **Backlog resolved:** SURFACE-2026-12-21-QUALITY-OPEN-PAIRING-DUPLICATES-HANDSHAKE — `open` and `openPairing` share one TLS 1.3 handshake helper and one exception-chain naming.
- **Backlog resolved:** SURFACE-2026-12-21-QUALITY-UNUSED-SEAMS — `StripActions.scanQr` has no silent default and `LinkHub.engine` is a `val`.
- **Backlog resolved:** SURFACE-2026-12-21-LEG-RACE-VS-CLAUDESK-ONE-CONNECTION — the link no longer races both legs: one leg at a time, Wi-Fi first, and a failed Wi-Fi leg asks Retry Wi-Fi / Use tailnet (verified against Claudesk (dev): up on Wi-Fi in ~100 ms and held).

## 2026-12-19

- **Feature shipped:** M5 WP4 link core: the phone holds a paired, mutually authenticated TLS 1.3 link to Claudesk over the tailnet and, when granted, direct Wi-Fi (both raced, with reconnect, heartbeat, idle stop and refusals that never loop), shown as a second line on the connection strip.
- **Milestone:** WP4: Link core — `LinkHub`, `LinkProtocol`, both legs, permissions
- **Backlog resolved:** SURFACE-2026-12-18-QUALITY-PICKER-NONHASHABLE-KILLS-READER — the stand-in's `handle()` now has a catch-all answering `internal` and checks that a picker action is a string, so a malformed request no longer kills its reader thread.
- **Backlog resolved:** SURFACE-2026-12-18-QUALITY-SESSION-START-RACES-BROADCAST — the stand-in now registers a connection and sends hello, workspaces and focus as one locked step, so no broadcast can precede the hello.
- **Backlog resolved:** SURFACE-2026-12-18-QUALITY-LINK-CLIENT-RECONNECT-SHARES-READER-STATE — `link-client.py` keeps its reader state per connection, so a reconnect starts clean.
- **Backlog resolved:** SURFACE-2026-12-18-QUALITY-MAIN-THREAD-TRACEBACK-PATH — the stand-in installs a `sys.excepthook` that logs only the exception type, so no traceback carries a path.
- **Backlog resolved:** SURFACE-2026-12-18-QUALITY-CTYPES-PTR-MAY-CRASH — the stand-in's ctypes self-check now says plainly that another CPython layout makes it refuse or crash.
- **Backlog resolved:** SURFACE-2026-12-18-QUALITY-TEST-PIPES-INTO-HEAD — the two test pipes into `head` were replaced by `sed -n` and `grep -m1`.
- **Backlog resolved:** SURFACE-2026-12-18-QUALITY-TEST-START-SILENT-ON-NO-READY — the stand-in self-test's `start()` now fails loudly when the ready file never appears and retries once on another port.
- **Backlog resolved:** SURFACE-2026-12-18-QUALITY-LINKPROBE-ONCREATE-REPLAYS-INTENT — moot: the WP1 probe build type and its activity were removed in M5 WP4.
- **Backlog resolved:** SURFACE-2026-12-18-QUALITY-GATE-SKIPS-PROBE-VARIANT — moot: the probe build variant the gate skipped no longer exists (removed in M5 WP4).
- **Backlog resolved:** SURFACE-2026-12-19-LINK-KEY-UNLOCKED-DEVICE-REQUIRED — partly: a refused link key now reads `Link refused: unlock the phone with your PIN` on the strip and arch records the decision; counting refusals at the M5 acceptance day stays open.

## 2026-12-18

- **Feature shipped:** M4 WP9 Dictate: a swipe up while dictating now stops and sends the prompt once the last words have typed (a drop, recognizer error, timeout, tap or leaving Companion mode cancels it), the Dictate key shows its state by colour (listening blue, typing amber, send waiting green, red only for errors), and dictated text arrives punctuated by the on-device recognizer's own formatting.
- **Milestone:** WP9: Dictate — state colour, swipe up stops and sends, punctuation
- **Backlog resolved:** SURFACE-2026-12-17-QUALITY-TILE-TITLEBAR-CORNERS — the agent tiles are clipped to their rounded shape, so the title-bar hairline no longer pokes past the corners.
- **Backlog resolved:** SURFACE-2026-12-17-QUALITY-TILE-GRID-ENABLED-NOT-PER-KEY — the tile grid now asks the controller per key whether each tile is enabled while dictating.
- **Backlog resolved:** SURFACE-2026-12-17-QUALITY-USAGE-TOP-RESTATES-TILES — the Usage sheet's first column is built from the shortcut row plus the tile grid's own list.
- **Backlog resolved:** SURFACE-2026-12-17-QUALITY-WORKSPACE-BY-ORDINAL — each Companion key carries an explicit workspace number instead of one counted from the enum order.
- **Feature shipped:** M4 WP6 acceptance: the release build of all M4 work (through WP9) is installed on the phone and live, and M4 closed as go, provisional, with the dogfood day carried by a backlog item, as M2 and M3 did.
- **Milestone:** WP6: Acceptance — a working day from the phone (release build)
- **Backlog resolved:** SURFACE-2026-12-16-ARCH-MD-SIZE-GUARD — at the M4 cycle close arch.md was cut to 294 lines by archiving the M2 and M3 design detail and the revision log with their milestones.
- **Backlog resolved:** SURFACE-2026-12-16-QUALITY-WORKSPACE-FROM-ORDINAL — WP9 gave each Companion key an explicit workspace number instead of one derived from the enum order.
- **Product cycle complete:** Milestone 4, Companion mode over Bluetooth: a Companion mode drives Claudesk over Bluetooth HID with 30 keys, near-streaming punctuated dictation with swipe-to-stop-and-send, and a usage record, plus Gboard's mic in Keyboard & mouse mode; closed go, provisional, with the dogfood day carried in the backlog.
- **Feature shipped:** M5 WP2: the companion-link feature request went to Claudesk's inbox. It asks for a paired, mutually authenticated listener (Tailscale always, Wi-Fi on trusted networks only) so the phone controls Claudesk directly, never through macOS keystrokes: live workspace status, keys into the focused terminal or Prompt, text delivery, send, Clear/Restore, scroll, the project picker, bring-to-front and a filmstrip divider.
- **Milestone:** WP2: The Claudesk `feature-request` (protocol v1 and everything Claudesk-side)
- **Feature shipped:** M5 WP1 link probe: on the Pixel, the Wi-Fi leg and Bonjour need Android's local-network permission while the tailnet leg doesn't, a StrongBox key does the mutual-TLS handshake in ~90 ms per connect, Bonjour finds the Mac on the phone's hotspot, Google's code scanner needs no camera permission, and Mandarin dictation works on-device as `cmn-Hans-CN` at 5.8 % character error rate.
- **Milestone:** WP1: Probe — the network legs, TLS from Keystore, discovery on the hotspot, zh-CN recognition
- **Backlog resolved:** SURFACE-2026-12-17-DICTATION-OTHER-LANGUAGES-ZH (partly) — Mandarin recognition on the phone is confirmed as `cmn-Hans-CN` at 5.8 % CER; the language switch and link delivery remain for M5 WP8.
- **Task closed:** Claudesk's reply to the companion-link request (its milestone M21: protocol v1 adopted with 11 changes, no Bonjour) is folded into M5's arch, WBS and CLAUDE.md, with the Wi-Fi address now reported by Claudesk in `hello.lan` and request ordering confirmed, both settled by a direct message to the Claudesk session.
- **Feature shipped:** M5 WP3 stand-in Claudesk: `probes/m5wp3/fake-claudesk.py` speaks the companion link's protocol v1 as Claudesk adopted it and pairs the way Claudesk will, so the phone side of WP4–WP8 can be verified with no Claudesk build and no Mac input.
- **Backlog resolved:** SURFACE-2026-12-18-QUALITY-MOBILE-DATA-RESTORE-ASYMMETRIC — drive-link.sh's MOBILE_DATA=off now turns mobile data back on unless it was exactly off before.
- **Backlog resolved:** SURFACE-2026-12-18-QUALITY-DRIVER-LOG-FILTER-MAC-CLOCK — drive-link.sh keeps a run's probe.log lines by run id, so a phone clock behind the Mac's loses nothing.
- **Backlog resolved:** SURFACE-2026-12-18-QUALITY-DRIVER-HYGIENE-VACUOUS-PASS — the driver's log checks now fail on a missing or empty log and require exactly one single-address listener.
- **Backlog resolved:** SURFACE-2026-12-18-QUALITY-DRIVER-HYGIENE-REGEX-NARROW — the shared lib-link-hygiene.sh catches IPv6 literals and .local names as well as IPv4 and fingerprints.
- **Backlog resolved:** SURFACE-2026-12-18-QUALITY-DRIVER-CONTROL-NOT-PER-STORE — the positive control is per key store, so a denied cell runs only after its own store's granted cell connected.
- **Backlog resolved:** SURFACE-2026-12-18-QUALITY-DRIVER-FRONT-PIPES-INTO-HEAD — front() in drive-link.sh and run-probe.sh uses grep -m1 instead of piping into head.
- **Backlog resolved:** SURFACE-2026-12-18-QUALITY-TLS-ECHO-MAKEFILE-NOT-CLOSED — tls-echo.py closes each connection's makefile, leaving no fd behind.
- **Backlog resolved:** SURFACE-2026-12-18-QUALITY-M5WP1-PIN-BONJOUR-UNTESTED — the m5wp1-p5 pin's 'Bonjour first' check now has a mutation case in test-check-probes.sh.
- **Backlog resolved:** SURFACE-2026-12-18-QUALITY-WBS-STALE-AUTO-CONFIRM-FLAG — WBS 3.2 and 5.4 name the stand-in's shipped --confirm yes flag.
- **Milestone:** WP3: A stand-in Claudesk listener (`probes/m5wp3/fake-claudesk`)

## 2026-12-17

- **Feature shipped:** M4 WP7 Keyboard & mouse plain text field: the "Type here" surface now reports plain text with learning allowed, so Gboard's mic (voice typing) and glide work in Keyboard & mouse mode, with auto-correct reaching the Mac as Backspaces plus the fixed word (the operator accepted that and Gboard learning typed words after a device probe showed both the visible-password variation and the no-learning flag turn the mic off).
- **Milestone:** WP7: Keyboard & mouse — the plain text field (Gboard's mic)
- **Backlog resolved:** SURFACE-2026-12-17-QUALITY-ARCH-SAYS-GBOARD-NEVER-COMPOSES — arch's bridge bullet now says Gboard's voice typing composes under WP7's flags and only its finished words are sent.
- **Feature shipped:** M4 WP8 New workspace key: Companion mode's "+" tile in the agent grid's empty 10th slot sends ⌘⇧N, opening Claudesk's project picker for a new workspace (the project is still chosen on the Mac), and it is off while dictating and counted in the usage record.
- **Milestone:** WP8: Companion — a New workspace key (⌘⇧N)

## 2026-12-16

- **Feature shipped:** M4 WP1 Prompt-focus and long-text probe: a bare ⌘⇧O now puts the caret in Claudesk's Prompt editor from every state, local and remote (Claudesk v0.11.3 shipped the fix the companion asked for), Return there is a newline, and a 1,749-key burst arrives intact with no pace, all recorded in `probes.md` §M4 WP1 with a greenlight-gated driver that reads focus from Claudesk's accessibility tree.
- **Milestone:** WP1: Probe — Prompt focus and long HID text runs on the Mac
- **Task closed:** M4 WP1 review clean-up: the debug app's probe screens now refuse any caller without `android.permission.DUMP` (the adb shell has it, other apps can't), so no app on the phone can make the debug build type on the Mac; the probe driver re-checks the Prompt focus before every marker and brings its screen to the top before each intent.
- **Backlog resolved:** SURFACE-2026-12-16-QUALITY-EXPORTED-HID-PROBE-NO-PERMISSION — both debug probe activities require `android.permission.DUMP`, pinned in `scripts/test-verify-auto.sh`.
- **Backlog resolved:** SURFACE-2026-12-16-QUALITY-PROBE-CHORDSPEC-ONLY-RETURN-DOC-FALSE — `ProbeChordSpec`'s KDoc now says the allow-list covers chords only and names the activity's two Return paths and the driver guards that keep them out of Claudesk.
- **Backlog resolved:** SURFACE-2026-12-16-QUALITY-NEWLINE-SECOND-MARKER-NO-FOCUS-RECHECK — every marker and clear send now requires the Prompt editor focused at the guard (`NEED_FOCUS=prompt`), with a self-test.
- **Backlog resolved:** SURFACE-2026-12-16-QUALITY-SPEECH-PROBE-PIN-FILE-LIST — the speech-probe pin scans everything under `debugprobe/` except the HID probe's own files.
- **Backlog resolved:** SURFACE-2026-12-16-QUALITY-TEST-HELPER-SHADOWS-SEQ — the self-test's helper is renamed `ax_seq`.
- **Backlog resolved:** SURFACE-2026-12-16-QUALITY-DRIVER-START-RETRY-DUPLICATED — the two-attempt start lives in one `probe_start` helper.
- **Feature shipped:** M4 WP3 Companion mode: one-tap keys that drive Claudesk over the Bluetooth link (agent tiles ⌘⇧1–9, answer tokens 1–5/A–C, ⏎, arrows, Esc, six macOS shortcuts), swipe up on Dictate to send ⌘↵ then show Docs, and a per-key usage record with Copy; the scroll strip is built but off until M5.
- **Backlog resolved:** SURFACE-2026-12-16-ADB-GUARD-MISSES-HEADS-UP-NOTIFICATIONS — the adb guard now pauses heads-up pop-ups during a run (restored after) and refuses a tap point another app covers, pinned and self-tested.
- **Backlog resolved:** SURFACE-2026-12-15-COMMON-MACOS-SHORTCUTS — Companion mode's shortcut row ships ⌘Tab, ⌘Space, Mission Control, ⌘C, ⌘V and ⌘Z as one-tap keys.
- **Milestone:** WP3: Companion mode — keys and `HidClaudeskActions`
- **Backlog resolved:** SURFACE-2026-12-15-M4-DICTATION-STREAM-TO-PROMPT — M4 dictation is now near-streaming in arch, the WBS, the roadmap, the vision and CLAUDE.md (each finished segment typed into the Prompt panel as the operator speaks; no phone draft, Deliver or Stop button).
- **Feature shipped:** M4 WP4 `HidItem.TextRun`: a dictated segment types on the Mac as one stoppable queue item on a loop shared with the stored password, refusing other input while it types and naming a link drop on the strip, with no progress or Stop UI (near-streaming) and a dry run that never queues anything.
- **Milestone:** WP4: `HidItem.TextRun` — a run of text as one stoppable item
- **Feature shipped:** M4 WP5 near-streaming dictation: tapping Dictate on the Companion screen focuses Claudesk's Prompt panel once and types each recognized segment as you keep talking (on-device recognizer, product-term fixups, spacing that respects ⏎ and Send), with focus-moving keys and Send off while dictating, the untyped words shown after a link drop instead of retried, and the microphone only while Companion mode is in front.
- **Backlog resolved:** SURFACE-2026-12-08-M4-DICTATION-DESIGN-INPUTS — every input built or overridden by WP5 (continuous segmented capture, the fix-up map, near-streaming instead of an editable draft with Send kept separate, recognizer name and errors instead of an offline state, token keys from WP3, a bounded live partial on the Dictate key).
- **Milestone:** WP5: Dictation — near-streaming into the Prompt panel

## 2026-12-15

- **Backlog resolved:** SURFACE-2026-12-12-M2-DOGFOOD-FEEDBACK — the operator's dogfood feedback was good and the soak capture counted no failed wakes over 176 min, so Milestone 2 is go, final.
- **Backlog resolved:** SURFACE-2026-12-13-M3-RESTART-UNLOCK-VERDICT — the operator reported the cold-boot unlock good, so Milestone 3 is go, final.

## 2026-12-13

- **Task closed:** The password run's drop guard now matches what the device can do: `SecretRun` no longer checks the link before each key (a check that could never see a mid-run drop, since the Bluetooth callbacks wait behind the run on the HID thread), and its docs, arch.md and tests state that the first failed `sendReport` is what stops a dropped run, with nothing sent after it.
- **Backlog resolved:** SURFACE-2026-12-12-QUALITY-LINK-CHECK-CANT-SEE-MIDRUN-DROP — the per-key check was removed and the docs and test now rest the guarantee on a failed send, ahead of WP5's release build.
- **Feature shipped:** M3 WP5 acceptance: the release build on the phone holds the operator's real Mac password and types it on Unlock after a fresh fingerprint or face check (a real run typed it in full, never pressing Enter), the five stored-password conditions are recorded as go with their evidence, and debug builds now show as "Companion DEBUG" on the launcher. The FileVault cold boot wasn't observed: the operator accepted it on trust, so M3 is go, provisional.
- **Milestone:** WP1: Probe — our own app at the FileVault screen (closed provisional)
- **Milestone:** WP5: Acceptance — cold-boot unlock (release build)
- **Product cycle complete:** Milestone 3 (biometric login key): the phone stores the Mac password under five conditions (a StrongBox key, a fresh fingerprint or face on every use, invalidated by new enrollment, never backed up, typed only to the paired Mac with no automatic Enter) and types it from an Unlock key over Bluetooth HID; go, provisional until the operator reports a cold-boot unlock (accepted on trust).
- **Feature shipped:** M4 WP2 probe of the Pixel's speech recognizers: silent TTS recordings played through a debug-only probe showed the on-device recognizer is the most accurate and quickest to stream (1.8 % vs 6.4 % word error rate), that only a segmented session fed from the app's own audio pipe keeps one session across pauses, and that biasing strings don't help, so WP5's Dictate key builds on those choices.
- **Backlog resolved:** SURFACE-2026-12-13-M4-DICTATION-CAPTURE-VIA-AUDIO-SOURCE — arch.md's Dictation adapter now captures the mic with `AudioRecord` and pipes it in as `EXTRA_AUDIO_SOURCE` in an audio-ended segmented session, as the WP2 evidence showed.
- **Backlog resolved:** SURFACE-2026-12-08-M4-DICTATION-DESIGN-INPUTS (partial) — the Pixel re-measurement and the biasing question are settled by WP2 (on-device recognizer, no biasing, a fixups list); the build items stay open for WP5.
- **Milestone:** WP2: Probe — the Pixel's recognizer for long dictation

## 2026-12-12

- **Feature shipped:** M2 WP5 Trackpad: the phone's Keyboard & mouse mode gains a laptop-style trackpad, where one finger moves the pointer (1€-filtered, a mild speed gain) and two fingers scroll while a tap does nothing, with dedicated Left/Right click buttons, a 0.25–4× pointer-speed slider, gestures that stop safely when cancelled, and phone-side and greenlight-gated Mac checks. It replaces the planned trackpoint after the operator tried it.
- **Backlog resolved:** SURFACE-2026-12-12-QUALITY-TRACKPAD-DOCS-STALE (partial) — the roadmap/WBS exit criteria, wbs.md, CLAUDE.md and arch.md now describe the trackpad; only vision.md's wording, which needs the operator's OK, stays open.
- **Milestone:** WP5: Trackpad — pointing, clicks, scroll
- **Feature shipped:** M2 WP6 acceptance: the release-signed app is installed on the phone and holds the Bluetooth link, a Left/Right click hold now lasts until the finger lifts even when the thumb slides off the button, and `probes/m2wp6/soak.sh` counts link wakes and failures from the app's own log. M2 is recorded as go, provisional, because the operator deferred the hour-long soak and the full no-keyboard session to everyday dogfooding.
- **Backlog resolved:** SURFACE-2026-12-12-QUALITY-BUTTON-HOLD-ENDS-ON-SLIDE-OFF — the click button now waits for that finger to lift (`awaitLift`), checked on the phone by a slide-off drag that logs a 4.6 s hold.
- **Backlog resolved:** SURFACE-2026-12-12-QUALITY-TRACKPAD-DOCS-STALE — vision.md now describes the laptop-style trackpad with Left/Right buttons instead of the trackpoint (operator OK).
- **Backlog resolved:** SURFACE-2026-12-12-QUALITY-DRIVE-POINTER-USAGE-RANGE — `drive-pointer.sh` prints its whole header as usage, exit codes included.
- **Backlog resolved:** SURFACE-2026-12-11-M2-WP6-SOAK-LINK-DOESNT-IDLE — the soak was reshaped to count wakes after forced drops and its instrument was built; the measurement itself moved to SURFACE-2026-12-12-M2-DOGFOOD-FEEDBACK.
- **Backlog resolved:** SURFACE-2026-12-07-M2-HID-SOAK-AND-POINTER-BASELINE — the trackpad-feel baseline is recorded (operator: all good, 1.00× default) and the soak now has its own instrument, with the hour-long run carried by SURFACE-2026-12-12-M2-DOGFOOD-FEEDBACK.
- **Milestone:** WP6: Milestone 2 acceptance — soak, pointer feel, a full session
- **Backlog resolved:** SURFACE-2026-12-12-QUALITY-SOAK-DOWN-AT-END-UNRELIABLE — `soak.sh count` reports the link's final state with its cause (`final=stopped(<reason>)`, `registered`, …) and `connecting_at_end`, and passes on failed wakes, unresolved connects and send failures, so a service stop or a background drop no longer misreads.
- **Backlog resolved:** SURFACE-2026-12-12-QUALITY-HERESTRING-READ-GUARD-NEVER-FIRES — `drive-pointer.sh` captures each node's bounds before reading them, so a missing node fails the check instead of touching (0,0).
- **Backlog resolved:** SURFACE-2026-12-12-QUALITY-TEST-SOAK-PIN-MATCHES-HEADER — the soak self-test's pin greps only the `count()` program, and removing a matcher now fails it.
- **Backlog resolved:** SURFACE-2026-12-12-QUALITY-SOAK-COUNT-TAG-FILTER — `count` ignores every non-Companion line up front, with a fixture of failure-shaped lines on another tag.
- **Backlog resolved:** SURFACE-2026-12-12-QUALITY-SOAK-PIDFILE-TRUST — `soak.sh` kills only a pid that is still a `soak.sh start` stream, and the stream's waits are interruptible, so `stop` ends it at once.
- **Backlog resolved:** SURFACE-2026-12-12-QUALITY-CLAUDE-MD-M2WP6-STRUCTURE — CLAUDE.md's project structure lists `probes/m2wp6/`.
- **Product cycle complete:** Milestone 2 (keyboard & mouse mode): the phone now replaces the travel keyboard and mouse after login with its own signed app (Gboard typing with a real ⌘ and the Mac's whole Option layer, a laptop-style trackpad with Left/Right buttons, a Launch Claudesk key, and a link that blocks input until the Mac is ready), recorded as go, provisional until the operator's dogfood feedback confirms the full no-keyboard session and the soak.
- **Feature shipped:** M3 WP2 PasswordVault core: the phone can store one Mac password under a StrongBox AES-GCM key that needs a fresh strong biometric on every use, is wiped by a new fingerprint or face enrollment and is unusable while the phone is locked, with printable-ASCII-only passwords (so no Enter can come from the password), never-backed-up two-slot storage, and an on-phone key check (`scripts/check-vault-selftest.sh`); no UI yet.
- **Backlog resolved:** SURFACE-2026-12-12-QUALITY-VAULT-ARCH-API-DRIFT — arch.md now records the as-built vault API (`beginStore`/`store`, `beginUnlock`/`withPassword`, `VaultState`) and the two `vault-a/-b.bin` slots.
- **Milestone:** WP2: PasswordVault core (key, blob, rule, state)
- **Feature shipped:** M3 WP3 Biometric prompt and Mac password sheet: from the Mac panel's new **Mac password** sheet the operator sets, replaces or deletes the stored Mac password, each save behind a fresh strong fingerprint or face check (androidx.biometric 1.4.0's launcher API, no PIN fallback, a "Try face again" option), with `FLAG_SECURE` on every window, Delete behind a dialog, and a vault that now returns sealed results, has one process-wide owner and classifies every Keystore failure.
- **Backlog resolved:** SURFACE-2026-12-12-QUALITY-VAULT-KEYSTORE-FAILURES-ESCAPE — every Keystore failure, including a missing key and `ProviderException`, now leaves `VaultKey` as `KeyInvalidated` or a classified `VaultKeystoreError`, and no public vault method throws.
- **Backlog resolved:** SURFACE-2026-12-12-QUALITY-VAULT-SINGLE-OWNER — `VaultHub` holds the process's one `PasswordVault`; `refresh()` is internal and the public methods are synchronized.
- **Backlog resolved:** SURFACE-2026-12-12-QUALITY-VAULT-SELFTEST-SCRIPT-NO-SELFTEST — `scripts/test-check-vault-selftest.sh` pins the check's parser with 13 saved-log fixtures, run by `probes/test-check-probes.sh`.
- **Backlog resolved:** SURFACE-2026-12-12-QUALITY-VAULT-ERRORS-NOT-SEALED — `beginStore`/`store`/`beginUnlock`/`withPassword`/`clear` return sealed results instead of throwing or returning null.
- **Backlog resolved:** SURFACE-2026-12-12-QUALITY-VAULT-SELFTEST-REFUSAL-TOO-BROAD — `check-vault-selftest.sh` now requires `refusedBy=IllegalBlockSizeException|UserNotAuthenticatedException`.
- **Backlog resolved:** SURFACE-2026-12-12-QUALITY-VAULT-SELFTEST-MAIN-THREAD — WP3's vault work (the sheet's Set and Delete) runs on `Dispatchers.Default`, not the main thread.
- **Backlog resolved:** SURFACE-2026-12-08-M2-BIOMETRIC-INJECTS-USE-FINGERPRINT — the manifest removes the injected `USE_FINGERPRINT` with `tools:node="remove"`, and the merged-manifest guard passes with `USE_BIOMETRIC` only.
- **Backlog resolved:** SURFACE-2026-12-11-SAFE-AREA-GUARD-DIALOG-ROOT — `check-ui-safe-area.sh` takes the screen size from `dumpsys window`'s DisplayFrames, so a dialog- or sheet-rooted dump is checked against the display, with fixtures for both.
- **Backlog resolved:** SURFACE-2026-12-09-M3-FACE-PROMPT-TIMING (partial) — the Set prompt opens only on the operator's tap and offers "Try face again" (the system icon also retries face in one tap); the Unlock prompt's tap-only opening stays open for WP4.
- **Milestone:** WP3: Biometric prompt and the Mac password sheet
- **Feature shipped:** M3 WP4 Unlock key: in Keyboard & mouse mode a tap on Unlock plus a fresh fingerprint or face types the stored Mac password over the Bluetooth link as one paced, zeroed, count-only-logged item, never pressing Enter. For 60 s afterwards the key becomes "⏎ Log in" for a separate deliberate tap. It was checked live at the Mac's lock screen with a dummy password.
- **Backlog resolved:** SURFACE-2026-12-12-DRIVE-KEYBOARD-ROW-CHECK-BEFORE-GBOARD — `drive-keyboard.sh dry` now checks the modifier row after Gboard is up and passes.
- **Backlog resolved:** SURFACE-2026-12-09-M3-FACE-PROMPT-TIMING — the Unlock prompt, like the Set prompt in WP3, opens only on the operator's tap, which is checked on the phone with no self-opening prompt after link-ready.
- **Backlog resolved:** SURFACE-2026-12-12-QUALITY-SHEET-BEGIN-NOT-ZEROED-ON-CANCEL — `PromptFlow` runs on process-wide threads, so a sheet closed during `beginStore` still zeroes the Save copy and drops the new key (unit-tested).
- **Backlog resolved:** SURFACE-2026-12-12-QUALITY-SHEET-CONTROLLER-INLINE-UNTESTED — the Set flow moved out of the composable into the unit-tested `PromptFlow` + `SetSteps`, which Unlock reuses.
- **Backlog resolved:** SURFACE-2026-12-12-QUALITY-VAULT-STALE-REUSE-REPORTED-AS-KEYSTORE — reused or stale sessions now fail as `VaultFailure.STALE` with their own message.
- **Backlog resolved:** SURFACE-2026-12-12-QUALITY-VAULT-NO-PUBLIC-ABANDON — `PasswordVault.cancel(session)` drops a cancelled Set's key at once.
- **Backlog resolved:** SURFACE-2026-12-12-QUALITY-SHEET-COMPOSITION-SIDE-EFFECT — the sheet sets its gate in a `SideEffect` through `GatePort`, with no write during composition.
- **Milestone:** WP4: Unlock key and HidUnlocker

## 2026-12-11

- **Task closed:** Every script that injects input into the phone now uses one shared focus guard and a clear-task relaunch (`scripts/lib-adb-guard.sh`), and the verify gate pins that on all of them (`scripts/check-adb-input-safety.sh`), so `check-ime-bridge.sh` can no longer tap into whatever app has come to the front.
- **Backlog resolved:** SURFACE-2026-12-09-QUALITY-IME-CHECK-UNGUARDED-TAPS — `check-ime-bridge.sh` guards both taps and relaunches with clear-task instead of force-stop, verified on the Pixel.
- **Backlog resolved:** SURFACE-2026-12-09-QUALITY-GUARD-PIN-PREFIX — the guard pin now recognises a tap or touch-down after any prefix (`sh`, `adb shell`, `adb -s X shell`), with self-test fixtures.
- **Feature shipped:** M2 WP3 `HidService`: the phone registers as the Mac's Bluetooth keyboard + mouse, connects by itself while the app is open, keeps input blocked (never buffered) until the Mac can take keys 300 ms after connecting, adopts or pairs the Mac (Forget asks first), and shows its state, Disconnect/Connect, idle stop and Bluetooth/permission problems on a connection strip.
- **Backlog resolved:** SURFACE-2026-12-08-QUALITY-HID-PROBE-THREAD-CONFINEMENT — `HidService` confines the proxy, registerApp, connect, sendReport and the stack's callbacks to one dedicated HID thread instead of copying the probe's shared fields.
- **Backlog resolved:** SURFACE-2026-12-11-QUALITY-CLAUDE-MD-BUFFER-DESIGN — CLAUDE.md now describes block-not-buffer, the 5 s connect timeout and the real `hid/` and `settings/` packages.
- **Milestone:** WP3: HidService — registration, pairing, wake on demand
- **Feature shipped:** M2 WP4 Keyboard mode: Gboard on the phone types on the Mac through our own InputConnection; `KeyMapper` covers ASCII and the Mac's whole U.S. Option layer (128 characters, checked against the layout data); untypable characters are named on the phone; a sticky ⌘ ⌥ ⌃ ⇧ row with Esc, Tab, arrows (held to repeat), ⌫ and ⏎; a Launch Claudesk key; no typed text in logcat; and a banner-gated dry run for phone-side checks.
- **Backlog resolved:** SURFACE-2026-12-11-M2-WP4-TYPE-HERE-LABEL-MISLEADS — the type area now says "Typing goes to the Mac" only while the link is ready, and "Not connected — nothing is sent" otherwise.
- **Backlog resolved:** SURFACE-2026-12-09-M2-WP4-TYPED-TEXT-IN-LOGCAT — IME log lines and toString show kinds and lengths only, in every build, and check-ime-bridge.sh fails on any quoted text.
- **Backlog resolved:** SURFACE-2026-12-09-QUALITY-PROBE-FLAGS-IN-KEPT-BRIDGE — the sentinel and visible-password probe paths are gone from the bridge, its log line and check-ime-bridge.sh.
- **Backlog resolved:** SURFACE-2026-12-09-QUALITY-EDITS-SECTION-HEADER — HidInputConnection separates the edits that are typed from the ones consumed and logged; commitCorrection is informational.
- **Backlog resolved:** SURFACE-2026-12-11-QUALITY-HIDSERVICE-SETTINGS-MIRROR-WRITERS — the link settings are read once at start and written only by the HID thread; no runBlocking.
- **Backlog resolved:** SURFACE-2026-12-11-QUALITY-HIDHUB-STATE-OWNER-CHECK — only the attached service writes HidHub's state (setState(owner, …), setStateIfNoService), pinned by HidHubTest through a HidLink seam.
- **Backlog resolved:** SURFACE-2026-12-11-QUALITY-HID-THREAD-BATCH-SLEEP — each HidItem is its own HID-thread message, so callbacks and teardown run between items.
- **Backlog resolved:** SURFACE-2026-12-11-QUALITY-HIDSERVICE-DROPLINK-HELPER — one dropLink() does every "link gone" reset, teardown included.
- **Backlog resolved:** SURFACE-2026-12-11-QUALITY-WAKE-ERA-WORDING — the leftover wake/buffer wording in HidItem and LinkControllerTest is gone.
- **Backlog resolved:** SURFACE-2026-12-11-QUALITY-SEND-AFTER-QUIT-SILENT — HidHub.send shows the NOT_RUNNING notice when the service's thread has quit.
- **Backlog resolved:** SURFACE-2026-12-11-QUALITY-REBIND-NOT-DEDUPED — the rebind and pairing-timeout callbacks are removed before they're re-posted.
- **Milestone:** WP4: Keyboard mode — typing, modifiers, non-ASCII, Launch Claudesk

## 2026-12-09

- **Feature shipped:** WP4b: the Pixel 8a probes WP4 deferred were caught up on the dev phone (Android 17). It holds a StrongBox unlock key that both fingerprint and face unlock, every use, and new enrollment invalidates; en-US speech is installed on the device; our own code gets the Bluetooth HID role; and a release-signed adb install shows no developer-verification prompt.
- **Backlog resolved:** SURFACE-2026-12-08-WP4-PIXEL-ADB-SETUP — the Pixel 8a is on adb (USB debugging), and WP4b ran the deferred `hid-register`, `speech-caps` and release-install checks on it.
- **Milestone:** WP4b: Catch-up — Pixel 8a capability probes
- **Feature shipped:** WP5: every Milestone 1 premise has a recorded verdict (overall go), the operator chose Bluetooth HID as the FileVault unlock path (D1) and kept product minSdk 31, the roadmap's M2 and M3 now carry those decisions, and the probe harness is archived at tag `m1-probe-harness` with its guards moved to `scripts/`.
- **Backlog resolved:** SURFACE-2026-12-08-ARCH-MINSDK-VS-ONEPLUS-TEST-DEVICE — the operator kept product minSdk 31 at WP5; the OnePlus is out of product testing.
- **Backlog resolved:** SURFACE-2026-12-08-QUALITY-EMPTY-PIN-PASSES — the release-cert pin check now fails on a missing or short pin, with a self-test (WP5 Phase 3).
- **Backlog resolved:** SURFACE-2026-12-09-QUALITY-CLAUDEMD-REMAINING-WP54-STALE — CLAUDE.md's Current Milestone no longer lists WP5.4 as remaining.
- **Milestone:** WP5: Milestone-1 verdict and the unlock decision (D1)
- **Backlog resolved:** SURFACE-2026-12-09-QUALITY-WP5P2-PINS-LIVING-DOCS — `wp5-p2` left `probes/completed-phases` (it now runs only with `--complete wp5-p2`), and check-probes.sh's header says what it reads.
- **Backlog resolved:** SURFACE-2026-12-09-QUALITY-ARCH-GUARD-DESCRIPTION-DRIFT — arch.md now says the permission guard reads the built APK via `aapt2`, and both layouts list the release-signing guard and its pin.
- **Product cycle complete:** Milestone 1 (feasibility probes): the Pixel 8a works as this Mac's Bluetooth keyboard and mouse, including at the FileVault screen; it meets the stored-password conditions; dictation is good enough; D1 is Bluetooth HID and minSdk stays 31, so Milestone 2 (keyboard & mouse mode) can start on proven ground.
- **Backlog resolved:** SURFACE-2026-12-08-M2-HID-CODE-REUSE-LICENSE — at M2 arch the operator chose our own HID code plus Apache-2.0 WearMouse, with GPL-3.0 Bluetooth Remote read for reference only, so the repo's licence stays open.
- **Feature shipped:** M2 WP1: the product app builds on AGP 9.5 / Compose with one verify gate (ktlint, lint as errors, JUnit 5, the merged-manifest permission guard), release-signs with the pinned key, and shows a dark, edge-to-edge shell with the mode switcher on the Pixel 8a, checked by a new on-device safe-area guard.
- **Backlog resolved:** SURFACE-2026-12-09-QUALITY-WP5-OPEN-DECISIONS-FIXTURE-ORDER — fixture 4i now inserts its line right under `## Open decisions`, so it no longer depends on section order (it had already broken on this cycle's arch revision).
- **Backlog resolved:** SURFACE-2026-12-09-QUALITY-PERM-GUARD-DEAD-MAXSDK-PARSE — the permission guard now parses one field per permission, with no dead `maxSdkVersion` capture.
- **Backlog resolved:** SURFACE-2026-12-08-QUALITY-GITIGNORE-P12 — `*.p12` and `*.pfx` are gitignored with the other signing keys, pinned by `scripts/test-verify-auto.sh`.
- **Backlog resolved:** SURFACE-2026-12-09-M2-EDGE-TO-EDGE-INSETS — the product shell applies `safeDrawing` insets, and `scripts/check-ui-safe-area.sh` verifies on the Pixel that nothing sits under a system bar.
- **Backlog resolved:** SURFACE-2026-12-09-QUALITY-DOCS-DEBUG-ID-AND-SAFE-AREA-GUARD — CLAUDE.md and arch now document the `.debug` package id, the safe-area guard and the secure-keyguard gotcha.
- **Milestone:** WP1: App scaffold, verify gate and UI shell (Milestone 2)
- **Feature shipped:** WP2: the soft-keyboard bridge probe found that Gboard drives our own `InputConnection` key by key under the arch flags (design A): each keystroke is an immediate `commitText` or a Backspace/Enter key event, with no composing, no auto-correct and no sentinel needed. The operator kept the visible-password variation over glide typing.
- **Milestone:** WP2: Probe — the soft-keyboard bridge with Gboard on the Pixel

## 2026-12-08

- **Feature shipped:** WP3: the Mac now builds, signs and installs Android apps, proven by a throwaway Kotlin/Compose probe harness running on the OnePlus test phone and signed with the operator's newly created, backed-up and pinned release key.
- **Milestone:** WP3: Environment — Android toolchain and probe harness
- **Feature shipped:** WP4: phone capability probes ran on the OnePlus test phone. It can't be a Bluetooth keyboard or hold the unlock key; Google's online dictation scored 12–14 % WER on the operator's long-prompt style, with streaming working and no offline mode; the Pixel 8a becomes the development phone and the biometric login key (M3) moves to the end of the roadmap.
- **Backlog resolved:** SURFACE-2026-12-08-QUALITY-PERM-GUARD-SDK23 — the harness permission guard now checks `uses-permission-sdk-23` lines, with a 9-case self-test (WP4 Phase 1).
- **Backlog resolved:** SURFACE-2026-12-08-ARCH-DEV-PHONE-HAS-NO-HID-DEVICE — the operator made the Pixel 8a the development phone; its adb setup is tracked by SURFACE-2026-12-08-WP4-PIXEL-ADB-SETUP.
- **Milestone:** WP4: Probe — Phone platform capabilities

## 2026-12-07

- **Feature shipped:** WP1 probe: the Pixel 8a works as a Bluetooth HID keyboard + mouse for the Mac, including at the FileVault screen after a cold boot, so the pre-boot SSH probe is skipped and Remote Login stays off.
- **Milestone:** WP1: Probe — The Pixel as a Bluetooth keyboard and mouse (off-the-shelf app), FileVault screen first
