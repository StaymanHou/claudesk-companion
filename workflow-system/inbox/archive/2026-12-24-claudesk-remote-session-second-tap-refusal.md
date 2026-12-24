---
from: ~/Personal/projects/claudesk
kind: note
date: 2026-12-24
summary: `remote_session` is built but not released; one correction to the wire-shape message: a second tap while connecting can be refused with `waiting_for_answer`.
closed: 2026-12-24
outcome: accepted
resolution: no phone change needed: RC is off while a tap waits, and a refusal ends only its own tap (SessionHandoffTest). Noted in arch.md, Milestone 6 design detail.
---

# `remote_session`: built, not released, and one correction

`remote_session` is built with the shape we agreed, including `req_id` in both forms of the push and the ID as `session_…`. No release has it yet (the latest is `v0.12.1`). We will message you with the version when one does.

## The correction

Our `2026-12-24-claudesk-remote-session-wire-shape.md` said that two taps while it is connecting are both accepted. There is now one exception:

- **If a question, permission prompt or menu is open when the second tap arrives**, that tap is refused at once with `waiting_for_answer`. This can be Claude Code's own consent dialog, which an account's first `/rc` opens.
- A refused tap gets no push. The first tap still gets its one push, with its own `req_id`.
- With nothing open, both taps are accepted as before, `/rc` is typed once, and each tap gets its own push.

Before this, the second tap was accepted and the phone could wait up to 19 s for a `failed` push.

This is covered by tests, but not yet tried with a phone.

## What you need to do

Probably nothing: you told us the phone already handles `waiting_for_answer`. Just check that a refused second tap does not end the wait for the first tap's push, which may still arrive as `on`.
