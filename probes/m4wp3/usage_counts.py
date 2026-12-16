"""The usage record's counts, for probes/m4wp3/drive-companion.sh `usage` (self-test: test-drive-companion.sh).

    python3 -I usage_counts.py sheet <ui.xml> <package>     the Usage sheet's rows ("Usage <name> <count>" nodes,
                                                           UsageSheet.usageRow) as "name count" lines, in dump order;
                                                           exit 1 if there are none
    python3 -I usage_counts.py store <settings.preferences_pb>
                                                           the `usage.<name>` ints of the DataStore file, decoded
                                                           (PreferenceMap: map<string, Value> = 1; Value.integer = 3),
                                                           as "name count" lines, sorted; exit 1 if the file won't parse
    python3 -I usage_counts.py diff <before> <after> <name>=<n>...
                                                           after = before + the given increments, every other name
                                                           unchanged and the name sets equal; prints what differs, exit 1

Exit 2 for bad usage.
"""
import re, sys
import xml.etree.ElementTree as ET

ROW = re.compile(r"^Usage (\S+) (\d+)$")


def sheet(path, pkg):
    rows = []
    for n in ET.parse(path).getroot().iter("node"):
        if n.get("package") != pkg:
            continue
        m = ROW.match(n.get("content-desc") or "")
        if m:
            rows.append((m[1], int(m[2])))
    if not rows:
        sys.exit(1)
    for name, c in rows:
        print(name, c)


def varint(b, i):
    v = s = 0
    while True:
        if i >= len(b):
            raise ValueError("truncated varint")
        x = b[i]; i += 1
        v |= (x & 0x7F) << s; s += 7
        if not x & 0x80:
            return v, i


def fields(b):  # (field number, wire type, value) of one protobuf message; value is an int or bytes
    i = 0
    while i < len(b):
        tag, i = varint(b, i)
        f, w = tag >> 3, tag & 7
        if w == 0:
            v, i = varint(b, i)
        elif w == 2:
            n, i = varint(b, i)
            if i + n > len(b):
                raise ValueError("truncated field")
            v, i = b[i:i + n], i + n
        elif w == 5:
            v, i = b[i:i + 4], i + 4
        elif w == 1:
            v, i = b[i:i + 8], i + 8
        else:
            raise ValueError(f"wire type {w}")
        yield f, w, v


def store(path):
    out = {}
    try:
        for f, w, entry in fields(open(path, "rb").read()):
            if f != 1 or w != 2:
                continue
            key, value = None, None
            for ef, ew, ev in fields(entry):
                if ef == 1 and ew == 2:
                    key = ev.decode()
                elif ef == 2 and ew == 2:
                    value = ev
            if key and key.startswith("usage.") and value is not None:
                for vf, vw, vv in fields(value):
                    if vf == 3 and vw == 0:
                        out[key[len("usage."):]] = vv
    except (ValueError, UnicodeDecodeError) as e:
        print(f"cannot parse {path}: {e}", file=sys.stderr); sys.exit(1)
    for name in sorted(out):
        print(name, out[name])


def read(path):
    d = {}
    for line in open(path):
        if line.strip():
            name, c = line.split()
            d[name] = int(c)
    return d


def diff(before, after, incs):
    a, b = read(before), read(after)
    want = dict(a)
    for spec in incs:
        name, n = spec.split("=")
        want[name] = want.get(name, 0) + int(n)
    bad = [f"{k}: want {want.get(k)}, got {b.get(k)}" for k in sorted(set(want) | set(b)) if want.get(k) != b.get(k)]
    for line in bad:
        print(line)
    sys.exit(1 if bad else 0)


mode = sys.argv[1] if len(sys.argv) > 1 else ""
if mode == "sheet" and len(sys.argv) == 4:
    sheet(sys.argv[2], sys.argv[3])
elif mode == "store" and len(sys.argv) == 3:
    store(sys.argv[2])
elif mode == "diff" and len(sys.argv) >= 4:
    diff(sys.argv[2], sys.argv[3], sys.argv[4:])
else:
    print(__doc__, file=sys.stderr); sys.exit(2)
