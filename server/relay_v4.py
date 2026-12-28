#!/usr/bin/env python3
"""AdbStraker Relay v4 — HTTP+WebSocket em socket cru (stdlib, threads).

Base: v3 (padrão «dumb» comprovadamente legível por clientes JVM). Novidades
v4 (mecanismos estudados do RustDesk — ver ESTUDO-RUSTDESK.md):

  • PRESENÇA ESTILO RENDEZVOUS: helper manda {"type":"hb"} a cada 15 s;
    qualquer mensagem do helper atualiza last_seen. /devices devolve TODOS os
    aparelhos já vistos (online + offline com last_seen), registados em
    /data/adbstraker/registry.json (sobrevivem a reinícios do relé).
  • AUTENTICAÇÃO DO SERVIDOR (key pinning à la RustDesk): o relé tem um par
    ed25519 (semente em /data/adbstraker/relay_ed25519_seed.b64). Imediatamente
    após o 101, envia {"type":"server_proof","v":4,"sig":<b64>} onde sig =
    ed25519_sign(b"adbstraker-relay-v4:" + <Sec-WebSocket-Key do cliente>).
    Apps verificam com a chave pública embutida — MITM/relé falso = recusado.
    Clientes antigos ignoram o frame (texto desconhecido).
  • /devices e /healthz mantêm o formato v3 + campos novos (relay:"v4").

Protocolo de sessão (inalterado do v3):
  GET /devices                          → JSON {"devices":[...],"now":...}
  GET /?role=helper&device=&name=&token= → sessão WS do Helper
  GET /?role=ctrl&device=&token=         → sessão WS do controlador
  Texto: status/adb_error/paired/controller_connected/controller_disconnected/
  device_offline/registered/server_proof/hb. Binário: bytes ADB bidirecionais
  (pré-pareamento com buffer até 1 MB). Heartbeat WS: PING a cada 25 s.
"""
import base64
import hashlib
import json
import logging
import os
import socket
import threading
import time
import urllib.parse
from pathlib import Path

logging.basicConfig(level=logging.INFO,
                    format="%(asctime)s %(levelname)s %(message)s")
log = logging.getLogger("relay")

GUID = "258EAFA5-E914-47DA-95CA-C5AB0DC85B11"
PREPAIR_LIMIT = 1 << 20
HEARTBEAT_S = 25
REGISTRY_PATH = Path(os.environ.get("ADBSTRAKER_REGISTRY",
                                    "/data/adbstraker/registry.json"))
SEED_PATH = Path("/data/adbstraker/relay_ed25519_seed.b64")
SIGN_PREFIX = b"adbstraker-relay-v4:"
REGISTRY_MAX = 500
REGISTRY_SAVE_PERIOD = 10.0

