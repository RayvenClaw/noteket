A backup can be read without noteket.

## Not encrypted: `.zip`

An ordinary ZIP file:

```
noteket.json      everything that was typed, and the settings
files/…           pictures (JPEG) and PDFs
```

`noteket.json` comes first in the file. Its outermost fields:

| Field | What it is |
|---|---|
| `app` | Always `noteket` |
| `format` | 1, or 2 if a plan, a food, a contact or a question has a picture. An app that knows only a lower number refuses the backup |
| `made` | When, in local time |
| `library` | `pets`, `entries`, `plans`, `foods`, `diets`, `vets`, `attachments`, `questions` |
| `settings` | What was chosen in the settings |
| `files` | Name, size and SHA-256 of each file in `files/` |
| `lost` | Files that were missing on the phone already |

The fields inside of `library` are the classes in [`data/Model.kt`](https://github.com/RayvenClaw/noteket/blob/main/shared/src/commonMain/kotlin/at/linuxio/noteket/data/Model.kt). Good to know:

* **What has its default value is left out**, so a missing field is not an error.
* Each of the `attachments` says with `owner` and `ownerId` what it belongs to: `PET`, `ENTRY`, `PLAN`, `FOOD`, `VET` or `QUESTION`, and the `id` of that.
* Weights are in grams, costs in the smallest unit of the currency, e.g. cents.
* Days are `2026-12-25`, times `08:00`.

## Encrypted: `.noteket`

The same ZIP file in pieces of 64 KiB, each encrypted with AES-256-GCM.

```
"NOTEKET1" | rounds: 4 bytes | salt: 16 | salt of this file: 32 | pieces
```

1. PBKDF2-HMAC-SHA256 makes a key of 32 bytes from the passphrase, the salt and the rounds (600,000; the highest byte comes first).
2. The key of the file is the HMAC-SHA256 of the whole header (60 bytes) under that key.
3. The nonce of each piece is its number (11 bytes, from 0, highest byte first) and one byte that is 1 for the last piece and otherwise 0.
4. Each piece is followed by its tag of 16 bytes.

So a changed header is noticed, no nonce is used twice, and no piece can be left out, moved or cut off.

[`scripts/decrypt.py`](https://github.com/RayvenClaw/noteket/blob/main/scripts/decrypt.py) makes an ordinary ZIP file of it:

```sh
pip install cryptography
python3 scripts/decrypt.py noteket-7f3a-2026-12-25-0453.noteket backup.zip
```

## Changing the format

* A new field needs a default value, because older backups do not have it.
* A default never changes, because what has it is left out.
* A changed table needs a Room migration (`shared/schemas/`).
* A format that older apps cannot read needs a higher `Archive.FORMAT`.
* The two backups in `shared/fixtures/` stand for the old versions. Do not make them anew.
