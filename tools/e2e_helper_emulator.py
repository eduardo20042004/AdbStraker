#!/usr/bin/env python3
"""E2e do Helper REAL (APK instalado) num emulador/aparelho Android, pelo relay
público — valida presença online, pareamento + ops de estado reais, detecção do
modo ADB (porta 5555) e queda para offline com last_seen.

Pré-requisitos:
  - Helper instalado e aberto UMA vez no aparelho/emulador conectado ao adb;
  - variáveis de ambiente (igual tools/test_relay_public.py):
      ADBSTRAKER_HOST / ADBSTRAKER_TOKEN / ADBSTRAKER_PUBKEY_B64

    python3 tools/e2e_helper_emulator.py
"""
import base64, json, os, socket, ssl, struct, subprocess, sys, time, urllib.parse
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent.parent / "server"))
from relay_v4 import ed25519_verify

HOST = os.environ.get("ADBSTRAKER_HOST", "")
TOKEN = os.environ.get("ADBSTRAKER_TOKEN", "")
PUBKEY_B64 = os.environ.get("ADBSTRAKER_PUBKEY_B64", "")
assert HOST and TOKEN and PUBKEY_B64, \
    "exporte ADBSTRAKER_HOST, ADBSTRAKER_TOKEN e ADBSTRAKER_PUBKEY_B64 antes"
PUB = base64.b64decode(PUBKEY_B64)
ADB = os.environ.get("ADB", "adb")

def sh(cmd, timeout=30):
    r = subprocess.run(cmd, shell=True, capture_output=True, text=True, timeout=timeout)
    return r.stdout.strip(), r.returncode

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
    assert b"101" in head.split(b"\r\n")[0], head[:100]
    return s, key

def devices_http():
    import urllib.request
    with urllib.request.urlopen(f"https://{HOST}/devices", timeout=15) as r:
        return json.loads(r.read().decode())

def main():
    dev_id, _ = sh(f"{ADB} shell settings get secure android_id")
    dev_id = dev_id.strip()
    assert dev_id and dev_id != "null", "sem aparelho conectado ao adb"
    print("== device id:", dev_id)
    # 1. presença online
    deadline = time.time() + 60
    seen = None
    while time.time() < deadline:
        d = devices_http()
        seen = next((x for x in d["devices"] if x["device"] == dev_id), None)
        if seen and seen["online"]:
            break
        time.sleep(3)
    assert seen and seen["online"], "aparelho não apareceu online no relay"
    print(f"== 1. ONLINE ✓ nome='{seen['name']}' adb5555={seen['adb5555']}")
    # 2. pareamento + ops reais
    c, key = ws_connect("ctrl", dev_id)
    op, p = read_frame(c)
    if json.loads(p.decode()).get("type") == "server_proof":
        assert ed25519_verify(PUB, b"adbstraker-relay-v4:" + key.encode(),
                              base64.b64decode(json.loads(p.decode())["sig"]))
        op, p = read_frame(c)
    assert json.loads(p.decode())["type"] == "paired"
    while True:
        op, p = read_frame(c)
        if op == 1 and b"controller_connected" in p:
            break
    print("== 2. pareado com o Helper real ✓")
    for o in ["ping", "deviceinfo", "battery"]:
        send_frame(c, 2, json.dumps({"op": o}).encode())
        deadline = time.time() + 20
        got = None
        while time.time() < deadline:
            op, p = read_frame(c)
            if op == 1 and b"op_result" in p:
                got = json.loads(p.decode())
                break
        assert got and got.get("op") == o and got.get("ok") is True, \
            f"sem resposta ok da op {o}: {got}"
        print(f"   op {o}: ok → {json.dumps(got)[:150]}")
    print("== 3. ops de estado reais do Android ✓")
    # 3. modo ADB (porta 5555) — em emulador precisa de adb root
    sh(f"{ADB} root"); time.sleep(2)
    sh(f"{ADB} tcpip 5555")
    time.sleep(4)
    deadline = time.time() + 40
    while time.time() < deadline:
        seen = next((x for x in devices_http()["devices"] if x["device"] == dev_id), None)
        if seen and seen.get("adb5555") is True:
            break
        time.sleep(3)
    assert seen and seen.get("adb5555") is True, "adb5555 não detectado"
    print("== 4. modo ADB detectado (porta 5555 ativa) ✓")
    c.close()
    # 4. queda → offline com last_seen
    sh(f"{ADB} shell am force-stop com.revivelink.host")
    time.sleep(4)
    seen = next((x for x in devices_http()["devices"] if x["device"] == dev_id), None)
    assert seen and not seen["online"] and seen["last_seen"], "offline não refletido"
    print(f"== 5. offline com last_seen preservado ✓ ({seen['last_seen']})")
    print("E2E HELPER REAL: VERDE")

if __name__ == "__main__":
    main()
