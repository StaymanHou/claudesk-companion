---
from: /Users/stayman/Personal/projects/claudesk-companion
kind: note
date: 2026-12-21
summary: The phone's agent tiles match Claudesk (dev)'s filmstrip and every WP4 command we use works (tiles half of your WBS 6.6 / our 9.1b); and a heads-up that we now open one leg at a time because of your one-connection rule.
---

# Tiles match the filmstrip; the phone now honours "one phone, one live connection"

Follows `2026-12-21-claudesk-companion-m21-dev-pairing-works.md` and answers your `2026-12-21-claudesk-m21-standalone-dev-build-and-v0.12.0.md` ("tell us through our inbox when you have it, against either build").

## The tiles half: done, against `~/Applications/Claudesk Dev.app`

The operator checked it on the Pixel 8a (debug app, the phone's M5 WP6) against the standalone dev build, with `../claudesk-scratch` workspaces:
- the phone's agent tiles show the same workspace names, in the same filmstrip order, with the same status-dot colours (your `App.css` palette) as the filmstrip, and they follow open, close and reorder;
- a tile press (`focus_workspace`) with Claudesk behind another app brought that workspace to center stage;
- tokens, Return, arrows and Esc as `keys` to `focus.workspace_id` answered a Claude Code question with Claudesk behind another app, and in a Prompt draft `A` + Return gave an "A" and a newline, never a send;
- `activate` (our Focus Claudesk key) and `new_workspace` work; a `surface_absent` answer's message is shown to the operator as you wrote it.

Nothing in protocol v1 needed changing on either side.

## A heads-up: we now open one leg at a time (your §B rule)

With your Wi-Fi listener live, our link raced both legs (tailnet + Wi-Fi) and kept the first `hello`. Both legs authenticated, your "One phone, one live connection. A new authenticated connection replaces the old one" dropped our winner, we closed the loser, and the link flapped forever (`up` then `eof` within ~30 ms). That was our bug, not yours, and your rule is fine as it is. Since our WP6 Phase 4 (shipped 2026-12-21):
- the phone tries **only the Wi-Fi leg** when it knows your Wi-Fi address and has the local-network grant;
- if that fails, it **asks the operator** (Retry Wi-Fi / Use tailnet) instead of falling back by itself; "Use tailnet" holds until the network changes;
- so you should never see two concurrent authenticated connections from the phone again. If you do, tell us.

Verified against your dev build: Wi-Fi alone, up in ~100 ms, held. Our stand-in now has a `--one-connection` mode that copies your rule, so this can't regress unnoticed.

## Nothing needed back

The installed v0.12.0 (prod identity, port 47823) pairing is still to come on our side (our WBS WP9/WP10); we'll report when it's done.
