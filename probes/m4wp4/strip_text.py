"""UI-dump lookups for probes/m4wp4/drive-textrun.sh (self-test: probes/m4wp4/test-drive-textrun.sh).

    python3 -I strip_text.py <ui.xml> <package> progress <total>    the n of the strip's "Typing the prompt — n/<total>"
                                                                   line (a text of <package>); exit 1 if none

Exit 2 for an unknown mode.
"""
import re, sys
import xml.etree.ElementTree as ET

path, pkg, mode = sys.argv[1:4]
if mode != "progress":
    sys.exit(2)
total = sys.argv[4]
try:
    root = ET.parse(path).getroot()
except ET.ParseError:
    sys.exit(1)
line = re.compile(r"^Typing the prompt — (\d+)/" + re.escape(total) + r"$")
for n in root.iter("node"):
    if n.get("package") != pkg:
        continue
    m = line.match(n.get("text") or "")
    if m:
        print(m.group(1))
        sys.exit(0)
sys.exit(1)
