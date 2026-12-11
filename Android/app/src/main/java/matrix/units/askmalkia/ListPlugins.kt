package matrix.units.askmalkia

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class PluginListUiState(
    val plugins: List<String> = emptyList(),
    val isLoading: Boolean = true,
    val errorMessage: String? = null
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PluginsListScreen(
    modifier: Modifier = Modifier,
    navController: NavController
) {
}
//    val scope = rememberCoroutineScope()
//    var uiState by remember { mutableStateOf(PluginListUiState()) }
//
//    var showAddSheet by remember { mutableStateOf(false) }
//    var pluginUrl by remember { mutableStateOf("") }
//    var isDownloading by remember { mutableStateOf(false) }
//    var downloadError by remember { mutableStateOf<String?>(null) }
//    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

//    fun refreshPlugins(reinit: Boolean = true) {
//        uiState = uiState.copy(isLoading = true, errorMessage = null)
//        scope.launch {
//            val result = withContext(Dispatchers.IO) {
//                runCatching {
//                    if (reinit) {
//                        loadExtensions()
//                    }
//                    listExtensions()
//                }
//            }
//            uiState = result.fold(
//                onSuccess = { names ->
//                    PluginListUiState(
//                        plugins = names,
//                        isLoading = false,
//                        errorMessage = null
//                    )
//                },
//                onFailure = { throwable ->
//                    PluginListUiState(
//                        plugins = uiState.plugins,
//                        isLoading = false,
//                        errorMessage = throwable.message ?: "Failed to list plugins"
//                    )
//                }
//            )
//        }
//    }

//    fun navigateToPlugin(pluginName: String) {
//        navController.navigate(RouteChat(extension = pluginName))
//    }
//
//    fun openAddSheet() {
//        downloadError = null
//        showAddSheet = true
//    }
//
//    fun closeAddSheet() {
//        if (!isDownloading) {
//            showAddSheet = false
//            downloadError = null
//        }
//    }
//
//    fun startDownload() {
//        val targetUrl = pluginUrl.trim()
//        if (targetUrl.isEmpty() || isDownloading) return
//
//        isDownloading = true
//        downloadError = null
//        scope.launch {
//            val result = withContext(Dispatchers.IO) {
//                runCatching {
//                    val savedPath = downloadPlugin(targetUrl)
//                    try {
//                        loadExtensions()
//                        listExtensions()
//                    } catch (e: Throwable) {
//                        java.io.File(savedPath).delete()
//                        throw e
//                    }
//                }
//            }
//            isDownloading = false
//            result.fold(
//                onSuccess = { updatedNames ->
//                    uiState = PluginListUiState(
//                        plugins = updatedNames,
//                        isLoading = false,
//                        errorMessage = null
//                    )
//                    pluginUrl = ""
//                    downloadError = null
//                    showAddSheet = false
//                },
//                onFailure = { throwable ->
//                    downloadError = throwable.message ?: "Failed to download plugin"
//                }
//            )
//        }
//    }
//
//    LaunchedEffect(Unit) {
//        refreshPlugins(reinit = true)
//    }
//
//    Scaffold(
//        modifier = modifier.fillMaxSize(),
//        topBar = {
//            TopAppBar(
//                title = { Text("Plugins") },
//                actions = {
//                    if (uiState.plugins.isNotEmpty()) {
//                        TextButton(
//                            onClick = { openAddSheet() },
//                            enabled = !uiState.isLoading
//                        ) {
//                            Text("Add")
//                        }
//                    }
//                    TextButton(
//                        onClick = { refreshPlugins(reinit = true) },
//                        enabled = !uiState.isLoading
//                    ) {
//                        Text("Refresh")
//                    }
//                }
//            )
//        }
//    ) { innerPadding ->
//        Column(
//            modifier = Modifier
//                .fillMaxSize()
//                .padding(innerPadding)
//        ) {
//            if (uiState.errorMessage != null) {
//                Surface(
//                    color = MaterialTheme.colorScheme.errorContainer,
//                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
//                    shape = MaterialTheme.shapes.small,
//                    modifier = Modifier
//                        .fillMaxWidth()
//                        .padding(horizontal = 16.dp, vertical = 8.dp)
//                ) {
//                    Text(
//                        text = uiState.errorMessage.orEmpty(),
//                        style = MaterialTheme.typography.bodySmall,
//                        modifier = Modifier.padding(12.dp)
//                    )
//                }
//            }
//
//            when {
//                uiState.isLoading && uiState.plugins.isEmpty() -> {
//                    Box(
//                        modifier = Modifier.fillMaxSize(),
//                        contentAlignment = Alignment.Center
//                    ) {
//                        Row(
//                            verticalAlignment = Alignment.CenterVertically,
//                            horizontalArrangement = Arrangement.spacedBy(12.dp)
//                        ) {
//                            CircularProgressIndicator(modifier = Modifier.size(24.dp))
//                            Text("Loading plugins...")
//                        }
//                    }
//                }
//
//                uiState.plugins.isEmpty() -> {
//                    Box(
//                        modifier = Modifier.fillMaxSize(),
//                        contentAlignment = Alignment.Center
//                    ) {
//                        Column(
//                            horizontalAlignment = Alignment.CenterHorizontally,
//                            verticalArrangement = Arrangement.spacedBy(12.dp)
//                        ) {
//                            Text(
//                                text = "No plugins found",
//                                style = MaterialTheme.typography.bodyMedium,
//                                color = MaterialTheme.colorScheme.onSurfaceVariant
//                            )
//                            Button(onClick = { openAddSheet() }) {
//                                Text("Add Plugin")
//                            }
//                        }
//                    }
//                }
//
//                else -> {
//                    LazyColumn(
//                        modifier = Modifier.fillMaxSize(),
//                        contentPadding = PaddingValues(vertical = 8.dp)
//                    ) {
//                        items(items = uiState.plugins, key = { it }) { pluginName ->
//                            ListItem(
//                                headlineContent = {
//                                    Text(
//                                        text = pluginName,
//                                        style = MaterialTheme.typography.bodyLarge
//                                    )
//                                },
//                                modifier = Modifier
//                                    .fillMaxWidth()
//                                    .clickable { navigateToPlugin(pluginName) }
//                            )
//                            HorizontalDivider()
//                        }
//                    }
//                }
//            }
//        }
//    }
//
//    if (showAddSheet) {
//        ModalBottomSheet(
//            onDismissRequest = { closeAddSheet() },
//            sheetState = sheetState
//        ) {
//            Column(
//                modifier = Modifier
//                    .fillMaxWidth()
//                    .imePadding()
//                    .padding(horizontal = 20.dp)
//                    .padding(bottom = 24.dp),
//                verticalArrangement = Arrangement.spacedBy(14.dp)
//            ) {
//                Row(
//                    modifier = Modifier.fillMaxWidth(),
//                    verticalAlignment = Alignment.CenterVertically,
//                    horizontalArrangement = Arrangement.SpaceBetween
//                ) {
//                    Text(
//                        text = "Add Plugin",
//                        style = MaterialTheme.typography.titleMedium
//                    )
//                    IconButton(
//                        onClick = { closeAddSheet() },
//                        enabled = !isDownloading
//                    ) {
//                        Text(
//                            text = "✕",
//                            style = MaterialTheme.typography.titleMedium
//                        )
//                    }
//                }
//
//                OutlinedTextField(
//                    value = pluginUrl,
//                    onValueChange = {
//                        pluginUrl = it
//                        if (downloadError != null) downloadError = null
//                    },
//                    label = { Text("Plugin URL (.wasm)") },
//                    placeholder = { Text("https://example.com/plugin.wasm") },
//                    singleLine = true,
//                    enabled = !isDownloading,
//                    keyboardOptions = KeyboardOptions(
//                        keyboardType = KeyboardType.Uri,
//                        imeAction = ImeAction.Done
//                    ),
//                    keyboardActions = KeyboardActions(
//                        onDone = { startDownload() }
//                    ),
//                    modifier = Modifier.fillMaxWidth()
//                )
//
//                if (downloadError != null) {
//                    Surface(
//                        color = MaterialTheme.colorScheme.errorContainer,
//                        contentColor = MaterialTheme.colorScheme.onErrorContainer,
//                        shape = MaterialTheme.shapes.small,
//                        modifier = Modifier.fillMaxWidth()
//                    ) {
//                        Column(
//                            modifier = Modifier.padding(12.dp),
//                            verticalArrangement = Arrangement.spacedBy(8.dp)
//                        ) {
//                            Text(
//                                text = downloadError.orEmpty(),
//                                style = MaterialTheme.typography.bodySmall
//                            )
//                            OutlinedButton(
//                                onClick = { startDownload() },
//                                enabled = !isDownloading
//                            ) {
//                                Text("Retry")
//                            }
//                        }
//                    }
//                }
//
//                Button(
//                    onClick = { startDownload() },
//                    enabled = pluginUrl.isNotBlank() && !isDownloading,
//                    modifier = Modifier.fillMaxWidth()
//                ) {
//                    if (isDownloading) {
//                        CircularProgressIndicator(
//                            modifier = Modifier.size(18.dp),
//                            strokeWidth = 2.dp,
//                            color = MaterialTheme.colorScheme.onPrimary
//                        )
//                        Spacer(modifier = Modifier.width(8.dp))
//                        Text("Downloading...")
//                    } else {
//                        Text("Download")
//                    }
//                }
//
//                Spacer(modifier = Modifier.height(4.dp))
//            }
//        }
//    }
//}