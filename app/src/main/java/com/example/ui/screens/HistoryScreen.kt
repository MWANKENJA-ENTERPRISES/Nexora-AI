package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.localization.LocalStrings
import com.example.model.GenerationRecord
import com.example.model.UiState
import com.example.ui.NexoraViewModel
import com.example.ui.components.VideoPlayerBox
import com.example.ui.theme.NexoraCrimson
import com.example.ui.theme.NexoraCyanBlue
import com.example.ui.theme.NexoraEmerald
import com.example.ui.theme.NexoraGold

@Composable
fun HistoryScreen(
    generationsState: UiState<List<GenerationRecord>>,
    viewModel: NexoraViewModel,
) {
    val strings = LocalStrings.current
    val context = LocalContext.current
    var expandedPlayerId by remember { mutableStateOf<String?>(null) }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        when (generationsState) {
            is UiState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            is UiState.Error -> Box(Modifier.fillMaxSize().padding(20.dp), contentAlignment = Alignment.Center) {
                Text(generationsState.message, color = MaterialTheme.colorScheme.error)
            }
            is UiState.Success -> {
                val list = generationsState.data
                if (list.isEmpty()) {
                    Column(
                        modifier = Modifier.fillMaxSize().padding(28.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Icon(Icons.Default.History, contentDescription = null, modifier = Modifier.size(56.dp), tint = NexoraGold)
                        Spacer(Modifier.size(12.dp))
                        Text(strings.historyEmpty, style = MaterialTheme.typography.bodyLarge)
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.widthIn(max = 760.dp).fillMaxSize().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        items(list, key = { it.id }) { item ->
                            val statusColor = when (item.status) {
                                "completed" -> NexoraEmerald
                                "failed" -> NexoraCrimson
                                else -> NexoraGold
                            }
                            Card(
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                shape = RoundedCornerShape(16.dp),
                            ) {
                                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = "${item.mediaType.uppercase()} · ${item.modelId}",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = NexoraCyanBlue,
                                        )
                                        Surface(color = statusColor.copy(alpha = 0.16f), shape = RoundedCornerShape(8.dp)) {
                                            Text(
                                                text = if (item.refunded) "${item.status.uppercase()} · REFUNDED" else item.status.uppercase(),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = statusColor,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                            )
                                        }
                                    }

                                    Text(item.prompt, style = MaterialTheme.typography.bodyMedium, maxLines = 3)

                                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Text("${item.aspectRatio} · ${item.resolution}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        Text(
                                            text = if (item.nativeResolution) strings.nativeBadge else strings.upscaledBadge,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = NexoraGold,
                                        )
                                        if (item.durationSeconds > 0) {
                                            Text("${item.durationSeconds}s", style = MaterialTheme.typography.labelSmall)
                                        }
                                    }

                                    if (!item.errorMessage.isNullOrBlank()) {
                                        Text(item.errorMessage, style = MaterialTheme.typography.bodyMedium, color = NexoraCrimson)
                                    }

                                    if (!item.outputUrl.isNullOrBlank() && item.status == "completed") {
                                        if (item.mediaType == "image") {
                                            AsyncImage(
                                                model = item.outputUrl,
                                                contentDescription = item.prompt,
                                                contentScale = ContentScale.FillWidth,
                                                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)),
                                            )
                                        } else if (expandedPlayerId == item.id) {
                                            VideoPlayerBox(mediaUrl = item.outputUrl)
                                        }

                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            if (item.mediaType != "image") {
                                                OutlinedButton(
                                                    onClick = {
                                                        expandedPlayerId = if (expandedPlayerId == item.id) null else item.id
                                                    },
                                                    modifier = Modifier.weight(1f),
                                                ) {
                                                    Icon(Icons.Default.PlayCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                                                    Spacer(Modifier.size(6.dp))
                                                    Text(if (expandedPlayerId == item.id) "Hide Player" else "Play")
                                                }
                                            }
                                            Button(
                                                onClick = {
                                                    viewModel.downloadRemoteMedia(
                                                        context = context,
                                                        url = item.outputUrl,
                                                        isVideo = item.mediaType == "video",
                                                    )
                                                },
                                                modifier = Modifier.weight(1f),
                                            ) {
                                                Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                                                Spacer(Modifier.size(6.dp))
                                                Text(strings.downloadButton)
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
}
