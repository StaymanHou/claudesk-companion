# shellcheck shell=bash
# Sourced by the M5 link drivers (probes/m5wp1/drive-link.sh, then WP3+): the M5 rule "no addresses, device
# names, fingerprints or pairing codes in logs", checked on a run's saved files. bash 3.2-safe.
#
#   link_hygiene [--allow-empty] <file>...    # exit 0 clean; 1 a leak or a missing/empty file
#
# Each file must exist and, unless --allow-empty comes before it, be non-empty: an absence check that passes on
# a file that was never written proves nothing (M5 WP1 review). A leak is reported by file name and kind only,
# never by printing the match. Kinds:
#   ipv4    a dotted quad (10.1.2.3)
#   ipv6    a compressed literal with hex beside "::" (fe80::1, fd7a:115c::5) or a full 8-group one; a clock time
#           (10:00:00) never matches
#   local   a Bonjour/mDNS host name (<name>.local)
#   hex64   a 64-hex-digit string (a SHA-256 fingerprint)
LINK_HYGIENE_RE_IPV4='([0-9]{1,3}\.){3}[0-9]{1,3}'
LINK_HYGIENE_RE_IPV6='[0-9a-fA-F]{1,4}::|::[0-9a-fA-F]{1,4}|([0-9a-fA-F]{1,4}:){7}[0-9a-fA-F]{1,4}'
LINK_HYGIENE_RE_LOCAL='[A-Za-z0-9-]+\.local([^A-Za-z0-9_-]|$)'
LINK_HYGIENE_RE_HEX64='[0-9a-fA-F]{64}'

link_hygiene() {
  local allow_empty=0 bad=0 f kind re
  for f in "$@"; do
    if [[ "$f" == --allow-empty ]]; then allow_empty=1; continue; fi
    if [[ ! -f "$f" ]]; then
      echo "HYGIENE: $(basename "$f") is missing" >&2; bad=1; allow_empty=0; continue
    fi
    if [[ ! -s "$f" && $allow_empty -eq 0 ]]; then
      echo "HYGIENE: $(basename "$f") is empty" >&2; bad=1; continue
    fi
    allow_empty=0
    for kind in ipv4 ipv6 local hex64; do
      case "$kind" in
        ipv4) re="$LINK_HYGIENE_RE_IPV4" ;;
        ipv6) re="$LINK_HYGIENE_RE_IPV6" ;;
        local) re="$LINK_HYGIENE_RE_LOCAL" ;;
        hex64) re="$LINK_HYGIENE_RE_HEX64" ;;
      esac
      if grep -E "$re" "$f" >/dev/null 2>&1; then
        echo "HYGIENE: $(basename "$f") contains an address or fingerprint ($kind)" >&2; bad=1
      fi
    done
  done
  return $bad
}
