#!/usr/bin/env python3
"""M5 WP1: who adds each permission to a merged manifest, from AGP's merger blame report.

    python3 -I probes/m5wp1/manifest-sources.py app/build/outputs/logs/manifest-merger-probe-report.txt

Prints one line per requested permission: `<permission> <- <source>[, <source>…]`, where a source is the
library coordinate (`group:artifact:version`) or `app/src/<set>` for our own manifests. Exit 0; 2 on bad input.
A permission our manifest strips (`tools:node="remove"`, e.g. USE_FINGERPRINT) prints as `[removed: …]`.
A `CAMERA` line in the output is the thing WP1 checks for.
"""
import re
import sys


def main():
    if len(sys.argv) != 2:
        print("usage: manifest-sources.py <manifest-merger-*-report.txt>", file=sys.stderr)
        return 2
    try:
        lines = open(sys.argv[1], encoding="utf-8").read().splitlines()
    except OSError as e:
        print(f"manifest-sources: {e.__class__.__name__}", file=sys.stderr)
        return 2
    perms = {}
    removed = set()
    cur = None
    for line in lines:
        m = re.match(r"^uses-permission(?:-sdk-23)?#(\S+)", line)
        if m:
            cur = m.group(1)
            perms.setdefault(cur, [])
            continue
        if line and not line[0].isspace() and not line.startswith(("ADDED", "MERGED", "INJECTED", "REJECTED")):
            cur = None
            continue
        if cur and line.startswith("REJECTED"):
            removed.add(cur)  # our manifest's tools:node="remove" rejected a library's request
            continue
        if cur and re.match(r"^\s*(ADDED|MERGED) from", line):
            lib = re.search(r"from \[([^\]]+)\]", line)
            if lib:
                src = lib.group(1)
            else:
                s = re.search(r"/app/src/([^/]+)/AndroidManifest\.xml", line)
                src = f"app/src/{s.group(1)}" if s else "other"
            if src not in perms[cur]:
                perms[cur].append(src)
    for p in sorted(perms):
        if p in removed:
            print(f"{p} [removed: tools:node=remove]")
        else:
            print(f"{p} <- {', '.join(perms[p])}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
