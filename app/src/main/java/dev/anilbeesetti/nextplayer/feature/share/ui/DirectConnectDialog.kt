package dev.anilbeesetti.nextplayer.feature.share.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import dev.anilbeesetti.nextplayer.core.ui.R
import dev.anilbeesetti.nextplayer.core.ui.theme.MxBlue
import dev.anilbeesetti.nextplayer.core.ui.theme.MxCardSurface
import dev.anilbeesetti.nextplayer.core.ui.theme.MxElevatedCard
import dev.anilbeesetti.nextplayer.core.ui.theme.MxMutedText
import dev.anilbeesetti.nextplayer.feature.share.TestConnectionStatus
import dev.anilbeesetti.nextplayer.feature.share.engine.discovery.MxShareDiscoveryService
import dev.anilbeesetti.nextplayer.feature.share.engine.protocol.DiscoveryBeaconPacket

@Composable
fun DirectConnectDialog(
    localIp: String,
    testStatus: TestConnectionStatus,
    onTestConnection: (ip: String, port: Int) -> Unit,
    onConnect: (ip: String, port: Int, label: String) -> Unit,
    onDismiss: () -> Unit,
) {
    val suggestedPrefix = remember(localIp) {
        val parts = localIp.split('.')
        if (parts.size == 4) "${parts[0]}.${parts[1]}.${parts[2]}." else "192.168.1."
    }
    var ipText by remember { mutableStateOf(suggestedPrefix) }
    var portText by remember {
        mutableStateOf(DiscoveryBeaconPacket.DEFAULT_TCP_PORT.toString())
    }
    var labelText by remember { mutableStateOf("") }
    var validationErrorRes by remember { mutableStateOf<Int?>(null) }

    fun parseValidated(): Pair<String, Int>? {
        val ip = ipText.trim()
        if (!MxShareDiscoveryService.isValidIpv4(ip)) {
            validationErrorRes = R.string.mx_share_invalid_ip
            return null
        }
        val port = portText.trim().toIntOrNull()
        if (port == null || port !in 1..65535) {
            validationErrorRes = R.string.mx_share_invalid_port
            return null
        }
        validationErrorRes = null
        return ip to port
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MxCardSurface,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = stringResource(R.string.mx_share_direct_connect_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        suggestedPrefix,
                        "192.168.43.1",
                        "192.168.49.1",
                    ).distinct().forEach { preset ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MxElevatedCard,
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    ipText = preset
                                    validationErrorRes = null
                                },
                        ) {
                            Text(
                                text = preset,
                                style = MaterialTheme.typography.labelSmall,
                                color = MxMutedText,
                                modifier = Modifier.padding(
                                    horizontal = 10.dp,
                                    vertical = 6.dp,
                                ),
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = ipText,
                    onValueChange = {
                        ipText = it
                        validationErrorRes = null
                    },
                    label = { Text(text = stringResource(R.string.mx_share_ip_label)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    modifier = Modifier.fillMaxWidth(),
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedTextField(
                        value = portText,
                        onValueChange = {
                            portText = it.filter { ch -> ch.isDigit() }
                            validationErrorRes = null
                        },
                        label = { Text(text = stringResource(R.string.mx_share_port_label)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(0.42f),
                    )
                    OutlinedTextField(
                        value = labelText,
                        onValueChange = { labelText = it },
                        label = {
                            Text(text = stringResource(R.string.mx_share_device_name_optional))
                        },
                        singleLine = true,
                        modifier = Modifier.weight(0.58f),
                    )
                }

                validationErrorRes?.let { errRes ->
                    Text(
                        text = stringResource(errRes),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }

                when (testStatus) {
                    is TestConnectionStatus.Idle -> Unit

                    is TestConnectionStatus.Testing -> Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MxBlue,
                        )
                        Text(
                            text = stringResource(R.string.mx_share_test_connection),
                            style = MaterialTheme.typography.bodySmall,
                            color = MxMutedText,
                        )
                    }

                    is TestConnectionStatus.Success -> Text(
                        text = stringResource(
                            R.string.mx_share_connection_ok,
                            testStatus.latencyMs,
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFF4CAF50),
                    )

                    is TestConnectionStatus.Failed -> Text(
                        text = stringResource(
                            R.string.mx_share_connection_failed,
                            testStatus.ip,
                            testStatus.port,
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedButton(
                        onClick = {
                            parseValidated()?.let { (ip, port) ->
                                onTestConnection(
                                    ip,
                                    port,
                                )
                            }
                        },
                    ) {
                        Text(text = stringResource(R.string.mx_share_test_connection))
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        TextButton(onClick = onDismiss) {
                            Text(text = stringResource(R.string.cancel))
                        }
                        Button(
                            onClick = {
                                parseValidated()?.let { (ip, port) ->
                                    onConnect(
                                        ip,
                                        port,
                                        labelText.trim(),
                                    )
                                }
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MxBlue,
                                contentColor = Color.White,
                            ),
                        ) {
                            Text(text = stringResource(R.string.done))
                        }
                    }
                }
            }
        }
    }
}
