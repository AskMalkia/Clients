package matrix.units.askmalkia

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

enum class DownloadState {
    IDLE,
    DOWNLOADING,
    COMPLETED
}

@Composable
fun FileDownloaderCard(
    fileName: String = "Ubuntu-24.04-desktop-amd64.iso",
    fileSizeMb: Float = 4850.0f,
    modifier: Modifier = Modifier
) {
    var downloadState by remember { mutableStateOf(DownloadState.IDLE) }
    var progress by remember { mutableFloatStateOf(0f) }

    val animatedProgress by animateFloatAsState(
        targetValue = progress,
        label = "DownloadProgressAnimation"
    )

    LaunchedEffect(downloadState) {
        if (downloadState == DownloadState.DOWNLOADING) {
            while (progress < 1f) {
                delay(150)
                progress = (progress + 0.03f).coerceAtMost(1f)
            }
            downloadState = DownloadState.COMPLETED
        }
    }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .padding(16.dp),
        shape = MaterialTheme.shapes.large,
        elevation = CardDefaults.cardElevation(defaultElevation = 4.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.size(48.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = "FILE",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = fileName,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                val downloadedMb = fileSizeMb * animatedProgress
                val statusText = when (downloadState) {
                    DownloadState.IDLE -> formatFileSize(fileSizeMb)
                    DownloadState.DOWNLOADING -> "${formatFileSize(downloadedMb)} / ${formatFileSize(fileSizeMb)}"
                    DownloadState.COMPLETED -> "Download complete (${formatFileSize(fileSizeMb)})"
                }

                Text(
                    text = statusText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            when (downloadState) {
                DownloadState.IDLE -> {
                    FilledTonalButton(
                        onClick = {
                            progress = 0f
                            downloadState = DownloadState.DOWNLOADING
                        }
                    ) {
                        Text("Download")
                    }
                }

                DownloadState.DOWNLOADING -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.size(52.dp)
                        ) {
                            CircularProgressIndicator(
                                progress = { animatedProgress },
                                modifier = Modifier.fillMaxSize(),
                                color = MaterialTheme.colorScheme.secondary,
                                trackColor = MaterialTheme.colorScheme.surfaceVariant,
                                strokeWidth = 5.dp,
                                strokeCap = StrokeCap.Round
                            )
                            Text(
                                text = "${(animatedProgress * 100).toInt()}%",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }

                        TextButton(
                            onClick = {
                                downloadState = DownloadState.IDLE
                                progress = 0f
                            }
                        ) {
                            Text(
                                text = "Cancel",
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }

                DownloadState.COMPLETED -> {
                    TextButton(
                        onClick = {
                            progress = 0f
                            downloadState = DownloadState.IDLE
                        }
                    ) {
                        Text(
                            text = "Done",
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}

private fun formatFileSize(mb: Float): String {
    return if (mb >= 1024f) {
        String.format("%.2f GB", mb / 1024f)
    } else {
        String.format("%.1f MB", mb)
    }
}

