package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.localization.LocalStrings
import com.example.model.AiModelConfig
import com.example.model.CreditTransaction
import com.example.model.PlatformConfig
import com.example.model.SystemLog
import com.example.model.UserProfile
import com.example.ui.NexoraViewModel
import com.example.ui.WorkerConnectionState
import com.example.ui.theme.NexoraCrimson
import com.example.ui.theme.NexoraCyanBlue
import com.example.ui.theme.NexoraEmerald
import com.example.ui.theme.NexoraGold

@Composable
fun OwnerAdminScreen(
    config: PlatformConfig,
    models: List<AiModelConfig>,
    allUsers: List<UserProfile>,
    pendingPayments: List<CreditTransaction>,
    systemLogs: List<SystemLog>,
    workerState: WorkerConnectionState,
    workerBearerToken: String,
    viewModel: NexoraViewModel,
) {
    val strings = LocalStrings.current

    var workerUrl by remember(config.workerBaseUrl) { mutableStateOf(config.workerBaseUrl) }
    var bearerInput by remember(workerBearerToken) { mutableStateOf(workerBearerToken) }
    var publicReg by remember(config.publicRegistration) { mutableStateOf(config.publicRegistration) }
    var imageCost by remember(config.imageCostCredits) { mutableStateOf(config.imageCostCredits.toString()) }
    var video5Cost by remember(config.video5sCostCredits) { mutableStateOf(config.video5sCostCredits.toString()) }
    var tzsRate by remember(config.tzsPerCredit) { mutableStateOf(config.tzsPerCredit.toString()) }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(modifier = Modifier.widthIn(max = 780.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(Icons.Default.AdminPanelSettings, contentDescription = null, tint = NexoraGold, modifier = Modifier.size(28.dp))
                Column {
                    Text(strings.ownerDashboardTitle, style = MaterialTheme.typography.headlineSmall)
                    Text("NEXORA AI PRESS · Zero-Credit Owner Studio Active", style = MaterialTheme.typography.labelMedium, color = NexoraGold)
                }
            }

            // 1. GPU Worker & Platform Pricing Config
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.Memory, contentDescription = null, tint = NexoraCyanBlue)
                        Text("GPU Worker & Infrastructure", style = MaterialTheme.typography.titleMedium)
                    }

                    OutlinedTextField(
                        value = workerUrl,
                        onValueChange = { workerUrl = it },
                        label = { Text(strings.workerEndpointLabel) },
                        placeholder = { Text("https://gpu.nexoraaipress.com") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("owner_worker_url_input"),
                    )

                    OutlinedTextField(
                        value = bearerInput,
                        onValueChange = {
                            bearerInput = it
                            viewModel.setWorkerBearerToken(it)
                        },
                        label = { Text("Worker Bearer Token (Optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = imageCost,
                            onValueChange = { imageCost = it.filter { c -> c.isDigit() } },
                            label = { Text("Image Credits") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = video5Cost,
                            onValueChange = { video5Cost = it.filter { c -> c.isDigit() } },
                            label = { Text("Video 5s Credits") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = tzsRate,
                            onValueChange = { tzsRate = it.filter { c -> c.isDigit() } },
                            label = { Text("TZS / Credit") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(strings.publicRegistrationLabel, style = MaterialTheme.typography.bodyLarge)
                        Switch(checked = publicReg, onCheckedChange = { publicReg = it })
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedButton(
                            onClick = { viewModel.testGpuWorker(workerUrl, bearerInput) },
                            modifier = Modifier.weight(1f).testTag("owner_test_worker_button"),
                        ) {
                            Text(if (workerState.checking) "Testing..." else strings.testWorkerButton)
                        }
                        Button(
                            onClick = {
                                viewModel.savePlatformConfig(
                                    config.copy(
                                        workerBaseUrl = workerUrl,
                                        publicRegistration = publicReg,
                                        imageCostCredits = imageCost.toLongOrNull() ?: config.imageCostCredits,
                                        video5sCostCredits = video5Cost.toLongOrNull() ?: config.video5sCostCredits,
                                        tzsPerCredit = tzsRate.toLongOrNull() ?: config.tzsPerCredit,
                                    )
                                )
                            },
                            modifier = Modifier.weight(1f).testTag("owner_save_config_button"),
                        ) {
                            Text(strings.saveConfigButton)
                        }
                    }

                    workerState.hardware?.let { hw ->
                        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("GPU: ${hw.gpuName} · VRAM ${hw.vramFreeGb}/${hw.vramTotalGb} GB · CPU ${hw.cpuCores} cores", style = MaterialTheme.typography.labelMedium, color = NexoraEmerald)
                                Text("FFmpeg: ${hw.ffmpegAvailable} · Rec Video: ${hw.recommendedVideoModel ?: "None"} · Rec Image: ${hw.recommendedImageModel ?: "None"}", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                    workerState.error?.let { err ->
                        Text(err, color = NexoraCrimson, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }

            // 2. Pending Mobile Money Verification
            if (pendingPayments.isNotEmpty()) {
                Text("Pending TZS Payments (${pendingPayments.size})", style = MaterialTheme.typography.titleLarge)
                pendingPayments.forEach { tx ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, NexoraGold.copy(alpha = 0.5f)),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("${tx.paymentMethod} · TZS ${tx.amountTzs}", style = MaterialTheme.typography.titleMedium, color = NexoraGold)
                                Text("+${tx.creditsDelta} credits · ${tx.phoneNumber ?: ""} · ${tx.paymentReference ?: ""}", style = MaterialTheme.typography.bodyMedium)
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Button(onClick = { viewModel.ownerResolvePayment(tx, true) }) {
                                    Icon(Icons.Default.Check, contentDescription = "Approve", modifier = Modifier.size(16.dp))
                                }
                                OutlinedButton(onClick = { viewModel.ownerResolvePayment(tx, false) }) {
                                    Icon(Icons.Default.Close, contentDescription = "Reject", modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                    }
                }
            }

            // 3. AI Models Control
            Text("AI Model Registry (${models.size})", style = MaterialTheme.typography.titleLarge)
            models.forEach { model ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("${model.displayName} (${model.category})", style = MaterialTheme.typography.titleMedium)
                            Text("${model.licenseName} · ${model.minVramGb}GB VRAM · ${model.runtimeHost}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(
                            checked = model.enabled,
                            onCheckedChange = { viewModel.ownerToggleModel(model, it) },
                        )
                    }
                }
            }

            // 4. Customer Accounts
            Text("${strings.userManagementTitle} (${allUsers.size})", style = MaterialTheme.typography.titleLarge)
            allUsers.forEach { user ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("${user.displayName} (${user.role})", style = MaterialTheme.typography.titleMedium)
                            Text("${user.email} · ${user.creditsBalance} credits · ${user.totalGenerations} gens", style = MaterialTheme.typography.bodyMedium)
                        }
                        OutlinedButton(onClick = { viewModel.ownerAdjustCredits(user, 20L, "Owner credit grant") }) {
                            Text(strings.grantCreditsButton)
                        }
                    }
                }
            }

            // 5. System Logs
            Text("${strings.systemLogsTitle} (${systemLogs.size})", style = MaterialTheme.typography.titleLarge)
            systemLogs.take(12).forEach { log ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                ) {
                    Column(modifier = Modifier.fillMaxWidth().padding(10.dp)) {
                        Text("[${log.severity.uppercase()}] ${log.component}", style = MaterialTheme.typography.labelMedium, color = if (log.severity == "error") NexoraCrimson else NexoraCyanBlue)
                        Text(log.message, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
}
