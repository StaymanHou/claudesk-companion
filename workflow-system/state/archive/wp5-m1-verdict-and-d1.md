---
drive_mode: autopilot
---

# Feature: WP5: Milestone-1 verdict and the unlock decision (D1)

**Workflow:** feature
**State:** Completed 2026-12-09 (ship b81dd78; finalize archived)
**Created:** 2026-12-09
**WBS:** Milestone 1 → WP5 (`workflow-system/product/wbs.md`)

## Problem Statement
Milestone 1's probes are done (WP1, WP3, WP4, WP4b; WP2 skipped), but their results are spread across per-WP sections of `probes.md`, and M1's exit criterion isn't met yet: every roadmap-M1 premise needs **one go / no-go / workaround verdict** linked to its evidence, and the **operator** must pick **D1** (the FileVault unlock path for M3) and the **product minSdk** (backlog SURFACE-2026-12-08-ARCH-MINSDK-VS-ONEPLUS-TEST-DEVICE) from that evidence. Then roadmap M2/M3 are updated just in time, and the throwaway harness is archived (and uninstalled from the Pixel). The output is docs and decisions, plus moving the two guard scripts M2 will reuse. No 3rd-party dependency: the subjects were platform APIs, all probed.

**Plan-level decisions** (each can be overridden at verify-human):
- **Verdicts live in one table** at the top of `probes.md` ("## Milestone 1 verdicts"): one row per premise in roadmap M1's deliverables list, in that order, with verdict, one-line why and a link to its evidence section. Premises the evidence made moot (SSH pre-boot, the ESP32 dongle) get **not run (conditional, not triggered)**, not a fabricated verdict. The "ordinary login window" premise: on this Mac FileVault is on, so the pre-boot FileVault screen *is* the login window after a cold boot; the row says so rather than inventing a separate test. Extra measured results that weren't roadmap premises (dictation, the `<oneplus>` limits) go under the table as "also measured".
- **The decisions are the operator's** (CLAUDE.md, `never-trade-mac-security-for-convenience`). P2.1 asks them with `AskUserQuestion`, evidence in each option, the agent's recommendation first. The agent records exactly what was chosen and the operator's why.
- **Archive = git, not a copy.** `probes/harness/` source is deleted from the tree after a local tag `m1-probe-harness` marks the last commit that has it (recover with `git checkout m1-probe-harness -- probes/harness`). The **release-signing guard + its cert pin** and the **merged-manifest permission guard + its self-test** move to `scripts/`, because M2's `verify-auto.sh` reuses them (CLAUDE.md: `scripts/check-manifest-permissions.sh`). Probe notes, raw logs and `probes/check-probes.sh` stay.
- **Uninstall is the last step**, the only one that needs the Pixel (plugged in again at P3.4); `adb uninstall com.claudesk.companion.probe.debug`. This also deletes the harness's test StrongBox key (it held only `wp4-dummy-secret`).
- **M1 close itself isn't here:** marking M1 done in roadmap/CLAUDE.md "Current Milestone" and archiving cycle docs is `/feature-finalize` + `/product-finalize`.

## Work Tree

