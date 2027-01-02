package com.mysteriouszero.mind.feature.database.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.material3.Surface
import com.mysteriouszero.mind.core.designsystem.MindCompactTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.mysteriouszero.mind.database.api.ConnectionConfig
import com.mysteriouszero.mind.database.api.DatabaseEngine
import com.mysteriouszero.mind.feature.database.domain.RecentConnection
import com.mysteriouszero.mind.database.api.TlsMode
import com.mysteriouszero.mind.database.api.cleanDatabaseDisplayName

@Composable
fun RemoteConnectionDialog(
    engines: List<DatabaseEngine>,
    initialRecent: RecentConnection? = null,
    isConnecting: Boolean = false,
    isTesting: Boolean = false,
    testResult: Result<String>? = null,
    connectionError: String? = null,
    onCreateSqliteDatabase: ((suggestedFileName: String) -> Unit)? = null,
    onTestConnection: ((ConnectionConfig.Remote) -> Unit)? = null,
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
    var displayName by remember(initialRecent) {
        mutableStateOf(initialRecent?.displayName?.let(::cleanDatabaseDisplayName) ?: "")
    }
    var tlsMode by remember(initialRecent) {
        val parsed = initialRecent?.tlsMode?.let { name ->
            TlsMode.entries.firstOrNull { it.name == name }
        } ?: TlsMode.PREFER
        mutableStateOf(parsed)
    }
    var caCertificatePem by remember { mutableStateOf("") }

    val isSqliteSelected = selectedEngineId == "sqlite" && showSqliteOption
    val requiresDatabaseName = selectedEngine?.requiresDatabaseName ?: true
    val requiresUsername = selectedEngine?.requiresUsername ?: true
    val supportsTls = selectedEngine?.supportsTls ?: true
    val databaseLabel = selectedEngine?.databaseFieldLabel?.let { base ->
        if (requiresDatabaseName || base.contains("optional", ignoreCase = true)) base else "$base (optional)"
    } ?: if (requiresDatabaseName) "Database" else "Database (optional)"
    val databasePlaceholder = selectedEngine?.databaseFieldPlaceholder.orEmpty()
    val usernameLabel = if (requiresUsername) "Username" else "Username (optional)"
    val parsedPort = portText.toIntOrNull()
    val canConnect = if (isSqliteSelected) {
        !isConnecting && sqliteFileName.isNotBlank()
    } else {
        !isConnecting &&
            host.isNotBlank() &&
            parsedPort != null &&
            parsedPort in 1..65535 &&
            (!requiresDatabaseName || database.isNotBlank()) &&
            (!requiresUsername || username.isNotBlank())
    }

    AlertDialog(
        onDismissRequest = { if (!isConnecting) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier
            .fillMaxWidth(0.92f)
            .widthIn(max = 560.dp),
        title = {
            Text(
                if (initialRecent != null) "Reconnect to ${cleanDatabaseDisplayName(initialRecent.displayName)}"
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
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (showSqliteOption) {
                        EnginePillChip(
                            engineId = "sqlite",
                            label = "SQLite",
                            selected = selectedEngineId == "sqlite",
                            enabled = !isConnecting,
                            onClick = { selectedEngineId = "sqlite" },
                        )
                    }
                    for (engine in engines) {
                        EnginePillChip(
                            engineId = engine.id,
                            label = engine.displayName,
                            selected = selectedEngineId == engine.id,
                            enabled = !isConnecting,
                            onClick = {
                                val prevDefault = selectedEngine?.defaultPort?.toString()
                                selectedEngineId = engine.id
                                if (portText.isBlank() || portText == prevDefault) {
                                    portText = (engine.defaultPort ?: 5432).toString()
                                }
                            },
                        )
                    }
                }

                if (isSqliteSelected) {
                    Text(
                        text = "Choose a file name, then pick where to save it in Files.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    MindCompactTextField(
                        value = sqliteFileName,
                        onValueChange = { sqliteFileName = it },
                        label = "File name",
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    MindCompactTextField(
                        value = host,
                        onValueChange = { host = it },
                        label = "Host",
                        placeholder = "db.example.com",
                        enabled = !isConnecting,
                        modifier = Modifier.weight(2f),
                    )
                    MindCompactTextField(
                        value = portText,
                        onValueChange = { portText = it.filter { ch -> ch.isDigit() } },
                        label = "Port",
                        enabled = !isConnecting,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                    )
                }

                MindCompactTextField(
                    value = database,
                    onValueChange = { database = it },
                    label = databaseLabel,
                    placeholder = databasePlaceholder,
                    enabled = !isConnecting,
                    modifier = Modifier.fillMaxWidth(),
                )

                MindCompactTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = usernameLabel,
                    enabled = !isConnecting,
                    modifier = Modifier.fillMaxWidth(),
                )

                MindCompactTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = "Password",
                    enabled = !isConnecting,
                    maskInput = !passwordVisible,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    trailingIcon = {
                        IconButton(
                            onClick = { passwordVisible = !passwordVisible },
                            modifier = Modifier.size(28.dp),
                        ) {
                            Icon(
                                imageVector = if (passwordVisible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                contentDescription = if (passwordVisible) "Hide password" else "Show password",
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )

                if (supportsTls) {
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
                            TlsMode.VERIFY_CA to "Verify CA",
                            TlsMode.VERIFY_FULL to "Verify Full",
                            TlsMode.DISABLE to "Off",
                        ).forEach { (mode, label) ->
                            FilterChip(
                                selected = tlsMode == mode,
                                onClick = { tlsMode = mode },
                                shape = CircleShape,
                                label = { Text(label) },
                                enabled = !isConnecting && !isTesting,
                            )
                        }
                    }

                    if (tlsMode == TlsMode.VERIFY_CA || tlsMode == TlsMode.VERIFY_FULL) {
                        MindCompactTextField(
                            value = caCertificatePem,
                            onValueChange = { caCertificatePem = it },
                            label = "CA Certificate PEM (optional)",
                            placeholder = "-----BEGIN CERTIFICATE-----",
                            singleLine = false,
                            minHeight = 68.dp,
                            enabled = !isConnecting && !isTesting,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }

                MindCompactTextField(
                    value = displayName,
                    onValueChange = { displayName = it },
                    label = "Label (optional)",
                    enabled = !isConnecting && !isTesting,
                    modifier = Modifier.fillMaxWidth(),
                )
                }

                if (testResult != null) {
                    val text = testResult.fold(
                        onSuccess = { version -> "Connected: $version" },
                        onFailure = { err -> "Test failed: ${err.message ?: "Unknown error"}" },
                    )
                    Text(
                        text = text,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (testResult.isSuccess) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.error
                        },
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
                            caCertificatePem = caCertificatePem.trim().ifBlank { null },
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
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!isSqliteSelected && onTestConnection != null) {
                TextButton(
                    enabled = canConnect && !isTesting,
                    onClick = {
                        val port = parsedPort ?: return@TextButton
                        onTestConnection(
                            ConnectionConfig.Remote(
                                engineId = selectedEngineId,
                                host = host.trim(),
                                port = port,
                                database = database.trim(),
                                username = username.trim(),
                                password = password,
                                tlsMode = tlsMode,
                                caCertificatePem = caCertificatePem.trim().ifBlank { null },
                                displayNameOverride = displayName.trim().ifBlank { null },
                            ),
                        )
                    },
                ) {
                    Text(if (isTesting) "Testing..." else "Test")
                }
            }
            TextButton(onClick = onDismiss, enabled = !isConnecting && !isTesting) {
                Text("Cancel")
            }
        }
    },
    )
}

@Composable
private fun EnginePillChip(
    engineId: String,
    label: String,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val containerColor = if (selected) {
        MaterialTheme.colorScheme.secondaryContainer
    } else {
        MaterialTheme.colorScheme.surface
    }
    val contentColor = if (selected) {
        MaterialTheme.colorScheme.onSecondaryContainer
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    val border = if (selected) {
        null
    } else {
        BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
    }

    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = CircleShape,
        color = containerColor,
        contentColor = contentColor,
        border = border,
    ) {
        Row(
            modifier = Modifier.padding(start = 4.dp, end = 12.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            DatabaseEngineIcon(engineId = engineId, size = 24.dp)
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
            )
        }
    }
}
