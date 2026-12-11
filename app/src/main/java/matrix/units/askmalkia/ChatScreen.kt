package matrix.units.askmalkia
//
//import androidx.compose.animation.core.RepeatMode
//import androidx.compose.animation.core.animateFloat
//import androidx.compose.animation.core.infiniteRepeatable
//import androidx.compose.animation.core.keyframes
//import androidx.compose.animation.core.rememberInfiniteTransition
//import androidx.compose.foundation.background
//import androidx.compose.foundation.layout.Arrangement
//import androidx.compose.foundation.layout.Box
//import androidx.compose.foundation.layout.Column
//import androidx.compose.foundation.layout.PaddingValues
//import androidx.compose.foundation.layout.Row
//import androidx.compose.foundation.layout.fillMaxSize
//import androidx.compose.foundation.layout.fillMaxWidth
//import androidx.compose.foundation.layout.imePadding
//import androidx.compose.foundation.layout.navigationBarsPadding
//import androidx.compose.foundation.layout.offset
//import androidx.compose.foundation.layout.padding
//import androidx.compose.foundation.layout.size
//import androidx.compose.foundation.layout.widthIn
//import androidx.compose.foundation.lazy.LazyColumn
//import androidx.compose.foundation.lazy.items
//import androidx.compose.foundation.lazy.rememberLazyListState
//import androidx.compose.foundation.shape.CircleShape
//import androidx.compose.foundation.shape.RoundedCornerShape
//import androidx.compose.material3.Button
//import androidx.compose.material3.CircularProgressIndicator
//import androidx.compose.material3.ExperimentalMaterial3Api
//import androidx.compose.material3.FilterChip
//import androidx.compose.material3.MaterialTheme
//import androidx.compose.material3.OutlinedTextField
//import androidx.compose.material3.Scaffold
//import androidx.compose.material3.Surface
//import androidx.compose.material3.Text
//import androidx.compose.material3.TopAppBar
//import androidx.compose.runtime.Composable
//import androidx.compose.runtime.DisposableEffect
//import androidx.compose.runtime.LaunchedEffect
//import androidx.compose.runtime.collectAsState
//import androidx.compose.runtime.getValue
//import androidx.compose.runtime.mutableStateOf
//import androidx.compose.runtime.remember
//import androidx.compose.runtime.rememberCoroutineScope
//import androidx.compose.runtime.setValue
//import androidx.compose.ui.Alignment
//import androidx.compose.ui.Modifier
//import androidx.compose.ui.draw.clip
//import androidx.compose.ui.unit.dp
//import androidx.compose.ui.unit.sp
//import androidx.navigation.NavController
//import kotlinx.coroutines.CoroutineScope
//import kotlinx.coroutines.Dispatchers
//import kotlinx.coroutines.flow.MutableStateFlow
//import kotlinx.coroutines.flow.StateFlow
//import kotlinx.coroutines.flow.asStateFlow
//import kotlinx.coroutines.flow.update
//import kotlinx.coroutines.launch
//import kotlinx.coroutines.withContext
//import java.util.UUID
//
//@OptIn(ExperimentalMaterial3Api::class)
//@Composable
//fun ChatScreen(
//    mainActivity: MainActivity,
//    navController: NavController,
//    extensionName: String,
//    sessionId: String = remember { UUID.randomUUID().toString() },
//    modifier: Modifier = Modifier
//) {
//    val scope = rememberCoroutineScope()
//    val controller = remember(sessionId, extensionName) {
//        FfiChatController(
//            sessionId = sessionId,
//            extensionName = extensionName,
//            scope = scope
//        )
//    }
//
//    val uiState by controller.uiState.collectAsState()
//    var inputText by remember { mutableStateOf("") }
//    val listState = rememberLazyListState()
//
//    LaunchedEffect(controller) {
//        controller.start()
//    }
//
//    DisposableEffect(controller) {
//        onDispose {
//            controller.close()
//        }
//    }
//
//    val lastMessageLength = uiState.messages.lastOrNull()?.text?.length ?: 0
//    LaunchedEffect(uiState.messages.size, lastMessageLength, uiState.isGenerating) {
//        if (uiState.messages.isNotEmpty()) {
//            listState.animateScrollToItem(uiState.messages.lastIndex)
//        }
//    }
//
//    Scaffold(
//        modifier = modifier
//            .fillMaxSize()
//            .navigationBarsPadding()
//            .imePadding(),
//        topBar = {
//            TopAppBar(
//                title = { Text(text = extensionName, fontSize = 12.sp) },
//                actions = {
//                    FilterChip(
//                        selected = uiState.enableThinking,
//                        onClick = { controller.setThinkingEnabled(!uiState.enableThinking) },
//                        label = { Text("Think") },
//                        modifier = Modifier.padding(end = 12.dp)
//                    )
//                }
//            )
//        },
//        bottomBar = {
//            ChatInputBar(
//                value = inputText,
//                onValueChange = { inputText = it },
//                enabled = !uiState.isInitializing && !uiState.isGenerating,
//                onSend = {
//                    val text = inputText
//                    inputText = ""
//                    controller.sendMessage(text)
//                }
//            )
//        }
//    ) { innerPadding ->
//        Column(
//            modifier = Modifier
//                .fillMaxSize()
//                .padding(innerPadding)
//        ) {
//            LiveRamUsageCard()
//
//            if (uiState.errorMessage != null) {
//                Surface(
//                    color = MaterialTheme.colorScheme.errorContainer,
//                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
//                    modifier = Modifier
//                        .fillMaxWidth()
//                        .padding(horizontal = 16.dp, vertical = 6.dp),
//                    shape = MaterialTheme.shapes.small
//                ) {
//                    Text(
//                        text = uiState.errorMessage.orEmpty(),
//                        style = MaterialTheme.typography.bodySmall,
//                        modifier = Modifier.padding(10.dp)
//                    )
//                }
//            }
//
//            if (uiState.isInitializing && uiState.messages.isEmpty()) {
//                Box(
//                    modifier = Modifier.fillMaxSize(),
//                    contentAlignment = Alignment.Center
//                ) {
//                    Row(
//                        verticalAlignment = Alignment.CenterVertically,
//                        horizontalArrangement = Arrangement.spacedBy(12.dp)
//                    ) {
//                        CircularProgressIndicator(modifier = Modifier.size(24.dp))
//                        Text("Loading model...")
//                    }
//                }
//            } else {
//                LazyColumn(
//                    state = listState,
//                    modifier = Modifier.fillMaxSize(),
//                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
//                    verticalArrangement = Arrangement.spacedBy(10.dp)
//                ) {
//                    items(items = uiState.messages, key = { it.id }) { message ->
//                        MessageBubble(
//                            message = message,
//                            isStreaming = message.id == uiState.streamingMessageId
//                        )
//                    }
//                }
//            }
//        }
//    }
//}
//
//@Composable
//private fun MessageBubble(
//    message: ChatMessage,
//    isStreaming: Boolean
//) {
//    if (message.role == ChatRole.TOOL) {
//        Box(
//            modifier = Modifier.fillMaxWidth(),
//            contentAlignment = Alignment.Center
//        ) {
//            Surface(
//                modifier = Modifier.widthIn(max = 320.dp),
//                shape = RoundedCornerShape(10.dp),
//                color = if (message.isError) {
//                    MaterialTheme.colorScheme.errorContainer
//                } else {
//                    MaterialTheme.colorScheme.secondaryContainer
//                },
//                contentColor = if (message.isError) {
//                    MaterialTheme.colorScheme.onErrorContainer
//                } else {
//                    MaterialTheme.colorScheme.onSecondaryContainer
//                }
//            ) {
//                Text(
//                    text = message.text,
//                    style = MaterialTheme.typography.labelSmall,
//                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
//                )
//            }
//        }
//        return
//    }
//
//    val isUser = message.role == ChatRole.USER
//    val alignment = if (isUser) Alignment.CenterEnd else Alignment.CenterStart
//    val containerColor = if (isUser) {
//        MaterialTheme.colorScheme.primaryContainer
//    } else {
//        MaterialTheme.colorScheme.surfaceContainerHigh
//    }
//    val contentColor = if (isUser) {
//        MaterialTheme.colorScheme.onPrimaryContainer
//    } else {
//        MaterialTheme.colorScheme.onSurface
//    }
//    val shape = if (isUser) {
//        RoundedCornerShape(18.dp, 18.dp, 4.dp, 18.dp)
//    } else {
//        RoundedCornerShape(18.dp, 18.dp, 18.dp, 4.dp)
//    }
//
//    Box(
//        modifier = Modifier.fillMaxWidth(),
//        contentAlignment = alignment
//    ) {
//        Surface(
//            modifier = Modifier.widthIn(max = 300.dp),
//            shape = shape,
//            color = containerColor,
//            contentColor = contentColor
//        ) {
//            if (!isUser && isStreaming && message.text.isEmpty()) {
//                AnimatedTypingDots()
//            } else {
//                Text(
//                    text = message.text,
//                    style = MaterialTheme.typography.bodyMedium,
//                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
//                )
//            }
//        }
//    }
//}
//
//@Composable
//private fun AnimatedTypingDots(modifier: Modifier = Modifier) {
//    val transition = rememberInfiniteTransition(label = "TypingDots")
//    val phases = listOf(0, 150, 300)
//
//    Row(
//        modifier = modifier.padding(horizontal = 14.dp, vertical = 12.dp),
//        horizontalArrangement = Arrangement.spacedBy(4.dp),
//        verticalAlignment = Alignment.CenterVertically
//    ) {
//        phases.forEach { delayMs ->
//            val offsetY by transition.animateFloat(
//                initialValue = 0f,
//                targetValue = -5f,
//                animationSpec = infiniteRepeatable(
//                    animation = keyframes {
//                        durationMillis = 900
//                        0f at delayMs
//                        -5f at delayMs + 225
//                        0f at delayMs + 450
//                        0f at 900
//                    },
//                    repeatMode = RepeatMode.Restart
//                ),
//                label = "DotOffset"
//            )
//
//            Box(
//                modifier = Modifier
//                    .offset(y = offsetY.dp)
//                    .size(6.dp)
//                    .clip(CircleShape)
//                    .background(MaterialTheme.colorScheme.onSurfaceVariant)
//            )
//        }
//    }
//}
//
//@Composable
//private fun ChatInputBar(
//    value: String,
//    onValueChange: (String) -> Unit,
//    enabled: Boolean,
//    onSend: () -> Unit
//) {
//    val canSend = enabled && value.isNotBlank()
//
//    Surface(
//        color = MaterialTheme.colorScheme.surfaceContainerLow,
//        tonalElevation = 2.dp
//    ) {
//        Row(
//            modifier = Modifier
//                .fillMaxWidth()
//                .padding(horizontal = 12.dp, vertical = 8.dp),
//            verticalAlignment = Alignment.CenterVertically,
//            horizontalArrangement = Arrangement.spacedBy(8.dp)
//        ) {
//            OutlinedTextField(
//                value = value,
//                onValueChange = onValueChange,
//                enabled = enabled,
//                modifier = Modifier.weight(1f),
//                placeholder = { Text("Message...") },
//                maxLines = 4,
//                shape = RoundedCornerShape(24.dp)
//            )
//
//            Button(
//                onClick = onSend,
//                enabled = canSend
//            ) {
//                Text("Send")
//            }
//        }
//    }
//}
//
//enum class ChatRole {
//    USER,
//    ASSISTANT,
//    TOOL
//}
//
//data class ChatMessage(
//    val id: String = UUID.randomUUID().toString(),
//    val role: ChatRole,
//    val text: String,
//    val isError: Boolean = false
//)
//
//data class ChatUiState(
//    val messages: List<ChatMessage> = emptyList(),
//    val streamingMessageId: String? = null,
//    val isInitializing: Boolean = true,
//    val isGenerating: Boolean = false,
//    val enableThinking: Boolean = false,
//    val errorMessage: String? = null
//)
//
//class FfiChatController(
//    private val sessionId: String,
//    private val extensionName: String?,
//    private val scope: CoroutineScope
//) : ChatListener {
//
//    private val _uiState = MutableStateFlow(ChatUiState())
//    val uiState: StateFlow<ChatUiState> = _uiState.asStateFlow()
//
//    fun start() {
//        _uiState.update {
//            it.copy(isInitializing = true, errorMessage = null)
//        }
//
//        scope.launch {
//            val result = withContext(Dispatchers.IO) {
//                runCatching {
//                    startChat(
//                        sessionId = sessionId,
//                        extensionName = extensionName,
//                        listener = this@FfiChatController
//                    )
//                }
//            }
//
//            _uiState.update { current ->
//                current.copy(
//                    isInitializing = false,
//                    errorMessage = result.exceptionOrNull()?.message ?: current.errorMessage
//                )
//            }
//        }
//    }
//
//    fun sendMessage(rawText: String) {
//        val trimmed = rawText.trim()
//        if (trimmed.isEmpty() || _uiState.value.isInitializing || _uiState.value.isGenerating) {
//            return
//        }
//
//        val think = _uiState.value.enableThinking
//        val placeholderId = UUID.randomUUID().toString()
//
//        _uiState.update { current ->
//            current.copy(
//                isGenerating = true,
//                streamingMessageId = placeholderId,
//                errorMessage = null,
//                messages = current.messages + ChatMessage(
//                    id = placeholderId,
//                    role = ChatRole.ASSISTANT,
//                    text = ""
//                )
//            )
//        }
//
//        scope.launch {
//            val result = withContext(Dispatchers.IO) {
//                runCatching {
//                    sendChatMessage(
//                        sessionId = sessionId,
//                        prompt = trimmed,
//                        enableThinking = think,
//                        listener = this@FfiChatController
//                    )
//                }
//            }
//
//            _uiState.update { current ->
//                val activeId = current.streamingMessageId
//                val cleanedMessages = if (activeId == null) {
//                    current.messages
//                } else {
//                    current.messages.filterNot { it.id == activeId && it.text.isEmpty() }
//                }
//                current.copy(
//                    messages = cleanedMessages,
//                    streamingMessageId = null,
//                    isGenerating = false,
//                    errorMessage = result.exceptionOrNull()?.message ?: current.errorMessage
//                )
//            }
//        }
//    }
//
//    fun setThinkingEnabled(enabled: Boolean) {
//        _uiState.update { it.copy(enableThinking = enabled) }
//    }
//
//    fun close() {
//        closeChat(sessionId = sessionId)
//    }
//
//    override fun onGreeting(message: String) {
//        _uiState.update { current ->
//            current.copy(
//                streamingMessageId = null,
//                messages = current.messages + ChatMessage(
//                    role = ChatRole.ASSISTANT,
//                    text = message
//                )
//            )
//        }
//    }
//
//    override fun onUser(text: String) {
//        _uiState.update { current ->
//            val placeholderId = current.streamingMessageId
//            val placeholder = placeholderId?.let { id ->
//                current.messages.firstOrNull { it.id == id && it.text.isEmpty() }
//            }
//            val withoutPlaceholder = if (placeholder != null) {
//                current.messages.filterNot { it.id == placeholder.id }
//            } else {
//                current.messages
//            }
//
//            val userMsg = ChatMessage(
//                role = ChatRole.USER,
//                text = text
//            )
//
//            val nextMessages = if (placeholder != null) {
//                withoutPlaceholder + userMsg + placeholder
//            } else {
//                withoutPlaceholder + userMsg
//            }
//
//            current.copy(messages = nextMessages)
//        }
//    }
//
//    override fun onToolCall(name: String) {
//        _uiState.update { current ->
//            current.copy(
//                messages = current.messages + ChatMessage(
//                    role = ChatRole.TOOL,
//                    text = "Calling $name..."
//                )
//            )
//        }
//    }
//
//    override fun onToolResult(name: String, result: String, failed: Boolean) {
//        val label = if (failed) "$name failed: $result" else "$name -> $result"
//        _uiState.update { current ->
//            current.copy(
//                messages = current.messages + ChatMessage(
//                    role = ChatRole.TOOL,
//                    text = label,
//                    isError = failed
//                )
//            )
//        }
//    }
//
//    override fun onAssistantChunk(chunk: String) {
//        if (chunk.isEmpty()) return
//
//        _uiState.update { current ->
//            val targetId = current.streamingMessageId
//            if (targetId == null) {
//                val newId = UUID.randomUUID().toString()
//                current.copy(
//                    streamingMessageId = newId,
//                    messages = current.messages + ChatMessage(
//                        id = newId,
//                        role = ChatRole.ASSISTANT,
//                        text = chunk
//                    )
//                )
//            } else {
//                val exists = current.messages.any { it.id == targetId }
//                val updated = if (exists) {
//                    current.messages.map { msg ->
//                        if (msg.id == targetId) msg.copy(text = msg.text + chunk) else msg
//                    }
//                } else {
//                    current.messages + ChatMessage(
//                        id = targetId,
//                        role = ChatRole.ASSISTANT,
//                        text = chunk
//                    )
//                }
//                current.copy(messages = updated)
//            }
//        }
//    }
//
//    override fun onAssistantDone() {
//        _uiState.update { current ->
//            val activeId = current.streamingMessageId
//            val updated = if (activeId == null) {
//                current.messages
//            } else {
//                current.messages.filterNot { it.id == activeId && it.text.isEmpty() }
//            }
//            current.copy(
//                messages = updated,
//                streamingMessageId = null,
//                isGenerating = false
//            )
//        }
//    }
//
//    override fun onError(message: String) {
//        _uiState.update { current ->
//            val activeId = current.streamingMessageId
//            val updated = if (activeId == null) {
//                current.messages
//            } else {
//                current.messages.filterNot { it.id == activeId && it.text.isEmpty() }
//            }
//            current.copy(
//                messages = updated,
//                streamingMessageId = null,
//                isGenerating = false,
//                errorMessage = message
//            )
//        }
//    }
//}