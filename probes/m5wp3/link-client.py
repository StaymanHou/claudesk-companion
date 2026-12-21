#!/usr/bin/env python3
"""M5 WP3: a scriptable phone stand-in for fake-claudesk.py (the self-test's and verify-self's client).

    python3 -I probes/m5wp3/link-client.py --port <p> [--host 127.0.0.1] --pin-file <server.sha256> \\
        [--cert <pem> --key <key>] [--tls12] [--no-auto-pong] < script
    python3 -I probes/m5wp3/link-client.py --payload <payload.uri> --pairing --cert <pem> --key <key> < script

With --payload, the host, port, pin (fp) and pairing code come from the pairing QR's URI, as the phone gets them.
With --pairing the client doesn't wait for a first message (a pairing connection is silent until `pair`).

Mutual TLS: it presents the given certificate (none without --cert) and accepts the server only if the SHA-256 of
its certificate equals the pin. It answers the server's `ping` with `pong` unless --no-auto-pong. The script is one
command per line (`#` comments):

    expect <type> [secs]          take the oldest unread message of that type (waiting up to secs, default 10);
                                  print `got <type> <compact json>`
    expect-where <type> <f>=<json>  as expect, but only a message whose field f equals the JSON value
    req <type> [<json object>]    send it with a fresh req_id, wait for its result; print `result <type> ok=… [code=…]`
    req-text <ws> <char> <count>  deliver_text of <char> × <count> to <ws> (sized payloads); print as `req`
    send <raw text>               send one raw line as-is (malformed input)
    sendbytes <n>                 send one line of <n> bytes ("x" × n)
    pair [<code>|-] [<label>]     send `pair` with the payload's code (or <code>), wait for its result or the close;
                                  print `result pair ok=… [code=…]` or `closed reason=… (no result)`
    pipeline <n> <json>…          send n requests back to back (each a json object; req_ids assigned), then print
                                  `order <type,type,…>` in the order their results arrived
    wait <secs>                   idle (still answering pings)
    expect-close [secs]           wait for the server to close; print `closed after=<s>`
    first <n> [secs]              wait until n messages have arrived on this connection; print `first <t1,t2,…>`, their
                                  types in arrival order (the stand-in's "hello first" rule)
    reconnect                     close and connect again (new handshake); messages still unread from the old
                                  connection are dropped, and its reader can't touch the new one
    close                         close our side

The first line printed is `connected` (handshake done and the pin matched) or `refused <reason>`; a closed
connection mid-script prints `closed reason=…` and exits 3. Exit: 0 ok, 2 usage, 3 closed/refused, 4 pin mismatch,
5 an expectation timed out. Prints message types and the server's JSON (names, ids, counts), never addresses.
"""

import argparse
import hashlib
import json
import queue
import socket
import ssl
import sys
import threading
import time


class Closed(Exception):
    pass


