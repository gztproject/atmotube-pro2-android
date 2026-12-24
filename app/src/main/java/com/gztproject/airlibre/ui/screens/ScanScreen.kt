package com.gztproject.airlibre.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Air
import androidx.compose.material.icons.outlined.Bluetooth
import androidx.compose.material.icons.outlined.BluetoothDisabled
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.res.stringResource
import com.gztproject.airlibre.R
import com.gztproject.airlibre.ui.AppViewModel
import com.gztproject.airlibre.ui.FoundDevice
import com.gztproject.airlibre.ui.components.BrandMark
import com.gztproject.airlibre.ui.components.NoticeCard
import com.gztproject.airlibre.ui.components.ToggleRow

/**
 * Finds and picks an Atmotube. Shown as the first screen while no device is saved, and from the
 * Device tab to switch devices ([onClose] is then the back action).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScanScreen(
    vm: AppViewModel,
    hasPermissions: Boolean,
    onRequestPermissions: () -> Unit,
    onEnableBluetooth: () -> Unit,
    onClose: (() -> Unit)?,
    onPicked: () -> Unit,
) {
    val found by vm.found.collectAsStateWithLifecycle()
    val scanning by vm.scanning.collectAsStateWithLifecycle()
    val scanError by vm.scanError.collectAsStateWithLifecycle()
    val bluetoothOn by vm.controller.bluetoothOn.collectAsStateWithLifecycle()
    var showAll by rememberSaveable { mutableStateOf(false) }
    val ready = hasPermissions && bluetoothOn

    LaunchedEffect(ready) {
        if (ready) vm.startScan() else vm.stopScan()
    }
    DisposableEffect(Unit) { onDispose { vm.stopScan() } }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            if (onClose != null) {
                TopAppBar(
                    title = { Text(stringResource(R.string.scan_title)) },
                    navigationIcon = {
                        IconButton(onClick = onClose) {
                            Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = stringResource(R.string.action_back))
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                )
            }
        },
    ) { padding ->
        val shown = if (showAll) found else found.filter { it.isAtmotube }
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (onClose == null) {
                item {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .padding(top = 40.dp, bottom = 24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        BrandMark(size = 80.dp)
                        Spacer(Modifier.height(20.dp))
                        Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineMedium)
                        Spacer(Modifier.height(8.dp))
                        Text(
                            stringResource(R.string.scan_welcome),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }

            when {
                !hasPermissions -> item {
                    NoticeCard(
                        title = stringResource(R.string.scan_allow_title),
                        text = stringResource(R.string.scan_allow_text),
                        icon = Icons.Outlined.Bluetooth,
                        action = { Button(onClick = onRequestPermissions) { Text(stringResource(R.string.action_allow)) } },
                    )
                }
                !bluetoothOn -> item {
                    NoticeCard(
                        title = stringResource(R.string.bluetooth_off_title),
                        text = stringResource(R.string.scan_bluetooth_off_text),
                        icon = Icons.Outlined.BluetoothDisabled,
                        action = { Button(onClick = onEnableBluetooth) { Text(stringResource(R.string.scan_turn_on)) } },
                    )
                }
                else -> {
                    item {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 4.dp)) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    stringResource(if (scanning) R.string.scan_looking else R.string.scan_nearby),
                                    style = MaterialTheme.typography.titleMedium,
                                )
                                Text(
                                    stringResource(R.string.scan_hint),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (scanning) {
                                CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.5.dp)
                            } else {
                                FilledTonalButton(onClick = vm::startScan) { Text(stringResource(R.string.scan_scan)) }
                            }
                        }
                    }
                    scanError?.let { error ->
                        item {
                            NoticeCard(
                                title = stringResource(R.string.scan_problem),
                                text = error,
                                icon = Icons.Outlined.ErrorOutline,
                                tone = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                    items(shown, key = { it.device.address }) { device ->
                        DeviceRow(device) {
                            vm.connect(device)
                            onPicked()
                        }
                    }
                    if (shown.isEmpty() && !scanning) {
                        item {
                            Text(
                                stringResource(if (found.isEmpty()) R.string.scan_none else R.string.scan_no_atmotube),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 12.dp),
                            )
                        }
                    }
                    item {
                        ToggleRow(
                            stringResource(R.string.scan_show_all),
                            checked = showAll,
                            onChange = { showAll = it },
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DeviceRow(device: FoundDevice, onClick: () -> Unit) {
    Card(
        onClick = onClick,
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(
            containerColor = if (device.isAtmotube) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surface),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    if (device.isAtmotube) Icons.Outlined.Air else Icons.Outlined.Bluetooth,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(device.name, style = MaterialTheme.typography.titleMedium)
                Text(device.device.address, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            SignalBars(device.rssi, MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.outlineVariant)
        }
    }
}

@Composable
private fun SignalBars(rssi: Int, on: Color, off: Color) {
    val bars = when {
        rssi >= -60 -> 4
        rssi >= -70 -> 3
        rssi >= -80 -> 2
        else -> 1
    }
    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        for (i in 1..4) {
            Box(
                Modifier
                    .width(4.dp)
                    .height((4 + i * 4).dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(if (i <= bars) on else off),
            )
        }
    }
}
