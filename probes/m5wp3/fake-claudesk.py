#!/usr/bin/env python3
"""M5 WP3: a stand-in Claudesk listener that speaks the companion link's protocol v1 as Claudesk adopted it (its M21:
our arch.md "Protocol v1 (as adopted by Claudesk M21)", and Claudesk's own arch/companion-link.md §D–§F, read-only).
It lets the phone side (WP4–WP8) be verified by the agent with no Claudesk build, no Mac focus and no typing on the Mac.

    python3 -I probes/m5wp3/fake-claudesk.py --bind <one address> [--bind <a second one>] --port <p> --dir <run dir> \\
        [--pins <dir>] [--fixture <json>] [--identity dev|prod] [--lan <host:port>] \\
        [--ping-interval 10] [--ping-timeout 25] [--fault <f>]... [--ready-file <f>] \\
        [--pair [--lan-only] [--code-ttl 120] [--pair-wait 10] [--confirm stdin|yes|no] [--qr-terminal]]

- Binds the one address given (the Mac's tailnet address, or its LAN address while at home) and refuses a wildcard,
  an empty value or a host name: exit 2. A second --bind (M5 WP4) adds a second listener on another named address
  with the same key and pins, as Claudesk runs its tailnet and Wi-Fi listeners; logs name it `listener=2`. There is no default port, so it never shadows Claudesk's own (47823 prod,
  47824 dev) by accident.
- Mutual TLS 1.3 only. Its throwaway server key (P-256, self-signed) lives in <run dir>; its SHA-256 (the phone's pin)
  goes to <run dir>/server.sha256 and is never printed. Clients must present a certificate whose SHA-256 matches a
  P-256 certificate in the pins dir (default <run dir>/pins/*.pem); a pin that isn't P-256 is skipped.
- Protocol: one JSON object per line with a `type`; a line over 64 KiB closes the connection. On connect: `hello`,
  `workspaces`, `focus`. Requests are answered strictly in arrival order with `result {req_id, ok, error?}`, where
  `error` is `{code, message}`. Limits: `keys` ≤ 64 entries, text tokens ≤ 8 characters; `deliver_text` ≤ 16 KiB of
  UTF-8 bytes; `scroll.lines` clamped to ±500. `unpair` answers, closes, removes the pin and replaces the server key.
- Each workspace has a key target (`terminal` by default; `focus_workspace` sets `terminal`, `deliver_text` sets
  `prompt`), and `focus.panel` reports the center-stage one's (or `picker` / `other`).
- A fixture (JSON) gives the starting workspaces and a timeline of changes, played from the first hello: `open`,
  `close`, `reorder`, `rename`, `status`, `commands`, `focus`, `picker`, and `restart` (Claudesk quits and comes
  back: every connection drops and the ids are renumbered from ws-1, in reverse order, so a stale id names another
  workspace or none).
- Faults: `drop-after=N` (close after N received lines), `no-pong` (never answer a ping and send none),
  `version=N` (hello.protocol N), `reject=<type>:<code>` (that request answered ok:false with that code),
  `rotate-key` (a new server key at start: a phone pinned to the old one fails the handshake), `reset-before-hello`
  (M5 WP5: a TCP RST right after the TLS handshake, before `hello`, as a Claudesk dying mid-hello), `crash=<type>`
  (that request's handler raises, as a bug would: answered `internal`, the connection lives on; self-test only),
  `slow=<s>` (M5 WP6: every request is answered <s> seconds late, one at a time, as Claudesk's serial queue with a slow
  webview; lines behind it wait, as at Claudesk),
  `scroll-room=N` (M5 WP7: each panel starts at its top with N lines below it; a scroll that moves nothing is answered
  `surface_absent` "Nothing to scroll in that direction.", as Claudesk's `panelScroll.ts` does; default: no end).
  `remote-session=<on|slow|failed|silent|late|bad-id|waiting>[:<s>]` (M6 WP2): how `run_command remote_session` ends for
  a workspace whose fixture lists it. `waiting` is refused with `waiting_for_answer`; the others are accepted at once and
  then push `remote_session` <s> seconds later (`slow` 4, `late` 28: past the phone's 25 s limit), except `silent`.
  A comma list gives one outcome per request, the last one repeating. Default: `on`, at once. The ID is made up, or the first line of --session-id-file for a real open; it is never logged.
  A malformed request of any shape gets a `result` (`bad_request`, or `internal` for a handler bug), never silence.
- `--text-out <file>` (M5 WP8; off by default): appends every delivered text to <file> (mode 600), to score a dictated
  fixture. For our own TTS audio only; the logs still carry byte counts alone.
- `--one-connection` (M5 WP6; not a fault): Claudesk's own rule, §B "One phone, one live connection. A new authenticated
  connection replaces the old one": a new authenticated connection closes every older one, `conn closed
  reason=replaced_by_new_connection`.
- Pairing (`--pair`, Claudesk §D): one 128-bit code (Crockford base32), live for --code-ttl seconds. The QR
  `claudesk-companion://pair?v=1&ts=<bind host:port>[&lan=<--lan>]&fp=<server sha256>&code=<code>` goes to
  <run dir>/qr.png and <run dir>/payload.uri (both mode 600), never to stdout (`--qr-terminal` draws it on the terminal,
  for a human run). `--lan-only` (M5 WP6, Claudesk M21 WP5: a trusted network with Tailscale down) writes a Wi-Fi-only
  QR, `…?v=1&lan=<bind host:port>&fp=…&code=…` with no `ts=`, and `hello.lan` = the bound address: bind the Mac's Wi-Fi
  address for it (the phone needs `ACCESS_LOCAL_NETWORK`). While the code is live, an unpinned P-256 client certificate passes the handshake (key possession
  is still proven) and the connection may only send `pair {req_id, code, phone_label}` within --pair-wait seconds;
  anything else, or nothing, closes it. Any attempt spends the code. A wrong code closes with no result; the right
  one asks for the Confirm (a `y`/`n` line on stdin, or --confirm yes|no for agent runs). Confirm → the phone's
  certificate replaces any older pin (one phone ↔ one Claudesk), `result ok`, and the same connection carries on with
  `hello` + `workspaces` + `focus`. Decline, or the code running out → `pairing_declined`, closed. Python's ssl has no
  verify callback, so the accept-any check is installed on the context with libssl's SSL_CTX_set_verify through
  ctypes; pairing mode refuses to start if a self-check of that pointer fails. (The pointer is read at an offset in
  CPython's object layout: on another layout, e.g. a debug or free-threaded build, the self-check more likely
  crashes than refuses. Accepted for a probe tool.)
- Typical use by the phone-side drivers (WP4–WP8), on the Mac's tailnet address, with a gitignored run dir:
      ts=/Applications/Tailscale.app/Contents/MacOS/Tailscale
      python3 -I probes/m5wp3/fake-claudesk.py --bind "$("$ts" ip -4 | head -1)" --port 47830 \\
          --dir probes/m5wp3/run-<date> --fixture probes/m5wp3/fixtures/day.json --pair --confirm yes
  then hand the phone <run dir>/payload.uri (a debug extra in place of the scan; WP5) or show qr.png for a real
  scan, and read <run dir>/requests.jsonl for what the phone sent. Once paired, restart without --pair: the pin in
  <run dir>/pins/ keeps the phone authenticated. Never 47823/47824 (Claudesk's own ports).
- Logs (stdout and <run dir>/requests.jsonl) carry message types, request ids, ok/code, counts and byte sizes only:
  never an address, a fingerprint, a pairing code or delivered text.
"""

