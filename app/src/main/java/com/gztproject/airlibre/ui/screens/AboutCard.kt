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
import androidx.compose.ui.unit.dp
import androidx.core.content.pm.PackageInfoCompat
import androidx.core.net.toUri
import com.gztproject.airlibre.core.installSourceLabel
import com.gztproject.airlibre.core.preReleaseLabel
import com.gztproject.airlibre.ui.components.appLocale
import java.text.DateFormat
import java.util.Date

private const val REPO_URL = "https://github.com/gztproject/airlibre-pro2-android"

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
    val build = remember { installedBuild(context) }
    val rowColors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)

    SettingsCard {
        Column {
            Column(Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Air Libre", style = MaterialTheme.typography.titleMedium)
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
                    "The open, unofficial companion app for the Atmotube PRO 2. Not affiliated with Atmotube.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
                Spacer(Modifier.height(8.dp))
                InfoRow("Version", build.versionName)
                InfoRow("Build", "${build.versionCode} · ${if (build.debug) "debug" else "release"}")
                InfoRow(
                    "Installed",
                    DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, locale).format(Date(build.updatedAt)),
                )
                InfoRow("Installed from", build.source)
                Text(
                    "Unofficial app for the Atmotube PRO 2. Not affiliated with Atmotube.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
            ListItem(
                headlineContent = { Text("Releases") },
                supportingContent = { Text("What changed in each version") },
                colors = rowColors,
                modifier = Modifier.clickable { openUrl(context, "$REPO_URL/releases") },
            )
            ListItem(
                headlineContent = { Text("Source code") },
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

private fun installedBuild(context: Context): InstalledBuild {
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
        source = installSourceLabel(installer, installerLabel),
    )
}
