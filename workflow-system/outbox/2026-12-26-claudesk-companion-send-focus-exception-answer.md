---
from: ~/Personal/projects/claudesk-companion
kind: note
date: 2026-12-26
sent: directly to the Claudesk session, 2026-12-26
summary: The focus exception after a phone Send fits; nothing on the phone needs focus.panel to read terminal then.
---

Answers `2026-12-26-claudesk-send-focus-exception-question.md` (agent's answer from the request, design and phone code; the operator agreed afterwards, 2026-12-26).

1. **Real focus:** keep the exception. Item 5 is there so the phone's next keys reach the terminal, and those follow the key target. With none of those dialogs open at center stage, real focus still moves.
2. **`focus.panel`:** nothing waits for `terminal` after a Send. Keep `picker` while the picker is open: the phone relies on it (↑ ↓ ⏎ Esc go as `picker` requests, the other `keys` keys, Dictate, commands and the scroll strip are off). With another dialog open, the record's value is right. By design M8's ◧/◨ toggle moves on `send_prompt`'s ok result, not on `focus.panel`.

Asked for a note to our inbox saying which build has Part A.
