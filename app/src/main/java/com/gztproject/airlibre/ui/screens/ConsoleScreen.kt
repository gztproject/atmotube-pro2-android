package com.gztproject.airlibre.ui.screens

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.res.stringResource
import com.gztproject.airlibre.R
import com.gztproject.airlibre.ble.LogLine
import com.gztproject.airlibre.service.LinkStatus
import com.gztproject.airlibre.ui.AppViewModel
import com.gztproject.airlibre.ui.components.appLocale
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Date
import java.util.Locale

private val quickCommands = listOf("help", "pm status", "gnss status", "history get", "fw")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConsoleScreen(vm: AppViewModel, onBack: () -> Unit) {
    val controller = vm.controller
    val log by controller.log.collectAsStateWithLifecycle()
    val status by controller.status.collectAsStateWithLifecycle()
    var command by rememberSaveable { mutableStateOf("") }
    val connected = status == LinkStatus.CONNECTED
    val locale = appLocale()
    val context = LocalContext.current
    val timeFormat = remember(locale) { SimpleDateFormat("HH:mm:ss", locale) }

    fun send(text: String) {
        if (text.isBlank() || !connected) return
        controller.ble.sendShellCommand(text)
        command = ""
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.device_tool_console)) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = stringResource(R.string.action_back)) }
                },
                actions = {
                    IconButton(onClick = { shareLog(context, consoleLogText(log)) }, enabled = log.isNotEmpty()) {
                        Icon(Icons.Outlined.Share, contentDescription = stringResource(R.string.console_share))
                    }
                    IconButton(onClick = controller.ble::clearLog) { Icon(Icons.Outlined.DeleteSweep, contentDescription = stringResource(R.string.console_clear)) }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .navigationBarsPadding()
                .imePadding(),
        ) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = MaterialTheme.shapes.large,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
            ) {
                if (log.isEmpty()) {
                    Text(
                        stringResource(R.string.console_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp),
                    )
                } else {
                    // The log is newest first; reverse layout puts the newest line at the bottom.
                    LazyColumn(reverseLayout = true, modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                        items(log) { line -> LogRow(line, timeFormat) }
                    }
                }
            }
            Row(
                Modifier
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                quickCommands.forEach { quick ->
                    AssistChip(onClick = { send(quick) }, label = { Text(quick) }, enabled = connected)
                }
            }
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedTextField(
                    value = command,
                    onValueChange = { command = it },
                    placeholder = { Text(stringResource(if (connected) R.string.console_command else R.string.console_connect_first)) },
                    singleLine = true,
                    enabled = connected,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                    // Commands are not prose: a keyboard that corrects "gnss" or capitalizes "help" breaks them.
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.None,
                        autoCorrectEnabled = false,
                        keyboardType = KeyboardType.Ascii,
                        imeAction = ImeAction.Send,
                    ),
                    keyboardActions = KeyboardActions(onSend = { send(command) }),
                    modifier = Modifier.weight(1f),
                )
                FilledIconButton(
                    onClick = { send(command) },
                    enabled = connected && command.isNotBlank(),
                    modifier = Modifier.padding(start = 8.dp),
                ) {
                    Icon(Icons.AutoMirrored.Outlined.Send, contentDescription = stringResource(R.string.console_send))
                }
            }
        }
    }
}

/**
 * The log as plain text for sharing: oldest line first, as it reads on screen. Every line has its
 * date, because a shared log is read later. Commands are marked ">" and errors "!", which the
 * screen shows by color.
 */
internal fun consoleLogText(log: List<LogLine>, zone: ZoneId = ZoneId.systemDefault()): String {
    val stamp = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss", Locale.ROOT).withZone(zone)
    return log.asReversed().joinToString("\n") { line ->
        val mark = when (line.kind) {
            LogLine.Kind.COMMAND -> "> "
            LogLine.Kind.ERROR -> "! "
            else -> "  "
        }
        stamp.format(Instant.ofEpochMilli(line.time)) + " " + mark + line.text
    }
}

private fun shareLog(context: Context, text: String) {
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, context.getString(R.string.console_share_subject))
        putExtra(Intent.EXTRA_TEXT, text)
    }
    context.startActivity(Intent.createChooser(intent, context.getString(R.string.console_share_title)))
}

@Composable
private fun LogRow(line: LogLine, timeFormat: SimpleDateFormat) {
    val color = when (line.kind) {
        LogLine.Kind.COMMAND -> MaterialTheme.colorScheme.primary
        LogLine.Kind.RESPONSE -> MaterialTheme.colorScheme.onSurface
        LogLine.Kind.ERROR -> MaterialTheme.colorScheme.error
        LogLine.Kind.INFO -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val prefix = when (line.kind) {
        LogLine.Kind.COMMAND -> "› "
        else -> ""
    }
    Row(Modifier.padding(vertical = 2.dp)) {
        Text(
            timeFormat.format(Date(line.time)) + "  ",
            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
            color = MaterialTheme.colorScheme.outline,
            modifier = Modifier.padding(top = 2.dp),
        )
        Text(
            prefix + line.text,
            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
            color = color,
        )
    }
}
