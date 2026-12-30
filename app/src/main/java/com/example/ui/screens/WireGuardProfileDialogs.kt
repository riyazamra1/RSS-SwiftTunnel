package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.model.WireGuardKeyPair
import com.example.ui.rsskit.RssSpacing

@Composable
fun AddWireGuardProfileDialog(
    defaultKeyPair: WireGuardKeyPair,
    onAddFromConf: (String, String, String) -> Result<*>,
    onPickFile: () -> Unit,
    onDismiss: () -> Unit
) {
    var mode by remember { mutableStateOf("paste") } // "paste" or "manual"
    var name by remember { mutableStateOf("") }
    var country by remember { mutableStateOf("") }
    var rawConf by remember { mutableStateOf("") }
    var endpoint by remember { mutableStateOf("") }
    var serverPubKey by remember { mutableStateOf("") }
    var clientPrivateKey by remember { mutableStateOf(defaultKeyPair.privateKey) }
    var address by remember { mutableStateOf("10.8.0.2/32") }
    var dns by remember { mutableStateOf("1.1.1.1") }
    var errorText by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add Real WireGuard Tunnel", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(RssSpacing.xs)
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(RssSpacing.xs)) {
                    FilterChip(
                        selected = mode == "paste",
                        onClick = {
                            mode = "paste"
                            errorText = null
                        },
                        label = { Text("Paste .conf") }
                    )
                    FilterChip(
                        selected = mode == "manual",
                        onClick = {
                            mode = "manual"
                            errorText = null
                        },
                        label = { Text("Manual") }
                    )
                }

                OutlinedButton(
                    onClick = {
                        onDismiss()
                        onPickFile()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("pick_conf_file_button")
                ) {
                    Text("Import .conf file from device")
                }

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Tunnel Name") },
                    placeholder = { Text("e.g. Proton NL or Frankfurt VPS") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = country,
                    onValueChange = { country = it },
                    label = { Text("Country / Region (optional)") },
                    placeholder = { Text("e.g. Netherlands, Singapore, US") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                if (mode == "paste") {
                    OutlinedTextField(
                        value = rawConf,
                        onValueChange = {
                            rawConf = it
                            errorText = null
                        },
                        label = { Text("WireGuard .conf contents") },
                        placeholder = { Text("[Interface]\nPrivateKey = ...\nAddress = 10.0.0.2/32\n\n[Peer]\nPublicKey = ...\nEndpoint = 1.2.3.4:51820") },
                        minLines = 6,
                        maxLines = 10,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("paste_conf_input")
                    )
                } else {
                    OutlinedTextField(
                        value = endpoint,
                        onValueChange = {
                            endpoint = it
                            errorText = null
                        },
                        label = { Text("Endpoint (host:port)") },
                        placeholder = { Text("203.0.113.10:51820") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = serverPubKey,
                        onValueChange = {
                            serverPubKey = it
                            errorText = null
                        },
                        label = { Text("Server Public Key (Base64)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = clientPrivateKey,
                        onValueChange = {
                            clientPrivateKey = it
                            errorText = null
                        },
                        label = { Text("Your Private Key (auto Curve25519)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = address,
                        onValueChange = { address = it },
                        label = { Text("Tunnel Address (CIDR)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = dns,
                        onValueChange = { dns = it },
                        label = { Text("DNS Server") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                if (errorText != null) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = errorText!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val confToValidate = if (mode == "paste") {
                        rawConf
                    } else {
                        buildString {
                            appendLine("[Interface]")
                            appendLine("PrivateKey = ${clientPrivateKey.trim()}")
                            appendLine("Address = ${address.trim()}")
                            appendLine("DNS = ${dns.trim().ifBlank { "1.1.1.1" }}")
                            appendLine()
                            appendLine("[Peer]")
                            appendLine("PublicKey = ${serverPubKey.trim()}")
                            appendLine("AllowedIPs = 0.0.0.0/0, ::/0")
                            appendLine("Endpoint = ${endpoint.trim()}")
                            appendLine("PersistentKeepalive = 25")
                        }
                    }
                    val res = onAddFromConf(name, confToValidate, country)
                    if (res.isSuccess) {
                        onDismiss()
                    } else {
                        errorText = res.exceptionOrNull()?.message ?: "Invalid WireGuard config"
                    }
                },
                modifier = Modifier.testTag("save_wg_profile_button")
            ) {
                Text("Validate & Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun DisconnectConfirmDialog(
    tunnelName: String,
    uptimeLabel: String,
    dataUsedLabel: String,
    onConfirmDisconnect: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "Disconnect VPN?",
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(RssSpacing.xs)) {
                Text(
                    text = "You are currently protected via \"$tunnelName\". Disconnecting will stop encrypted routing and expose your real ISP IP address.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "Session: $uptimeLabel • $dataUsedLabel",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = "Tip: Closing or swiping the app away keeps the tunnel connected automatically in the background.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onDismiss()
                    onConfirmDisconnect()
                },
                colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError
                ),
                modifier = Modifier.testTag("confirm_disconnect_button")
            ) {
                Text("Disconnect")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("cancel_disconnect_button")
            ) {
                Text("Stay Connected")
            }
        }
    )
}