- [x] Phase 1: Milestone-1 verdict table (WBS 5.1)  <!-- done 2026-12-09: 11-row verdict table in probes.md; Milestone 1 verdict go; operator "good" -->
  **Observable outcomes:**
  - CLI: `grep -n '^## Milestone 1 verdicts' workflow-system/product/probes.md` finds the section above `## WP1`; it holds a table with one row per roadmap-M1 premise (pairing; FileVault screen; login window; lock screen after sleep; reconnect after reboot; SSH pre-boot; ESP32 dongle; Claudesk hotkeys; text fidelity; Pixel biometric + StrongBox; developer verification), each row's verdict one of `go` / `no-go` / `workaround` / `not run (conditional, not triggered)`, and each row an anchor link to a `probes.md` heading that exists.
  - CLI: every verdict in the table agrees with the per-WP verdict line it links to (e.g. WP1.4 "workaround" ↔ text-fidelity row "workaround"), checked by reading each linked section's `**… verdict:**` line or capability-table cell.
  - CLI: `probes.md` frontmatter `state:` is `complete` and `updated: 2026-12-09`; `probes/check-probes.sh` exits 0.
  **Alignment questions:**
  - Read the verdict table: is any verdict softer or harder than you'd call it from what you saw on the Mac (e.g. hotkeys "go by equivalence", text fidelity "workaround")?
  - [x] P1.1 Write `## Milestone 1 verdicts` in `probes.md` (table + "also measured" + one-line overall M1 verdict), set frontmatter `state: complete`, `updated: 2026-12-09`.  <!-- done 2026-12-09: section placed under the intro (above §Environment and §WP1); 11 rows (8 go incl. 1 by inference + 1 by equivalence, 1 workaround, 2 not run conditional); overall M1 verdict go; check-probes.sh exit 0 -->
  - [x] P1.2 Cross-check each row against its linked section; fix any drift in the table, never in the evidence.  <!-- done 2026-12-09: 19 anchor links all resolve to probes.md headings (GitHub slug rule); one wrong speech anchor fixed; rows match WP1 verdicts (1.1 go, 1.2 go, 1.3 go by equivalence, 1.4 workaround, 1.5 go), lock-screen pass, capability-table Pixel column. Row 8 states that WP4.4's phone-side chord re-test never ran (OnePlus has no HID role; WP4b registered only) -->
  - [x] verify-auto  <!-- done 2026-12-09 -->
    — evidence: `probes/check-probes.sh` → exit 0, "OK" (hygiene: 7 runtime names checked against probes.md + probes/; completed-phase structure checks unaffected)
    — evidence: `probes/test-check-probes.sh` → exit 0, "37 passed, 0 failed"
    — evidence: verdict-table rows (awk over the section) → 11 rows; verdicts: 6 go, 1 go (by inference), 1 go (by equivalence), 1 workaround, 2 not run (conditional, not triggered), all in the allowed vocabulary
    — evidence: anchor-resolution script (GitHub slug rule over every probes.md heading) → 19 links, 0 missing; section at line 11, above `## WP1` (line 49)
    — evidence: `git diff --stat` → only probes.md changed (+27/−2)
  - [x] verify-self  <!-- done 2026-12-09 (runner subagent): 3/3 PASS, 1 alignment CAPTURED. No integration boundary (docs-only phase). Two cosmetic notes fixed in place by dated annotations (evidence text not rewritten), re-checked: check-probes.sh exit 0, test-check-probes.sh 37 passed -->
    - [x] O1 section + 11 rows + verdict vocabulary + anchors  — evidence: grep → `11:## Milestone 1 verdicts` above `49:## WP1`; 11 rows in roadmap order (the FileVault bullet split into FileVault / login window / lock screen); all 12 distinct anchors resolve, 0 duplicate slugs; qualified "go (by inference/equivalence)" judged honest refinements of go; row 7 (ESP32) has no evidence link, honestly (trigger never fired)
    - [x] O2 verdicts agree with their sources  — evidence: each row checked against its `**… verdict:**` line or capability-table cell, all agree. Out-of-table drift: §Hotkeys + WP1.3 still said the phone chord re-test "moved to WP4.4", which never ran → annotated `[2026-12-09, WP5: never ran … M2]` (FAILED-cosmetic, fixed)
    - [x] O3 frontmatter + check-probes  — evidence: `state: complete`, `updated: 2026-12-09`; `probes/check-probes.sh` → exit 0, OK. Intro vocabulary lacked "not run" → added (FAILED-cosmetic, fixed)
    - [x] align: verdicts softer/harder than you'd call them? — evidence: rows 3 (login window, go by inference), 8 (hotkeys, go by equivalence; no ⌘ chord ever sent from the phone), 9 (text fidelity, workaround) and the overall "Milestone 1 verdict: go" line, verbatim in probes.md lines 19, 24, 25, 34
  - [x] verify-human  <!-- done 2026-12-09: operator "good" (F13). Assumed: the two cosmetic wording fixes made in place at verify-self -->
    - [x] P1.verify-human.1: verdict table — any verdict softer or harder than you'd call it?  <!-- operator 2026-12-09: good (rows 3, 8, 9 and overall go accepted as written) -->
  - [x] verify-codify  <!-- done 2026-12-09: new `wp5-p1` structure check in probes/check-probes.sh: the `## Milestone 1 verdicts` heading above `## WP1`; exactly 11 premise rows; every verdict in the vocabulary (go, go (by inference|equivalence), no-go, workaround, not run (conditional, not triggered)); every #anchor resolves to a probes.md heading (GitHub slug rule); the overall "Milestone 1 verdict:" line; frontmatter `state: complete`. Self-test 4h: real notes → 0; dropped row → 1; off-vocabulary verdict → 1; broken link → 1; dropped overall line → 1. `wp5-p1` appended to probes/completed-phases. No integration boundary (docs-only phase) -->
    Test scope: full — suite not long (no runtime data; the probe suites run in seconds)
    — evidence: `shellcheck probes/check-probes.sh probes/test-check-probes.sh` → exit 0
    — evidence: `probes/check-probes.sh` (now enforces wp5-p1) → exit 0, OK
    — evidence: `probes/test-check-probes.sh` → 42 passed, 0 failed

