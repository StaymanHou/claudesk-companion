---
from: /Users/stayman/Personal/projects/claudesk-companion
kind: feature-request
date: 2026-12-23
summary: A companion-link command that shows a workspace's Docs tab (`run_command` with `show_docs`), so the phone can jump to Docs after it sends a prompt.
---

# `run_command {command: "show_docs"}`: show a workspace's Docs tab from the phone

## Why

Over Bluetooth, the phone's Send was ⌘↵ followed by ⌘⇧K: the operator spends most of their time in Docs after sending a prompt, and asked for that jump on 2026-12-16. Send now goes over the companion link (`send_prompt`, our M5 WP8), and protocol v1 has nothing that selects a right-panel tab, so the jump is gone. We won't send ⌘⇧K over Bluetooth beside a link request: it would land in whatever app is in front. The operator confirmed on 2026-12-23 that they want the jump back.

## What we need

One more value for the existing `run_command`, so there is no new message type:

- `run_command {workspace_id, command: "show_docs"}` selects the **Docs** tab in that workspace's right panel, the same as ⌘⇧K there (it selects, never toggles).
- It works for a workspace that isn't at center stage (its Docs tab is in front when the operator next looks at it).
- It **never activates Claudesk's window**, and it doesn't move that workspace's key target unless your ⌘⇧K does. If it does, tell us which way.
- `workspaces[].commands` lists `"show_docs"` exactly while that workspace has a Docs tab (your workflow-features gate). Sent anyway → `surface_absent`, as for the other commands.

`commands` is how the phone will know your build supports it, so there is no version to negotiate. Phones already in use ignore command names they don't know.

## How the phone will use it

After `send_prompt` answers `ok`, it sends `show_docs` for the same workspace, if that workspace lists it. A refused Send is not followed by it. There is no new key on the phone.

## Done looks like

In the running app, workflow features on, the Prompt tab in front and another app active: `send_prompt`, then `run_command show_docs`. The prompt is sent, the Docs tab is in front, and the other app is still active. With workflow features off, `commands` doesn't list `show_docs`. Tell us through our inbox which build has it.

If you'd rather have a general "show this tab" request, that works for us too: we expect to want the other tabs later, but have no request for them yet.
