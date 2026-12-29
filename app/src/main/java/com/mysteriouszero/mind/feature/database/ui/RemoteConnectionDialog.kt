package com.mysteriouszero.mind.feature.database.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.mysteriouszero.mind.feature.database.domain.ConnectionConfig
import com.mysteriouszero.mind.feature.database.domain.DatabaseEngine
import com.mysteriouszero.mind.feature.database.domain.RecentConnection
import com.mysteriouszero.mind.feature.database.domain.TlsMode

@Composable
fun RemoteConnectionDialog(
    engines: List<DatabaseEngine>,
    initialRecent: RecentConnection? = null,
    isConnecting: Boolean = false,
    connectionError: String? = null,
    onCreateSqliteDatabase: ((suggestedFileName: String) -> Unit)? = null,
    onConnect: (ConnectionConfig.Remote) -> Unit,
    onDismiss: () -> Unit,
) {
    val showSqliteOption = initialRecent == null && onCreateSqliteDatabase != null
    val defaultEngineId = remember(engines, initialRecent, showSqliteOption) {
        initialRecent?.engineId ?: if (showSqliteOption) "sqlite" else (engines.firstOrNull()?.id ?: "postgres")
    }
    var selectedEngineId by remember(defaultEngineId) {
        mutableStateOf(defaultEngineId)
    }
    val selectedEngine = engines.firstOrNull { it.id == selectedEngineId } ?: engines.firstOrNull()

    var sqliteFileName by remember { mutableStateOf("database.db") }
    var host by remember(initialRecent) { mutableStateOf(initialRecent?.host ?: "") }
    var portText by remember(initialRecent, selectedEngineId) {
        val initialPort = initialRecent?.port ?: selectedEngine?.defaultPort ?: 5432
        mutableStateOf(initialPort.toString())
    }
    var database by remember(initialRecent) { mutableStateOf(initialRecent?.databaseName ?: "") }
    var username by remember(initialRecent) { mutableStateOf(initialRecent?.username ?: "") }
    var password by remember(initialRecent) { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }
    var displayName by remember(initialRecent) { mutableStateOf(initialRecent?.displayName ?: "") }
    var tlsMode by remember(initialRecent) {
        val parsed = initialRecent?.tlsMode?.let { name ->
            TlsMode.entries.firstOrNull { it.name == name }
        } ?: TlsMode.PREFER
        mutableStateOf(parsed)
    }

    val isSqliteSelected = selectedEngineId == "sqlite" && showSqliteOption
    val parsedPort = portText.toIntOrNull()
    val canConnect = if (isSqliteSelected) {
        !isConnecting && sqliteFileName.isNotBlank()
    } else {
        !isConnecting &&
            host.isNotBlank() &&
            parsedPort != null &&
            parsedPort in 1..65535 &&
            database.isNotBlank() &&
            username.isNotBlank()
    }

    AlertDialog(
        onDismissRequest = { if (!isConnecting) onDismiss() },
        title = {
            Text(
                if (initialRecent != null) "Reconnect to ${initialRecent.displayName}"
                else "Connect to Database",
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (showSqliteOption) {
                        FilterChip(
                            selected = selectedEngineId == "sqlite",
                            onClick = { selectedEngineId = "sqlite" },
                            leadingIcon = { DatabaseEngineIcon(engineId = "sqlite", size = 18.dp) },
                            label = { Text("SQLite") },
                            enabled = !isConnecting,
                        )
                    }
                    for (engine in engines) {
                        FilterChip(
                            selected = selectedEngineId == engine.id,
                            onClick = {
                                val prevDefault = selectedEngine?.defaultPort?.toString()
                                selectedEngineId = engine.id
                                if (portText.isBlank() || portText == prevDefault || selectedEngineId != "sqlite") {
                                    if (portText.isBlank() || portText == prevDefault) {
                                        portText = (engine.defaultPort ?: 5432).toString()
                                    }
                                }
                            },
                            leadingIcon = { DatabaseEngineIcon(engineId = engine.id, size = 18.dp) },
                            label = { Text(engine.displayName) },
                            enabled = !isConnecting,
                        )
                    }
                }

                if (isSqliteSelected) {
                    Text(
                        text = "Choose a file name, then pick where to save it in Files.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = sqliteFileName,
                        onValueChange = { sqliteFileName = it },
                        label = { Text("File name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = host,
                        onValueChange = { host = it },
                        label = { Text("Host") },
                        placeholder = { Text("db.example.com") },
                        singleLine = true,
                        enabled = !isConnecting,
                        modifier = Modifier.weight(2f),
                    )
                    OutlinedTextField(
                        value = portText,
                        onValueChange = { portText = it.filter { ch -> ch.isDigit() } },
                        label = { Text("Port") },
                        singleLine = true,
                        enabled = !isConnecting,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                    )
                }

                OutlinedTextField(
                    value = database,
                    onValueChange = { database = it },
                    label = { Text("Database") },
                    singleLine = true,
                    enabled = !isConnecting,
                    modifier = Modifier.fillMaxWidth(),
                )

                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text("Username") },
                    singleLine = true,
                    enabled = !isConnecting,
                    modifier = Modifier.fillMaxWidth(),
                )

                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Password") },
                    singleLine = true,
                    enabled = !isConnecting,
                    visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    trailingIcon = {
                        IconButton(onClick = { passwordVisible = !passwordVisible }) {
                            Icon(
                                imageVector = if (passwordVisible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                contentDescription = if (passwordVisible) "Hide password" else "Show password",
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )

                Text(
                    text = "TLS / SSL",
                    style = MaterialTheme.typography.labelMedium,
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    listOf(
                        TlsMode.PREFER to "Prefer",
                        TlsMode.REQUIRE to "Require",
                        TlsMode.VERIFY_FULL to "Verify",
                        TlsMode.DISABLE to "Off",
                    ).forEach { (mode, label) ->
                        FilterChip(
                            selected = tlsMode == mode,
                            onClick = { tlsMode = mode },
                            label = { Text(label) },
                            enabled = !isConnecting,
                        )
                    }
                }

                OutlinedTextField(
                    value = displayName,
                    onValueChange = { displayName = it },
                    label = { Text("Label (optional)") },
                    singleLine = true,
                    enabled = !isConnecting,
                    modifier = Modifier.fillMaxWidth(),
                )
                }

                if (connectionError != null) {
                    Text(
                        text = connectionError,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            Button(
                enabled = canConnect,
                onClick = {
                    if (isSqliteSelected) {
                        val trimmed = sqliteFileName.trim()
                        val fileName = if (trimmed.endsWith(".db") || trimmed.endsWith(".sqlite")) {
                            trimmed
                        } else {
                            "$trimmed.db"
                        }
                        onDismiss()
                        onCreateSqliteDatabase?.invoke(fileName)
                    } else {
                        val port = parsedPort ?: return@Button
                        onConnect(
                            ConnectionConfig.Remote(
                                engineId = selectedEngineId,
                                host = host.trim(),
                                port = port,
                                database = database.trim(),
                                username = username.trim(),
                                password = password,
                                tlsMode = tlsMode,
                                displayNameOverride = displayName.trim().ifBlank { null },
                            ),
                        )
                    }
                },
            ) {
                if (isConnecting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                    )
                    Spacer(Modifier.width(8.dp))
                }
                Text(
                    when {
                        isSqliteSelected -> "Choose location"
                        isConnecting -> "Connecting..."
                        else -> "Connect"
                    },
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isConnecting) {
                Text("Cancel")
            }
        },
    )
}
