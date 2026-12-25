#!/usr/bin/env python3
"""Turns an encrypted backup of noteket into an ordinary ZIP file, without the app.

    pip install cryptography
    python3 decrypt.py noteket-7f3a-2026-12-25-0453.noteket backup.zip

The format is described in app/src/main/java/at/linuxio/noteket/backup/Crypt.kt.
"""
import getpass
import hashlib
import hmac
import sys

from cryptography.exceptions import InvalidTag
from cryptography.hazmat.primitives.ciphers.aead import AESGCM

PIECE = 64 * 1024 + 16
HEADER = 8 + 4 + 16 + 32


def decrypt(data: bytes, passphrase: str) -> bytes:
    header, rest = data[:HEADER], data[HEADER:]
    if header[:8] != b"NOTEKET1":
        raise ValueError("this is not an encrypted backup of noteket")
    rounds, salt = int.from_bytes(header[8:12], "big"), header[12:28]
    key = hashlib.pbkdf2_hmac("sha256", passphrase.encode(), salt, rounds)
    cipher = AESGCM(hmac.new(key, header, hashlib.sha256).digest())
    pieces = [rest[i:i + PIECE] for i in range(0, len(rest), PIECE)]
    out = []
    for number, piece in enumerate(pieces):
        nonce = number.to_bytes(11, "big") + bytes([number == len(pieces) - 1])
        out.append(cipher.decrypt(nonce, piece, None))
    return b"".join(out)


if __name__ == "__main__":
    if len(sys.argv) != 3:
        sys.exit(__doc__)
    try:
        plain = decrypt(open(sys.argv[1], "rb").read(), getpass.getpass("Passphrase: "))
    except InvalidTag:
        sys.exit("The passphrase is not right, or the file is damaged.")
    except ValueError as e:
        sys.exit(str(e))
    open(sys.argv[2], "xb").write(plain)
    print(f"{sys.argv[2]}: {len(plain)} bytes")
