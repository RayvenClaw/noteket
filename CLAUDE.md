# noteket

An Android app about pets, in Kotlin and Compose. `README.md` says what it does and how to build it (docker only: nothing is installed on the host).

## What must stay true

- **Nothing leaves the phone.** No permission for the network, no library that wants one, no statistics. `checkNoNetwork` fails the build otherwise; do not weaken it.
- **Backups of every older version can be restored.** The classes in `data/Model.kt` are both the tables and the format of a backup. A new field needs a default value. A default
  never changes, because what has its default is left out of a backup. A changed table needs a Room migration (`app/schemas/`); an incompatible format a higher `Archive.FORMAT`.
- **A backup counts only after it was read again.** Old ones are deleted after that, never before.
- **It has a look of its own**: colours, sizes and controls are in `ui/Theme.kt` and `ui/Parts.kt`. Use those, not Material's own.
- **What can be deleted can be taken back**: at once (`Shell.act`) and for 30 days (`Repo.discard`, `Trash`). What was typed is not lost without a question (`FormPage`).
- **Nothing that grows with the number of entries runs on the main thread** (search, grouping, reading). `BigTest` prints how long things take with 15,000 entries.
- **A late answer closes only its own page**: after something was saved it is `Shell.leave(spot)`, not `Shell.back()`; somebody may have gone on meanwhile.
- **Page movements count pictures, not the clock** (`come` in `ui/Frame.kt`), or the slow first picture swallows them.
- **`Archive.flaw` is asked only before restoring**, never when a backup is made: whatever somebody has typed must be possible to back up.
- **Whoever starts another app for a result uses `Shell.fetch` or `Shell.open`**, or the app lock shuts the app behind them.

- **Everything that can be tapped is at least 48 dp large and has a name, and every colour can be read** (`AccessTest`). Google's own checker sees nothing of Compose in these tests; its
  silence means nothing.

## Before a commit

A test that fails only sometimes is looked into, not run again until it passes. Tests use the rule from `ui.test.junit4.v2`: the old one delivers results on the wrong thread.


`sh scripts/check.sh`: lint, all tests, no network. Lint also finds what Android 10 does not have yet. With `-Pscreenshots=/src/app/build/shots` there are pictures of every page: look at
those of the pages you changed, also `-dark` and `-large`.

The signing key is outside of the repository. Never commit a key or an APK.
