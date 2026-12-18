#!/usr/bin/env python3
"""M5 WP1: a mutual-TLS 1.3 echo listener on the Mac, for the phone's link probe.

    python3 -I probes/m5wp1/tls-echo.py --bind <one address> --port <p> --dir <run dir> \
        --client-pem <phone cert.pem> [--client-pem <another>] [--ready-file <f>]

- Binds to the one address given and refuses a wildcard or empty one (M5 rule: never 0.0.0.0), exit 2.
- Its own throwaway server key + certificate are made by `openssl` in <run dir> on first use (gitignored
  probes/m5wp1/run-*/). The certificate's SHA-256 (the pin the phone gets by intent extra) goes to
  <run dir>/server.sha256 and is never printed.
- The client must present a certificate: only the given phone certificates are trusted, and the presented one
  must match one of them by exact SHA-256 as well.
- Each accepted line gets `{"ok":true}` back. Stdout carries events and counts only, never the peer address.
"""

import argparse
import hashlib
import ipaddress
import os
import signal
import socket
import ssl
import subprocess
import sys


def die(msg, code=2):
    print(f"tls-echo: {msg}", file=sys.stderr)
    sys.exit(code)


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


def server_cert(run_dir):
    key, crt, pin = (os.path.join(run_dir, n) for n in ("server.key", "server.crt", "server.sha256"))
    if not (os.path.exists(key) and os.path.exists(crt)):
        os.makedirs(run_dir, exist_ok=True)
        r = subprocess.run(
            ["openssl", "req", "-x509", "-newkey", "ec", "-pkeyopt", "ec_paramgen_curve:prime256v1",
             "-nodes", "-keyout", key, "-out", crt, "-days", "30", "-subj", "/CN=claudesk-link-probe"],
            capture_output=True,
        )
        if r.returncode != 0:
            die("openssl failed to make the server certificate")
        os.chmod(key, 0o600)
    with open(crt) as f:
        der = ssl.PEM_cert_to_DER_cert(f.read())
    with open(pin, "w") as f:
        f.write(hashlib.sha256(der).hexdigest() + "\n")
    return crt, key


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--bind")
    ap.add_argument("--port", type=int, required=True)
    ap.add_argument("--dir", required=True)
    ap.add_argument("--client-pem", action="append", default=[])
    ap.add_argument("--ready-file")
    a = ap.parse_args()

    ip = one_address(a.bind)
    if not a.client_pem:
        die("give at least one --client-pem")
    pins = set()
    for p in a.client_pem:
        try:
            with open(p) as f:
                pins.add(hashlib.sha256(ssl.PEM_cert_to_DER_cert(f.read())).hexdigest())
        except (OSError, ValueError):
            die("unreadable --client-pem")

    crt, key = server_cert(a.dir)
    ctx = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
    ctx.minimum_version = ssl.TLSVersion.TLSv1_3
    ctx.load_cert_chain(crt, key)
    ctx.verify_mode = ssl.CERT_REQUIRED
    for p in a.client_pem:
        ctx.load_verify_locations(cafile=p)
    # The phone's certificate is a self-signed leaf with no CA extensions: trust it as an anchor by itself.
    ctx.verify_flags |= ssl.VERIFY_X509_PARTIAL_CHAIN

    fam = socket.AF_INET6 if ip.version == 6 else socket.AF_INET
    srv = socket.socket(fam, socket.SOCK_STREAM)
    srv.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
    try:
        srv.bind((str(ip), a.port))
    except OSError as e:
        die(f"bind failed ({e.__class__.__name__}, errno {e.errno})")
    srv.listen(8)
    print(f"listening family=ipv{ip.version} pins={len(pins)}", flush=True)
    if a.ready_file:
        with open(a.ready_file, "w") as f:
            f.write("ready\n")

    signal.signal(signal.SIGTERM, lambda *_: sys.exit(0))
    accepted = refused = echoed = 0
    while True:
        conn, _peer = srv.accept()  # the peer address is never printed
        conn.settimeout(15)
        try:
            s = ctx.wrap_socket(conn, server_side=True)
        except (ssl.SSLError, OSError) as e:
            refused += 1
            reason = getattr(e, "reason", None) or e.__class__.__name__
            print(f"conn refused reason={reason} refused={refused}", flush=True)
            conn.close()
            continue
        try:
            der = s.getpeercert(binary_form=True)
            if der is None or hashlib.sha256(der).hexdigest() not in pins:
                refused += 1
                print(f"conn refused reason=not_pinned refused={refused}", flush=True)
                continue
            accepted += 1
            n = 0
            with s.makefile("rwb") as f:  # closed with the socket: no fd left behind per connection
                for line in f:
                    n += 1
                    echoed += 1
                    f.write(b'{"ok":true}\n')
                    f.flush()
            print(f"conn ok lines={n} accepted={accepted} echoed={echoed}", flush=True)
        except (ssl.SSLError, OSError) as e:
            reason = getattr(e, "reason", None) or e.__class__.__name__
            print(f"conn error reason={reason}", flush=True)
        finally:
            try:
                s.close()
            except OSError:
                pass


if __name__ == "__main__":
    main()
