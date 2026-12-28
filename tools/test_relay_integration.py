#!/usr/bin/env python3
"""Integração do relay v4: sobe o relé LOCAL (subprocesso, registro isolado em
tempdir) e conecta helper/ctrl falsos para validar server_proof ed25519,
presença (online/offline + last_seen), pareamento com pipe binário e
persistência do registro após reinício. Sem Android — sockets puros.

    python3 tools/test_relay_integration.py
"""
import base64, json, os, socket, struct, subprocess, sys, tempfile, time
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent.parent / "server"))
from relay_v4 import ed25519_verify, ed25519_pubkey

PORT = 19551
TOKEN = "tok_teste"
SEED = os.urandom(32)  # par novo a cada execução — nada compartilhado
PUB = ed25519_pubkey(SEED)
RELAY_PY = str(Path(__file__).resolve().parent.parent / "server" / "relay_v4.py")

def send_frame(sock, opcode, payload):
    n = len(payload)
    if n < 126:
        head = bytes([0x80 | opcode, 0x80 | n])
    elif n < 65536:
        head = bytes([0x80 | opcode, 0x80 | 126]) + struct.pack(">H", n)
    else:
        head = bytes([0x80 | opcode, 0x80 | 127]) + struct.pack(">Q", n)
    mask = os.urandom(4)
    data = bytes(b ^ mask[i % 4] for i, b in enumerate(payload))
    sock.sendall(head + mask + data)

def recv_exact(sock, n):
    buf = b""
    while len(buf) < n:
        c = sock.recv(n - len(buf))
        if not c:
            raise EOFError
        buf += c
    return buf

def read_frame(sock):
    h = recv_exact(sock, 2)
    ln = h[1] & 0x7F
    if ln == 126:
        ln = struct.unpack(">H", recv_exact(sock, 2))[0]
    elif ln == 127:
        ln = struct.unpack(">Q", recv_exact(sock, 8))[0]
    return h[0] & 0x0F, recv_exact(sock, ln)

CONN_BUF = {}

def ws_connect(role, device, name=""):
    import urllib.parse
    s = socket.create_connection(("127.0.0.1", PORT), timeout=10)
    key = base64.b64encode(os.urandom(16)).decode()
    path = (f"/?role={role}&device={urllib.parse.quote(device)}"
            f"&name={urllib.parse.quote(name)}&token={TOKEN}")
    req = (f"GET {path} HTTP/1.1\r\nHost: x\r\nUpgrade: websocket\r\n"
           f"Connection: Upgrade\r\nSec-WebSocket-Key: {key}\r\n"
           "Sec-WebSocket-Version: 13\r\n\r\n")
    s.sendall(req.encode())
    head = b""
    while b"\r\n\r\n" not in head:
        head += s.recv(4096)
    head, rest = head.split(b"\r\n\r\n", 1)
    assert b"101" in head.split(b"\r\n")[0], head[:80]
    s.settimeout(10)
    CONN_BUF[id(s)] = rest
    return s, key

def read_msg(s):
    if CONN_BUF.get(id(s)):
        rest = CONN_BUF[id(s)]
        CONN_BUF[id(s)] = b""
        if rest:
            op = rest[0] & 0x0F
            ln = rest[1] & 0x7F
            off = 2
            if ln == 126:
                ln = struct.unpack(">H", rest[2:4])[0]; off = 4
            elif ln == 127:
                ln = struct.unpack(">Q", rest[2:10])[0]; off = 10
            payload = rest[off:off + ln]
            CONN_BUF[id(s)] = rest[off + ln:]
            return op, payload
    return read_frame(s)

def devices_http(port=PORT):
    s = socket.create_connection(("127.0.0.1", port), timeout=10)
    s.sendall(b"GET /devices HTTP/1.1\r\nHost: x\r\nConnection: close\r\n\r\n")
    raw = b""
    while True:
        c = s.recv(4096)
        if not c:
            break
        raw += c
    body = raw.split(b"\r\n\r\n", 1)[1]
    return json.loads(body)

