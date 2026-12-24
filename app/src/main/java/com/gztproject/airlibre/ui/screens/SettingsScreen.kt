package com.gztproject.airlibre.ui.screens

import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gztproject.airlibre.R
import com.gztproject.airlibre.core.AirLevel
import com.gztproject.airlibre.core.BandCuts
import com.gztproject.airlibre.core.Pollutant
import com.gztproject.airlibre.core.PollutantAlert
import com.gztproject.airlibre.core.alertLevelChoices
import com.gztproject.airlibre.core.defaultCuts
import com.gztproject.airlibre.core.defaultNote
import com.gztproject.airlibre.core.formatCut
import com.gztproject.airlibre.core.levelLabel
import com.gztproject.airlibre.core.parseCut
import com.gztproject.airlibre.core.shorterRetentionDeletes
import com.gztproject.airlibre.data.ThemeMode
import com.gztproject.airlibre.ui.AppViewModel
import com.gztproject.airlibre.ui.components.SectionHeader
import com.gztproject.airlibre.ui.components.ScrollToTopOnReselect
import com.gztproject.airlibre.ui.components.ToggleRow
import com.gztproject.airlibre.ui.components.appLocale
import com.gztproject.airlibre.ui.components.phrase
import java.text.DateFormat
import java.util.Date

private val retentionChoices = listOf(30, 90, 180, 365)

