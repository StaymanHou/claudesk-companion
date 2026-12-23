"""The Dictate key's face in a `uiautomator dump`, for probes/m5wp8/drive-dictation-link.sh (M4 WP5).

    python3 -I face.py <ui.xml> <package>
        Prints the texts on the Dictate/Send key (the node described "Dictate" and every text node inside its
        bounds), top to bottom, one per line: the title, the body (partial or untyped words) if any, the detail.
        Exit 1 if there is no Dictate node, 2 for bad usage.

The body may hold recognized text: the driver only tests it for presence and never writes it to a file it keeps.
"""

import re
import sys
import xml.etree.ElementTree as ET

B = re.compile(r"\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]")


def box(n):
    m = B.match(n.get("bounds") or "")
    return tuple(int(x) for x in m.groups()) if m else None


def face(path, pkg):
    nodes = [n for n in ET.parse(path).getroot().iter("node") if n.get("package") == pkg]
    key = next((n for n in nodes if n.get("content-desc") == "Dictate"), None)
    if key is None:
        return None
    kx1, ky1, kx2, ky2 = box(key)
    texts = []
    for n in nodes:
        t = n.get("text") or ""
        b = box(n)
        if t and b and b[0] >= kx1 and b[1] >= ky1 and b[2] <= kx2 and b[3] <= ky2:
            texts.append((b[1], b[0], t))
    return [t for _, _, t in sorted(texts)]


def main(argv):
    if len(argv) != 3:
        print(__doc__.strip().splitlines()[2].strip(), file=sys.stderr)
        return 2
    lines = face(argv[1], argv[2])
    if lines is None:
        return 1
    for t in lines:
        print(t)
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
