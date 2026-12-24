"""UI-dump lookups for probes/m2wp4/drive-keyboard.sh (self-test: probes/m2wp4/test-drive-keyboard.sh).

    python3 -I ui_nodes.py <ui.xml> <package> exact <label>     centre "x y" of the smallest node whose text or
                                                               content-desc is <label>; exit 1 if none
    python3 -I ui_nodes.py <ui.xml> <package> prefix <text>     the same, for a text or description starting with <text>
    python3 -I ui_nodes.py <ui.xml> <package> check-row <px>    the 12 row keys + Launch Claudesk: each one's control
                                                               (nearest clickable ancestor, since Compose puts the label on
                                                               a child) is enabled and at least <px> tall; exit 1 if not

Exit 2 for an unknown mode.
"""
import re, sys
import xml.etree.ElementTree as ET
path, pkg, mode = sys.argv[1:4]
label = sys.argv[4] if len(sys.argv) > 4 else ""
root = ET.parse(path).getroot()
parent = {c: p for p in root.iter() for c in p}
def control(n):  # Compose puts the label on a child; the clickable control is the nearest clickable ancestor
    while n is not None and n.get("clickable") != "true":
        n = parent.get(n)
    return n
B = re.compile(r"\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]")
def box(n):
    m = B.search(n.get("bounds") or "")
    return tuple(map(int, m.groups())) if m else None
ours = [n for n in root.iter("node") if n.get("package") == pkg]
def names(n):
    return (n.get("text") or "", n.get("content-desc") or "")
if mode in ("exact", "prefix"):
    best = None
    for n in ours:
        hit = label in names(n) if mode == "exact" else any(x.startswith(label) for x in names(n) if x)
        b = box(n)
        if hit and b and (b[2] - b[0]) * (b[3] - b[1]) > 0:
            a = (b[2] - b[0]) * (b[3] - b[1])
            if best is None or a < best[0]:
                best = (a, (b[0] + b[2]) // 2, (b[1] + b[3]) // 2)
    if best is None:
        sys.exit(1)
    print(best[1], best[2])
elif mode == "check-row":  # label = min height in px; prints one line per expected control, exit 1 if any is off
    want = ["⌘ off", "⌥ off", "⌃ off", "⇧ off", "Esc key", "Tab key", "Left arrow key", "Up arrow key",
            "Down arrow key", "Right arrow key", "Delete key", "Return key", "Launch Claudesk"]
    fail = 0
    for w in want:
        n = next((n for n in ours if w in names(n)), None)
        if n is None:
            print(f"missing: {w}"); fail = 1; continue
        c = control(n)
        if c is None:
            print(f"BAD: {w} has no clickable control"); fail = 1; continue
        b = box(c); h = b[3] - b[1]
        ok = c.get("enabled") == "true" and h >= int(label)
        print(f"{'ok' if ok else 'BAD'}: {w} control enabled={c.get('enabled')} height={h}px")
        fail |= not ok
    sys.exit(fail)
else:
    print(f"unknown mode: {mode}", file=sys.stderr); sys.exit(2)
