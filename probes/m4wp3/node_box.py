"""The bounds of a control in a `uiautomator dump`, for probes/m4wp3/drive-companion.sh.

    python3 -I node_box.py <ui.xml> <package> <content-desc>
        Prints "x1 y1 x2 y2" of the control described <content-desc>: the labelled node's unlabelled parent
        when its bounds hold the label's (Compose 1.13's dump shape; see companion_nodes.py), else the node.
        Exit 1 if no such node, 2 for bad usage.
"""
import re, sys
import xml.etree.ElementTree as ET

if len(sys.argv) != 4:
    print(__doc__, file=sys.stderr)
    sys.exit(2)
path, pkg, desc = sys.argv[1:]
root = ET.parse(path).getroot()
parent = {c: p for p in root.iter() for c in p}
B = re.compile(r"\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]")


def box(n):
    m = B.search(n.get("bounds") or "")
    return tuple(map(int, m.groups())) if m else None


for n in root.iter("node"):
    if n.get("package") == pkg and n.get("content-desc") == desc:
        b, p = box(n), parent.get(n)
        pb = box(p) if p is not None else None
        # within 40 px a side: Compose widens a key under 48 dp to 48 dp; a layout container is far bigger
        if pb and b and not (p.get("content-desc") or p.get("text")) and all(0 <= d <= 40 for d in (b[0] - pb[0], b[1] - pb[1], pb[2] - b[2], pb[3] - b[3])):
            b = pb
        if b:
            print(*b)
            sys.exit(0)
sys.exit(1)
