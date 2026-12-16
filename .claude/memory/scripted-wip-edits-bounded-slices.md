---
name: scripted-wip-edits-bounded-slices
description: When a script edits a WIP/backlog section, slice from its own heading to the next "\n## " and assert a non-empty span; replace("", x) corrupts the whole file
metadata:
  type: feedback
---

When editing `workflow-system/state/` files (WIP, backlog, findings) with a Python snippet, **find a section by its own heading and end it at the next `\n## ` after that heading**, then assert the span is non-empty before writing. For example: `a = s.index("## Current Node\n"); b = s.index("\n## ", a + 1) + 1; assert b > a + 20`. Then rebuild the file as `s[:a] + new + s[b:]`.

Never use `s.replace(s[i:j], new)` where `i` and `j` come from two independent `index()` calls on different headings. If the second heading sits *before* the first, `s[i:j]` is `""`, and `str.replace("", new)` inserts `new` between every character.

**Why:** on 2026-12-11 this turned the M2 WP4 WIP (378 lines) into ~375,000 lines. A "## Test Triage" section had been inserted *before* "## Current Node", which reversed the assumed order. The file was still untracked (a WIP is first committed at ship), so git couldn't restore it. It was recovered exactly only because the inserted block was known: removing all 53,534 copies left the original. Related: [[bash-tool-is-zsh]].

**Recurred 2026-12-15** (M4 WP1 WIP, 118 → 126,307 lines, and committed this time in 30f38fd): the edit again used two independent `index()` calls, and the end heading's text ("## Test Triage") also appeared earlier, inside evidence prose ("see ## Test Triage"). So a heading string is not unique even when the section is. It was recovered the same way, checked with `corrupted == blk + blk.join(orig) + blk`.

**Recurred 2026-12-16** (M4 WP4, a shell driver this time): `s.index('dry() {')` matched inside `start_dry() {`, so the slice replaced `start_dry`, `to_companion` and `seed` with the new `dry()` body. Bash still parsed it, and only a self-test count (0 seeds) caught it. A function or heading name is also a substring of longer names: anchor on the line start (`'\ndry() {'`) and assert `count == 1`.

**How to apply:** for any scripted state-file edit, bound the slice by the next heading after the start, assert the span (and `count(old) == 1` for literal replacements), and check `wc -l` / `grep -n "^## "` afterwards before moving on.
