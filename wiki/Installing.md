All versions are on the [releases page](https://github.com/RayvenClaw/noteket/releases). The [newest one](https://github.com/RayvenClaw/noteket/releases/latest) is usually the right one.

## Android

You need Android 10 or newer.

1. Download `noteket-v….apk` from the newest release, on the phone or on a computer from which you copy it over.
2. Open the file on the phone. Android asks once whether the app you opened it with may install apps.
3. Open noteket.

### Updating

Install the newer APK over the old one. Your data stays. Android accepts an update only if it is signed with the same key as the app that is there, and all releases are.

> **Important:** Do not remove the app to update it. If you do remove it, Android asks whether to keep its data. Backups in `Download/noteket` stay either way.

## iPhone

You need iOS 17 or newer. noteket is not in the App Store. The file `noteket-v…-unsigned.ipa` is not signed, and an iPhone takes only what is, so you sign it yourself:

* **With [AltStore](https://altstore.io) or [Sideloadly](https://sideloadly.io)** and your own Apple ID. It is free, and has to be renewed every 7 days.
* **With Xcode on a Mac**: open `ios/Noteket.xcodeproj`, choose your team under *Signing & Capabilities*, and run it on your phone.

> **Warning:** On an iPhone the backups go with the app if it is removed, unless you have chosen [another folder](Backups#where-they-go).

If a release has no IPA yet, wait a little: it is built on another machine, and takes longer than the APK.

## Checking a download

Next to each file is one that ends in `.sha256`. With both in the same folder:

```sh
sha256sum -c noteket-v1.2.0.apk.sha256
```

On a Mac it is `shasum -a 256 -c`.

An APK can also be checked for who signed it. `apksigner verify --print-certs` must show this SHA-256 digest:

```
d3a3d2a81c148295ab17eb769e9d0c41860ff7f98d0d5bbe89af0e2fa7c8ae9a
```

Next: [First steps](First-steps)
