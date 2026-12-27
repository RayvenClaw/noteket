## Nothing leaves the phone

* **Android**: the app does not have the permission to use the internet, so Android itself keeps it from sending anything. The build fails if a library ever brings that permission in.
* **iOS** knows no such permission. There the app contains nothing that could open a connection, and each build is searched for it.
* There is no account, no server, no advertising and no statistics.
* Google's cloud backup and iCloud's backup leave the app out.
* Pictures are written anew when they are added, without the place and the camera they came from.

Calling, maps, mail, the calendar, sharing and the link to the source code open **another app**, and only when you tap on them. What that app does with it is up to that app.

## What the app may do on Android

| Permission | What for |
|---|---|
| Notifications | Reminders |
| Exact alarms | Medicine is told at its minute |
| Start after a restart | Reminders are set again |
| Biometrics | The app lock. The phone asks; the app learns only whether it was right |

## App lock

Under *Settings, Security*. noteket then opens with your fingerprint, face or the phone's PIN. It locks at once, after 30 seconds, 5 minutes or 15 minutes. The phone needs a screen lock of its own.

While the lock is on, the list of recent apps shows nothing of noteket, and the widget says only how much is due.

*No screenshots* forbids them on Android. An iPhone does not let an app do that; there you can only hide what the app switcher shows.

The lock is about who opens the app. Backups are files outside of it, so give them a [passphrase](Backups#passphrase) if others could get at them.

## Nothing gets lost

* What you delete can be undone at once, and brought back under *Settings, Recently deleted* for 30 days, with its pictures.
* Leaving a form with something typed asks first.
* Each change is saved completely or not at all.

## Something wrong?

Please open an [issue](https://github.com/RayvenClaw/noteket/issues). Do not attach a backup: it holds everything you have written down.
