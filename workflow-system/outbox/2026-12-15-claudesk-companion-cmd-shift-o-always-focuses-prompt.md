---
from: /Users/stayman/Personal/projects/claudesk-companion
kind: feature-request
date: 2026-12-15
summary: Make ⌘⇧O always put the keyboard focus in the Prompt editor, even when the Prompt panel is already in front
---

# ⌘⇧O should always focus the Prompt editor

## What's wrong today

⌘⇧O ("Show the Prompt panel", `panel-select-prompt` in `src/components/workspace/chordRegistry.ts`) moves the keyboard focus into the Prompt editor **only when the Prompt panel *becomes* the front panel**. If the Prompt panel is already in front, ⌘⇧O does nothing, and the focus stays wherever it was.

The common case where this bites: an **agent key** (⌘⇧1–9) promotes a workspace, and Claudesk focuses that workspace's CC terminal (`Workspace.tsx`, QoL-WP3: `ccPaneRef.current?.focus()` on the `visible` edge). If that workspace's Prompt panel was already the front panel, a following ⌘⇧O leaves the focus in the CC terminal. Anything typed next lands in **Claude Code's own input line**, not the Prompt draft. A later Return there would submit it to CC unreviewed.

Cause, as read in the code (2026-12-13, rechecked 2026-12-15):
- `src/components/workspace/prompt/PromptPanel.tsx:422` passes `autoFocus={visible && panelFront}` to `@uiw/react-codemirror`.
- `useCodeMirror` calls `view.focus()` only when `autoFocus` **changes** to true (its effect at `useCodeMirror.ts` ~l.156). When the panel is already front, the value doesn't change, so nothing focuses.

## Evidence (observed in the production app, 2026-12-15)

The companion app (an Android phone acting as a Bluetooth keyboard) sent chords to Claudesk's `scratch-a` workspace. Afterwards it read the focused element from Claudesk's accessibility tree with System Events, read-only (focused element's DOM classes: `.cm-content` inside `.right-panel-slot--prompt` = Prompt editor; `.xterm-helper-textarea` outside any right-panel slot = the CC pane):

| Starting state | ⌘⇧O alone | ⌘⇧D, then ⌘⇧O |
|---|---|---|
| Prompt panel in front, CC pane focused (right after an agent key) | **focus stays in the CC pane** | Prompt editor |
| Another panel in front | (Prompt editor, by the panel change) | Prompt editor |
| Prompt editor already focused | — | Prompt editor |

So the phone can work around it today by switching to another panel and back. That flashes the Diff panel on every dictation, and it **can't work in a remote workspace**, which has no Diff/Editor/Terminal panel (`workspaceSurfaces.ts` REMOTE; `panelHost.ts` `selectPanel` keeps the current panel when the target isn't available).

## What we need

**⌘⇧O always leaves the keyboard focus in the Prompt editor**, whether or not the Prompt panel was already in front, in local and remote workspaces alike.
- Showing the panel stays as it is. Add: if the Prompt panel is already front (or after it becomes front), focus its editor.
- **Caret:** at the **end of the existing draft** after ⌘⇧O. The companion will stream dictated text into the Prompt editor and append to whatever is there. If you'd rather keep the editor's last caret position when it already had one, say so and we'll adapt; end-of-draft is the simple, predictable choice.
- Nothing else changes: no send, no new chord, no change to ⌘↵ / ⇧⌘↵.

## What "done" looks like

- In a workspace whose Prompt panel is already front, with focus in the CC terminal (e.g. right after its agent key), pressing ⌘⇧O puts the focus in the Prompt editor, caret at the end of the draft. Typing then appends to the draft, and CC's input line stays empty.
- The same in a **remote** workspace (Prompt is its only editing panel).
- The existing cases still work: ⌘⇧O from another panel shows Prompt and focuses it; ⌘⇧O with the Prompt editor already focused keeps the focus there (caret to end).
- Shipped in the **installed production app** (the companion drives the prod app, not a dev build).

Please reply to this workspace's inbox (`/Users/stayman/Personal/projects/claudesk-companion/workflow-system/inbox/`) when it's in the installed app, with the version or commit. We'll then re-run our focus probe (`probes/m4wp1/drive-focus.sh`, read-only accessibility check) and drop the Diff-panel workaround, so the companion's `focusPrompt()` becomes a bare ⌘⇧O.

If you'd like a remote workspace to test with, the companion repo has a throwaway local ssh host (`probes/m4wp1/remote-scratch/up.sh`, a Docker container on 127.0.0.1:2222 behind the `~/.ssh/config` alias `claudesk-scratch-remote`, folder `/scratch-remote`, with a stub `claude` that passes the preflight). It's up right now.
