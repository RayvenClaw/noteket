## On any computer

Nothing but docker is needed. The first run builds the toolchain image and downloads the dependencies.

```sh
git clone https://github.com/RayvenClaw/noteket.git
cd noteket
sh scripts/check.sh
```

`check.sh` runs lint and all tests, makes sure that there is no permission for the network, and compiles what is for iOS. It must pass before a commit.

| Command | What it does |
|---|---|
| `sh scripts/check.sh` | Everything above |
| `sh scripts/check.sh -Pscreenshots=/src/app/build/shots` | The same, and pictures of every page: light, dark, with large letters |
| `sh scripts/run.sh ./gradlew …` | Anything else of Gradle in the toolchain image |
| `sh scripts/new-signing-key.sh ~/noteket-key` | Makes a signing key, once. Keep a copy of it |
| `KEY=~/noteket-key sh scripts/build-apk.sh 0.1.0` | The signed APK |

A build signed with your own key cannot be installed over a release, because Android wants the same key. Remove the release first, and take a backup before.

## For iOS

Linux compiles all of the Kotlin for iOS. That finds wrong types but not wrong behaviour. Linking, the simulator and Swift need a Mac with Xcode and a JDK 21:

| Command | What it does |
|---|---|
| `sh scripts/check-ios.sh` | The tests in the simulator |
| `sh scripts/build-ipa.sh 0.1.0` | The IPA, not signed |
| `sh scripts/make-xcodeproj.sh` | Makes the Xcode project anew after a change of `ios/project.yml`; needs XcodeGen |

Without a Mac, run the workflow *ios* on GitHub: *Actions, ios, Run workflow*.

## Tests

They are in `app/src/test` and run without a phone, with Robolectric. Those that need an iPhone are in `shared/src/iosTest` and `ios/NoteketTests`.

* `ScreenTest` goes through the pages, and makes the pictures.
* `AccessTest` makes sure that everything that can be tapped is at least 48 dp large and has a name, and that every colour can be read.
* `ArchiveTest` reads backups of older versions from `shared/fixtures`.
* `BigTest` prints how long things take with 15,000 entries.
* `SmartTest` prints how often warnings, the search and suggestions are right, with made-up pets.

A test that fails only sometimes is looked into, not run again until it passes.
