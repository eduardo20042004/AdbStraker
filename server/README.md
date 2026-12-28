# AdbStraker Relay v4

Servidor-relé do AdbStraker — o mesmo código que roda em produção
(`/data/adbstraker/relay_v4.py`), sem nenhum segredo embutido: **toda a
configuração vem de variáveis de ambiente ou do `relay.json` da máquina onde
ele roda**.

O relay faz a ponte entre o **Helper** (no aparelho alvo) e o **controlador**
(AdbStraker) por WebSocket sobre TLS. É a camada no estilo do RustDesk:
o aparelho não precisa de porta aberta nem de IP público — ele *conecta-se*
ao relay, e o controlador encontra-o lá.

## O que o relay v4 tem

| Recurso | Detalhe |
|---|---|
| Registro de aparelhos | `GET /devices` público — nome, online/offline, `last_seen`, `busy`, `adb5555` |
| Presença persistente | o registro sobrevive a reinício do relay (`registry.json`) |
| Prova do servidor | `server_proof` **ed25519** assinado sobre a `Sec-WebSocket-Key` de cada cliente (key pinning: MITM/relé falso é recusado pelo cliente) |
| Pareamento ctrl↔helper | por `device` (ANDROID_ID do aparelho) |
| Canal de comandos | JSON (`ping`, `deviceinfo`, `battery`, …) |
| Pipe ADB | binário transparente ctrl↔helper↔`adbd :5555` |
| Estado do ADB | helper publica `adb5555` (true/false/null) |

## Configuração

Opção A — `relay.json` (usado em produção):

```json
{ "token": "astk_SUA_CHAVE", "port": 9351 }
```

Opção B — variáveis de ambiente:

| Variável | Significado |
|---|---|
| `ADBSTRAKER_TOKEN` | token que helper e ctrl precisam no handshake |
| `ADBSTRAKER_PORT` | porta TCP do relay (padrão `9351`) |
| `ADBSTRAKER_REGISTRY` | caminho do `registry.json` (padrão `/data/adbstraker/registry.json`) |
| `ADBSTRAKER_SEED_B64` | semente ed25519 em base64 (senão lê `SEED_PATH`) |
| `SEED_PATH` (fixo) | `/data/adbstraker/relay_ed25519_seed.b64` |

**A semente ed25519 é a chave privada do relay.** Quem tem a semente pode
falsificar o `server_proof`; quem tem só a chave pública consegue *verificar*.
O par é gerado uma vez (ex.: `tools/test_relay_v4.py` imprime um par novo);
a pública vai embutida nos APKs, a semente fica só no servidor.

## Rodar

```bash
python3 server/relay_v4.py
```

Produção na InstaBox ( TLS termina no front `https://<host>/`):

```ini
# /etc/systemd/system/adbstraker-relay.service
[Unit]
Description=AdbStraker Relay v4
After=network.target

[Service]
WorkingDirectory=/data/adbstraker
ExecStart=/usr/bin/python3 /data/adbstraker/relay_v4.py
Restart=always
RestartSec=5

[Install]
WantedBy=multi-user.target
```

```bash
sudo systemctl daemon-reload && sudo systemctl enable --now adbstraker-relay
```

## Protocolo (resumo)

- Handshake: `GET /?role=helper|ctrl&device=<ANDROID_ID>&name=<nome>&token=<TOKEN>`
- O relay responde `101` e envia `{"type":"server_proof","v":4,"sig":"…"}` —
  assinatura ed25519 de `"adbstraker-relay-v4:" + Sec-WebSocket-Key`.
- Helper recebe `registered`; ctrl recebe `paired` + `controller_connected`
  quando o helper do mesmo `device` está ligado.
- Texto (opcode 1): JSON de controle/ops. Binário (opcode 2): bytes do pipe ADB,
  encaminhados no outro lado sem interpretar.
- Queda do helper: ctrl recebe `device_offline`; `GET /devices` mostra o
  aparelho offline com `last_seen`.

## Testes

```bash
python3 tools/test_relay_v4.py          # ed25519 30/30 cruzado com OpenSSL
python3 tools/test_relay_integration.py # sobe o relay local e valida tudo (sockets puros)
# contra um relay de verdade (token/chave via env):
ADBSTRAKER_HOST=… ADBSTRAKER_TOKEN=… ADBSTRAKER_PUBKEY_B64=… python3 tools/test_relay_public.py
```
