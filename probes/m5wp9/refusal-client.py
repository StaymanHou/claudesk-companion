#!/usr/bin/env python3
"""M5 WP9: one unpaired client against a companion-link listener; prints what it got and exits by verdict.

    python3 -I refusal-client.py --host <addr> --port <p> (--pin-file <f> | --learn-pin <f>)
        [--cert <pem> --key <key>] [--tls12] [--wait 6]

The verdict rests on the application data received, not on the handshake: a TLS 1.3 client finishes its half before
the server has judged its certificate. Exit codes:
  0  refused: the listener ended the connection and sent no application data
  1  NOT refused: application data arrived, or the connection was still open after --wait seconds
  3  proves nothing: nothing answered on the port, or the server's certificate never came (TLS 1.3 cases)
  4  the server's certificate isn't the expected one
--learn-pin writes the fingerprint (mode 600) for the next cases to compare with. Never prints an address or fingerprint.
"""

import argparse
import hashlib
import hmac
import os
import socket
import ssl
import sys


def out(code, msg):
    print(msg)
    sys.exit(code)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--host", required=True)
    ap.add_argument("--port", type=int, required=True)
    pin = ap.add_mutually_exclusive_group(required=True)
    pin.add_argument("--pin-file")
    pin.add_argument("--learn-pin")
    ap.add_argument("--cert")
    ap.add_argument("--key")
    ap.add_argument("--tls12", action="store_true")
    ap.add_argument("--wait", type=float, default=6.0)
    a = ap.parse_args()

    ctx = ssl.SSLContext(ssl.PROTOCOL_TLS_CLIENT)
    ctx.check_hostname = False
    ctx.verify_mode = ssl.CERT_NONE  # the pin is compared below
    v = ssl.TLSVersion.TLSv1_2 if a.tls12 else ssl.TLSVersion.TLSv1_3
    ctx.minimum_version = ctx.maximum_version = v
    if a.cert:
        ctx.load_cert_chain(a.cert, a.key)

    try:
        raw = socket.create_connection((a.host, a.port), timeout=a.wait)
    except OSError as e:
        out(3, f"nothing answered on the port ({type(e).__name__})")
    raw.settimeout(a.wait)
    try:
        s = ctx.wrap_socket(raw)
    except TimeoutError:
        out(3, "the port accepted but never finished a TLS handshake")
    except (ssl.SSLError, OSError) as e:
        if a.tls12:
            out(0, "refused in the handshake")
        out(3, f"the handshake failed before the server's certificate came ({type(e).__name__})")

    der = s.getpeercert(True) or b""
    fp = hashlib.sha256(der).hexdigest()
    if a.learn_pin:
        fd = os.open(a.learn_pin, os.O_WRONLY | os.O_CREAT | os.O_TRUNC, 0o600)
        with os.fdopen(fd, "w") as f:
            f.write(fp + "\n")
    else:
        with open(a.pin_file) as f:
            want = f.read().strip()
        if not hmac.compare_digest(fp, want):
            out(4, "the server's certificate isn't the expected one")

    try:
        data = s.recv(65536)
    except TimeoutError:
        out(1, "NOT refused: the connection stayed open")
    except (ssl.SSLError, OSError) as e:
        out(0, f"refused, 0 bytes of application data ({getattr(e, 'reason', None) or type(e).__name__})")
    if data:
        out(1, f"NOT refused: {len(data)} bytes of application data arrived")
    out(0, "refused, 0 bytes of application data (closed)")


main()
