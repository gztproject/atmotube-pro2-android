package com.gztproject.airlibre.core

/** A version with a suffix such as "2.0.0-beta.1" is a pre-release. Returns its name, or null for a stable one. */
fun preReleaseLabel(versionName: String): String? =
    versionName.substringAfter('-', "")
        .takeWhile { it.isLetter() }
        .takeIf { it.isNotEmpty() }
        ?.replaceFirstChar { it.uppercase() }

/**
 * Where this copy of the app came from. [installer] is the package that installed it and
 * [installerLabel] its name on the phone, if Android tells either.
 */
fun installSourceLabel(installer: String?, installerLabel: String?): String = when (installer) {
    null -> "File or computer"
    "com.android.shell" -> "Computer (adb)"
    "dev.imranr.obtainium", "dev.imranr.obtainium.fdroid" -> "Obtainium"
    "org.fdroid.fdroid", "org.fdroid.basic" -> "F-Droid"
    "com.google.android.packageinstaller", "com.android.packageinstaller" -> "File"
    else -> installerLabel?.takeIf { it.isNotBlank() } ?: installer
}
