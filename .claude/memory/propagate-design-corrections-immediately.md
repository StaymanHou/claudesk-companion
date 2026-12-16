---
name: propagate-design-corrections-immediately
description: "When the operator corrects a product-design assumption, revise arch/WBS/roadmap/CLAUDE.md in that session — never park it as a 'decide at a later WP' backlog item"
metadata:
  type: feedback
---

When the operator corrects how a feature should work, write the correction into every plan doc it touches
(`arch.md`, `wbs.md`, `roadmap.md`, `vision.md` if worded there, and CLAUDE.md's milestone and Key Decisions)
**in the same session**, then re-check any WIP already built on the old assumption.

**Why:** on 2026-12-15 the operator said they fix dictation by speaking the correction while watching the text
arrive on the Mac, so they want near-streaming. It was logged as SURFACE-2026-12-15-M4-DICTATION-STREAM-TO-PROMPT
("decide at WP5's spec") and never reached the plan docs. On 2026-12-16 WP4 then built progress + Stop UI for
the rejected "phone draft, Deliver once" design, and the operator had to repeat themselves ("Haven't I repeated
myself on this more than once?").

**How to apply:** a correction to a product decision is not a "gap to settle later". It is already decided, so
apply it now and treat the old wording as wrong everywhere it appears (grep the docs for the superseded term).
A backlog item is right only for work that is still genuinely open. If a detail is truly open, say so in the doc
itself next to the corrected decision. See [[operator-dictates-long-prompts]].
