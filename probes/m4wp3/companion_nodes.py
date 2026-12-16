"""UI-dump checks for probes/m4wp3/drive-companion.sh (self-test: test-drive-companion.sh).

    python3 -I companion_nodes.py <ui.xml> <package> <keys.tsv> enabled <min-px>
    python3 -I companion_nodes.py <ui.xml> <package> <keys.tsv> disabled <min-px>
        Every key in keys.tsv (usage<TAB>description<TAB>kind) is on screen as a control of <package> with
        that content description, in the wanted state (enabled: enabled and clickable; disabled: not
        enabled), at least <min-px> tall. In a `uiautomator dump` of Compose 1.13 the description sits on
        a child node and the control's enabled/clickable state on its unlabelled parent, whose bounds hold
        the child's (equal, or wider for a key under 48 dp, whose touch target Compose widens) (M4 WP3 verify-self; Material's own buttons dump the same way), so the state is read from
        that parent when there is one (M2's ui_nodes.py: "the nearest clickable ancestor"). Prints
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
parent = {c: p for p in root.iter() for c in p}
B = re.compile(r"\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]")
nodes = [n for n in root.iter("node") if n.get("package") == pkg]


def box(n):
    m = B.search(n.get("bounds") or "")
    return tuple(map(int, m.groups())) if m else None


def contains(outer, inner):  # the control's box holds the label's: equal, or up to 40 px wider a side (Compose widens a
    # key under 48 dp to 48 dp); a layout container around a non-merged node is far bigger and doesn't count
    if outer is None or inner is None:
        return False
    return all(0 <= d <= 40 for d in (inner[0] - outer[0], inner[1] - outer[1], outer[2] - inner[2], outer[3] - inner[3]))

bad = 0
for usage, desc, _kind in keys:
    hits = [n for n in nodes if (n.get("content-desc") or "") == desc]
    if not hits:
        print(f"FAIL - {usage}: no node described '{desc}'", file=sys.stderr)
        bad += 1
        continue
    n = hits[0]
    p = parent.get(n)
    if p is not None and contains(box(p), box(n)) and not (p.get("content-desc") or p.get("text")):
        ctl, chain = p, (n, p)
    else:
        ctl, chain = n, (n,)
    m = B.search(n.get("bounds") or "")
    x1, y1, x2, y2 = map(int, m.groups()) if m else (0, 0, 0, 0)
    state = "enabled" if ctl.get("enabled") == "true" else "disabled"
    if want == "enabled" and not any(x.get("clickable") == "true" for x in chain):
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
