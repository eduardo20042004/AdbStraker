# tools/ — testes e utilitários

Scripts de validação usados antes de cada release. **Nenhum segredo vive aqui** —
endereço/token/chave pública do relay entram por variáveis de ambiente.

| Script | O que valida | Segredos |
|---|---|---|
| `test_relay_v4.py` | ed25519 30/30 vetores cruzados com OpenSSL + server_proof | nenhum (par gerado na hora) |
| `test_relay_integration.py` | sobe o relay LOCAL e valida: server_proof, presença online/offline + last_seen, pareamento, pipe binário bidirecional, persistência do registro após reinício | nenhum (`tok_teste`, registro em tempdir) |
| `test_relay_public.py` | o mesmo E2E contra um relay REAL pela Internet (TLS/wss) | `ADBSTRAKER_HOST`, `ADBSTRAKER_TOKEN`, `ADBSTRAKER_PUBKEY_B64` via env |
| `e2e_helper_emulator.py` | Helper APK real num emulador/aparelho: presença, pareamento, ops (`ping`/`deviceinfo`/`battery`), modo ADB (porta 5555), offline com last_seen | mesmas 3 env vars + `ADB` (opcional) |
| `ensure_sdk.sh` | garante/restaura o SDK Android antes de `./gradlew` | nenhum (`ADBSTRAKER_SDK`, `ADBSTRAKER_SDK_ZIPS`) |

```bash
python3 tools/test_relay_v4.py
python3 tools/test_relay_integration.py
```

Para o E2E público (relay na sua VPS):

```bash
export ADBSTRAKER_HOST="seu-relay.exemplo.tech"
export ADBSTRAKER_TOKEN="astk_…"
export ADBSTRAKER_PUBKEY_B64="…"
python3 tools/test_relay_public.py
```
