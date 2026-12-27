| | |
|---|---|
| <img src="https://raw.githubusercontent.com/wiki/RayvenClaw/noteket/images/backup.png" width="240" alt="The page for backups"> | <img src="https://raw.githubusercontent.com/wiki/RayvenClaw/noteket/images/restore.png" width="240" alt="Restoring on a new phone"> |

noteket makes backups by itself from the first day on. You do not have to set up anything, but you should read [Where they go](#where-they-go).

## How it works

* Every day on which something has changed, or every week if you choose that, one file with everything is written, pictures too.
* The file is **read again** from where it lies, and every picture compared with its checksum. Only then does the backup count, and only then are old ones deleted.
* The newest 5 are kept, or 3, 10 or 30, and also the last one of each of the past three months.
* If a backup does not work, the start page says so and why. After two days a notification does too.

*Back up now* makes one at once.

## Where they go

| | Folder | If the app is removed |
|---|---|---|
| **Android** | `Download/noteket` | The files stay |
| **iPhone** | *On My iPhone/noteket* in the app Files | **The files go with it** |

If the phone is lost, so are the files on it. Tap the folder under *Where* and choose another one:

* **Android**: a memory card, or a folder that an app like Syncthing copies to your computer.
* **iPhone**: a USB stick, or a folder outside of the app. A folder in iCloud is refused.

Several phones can use the same folder. Each deletes only its own old backups.

## Passphrase

Without one, a backup is an ordinary ZIP file that anybody who gets it can read. With one, new backups are encrypted.

> **Caution:** Write the passphrase down. Without it nobody can open an encrypted backup, neither you nor the developer.

Older backups stay as they are: a new passphrase counts from the next backup on. The older ones still need the passphrase they were made with, or none.

## Restoring

1. Open *Settings, Backups and restoring*. On a new installation tap *Restore a backup instead* on the first page.
2. Choose one from the list, or *Choose a file* and pick the newest one.
3. If it is encrypted, type its passphrase.
4. Look at what is in it, then tap *Restore*.

Nothing is changed before the last step. Then **everything in the app is replaced**, in one step or not at all.

After a new installation on Android the list is empty although the files are there, because Android shows the app only files it has written itself. Use *Choose a file* and look in `Download/noteket`.

**Undo**: what was there before a restore is kept. *What was there before* brings it back.

### What is not in a backup

Your settings are, but these belong to one phone only: the folder for backups, the passphrase, the app lock, and *Recently deleted*. Set the first three again on a new phone.

## Names

`noteket-7f3a-2026-12-25-0453.zip` is from the phone `7f3a`, made on 25 December 2026 at 4:53. The four characters are made up for each installation. An encrypted backup ends in `.noteket`.

You can open a backup without the app. See [Backup format](Backup-format).
