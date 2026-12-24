---
stage: research
state: complete
updated: 2026-12-24
---

# Research

**Milestone Focus:** Milestone 6, Session handoff to the Claude app. Tested on the operator's Mac (Claude Code 2.1.358) and Pixel (Claude for Android 1.261218.19), in a scratch workspace, Tailscale off.

### Verdict
The roadmap holds. No new library, permission or protocol leg is needed: one new link request, one Companion control, one Android intent.

### What the tests showed

| Question | Result |
|---|---|
| Session in bypass mode | `/rc` connects; the mode stayed `bypassPermissions` and a later command ran without a prompt |
| `/rc` typed while Claude is working | Connects within about 5 s, while the command is still running |
| `/rc` typed while a question is open | **Submitted as the answer to the question.** It must never be typed in that state |
| `AskUserQuestion` on the phone | Both questions shown in full with descriptions; one single choice and one multi-select answered with non-default options; the session received exactly those |
| `/rc` when already on | Opens a **menu** (Disconnect / Show QR code / Continue) that then holds the terminal |
| Where the ID is | A `{"type":"bridge-session","sessionId","bridgeSessionId":"cse_…"}` line in the session's transcript |
| Does that record track state? | Yes: `bridgeSessionId` becomes `""` on disconnect; reconnecting writes a **new** ID; `/clear` keeps the ID and writes it into the new transcript |
| A killed process | Its last record keeps the old ID, so also require the session to be running |

### Recommended Stack
- **Trigger: Claudesk types `/rc` into the chosen workspace's session** through the path its Clear button already uses (`cc_inject`), only when the last `bridge-session` record is missing or empty. It matches what the operator does by hand.
- **ID: Claudesk reads the last `bridge-session` record** of that workspace's current transcript (it already locates transcripts and knows the session ID from hooks), then answers with the ID. Connecting took under 12 s, longer than the link's 5 s webview timeout, so the request needs its own longer wait or a "turning on" state pushed to the phone.
- **Phone: `Intent(ACTION_VIEW, "claude://code/<id>")` with the package set to `com.anthropic.claude`**, catching `ActivityNotFoundException`. Launching needs no `<queries>` entry; add one only if the control should be hidden when the app is missing.

### Trade-offs
- **`/rc` on demand (recommended)** vs. `remoteControlAtStartup: true` in user settings: always-on removes the trigger and the wait, but every session's content then goes through Anthropic's Remote Control service, not only the ones the operator picks.
- **Reading the transcript record** vs. scraping the printed URL: the record is structured and tracks state, but it is undocumented.
- **`claude://`** vs. `https://claude.ai/code/…`: the web link resolved to Android's app chooser on this phone.

### Risks
- **Undocumented record format.** A Claude Code update can change it. Fail visibly ("couldn't get the session"), and pin the format in a Claudesk check.
- **`AskUserQuestion` over Remote Control has a poor history:** reports of missing questions and lost answers (#28508, #33625, #38360, #35637, the last still open), and of a bypass-mode question answering itself with the recommended option after minutes idle (#77603, v2.1.209). It worked here, and a question left alone for 10 minutes in a bypass session with Remote Control on stayed open and unanswered (one run, no phone attached to it). The docs say questions stay open until answered.
- **Bypass can't be selected in the Claude app.** If the operator changes the mode there, they can't switch back from the phone (docs; not tried).
- **An unfinished draft in the terminal:** `/rc` typed after existing text would be sent as part of it. How Claudesk's Clear button handles this is to be checked at arch.
- **Remote (SSH) and `agy` workspaces:** not tested; treat as unsupported until Claudesk says otherwise.
- **Plan and login:** needs a claude.ai login; on a Team plan the owner's toggle must stay on (it is on now).

### For M7
Remote Control needs no Tailscale, so a session is already usable from another room once it is on. Re-scope M7 after M6.

### References
- https://code.claude.com/docs/en/remote-control
- https://code.claude.com/docs/en/mobile
- https://code.claude.com/docs/en/permission-modes
- https://support.claude.com/en/articles/14898120-open-the-claude-mobile-app-with-a-link
- https://github.com/anthropics/claude-code/issues/28508
- https://github.com/anthropics/claude-code/issues/33625
- https://github.com/anthropics/claude-code/issues/35637
- https://github.com/anthropics/claude-code/issues/38360
- https://github.com/anthropics/claude-code/issues/77603
- https://developer.android.com/training/package-visibility/use-cases (from search results)
- Claudesk: `../claudesk/workflow-system/product/arch/companion-link.md` §E, §F
