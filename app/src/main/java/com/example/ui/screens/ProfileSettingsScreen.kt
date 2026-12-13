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
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Language
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import com.example.auth.signOutUser
import com.example.localization.LocalStrings
import com.example.model.UserProfile
import com.example.ui.NexoraViewModel
import com.example.ui.theme.NexoraCrimson
import com.example.ui.theme.NexoraGold

@Composable
fun ProfileSettingsScreen(
    profile: UserProfile,
    viewModel: NexoraViewModel,
    onSignedOut: () -> Unit,
) {
    val strings = LocalStrings.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    var displayName by remember(profile.displayName) { mutableStateOf(profile.displayName) }
    var langCode by remember(profile.preferredLanguage) { mutableStateOf(profile.preferredLanguage) }
    var darkMode by remember(profile.darkTheme) { mutableStateOf(profile.darkTheme) }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(modifier = Modifier.widthIn(max = 640.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(strings.settingsTitle, style = MaterialTheme.typography.headlineSmall)

            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(profile.email, style = MaterialTheme.typography.labelLarge, color = NexoraGold)
                    OutlinedTextField(
                        value = displayName,
                        onValueChange = { displayName = it },
                        label = { Text("Display Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )

                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.Language, contentDescription = null)
                        Text(strings.languageLabel, style = MaterialTheme.typography.titleMedium)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = langCode == "en",
                            onClick = {
                                langCode = "en"
                                viewModel.updateUserPreferences(profile, displayName, "en", darkMode)
                            },
                            label = { Text("English") },
                            modifier = Modifier.testTag("settings_lang_en"),
                        )
                        FilterChip(
                            selected = langCode == "sw",
                            onClick = {
                                langCode = "sw"
                                viewModel.updateUserPreferences(profile, displayName, "sw", darkMode)
                            },
                            label = { Text("Kiswahili") },
                            modifier = Modifier.testTag("settings_lang_sw"),
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Default.DarkMode, contentDescription = null)
                            Text(if (darkMode) strings.darkModeLabel else strings.lightModeLabel)
                        }
                        Switch(
                            checked = darkMode,
                            onCheckedChange = {
                                darkMode = it
                                viewModel.updateUserPreferences(profile, displayName, langCode, it)
                            },
                            modifier = Modifier.testTag("settings_theme_switch"),
                        )
                    }

                    Button(
                        onClick = { viewModel.updateUserPreferences(profile, displayName, langCode, darkMode) },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Save Profile")
                    }
                }
            }

            Button(
                onClick = {
                    signOutUser(credentialManager, scope, onSignedOut)
                },
                colors = ButtonDefaults.buttonColors(containerColor = NexoraCrimson),
                modifier = Modifier.fillMaxWidth().testTag("sign_out_button"),
            ) {
                Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.size(8.dp))
                Text(strings.signOutButton)
            }
        }
    }
}
