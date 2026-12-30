# noteket

An app about your pets, for Android and iOS: age, weight, health, food, vet visits, vaccinations, medicine, care, photos and what it all costs.
Everything stays on the phone. There is no account, no server, no advertising and no statistics, and the app **does not have the permission to use
the internet**, so Android itself keeps it from sending anything. iOS knows no such permission; there the app contains nothing that could open a connection, and each build is searched for it.

| | | | |
|---|---|---|---|
| ![Home](docs/home.png) | ![Planner](docs/planner.png) | ![A pet](docs/pet.png) | ![Weight](docs/weight.png) |

It has the same colours and the same controls everywhere, light and dark, and the four main pages and what adds something are near the thumb. How it looks and moves is written down in
[`docs/design.md`](docs/design.md).

**How to use it** is in the [wiki](https://github.com/RayvenClaw/noteket/wiki): first steps, every part of the app, backups, moving to another phone, and what to do if something does not work.

## What it does

* **Pets**: any animal, with photo, breed, age (also in human years for cats and dogs), microchip, passport, insurance, allergies, lasting conditions, target weight, and what a
  sitter should know. A pet that died or moved away keeps its page, without reminders.
* **Diary**: weight, vet visits, vaccinations, parasite control, medicine, symptoms, measurements (temperature, breaths at rest, blood sugar, …), appetite, care, heat, purchases and moments.
  Each with **pictures and PDFs**, one entry for several pets if you like, searchable, with costs.
* **Weight**: a chart with the target as a band, body condition from 1 to 9, and weighing on your own arm. It tells you when a pet loses 5 % within a month or so, 10 % within a quarter, or 8 % within a year. It asks when a weight looks like a typing mistake.
* **Planner**: appointments, tablets twice a day, nails every six weeks. As a list or a calendar, with reminders before, at the minute, and every hour until it is done if it must not be
  forgotten. A tap ticks it off, in the notification too, and what was done some days ago can be ticked off for that day. Vaccinations and parasite control plan their next time by themselves.
* **Breaths at rest** are counted by tapping along, without a clock. A **symptom** shows how often it came in the last twelve months, and a dog's **heat** when the next one is likely.
* **Medicine** counts what is left in the package, **food** what is left in the cupboard, also if several pets eat from it, and the phone says so before it runs out.
* **Questions for the vet** are jotted down as they come to mind. They show up on the day of the visit, and what the vet says is kept with the visit.
* **Report**: a PDF for the vet or for a sitter, with what you choose. The one for the vet begins with your questions, with room to write the answers.
* **Contacts** for a call, the way or a mail, those for emergencies on top. **Expenses** by month, purpose and pet.
* **Search** finds entries, pets, plans, questions, contacts and food, by any words in them, also a chip number or a phone number, and forgives a typing mistake.
* **Quick**: push a plan to the right to tick it off or put it off to another day, swipe between the parts of a pet's page and from one entry to the next, enter the same thing again with one tap, plan or add
  something right from a day in the calendar. *Save* says what is missing.
* **Pictures** and PDFs also go with a food, a reminder, a contact or a question for the vet: the package of a medicine stands beside it in the planner. Move and enlarge one until the face is in the frame, take any of an entry as the pet's picture, go from a picture to what it belongs to.
* For a pet from a shelter the **age** is enough if nobody knows the birthday.
* **Settings** for the look, the first page, what the start page and lists show and in which order, reminders, units and security.
* A widget with what is due next, shortcuts on the app's icon, and "share" from other apps to add a photo or a PDF.

## Backups

They are made by themselves from the first day on, without setting up anything: every day (or week) on which something has changed, as one file with
everything, into `Download/noteket`. Those files stay when the app is removed.

* **Checked**: each backup is read again from where it lies, and every picture compared with its checksum, before it counts and before an old one is deleted.
* **Kept**: the newest five (or as many as you choose), and the last one of each of the three months before. Several phones can use the same folder.
* **Elsewhere**: choose a folder on a memory card, or one that an app like Syncthing copies to your computer. On the phone alone a backup does not help if the phone is lost.
* **Encrypted** if you set a passphrase: AES-256-GCM, with a key made by PBKDF2-HMAC-SHA256 (600 000 rounds). [`Crypt.kt`](shared/src/commonMain/kotlin/at/linuxio/noteket/backup/Crypt.kt) describes the format, and
  [`scripts/decrypt.py`](scripts/decrypt.py) opens such a file on a computer without the app. Without the passphrase nobody can, so write it down.
* **Readable** without the app if you do not: an ordinary ZIP file with `noteket.json` and your pictures.
* **Told**: if backups do not work, the start page says so and why, and after two days a notification does.
* **Restoring** shows what is in a backup first, changes everything in one step or nothing, and can be undone.

After a new installation choose *Restore a backup instead*, *Choose a file*, and pick the newest one from `Download/noteket`.

## Nothing gets lost

* What you delete can be undone at once, and brought back from *Settings, Recently deleted* for 30 days, with its pictures.
* Leaving a form with something typed asks first. Each change is saved completely or not at all.
* If you remove the app, Android asks whether to keep its data.

## Privacy, in detail

* No permission for the network; the build fails if a dependency ever brings one in (`checkNoNetwork` in [`app/build.gradle.kts`](app/build.gradle.kts)).
* Pictures are written anew when they are added: at most 2560 pixels, and without the place and the camera they came from.
* Google's cloud backup of Android gets nothing. Moving to a new phone directly from the old one works.
* **App lock**, if you want: noteket opens with your finger, face or PIN, half a minute after you have left it, or as soon as you choose. The phone itself asks, and the app learns only whether it was right.
  While it is on, the list of recent apps shows nothing, and the widget only says how much is due. Screenshots can be forbidden as well.
* A backup from elsewhere is looked at before anything of it is used: it cannot name files outside of the app, and what is impossible is refused.
* Calling, maps, mail, the calendar, sharing and the link to the source code open another app, and only when you tap on them.

## On an iPhone

The same app from the same code, for iOS 17 or newer. A backup of one kind of phone can be restored on the other, encrypted ones too. Some things are different, because iOS is:

* **Backups** go to *On My iPhone/noteket*, which the app Files shows, and a computer at the other end of a cable. **They go with the app if it is removed**, so choose another folder, e.g. on a USB stick. A folder in iCloud is refused.
  They are made when you leave the app, and at night while the phone is charged.
* **Reminders**: iOS keeps the next 60 of them. They are handed over anew whenever the app runs; whoever does not open it for a very long time, with very many plans, gets no more after those.
* iCloud's backup of the phone, and that of a computer, leave the app out. To move to a new iPhone, take a backup along.
* Screenshots cannot be forbidden; what the app switcher shows can be hidden.
* There is no widget, and no entry in the share sheet of other apps. *Open in noteket* does the same for one picture or PDF.

## Installing

Android 10 or newer. Copy `noteket-v….apk` to the phone and open it.

### Installing on an iPhone

`noteket-v…-unsigned.ipa` is not signed, and an iPhone takes only what is. Sign it with your own Apple ID, e.g. with [AltStore](https://altstore.io) or [Sideloadly](https://sideloadly.io) (free, to be renewed every 7 days), or
open `ios/Noteket.xcodeproj` in Xcode, choose your team under *Signing & Capabilities*, and run it. The App Store and TestFlight need a paid membership of Apple.

## Developing

Nothing but docker is needed; the first run builds the toolchain image and downloads the dependencies.

```sh
sh scripts/check.sh                                       # lint, all tests, no network permission, and iOS can be compiled
sh scripts/check.sh -Pscreenshots=/src/app/build/shots    # and pictures of every page, light, dark and with large letters
sh scripts/new-signing-key.sh ~/noteket-key               # once; keep a copy of it
KEY=~/noteket-key sh scripts/build-apk.sh 0.1.0           # the signed APK
```

For iOS everything can be written and compiled with docker as well, but only a Mac with Xcode and a JDK 21 can put the app together and run it:

```sh
sh scripts/check-ios.sh                                   # the tests in the simulator
sh scripts/build-ipa.sh 0.1.0                             # the IPA, not signed
sh scripts/make-xcodeproj.sh                              # after a change of ios/project.yml; needs XcodeGen
```

Android installs an update only if it is signed with the same key as the app that is there, so do not lose it.

### Releasing

`git tag v1.2.3 && git push github v1.2.3` is all; GitHub builds both apps, and the version comes from the tag:

* [`apk.yaml`](.github/workflows/apk.yaml) runs the checks, builds and signs `noteket-v1.2.3.apk`, and attaches it to the release of the tag.
* [`ios.yaml`](.github/workflows/ios.yaml) runs the tests in the simulator on a Mac, builds `noteket-v1.2.3-unsigned.ipa` and attaches it to the same release. It needs no secret.

The APK needs these secrets of the repository (*Settings, Secrets and variables, Actions*):

| Secret | Value |
|---|---|
| `ANDROID_KEYSTORE_BASE64` | `base64 -w0 ~/noteket-key/noteket.p12` |
| `ANDROID_KEYSTORE_PASSWORD` | `cat ~/noteket-key/password` |

Without them, or with another key than that of the earlier releases, it stops before it builds; `CERTIFICATE` in the workflow says which one it is. *Actions, Run workflow* builds either app
without a release, and the APK without the key. That iOS still compiles is checked by `scripts/check.sh` too.

The code is in `shared/`: `commonMain` is the app, `androidMain` and `iosMain` are what each phone does in its own way. `app/` is the shell for Android with its alarm, notifications and widget, and all tests that need no iPhone;
`ios/` is the one for iOS, with a few lines of Swift.

| Folder | What is in it |
|---|---|
| `phone/` | what the app needs of a phone, as interfaces: files, ZIP, cryptography, numbers, pictures, other apps |
| `data/` | the tables, the database, pictures, settings; `Repo` is the only way to change something |
| `logic/` | everything that can be computed without a phone: ages, schedules, reminders, stocks, weights |
| `backup/` | the format of backups, encryption, the places they go to, and the job that makes them |
| `remind/` | the one alarm for the next thing to tell, notifications, the widget |
| `report/` | the PDF |
| `ui/` | the pages; `Theme.kt` and `Parts.kt` are the look of the app, `Moves.kt` and `Fingers.kt` how it moves, all of it after [`docs/design.md`](docs/design.md) |

A new field needs a default value, because older backups do not have it, and a Room migration.

Known limits: the app speaks English only (numbers and currency follow the phone; weeks begin on Monday). Some manufacturers stop background work of all apps; backups are then made when you leave the app.

## Responsible AI disclosure

Much of this repository was written with the help of AI coding tools. Most of the critical code, such as the app lock, the encryption, the backups and restoring them, and anything that changes or
deletes what you have entered, was reviewed by hand, to the best of my ability. Not every line was. If something looks wrong, please say so in an [issue](https://github.com/RayvenClaw/noteket/issues).

## Licence

Copyright (C) 2026 RayvenClaw

noteket is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, **version 3 only**
(`GPL-3.0-only`), see [`LICENSE`](LICENSE). It comes without any warranty.

What it is made with keeps its own licence. The app shows them under *Settings, About*:

| What | Licence |
|---|---|
| In the app: Kotlin and its libraries, AndroidX, Jetpack Compose, Compose Multiplatform, Room, Guava's ListenableFuture, JSpecify, Skiko (iOS) | Apache-2.0 |
| In the app, inside Kotlin's dates and times: ThreeTenBp | BSD-3-Clause: [`licences/threetenbp.txt`](licences/threetenbp.txt) |
| In the app, inside Kotlin: parts of GWT and Guava, on iOS of Apache Harmony | Apache-2.0: [`licences/kotlin.txt`](licences/kotlin.txt) |
| In the app for iOS, inside Skiko: Skia, ICU, HarfBuzz, libpng, libjpeg-turbo, libwebp, Expat, zlib, Wuffs, the font Spider Symbol | each its own: [`licences/ios/`](licences/ios) |
| In the app: the other icons | our own, like the app |
| In the app: the icons of animals and health, from [Lucide](https://lucide.dev) | ISC, some MIT: [`licences/lucide.txt`](licences/lucide.txt) |
| In this repository: the Gradle wrapper | Apache-2.0 |
| For the tests only, in no app: Robolectric, Roborazzi, JUnit, Hamcrest and what they need | MIT, Apache-2.0, EPL-1.0, BSD-3-Clause and others |
