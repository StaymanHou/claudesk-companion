"""UI-dump checks for probes/m4wp3/drive-companion.sh (self-test: test-drive-companion.sh).

    python3 -I companion_nodes.py <ui.xml> <package> <keys.tsv> enabled <min-px>
    python3 -I companion_nodes.py <ui.xml> <package> <keys.tsv> disabled <min-px>
        Every key in keys.tsv (usage<TAB>description<TAB>kind) is on screen as a clickable control of
        <package> with that content description, in the wanted state, at least <min-px> tall. Prints
        "usage x y" per key (the control's centre) on stdout and one "FAIL - …" line per problem on stderr;
        exit 1 if any problem.

Exit 2 for bad usage.
"""
import re, sys
import xml.etree.ElementTree as ET

if len(sys.argv) != 6 or sys.argv[4] not in ("enabled", "disabled"):
    print(__doc__, file=sys.stderr)
    sys.exit(2)
path, pkg, table, want, minpx = sys.argv[1], sys.argv[2], sys.argv[3], sys.argv[4], int(sys.argv[5])
keys = [l.rstrip("\n").split("\t") for l in open(table, encoding="utf-8") if l.strip()]
root = ET.parse(path).getroot()
B = re.compile(r"\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]")
nodes = [n for n in root.iter("node") if n.get("package") == pkg]
bad = 0
for usage, desc, _kind in keys:
    hits = [n for n in nodes if (n.get("content-desc") or "") == desc]
    if not hits:
        print(f"FAIL - {usage}: no node described '{desc}'", file=sys.stderr)
        bad += 1
        continue
    n = hits[0]
    m = B.search(n.get("bounds") or "")
    x1, y1, x2, y2 = map(int, m.groups()) if m else (0, 0, 0, 0)
    state = "enabled" if n.get("enabled") == "true" else "disabled"
    if n.get("clickable") != "true" and want == "enabled":
        print(f"FAIL - {usage}: '{desc}' is not clickable", file=sys.stderr)
        bad += 1
    if state != want:
        print(f"FAIL - {usage}: '{desc}' is {state}, want {want}", file=sys.stderr)
        bad += 1
    if y2 - y1 < minpx:
        print(f"FAIL - {usage}: '{desc}' is {y2 - y1} px tall, want >= {minpx}", file=sys.stderr)
        bad += 1
    print(usage, (x1 + x2) // 2, (y1 + y2) // 2)
sys.exit(1 if bad else 0)