class Client:
    def __init__(self, a):
        self.a = a
        self.code = None
        if a.payload:
            from urllib.parse import parse_qs, urlsplit
            u = urlsplit(open(a.payload).read().strip())
            q = {k: v[0] for k, v in parse_qs(u.query).items()}
            hostport = q.get("ts") or q["lan"]  # a Wi-Fi-only code (Claudesk M21 WP5) has no ts=
            host, _, port = hostport.rpartition(":")
            a.host, a.port = host.strip("[]"), int(port)
            self.pin = q["fp"].lower()
            self.code = q["code"]
        else:
            self.pin = open(a.pin_file).read().strip().lower()
        self.n = 0
        self.connect()

    def connect(self):
        ctx = ssl.SSLContext(ssl.PROTOCOL_TLS_CLIENT)
        ctx.check_hostname = False
        ctx.verify_mode = ssl.CERT_NONE  # the server is checked by its pin below, not by a CA
        if self.a.tls12:
            ctx.maximum_version = ssl.TLSVersion.TLSv1_2
        else:
            ctx.minimum_version = ssl.TLSVersion.TLSv1_3
        if self.a.cert:
            ctx.load_cert_chain(self.a.cert, self.a.key)
        raw = socket.create_connection((self.a.host, self.a.port), timeout=10)
        try:
            self.tls = ctx.wrap_socket(raw)
        except (ssl.SSLError, OSError) as e:
            print(f"refused {getattr(e, 'reason', None) or e.__class__.__name__}", flush=True)
            sys.exit(3)
        der = self.tls.getpeercert(binary_form=True)
        if der is None or hashlib.sha256(der).hexdigest() != self.pin:
            print("pin mismatch", flush=True)
            sys.exit(4)
        self.tls.settimeout(None)  # the reader blocks; only the server (or our close) ends the stream
        self.pending = []  # messages read while waiting for another type, kept in order for later `expect`s
        self.q_front = []  # a reconnect starts clean: nothing left over from the old connection
        # Per-connection reader state (M5 WP4): each reader owns its socket and queue, and only the current
        # connection's reader may set closed_at / close_reason, so after a `reconnect` the old reader can't mark the
        # new connection closed or answer pings on it.
        self.gen = getattr(self, "gen", 0) + 1
        self.q = queue.Queue()
        self.closed_at = None
        self.close_reason = None
        self.arrived = []  # this connection's message types in arrival order (the `first` command)
        self.t0 = time.monotonic()
        self.wlock = threading.Lock()
        threading.Thread(target=self.reader, args=(self.tls, self.q, self.gen, self.arrived), daemon=True).start()
        if self.a.pairing:
            self.q_front = []
            print("connected pairing", flush=True)
            return
        # In TLS 1.3 the server's verdict on our certificate arrives with the first read: wait for the first message.
        first = self.next_msg(5)
        if first is None:
            print(f"refused {self.close_reason or 'no_message'}", flush=True)
            sys.exit(3)
        print("connected", flush=True)
        self.q_front = [first]

    def reader(self, tls, q, gen, arrived):
        buf = b""
        reason = None
        while True:
            try:
                chunk = tls.recv(65536)
            except ssl.SSLError as e:
                reason = getattr(e, "reason", None) or "ssl_error"
                break
            except OSError as e:
                reason = e.__class__.__name__
                break
            if not chunk:
                reason = "eof"
                break
            buf += chunk
            while b"\n" in buf:
                line, buf = buf.split(b"\n", 1)
                try:
                    m = json.loads(line)
                except json.JSONDecodeError:
                    continue
                arrived.append(m.get("type"))
                if m.get("type") == "ping" and not self.a.no_auto_pong and gen == self.gen:
                    self.send({"type": "pong"})
                q.put(m)
        if gen == self.gen:
            self.close_reason = reason
            self.closed_at = time.monotonic()
        q.put(None)

    def next_msg(self, secs):
        if getattr(self, "q_front", None):
            return self.q_front.pop(0)
        try:
            return self.q.get(timeout=secs)
        except queue.Empty:
            return "timeout"

    def send(self, m):
        data = (m if isinstance(m, str) else json.dumps(m, ensure_ascii=False, separators=(",", ":"))) + "\n"
        with self.wlock:
            try:
                self.tls.sendall(data.encode("utf-8"))
            except OSError:
                pass

    def expect(self, typ, secs, where=None):
        def hit(m):
            return m.get("type") == typ and (where is None or all(m.get(k) == v for k, v in where.items()))
        for i, m in enumerate(self.pending):
            if hit(m):
                return self.pending.pop(i)
        end = time.monotonic() + secs
        while True:
            m = self.next_msg(max(0.05, end - time.monotonic()))
            if m == "timeout":
                print(f"timeout waiting for {typ}", flush=True)
                sys.exit(5)
            if m is None:
                print(f"closed reason={self.close_reason}", flush=True)
                sys.exit(3)
            if hit(m):
                return m
            if m.get("type") != "ping":
                self.pending.append(m)

    def fresh_id(self):
        self.n += 1
        return f"r{self.n}"

    def req(self, typ, body):
        rid = self.fresh_id()
        self.send({"type": typ, "req_id": rid, **body})
        while True:
            m = self.expect("result", 10)
            if m.get("req_id") == rid:
                code = (m.get("error") or {}).get("code")
                print(f"result {typ} ok={str(m.get('ok')).lower()}" + (f" code={code}" if code else ""), flush=True)
                return

    def run(self, lines):
        for raw in lines:
            line = raw.strip()
            if not line or line.startswith("#"):
                continue
            cmd, _, rest = line.partition(" ")
            if cmd == "expect":
                parts = rest.split()
                m = self.expect(parts[0], float(parts[1]) if len(parts) > 1 else 10)
                print(f"got {parts[0]} {json.dumps(m, ensure_ascii=False, separators=(',', ':'), sort_keys=True)}",
                      flush=True)
            elif cmd == "expect-where":
                typ, cond = rest.split(" ", 1)
                k, _, v = cond.partition("=")
                m = self.expect(typ, 10, {k: json.loads(v)})
                print(f"got {typ} {json.dumps(m, ensure_ascii=False, separators=(',', ':'), sort_keys=True)}",
                      flush=True)
            elif cmd == "req":
                typ, _, body = rest.partition(" ")
                self.req(typ, json.loads(body) if body.strip() else {})
            elif cmd == "pair":
                parts = rest.split(maxsplit=1)
                code = parts[0] if parts and parts[0] != "-" else self.code
                label = parts[1] if len(parts) > 1 else "Pixel test"
                rid = self.fresh_id()
                self.send({"type": "pair", "req_id": rid, "code": code, "phone_label": label})
                end = time.monotonic() + 15
                while True:
                    m = self.next_msg(max(0.05, end - time.monotonic()))
                    if m == "timeout":
                        print("timeout waiting for the pair result", flush=True)
                        sys.exit(5)
                    if m is None:
                        print(f"closed reason={self.close_reason} (no result)", flush=True)
                        break
                    if m.get("type") == "result" and m.get("req_id") == rid:
                        c = (m.get("error") or {}).get("code")
                        print("result pair ok=" + str(m.get("ok")).lower() + (f" code={c}" if c else ""), flush=True)
                        break
                    if m.get("type") != "ping":
                        self.pending.append(m)
            elif cmd == "req-text":
                ws, ch, count = rest.split()
                self.req("deliver_text", {"workspace_id": ws, "text": ch * int(count)})
            elif cmd == "send":
                self.send(rest)
            elif cmd == "sendbytes":
                self.send("x" * int(rest))
            elif cmd == "pipeline":
                n_str, _, objs = rest.partition(" ")
                dec = json.JSONDecoder()
                items, i = [], 0
                while i < len(objs):
                    if objs[i].isspace():
                        i += 1
                        continue
                    o, i = dec.raw_decode(objs, i)
                    items.append(o)
                ids = {}
                for o in items[:int(n_str)]:
                    rid = self.fresh_id()
                    ids[rid] = o["type"]
                    self.send({**o, "req_id": rid})
                order = []
                while len(order) < len(ids):
                    m = self.expect("result", 10)
                    if m.get("req_id") in ids:
                        order.append(ids[m["req_id"]])
                print("order " + ",".join(order), flush=True)
            elif cmd == "wait":
                end = time.monotonic() + float(rest)
                while time.monotonic() < end:
                    if self.closed_at is not None:
                        break
                    time.sleep(0.05)
            elif cmd == "first":
                parts = rest.split()
                n, secs = int(parts[0]), float(parts[1]) if len(parts) > 1 else 10
                end = time.monotonic() + secs
                while len(self.arrived) < n and time.monotonic() < end:
                    time.sleep(0.01)
                if len(self.arrived) < n:
                    print("timeout waiting for messages", flush=True)
                    sys.exit(5)
                print("first " + ",".join(str(t) for t in self.arrived[:n]), flush=True)
            elif cmd == "expect-close":
                secs = float(rest) if rest else 10
                end = time.monotonic() + secs
                while self.closed_at is None and time.monotonic() < end:
                    time.sleep(0.05)
                if self.closed_at is None:
                    print("timeout waiting for close", flush=True)
                    sys.exit(5)
                print(f"closed after={self.closed_at - self.t0:.1f}", flush=True)
            elif cmd == "reconnect":
                try:
                    self.tls.close()
                except OSError:
                    pass
                self.connect()
            elif cmd == "close":
                self.tls.close()
            else:
                print(f"unknown script command: {cmd}", file=sys.stderr)
                sys.exit(2)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--host", default="127.0.0.1")
    ap.add_argument("--port", type=int)
    ap.add_argument("--pin-file")
    ap.add_argument("--payload")
    ap.add_argument("--pairing", action="store_true")
    ap.add_argument("--cert")
    ap.add_argument("--key")
    ap.add_argument("--tls12", action="store_true")
    ap.add_argument("--no-auto-pong", action="store_true")
    a = ap.parse_args()
    if not a.payload and (a.port is None or not a.pin_file):
        ap.error("give --port and --pin-file, or --payload")
    c = Client(a)
    c.run(sys.stdin.read().splitlines())


if __name__ == "__main__":
    main()
