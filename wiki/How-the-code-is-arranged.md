noteket is written in Kotlin with Compose Multiplatform. Both apps are made from the same code.

| Folder | What it is |
|---|---|
| `shared/src/commonMain` | The app. No `java.*`, no `android.*` |
| `shared/src/androidMain`, `shared/src/iosMain` | What each phone does in its own way |
| `app/` | The shell for Android: alarm, notifications, widget, jobs. And the tests |
| `ios/` | The shell for iOS, with a few lines of Swift |

## Inside of `commonMain`

| Package | What is in it |
|---|---|
| `phone/` | What the app needs of a phone, as interfaces: files, ZIP, cryptography, numbers, pictures, other apps |
| `data/` | The tables, the database, pictures, settings. `Repo` is the only way to change something |
| `logic/` | Everything that can be computed without a phone: ages, schedules, reminders, stocks, weights |
| `backup/` | The format of backups, encryption, the places they go to |
| `remind/` | One alarm for the next thing to tell, notifications, the widget. It is in the shells, not in `commonMain` |
| `report/` | The PDF |
| `ui/` | The pages |

## What must stay true

* **Nothing leaves the phone.** No permission for the network, no library that wants one. `checkNoNetwork` fails the build otherwise.
* **Backups of every older version can be restored.** The classes in `data/Model.kt` are both the tables and the [format of a backup](Backup-format).
* **A backup counts only after it was read again.**
* **What can be deleted can be taken back**, at once and for 30 days.
* **Nothing that grows with the number of entries runs on the main thread.**
* **Everything that can be tapped is at least 48 dp large and has a name.**

[`CLAUDE.md`](https://github.com/RayvenClaw/noteket/blob/main/CLAUDE.md) has the whole list with the reasons.

## The look

noteket has a look of its own; Material is not in the app. It is described in [`docs/design.md`](https://github.com/RayvenClaw/noteket/blob/main/docs/design.md). Colours and sizes are in `ui/Theme.kt`, controls in `ui/Parts.kt`, movements in `ui/Moves.kt`, gestures in `ui/Fingers.kt`.
