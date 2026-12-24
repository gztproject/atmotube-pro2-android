package com.gztproject.airlibre.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.res.stringResource
import com.gztproject.airlibre.R
import com.gztproject.airlibre.core.HomeAssistant
import com.gztproject.airlibre.data.MqttConfig
import com.gztproject.airlibre.ui.AppViewModel
import com.gztproject.airlibre.ui.components.SectionHeader
import com.gztproject.airlibre.ui.components.ToggleRow
import com.gztproject.airlibre.ui.components.relativeTime

/** Where to send readings for Home Assistant, and whether that is working. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BridgeScreen(vm: AppViewModel, onBack: () -> Unit) {
    val saved by vm.settings.mqtt.collectAsStateWithLifecycle()
    val state by vm.bridge.state.collectAsStateWithLifecycle()
    val device by vm.settings.device.collectAsStateWithLifecycle()

    var host by rememberSaveable { mutableStateOf(saved.host) }
    var port by rememberSaveable { mutableStateOf(saved.port.toString()) }
    var tls by rememberSaveable { mutableStateOf(saved.tls) }
    var user by rememberSaveable { mutableStateOf(saved.user) }
    var password by rememberSaveable { mutableStateOf(saved.password) }
    var prefix by rememberSaveable { mutableStateOf(saved.prefix) }

    val portNumber = port.toIntOrNull()?.takeIf { it in 1..65535 }
    val edited = MqttConfig(saved.enabled, host.trim(), portNumber ?: saved.port, tls, user.trim(), password, HomeAssistant.cleanPrefix(prefix))
    val valid = host.isNotBlank() && portNumber != null

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text("Home Assistant") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = stringResource(R.string.action_back)) }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp)),
        ) {
            SettingsCard {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ToggleRow(
                        stringResource(R.string.bridge_send),
                        checked = saved.enabled,
                        onChange = { on -> vm.settings.setMqtt(edited.copy(enabled = on)) },
                        enabled = valid || saved.enabled,
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Note(stringResource(R.string.bridge_intro))
                    val status = when {
                        !saved.enabled -> stringResource(R.string.bridge_status_off)
                        device == null -> stringResource(R.string.bridge_status_no_device)
                        state.connected && state.lastPublishedAt > 0 -> stringResource(R.string.bridge_status_sent, relativeTime(state.lastPublishedAt))
                        state.connected -> stringResource(R.string.bridge_status_waiting)
                        else -> state.problem ?: stringResource(R.string.bridge_status_connecting)
                    }
                    InfoRow(stringResource(R.string.bridge_status), status)
                }
            }

            SectionHeader(stringResource(R.string.bridge_broker))
            SettingsCard {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = host,
                        onValueChange = { host = it },
                        label = { Text(stringResource(R.string.bridge_address)) },
                        placeholder = { Text(stringResource(R.string.bridge_address_hint)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = port,
                        onValueChange = { port = it.filter(Char::isDigit).take(5) },
                        label = { Text(stringResource(R.string.bridge_port)) },
                        isError = portNumber == null,
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    ToggleRow(
                        stringResource(R.string.bridge_tls),
                        checked = tls,
                        onChange = { on ->
                            tls = on
                            // Follow the usual port unless another one was typed.
                            if (on && port == "1883") port = "8883"
                            if (!on && port == "8883") port = "1883"
                        },
                    )
                    if (!tls) {
                        Note(stringResource(R.string.bridge_tls_off_note))
                    } else {
                        Note(stringResource(R.string.bridge_tls_on_note))
                    }
                    OutlinedTextField(
                        value = user,
                        onValueChange = { user = it },
                        label = { Text(stringResource(R.string.bridge_user)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text(stringResource(R.string.bridge_password)) },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = prefix,
                        onValueChange = { prefix = it },
                        label = { Text(stringResource(R.string.bridge_prefix)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    device?.let {
                        Note(stringResource(R.string.bridge_topics_note, HomeAssistant.cleanPrefix(prefix), HomeAssistant.deviceId(it.address)))
                    }
                    Button(
                        onClick = { vm.settings.setMqtt(edited) },
                        enabled = valid && edited != saved,
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(stringResource(R.string.action_save)) }
                }
            }
            Note(
                stringResource(R.string.bridge_note),
                Modifier.padding(top = 16.dp, start = 4.dp),
            )
        }
    }
}

@Composable
private fun Note(text: String, modifier: Modifier = Modifier) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = modifier)
}