- [x] Phase 2: D1 + product minSdk decisions, roadmap M2/M3 (WBS 5.2, 5.3)  <!-- done 2026-12-09: D1 = Bluetooth HID; minSdk 31 kept; arch/roadmap/CLAUDE.md recorded; operator "all good" -->
  **Relevance check (before Phase 2):**
  - Requester still needs this: yes — M1's exit criterion is the operator's D1 pick (roadmap M1)
  - Requirements unchanged: yes
  - Solution still feasible: yes — Phase 1's verdict table gives the evidence (FileVault go, Pixel conditions 1–3 met)
  - No superior alternative discovered: yes
  **Verdict:** proceed
  **Observable outcomes:**
  - CLI: `arch.md` → `## Open decisions` no longer lists D1; `## Key Decisions` has a **D1** bullet naming the chosen path, the operator's why, and the date 2026-12-09; the Tech Stack `minSdk` line states the decided value and its why (the `<oneplus>`'s role is stated).
  - CLI: if D1 ≠ SSH: `arch.md`'s and `CLAUDE.md`'s "`INTERNET` forbidden unless D1 = SSH" wording becomes an unconditional "`INTERNET` forbidden through M4"; the permission allowlist is unchanged. If D1 = SSH: the arch states the Remote Login exposure and mitigations and the allowlist gains `INTERNET` for M3 only (operator-approved text).
  - CLI: `roadmap.md` M3 names the chosen path in Goal/Deliverables/Exit Criteria (SSH/dongle alternatives removed or marked rejected), and carries the WP4b design inputs (prompt opens on an explicit tap; face + fingerprint; retry-face path; no auto Enter). M2 gains WP1's carry-overs (real ⌘ modifier; non-ASCII via `KeyMapper`/`TypeResult`; on-demand link wake and the first-connect gotcha checked; window insets). A dated `## Revision 2026-12-09 (WP5)` note says what changed.
  - CLI: `CLAUDE.md` Key Decisions records D1 + minSdk in one line each; `grep -n 'D1' CLAUDE.md` shows no "decided by the operator at WP5"-style open wording left.
  **Alignment questions:**
  - (decision) D1: Bluetooth HID / SSH pre-boot / USB dongle / by hand at boot only — asked at P2.1 with the evidence.
  - (decision) Product minSdk: keep 31 (the `<oneplus>` is retired from product testing) / lower to 28 with feature gating / raise (e.g. 33) — asked at P2.1.
  - The recorded D1 and minSdk text in `arch.md` and roadmap M3: does it say what you decided, and why?
  - [x] P2.1 Ask the operator D1 + minSdk (`AskUserQuestion`, one question each, evidence in the options, recommendation first).  <!-- done 2026-12-09: operator picked **D1 = Bluetooth HID (Recommended)** and **minSdk: Keep 31 (Recommended)**. No separate why given; the recorded why is the recommended option's stated reasons (WP1 FileVault go; WP4b conditions 1–3 met; Remote Login stays off; no INTERNET; no hardware / Pixel installs 31, OnePlus layout-only) -->
  - [x] P2.2 Record in `arch.md` (D1 → Key Decisions; minSdk line; INTERNET wording; Security model delivery wording for the chosen path).  <!-- done 2026-12-09: D1 removed from Open decisions; Key Decisions gains D1 (path, why, rejected options) + minSdk 31 bullets; INTERNET unconditional through M4; SSH library line → none; Unlocker → HidUnlocker only (diagram, components, package layout, data flow); condition 5 SSH clause removed; frontmatter updated 2026-12-09 -->
  - [x] P2.3 Update `roadmap.md` M3 (and M2) + revision note; `CLAUDE.md` Key Decisions; `wbs.md` 5.2/5.3 notes.  <!-- done 2026-12-09: roadmap M1 exit note; M2 + real ⌘, non-ASCII, on-demand wake / first-connect, insets, soak + pointer feel in exit; M3 path = Bluetooth HID, fingerprint or face, prompt on tap + retry face, exit wording; `## Revision 2026-12-09 (WP5)`. CLAUDE.md: INTERNET line, unlock/ layout, minSdk gotcha resolved, Key Decisions D1 + minSdk. wbs.md 5.1 [x] + 5.2/5.3 dated notes -->
  - [x] verify-auto  <!-- done 2026-12-09 -->
    — evidence: `sed -n '/^## Open decisions/,$p' arch.md | grep -c D1` → 0 (D1 left Open decisions; D2, D3 remain)
    — evidence: `grep -n "unless D1|unless arch D1|SshUnlocker|DongleUnlocker|pinned SSH host"` over arch.md, roadmap.md, CLAUDE.md → no matches
    — evidence: arch.md code fences → 4 (balanced; the mermaid block still closes after the SSH edge was removed)
    — evidence: real-name scan of the changed docs (ComputerName, LocalHostName, account, full name; counts only) → 0 names added by this diff; the pre-existing hits are the allow-listed stock model name and the `<mac-mini>` placeholder itself
    — evidence: `probes/check-probes.sh` → exit 0, OK
  - [x] verify-self  <!-- done 2026-12-09 (runner subagent): 3 PASS, 1 FAILED-cosmetic (fixed), 1 alignment CAPTURED. No integration boundary (docs-only) -->
    - [x] O1 arch Open decisions / Key Decisions D1 / minSdk line  — evidence: Open decisions lists only D2, D3; arch.md:161 "**D1 — FileVault unlock path: Bluetooth HID** (operator, 2026-12-09, WP5; chose the recommended option)…", why = the recommended option's stated reasons only (no invented operator reasons); :162 minSdk 31 kept; :19 Tech Stack minSdk note (Pixel 8a API 37 installs; `<oneplus>` out of product testing). Leftover "(HID path)" qualifiers at :128/:159 redundant, not contradictory
    - [x] O2 INTERNET unconditional, allowlist unchanged  — evidence: `git diff arch.md CLAUDE.md` → arch:130 "**`INTERNET` is forbidden through M4**", arch:160, CLAUDE:93 "**`INTERNET` is forbidden** (D1 = Bluetooth HID…)"; the 7-permission list byte-identical; no "unless D1" anywhere in the 4 docs; SshUnlocker/DongleUnlocker/SSH diagram edge gone
    - [x] O3 roadmap M3 path + WP4b inputs; M2 carry-overs; revision note  — evidence: roadmap M3 "**Path (D1): Bluetooth HID.**", "prompt opens only on an explicit tap… 'try face again'", "never followed by an automatic Enter", exit "over Bluetooth HID (Enter stays a separate press)"; M2 real ⌘, non-ASCII Option/`TypeResult`, on-demand wake + first-connect, insets, soak + pointer feel; `## Revision 2026-12-09 (WP5: Milestone 1 closed out)`
    - [x] O4 CLAUDE.md Key Decisions  — evidence: :147 D1 line, :148 minSdk line. FAILED-cosmetic (fixed): "Current Milestone" :137/:139 still listed D1 + minSdk as remaining → rewritten to "WP5 (in progress): verdicts done… D1 = Bluetooth HID… minSdk 31" and "Remaining: WP5.4"; `grep -n D1 CLAUDE.md` → 45, 93, 137 (done), 147 — no open wording left
    - [x] align: recorded D1 + minSdk text says what you decided, and why? — evidence: arch.md:161 D1 bullet, :162 minSdk bullet, roadmap M3 Goal line (verbatim in the runner's capture)
  - [x] verify-human  <!-- done 2026-12-09: operator "all good" (F13). Assumed: CLAUDE.md Current Milestone cosmetic fix at verify-self -->
    - [x] P2.verify-human.1: recorded D1 + minSdk text (arch.md Key Decisions, roadmap M3) says what you decided, and why?  <!-- operator 2026-12-09: asked for the agent's inferred why; confirmed it ("all good"). Added to arch.md's D1 + minSdk bullets as "Operator's reasons (inferred by the agent, confirmed…)". No new design prior: the D1 why is the existing never-trade-mac-security-for-convenience prior's own condition-based acceptance -->
  - [x] verify-codify  <!-- done 2026-12-09: new `wp5-p2` decision-consistency check in probes/check-probes.sh: D1 absent from arch Open decisions; dated "D1 — FileVault unlock path: Bluetooth HID" + "Product minSdk 31, kept" in arch Key Decisions; minSdk 31 in arch and CLAUDE.md Tech Stack; roadmap M3 "Path (D1): Bluetooth HID."; CLAUDE.md "D1 = Bluetooth HID" line; no "unless/only if D1", SshUnlocker or DongleUnlocker left in arch/roadmap/CLAUDE.md. The self-test scratch copy now includes arch.md, roadmap.md and CLAUDE.md. Self-test 4i: real docs → 0; D1 back in Open decisions → 1; arch minSdk 28 → 1; INTERNET conditional on D1 again → 1; roadmap M3 path dropped → 1. `wp5-p2` appended to probes/completed-phases. No integration boundary (docs-only) -->
    Test scope: full — suite not long (no runtime data; the probe suites run in seconds)
    — evidence: `shellcheck probes/check-probes.sh probes/test-check-probes.sh` → exit 0 (one intended SC2016 disabled with a reason: literal markdown backticks)
    — evidence: `probes/check-probes.sh` (now enforces wp5-p2) → exit 0, OK
    — evidence: `probes/test-check-probes.sh` → 47 passed, 0 failed

- [x] Phase 3: Archive the probe harness (WBS 5.4)  <!-- done 2026-12-09: tag m1-probe-harness; guards in scripts/; harness uninstalled from the Pixel; operator chose A (archive behind the tag) -->
  **Relevance check (before Phase 3):**
  - Requester still needs this: yes — WBS 5.4; the operator OK'd keeping the installed harness only "for now" (until 5.4)
  - Requirements unchanged: yes — minSdk 31 (Phase 2) means the moved permission guard drops the harness-only legacy-Bluetooth allowance
  - Solution still feasible: yes — `git status probes/harness` clean, so HEAD (cdab3b9) holds the full harness for the tag
  - No superior alternative discovered: yes
  **Verdict:** proceed
  **Observable outcomes:**
  - CLI: `git tag -l m1-probe-harness` prints the tag; `git ls-tree -r --name-only m1-probe-harness -- probes/harness | wc -l` > 0; `git ls-files probes/harness` prints nothing.
  - CLI: `scripts/check-release-signing.sh --from-output <good sample>` exits 0 and with a wrong-cert sample exits 1; `scripts/release-cert.sha256` holds the same 64-hex value the tag's `probes/harness/release-cert.sha256` held (`git show m1-probe-harness:probes/harness/release-cert.sha256`).
  - CLI: `scripts/check-manifest-permissions.sh --from-dump` self-test (`scripts/test-check-manifest-permissions.sh`) passes: INTERNET → exit 1, the 7 allowed → exit 0; the harness-only legacy-Bluetooth allowance is gone if minSdk ≥ 31.
  - CLI: `probes/check-probes.sh` and `probes/test-check-probes.sh` exit 0 (the `wp3-p3` pin check now reads `scripts/release-cert.sha256`); `git grep -n 'probes/harness/' -- CLAUDE.md runtimes.md probes/*.sh` shows only past-tense/tag references.
  - CLI (state-changing, Pixel: uninstalls the debug harness and with it the test StrongBox key): `adb uninstall com.claudesk.companion.probe.debug` → `Success`; `adb shell pm list packages com.claudesk` prints nothing.
  **Alignment questions:**
  - (decision) Archive by deleting the harness from the tree behind a local `m1-probe-harness` tag (its `HidProbe.kt`/keystore code stays one `git checkout` away for M2 reference), rather than keeping it on disk: OK?
  - [x] P3.1 Tag `m1-probe-harness` at HEAD (last commit with the harness).  <!-- done 2026-12-09: annotated local tag `m1-probe-harness` → cdab3b9 (harness clean in the tree, so HEAD had it all); `git ls-tree` on the tag → 19 files under probes/harness -->
  - [x] P3.2 `git mv` the two guards + cert pin + permission self-test to `scripts/` (renamed `check-manifest-permissions.sh`); default APK paths → the product's future `app/build/outputs/…`; allowlist per the Phase 2 minSdk; repoint `check-probes.sh`, `test-check-probes.sh`, `runtimes.md`, `CLAUDE.md`.  <!-- done 2026-12-09: 4 `git mv`s into scripts/ (renames staged); check-manifest-permissions.sh: product default APK path, legacy BLUETOOTH/BLUETOOTH_ADMIN allowance removed (minSdk 31), INTERNET message now cites D1 = Bluetooth HID; self-test: product package, + all-7 case, (d) legacy capped at 30 now expects FAIL → 10 passed; check-release-signing.sh: header + default path; check-probes.sh wp3-p3 reads scripts/release-cert.sha256 and now fails on a missing/short pin (resolves backlog SURFACE-2026-12-08-QUALITY-EMPTY-PIN-PASSES; self-test 4g2); test-check-probes.sh repointed + scratch copies the pin; CLAUDE.md (layout note, signing key, Gradle note, WP3 lines) and runtimes.md (archived note) updated; shellcheck clean -->
  - [x] P3.3 `git rm -r probes/harness`; add a "Harness archived" note to `probes.md` §WP3 (tag name, recover command, what moved where); update `backlog.md` / `backlog-quality-findings.md` harness paths to `m1-probe-harness:` form.  <!-- done 2026-12-09: `git rm -r` of the 15 remaining tracked files + the untracked `.gradle/`/`.kotlin/` caches; probes.md §WP3 "Harness archived (WP5.4, 2026-12-09)" (tag, recover command, what moved where); backlog.md HidProbe pointer and 3 backlog-quality-findings Locations now name the tag; check-probes OK, test-check-probes 48 passed -->
  - [x] P3.4 Operator plugs the Pixel in; `adb uninstall com.claudesk.companion.probe.debug`; confirm no `com.claudesk` package remains.  <!-- done 2026-12-09: operator plugged in; `adb devices` → `device model:Pixel_8a`; `adb uninstall com.claudesk.companion.probe.debug` → Success; `pm list packages com.claudesk` → empty -->
  - [x] verify-auto  <!-- done 2026-12-09 -->
    — evidence: `shellcheck scripts/*.sh probes/*.sh` → exit 0; `bash -n` on both moved guards → exit 0
    — evidence: `scripts/test-check-manifest-permissions.sh` → exit 0, "10 passed, 0 failed" (legacy Bluetooth capped at 30 now FAILs; all 7 allowed pass)
    — evidence: `probes/check-probes.sh` → exit 0, OK (wp3-p3 reads scripts/release-cert.sha256); `probes/test-check-probes.sh` → "48 passed, 0 failed"
    — evidence: `scripts/release-cert.sha256` == `git show m1-probe-harness:probes/harness/release-cert.sha256` (whitespace-stripped) → same
    — evidence: scripts/ guards executable (`-rwxr-xr-x`); `git ls-files probes/harness | wc -l` → 0; `ls probes/harness` → No such file or directory
  - [x] verify-self  <!-- done 2026-12-09 (runner subagent): 5/5 PASS, 1 decision CAPTURED. Integration boundary: probes/check-probes.sh (wp3-p3 now reads scripts/release-cert.sha256, rejects an empty/short pin) + probes/test-check-probes.sh, both driven. Live-reference review: nothing breaks; 3 stale present-tense lines fixed in place (CLAUDE.md tree comment, wbs.md WP3 pin path, a quality-finding "reuse this harness"); 3 more are close-time bookkeeping (wbs 5.4 tick at codify; backlog SURFACE-…-QUALITY-EMPTY-PIN-PASSES and SURFACE-…-ARCH-MINSDK-VS-ONEPLUS-TEST-DEVICE resolve at finalize, delete-on-resolve) -->
    - [x] O1 tag + tree  — evidence: `git tag -l` → m1-probe-harness (annotated, `git cat-file -t` → tag) → cdab3b9; tag holds 19 harness files; `git ls-files probes/harness` → 0; dir gone
    - [x] O2 release-signing guard + pin  — evidence: good sample → rc=0 "signed by the pinned release key (63b6f0104e02…)"; wrong digest → rc=1 "signed by a different key"; no Verifies → rc=1; scripts pin == tag pin (byte-identical, 64 hex)
    - [x] O3 permission guard self-test  — evidence: `scripts/test-check-manifest-permissions.sh` → rc=0 "10 passed, 0 failed" incl. all-7 pass, INTERNET fails, legacy capped at 30 now fails
    - [x] O4 consuming surfaces + references  — evidence: `probes/check-probes.sh` → rc=0 OK; `probes/test-check-probes.sh` → rc=0 "48 passed" incl. "wp3-p3 empty release-cert pin caught"; `git grep probes/harness/` → CLAUDE.md:125 (past tense, tag) + the synthetic scratch fixture in test 2b only
    - [x] O5 Pixel uninstalled (re-observed, not re-run)  — evidence: `adb devices -l` → device model:Pixel_8a; `pm list packages com.claudesk` and `pm list packages -u com.claudesk` → empty
    - [x] align: (decision) archive behind the local tag rather than keep on disk? — evidence: `git tag -n1` → "Milestone 1 probe harness (probes/harness/), archived at WBS WP5.4 on 2026-12-09. Recover: git checkout m1-probe-harness -- probes/harness"; `git show m1-probe-harness:…/HidProbe.kt | head -5` works; probes.md "### Harness archived (WP5.4, 2026-12-09)" section
  - [x] verify-human  <!-- done 2026-12-09: operator "A" (F13). Assumed: 3 stale present-tense lines fixed at verify-self; two backlog items resolve at finalize -->
    - [x] P3.verify-human.1: (decision) archive the harness behind the local `m1-probe-harness` tag instead of keeping it on disk?  <!-- operator 2026-12-09: A (archive behind the tag) -->
  - [x] verify-codify  <!-- done 2026-12-09: new `wp5-p3` check in probes/check-probes.sh: the "Harness archived (WP5.4, <date>)" heading, the `m1-probe-harness` tag line and the recover command in probes.md; the harness's Gradle project marker (`probes/harness/settings.gradle.kts`) absent; the three reused guards present and executable in scripts/. Self-test 4j: real tree → 0; harness marker planted → 1; a scripts/ guard removed → 1; tag line dropped → 1. The self-test scratch now copies all of scripts/ (mode kept). Existing coverage kept, not duplicated: the permission guard's own 10-case self-test (legacy Bluetooth now rejected; all 7 allowed pass) and the release-signing cases (pinned / other key / unverifiable / two signers), both run from test-check-probes.sh; the empty-pin case (4g2). Integration boundary: probes/check-probes.sh + test-check-probes.sh (the consuming CLIs) exercised end to end. `wp5-p3` appended to probes/completed-phases -->
    Test scope: full — last phase
    — evidence: `shellcheck probes/*.sh scripts/*.sh` → exit 0
    — evidence: `probes/check-probes.sh` (now enforces wp5-p3) → exit 0, OK
    — evidence: `probes/test-check-probes.sh` → 52 passed, 0 failed (includes the scripts/ permission self-test, the release-signing cases and the dictation scorer self-test)
    — evidence: `scripts/test-check-manifest-permissions.sh` → 10 passed, 0 failed

## Code-Quality Review — wp5-m1-verdict-and-d1

_Ship commit b81dd78. drive_mode=autopilot: the MAJOR and the MINORs were auto-backlogged to `workflow-system/state/backlog-quality-findings.md` under `# wp5-m1-verdict-and-d1 — 2026-12-09`; pointer in `backlog.md`._

### Strengths
- The harness is archived through git (an annotated tag at the exact SHA, plus the recover command in probes.md), and the reused guards moved with `git mv`, so they keep their history and self-tests.
- Each new phase check (wp5-p1, wp5-p2, wp5-p3) has a real-tree pass and targeted mutation negatives (4h, 4i, 4j).
- The empty-pin finding is fixed at the root (a 95-character length check that names the failure), with self-test 4g2.
- The permission guard was tightened to match minSdk 31, with case (d) deliberately flipped and its label saying why.
- The decision records are honest: the "not run" and qualified-go verdicts are explained, and the inferred why is kept separate from what the operator confirmed.

### Issues
**CRITICAL**
- (none)

**MAJOR**
- [probes/check-probes.sh wp5-p2; probes/completed-phases] `wp5-p2` is a permanent check that pins exact wording in arch.md, roadmap.md and CLAUDE.md, which keep changing, and bans the `SshUnlocker`/`DongleUnlocker` tokens. Earlier completed-phase checks guard only the frozen `probes.md`. The script header is stale. — routine edits later (the product-finalize roadmap resync, closing M3, a minSdk change) will fail an "M1 probe-notes check". → SURFACE-2026-12-09-QUALITY-WP5P2-PINS-LIVING-DOCS

**MINOR**
- [probes/test-check-probes.sh 4i] the "D1 back under Open decisions" fixture appends at EOF and is caught only because Open decisions is the last section. → SURFACE-2026-12-09-QUALITY-WP5-OPEN-DECISIONS-FIXTURE-ORDER
- [scripts/check-manifest-permissions.sh] dead `maxSdkVersion` parsing (two-branch sed, value discarded). → SURFACE-2026-12-09-QUALITY-PERM-GUARD-DEAD-MAXSDK-PARSE
- [CLAUDE.md Current Milestone] "Remaining: WP5.4" is stale at the ship commit. → SURFACE-2026-12-09-QUALITY-CLAUDEMD-REMAINING-WP54-STALE
- [arch.md Security model + layouts; CLAUDE.md tree] the guard is described as reading `merged_manifests/…`, but it reads the APK via aapt2; the layouts omit the signing guard and pin. → SURFACE-2026-12-09-QUALITY-ARCH-GUARD-DESCRIPTION-DRIFT

### Assessment
A well-run close-out: the guards moved cleanly with their tests, the allowlist was tightened to the recorded decision, and an open finding was fixed with a regression test. The main debt is scope creep: `wp5-p2` turns a feasibility-milestone script into a permanent guard over living prose. The rest is small: a fixture that depends on section order, dead parsing, and a couple of stale doc lines.

### If you disagree
Edit this section and mark a finding `[DISMISSED]` before `/feature-finalize` archives the WIP.

## Current Node
- **Path:** Feature > finalize (complete)
- **Active scope:** none — archived 2026-12-09; next /product-finalize (M1 WBS complete)
- **Blocked:** none
- **Unvisited:** none (Phase 3 is the last)
- **Open discoveries:** none

## Discoveries
<!-- Format: [SURFACED-<date>] <target node> — <summary>
     Each entry is also logged to workflow-system/state/backlog.md -->

## Retrospect
- **What changed in our understanding:** M1's evidence was enough to settle both decisions in one question each. The work was mostly bookkeeping across docs, and the probes and scripts that referenced the harness were more tightly coupled than they looked: six live references and three guards had to move with it.
- **Assumptions that held:** the operator picked the recommended option for both D1 and minSdk. Archiving through a git tag instead of a copy was accepted. The Pixel was needed only for the final uninstall.
- **Assumptions that were wrong:** the hotkey re-test that WP1 deferred to "WP4.4" never ran, and the evidence text still promised it until verify-self caught the drift. The operator gave no separate why for the decisions, so recording "why" needed an explicit inferred-then-confirmed step. Code review found that `wp5-p2` turns an M1 probe script into a guard over living prose (backlogged MAJOR).
- **Approach delta:** as planned, with three in-flight additions: fixing the empty-pin quality finding while moving the pin, dropping the legacy-Bluetooth allowance from the moved permission guard to match minSdk 31, and recording the operator-confirmed reasons in arch.md.

## Communicate
> **Feature complete:** WP5 (Milestone 1 verdict and the unlock decision) has shipped. Every M1 premise now has a go / workaround / not-run verdict (overall **go**). The operator chose **D1 = Bluetooth HID** for M3's unlock key and kept product **minSdk 31**, and the probe harness is archived at tag `m1-probe-harness`. See `probes.md` §Milestone 1 verdicts and arch.md → Key Decisions.

Requester = operator — closure notice for self-record.
