package at.linuxio.noteket.phone

import platform.UIKit.UIDevice

actual val words = Words(
    backups = "On My ${UIDevice.currentDevice.model}/noteket",
    backupsStay = "On this phone, to be seen in the app Files. They go if the app is removed, so choose a folder of your own.",
    elsewhere = "If the phone is lost, or the app is removed, so are the files there. Choose another folder in the app Files, on a USB stick for example, or copy the files to your computer with a cable.",
    lost = "Your backups lie on this phone only, and go with the app if it is removed. Choose a folder outside of the app, or one on a USB stick, and they are safe there as well.",
    noNetwork = "noteket has no account, no server, no advertising and no statistics. There is nothing in it that uses the internet.",
    cloud = "iCloud's backup of the phone leaves this app out.",
    lock = "Opens with Face ID, Touch ID or the phone's code. The app switcher shows nothing of noteket then.",
    hide = "Hide in the app switcher", hideHint = "Also without a lock. An iPhone does not let an app forbid screenshots.",
    madeWith = "Kotlin, Compose Multiplatform and Room (Apache License 2.0), and icons by Lucide (ISC License).",
    licences = usualLicences + appleLicences,
)
