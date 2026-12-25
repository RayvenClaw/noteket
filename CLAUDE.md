# noteket

An Android app about pets, in Kotlin and Compose. `README.md` says what it does and how to build it (docker only: nothing is installed on the host).

## What must stay true

- **Nothing leaves the phone.** No permission for the network, no library that wants one, no statistics. `checkNoNetwork` fails the build otherwise; do not weaken it.
- **Backups of every older version can be restored.** The classes in `data/Model.kt` are both the tables and the format of a backup. A new field needs a default value. A default
  never changes, because what has its default is left out of a backup. A changed table needs a Room migration (`app/schemas/`); an incompatible format a higher `Archive.FORMAT`.
- **A backup counts only after it was read again.** Old ones are deleted after that, never before.
- **It has a look of its own**: colours, sizes and controls are in `ui/Theme.kt` and `ui/Parts.kt`. Use those, not Material's own.
- **What can be deleted can be taken back** (`Shell.act`), and what was typed is not lost without a question (`FormPage`).

## Before a commit

`sh scripts/check.sh`: lint, all tests, no network. Lint also finds what Android 10 does not have yet. With `-Pscreenshots=/src/app/build/shots` there are pictures of every page: look at
those of the pages you changed, also `-dark` and `-large`.

The signing key is outside of the repository. Never commit a key or an APK.
