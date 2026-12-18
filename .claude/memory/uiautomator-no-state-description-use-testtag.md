---
name: uiautomator-no-state-description-use-testtag
description: a uiautomator dump has no state-description attribute; expose Compose state to device checks as a testTag exported as resource-id (testTagsAsResourceId on an ANCESTOR; the tag lands on a same-bounds wrapper node one level up)
metadata:
  type: reference
---

`adb shell uiautomator dump` on the Pixel (API 37) writes no `state-description` attribute, so a Compose `semantics { stateDescription = … }` is invisible to a device check, even though TalkBack reads it. Seen in M4 WP9 (2026-12-18), when the Dictate key's colour-by-state check first came back empty.

**What works:** `Modifier.testTag("dictate:<tone>")` on the control, plus `Modifier.semantics { testTagsAsResourceId = true }` on an **ancestor** (Companion mode's root column).
- Setting `testTagsAsResourceId` on the control's own modifier chain exported nothing.
- The tag then appears as `resource-id="dictate:<tone>"`, but on a **wrapper node with the same bounds, one level above** the node that carries `content-desc="Dictate"`. A parser that reads only the content-desc node, or its children, misses it.
- `probes/m4wp5/tone.py` `tag()` handles this by also searching ancestors with the same bounds.

Keep `stateDescription` too, for TalkBack. The tag is for the drivers only.

Related: [[uiautomator-blank-dumps-and-clipping]] (the dump's other blind spots).