# ---------------------------------------------------------------- ed25519 ---
# Implementação ed25519 só de ASSINATURA/derivação de chave pública, sem
# dependências (forma clássica de domínio público, Bernstein et al.).
_P = 2 ** 255 - 19
_L = 2 ** 252 + 27742317777372353535851937790883648493
_D = (-121665 * pow(121666, _P - 2, _P)) % _P
_I = pow(2, (_P - 1) // 4, _P)


def _sha512(s: bytes) -> bytes:
    return hashlib.sha512(s).digest()


def _inv(x: int) -> int:
    return pow(x, _P - 2, _P)


def _xrecover(y: int) -> int:
    xx = (y * y - 1) * _inv(_D * y * y + 1)
    x = pow(xx, (_P + 3) // 8, _P)
    if (x * x - xx) % _P != 0:
        x = (x * _I) % _P
    if x % 2 != 0:
        x = _P - x
    return x


_BY = (4 * _inv(5)) % _P
_BX = _xrecover(_BY)
_B = (_BX % _P, _BY % _P, 1, (_BX * _BY) % _P)
_IDENT = (0, 1, 1, 0)


def _edwards_add(p1, p2):
    x1, y1, z1, t1 = p1
    x2, y2, z2, t2 = p2
    a = ((y1 - x1) * (y2 - x2)) % _P
    b = ((y1 + x1) * (y2 + x2)) % _P
    c = (t1 * 2 * _D * t2) % _P
    dd = (z1 * 2 * z2) % _P
    e = b - a
    f = dd - c
    g = dd + c
    h = b + a
    return ((e * f) % _P, (g * h) % _P, (f * g) % _P, (e * h) % _P)


def _scalarmult(p, e):
    q = _IDENT
    while e > 0:
        if e & 1:
            q = _edwards_add(q, p)
        p = _edwards_add(p, p)
        e >>= 1
    return q


def _point_compress(p) -> bytes:
    x, y, z, _ = p
    zi = _inv(z)
    x = (x * zi) % _P
    y = (y * zi) % _P
    return int.to_bytes(y | ((x & 1) << 255), 32, "little")


def _point_decompress(s: bytes):
    if len(s) != 32:
        return None
    y = int.from_bytes(s, "little")
    sign = y >> 255
    y &= (1 << 255) - 1
    if y >= _P:
        return None
    xx = _xrecover(y)
    if xx & 1 != sign:
        xx = _P - xx
    p = (xx, y, 1, (xx * y) % _P)
    if not _oncurve(p):
        return None
    return p


def _oncurve(p) -> bool:
    x, y, _, _ = p
    return (-x * x + y * y - 1 - _D * x * x * y * y) % _P == 0


def _secret_expand(secret: bytes):
    if len(secret) != 32:
        raise ValueError("semente ed25519 deve ter 32 bytes")
    h = _sha512(secret)
    a = int.from_bytes(h[:32], "little")
    a &= (1 << 254) - 8
    a |= 1 << 254
    return a, h[32:]


def ed25519_pubkey(secret: bytes) -> bytes:
    a, _ = _secret_expand(secret)
    return _point_compress(_scalarmult(_B, a))


def ed25519_sign(secret: bytes, msg: bytes) -> bytes:
    a, prefix = _secret_expand(secret)
    apub = _point_compress(_scalarmult(_B, a))
    r = int.from_bytes(_sha512(prefix + msg), "little") % _L
    rp = _point_compress(_scalarmult(_B, r))
    hram = int.from_bytes(_sha512(rp + apub + msg), "little") % _L
    s = (r + hram * a) % _L
    return rp + int.to_bytes(s, 32, "little")


def ed25519_verify(pub: bytes, msg: bytes, sig: bytes) -> bool:
    if len(pub) != 32 or len(sig) != 64:
        return False
    ap = _point_decompress(pub)
    if ap is None:
        return False
    rs = sig[:32]
    rp = _point_decompress(rs)
    if rp is None:
        return False
    s = int.from_bytes(sig[32:], "little")
    if s >= _L:
        return False
    hram = int.from_bytes(_sha512(rs + pub + msg), "little") % _L
    left = _scalarmult(_B, s)
    right = _edwards_add(rp, _scalarmult(ap, hram))
    return _point_compress(left) == _point_compress(right)


def load_signing_seed() -> bytes:
    env = os.environ.get("ADBSTRAKER_SEED_B64")
    if env:
        return base64.b64decode(env)
    if SEED_PATH.exists():
        return base64.b64decode(SEED_PATH.read_text().strip())
    raise SystemExit("relé v4 sem semente ed25519: falta "
                     f"{SEED_PATH} ou ADBSTRAKER_SEED_B64")

# ------------------------------------------------------------------ estado ---

state_lock = threading.Lock()
helpers = {}          # device -> {"sess","name","since","adb5555","last_seen"}
peer_of = {}          # id(sess) -> WsSession do par (helper↔ctrl)
waiting_ctrls = {}    # device -> [WsSession ctrl aguardando o helper]
prepair_buffer = {}   # device -> bytearray
registry = {}         # device -> {"name","first_seen","last_seen","adb5555"} (persistente)
registry_dirty = threading.Event()
SEED = b""


def load_cfg():
    cfg = {}
    p = Path("/data/adbstraker/relay.json")
    if p.exists():
        try:
            cfg = json.loads(p.read_text())
        except Exception:
            pass
    token = os.environ.get("ADBSTRAKER_TOKEN") or cfg.get("token", "")
    port = int(os.environ.get("ADBSTRAKER_PORT", str(cfg.get("port", 9351))))
    return token, port


def load_registry() -> None:
    if not REGISTRY_PATH.exists():
        return
    try:
        data = json.loads(REGISTRY_PATH.read_text())
        if isinstance(data, dict):
            with state_lock:
                for d, v in data.items():
                    if isinstance(v, dict) and "last_seen" in v:
                        registry[str(d)[:128]] = {
                            "name": str(v.get("name", d))[:128],
                            "first_seen": float(v.get("first_seen", v["last_seen"])),
                            "last_seen": float(v["last_seen"]),
                            "adb5555": v.get("adb5555"),
                        }
        log.info(f"registro carregado: {len(registry)} aparelhos conhecidos")
    except Exception as e:
        log.warning(f"registro ilegível ({e}); começando vazio")


def registry_saver() -> None:
    while True:
        registry_dirty.wait(timeout=REGISTRY_SAVE_PERIOD)
        registry_dirty.clear()
        time.sleep(0.5)
        with state_lock:
            snapshot = json.dumps(registry)
        try:
            tmp = REGISTRY_PATH.with_suffix(".tmp")
            tmp.write_text(snapshot)
            tmp.replace(REGISTRY_PATH)
        except Exception as e:
            log.warning(f"falha ao salvar registro: {e}")


def remember(device: str, name: str, adb5555) -> None:
    """Registo/actualização de presença persistente (estilo RegisterPeer)."""
    now = time.time()
    with state_lock:
        ent = registry.get(device)
        if ent is None:
            if len(registry) >= REGISTRY_MAX:
                oldest = min(registry, key=lambda k: registry[k]["last_seen"])
                registry.pop(oldest, None)
            registry[device] = {"name": name, "first_seen": now,
                                "last_seen": now, "adb5555": adb5555}
        else:
            ent["last_seen"] = now
            if name:
                ent["name"] = name
            if adb5555 is not None:
                ent["adb5555"] = adb5555
    registry_dirty.set()


def accept_key(ws_key: str) -> str:
    digest = hashlib.sha1((ws_key + GUID).encode("ascii")).digest()
    return base64.b64encode(digest).decode("ascii")


def build_frame(opcode: int, payload: bytes = b"") -> bytes:
    head = bytearray([0x80 | opcode])  # FIN sempre 1 (frames únicos)
    n = len(payload)
    if n < 126:
        head.append(n)
    elif n < 65536:
        head.append(126)
        head += n.to_bytes(2, "big")
    else:
        head.append(127)
        head += n.to_bytes(8, "big")
    return bytes(head) + payload


class EOF(Exception):
    pass


class WsSession:
    """Sessão WS de uma conexão (remontagem de frames + PONG automático)."""

    def __init__(self, conn: socket.socket, rest: bytes = b""):
        self.conn = conn
        self.buf = bytearray(rest)
        self.send_lock = threading.Lock()
        self.alive = True

    # ---- leitura ----
    def _fill(self) -> None:
        chunk = self.conn.recv(65536)
        if not chunk:
            raise EOF()
        self.buf.extend(chunk)

    def _take(self, n: int) -> bytes:
        while len(self.buf) < n:
            self._fill()
        out = bytes(self.buf[:n])
        del self.buf[:n]
        return out

    def _read_raw_frame(self):
        hdr = self._take(2)
        fin = bool(hdr[0] & 0x80)
        opcode = hdr[0] & 0x0F
        masked = bool(hdr[1] & 0x80)
        length = hdr[1] & 0x7F
        if length == 126:
            length = int.from_bytes(self._take(2), "big")
        elif length == 127:
            length = int.from_bytes(self._take(8), "big")
        mask = self._take(4) if masked else None
        payload = self._take(length) if length else b""
        if mask:
            payload = bytes(b ^ mask[i % 4] for i, b in enumerate(payload))
        return fin, opcode, payload

    def recv_message(self):
        """Devolve (opcode, payload) de texto/binário; trata PING/PONG/CLOSE."""
        frag = bytearray()
        frag_op = None
        while True:
            fin, opcode, payload = self._read_raw_frame()
            if opcode == 0x9:  # ping → pong
                self.send_frame(0xA, payload)
                continue
            if opcode == 0xA:  # pong
                continue
            if opcode == 0x8:  # close
                try:
                    self.send_frame(0x8, payload[:2])
                except Exception:
                    pass
                raise EOF()
            if opcode in (0x1, 0x2):
                if fin:
                    return opcode, payload
                frag = bytearray(payload)
                frag_op = opcode
                continue
            if opcode == 0x0:  # continuação
                if frag_op is None:
                    continue
                frag += payload
                if fin:
                    out_op, out = frag_op, bytes(frag)
                    frag, frag_op = bytearray(), None
                    return out_op, out
                continue
            # opcode desconhecido — ignora

    # ---- escrita ----
    def send_frame(self, opcode: int, payload: bytes = b"") -> None:
        with self.send_lock:
            self.conn.sendall(build_frame(opcode, payload))

    def send_json(self, obj) -> None:
        self.send_frame(0x1, json.dumps(obj).encode("utf-8"))

    def close(self) -> None:
        self.alive = False
        try:
            self.conn.close()
        except Exception:
            pass

    def heartbeat(self) -> None:
        while self.alive:
            time.sleep(HEARTBEAT_S)
            if not self.alive:
                break
            try:
                self.send_frame(0x9, b"")
            except Exception:
                self.close()
                return


def device_list_safe():
    with state_lock:
        out = []
        for d, i in helpers.items():
            paired = peer_of.get(id(i["sess"])) is not None
            out.append({
                "device": d,
                "name": i["name"],
                "online": True,
                "since": i["since"],
                "last_seen": i.get("last_seen", i["since"]),
                "busy": paired,
                "adb5555": i["adb5555"],
            })
        live_ids = {o["device"] for o in out}
        for d, ent in registry.items():
            if d in live_ids:
                continue
            out.append({
                "device": d,
                "name": ent.get("name", d),
                "online": False,
                "since": ent.get("first_seen"),
                "last_seen": ent.get("last_seen"),
                "busy": False,
                "adb5555": ent.get("adb5555"),
            })
    return out


def pair_ctrl(ctrl_sess: WsSession, device: str) -> None:
    with state_lock:
        h = helpers.get(device)
        if h is None:
            return
        h_sess = h["sess"]
        peer_of[id(ctrl_sess)] = h_sess
        peer_of[id(h_sess)] = ctrl_sess
        buf = prepair_buffer.pop(device, None)
    # O HELPER é quem abre o pipe com o adbd ao receber controller_connected
    try:
        h_sess.send_json({"type": "controller_connected"})
    except Exception:
        pass
    ctrl_sess.send_json({"type": "paired", "device": device})
    ctrl_sess.send_json({"type": "controller_connected"})
    if buf:
        try:
            ctrl_sess.send_frame(0x2, bytes(buf))
        except Exception:
            pass


def unpair(sess: WsSession):
    with state_lock:
        peer = peer_of.pop(id(sess), None)
        if peer is not None:
            peer_of.pop(id(peer), None)
    return peer


def helper_session(sess: WsSession, device: str, name: str) -> None:
    waiters = []
    with state_lock:
        helpers[device] = {"sess": sess, "name": name, "since": time.time(),
                           "adb5555": None, "last_seen": time.time()}
        waiters = waiting_ctrls.pop(device, [])
    remember(device, name, None)
    try:
        sess.send_json({"type": "registered", "device": device})
    except Exception:
        return
    for w in list(waiters):
        try:
            pair_ctrl(w, device)
        except Exception:
            pass
    peer = None
    try:
        while True:
            op, payload = sess.recv_message()
            with state_lock:
                peer = peer_of.get(id(sess))
                if device in helpers:
                    helpers[device]["last_seen"] = time.time()
            if op == 0x1:  # texto: controle
                try:
                    obj = json.loads(payload.decode("utf-8"))
                except Exception:
                    obj = {}
                t = obj.get("type")
                if t == "status":
                    st = bool(obj.get("adb5555"))
                    with state_lock:
                        if device in helpers:
                            helpers[device]["adb5555"] = st
                    remember(device, "", st)
                elif t == "hb":
                    remember(device, "", None)
                    continue  # hb não é reencaminhado ao controlador
                if peer is not None and t != "hb":
                    peer.send_frame(0x1, payload)
            else:  # binário: ADB
                remember(device, "", None)
                if peer is not None:
                    peer.send_frame(0x2, payload)
                else:
                    with state_lock:
                        buf = prepair_buffer.setdefault(device, bytearray())
                        if len(buf) + len(payload) <= PREPAIR_LIMIT:
                            buf.extend(payload)
    except EOF:
        pass
    except Exception:
        pass
    finally:
        with state_lock:
            cur = helpers.get(device)
            if cur is not None and cur["sess"] is sess:
                helpers.pop(device, None)
            peer = peer_of.pop(id(sess), None)
            if peer is not None:
                peer_of.pop(id(peer), None)
        sess.close()
        if peer is not None:
            try:
                peer.send_json({"type": "device_offline", "device": device})
            except Exception:
                pass


def ctrl_session(sess: WsSession, device: str) -> None:
    with state_lock:
        h = helpers.get(device)
    if h is not None:
        try:
            pair_ctrl(sess, device)
        except Exception:
            return
    else:
        with state_lock:
            waiting_ctrls.setdefault(device, []).append(sess)
        try:
            sess.send_json({"type": "device_offline", "device": device})
        except Exception:
            return
    try:
        while True:
            op, payload = sess.recv_message()
            with state_lock:
                peer = peer_of.get(id(sess))
            if op == 0x2 and peer is not None:
                peer.send_frame(0x2, payload)
            elif op == 0x1:
                try:
                    obj = json.loads(payload.decode("utf-8"))
                except Exception:
                    obj = {}
                if obj.get("type") != "server_proof":
                    pass  # controle do ctrl não é reenviado ao helper
    except EOF:
        pass
    except Exception:
        pass
    finally:
        unpair(sess)
        with state_lock:
            lst = waiting_ctrls.get(device, [])
            if sess in lst:
                lst.remove(sess)
        sess.close()


def send_server_proof(sess: WsSession, ws_key: str) -> None:
    """Prova ed25519 do servidor sobre o Sec-WebSocket-Key do cliente."""
    try:
        sig = ed25519_sign(SEED, SIGN_PREFIX + ws_key.encode("ascii"))
        sess.send_json({"type": "server_proof", "v": 4,
                        "sig": base64.b64encode(sig).decode("ascii")})
    except Exception as e:
        log.warning(f"server_proof falhou: {e}")


def handle_conn(conn: socket.socket, addr, token: str) -> None:
    try:
        conn.setsockopt(socket.IPPROTO_TCP, socket.TCP_NODELAY, 1)
    except Exception:
        pass
    # PADRÃO «DUMB»: lê a requisição COMPLETA antes de responder
    buf = b""
    try:
        while b"\r\n\r\n" not in buf:
            chunk = conn.recv(65536)
            if not chunk:
                conn.close()
                return
            buf += chunk
            if len(buf) > 1 << 20:
                conn.close()
                return
    except Exception:
        try:
            conn.close()
        except Exception:
            pass
        return

    head, _, rest = buf.partition(b"\r\n\r\n")
    lines = head.decode("latin-1").split("\r\n")
    if not lines:
        conn.close()
        return
    request_line = lines[0]
    headers = {}
    for ln in lines[1:]:
        if ":" in ln:
            k, _, v = ln.partition(":")
            headers[k.strip().lower()] = v.strip()

    try:
        method, target, _ = request_line.split(" ", 2)
    except ValueError:
        conn.close()
        return

    path = urllib.parse.urlparse(target)
    query = urllib.parse.parse_qs(path.query)

    try:
        log.info(f"conn {addr[0]}:{addr[1]} {method} {path.path} "
                 f"role={query.get('role', ['?'])[0]} device={query.get('device', ['?'])[0]}")
    except Exception:
        pass

    if path.path in ("/devices", "/healthz") and \
            "websocket" not in headers.get("upgrade", "").lower():
        body = json.dumps({"devices": device_list_safe(), "now": time.time(),
                           "relay": "v4"}).encode("utf-8")
        resp = (b"HTTP/1.1 200 OK\r\nContent-Type: application/json\r\n"
                b"Content-Length: " + str(len(body)).encode() + b"\r\n"
                b"Connection: close\r\n\r\n" + body)
        try:
            conn.sendall(resp)
        except Exception:
            pass
        conn.close()
        return

    upgrade = headers.get("upgrade", "").lower()
    if upgrade != "websocket":
        log.info(f"REJEITADA {addr[0]} (sem Upgrade: websocket) {method} {path.path}")
        try:
            conn.sendall(b"HTTP/1.1 400 Bad Request\r\nContent-Length: 0\r\n\r\n")
        except Exception:
            pass
        conn.close()
        return

    token_in = (query.get("token", [""])[0] or "").strip()
    if not token or token_in != token:
        log.info(f"REJEITADA {addr[0]} (401 token inválido) role={query.get('role', ['?'])[0]} "
                 f"device={query.get('device', ['?'])[0]}")
        try:
            conn.sendall(b"HTTP/1.1 401 Unauthorized\r\nContent-Length: 0\r\n"
                         b"Connection: close\r\n\r\n")
        except Exception:
            pass
        conn.close()
        return

    ws_key = headers.get("sec-websocket-key", "")
    if not ws_key:
        conn.close()
        return

    role = query.get("role", ["helper"])[0]
    device = (query.get("device", [""])[0].strip() or "desconhecido")[:128]
    name = (query.get("name", [""])[0].strip() or device)[:128]

    # Resposta 101 numa ÚNICA escrita (padrão comprovadamente legível por JVM)
    response = ("HTTP/1.1 101 Switching Protocols\r\n"
                "Upgrade: websocket\r\n"
                "Connection: Upgrade\r\n"
                f"Sec-WebSocket-Accept: {accept_key(ws_key)}\r\n"
                "\r\n")
    try:
        conn.sendall(response.encode("ascii"))
    except Exception:
        conn.close()
        return

    sess = WsSession(conn, rest)
    send_server_proof(sess, ws_key)
    threading.Thread(target=sess.heartbeat, daemon=True).start()

    if role == "ctrl":
        ctrl_session(sess, device)
    else:
        helper_session(sess, device, name)


def main():
    global SEED
    SEED = load_signing_seed()
    pub = ed25519_pubkey(SEED)
    log.info("chave pública do relé: %s", base64.b64encode(pub).decode("ascii"))
    token, port = load_cfg()
    load_registry()
    threading.Thread(target=registry_saver, daemon=True).start()
    srv = socket.socket()
    srv.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
    srv.bind(("0.0.0.0", port))
    srv.listen(64)
    print(f"AdbStraker Relay v4 (presença + ed25519) no ar na porta {port} "
          f"(token {len(token)} chars)", flush=True)
    while True:
        conn, addr = srv.accept()
        threading.Thread(target=handle_conn, args=(conn, addr, token),
                         daemon=True).start()


if __name__ == "__main__":
    main()
