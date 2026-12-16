---
name: operator-dictates-long-prompts
description: "Operator dictates mostly long prompts (median ~100 words, up to ~1200), fixes mistakes by dictating the correction (never typing), and labels dictated blocks in transcripts"
metadata:
  node_type: memory
  type: user
  originSessionId: ffefd9c9-8afa-40ea-811f-a75c6b49a0c3
  modified: 2026-12-08T15:42:21.002Z
---

The operator dictates mostly **long** prompts: conversational, self-correcting, median ~100 words, sometimes over 1,000. Short prompts are typed for now, though they may switch to the companion app for short ones once it works. Their Claude Code transcripts (default profile, `~/.claude/projects/*/*.jsonl` main sessions) mark every dictated block with `[Dictated via speech recognition — may contain transcription errors.]` (sometimes closed by `[End dictated…]`). The operator explicitly OK'd reading them (2026-12-08) to model dictation samples.

**Corrections are spoken, never typed** (operator, 2026-12-15): "when dictating, I don't fix anything by typing, I only fix by dictating the correction, when I see the wrong text being entered". They watch the text arrive and say the fix ("no, I meant …"), and Claude Code reads the correction from the prompt itself. So a design that relies on editing a draft by hand misreads how they work: M4 dictation streams finished segments into the Prompt panel (arch, revised 2026-12-16).

**Why:** a dictation design or test built on short command-style prompts misses the real failure modes. A single Android `SpeechRecognizer` session ends at the first pause, and product names ("Claudesk", "Tailscale", "OnePlus") get mangled.

**How to apply:** size dictation tests and the M4 Dictate key for long, paused speech (continuous capture, never auto-send). Model test prompts on the labelled transcript blocks, rewritten without colleague names or work content, because the repo is public-ready. See [[operator-time-lead-with-agent-evidence]].
