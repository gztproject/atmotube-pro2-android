package com.gztproject.airlibre.ui.screens

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.pm.PackageInfoCompat
import androidx.core.net.toUri
import com.gztproject.airlibre.R
import com.gztproject.airlibre.core.Phrasebook
import com.gztproject.airlibre.core.installSourceLabel
import com.gztproject.airlibre.core.preReleaseLabel
import com.gztproject.airlibre.ui.components.appClockPattern
import com.gztproject.airlibre.ui.components.appLocale
import com.gztproject.airlibre.ui.components.formatDateTime
import com.gztproject.airlibre.ui.components.phrases

// The repository kept its name when the app was renamed to Air Libre.
private const val REPO_URL = "https://github.com/gztproject/atmotube-pro2-android"

private data class InstalledBuild(
    val versionName: String,
    val versionCode: Long,
    val debug: Boolean,
    val updatedAt: Long,
    val source: String,
)

/** Which build is running, when it was installed and from where. */
@Composable
fun AboutCard() {
    val context = LocalContext.current
    val locale = appLocale()
    val phrases = phrases()
    val build = remember(phrases) { installedBuild(context, phrases) }
    val rowColors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)

    SettingsCard {
        Column {
            Column(Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.app_name), style = MaterialTheme.typography.titleMedium)
                    preReleaseLabel(build.versionName)?.let { label ->
                        Spacer(Modifier.width(8.dp))
                        Text(
                            label,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier
                                .background(MaterialTheme.colorScheme.tertiaryContainer, CircleShape)
                                .padding(horizontal = 10.dp, vertical = 3.dp),
                        )
                    }
                }
                Text(
                    stringResource(R.string.about_tagline),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
                Spacer(Modifier.height(8.dp))
                InfoRow(stringResource(R.string.about_version), build.versionName)
                InfoRow(stringResource(R.string.about_build), "${build.versionCode} · ${if (build.debug) "debug" else "release"}")
                InfoRow(
                    stringResource(R.string.about_installed),
                    formatDateTime(build.updatedAt, locale, appClockPattern()),
                )
                InfoRow(stringResource(R.string.about_installed_from), build.source)
                InfoRow(stringResource(R.string.about_license), "GPL-3.0-or-later")
            }
            ListItem(
                headlineContent = { Text(stringResource(R.string.about_releases)) },
                supportingContent = { Text(stringResource(R.string.about_releases_text)) },
                colors = rowColors,
                modifier = Modifier.clickable { openUrl(context, "$REPO_URL/releases") },
            )
            ListItem(
                headlineContent = { Text(stringResource(R.string.about_source)) },
                supportingContent = { Text(REPO_URL.removePrefix("https://")) },
                colors = rowColors,
                modifier = Modifier.clickable { openUrl(context, REPO_URL) },
            )
        }
    }
}

private fun openUrl(context: Context, url: String) {
    // A phone without a browser has nothing to open it with.
    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, url.toUri())) }
}

private fun installedBuild(context: Context, phrases: Phrasebook): InstalledBuild {
    val packages = context.packageManager
    val info = packages.getPackageInfo(context.packageName, 0)
    val installer = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            packages.getInstallSourceInfo(context.packageName).installingPackageName
        } else {
            @Suppress("DEPRECATION")
            packages.getInstallerPackageName(context.packageName)
        }
    }.getOrNull()
    val installerLabel = installer?.let {
        runCatching { packages.getApplicationLabel(packages.getApplicationInfo(it, 0)).toString() }.getOrNull()
    }
    return InstalledBuild(
        versionName = info.versionName.orEmpty(),
        versionCode = PackageInfoCompat.getLongVersionCode(info),
        debug = context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0,
        updatedAt = info.lastUpdateTime,
        source = installSourceLabel(installer, installerLabel, phrases),
    )
}