import argparse
import ctypes
import glob
import hashlib
import hmac
import ipaddress
import json
import os
import secrets
import select
import signal
import socket
import ssl
import struct
import subprocess
import sys
import threading
import time

PROTOCOL = 1
CLAUDESK_VERSION = "0.0.0-stand-in"
MAX_LINE = 64 * 1024
MAX_KEYS = 64
MAX_TOKEN = 8
MAX_TEXT = 16 * 1024
SCROLL_CLAMP = 500
NAMED_KEYS = {"up", "down", "left", "right", "enter", "esc", "tab", "backspace"}
# The first two are every workspace's default; a fixture lists the others. show_docs: Claudesk 959ca2c (a Docs tab).
# remote_session: M6, Claudesk's spec of 2026-12-24 (its push carries the req_id it answers).
COMMANDS = ("clear", "session_restore", "show_docs", "remote_session")
# --fault remote-session=<outcome>[:<seconds>] → the push's default delay.
REMOTE_OUTCOMES = {"on": 0.0, "slow": 4.0, "failed": 1.0, "silent": 0.0, "late": 28.0, "bad-id": 0.0, "waiting": 0.0}
REMOTE_ID = "session_StandIn0000000001"
STATES = {"idle", "running", "awaiting_input", "background_work", "unknown"}
PICKER_ACTIONS = {"up", "down", "enter", "cancel"}
ERROR_CODES = {"unknown_workspace", "surface_absent", "too_large", "bad_request", "timeout",
               "pairing_declined", "not_in_pairing_mode", "internal", "waiting_for_answer"}
MESSAGES = {
    "unknown_workspace": "That workspace isn't open in Claudesk.",
    "surface_absent": "That isn't available in this workspace right now.",
    "too_large": "Too much at once.",
    "bad_request": "Claudesk didn't understand that request.",
    "timeout": "Claudesk didn't answer in time.",
    "internal": "Something went wrong in Claudesk.",
    "waiting_for_answer": "The session is waiting for an answer. Answer it first.",
}

_out_lock = threading.Lock()
HERE = os.path.dirname(os.path.abspath(__file__))
CROCKFORD = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"


class AcceptAny:
    """Pairing mode's verifier: libssl's own SSL_CTX_set_verify with a callback that accepts any chain. OpenSSL still
    checks the client's CertificateVerify signature, so the client proves it holds the key (Claudesk §D). The
    SSL_CTX* is read from the SSLContext object; a self-check reads the verify mode Python set back through it."""

    _CB = ctypes.CFUNCTYPE(ctypes.c_int, ctypes.c_int, ctypes.c_void_p)

    def __init__(self):
        self.lib = ctypes.CDLL(self._loaded_libssl())
        self.lib.SSL_CTX_set_verify.argtypes = [ctypes.c_void_p, ctypes.c_int, self._CB]
        self.lib.SSL_CTX_set_verify.restype = None
        self.lib.SSL_CTX_get_verify_mode.argtypes = [ctypes.c_void_p]
        self.lib.SSL_CTX_get_verify_mode.restype = ctypes.c_int
        self.cb = self._CB(lambda ok, store: 1)  # kept alive for the process
        for mode, want in ((ssl.CERT_NONE, 0), (ssl.CERT_REQUIRED, 3), (ssl.CERT_OPTIONAL, 1)):
            c = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
            c.verify_mode = mode
            if self.lib.SSL_CTX_get_verify_mode(self._ptr(c)) != want:
                raise RuntimeError("the SSL_CTX pointer self-check failed")

    @staticmethod
    def _loaded_libssl():
        """The libssl image the ssl module actually loaded (dyld's image list), not whichever one dlsym finds first."""
        dyld = ctypes.CDLL(None)
        dyld._dyld_image_count.restype = ctypes.c_uint32
        dyld._dyld_get_image_name.restype = ctypes.c_char_p
        dyld._dyld_get_image_name.argtypes = [ctypes.c_uint32]
        names = [dyld._dyld_get_image_name(i).decode() for i in range(dyld._dyld_image_count())]
        hits = []
        for n in names:
            if not os.path.basename(n).startswith("libssl"):
                continue
            try:
                lib = ctypes.CDLL(n)
                lib.OpenSSL_version.restype = ctypes.c_char_p
                lib.OpenSSL_version.argtypes = [ctypes.c_int]
                if lib.OpenSSL_version(0).decode() == ssl.OPENSSL_VERSION:  # the one the ssl module was built on
                    hits.append(n)
            except (OSError, AttributeError):
                continue
        if len(hits) != 1:
            raise RuntimeError(f"expected one libssl matching {ssl.OPENSSL_VERSION!r}, found {len(hits)}")
        return hits[0]

    @staticmethod
    def _ptr(ctx):
        return ctypes.c_void_p.from_address(id(ctx) + 2 * ctypes.sizeof(ctypes.c_void_p)).value

    def install(self, ctx):
        # SSL_VERIFY_PEER | SSL_VERIFY_FAIL_IF_NO_PEER_CERT: a certificate is still required, any chain accepted.
        self.lib.SSL_CTX_set_verify(self._ptr(ctx), 3, self.cb)
        return ctx


