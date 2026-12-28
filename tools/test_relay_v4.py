#!/usr/bin/env python3
"""Valida o ed25519 do relay v4 contra a referência OpenSSL/cryptography
(RFC 8032 — os vetores vêm da própria biblioteca, sem hex digitado à mão).
Também gera (opcional) um NOVO par semente/chave pública para um relay.

Uso:
    python3 tools/test_relay_v4.py            # apenas os vetores
    python3 tools/test_relay_v4.py --new-key  # imprime um par novo (SEED_B64/PUBKEY_B64)
"""
import base64, os, sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent.parent / "server"))
from relay_v4 import ed25519_sign, ed25519_verify, ed25519_pubkey, SIGN_PREFIX

def cross_vectors():
    from cryptography.hazmat.primitives.asymmetric.ed25519 import Ed25519PrivateKey
    ok = True
    for i in range(30):
        ref = Ed25519PrivateKey.generate()
        sk_bytes = ref.private_bytes_raw()
        ref_pub = ref.public_key().public_bytes_raw()
        msg = os.urandom(1 + i * 7)
        # 1) nossa derivacao de pub == referencia
        my_pub = ed25519_pubkey(sk_bytes)
        if my_pub != ref_pub:
            print(f"FALHA pub[{i}]: {my_pub.hex()} != {ref_pub.hex()}"); ok = False; break
        # 2) nossa assinatura verificada pela referencia
        my_sig = ed25519_sign(sk_bytes, msg)
        try:
            ref.public_key().verify(my_sig, msg)
        except Exception as e:
            print(f"FALHA sig[{i}] invalida p/ referencia: {e}"); ok = False; break
        # 3) assinatura da referencia verificada por nos
        ref_sig = ref.sign(msg)
        if not ed25519_verify(my_pub, msg, ref_sig):
            print(f"FALHA verify[{i}] recusou sig da referencia"); ok = False; break
        # 4) negativos
        bad = bytearray(ref_sig); bad[0] ^= 1
        if ed25519_verify(my_pub, msg, bytes(bad)):
            print(f"FALHA neg[{i}] aceitou sig corrompida"); ok = False; break
    if ok:
        print("ed25519: 30/30 vetores cruzados com OpenSSL/cryptography VERDE")
    return ok

def server_proof_check():
    sk = os.urandom(32); pk = ed25519_pubkey(sk)
    ws_key = base64.b64encode(os.urandom(16)).decode()
    sig = ed25519_sign(sk, SIGN_PREFIX + ws_key.encode("ascii"))
    assert ed25519_verify(pk, SIGN_PREFIX + ws_key.encode("ascii"), sig)
    assert not ed25519_verify(pk, SIGN_PREFIX + ws_key[::-1].encode("ascii"), sig)
    print("server_proof (sinal certo verificando, errado recusando): OK")

if __name__ == "__main__":
    assert cross_vectors()
    server_proof_check()
    if "--new-key" in sys.argv:
        seed = os.urandom(32)
        print("SEED_B64   =", base64.b64encode(seed).decode())
        print("PUBKEY_B64 =", base64.b64encode(ed25519_pubkey(seed)).decode())
