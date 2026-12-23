#!/usr/bin/env python3
"""M5 WP7 (WBS 7.1a): which short replies the operator sends most, counted from the local Claude Code transcripts, to
choose Companion's phrase keys from measured use.

    python3 -I probes/m5wp7/count-short-replies.py [--root ~/.claude/projects] [--max-words 6] [--top 40]
        [--recent-days 90] [--today YYYY-MM-DD] [--out probes/m5wp7/run-<date>/short-replies.tsv]

Counts the operator's own messages only: `type: user` lines of main sessions, typed or dictated. Left out: tool
results, meta lines (skills, reminders), sidechains, slash commands and their output, task notifications, interrupted
markers, pasted blocks, and `claude --print` runs. A message copied into a resumed session counts once (by uuid).
Folded: case, spaces, commas and trailing punctuation ("Yes, continue." = "yes continue").

Local only: it prints aggregates (phrase, count, sessions, share of sessions, recent count), never a file name, a
project or a longer message. A phrase from a single session is never printed: it isn't a habit, and it could be private.
Keep --out under the gitignored probes/m5wp7/run-*/.
Exit: 0 done, 2 usage or no transcripts.
"""
import argparse
import collections
import datetime
import glob
import json
import os
import re
import sys

DICTATED = re.compile(r"\[(?:Dictated via speech recognition|End dictated)[^\]]*\]")
MARKUP = re.compile(r"^\s*<[a-zA-Z_-]+[ >]")


def texts(content):
    if isinstance(content, str):
        return content
    if not isinstance(content, list) or any(b.get("type") == "tool_result" for b in content if isinstance(b, dict)):
        return None
    return " ".join(b.get("text", "") for b in content if isinstance(b, dict) and b.get("type") == "text")


def own_message(o):
    """The operator's own words in one transcript line, or None."""
    if o.get("type") != "user" or o.get("isMeta") or o.get("isSidechain") or "toolUseResult" in o:
        return None
    origin = o.get("origin")
    if isinstance(origin, dict) and origin.get("kind") != "human":
        return None
    if o.get("promptSource") in ("sdk", "system") or str(o.get("entrypoint", "")).startswith("sdk"):
        return None
    msg = o.get("message")
    t = texts(msg.get("content")) if isinstance(msg, dict) else None
    if not t or MARKUP.match(t) or "<pasted_content" in t or t.lstrip().startswith(("[Request interrupted", "/")):
        return None
    return DICTATED.sub(" ", t)


def fold(t):
    t = re.sub(r"[\s,;]+", " ", t.lower().replace("\u2019", "'")).strip()
    return re.sub(r"[\s.!?:\u2026]+$", "", t)


def main():
    ap = argparse.ArgumentParser(add_help=True)
    ap.add_argument("--root", default="~/.claude/projects")
    ap.add_argument("--max-words", type=int, default=6)
    ap.add_argument("--top", type=int, default=40)
    ap.add_argument("--recent-days", type=int, default=90)
    ap.add_argument("--today")
    ap.add_argument("--out")
    a = ap.parse_args()
    files = glob.glob(os.path.join(os.path.expanduser(a.root), "*", "*.jsonl"))
    if not files:
        print("no transcripts under --root", file=sys.stderr)
        return 2
    today = datetime.date.fromisoformat(a.today) if a.today else datetime.date.today()
    since = (today - datetime.timedelta(days=a.recent_days)).isoformat()
    n, recent = collections.Counter(), collections.Counter()
    where = collections.defaultdict(set)
    seen, sessions, total = set(), set(), 0
    for f in files:
        with open(f, encoding="utf-8", errors="replace") as fh:
            for line in fh:
                if '"user"' not in line:
                    continue
                try:
                    o = json.loads(line)
                except ValueError:
                    continue
                t = own_message(o) if isinstance(o, dict) else None
                if t is None or o.get("uuid") in seen:
                    continue
                seen.add(o.get("uuid"))
                p = fold(t)
                if not p:
                    continue
                sid = o.get("sessionId") or f
                sessions.add(sid)
                total += 1
                if len(p.split()) > a.max_words:
                    continue
                n[p] += 1
                where[p].add(sid)
                if str(o.get("timestamp", "")) >= since:
                    recent[p] += 1
    rows = [(p, c) for p, c in sorted(n.items(), key=lambda x: (-x[1], x[0])) if len(where[p]) > 1][: a.top]
    lines = [
        f"# own messages={total} sessions={len(sessions)} short(<={a.max_words} words)={sum(n.values())}",
        f"phrase\tcount\tsessions\tshare_of_sessions\tlast_{a.recent_days}_days",
    ]
    lines += [f"{p}\t{c}\t{len(where[p])}\t{100 * len(where[p]) / len(sessions):.1f}%\t{recent[p]}" for p, c in rows]
    out = "\n".join(lines) + "\n"
    if a.out:
        os.makedirs(os.path.dirname(os.path.abspath(a.out)), exist_ok=True)
        with open(a.out, "w", encoding="utf-8") as fh:
            fh.write(out)
    sys.stdout.write(out)
    return 0


if __name__ == "__main__":
    sys.exit(main())