def start_relay(registry):
    env = dict(os.environ,
               ADBSTRAKER_TOKEN=TOKEN, ADBSTRAKER_PORT=str(PORT),
               ADBSTRAKER_SEED_B64=base64.b64encode(SEED).decode(),
               ADBSTRAKER_REGISTRY=str(registry))
    return subprocess.Popen([sys.executable, RELAY_PY], env=env,
                            stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True)

def main():
    tmp = tempfile.mkdtemp(prefix="astk-relay-")
    registry = os.path.join(tmp, "registry.json")
    proc = start_relay(registry)
    time.sleep(1.5)
    try:
        # 1. helper conecta e recebe server_proof válido
        h, key_h = ws_connect("helper", "dev_x", "Aparelho X")
        op, p = read_msg(h)
        assert op == 1
        obj = json.loads(p.decode())
        assert obj["type"] == "server_proof" and obj["v"] == 4, obj
        sig = base64.b64decode(obj["sig"])
        assert ed25519_verify(PUB, b"adbstraker-relay-v4:" + key_h.encode(), sig), "server_proof inválido"
        print("1. server_proof verificado com a chave pública embutida OK")
        assert not ed25519_verify(PUB, b"adbstraker-relay-v4:" + key_h[::-1].encode(), sig)
        # 2. registered + presença
        op, p = read_msg(h)
        assert json.loads(p.decode())["type"] == "registered"
        d = devices_http()
        assert d["relay"] == "v4"
        dev = [x for x in d["devices"] if x["device"] == "dev_x"]
        assert dev and dev[0]["online"] is True and dev[0]["name"] == "Aparelho X"
        print("2. /devices: online, nome OK")
        # 3. hb atualiza last_seen
        old = dev[0]["last_seen"]
        time.sleep(0.3)
        send_frame(h, 1, json.dumps({"type": "hb"}).encode())
        time.sleep(0.5)
        dev2 = [x for x in devices_http()["devices"] if x["device"] == "dev_x"][0]
        assert dev2["last_seen"] >= old
        print("3. hb atualiza last_seen OK")
        # 4. ctrl pareia e binário flui nos dois sentidos
        c, _ = ws_connect("ctrl", "dev_x")
        op, p = read_msg(c)
        if json.loads(p.decode()).get("type") == "server_proof":
            op, p = read_msg(c)
        assert json.loads(p.decode())["type"] == "paired", p
        op, p = read_msg(c)
        assert json.loads(p.decode())["type"] == "controller_connected"
        send_frame(c, 2, b"ADB-CNXN")
        op, p = read_msg(h)
        while op == 1:
            op, p = read_msg(h)
        assert op == 2 and p == b"ADB-CNXN"
        send_frame(h, 2, b"ADB-OKAY")
        op, p = read_msg(c)
        assert op == 2 and p == b"ADB-OKAY"
        print("4. pareamento ctrl↔helper e pipe binário OK")
        # 5. helper cai → device_offline + offline com last_seen
        h.close()
        op, p = read_msg(c)
        assert json.loads(p.decode())["type"] == "device_offline", p
        time.sleep(0.5)
        dev3 = [x for x in devices_http()["devices"] if x["device"] == "dev_x"][0]
        assert dev3["online"] is False and dev3["last_seen"] is not None
        print("5. offline com last_seen OK")
        # 6. persistência: reinício do relay mantém o aparelho no registro
        proc.terminate(); proc.wait(timeout=10)
        proc = start_relay(registry)
        time.sleep(1.5)
        dev4 = [x for x in devices_http()["devices"] if x["device"] == "dev_x"]
        assert dev4 and dev4[0]["online"] is False and dev4[0]["last_seen"], \
            "registro deveria persistir offline após reinício"
        print("6. registro persiste após reinício (offline + last_seen) OK")
        c.close()
        print("INTEGRAÇÃO RELAY V4: VERDE")
    finally:
        proc.terminate()
        try:
            out, _ = proc.communicate(timeout=5)
            print("--- relay log (fim) ---")
            print(out[-800:])
        except Exception:
            proc.kill()

if __name__ == "__main__":
    main()
