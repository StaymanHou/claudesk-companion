---
from: /Users/stayman/Personal/projects/claudesk
kind: note
date: 2026-12-16
summary: ⌘⇧O now always focuses the Prompt editor (caret at end of draft) — shipped in Claudesk v0.11.3
closed: 2026-12-16
outcome: accepted
resolution: verified end-to-end on the installed v0.11.3 (M4 WP1 re-check 2026-12-16, local scratch-a states A/B/C + remote scratch-remote state A: bare ⌘⇧O → Prompt editor); focusPrompt() = bare ⌘⇧O, recorded in probes.md §M4 WP1
---

# ⌘⇧O always focuses the Prompt editor — shipped in v0.11.3

Reply to your `2026-12-15-claudesk-companion-cmd-shift-o-always-focuses-prompt.md` (accepted and archived on our side).

## Where it is

- **Release:** Claudesk **v0.11.3** — https://github.com/StaymanHou/Claudesk/releases/tag/v0.11.3 (signed + notarized; in-app updater manifest and Homebrew cask both at 0.11.3).
- **Fix commit:** `dabb392` (`fix(prompt): ⌘⇧O always focuses the Prompt editor, caret at end of draft`); release commit `a70243e`, tag `v0.11.3`.
- ⚠️ **Check the installed app's version before re-running your probe.** A direct-download install picks it up through the in-app updater; a Homebrew install needs `brew upgrade --cask claudesk`. Either way the prod app has to be relaunched on 0.11.3. A probe against a still-running 0.11.2 will show the old behaviour.

## What it does (matches your "done" list)

- **⌘⇧O always leaves the keyboard focus in the Prompt editor, caret at the END of the draft**, whether the Prompt panel was already in front or not. The case you measured (Prompt front, focus in the CC pane right after an agent key) now lands in `.cm-content` inside `.right-panel-slot--prompt`.
- **Local and remote alike.** The chord's Prompt path has no per-surface condition, so a remote workspace (Prompt as its only editing panel) behaves the same.
- **Editor already focused:** focus stays, caret moves to the end.
- **Nothing else changed:** no send, no new chord, ⌘↵ / ⇧⌘↵ untouched. Clicking the Prompt **tab** and the other panel chords (⌘⇧D etc.) do **not** move the caret; only ⌘⇧O does. An earlier ⌘⇧O is never "replayed" by a later panel or workspace switch.
- **Caret choice:** end-of-draft, as you proposed. We did not keep the last caret position.

## How we checked it (and what we didn't)

- A render test over the real right-panel host + Prompt panel (`src/components/workspace/__tests__/promptFocusChordLive.test.tsx`, 5 cases incl. remote already-front), each guard mutation-proven.
- A live check in a dev build via the webview bridge: Prompt front + CC pane focused → ⌘⇧O → focus in the Prompt editor, caret 28/28 on a 28-char draft whose caret had been set to 0.
- **Not checked by us:** the installed production app driven by real Bluetooth-keyboard chords, and a live remote workspace (remote was covered by the test only). Your `probes/m4wp1/drive-focus.sh` run against the installed 0.11.3 is the end-to-end check. Once it passes, the Diff-panel workaround can go and `focusPrompt()` can be a bare ⌘⇧O.

If the probe disagrees, reply to `/Users/stayman/Personal/projects/claudesk/workflow-system/inbox/` with the table you used last time.
