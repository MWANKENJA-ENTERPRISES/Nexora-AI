package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.localization.LocalStrings
import com.example.model.CreditPackage
import com.example.model.CreditTransaction
import com.example.model.MobileMoneyProvider
import com.example.model.PlatformConfig
import com.example.model.UiState
import com.example.model.UserProfile
import com.example.ui.NexoraViewModel
import com.example.ui.theme.NexoraCyanBlue
import com.example.ui.theme.NexoraEmerald
import com.example.ui.theme.NexoraGold

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BillingScreen(
    profile: UserProfile,
    config: PlatformConfig,
    packages: List<CreditPackage>,
    transactionsState: UiState<List<CreditTransaction>>,
    viewModel: NexoraViewModel,
) {
    val strings = LocalStrings.current
    var selectedPackage by remember(packages) { mutableStateOf(packages.firstOrNull()) }
    var selectedProvider by remember { mutableStateOf(MobileMoneyProvider.MPESA) }
    var phoneNumber by remember { mutableStateOf("+255") }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(modifier = Modifier.widthIn(max = 760.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            // Balance Card
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                border = BorderStroke(1.dp, NexoraGold.copy(alpha = 0.5f)),
                shape = RoundedCornerShape(20.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(18.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(strings.creditsTitle, style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = if (profile.ownerOrAdmin()) strings.ownerFreeBadge else "${profile.creditsBalance} ${strings.creditsLabel}",
                            style = MaterialTheme.typography.headlineMedium,
                            color = NexoraGold,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = "Rate: TZS ${config.tzsPerCredit} / credit · Tier: ${profile.subscriptionTier.uppercase()}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Icon(Icons.Default.AccountBalanceWallet, contentDescription = null, tint = NexoraGold, modifier = Modifier.size(36.dp))
                }
            }

            // Tanzanian Mobile Money Packages
            Text(strings.tzsPackagesTitle, style = MaterialTheme.typography.titleLarge)

            val displayPackages = if (packages.isNotEmpty()) packages else listOf(
                CreditPackage(id = "pkg_starter", title = "Starter Studio", credits = 40L, priceTzs = 10000L, badge = "Starter"),
                CreditPackage(id = "pkg_creator", title = "Creator Pro", credits = 150L, priceTzs = 32000L, badge = "Popular"),
                CreditPackage(id = "pkg_press", title = "NEXORA Press Studio", credits = 500L, priceTzs = 95000L, badge = "Best Value"),
            )

            displayPackages.filter { it.active }.forEach { pkg ->
                val isSelected = selectedPackage?.id == pkg.id
                Card(
                    onClick = { selectedPackage = pkg },
                    colors = CardDefaults.cardColors(
                        containerColor = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface
                    ),
                    border = BorderStroke(1.dp, if (isSelected) NexoraCyanBlue else MaterialTheme.colorScheme.outline),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column {
                            Text(pkg.title, style = MaterialTheme.typography.titleMedium)
                            Text("${pkg.credits} ${strings.creditsLabel}", style = MaterialTheme.typography.bodyMedium, color = NexoraCyanBlue)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text("TZS %,d".format(pkg.priceTzs), style = MaterialTheme.typography.titleMedium, color = NexoraGold)
                            pkg.badge?.let { Text(it, style = MaterialTheme.typography.labelSmall) }
                        }
                    }
                }
            }

            // Mobile Money Checkout Card
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.VerifiedUser, contentDescription = null, tint = NexoraEmerald)
                        Text(
                            text = if (config.livePaymentsActive) "Live Mobile Money Checkout Active"
                            else "Gateway Staging Mode: Requests require Owner Verification until live merchant credentials are configured.",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }

                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        MobileMoneyProvider.entries.forEach { provider ->
                            FilterChip(
                                selected = selectedProvider == provider,
                                onClick = { selectedProvider = provider },
                                label = { Text(provider.displayName) },
                            )
                        }
                    }

                    OutlinedTextField(
                        value = phoneNumber,
                        onValueChange = { phoneNumber = it },
                        label = { Text(strings.mobileMoneyPhoneLabel) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("tzs_phone_input"),
                    )

                    Button(
                        onClick = {
                            val pkg = selectedPackage ?: displayPackages.first()
                            viewModel.submitTzsPurchase(pkg, selectedProvider, phoneNumber)
                        },
                        modifier = Modifier.fillMaxWidth().testTag("submit_tzs_payment_button"),
                    ) {
                        Text(strings.submitPaymentRequest)
                    }
                }
            }

            // Transaction History
            Text(strings.transactionLedgerTitle, style = MaterialTheme.typography.titleLarge)
            when (transactionsState) {
                is UiState.Loading -> Text("Loading ledger...")
                is UiState.Error -> Text(transactionsState.message, color = MaterialTheme.colorScheme.error)
                is UiState.Success -> {
                    if (transactionsState.data.isEmpty()) {
                        Text("No transactions recorded yet.", style = MaterialTheme.typography.bodyMedium)
                    } else {
                        transactionsState.data.forEach { tx ->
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
                                        Text("${tx.txType} · ${tx.paymentMethod}", style = MaterialTheme.typography.labelLarge)
                                        Text(tx.note, style = MaterialTheme.typography.bodyMedium, maxLines = 2)
                                        tx.paymentReference?.let {
                                            Text("Ref: $it", style = MaterialTheme.typography.labelSmall, color = NexoraCyanBlue)
                                        }
                                    }
                                    Column(horizontalAlignment = Alignment.End) {
                                        val deltaText = if (tx.creditsDelta >= 0) "+${tx.creditsDelta}" else "${tx.creditsDelta}"
                                        Text(deltaText, style = MaterialTheme.typography.titleMedium, color = if (tx.creditsDelta >= 0) NexoraEmerald else NexoraGold)
                                        Surface(shape = RoundedCornerShape(6.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
                                            Text(tx.status, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
