"""M4 WP1 (pure): classify where Claudesk's keyboard focus is, from ax-dump.js output on stdin.

Prints one line:
  front=<1|0> tile=<scratch|other|none> focus=<prompt|cc|terminal-panel|editor|other|none>
  slot=<front right-panel slot or none> prompt_len=<n|-> prompt_lines=<n|-> marker=<1|0|->

- focus is the deepest focused element below the web area: a `.cm-content` inside `right-panel-slot--prompt`
  is `prompt`; inside `--editor` it is `editor`; an `.xterm-helper-textarea` inside `--terminal` is
  `terminal-panel`, and outside any right-panel slot it is `cc` (the workspace's CC pane).
- slot is the right-panel slot in the tree (Claudesk renders the front one).
- prompt_* come from the `.cm-content` inside the Prompt slot (lengths and counts only).
Exit codes: 0 parsed, 2 the dump reported an error or held no window.
"""
import sys


def parse(lines):
    res = {"front": "0", "tile": "none", "focus": "none", "slot": "none",
           "prompt_len": "-", "prompt_lines": "-", "marker": "-"}
    stack = []  # (depth, classes) of the current element's ancestors
    focus_depth = -1
    for raw in lines:
        f = raw.rstrip("\n").split("\t")
        if f[0] == "front":
            res["front"] = f[1]
        elif f[0] == "error":
            res["error"] = f[1]
        elif f[0] == "el" and len(f) >= 5:
            depth, role, classes, focused = int(f[1]), f[2], f[3], f[4]
            extra = f[5] if len(f) > 5 else ""
            while stack and stack[-1][0] >= depth:
                stack.pop()
            cls = set(classes.lstrip(".").split(".")) if classes else set()
            anc = set()
            for _, c in stack:
                anc |= c
            slot = next((c[len("right-panel-slot--"):] for c in sorted(cls) if c.startswith("right-panel-slot--")), None)
            if slot:
                res["slot"] = slot
            kv = dict(p.split("=", 1) for p in extra.split() if "=" in p)
            if "tile" in kv:
                res["tile"] = kv["tile"]
            if "cm-content" in cls and "right-panel-slot--prompt" in anc and "len" in kv:
                res["prompt_len"], res["prompt_lines"], res["marker"] = kv["len"], kv["lines"], kv["marker"]
            if focused == "F" and role not in ("AXWindow", "AXScrollArea", "AXWebArea") and depth > focus_depth:
                focus_depth = depth
                res["focus"] = classify(cls, anc)
            stack.append((depth, cls))
    return res


def classify(cls, anc):
    if "cm-content" in cls:
        if "right-panel-slot--prompt" in anc:
            return "prompt"
        if "right-panel-slot--editor" in anc:
            return "editor"
        return "other"
    if "xterm-helper-textarea" in cls:
        if "right-panel-slot--terminal" in anc:
            return "terminal-panel"
        if not any(a.startswith("right-panel-slot") for a in anc):
            return "cc"
    return "other"


def main():
    res = parse(sys.stdin)
    keys = ["front", "tile", "focus", "slot", "prompt_len", "prompt_lines", "marker"]
    print(" ".join(f"{k}={res[k]}" for k in keys) + (f" error={res['error']}" if "error" in res else ""))
    return 2 if "error" in res else 0


if __name__ == "__main__":
    sys.exit(main())
