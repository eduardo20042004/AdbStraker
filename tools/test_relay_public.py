#!/usr/bin/env python3
"""E2e público do Relay v4: helper+ctrl falsos via TLS/wss no endereço REAL.
Valida server_proof ed25519, /devices com presença e pareamento binário.

Credenciais NUNCA ficam neste arquivo — exporte antes:

    export ADBSTRAKER_HOST="seu-relay.exemplo.tech"
    export ADBSTRAKER_TOKEN="astk_…"
    export ADBSTRAKER_PUBKEY_B64="…chave pública ed25519 do relay…"

    python3 tools/test_relay_public.py
"""
import base64, json, os, socket, ssl, struct, sys, time, urllib.request
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent.parent / "server"))
from relay_v4 import ed25519_verify

HOST = os.environ.get("ADBSTRAKER_HOST", "")
TOKEN = os.environ.get("ADBSTRAKER_TOKEN", "")
PUBKEY_B64 = os.environ.get("ADBSTRAKER_PUBKEY_B64", "")
assert HOST and TOKEN and PUBKEY_B64, \
    "exporte ADBSTRAKER_HOST, ADBSTRAKER_TOKEN e ADBSTRAKER_PUBKEY_B64 antes"
PUB = base64.b64decode(PUBKEY_B64)
DEVICE = os.environ.get("ADBSTRAKER_TEST_DEVICE", "e2e_publico")

def send_frame(s, opcode, payload):
    n = len(payload)
    if n < 126:
        head = bytes([0x80 | opcode, 0x80 | n])
    elif n < 65536:
        head = bytes([0x80 | opcode, 0x80 | 126]) + struct.pack(">H", n)
    else:
        head = bytes([0x80 | opcode, 0x80 | 127]) + struct.pack(">Q", n)
    mask = os.urandom(4)
    s.sendall(head + mask + bytes(b ^ mask[i % 4] for i, b in enumerate(payload)))

def recv_exact(s, n):
    buf = b""
    while len(buf) < n:
        c = s.recv(n - len(buf))
        if not c:
            raise EOFError
        buf += c
    return buf

def read_frame(s):
    h = recv_exact(s, 2)
    ln = h[1] & 0x7F
    if ln == 126:
        ln = struct.unpack(">H", recv_exact(s, 2))[0]
    elif ln == 127:
        ln = struct.unpack(">Q", recv_exact(s, 8))[0]
    return h[0] & 0x0F, recv_exact(s, ln)

def ws_connect(role, device, name=""):
    import urllib.parse
    raw = socket.create_connection((HOST, 443), timeout=15)
    s = ssl.create_default_context().wrap_socket(raw, server_hostname=HOST)
    key = base64.b64encode(os.urandom(16)).decode()
    path = (f"/?role={role}&device={urllib.parse.quote(device)}"
            f"&name={urllib.parse.quote(name)}&token={urllib.parse.quote(TOKEN)}")
    req = (f"GET {path} HTTP/1.1\r\nHost: {HOST}:443\r\nUpgrade: websocket\r\n"
           "Connection: Upgrade\r\nSec-WebSocket-Version: 13\r\n"
           f"Sec-WebSocket-Key: {key}\r\n\r\n")
    s.sendall(req.encode())
    head = b""
    while b"\r\n\r\n" not in head:
        head += s.recv(4096)
    status = head.split(b"\r\n")[0].decode()
    assert "101" in status, status
    return s, key

def devices_http():
    with urllib.request.urlopen(f"https://{HOST}/devices", timeout=15) as r:
        return json.loads(r.read().decode())

def main():
    print("== /devices público:", json.dumps(devices_http())[:400])
    h, key_h = ws_connect("helper", DEVICE, "E2E público")
    op, p = read_frame(h)
    obj = json.loads(p.decode())
    assert obj["type"] == "server_proof", obj
    sig = base64.b64decode(obj["sig"])
    assert ed25519_verify(PUB, b"adbstraker-relay-v4:" + key_h.encode(), sig), "proof inválido"
    print("== server_proof público verificado OK")
    op, p = read_frame(h)
    assert json.loads(p.decode())["type"] == "registered"
    print("== registered OK")
    d = devices_http()
    me = [x for x in d["devices"] if x["device"] == DEVICE]
    assert me and me[0]["online"], d
    print("== presença online pública OK:", me[0]["name"])
    c, _ = ws_connect("ctrl", DEVICE)
    op, p = read_frame(c)
    if json.loads(p.decode()).get("type") == "server_proof":
        op, p = read_frame(c)
    assert json.loads(p.decode())["type"] == "paired"
    print("== pareado OK")
    send_frame(c, 2, b"PING-E2E")
    op, p = read_frame(h)
    while op == 1:
        op, p = read_frame(h)
    assert op == 2 and p == b"PING-E2E"
    send_frame(h, 2, b"PONG-E2E")
    op, p = read_frame(c)
    while op == 1:
        op, p = read_frame(c)
    assert op == 2 and p == b"PONG-E2E"
    print("== pipe binário bidirecional pela Internet OK")
    h.close(); c.close()
    time.sleep(1)
    me = [x for x in devices_http()["devices"] if x["device"] == DEVICE]
    if me:
        assert not me[0]["online"] and me[0]["last_seen"], "offline esperado"
        print("== offline com last_seen persistido OK")
    print("E2E PÚBLICO RELAY V4: VERDE")

if __name__ == "__main__":
    main()
