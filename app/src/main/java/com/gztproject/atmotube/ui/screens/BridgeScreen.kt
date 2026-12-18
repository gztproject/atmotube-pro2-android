package com.gztproject.atmotube.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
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
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gztproject.atmotube.core.HomeAssistant
import com.gztproject.atmotube.data.MqttConfig
import com.gztproject.atmotube.ui.AppViewModel
import com.gztproject.atmotube.ui.components.SectionHeader
import com.gztproject.atmotube.ui.components.relativeTime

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
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back") }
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
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Send readings", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        Switch(
                            checked = saved.enabled,
                            onCheckedChange = { on -> vm.settings.setMqtt(edited.copy(enabled = on)) },
                            enabled = valid || saved.enabled,
                        )
                    }
                    Note(
                        "The phone publishes each reading to your MQTT broker about every half minute while the app has the " +
                            "device. With the MQTT integration set up, Home Assistant adds the Atmotube and its sensors by itself.",
                    )
                    val status = when {
                        !saved.enabled -> "Off"
                        device == null -> "No device picked yet"
                        state.connected && state.lastPublishedAt > 0 -> "Connected, last reading sent ${relativeTime(state.lastPublishedAt)}"
                        state.connected -> "Connected, waiting for the next reading"
                        else -> state.problem ?: "Connecting"
                    }
                    InfoRow("Status", status)
                }
            }

            SectionHeader("Broker")
            SettingsCard {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = host,
                        onValueChange = { host = it },
                        label = { Text("Address") },
                        placeholder = { Text("192.168.1.10 or homeassistant.local") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = port,
                        onValueChange = { port = it.filter(Char::isDigit).take(5) },
                        label = { Text("Port") },
                        isError = portNumber == null,
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Encrypted connection (TLS)", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        Switch(
                            checked = tls,
                            onCheckedChange = { on ->
                                tls = on
                                // Follow the usual port unless another one was typed.
                                if (on && port == "1883") port = "8883"
                                if (!on && port == "8883") port = "1883"
                            },
                        )
                    }
                    if (!tls) {
                        Note("Without TLS the user name, password and readings cross the network unprotected. That is usual on a home network; avoid it anywhere else.")
                    } else {
                        Note("The broker needs a certificate the phone trusts. A self-signed one is refused.")
                    }
                    OutlinedTextField(
                        value = user,
                        onValueChange = { user = it },
                        label = { Text("User name (optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text("Password (optional)") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = prefix,
                        onValueChange = { prefix = it },
                        label = { Text("Topic prefix") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    device?.let {
                        Note("Readings go to ${HomeAssistant.cleanPrefix(prefix)}/${HomeAssistant.deviceId(it.address)}/co2 and so on.")
                    }
                    Button(
                        onClick = { vm.settings.setMqtt(edited) },
                        enabled = valid && edited != saved,
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Save") }
                }
            }
            Note(
                "The password is kept in the app's private storage on this phone. Readings are sent only while the app " +
                    "is connected to, or listening to, the Atmotube.",
                Modifier.padding(top = 16.dp, start = 4.dp),
            )
        }
    }
}

@Composable
private fun Note(text: String, modifier: Modifier = Modifier) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = modifier)
}
