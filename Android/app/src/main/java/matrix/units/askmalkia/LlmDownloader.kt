package matrix.units.askmalkia
//
//import androidx.compose.animation.core.animateFloatAsState
//import androidx.compose.foundation.layout.*
//import androidx.compose.material3.*
//import androidx.compose.runtime.*
//import androidx.compose.ui.Alignment
//import androidx.compose.ui.Modifier
//import androidx.compose.ui.graphics.StrokeCap
//import androidx.compose.ui.text.font.FontWeight
//import androidx.compose.ui.text.style.TextOverflow
//import androidx.compose.ui.tooling.preview.Preview
//import androidx.compose.ui.unit.dp
//import androidx.navigation.NavController
//import kotlinx.coroutines.flow.MutableStateFlow
//import kotlinx.coroutines.flow.StateFlow
//import kotlinx.coroutines.flow.asStateFlow
//import kotlinx.coroutines.flow.update
//import java.util.Locale
//
//enum class DownloadStatus {
//    IDLE,
//    DOWNLOADING,
//    VERIFYING,
//    COMPLETED,
//    ERROR
//}
//
//data class DownloadUiState(
//    val fileName: String = "MiniCPM5 2B.GGUF (1.45GB)",
//    val status: DownloadStatus = DownloadStatus.IDLE,
//    val downloadedBytes: Long = 0L,
//    val totalBytes: Long? = null,
//    val errorMessage: String? = null
//) {
//    val progress: Float
//        get() = when {
//            status == DownloadStatus.COMPLETED -> 1f
//            totalBytes != null && totalBytes > 0L ->
//                (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
//
//            else -> 0f
//        }
//
//    val progressPercent: Int
//        get() = (progress * 100).toInt()
//}
//
//class DownloadController(
//    private val downloader: RustHttpDownloader
//) {
//    private val _uiState = MutableStateFlow(DownloadUiState())
//    val uiState: StateFlow<DownloadUiState> = _uiState.asStateFlow()
//
//    private var activeHandle: DownloadHandle? = null
//
//    fun startDownload() {
//        activeHandle?.cancel()
//        activeHandle?.destroy()
//
//        val handle = downloader.createHandle()
//        activeHandle = handle
//
//        var lastEmitNs = 0L
//        val minIntervalNs = 50_000_000L // ~20 Hz max UI updates
//
//        _uiState.value = DownloadUiState(
//            status = DownloadStatus.DOWNLOADING,
//            downloadedBytes = 0L,
//            totalBytes = null,
//            errorMessage = null
//        )
//
//        downloader.downloadFile(
//            handle = handle,
//            listener = object : DownloadProgressListener {
//                override fun onProgress(downloadedBytes: Long, totalBytes: Long?) {
//                    val now = System.nanoTime()
//                    val finishedBytes = totalBytes != null && downloadedBytes >= totalBytes
//                    if (finishedBytes || now - lastEmitNs >= minIntervalNs) {
//                        lastEmitNs = now
//                        _uiState.update { current ->
//                            if (current.status != DownloadStatus.DOWNLOADING) current
//                            else current.copy(
//                                downloadedBytes = downloadedBytes,
//                                totalBytes = totalBytes ?: current.totalBytes
//                            )
//                        }
//                    }
//                }
//
//                override fun onComplete() {
//                    activeHandle = null
//                    _uiState.update { current ->
//                        current.copy(
//                            status = DownloadStatus.COMPLETED,
//                            downloadedBytes = current.totalBytes ?: current.downloadedBytes
//                        )
//                    }
//                }
//
//                override fun onVerifying() {
//                    _uiState.update { current ->
//                        if (current.status == DownloadStatus.IDLE) current
//                        else current.copy(status = DownloadStatus.VERIFYING)
//                    }
//                }
//
//                override fun onError(message: String) {
//                    activeHandle = null
//                    _uiState.update { current ->
//                        current.copy(
//                            status = DownloadStatus.ERROR,
//                            errorMessage = message
//                        )
//                    }
//                }
//            }
//        )
//    }
//
//    fun cancelDownload() {
//        activeHandle?.cancel()
//        activeHandle?.destroy()
//        activeHandle = null
//        _uiState.update { current ->
//            current.copy(
//                status = DownloadStatus.IDLE,
//                downloadedBytes = 0L,
//                errorMessage = null
//            )
//        }
//    }
//
//    fun resetDownload() {
//        activeHandle?.cancel()
//        activeHandle?.destroy()
//        activeHandle = null
//        _uiState.value = DownloadUiState(
//            fileName = _uiState.value.fileName,
//            status = DownloadStatus.IDLE
//        )
//    }
//}
//
//@Composable
//fun DownloaderScreen(
//    controller: DownloadController,
//    onNavigateToDashboard: () -> Unit,
//    modifier: Modifier = Modifier,
//    navController: NavController
//) {
//    val uiState by controller.uiState.collectAsState()
//    val currentOnNavigate by rememberUpdatedState(onNavigateToDashboard)
//
//    LaunchedEffect(uiState.status) {
//        if (uiState.status == DownloadStatus.COMPLETED) {
//            currentOnNavigate()
//        }
//    }
//
//    StreamingDownloaderCard(
//        uiState = uiState,
//        onStartClick = { controller.startDownload() },
//        onCancelClick = { controller.cancelDownload() },
//        onResetClick = { controller.resetDownload() },
//        modifier = modifier,
//        navController
//    )
//}
//
//@Composable
//fun StreamingDownloaderCard(
//    uiState: DownloadUiState,
//    onStartClick: () -> Unit,
//    onCancelClick: () -> Unit,
//    onResetClick: () -> Unit,
//    modifier: Modifier = Modifier,
//    navController: NavController
//) {
//    val animatedProgress by animateFloatAsState(
//        targetValue = uiState.progress,
//        label = "FfiDownloadProgress"
//    )
//
//    Card(
//        modifier = modifier
//            .fillMaxWidth()
//            .padding(16.dp),
//        shape = MaterialTheme.shapes.large,
//        elevation = CardDefaults.cardElevation(defaultElevation = 4.dp),
//        colors = CardDefaults.cardColors(
//            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
//        )
//    ) {
//        Row(
//            modifier = Modifier
//                .fillMaxWidth()
//                .padding(16.dp),
//            verticalAlignment = Alignment.CenterVertically,
//            horizontalArrangement = Arrangement.spacedBy(12.dp)
//        ) {
//            Surface(
//                shape = MaterialTheme.shapes.medium,
//                color = MaterialTheme.colorScheme.primaryContainer,
//                modifier = Modifier.size(48.dp)
//            ) {
//                Box(contentAlignment = Alignment.Center) {
//                    Text(
//                        text = "GGUF",
//                        style = MaterialTheme.typography.labelSmall,
//                        fontWeight = FontWeight.Bold,
//                        color = MaterialTheme.colorScheme.onPrimaryContainer
//                    )
//                }
//            }
//
//            Column(
//                modifier = Modifier.weight(1f),
//                verticalArrangement = Arrangement.spacedBy(4.dp)
//            ) {
//                Text(
//                    text = uiState.fileName,
//                    style = MaterialTheme.typography.titleMedium,
//                    fontWeight = FontWeight.SemiBold,
//                    maxLines = 1,
//                    overflow = TextOverflow.Ellipsis
//                )
//
//                val subtitle: String = when (uiState.status) {
//                    DownloadStatus.IDLE ->
//                        uiState.totalBytes?.let { formatBytes(it) } ?: "Ready to download"
//
//                    DownloadStatus.DOWNLOADING -> {
//                        val downloaded = formatBytes(uiState.downloadedBytes)
//                        val total = uiState.totalBytes?.let { " / ${formatBytes(it)}" } ?: ""
//                        "$downloaded$total"
//                    }
//
//                    DownloadStatus.VERIFYING ->
//                        "Verifying download..."
//
//                    DownloadStatus.COMPLETED ->
//                        "Completed (${formatBytes(uiState.downloadedBytes)})"
//
//                    DownloadStatus.ERROR ->
//                        uiState.errorMessage?.takeIf { it.isNotBlank() } ?: "Download error"
//                }
//
//                Text(
//                    text = subtitle,
//                    style = MaterialTheme.typography.bodySmall,
//                    color = if (uiState.status == DownloadStatus.ERROR) {
//                        MaterialTheme.colorScheme.error
//                    } else {
//                        MaterialTheme.colorScheme.onSurfaceVariant
//                    },
//                    maxLines = 2,
//                    overflow = TextOverflow.Ellipsis
//                )
//            }
//
//            when (uiState.status) {
//                DownloadStatus.IDLE, DownloadStatus.ERROR -> {
//                    FilledTonalButton(onClick = onStartClick) {
//                        Text(if (uiState.status == DownloadStatus.ERROR) "Retry" else "Download")
//                    }
//                }
//
//                DownloadStatus.DOWNLOADING -> {
//                    Row(
//                        verticalAlignment = Alignment.CenterVertically,
//                        horizontalArrangement = Arrangement.spacedBy(8.dp)
//                    ) {
//                        Box(
//                            contentAlignment = Alignment.Center,
//                            modifier = Modifier.size(52.dp)
//                        ) {
//                            if (uiState.totalBytes != null && uiState.totalBytes > 0L) {
//                                CircularProgressIndicator(
//                                    progress = { animatedProgress },
//                                    modifier = Modifier.fillMaxSize(),
//                                    color = MaterialTheme.colorScheme.secondary,
//                                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
//                                    strokeWidth = 5.dp,
//                                    strokeCap = StrokeCap.Round
//                                )
//                                Text(
//                                    text = "${uiState.progressPercent}%",
//                                    style = MaterialTheme.typography.labelSmall,
//                                    fontWeight = FontWeight.Bold,
//                                    color = MaterialTheme.colorScheme.onSurface
//                                )
//                            } else {
//                                CircularProgressIndicator(
//                                    modifier = Modifier.fillMaxSize(),
//                                    color = MaterialTheme.colorScheme.secondary,
//                                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
//                                    strokeWidth = 5.dp,
//                                    strokeCap = StrokeCap.Round
//                                )
//                            }
//                        }
//
//                        TextButton(onClick = onCancelClick) {
//                            Text(
//                                text = "Cancel",
//                                color = MaterialTheme.colorScheme.error
//                            )
//                        }
//                    }
//                }
//
//                DownloadStatus.VERIFYING -> {
//                    CircularProgressIndicator(
//                        modifier = Modifier.size(36.dp),
//                        color = MaterialTheme.colorScheme.secondary,
//                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
//                        strokeWidth = 4.dp,
//                        strokeCap = StrokeCap.Round
//                    )
//                }
//
//                DownloadStatus.COMPLETED -> {
//                    navController.navigate(RouteChat) {
//                        popUpTo(0) { inclusive = true }
//                    }
//                }
//            }
//        }
//    }
//}
//
//private fun formatBytes(bytes: Long): String {
//    val mb = bytes / (1024.0 * 1024.0)
//    return if (mb >= 1024.0) {
//        String.format(Locale.US, "%.2f GB", mb / 1024.0)
//    } else {
//        String.format(Locale.US, "%.1f MB", mb)
//    }
//}
