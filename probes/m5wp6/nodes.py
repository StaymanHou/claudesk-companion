"""UI-dump reader for probes/m5wp6/drive-companion-link.sh (self-test: test-drive-companion-link.sh).

    python3 -I nodes.py <ui.xml> <package>

Prints one line per node of <package> that has a resource-id or a content description:
    <resource-id or ->\t<content-desc or ->\t<text or ->\t<enabled|disabled>\t<cx> <cy>
The enabled state is read from the node itself, or, when the node is not clickable, from its nearest clickable
ancestor whose bounds contain it (Compose puts a key's description on a child of the clickable node; M4 WP3).
Text is the node's own text, or its descendants' texts joined with a space (a merged tile's name). Exit 2 on a
missing or unparsable dump (a blank or stale dump must not pass as "nothing there").
"""
import re
import sys
import xml.etree.ElementTree as ET

if len(sys.argv) != 3:
    print(__doc__, file=sys.stderr)
    sys.exit(2)
try:
    root = ET.parse(sys.argv[1]).getroot()
except (OSError, ET.ParseError):
    sys.exit(2)
pkg = sys.argv[2]
parent = {c: p for p in root.iter() for c in p}
B = re.compile(r"\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]")


def box(n):
    m = B.search(n.get("bounds") or "")
    return tuple(map(int, m.groups())) if m else None


def inside(o, i):
    return o and i and o[0] <= i[0] and o[1] <= i[1] and o[2] >= i[2] and o[3] >= i[3]


def wraps(outer, inner):
    """companion_nodes.py's rule (M4 WP3): the control's box matches the label's, up to 40 px wider a side (a key
    under 48 dp gets a widened touch target) or narrower where a neighbour's touch area clips it, still covering
    >= 75 % of the label (⌘Z beside ⋯)."""
    if not outer or not inner:
        return False
    if not all(-40 <= d <= 40 for d in (inner[0] - outer[0], inner[1] - outer[1], outer[2] - inner[2], outer[3] - inner[3])):
        return False
    w = min(outer[2], inner[2]) - max(outer[0], inner[0])
    h = min(outer[3], inner[3]) - max(outer[1], inner[1])
    area = (inner[2] - inner[0]) * (inner[3] - inner[1])
    return w > 0 and h > 0 and area > 0 and w * h >= 0.75 * area


for n in root.iter("node"):
    if n.get("package") != pkg:
        continue
    rid, desc = n.get("resource-id") or "", n.get("content-desc") or ""
    if not rid and not desc:
        continue
    ctl, p = n, n
    q = parent.get(n)
    if n.get("clickable") != "true" and q is not None and q.tag == "node" and wraps(box(q), box(n)) \
            and not (q.get("content-desc") or q.get("text")):
        ctl = q  # the key's own unlabelled wrapper (M5 WP6 P3: ⌘Z's, clipped by ⋯, read wrong without this)
    elif n.get("clickable") != "true":
        while p in parent:
            p = parent[p]
            # A disabled key's wrapper loses clickable (no onClick) but keeps enabled="false" (M5 WP6 verify-self).
            if p.tag == "node" and (p.get("clickable") == "true" or p.get("enabled") == "false") and inside(box(p), box(n)):
                ctl = p
                break
    text = n.get("text") or " ".join(t for t in (c.get("text") for c in n.iter("node") if c is not n) if t)
    text = " ".join(text.split())  # one node, one line: the scroll strip's caption holds line breaks (M5 WP7)
    b = box(n) or (0, 0, 0, 0)
    state = "enabled" if ctl.get("enabled") == "true" else "disabled"
    print(f"{rid or '-'}\t{desc or '-'}\t{text or '-'}\t{state}\t{(b[0] + b[2]) // 2} {(b[1] + b[3]) // 2}")
