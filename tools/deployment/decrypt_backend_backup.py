"""Decrypt a MoonGate .mgbackup file into its restore-ready tar archive."""
from __future__ import annotations

import argparse
import getpass
from pathlib import Path

from cryptography.hazmat.primitives.ciphers.aead import AESGCM
from cryptography.hazmat.primitives.kdf.scrypt import Scrypt

MAGIC = b"MGBACKUP1"


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("backup", type=Path)
    parser.add_argument("output", type=Path)
    args = parser.parse_args()
    payload = args.backup.read_bytes()
    if not payload.startswith(MAGIC) or len(payload) < len(MAGIC) + 28:
        raise SystemExit("not a MoonGate encrypted backup")
    offset = len(MAGIC)
    salt, nonce, encrypted = payload[offset : offset + 16], payload[offset + 16 : offset + 28], payload[offset + 28 :]
    key = Scrypt(salt=salt, length=32, n=2**15, r=8, p=1).derive(
        getpass.getpass("Backup passphrase: ").encode()
    )
    args.output.write_bytes(AESGCM(key).decrypt(nonce, encrypted, MAGIC))
    print(f"decrypted archive saved: {args.output}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