@Composable
fun SettingsScreen(
    vm: AppViewModel,
    contentPadding: PaddingValues,
    reselected: Int,
    notificationsAllowed: Boolean,
    onRequestNotifications: () -> Unit,
    onOpenBridge: () -> Unit,
) {
    val settings = vm.settings
    val autoReconnect by settings.autoReconnect.collectAsStateWithLifecycle()
    val startOnBoot by settings.startOnBoot.collectAsStateWithLifecycle()
    val autoSync by settings.autoSyncHistory.collectAsStateWithLifecycle()
    val themeMode by settings.themeMode.collectAsStateWithLifecycle()
    val dynamicColor by settings.dynamicColor.collectAsStateWithLifecycle()
    val profile by settings.profile.collectAsStateWithLifecycle()
    val widgetPollutants by settings.widgetPollutants.collectAsStateWithLifecycle()
    val retention by settings.retentionDays.collectAsStateWithLifecycle()
    var confirmClear by remember { mutableStateOf(false) }
    // The shorter period waiting for a yes, because it would delete readings.
    var confirmRetention by remember { mutableStateOf<Int?>(null) }
    val stored by vm.storeSummary.collectAsStateWithLifecycle()
    val mqtt by settings.mqtt.collectAsStateWithLifecycle()
    val bridge by vm.bridge.state.collectAsStateWithLifecycle()

    val scroll = rememberScrollState()
    ScrollToTopOnReselect(reselected) { scroll.animateScrollTo(0) }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(scroll)
            .padding(horizontal = 16.dp)
            .padding(top = contentPadding.calculateTopPadding() + 8.dp, bottom = contentPadding.calculateBottomPadding() + 24.dp),
    ) {
        Text(
            stringResource(R.string.settings_title),
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.padding(start = 4.dp, bottom = 4.dp),
        )

        SectionHeader(stringResource(R.string.settings_connection))
        SettingsCard {
            Column {
                SwitchRow(
                    stringResource(R.string.settings_reconnect),
                    stringResource(R.string.settings_reconnect_text),
                    autoReconnect,
                    settings::setAutoReconnect,
                )
                HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                SwitchRow(
                    stringResource(R.string.settings_boot),
                    stringResource(R.string.settings_boot_text),
                    startOnBoot,
                    settings::setStartOnBoot,
                )
                HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                SwitchRow(
                    stringResource(R.string.settings_sync),
                    stringResource(R.string.settings_sync_text),
                    autoSync,
                    settings::setAutoSyncHistory,
                )
            }
        }

        SectionHeader(stringResource(R.string.settings_appearance))
        SettingsCard {
            Column(Modifier.padding(16.dp)) {
                Text(stringResource(R.string.settings_theme), style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(8.dp))
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    val modes = ThemeMode.entries
                    modes.forEachIndexed { index, mode ->
                        SegmentedButton(
                            selected = themeMode == mode,
                            onClick = { settings.setThemeMode(mode) },
                            shape = SegmentedButtonDefaults.itemShape(index, modes.size),
                            icon = {},
                            label = {
                                Text(
                                    stringResource(
                                        when (mode) {
                                            ThemeMode.SYSTEM -> R.string.theme_system
                                            ThemeMode.LIGHT -> R.string.theme_light
                                            ThemeMode.DARK -> R.string.theme_dark
                                        },
                                    ),
                                )
                            },
                        )
                    }
                }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                SwitchRow(
                    stringResource(R.string.settings_wallpaper),
                    stringResource(R.string.settings_wallpaper_text),
                    dynamicColor,
                    settings::setDynamicColor,
                )
            }
        }

        SectionHeader(stringResource(R.string.settings_smart_home))
        SettingsCard {
            ListItem(
                headlineContent = { Text("Home Assistant") },
                supportingContent = {
                    Text(
                        when {
                            !mqtt.enabled -> stringResource(R.string.settings_bridge_off)
                            bridge.connected -> stringResource(R.string.settings_bridge_sending, mqtt.host)
                            else -> bridge.problem ?: stringResource(R.string.settings_bridge_connecting, mqtt.host)
                        },
                    )
                },
                colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                modifier = Modifier.clickable(onClick = onOpenBridge),
            )
        }

        SectionHeader(stringResource(R.string.settings_alerts))
        SettingsCard {
            Column(Modifier.padding(vertical = 8.dp)) {
                if (!notificationsAllowed) {
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.settings_notifications_off)) },
                        supportingContent = { Text(stringResource(R.string.settings_notifications_text)) },
                        trailingContent = { TextButton(onClick = onRequestNotifications) { Text(stringResource(R.string.action_allow)) } },
                        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    )
                    HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                }
                Pollutant.entries.forEach { pollutant ->
                    AlertRow(
                        pollutant = pollutant,
                        alert = profile.alerts[pollutant] ?: PollutantAlert(),
                        onChange = { alert ->
                            if (alert.enabled && !notificationsAllowed) onRequestNotifications()
                            settings.setProfile(profile.copy(alerts = profile.alerts + (pollutant to alert)))
                        },
                    )
                }
            }
        }

        SectionHeader(stringResource(R.string.settings_levels))
        Text(
            stringResource(R.string.settings_levels_text),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 4.dp, bottom = 8.dp),
        )
        SettingsCard {
            Column {
                Pollutant.entries.forEachIndexed { index, pollutant ->
                    if (index > 0) HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                    BandEditor(
                        pollutant = pollutant,
                        cuts = profile.cuts[pollutant] ?: defaultCuts(pollutant),
                        onSave = { cuts -> settings.setProfile(profile.copy(cuts = profile.cuts + (pollutant to cuts))) },
                    )
                }
            }
        }

        SectionHeader(stringResource(R.string.settings_widget))
        SettingsCard {
            Column(Modifier.padding(16.dp)) {
                Text(
                    stringResource(R.string.settings_widget_values),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                ChipFlow {
                    Pollutant.entries.forEach { pollutant ->
                        val selected = pollutant in widgetPollutants
                        FilterChip(
                            selected = selected,
                            onClick = {
                                val next = if (selected) widgetPollutants - pollutant else widgetPollutants + pollutant
                                if (next.isNotEmpty()) settings.setWidgetPollutants(next)
                            },
                            label = { Text(pollutant.label) },
                        )
                    }
                }
            }
        }

        SectionHeader(stringResource(R.string.settings_data))
        SettingsCard {
            Column(Modifier.padding(16.dp)) {
                Text(stringResource(R.string.settings_keep), style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(8.dp))
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    retentionChoices.forEachIndexed { index, days ->
                        SegmentedButton(
                            selected = retention == days,
                            onClick = {
                                val deletes = shorterRetentionDeletes(
                                    newDays = days,
                                    currentDays = retention,
                                    oldestMs = stored?.oldest,
                                    storeKnown = stored != null,
                                    nowMs = System.currentTimeMillis(),
                                )
                                if (deletes) confirmRetention = days else settings.setRetentionDays(days)
                            },
                            shape = SegmentedButtonDefaults.itemShape(index, retentionChoices.size),
                            icon = {},
                            label = { Text(retentionLabel(days)) },
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                TextButton(onClick = { confirmClear = true }) {
                    Text(stringResource(R.string.settings_delete_all), color = MaterialTheme.colorScheme.error)
                }
            }
        }

        SectionHeader(stringResource(R.string.settings_about))
        AboutCard()
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text(stringResource(R.string.settings_delete_all_title)) },
            text = { Text(stringResource(R.string.settings_delete_all_text)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmClear = false
                    vm.clearData()
                }) { Text(stringResource(R.string.action_delete), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }

    confirmRetention?.let { days ->
        val locale = appLocale()
        val oldest = stored?.oldest?.let { DateFormat.getDateInstance(DateFormat.MEDIUM, locale).format(Date(it)) }
        AlertDialog(
            onDismissRequest = { confirmRetention = null },
            title = {
                Text(
                    if (days >= 365) {
                        stringResource(R.string.settings_delete_older_year)
                    } else {
                        pluralStringResource(R.plurals.settings_delete_older_days, days, days)
                    },
                )
            },
            text = {
                Text(
                    stringResource(R.string.settings_delete_older_text) +
                        (oldest?.let { " " + stringResource(R.string.settings_delete_older_oldest, it) } ?: "") +
                        " " + stringResource(R.string.settings_delete_older_export),
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmRetention = null
                    settings.setRetentionDays(days)
                }) { Text(stringResource(R.string.action_delete), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmRetention = null }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
}

@Composable
private fun retentionLabel(days: Int): String = if (days >= 365) {
    stringResource(R.string.settings_retention_year)
} else {
    pluralStringResource(R.plurals.settings_retention_days, days, days)
}

@Composable
private fun SwitchRow(title: String, text: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = { Text(text) },
        // The row is the switch: one item for a screen reader, and the switch takes no taps of its own.
        trailingContent = { Switch(checked = checked, onCheckedChange = null) },
        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        modifier = Modifier.toggleable(value = checked, role = Role.Switch, onValueChange = onChange),
    )
}

@Composable
private fun AlertRow(pollutant: Pollutant, alert: PollutantAlert, onChange: (PollutantAlert) -> Unit) {
    Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
        ToggleRow(
            pollutant.label,
            checked = alert.enabled,
            onChange = { onChange(alert.copy(enabled = it)) },
            style = MaterialTheme.typography.bodyLarge,
        )
        AnimatedVisibility(alert.enabled) {
            Column {
                Text(
                    stringResource(R.string.settings_notify_from),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                ChipFlow {
                    alertLevelChoices.forEach { level ->
                        FilterChip(
                            selected = alert.from == level,
                            onClick = { onChange(alert.copy(from = level)) },
                            label = { Text(phrase(levelLabel(level))) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BandEditor(pollutant: Pollutant, cuts: BandCuts, onSave: (BandCuts) -> Unit) {
    var expanded by rememberSaveable(pollutant) { mutableStateOf(false) }
    val values = listOf(cuts.goodBelow, cuts.fairBelow, cuts.moderateBelow, cuts.poorBelow, cuts.veryPoorBelow)
    var texts by remember(cuts) { mutableStateOf(values.map(::formatCut)) }
    val parsed = texts.map(::parseCut)
    val candidate = if (parsed.all { it != null }) {
        BandCuts(parsed[0]!!, parsed[1]!!, parsed[2]!!, parsed[3]!!, parsed[4]!!).validated()
    } else {
        null
    }
    val labels = listOf(AirLevel.FAIR, AirLevel.MODERATE, AirLevel.POOR, AirLevel.VERY_POOR, AirLevel.EXTREMELY_POOR)

    Column {
        ListItem(
            headlineContent = { Text("${pollutant.label} (${pollutant.unit})") },
            supportingContent = { Text(values.joinToString(" · ") { formatCut(it) }) },
            trailingContent = { Icon(if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, contentDescription = null) },
            colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
            modifier = Modifier.clickable { expanded = !expanded },
        )
        AnimatedVisibility(expanded) {
            Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp)) {
                labels.forEachIndexed { index, level ->
                    OutlinedTextField(
                        value = texts[index],
                        onValueChange = { new -> texts = texts.toMutableList().also { it[index] = new } },
                        label = { Text(levelStartLabel(level)) },
                        suffix = { Text(pollutant.unit) },
                        singleLine = true,
                        isError = parsed[index] == null,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 6.dp),
                    )
                }
                if (candidate == null) {
                    Text(
                        stringResource(R.string.settings_band_invalid),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                Text(
                    phrase(defaultNote(pollutant)),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = {
                        val defaults = defaultCuts(pollutant)
                        onSave(defaults)
                        texts = listOf(defaults.goodBelow, defaults.fairBelow, defaults.moderateBelow, defaults.poorBelow, defaults.veryPoorBelow)
                            .map(::formatCut)
                    }) { Text(stringResource(R.string.action_reset)) }
                    Spacer(Modifier.width(8.dp))
                    TextButton(
                        onClick = {
                            candidate?.let {
                                onSave(it)
                                expanded = false
                            }
                        },
                        enabled = candidate != null && candidate != cuts,
                    ) { Text(stringResource(R.string.action_save)) }
                }
            }
        }
    }
}

/** Label of the field with the value [level] starts at. */
@Composable
private fun levelStartLabel(level: AirLevel): String = when (level) {
    AirLevel.FAIR -> stringResource(R.string.settings_from_fair)
    AirLevel.MODERATE -> stringResource(R.string.settings_from_moderate)
    AirLevel.POOR -> stringResource(R.string.settings_from_poor)
    AirLevel.VERY_POOR -> stringResource(R.string.settings_from_very_poor)
    AirLevel.EXTREMELY_POOR -> stringResource(R.string.settings_from_extremely_poor)
    // No field asks where these two start.
    AirLevel.GOOD, AirLevel.UNKNOWN -> phrase(levelLabel(level))
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChipFlow(content: @Composable () -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { content() }
}
