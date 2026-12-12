"""Count the windows of one package that carry FLAG_SECURE, from `adb shell dumpsys window` on stdin.

    adb shell dumpsys window </dev/null | python3 -I secure_windows.py <package>

A window counts when its block header ("Window #N Window{… u0 <package>/…}" or "…u0 <package>}") names the
package exactly (so com.claudesk.companion never matches com.claudesk.companion.debug's windows, nor the
other way round) and its attributes carry SECURE in fl=. Prints the count. Self-test:
probes/m3wp3/test-drive-sheet.sh.
"""
import re
import sys

pkg = sys.argv[1]
blocks = re.split(r"\n\s*Window #\d+ ", "\n" + sys.stdin.read())
n = 0
for b in blocks:
    head = b.split("\n", 1)[0]
    if not re.search(r"u0 " + re.escape(pkg) + r"([/}]|$)", head):
        continue
    if re.search(r"\bfl=[^\n]*\bSECURE\b", b):
        n += 1
print(n)
