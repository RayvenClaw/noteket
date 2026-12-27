# noteket

An app about pets for Android and iOS, in Kotlin and Compose Multiplatform. `README.md` says what it does and how to build it (docker only: nothing is installed on the host).

## Where things are

- `shared/src/commonMain`: the app. No `java.*`, no `android.*`. What a phone does in its own way is declared in `phone/` and `ui/Choosers.kt`, and written in `androidMain` **and** `iosMain`. Words that differ are in `phone/Words`.
- `app/`: the shell for Android (alarm, notifications, widget, jobs) and the tests. `ios/`: the shell for iOS; the Xcode project is made from `ios/project.yml` (`scripts/make-xcodeproj.sh`), never by hand.
- Linux compiles all of the Kotlin for iOS, which finds wrong types but not wrong behaviour. Linking, the simulator and Swift need a Mac: `scripts/check-ios.sh`. Say so when something was not run there.
- `wiki/`: the wiki on GitHub, published from here by `wiki.yaml` when `main` changes. A change of what the app does or says belongs there too. Links between pages have no `.md`.

## What must stay true

- **Nothing leaves the phone.** No permission for the network, no library that wants one, no statistics. `checkNoNetwork` fails the build otherwise; do not weaken it. iOS has no such permission: `scripts/verify-app.sh` looks at what the program calls.
- **Backups of every older version can be restored.** The classes in `data/Model.kt` are both the tables and the format of a backup. A new field needs a default value. A default
  never changes, because what has its default is left out of a backup. A changed table needs a Room migration (`shared/schemas/`); an incompatible format a higher `Archive.FORMAT`.
- **A backup of one kind of phone can be read on the other.** `shared/fixtures/` holds two from Android; tests of both read them. Do not make them anew: they stand for the old versions.
- **A backup counts only after it was read again.** Old ones are deleted after that, never before.
- **It has a look of its own**, described in `docs/design.md`: read it before changing a page. Colours, sizes and controls are in `ui/Theme.kt` and `ui/Parts.kt`, gestures in `ui/Fingers.kt`. Use those. Material is not in the app, and `Text` is our own.
- **What can be deleted can be taken back**: at once (`Shell.act`) and for 30 days (`Repo.discard`, `Trash`). What was typed is not lost without a question (`FormPage`).
- **Nothing that grows with the number of entries runs on the main thread** (search, grouping, reading). `BigTest` prints how long things take with 15,000 entries.
- **A late answer closes only its own page**: after something was saved it is `Shell.leave(spot)`, not `Shell.back()`; somebody may have gone on meanwhile.
- **Everything moves in the app's own way**: pages, sheets and questions come and go with what is in `ui/Moves.kt`, not with `AnimatedContent`. The movements count pictures, not the clock (`pace`), or the slow first picture swallows them.
  What holds the pages is not in a `BoxWithConstraints`: it composes only when it is measured, and the old page stays where the new one begins.
- **`Archive.flaw` is asked only before restoring**, never when a backup is made: whatever somebody has typed must be possible to back up.
- **Whoever starts another app for a result uses `Shell.fetch` (Android) or `Shell.open`**, or the app lock shuts the app behind them.

- **Everything that can be tapped is at least 48 dp large and has a name, and every colour can be read** (`AccessTest`). Google's own checker sees nothing of Compose in these tests; its
  silence means nothing.

## Before a commit

A test that fails only sometimes is looked into, not run again until it passes. Tests use the rule from `ui.test.junit4.v2`: the old one delivers results on the wrong thread.


`sh scripts/check.sh`: lint, all tests, no network, and iOS compiles. Lint also finds what Android 10 does not have yet. With `-Pscreenshots=/src/app/build/shots` there are pictures of every page: look at
those of the pages you changed, also `-dark` and `-large`.

The signing key is outside of the repository. Never commit a key or an APK.
