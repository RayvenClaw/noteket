package at.linuxio.noteket.phone

actual val words = Words(
    backups = "Download/noteket",
    backupsStay = "On this phone. The files stay if the app is removed.",
    elsewhere = "If the phone is lost, so are the files on it. Choose a folder on a memory card, or one that an app like Syncthing copies to your computer.",
    lost = "Your backups lie on this phone only. Choose a folder on a memory card, or one that is copied to your computer, and they are safe there as well.",
    noNetwork = "noteket has no account, no server, no advertising and no statistics. It does not even have the permission to use the internet: Android itself keeps it from sending anything.",
    cloud = "Android's own cloud backup leaves this app out.",
    lock = "Opens with your fingerprint, face or the phone's PIN. The list of recent apps shows nothing of noteket then.",
    hide = "No screenshots", hideHint = "Also hides the app's content among the recent apps.",
    madeWith = "Kotlin, Jetpack Compose and Room (Apache License 2.0), and icons by Lucide (ISC License).",
    licences = usualLicences,
)
