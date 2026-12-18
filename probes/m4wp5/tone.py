"""M4 WP9: the Dictate key's colour by state, read on the phone. No text is read or printed.

    python3 -I tone.py tag <ui.xml> <pkg>          the key's tone tag (its resource-id, e.g. dictate:listening)
    python3 -I tone.py px <ui.xml> <pkg> <bmp>     "R G B" of the key's fill, sampled inside its left edge
    python3 -I tone.py dist "<r g b>" "<r g b>"    summed |dR|+|dG|+|dB| of two samples

The app exports the Dictate key's test tag as its resource-id (`testTagsAsResourceId`), because a uiautomator
dump has no state-description attribute. The key is found by its content-desc "Dictate". The pixel sample is
taken 30 px inside the key's left edge at its vertical centre: past the 2 dp border, clear of the centred text
and of the swipe fill (which rises from the bottom only during a drag). The screenshot must be a BMP (the
driver converts `screencap -p` with `sips`); 24- and 32-bit, bottom-up or top-down, are read.
Exit 0 on success, 1 when the key (or its tag) isn't found, 2 on usage.
"""

import struct
import sys
import xml.etree.ElementTree as ET

BOUNDS = "bounds"


PARENTS = {}


def key(path, pkg):
    root = ET.parse(path).getroot()
    PARENTS.clear()
    PARENTS.update({c: p for p in root.iter() for c in p})
    for n in root.iter("node"):
        if n.get("package") == pkg and n.get("content-desc") == "Dictate":
            return n
    return None


def box(n):
    b = n.get(BOUNDS, "").replace("][", ",").strip("[]").split(",")
    return tuple(int(v) for v in b)


def tag(n):
    # Compose puts the test tag on a wrapper node with the key's own bounds, one level up (seen on the Pixel,
    # 2026-12-17); the key node, its children and same-bounds ancestors are all searched.
    nodes = list(n.iter("node"))
    p = PARENTS.get(n)
    while p is not None and p.get(BOUNDS) == n.get(BOUNDS):
        nodes.append(p)
        p = PARENTS.get(p)
    for c in nodes:
        if c.get("resource-id", "").startswith("dictate:"):
            return c.get("resource-id")
    return None


def bmp_pixel(path, x, y):
    with open(path, "rb") as f:
        data = f.read()
    if data[:2] != b"BM":
        raise ValueError("not a BMP")
    offset = struct.unpack_from("<I", data, 10)[0]
    width, height = struct.unpack_from("<ii", data, 18)
    bpp = struct.unpack_from("<H", data, 28)[0]
    if bpp not in (24, 32):
        raise ValueError(f"unsupported {bpp} bpp")
    row = ((width * bpp + 31) // 32) * 4
    yy = height - 1 - y if height > 0 else y
    i = offset + yy * row + x * (bpp // 8)
    b, g, r = data[i], data[i + 1], data[i + 2]
    return r, g, b


def main(argv):
    if len(argv) >= 4 and argv[1] == "tag":
        n = key(argv[2], argv[3])
        t = tag(n) if n is not None else None
        if t is None:
            return 1
        print(t)
        return 0
    if len(argv) == 5 and argv[1] == "px":
        n = key(argv[2], argv[3])
        if n is None:
            return 1
        x1, y1, x2, y2 = box(n)
        r, g, b = bmp_pixel(argv[4], x1 + 30, (y1 + y2) // 2)
        print(r, g, b)
        return 0
    if len(argv) == 4 and argv[1] == "dist":
        a = [int(v) for v in argv[2].split()]
        b = [int(v) for v in argv[3].split()]
        print(sum(abs(p - q) for p, q in zip(a, b)))
        return 0
    print(__doc__.strip().splitlines()[2].strip(), file=sys.stderr)
    return 2


if __name__ == "__main__":
    sys.exit(main(sys.argv))