def crockford_code(bits=128):
    n = secrets.randbits(bits)
    return "".join(CROCKFORD[(n >> (5 * i)) & 31] for i in reversed(range((bits + 4) // 5)))


def die(msg, code=2):
    print(f"fake-claudesk: {msg}", file=sys.stderr, flush=True)
    sys.exit(code)


def say(msg):
    """Stdout event line: types, counts and reasons only (the M5 log rule)."""
    with _out_lock:
        print(msg, flush=True)


def one_address(s):
    """A single literal IP address that isn't the unspecified (wildcard) one."""
    if s is None or not s.strip() or s.strip() == "*":
        die("refusing an empty or wildcard --bind: give one named address")
    try:
        ip = ipaddress.ip_address(s.strip())
    except ValueError:
        die("--bind must be a literal IP address")
    if ip.is_unspecified:
        die("refusing to bind a wildcard address (0.0.0.0 / ::)")
    return ip


def is_p256(pem_or_der, der=False):
    args = ["openssl", "x509", "-noout", "-text"] + (["-inform", "der"] if der else [])
    r = subprocess.run(args, input=pem_or_der, capture_output=True)
    if r.returncode != 0:  # not a verdict on the key: name it, or it reads as "not a P-256 certificate"
        say(f"openssl x509 failed rc={r.returncode}")
    return r.returncode == 0 and b"prime256v1" in r.stdout and b"id-ecPublicKey" in r.stdout


class KeyStore:
    """The server key + certificate, and the pinned phone certificates."""

    def __init__(self, run_dir, pins_dir):
        self.dir = run_dir
        self.pins_dir = pins_dir
        self.key, self.crt, self.pin = (os.path.join(run_dir, n) for n in ("server.key", "server.crt", "server.sha256"))
        self._cache = {}  # path -> (mtime, sha or None)
        self.lock = threading.Lock()
        os.makedirs(run_dir, exist_ok=True)
        os.makedirs(pins_dir, exist_ok=True)

    def ensure(self):
        if not (os.path.exists(self.key) and os.path.exists(self.crt)):
            self._generate()
        self._write_pin()

    def rotate(self):
        with self.lock:
            for p in (self.key, self.crt):
                if os.path.exists(p):
                    os.remove(p)
            self._generate()
            self._write_pin()

    def _generate(self):
        r = subprocess.run(
            ["openssl", "req", "-x509", "-newkey", "ec", "-pkeyopt", "ec_paramgen_curve:prime256v1", "-nodes",
             "-keyout", self.key, "-out", self.crt, "-days", "30", "-subj", "/CN=claudesk-stand-in"],
            capture_output=True)
        if r.returncode != 0:
            die("openssl failed to make the server certificate")
        os.chmod(self.key, 0o600)

    def _write_pin(self):
        with open(self.crt) as f:
            der = ssl.PEM_cert_to_DER_cert(f.read())
        with open(self.pin, "w") as f:
            f.write(hashlib.sha256(der).hexdigest() + "\n")

    def pins(self):
        """{sha256: path} for the P-256 certificates in the pins dir (others skipped, once, with a count)."""
        out = {}
        for p in sorted(glob.glob(os.path.join(self.pins_dir, "*.pem"))):
            try:
                mt = os.path.getmtime(p)
            except OSError:
                continue
            hit = self._cache.get(p)
            if hit is None or hit[0] != mt:
                try:
                    with open(p, "rb") as f:
                        pem = f.read()
                    der = ssl.PEM_cert_to_DER_cert(pem.decode())
                    sha = hashlib.sha256(der).hexdigest() if is_p256(pem) else None
                except (OSError, ValueError, UnicodeDecodeError):
                    sha = None
                if sha is None:
                    say("pin skipped reason=not_p256_certificate")
                self._cache[p] = (mt, sha)
                hit = self._cache[p]
            if hit[1]:
                out[hit[1]] = p
        return out

    def add_pin(self, der):
        sha = hashlib.sha256(der).hexdigest()
        path = os.path.join(self.pins_dir, f"phone-{sha[:12]}.pem")
        with open(path, "w") as f:
            f.write(ssl.DER_cert_to_PEM_cert(der))
        return sha

    def remove_pin(self, sha):
        for s, p in self.pins().items():
            if s == sha:
                os.remove(p)
                self._cache.pop(p, None)

    def context(self):
        """A fresh strict server context: TLS 1.3 only, the current key, the current pins as the only anchors."""
        ctx = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
        ctx.minimum_version = ssl.TLSVersion.TLSv1_3
        with self.lock:
            ctx.load_cert_chain(self.crt, self.key)
        ctx.verify_mode = ssl.CERT_REQUIRED
        for p in self.pins().values():
            ctx.load_verify_locations(cafile=p)
        # A pinned phone certificate is a self-signed leaf: trust it as an anchor by itself.
        ctx.verify_flags |= ssl.VERIFY_X509_PARTIAL_CHAIN
        return ctx


class World:
    """Claudesk's side of the snapshot: the workspaces (filmstrip order), the center stage and the picker."""

    def __init__(self, fixture):
        self.lock = threading.RLock()
        self.ws = []  # dicts: name, workspace_id, display_state, remote, agent, commands
        self.next_id = 1
        self.key_target = {}
        self.center = None
        self.claudesk_active = True
        self.picker_open = False
        self.panel_override = None
        for w in fixture.get("workspaces", []):
            self._open(w)
        f = fixture.get("focus", {})
        if f.get("center"):
            self.center = self._id_of(f["center"])
        elif self.ws:
            self.center = self.ws[0]["workspace_id"]
        self.claudesk_active = bool(f.get("claudesk_active", True))

    def _open(self, w):
        wid = f"ws-{self.next_id}"
        self.next_id += 1
        self.ws.append({
            "name": w["name"], "workspace_id": wid, "display_state": w.get("display_state", "idle"),
            "remote": bool(w.get("remote", False)), "agent": w.get("agent", "claude"),
            "commands": [c for c in COMMANDS if c in w.get("commands", COMMANDS[:2])],
        })
        self.key_target[wid] = "terminal"
        return wid

    def _id_of(self, name):
        for w in self.ws:
            if w["name"] == name:
                return w["workspace_id"]
        raise KeyError(name)

    def by_id(self, wid):
        for w in self.ws:
            if w["workspace_id"] == wid:
                return w
        return None

    def workspaces_msg(self):
        with self.lock:
            # slot is 1-9 as Cmd-Shift-digit addresses the tile, null from the 10th tile on (Claudesk M21 WP3 as built).
            items = [{"slot": i + 1 if i < 9 else None, **{k: w[k] for k in
                                         ("workspace_id", "name", "display_state", "remote", "agent", "commands")}}
                     for i, w in enumerate(self.ws)]
        return {"type": "workspaces", "items": items}

    def focus_msg(self):
        with self.lock:
            if self.picker_open:
                panel = "picker"
            elif self.panel_override:
                panel = self.panel_override
            elif self.center and self.by_id(self.center):
                panel = self.key_target.get(self.center, "terminal")
            else:
                panel = "other"
            m = {"type": "focus", "claudesk_active": self.claudesk_active, "panel": panel}
            if self.center and self.by_id(self.center):
                m["workspace_id"] = self.center
        return m

    # --- timeline ops (fixture) ---
    def apply(self, op):
        """Applies one timeline op; returns the message types to broadcast (or 'restart')."""
        with self.lock:
            kind = op["op"]
            if kind == "open":
                self._open(op)
                return ["workspaces"]
            if kind == "close":
                wid = self._id_of(op["name"])
                self.ws = [w for w in self.ws if w["workspace_id"] != wid]
                self.key_target.pop(wid, None)
                if self.center == wid:
                    self.center = self.ws[0]["workspace_id"] if self.ws else None
                return ["workspaces", "focus"]
            if kind == "reorder":
                order = {n: i for i, n in enumerate(op["order"])}
                self.ws.sort(key=lambda w: order.get(w["name"], len(order)))
                return ["workspaces"]
            if kind == "rename":
                self.by_id(self._id_of(op["name"]))["name"] = op["to"]
                return ["workspaces"]
            if kind == "status":
                w = self.by_id(self._id_of(op["name"]))
                w["display_state"] = op["display_state"]
                return [("status", w["workspace_id"], op.get("link"))]
            if kind == "commands":
                self.by_id(self._id_of(op["name"]))["commands"] = [c for c in COMMANDS if c in op["commands"]]
                return ["workspaces"]
            if kind == "focus":
                if "center" in op:
                    self.center = self._id_of(op["center"]) if op["center"] else None
                if "claudesk_active" in op:
                    self.claudesk_active = bool(op["claudesk_active"])
                self.panel_override = op.get("panel_override")
                return ["focus"]
            if kind == "picker":
                self.picker_open = bool(op["open"])
                return ["focus"]
            if kind == "restart":
                # A new launch: ids reset to ws-1, and the workspaces reopen in another order (reverse here), so an
                # id kept from before names a different workspace or none.
                self.ws.reverse()
                self.next_id = 1
                self.key_target = {}
                for w in self.ws:
                    w["workspace_id"] = f"ws-{self.next_id}"
                    self.next_id += 1
                    self.key_target[w["workspace_id"]] = "terminal"
                self.center = self.ws[0]["workspace_id"] if self.ws else None
                self.picker_open = False
                self.panel_override = None
                return "restart"
            raise ValueError(f"unknown fixture op {kind}")


class Err(Exception):
    def __init__(self, code, message=None):
        super().__init__(code)
        self.code = code
        self.message = MESSAGES.get(code, "") if message is None else message


class Server:
    def __init__(self, a):
        self.a = a
        self.keys = KeyStore(a.dir, a.pins or os.path.join(a.dir, "pins"))
        fixture = {}
        if a.fixture:
            with open(a.fixture) as f:
                fixture = json.load(f)
        self.timeline = fixture.get("timeline", [])
        self.text_out = a.text_out
        if self.text_out:
            os.close(os.open(self.text_out, os.O_WRONLY | os.O_CREAT | os.O_TRUNC, 0o600))
        self.world = World(fixture)
        self.conns = set()
        self.conns_lock = threading.Lock()
        self.timeline_started = threading.Event()
        self.reqlog_lock = threading.Lock()
        self.reqlog = os.path.join(a.dir, "requests.jsonl")
        self.pair_lock = threading.Lock()
        self.pair_code = None
        self.pair_expires = 0.0
        self.accept_any = None
        self.faults = {"drop_after": None, "no_pong": False, "version": PROTOCOL, "reject": {}, "rotate_key": False,
                       "reset_before_hello": False,
                       "crash": set(), "slow": 0.0, "scroll_room": None, "remote": [("on", 0.0)]}
        self.session_id = REMOTE_ID
        if a.session_id_file:
            with open(a.session_id_file) as f:
                self.session_id = f.readline().strip()
        self.scroll_at = {}  # (workspace, panel) → lines from the top, with scroll-room
        for f in a.fault:
            if f.startswith("drop-after="):
                self.faults["drop_after"] = int(f.split("=", 1)[1])
            elif f == "no-pong":
                self.faults["no_pong"] = True
            elif f.startswith("version="):
                self.faults["version"] = int(f.split("=", 1)[1])
            elif f.startswith("reject="):
                t, _, code = f.split("=", 1)[1].partition(":")
                if code not in ERROR_CODES:
                    die(f"--fault reject: unknown error code (one of {sorted(ERROR_CODES)})")
                self.faults["reject"][t] = code
            elif f == "rotate-key":
                self.faults["rotate_key"] = True
            elif f == "reset-before-hello":
                self.faults["reset_before_hello"] = True
            elif f.startswith("crash="):
                self.faults["crash"].add(f.split("=", 1)[1])
            elif f.startswith("slow="):
                self.faults["slow"] = float(f.split("=", 1)[1])
            elif f.startswith("scroll-room="):
                self.faults["scroll_room"] = int(f.split("=", 1)[1])
            elif f.startswith("remote-session="):
                self.faults["remote"] = []
                for one in f.split("=", 1)[1].split(","):
                    how, _, secs = one.partition(":")
                    if how not in REMOTE_OUTCOMES:
                        die(f"--fault remote-session: unknown outcome (one of {sorted(REMOTE_OUTCOMES)})")
                    self.faults["remote"].append((how, float(secs) if secs else REMOTE_OUTCOMES[how]))
            else:
                die("unknown --fault (drop-after=N, no-pong, version=N, reject=<type>:<code>, rotate-key, reset-before-hello, "
                    "crash=<type>, slow=<s>, scroll-room=N, remote-session=<outcome>[:<s>])")

    # --- logging ---
    def log_request(self, **rec):
        with self.reqlog_lock, open(self.reqlog, "a") as f:
            f.write(json.dumps(rec, ensure_ascii=True) + "\n")

    # --- broadcast ---
    def broadcast(self, what):
        with self.conns_lock:
            conns = [c for c in self.conns if c.authed]
        for item in what:
            if item == "workspaces":
                m = self.world.workspaces_msg()
            elif item == "focus":
                m = self.world.focus_msg()
            else:
                _, wid, link = item
                w = self.world.by_id(wid)
                if w is None:
                    continue
                m = {"type": "status", "workspace_id": wid, "display_state": w["display_state"]}
                if link:
                    m["link"] = link
            for c in conns:
                c.send(m)

    def run_timeline(self):
        self.timeline_started.wait()
        t0 = time.monotonic()
        for op in self.timeline:
            delay = op.get("at_ms", 0) / 1000 - (time.monotonic() - t0)
            if delay > 0:
                time.sleep(delay)
            r = self.world.apply(op)
            say(f"timeline op={op['op']}")
            if r == "restart":
                with self.conns_lock:
                    conns = list(self.conns)
                for c in conns:
                    c.close("claudesk_restart")
            else:
                self.broadcast(r)

    # --- requests ---
    def handle(self, conn, msg, nbytes):
        """One request → its result (strictly one at a time per connection)."""
        t = msg.get("type") if isinstance(msg, dict) else None
        req_id = msg.get("req_id") if isinstance(msg, dict) else None
        rec = {"type": t if isinstance(t, str) else None, "req_id": req_id if isinstance(req_id, (str, int)) else None,
               "bytes": nbytes, "listener": conn.listener}
        if t == "ping":
            rec.update(ok=True)
            self.log_request(**rec)
            if not self.faults["no_pong"]:
                conn.send({"type": "pong", **({"req_id": req_id} if req_id is not None else {})})
            return
        if t == "pong":
            return
        if self.faults["slow"] > 0:
            time.sleep(self.faults["slow"])  # on the reader thread: later lines wait, as in Claudesk's serial queue
        after = None
        try:
            if t == "pair":
                raise Err("not_in_pairing_mode")
            if not isinstance(t, str) or t not in {
                    "activate", "focus_workspace", "deliver_text", "send_prompt", "run_command", "scroll", "keys",
                    "new_workspace", "picker", "unpair"}:
                raise Err("bad_request")
            if not isinstance(req_id, (str, int)):
                raise Err("bad_request")
            if t in self.faults["reject"]:
                raise Err(self.faults["reject"][t])
            if t in self.faults["crash"]:
                raise RuntimeError("fault: crash")  # a stand-in for a handler bug (self-test only)
            after = self.dispatch(conn, t, msg, rec)
            rec["ok"] = True
            conn.send({"type": "result", "req_id": req_id, "ok": True})
        except Err as e:
            rec.update(ok=False, code=e.code)
            conn.send({"type": "result", "req_id": req_id, "ok": False,
                       "error": {"code": e.code, "message": e.message}})
        except Exception as e:  # noqa: BLE001 — a handler bug answers `internal`; the reader thread must live on
            after = None
            rec.update(ok=False, code="internal", exc=e.__class__.__name__)  # the type only: no message, no path
            conn.send({"type": "result", "req_id": req_id, "ok": False,
                       "error": {"code": "internal", "message": MESSAGES["internal"]}})
        self.log_request(**rec)
        say(f"req type={rec['type']} ok={str(rec['ok']).lower()}" + (f" code={rec['code']}" if "code" in rec else ""))
        if after:
            after()

    def ws_of(self, msg):
        wid = msg.get("workspace_id")
        if not isinstance(wid, str):
            raise Err("bad_request")
        w = self.world.by_id(wid)
        if w is None:
            raise Err("unknown_workspace")
        return w

    def remote_session(self, conn, wid, req_id):
        """Refuses, or returns what runs after the `ok`: the one push, on time, to the connection that asked."""
        left = self.faults["remote"]
        how, secs = left.pop(0) if len(left) > 1 else left[0]
        if how == "waiting":
            raise Err("waiting_for_answer")
        m = {"type": "remote_session", "req_id": req_id, "workspace_id": wid}
        if how == "failed":
            m.update(state="failed", message="Remote Control didn't connect.")
        else:
            m.update(state="on", session_id="not/a session" if how == "bad-id" else self.session_id)

        def push():
            conn.send(m)
            say(f"push type=remote_session outcome={how}")

        def after():
            if how == "silent":
                say("push type=remote_session outcome=silent (none sent)")
            elif secs <= 0:
                push()
            else:
                t = threading.Timer(secs, push)
                t.daemon = True
                t.start()
        return after

    def dispatch(self, conn, t, msg, rec):
        world = self.world
        changed = []
        with world.lock:
            if t == "activate":
                world.claudesk_active = True
                changed = ["focus"]
            elif t == "focus_workspace":
                w = self.ws_of(msg)
                world.center = w["workspace_id"]
                world.key_target[w["workspace_id"]] = "terminal"
                world.claudesk_active = True
                world.picker_open = False
                world.panel_override = None
                rec["ws"] = w["workspace_id"]
                changed = ["focus"]
            elif t == "deliver_text":
                w = self.ws_of(msg)
                text = msg.get("text")
                if not isinstance(text, str):
                    raise Err("bad_request")
                n = len(text.encode("utf-8"))
                rec.update(ws=w["workspace_id"], text_bytes=n)
                if n > MAX_TEXT:
                    raise Err("too_large")
                if self.text_out:
                    # M5 WP8: only on request, for scoring our own TTS fixture; never in the logs above.
                    with open(self.text_out, "a", encoding="utf-8") as f:
                        f.write(text)
                if n:
                    world.key_target[w["workspace_id"]] = "prompt"
                    if world.center == w["workspace_id"]:
                        changed = ["focus"]
            elif t == "send_prompt":
                rec["ws"] = self.ws_of(msg)["workspace_id"]
            elif t == "run_command":
                w = self.ws_of(msg)
                cmd = msg.get("command")
                rec.update(ws=w["workspace_id"], command=cmd if cmd in COMMANDS else None)
                if cmd not in COMMANDS:
                    raise Err("bad_request")
                if cmd not in w["commands"]:
                    raise Err("surface_absent")
                if cmd == "remote_session":
                    return self.remote_session(conn, w["workspace_id"], msg.get("req_id"))
            elif t == "scroll":
                w = self.ws_of(msg)
                panel, lines = msg.get("panel"), msg.get("lines")
                if panel not in ("left", "right") or not isinstance(lines, int) or isinstance(lines, bool):
                    raise Err("bad_request")
                rec.update(ws=w["workspace_id"], panel=panel, lines=max(-SCROLL_CLAMP, min(SCROLL_CLAMP, lines)),
                           clamped=abs(lines) > SCROLL_CLAMP)
                room = self.faults["scroll_room"]
                if room is not None:
                    at = self.scroll_at.get((w["workspace_id"], panel), 0)
                    to = max(0, min(room, at + rec["lines"]))
                    if to == at:
                        raise Err("surface_absent", "Nothing to scroll in that direction.")
                    self.scroll_at[(w["workspace_id"], panel)] = to
            elif t == "keys":
                w = self.ws_of(msg)
                keys = msg.get("keys")
                if not isinstance(keys, list) or not keys:
                    raise Err("bad_request")
                rec.update(ws=w["workspace_id"], n=len(keys), target=world.key_target.get(w["workspace_id"]))
                if len(keys) > MAX_KEYS:
                    raise Err("too_large")
                for k in keys:
                    if not isinstance(k, str) or not k:
                        raise Err("bad_request")
                    if k not in NAMED_KEYS and len(k) > MAX_TOKEN:
                        raise Err("too_large")
                # M5 WP6: the keys themselves, for the phone's drivers: a named key or one character as is; a longer
                # token only by its length (a phrase key's words are delivered text, never logged).
                rec["keys"] = [k if k in NAMED_KEYS or len(k) <= 1 else f"<{len(k)}>" for k in keys]
            elif t == "new_workspace":
                world.picker_open = True
                changed = ["focus"]
            elif t == "picker":
                action = msg.get("action")
                if not isinstance(action, str) or action not in PICKER_ACTIONS:
                    raise Err("bad_request")
                if not world.picker_open:
                    raise Err("surface_absent")
                rec["action"] = action
                if action == "cancel":
                    world.picker_open = False
                    changed = ["focus"]
                elif action == "enter":
                    world.picker_open = False
                    wid = world._open({"name": f"picked-{world.next_id}"})
                    world.center = wid
                    changed = ["workspaces", "focus"]
            elif t == "unpair":
                sha = conn.cert_sha

                def after():
                    conn.close("unpaired")
                    if sha:
                        self.keys.remove_pin(sha)
                    self.keys.rotate()
                    say("unpaired: pin removed, server key replaced")
                return after
        if changed:
            return lambda: self.broadcast(changed)
        return None

    # --- connections ---
    def serve(self):
        """One listener per --bind (at most two, like Claudesk's tailnet + Wi-Fi listeners), one key and pin set for
        both. Listener N is the Nth --bind; it is logged as `listener=N`, never as its address."""
        ips = [one_address(b) for b in self.a.bind]
        self.keys.ensure()
        if self.faults["rotate_key"]:
            self.keys.rotate()
            say("fault: server key rotated at start")
        srvs = []
        for ip in ips:
            fam = socket.AF_INET6 if ip.version == 6 else socket.AF_INET
            srv = socket.socket(fam, socket.SOCK_STREAM)
            srv.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
            if fam == socket.AF_INET6:
                srv.setsockopt(socket.IPPROTO_IPV6, socket.IPV6_V6ONLY, 1)
            try:
                srv.bind((str(ip), self.a.port))
            except OSError as e:
                die(f"bind failed ({e.__class__.__name__}, errno {e.errno})")
            srv.listen(8)
            srvs.append(srv)
        if self.a.pair:
            self.open_pairing(ips[0])
        fams = ",".join(f"ipv{ip.version}" for ip in ips)
        say(f"listening listeners={len(srvs)} family={fams} pins={len(self.keys.pins())} identity={self.a.identity} "
            f"workspaces={len(self.world.ws)} timeline={len(self.timeline)}")
        threading.Thread(target=self.run_timeline, daemon=True).start()
        for n, srv in enumerate(srvs[1:], start=2):
            threading.Thread(target=self.accept_loop, args=(srv, n), daemon=True).start()
        if self.a.ready_file:
            with open(self.a.ready_file, "w") as f:
                f.write("ready\n")
        self.accept_loop(srvs[0], 1)

    def accept_loop(self, srv, listener):
        while True:
            sock, _peer = srv.accept()  # the peer address is never logged
            threading.Thread(target=self.connection, args=(sock, listener), daemon=True).start()

    def pairing_live(self):
        with self.pair_lock:
            return self.pair_code is not None and time.monotonic() < self.pair_expires

    def connection(self, sock, listener=1):
        sock.settimeout(15)
        pairing = self.pairing_live()
        try:
            ctx = self.keys.context()
            if pairing:
                self.accept_any.install(ctx)
            tls = ctx.wrap_socket(sock, server_side=True)
        except (ssl.SSLError, OSError) as e:
            say(f"conn refused reason={getattr(e, 'reason', None) or e.__class__.__name__}")
            try:
                sock.close()
            except OSError:
                pass
            return
        der = tls.getpeercert(binary_form=True)
        sha = hashlib.sha256(der).hexdigest() if der else None
        if sha is not None and sha not in self.keys.pins() and pairing and self.pairing_live():
            if not is_p256(der, der=True):
                say("conn refused reason=not_p256_certificate")
                tls.close()
                return
            self.pairing_connection(Conn(self, tls, sha, listener), der)
            return
        if sha is None or sha not in self.keys.pins():
            say("conn refused reason=not_pinned")
            tls.close()
            return
        conn = Conn(self, tls, sha, listener)
        conn.start_session()
        say(f"conn open authenticated listener={listener} conns={len(self.conns)}")
        conn.read_loop()


    # --- pairing (Claudesk §D) ---
    def open_pairing(self, ip):
        try:
            self.accept_any = AcceptAny()
        except (OSError, AttributeError, RuntimeError) as e:
            die(f"pairing mode unavailable: {e.__class__.__name__} (the libssl verify hook didn't pass its self-check)")
        code = crockford_code()
        host = f"[{ip}]" if ip.version == 6 else str(ip)
        with open(self.keys.pin) as f:
            fp = f.read().strip()
        if self.a.lan_only:
            uri = f"claudesk-companion://pair?v=1&lan={host}:{self.a.port}"  # a Wi-Fi-only code: no ts=
        else:
            uri = f"claudesk-companion://pair?v=1&ts={host}:{self.a.port}"
        if self.a.lan and not self.a.lan_only:
            uri += f"&lan={self.a.lan}"
        uri += f"&fp={fp}&code={code}"
        payload = os.path.join(self.a.dir, "payload.uri")
        fd = os.open(payload, os.O_WRONLY | os.O_CREAT | os.O_TRUNC, 0o600)
        with os.fdopen(fd, "w") as f:
            f.write(uri + "\n")
        png = os.path.join(self.a.dir, "qr.png")
        r = subprocess.run(["swift", os.path.join(HERE, "qr.swift"), "render", payload, png], capture_output=True)
        if r.returncode != 0:
            die("couldn't render the QR (swift + CoreImage)")
        os.chmod(png, 0o600)  # the PNG carries the same code as payload.uri
        if self.a.qr_terminal:
            m = subprocess.run(["swift", os.path.join(HERE, "qr.swift"), "matrix", payload],
                               capture_output=True, text=True)
            rows = m.stdout.split()
            if len(rows) % 2:
                rows.append("0" * len(rows[0]))
            # Two module rows per text line; dark modules print as the terminal's background on a light block.
            glyph = {("0", "0"): "\u2588", ("1", "1"): " ", ("1", "0"): "\u2584", ("0", "1"): "\u2580"}
            border = "\u2588" * (len(rows[0]) + 4)
            lines = [border] + ["\u2588\u2588" + "".join(glyph[(a, b)] for a, b in zip(rows[i], rows[i + 1]))
                                + "\u2588\u2588" for i in range(0, len(rows), 2)] + [border]
            with _out_lock:
                print("\n".join(lines), flush=True)
        with self.pair_lock:
            self.pair_code = code
            self.pair_expires = time.monotonic() + self.a.code_ttl
        say(f"pairing open code_ttl={int(self.a.code_ttl)}s qr=qr.png payload=payload.uri confirm={self.a.confirm}")

    def spend_code(self):
        with self.pair_lock:
            code, live = self.pair_code, time.monotonic() < self.pair_expires
            self.pair_code = None
        return code, live

    def pairing_connection(self, conn, der):
        """Only `pair` within --pair-wait; any attempt spends the code; a wrong one closes with no result."""
        say("conn open pairing")
        line, rest = conn.read_line(self.a.pair_wait)
        if line is None:
            conn.close("pairing_no_pair")
            return
        try:
            msg = json.loads(line.decode("utf-8"))
        except (UnicodeDecodeError, json.JSONDecodeError):
            msg = None
        if not isinstance(msg, dict) or msg.get("type") != "pair":
            conn.close("pairing_not_pair")
            return
        req_id = msg.get("req_id")
        code, live = self.spend_code()
        given = msg.get("code")
        rec = {"type": "pair", "req_id": req_id if isinstance(req_id, (str, int)) else None, "bytes": len(line),
               "listener": conn.listener}
        if code is None or not isinstance(given, str) or not hmac.compare_digest(given.encode(), code.encode()):
            rec.update(ok=False, code="wrong_code_closed")
            self.log_request(**rec)
            conn.close("pairing_wrong_code")
            say("pairing: a pairing attempt failed; restart the stand-in with --pair for a new code")
            return
        label = msg.get("phone_label")
        label_len = len(label) if isinstance(label, str) else 0
        ok = live and self.confirm(label_len)
        if not ok:
            rec.update(ok=False, code="pairing_declined")
            self.log_request(**rec)
            conn.send({"type": "result", "req_id": req_id, "ok": False,
                       "error": {"code": "pairing_declined", "message": "Pairing was declined on the Mac."}})
            conn.close("pairing_declined")
            return
        # One phone ↔ one Claudesk: the new pin replaces any older one, and an older phone is disconnected.
        for old in list(self.keys.pins()):
            self.keys.remove_pin(old)
        with self.conns_lock:
            olds = [c for c in self.conns if c.authed]
        for c in olds:
            c.close("replaced_by_new_pairing")
        self.keys.add_pin(der)
        rec.update(ok=True)
        self.log_request(**rec)
        conn.send({"type": "result", "req_id": req_id, "ok": True})
        say("pairing: confirmed, phone pinned; the connection carries on authenticated")
        conn.start_session()
        conn.read_loop(rest)

    def confirm(self, label_len):
        mode = self.a.confirm
        if mode in ("yes", "no"):
            return mode == "yes"
        remaining = max(0.0, self.pair_expires - time.monotonic())
        say(f"Pair this phone? (its label has {label_len} characters) [y/n]")
        r, _, _ = select.select([sys.stdin], [], [], remaining)
        if not r:
            say("pairing: no answer before the code ran out")
            return False
        return sys.stdin.readline().strip().lower() in ("y", "yes")


class Conn:
    def __init__(self, server, tls, cert_sha, listener=1):
        self.s = server
        self.tls = tls
        self.cert_sha = cert_sha
        self.listener = listener
        self.authed = False
        self.wlock = threading.Lock()
        self.closed = threading.Event()
        self.last_rx = time.monotonic()
        self.lines = 0

    def send(self, m):
        with self.wlock:
            failed = self._send_locked(m)
        if failed:
            self.close("send_failed")

    def _send_locked(self, m):
        """Write one line; the caller holds wlock. Returns True when the write failed (close after releasing it)."""
        if self.closed.is_set():
            return False
        try:
            self.tls.sendall((json.dumps(m, ensure_ascii=False, separators=(",", ":")) + "\n").encode("utf-8"))
        except OSError:
            return True
        return False

    def close(self, reason):
        if self.closed.is_set():
            return
        self.closed.set()
        with self.s.conns_lock:
            self.s.conns.discard(self)
        try:
            self.tls.shutdown(socket.SHUT_RDWR)
        except OSError:
            pass
        try:
            self.tls.close()
        except OSError:
            pass
        say(f"conn closed reason={reason} lines={self.lines} listener={self.listener}")

    def reset(self, reason):
        """Close with a TCP RST (SO_LINGER 0, no TLS close_notify): a Claudesk that died mid-hello, as a phone sees it."""
        self.closed.set()
        try:
            self.tls.setsockopt(socket.SOL_SOCKET, socket.SO_LINGER, struct.pack("ii", 1, 0))
        except OSError:
            pass
        try:
            self.tls.close()  # SSLSocket.close() sends no close_notify; with linger 0 the kernel sends a RST
        except OSError:
            pass
        say(f"conn reset reason={reason} lines={self.lines} listener={self.listener}")

    def start_session(self):
        """Join the broadcast set and send hello → workspaces → focus as one unit (hello first is a protocol rule).
        wlock is held from before the join until focus is written, so a timeline broadcast that already sees this
        connection waits behind the session lines; the snapshot is built after the join, so a change applied before
        a broadcast that missed this connection is already in it. Nothing is lost, nothing precedes hello."""
        if self.s.faults["reset_before_hello"]:
            self.reset("fault_reset_before_hello")
            return
        hello = {"type": "hello", "protocol": self.s.faults["version"], "claudesk_version": CLAUDESK_VERSION,
                 "identity": self.s.a.identity}
        if self.s.a.lan:
            hello["lan"] = self.s.a.lan
        failed = False
        olds = []
        with self.wlock:
            self.authed = True
            with self.s.conns_lock:
                if self.s.a.one_connection:
                    olds = [c for c in self.s.conns if c.authed and c is not self]
                self.s.conns.add(self)
            with self.s.world.lock:  # one consistent snapshot (RLock: the msg builders take it too)
                snap = (self.s.world.workspaces_msg(), self.s.world.focus_msg())
            for m in (hello, *snap):
                failed = failed or self._send_locked(m)
        # --one-connection (M5 WP6, Claudesk §B): "One phone, one live connection. A new authenticated connection
        # replaces the old one."
        for c in olds:
            c.close("replaced_by_new_connection")
        if failed:
            self.close("send_failed")
        self.s.timeline_started.set()
        threading.Thread(target=self.heartbeat, daemon=True).start()

    def heartbeat(self):
        interval, timeout = self.s.a.ping_interval, self.s.a.ping_timeout
        next_ping = time.monotonic() + interval
        while not self.closed.wait(0.2):
            now = time.monotonic()
            if now - self.last_rx > timeout:
                self.close("silent")
                return
            if now >= next_ping and not self.s.faults["no_pong"]:
                self.send({"type": "ping"})
                next_ping = now + interval

    def read_line(self, secs):
        """One line within secs (the pairing connection's first message); returns (line, leftover) or (None, b"")."""
        deadline = time.monotonic() + secs
        buf = b""
        while b"\n" not in buf:
            left = deadline - time.monotonic()
            if left <= 0 or len(buf) > MAX_LINE:
                return None, b""
            try:
                self.tls.settimeout(left)
                chunk = self.tls.recv(16384)
            except (socket.timeout, TimeoutError, ssl.SSLError, OSError):
                return None, b""
            if not chunk:
                return None, b""
            buf += chunk
        line, rest = buf.split(b"\n", 1)
        self.last_rx = time.monotonic()
        self.lines += 1
        return line, rest

    def read_loop(self, initial=b""):
        if self.closed.is_set():  # hello/snapshot already failed: the phone hung up right after the handshake
            return
        try:
            self.tls.settimeout(0.5)
        except OSError:
            self.close("peer_gone")
            return
        buf = initial
        while not self.closed.is_set():
            if b"\n" in buf:
                chunk = b""
            else:
                try:
                    chunk = self.tls.recv(16384)
                except (socket.timeout, TimeoutError):
                    continue
                except (ssl.SSLError, OSError):
                    self.close("read_error")
                    return
                if not chunk:
                    self.close("eof")
                    return
            buf += chunk
            while b"\n" in buf:
                line, buf = buf.split(b"\n", 1)
                if len(line) > MAX_LINE:
                    self.close("line_too_long")
                    return
                self.last_rx = time.monotonic()
                self.lines += 1
                if not line.strip():
                    continue
                try:
                    msg = json.loads(line.decode("utf-8"))
                except (UnicodeDecodeError, json.JSONDecodeError):
                    msg = None
                if not isinstance(msg, dict):
                    self.s.log_request(type=None, req_id=None, bytes=len(line), listener=self.listener, ok=False,
                                       code="bad_request")
                    self.send({"type": "result", "req_id": None, "ok": False,
                               "error": {"code": "bad_request", "message": MESSAGES["bad_request"]}})
                    say("req type=None ok=false code=bad_request")
                else:
                    self.s.handle(self, msg, len(line))
                d = self.s.faults["drop_after"]
                if d is not None and self.lines >= d:
                    self.close("fault_drop_after")
                    return
                if self.closed.is_set():
                    return
            if len(buf) > MAX_LINE:
                self.close("line_too_long")
                return


def _main_thread_error(exc_type, exc, tb):
    """The main thread's twin of threading.excepthook: one line, the type only, exit 1 (no traceback, no path)."""
    if issubclass(exc_type, KeyboardInterrupt):
        os._exit(130)
    print(f"fake-claudesk: error type={exc_type.__name__}", file=sys.stderr, flush=True)
    os._exit(1)


def main():
    sys.excepthook = _main_thread_error
    ap = argparse.ArgumentParser(description="Stand-in Claudesk listener (M5 WP3)")
    ap.add_argument("--bind", action="append", default=[])
    ap.add_argument("--port", type=int)
    ap.add_argument("--dir", required=True)
    ap.add_argument("--pins")
    ap.add_argument("--fixture")
    ap.add_argument("--identity", choices=("dev", "prod"), default="dev")
    ap.add_argument("--lan")
    ap.add_argument("--ping-interval", type=float, default=10.0)
    ap.add_argument("--ping-timeout", type=float, default=25.0)
    ap.add_argument("--fault", action="append", default=[])
    ap.add_argument("--ready-file")
    ap.add_argument("--pair", action="store_true")
    ap.add_argument("--lan-only", action="store_true")
    ap.add_argument("--one-connection", action="store_true")
    ap.add_argument("--text-out")
    ap.add_argument("--session-id-file")
    ap.add_argument("--code-ttl", type=float, default=120.0)
    ap.add_argument("--pair-wait", type=float, default=10.0)
    ap.add_argument("--confirm", choices=("stdin", "yes", "no"), default="stdin")
    ap.add_argument("--qr-terminal", action="store_true")
    a = ap.parse_args()
    if not a.bind:
        die("refusing an empty or wildcard --bind: give one named address")
    if len(a.bind) > 2:
        die("at most two --bind addresses (the tailnet and the Wi-Fi listener)")
    for b in a.bind:
        one_address(b)
    if len({str(ipaddress.ip_address(b.strip())) for b in a.bind}) != len(a.bind):
        die("the two --bind addresses must differ")
    if a.port is None:
        die("give --port (there is no default, so Claudesk's own 47823/47824 are never shadowed)")
    if a.lan_only:
        if not a.pair or len(a.bind) != 1 or a.lan:
            die("--lan-only needs --pair and one --bind (the Wi-Fi address), and no --lan")
        ip = ipaddress.ip_address(a.bind[0].strip())
        a.lan = f"[{ip}]:{a.port}" if ip.version == 6 else f"{ip}:{a.port}"  # hello.lan = the one listener
    signal.signal(signal.SIGTERM, lambda *_: os._exit(0))
    # A thread that dies anyway logs one line, never a traceback: those carry file paths (the account name).
    threading.excepthook = lambda h: say(f"thread error type={h.exc_type.__name__}")
    Server(a).serve()


if __name__ == "__main__":
    main()
