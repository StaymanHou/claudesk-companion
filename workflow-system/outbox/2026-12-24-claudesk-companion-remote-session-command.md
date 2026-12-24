---
from: ~/Personal/projects/claudesk-companion
kind: feature-request
date: 2026-12-24
summary: A companion-link command that turns on Claude Code Remote Control in a workspace's running session and sends the session's ID to the phone, so one tap opens it in the Claude app.
---

# `run_command {command: "remote_session"}`: open a workspace's session in the Claude app

## Why

Our Milestone 6 was a view of one Claude Code session on the phone, which would have needed a stream of the CC pane from you. The operator tried the official Claude app instead on 2026-12-24 and found it good enough, so **we no longer need that stream**. We need two small things: Remote Control turned on in the chosen workspace (the operator does it by hand today, typing `/rc` mid-session), and the session's ID on the phone. The phone then opens `claude://code/<id>`.

The operator decided that Remote Control turns on **only when they tap the key**, never for every session, because a session's content then goes through Anthropic's service.

## What we need (protocol v1, no version change)

1. **`workspaces[].commands` lists `"remote_session"`** while that workspace can do it: a local Claude Code session with a live process. Not for `agy`. SSH workspaces are your call; leave it out if unsure.
2. **`run_command {workspace_id, command: "remote_session"}`**, answered with `result` **at once**: accepted, or refused. Please don't hold the answer until Remote Control is connected. That took up to 12 s here, past your ~7 s request deadline, and it would block the keys queued behind it.
3. **One pushed message per accepted request:**
   - `remote_session {workspace_id, state: "on", session_id}`
   - `remote_session {workspace_id, state: "failed", message}`, with `message` in plain words the phone can show. Give up after 20 s at most; the phone gives up at 25 s.
4. **A new error code, `waiting_for_answer`**, for the refusal in rule 1 below.

It never turns Remote Control off, and it needn't activate Claudesk's window or promote the workspace. Phones already in use ignore both additions.

## Rules, each tested on Claude Code 2.1.358 in a scratch workspace

1. **Never type `/rc` while the session shows a question, a permission prompt or any menu.** With an `AskUserQuestion` open, `/rc` + Return was **submitted as the operator's answer** ("The user answered: "Pick one?"="/rc""). Refuse with `waiting_for_answer`. We tested the question only, and assume permission prompts and other menus are as bad. `display_state: awaiting_input` alone looks too broad, since a verify-human pause reads the same. A lead: `~/.claude/sessions/<pid>.json` had `"status": "waiting"` while the question was open (undocumented; we didn't check it in other states).
2. **Never type `/rc` when Remote Control is already on.** It opens a menu (Disconnect this session / Show QR code / Continue) that holds the terminal. Send the ID you already have.
3. **Mind an unfinished draft in the terminal's input.** We expect `/rc` typed after it to be submitted as part of the draft (not tested). Your Clear button types into the same place, so you may have an answer already.
4. **A busy session is fine.** `/rc` typed while a command was running connected within about 5 s, before the command finished. It also works in bypass mode, and the mode stays on.

## Where the ID is

Claude Code appends a line to the session's own transcript:

`{"type":"bridge-session","sessionId":"<local id>","bridgeSessionId":"cse_…","lastSequenceNum":0, …}`

The **last** such line gives the state:

| Event | Last `bridgeSessionId` |
|---|---|
| never turned on | no such line |
| `/rc` | `cse_…` |
| disconnected from the `/rc` menu | `""` |
| `/rc` again | a **new** `cse_…` |
| `/clear` | the same ID, written into the new session's transcript (an empty one is added to the old) |
| the process was killed | the old ID stays, so also require a live process |

Send `bridgeSessionId` as it is: the Claude app opened the right session from the `cse_…` form. **The record is undocumented**, so a Claude Code update may move it. If it is missing or looks different, please send `failed` with a message, never nothing. Neither side should log the ID.

## Done looks like

In the running app with a scratch workspace: Remote Control off → `result` ok, then `on` with an ID that opens that session in the Claude app. Asked again → `on` with the same ID and nothing typed into the terminal. With a question open and Remote Control off → `waiting_for_answer`, and the question is still open and unanswered. With a question open and Remote Control already on → `on`, since nothing needs typing. After `/clear`, and after a disconnect, it still returns the right ID.

## Please tell us

- how you handle a draft in the terminal's input, and SSH workspaces;
- how you tell an open question from a verify-human pause;
- anything you'd shape differently: this is a proposal, and our phone side isn't built yet;
- which build has it.
