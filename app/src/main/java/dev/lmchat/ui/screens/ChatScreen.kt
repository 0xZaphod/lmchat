package dev.lmchat.ui.screens

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.Manifest
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.util.Base64
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Switch
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import dev.lmchat.ui.components.AssistantMarkdown
import dev.lmchat.LMChatApplication
import dev.lmchat.data.remote.GoUsage
import dev.lmchat.data.remote.JSON
import dev.lmchat.data.remote.WebTools
import dev.lmchat.data.util.AttachmentImportException
import dev.lmchat.data.util.AttachmentFactory
import dev.lmchat.domain.Attachment
import dev.lmchat.domain.AttachmentKind
import dev.lmchat.domain.ConnectionStatus
import dev.lmchat.domain.TraceEntry
import dev.lmchat.domain.TraceKind
import dev.lmchat.domain.ServerInfo
import dev.lmchat.domain.formatDurationShort
import dev.lmchat.domain.formatTokens
import dev.lmchat.domain.isFullUrl
import dev.lmchat.domain.serverAddress
import dev.lmchat.domain.serverPort
import dev.lmchat.domain.ServerType
import dev.lmchat.domain.UiMessage
import dev.lmchat.ui.theme.LMConnectionOk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.math.abs
import kotlin.math.roundToInt
import java.io.ByteArrayInputStream
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(
    conversationId: String,
    onBack: () -> Unit,
    onOpenScanner: () -> Unit,
) {
    val context = LocalContext.current
    val container = (context.applicationContext as LMChatApplication).container
    val savedServers by container.serverRepository.observeAll().collectAsState(initial = emptyList())
    val viewModel: ChatViewModel = viewModel(
        key = "chat_$conversationId",
        factory = ChatViewModel.factory(container, conversationId),
    )

    val conversation by viewModel.conversation.collectAsState()
    val messages by viewModel.messages.collectAsState()
    val isStreaming by viewModel.isStreaming.collectAsState()
    val isBusy by viewModel.isBusy.collectAsState()
    val pending by viewModel.pendingAttachments.collectAsState()
    val notice by viewModel.notice.collectAsState()
    val toolStatus by viewModel.toolStatus.collectAsState()
    val showThinking by container.settings.showThinking.collectAsState()
    val models by viewModel.models.collectAsState()
    val selectedModel by viewModel.selectedModel.collectAsState()
    val supportsImages by viewModel.supportsImages.collectAsState()
    val allowImagesOverride by viewModel.allowImagesOverride.collectAsState()
    val contextLimit by viewModel.contextLimit.collectAsState()
    val contextLimitLoading by viewModel.contextLimitLoading.collectAsState()
    val currentContextTokens by viewModel.currentContextTokens.collectAsState()
    val contextTokensEstimated by viewModel.contextTokensEstimated.collectAsState()
    val goUsage by viewModel.goUsage.collectAsState()
    val server by viewModel.server.collectAsState()
    val connection by viewModel.connection.collectAsState()

    BackHandler { viewModel.exitChat(onBack) }

    var editTarget by remember { mutableStateOf<UiMessage?>(null) }
    var editText by remember { mutableStateOf("") }
    var resendTarget by remember { mutableStateOf<UiMessage?>(null) }
    var deleteTarget by remember { mutableStateOf<UiMessage?>(null) }
    var text by remember { mutableStateOf("") }
    var showServerDialog by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }
    var showRenameDialog by remember { mutableStateOf(false) }
    var renameText by remember { mutableStateOf("") }
    var showModelPicker by remember { mutableStateOf(false) }
    var optionsMenuOpen by remember { mutableStateOf(false) }
    var showAttachMenu by remember { mutableStateOf(false) }
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current

    val listState = remember(conversationId) { LazyListState() }
    val showJumpToBottom by remember { derivedStateOf { listState.canScrollBackward } }
    val launchScope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(notice) {
        notice?.let { snackbarHostState.showSnackbar(it) }
    }

    // ---- Attachment launchers ----
    val imagePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent(),
    ) { uri ->
        if (uri != null) {
            launchScope.launch {
                importAttachment(viewModel, "Couldn't read that image.") {
                    AttachmentFactory.fromImage(context, uri)
                }
            }
        }
    }

    val documentPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            launchScope.launch {
                importAttachment(viewModel, "Couldn't extract text from that document.") {
                    AttachmentFactory.fromDocument(context, uri)
                }
            }
        }
    }

    var cameraFile by remember { mutableStateOf<File?>(null) }
    val cameraPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicture(),
    ) { success ->
        val file = cameraFile
        if (!success || file == null || !file.exists()) {
            file?.delete()
        } else {
            launchScope.launch {
                try {
                    val uri = FileProvider.getUriForFile(
                        context,
                        "${context.packageName}.fileprovider",
                        file,
                    )
                    importAttachment(viewModel, "Couldn't read the captured photo.") {
                        AttachmentFactory.fromImage(context, uri, file.name)
                    }
                } finally {
                    file.delete()
                }
            }
        }
    }

    fun openCamera() {
        try {
            val dir = File(context.cacheDir, "captures").apply { mkdirs() }
            val file = File(dir, "capture_${System.currentTimeMillis()}.jpg")
            cameraFile = file
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file,
            )
            cameraPicker.launch(uri)
        } catch (_: Exception) {
            viewModel.notice("Camera unavailable.")
        }
    }

    val cameraPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            launchScope.launch {
                delay(250)
                openCamera()
            }
        } else {
            viewModel.notice("Camera permission is needed to take a photo.")
        }
    }

    fun launchPickerAfterKeyboardCloses(action: () -> Unit) {
        focusManager.clearFocus()
        keyboardController?.hide()
        launchScope.launch {
            delay(250)
            action()
        }
    }

    fun pickDocument() {
        documentPicker.launch(
            arrayOf(
                "application/pdf",
                "text/plain",
                "text/markdown",
                "text/csv",
                "application/json",
                "application/xml",
                "text/x-java-source",
                "text/html",
            ),
        )
    }

    var followResponse by remember(conversationId) { mutableStateOf(true) }
    var userDragging by remember(conversationId) { mutableStateOf(false) }
    val isDragged by listState.interactionSource.collectIsDraggedAsState()
    LaunchedEffect(listState, isDragged) {
        if (isDragged) followResponse = false
    }
    // Hold streaming Markdown steady whenever the reader has scrolled away, so live growth
    // cannot slide the visible text. Programmatic auto-follow keeps following normally.
    val isScrolling by remember(listState, conversationId) {
        derivedStateOf {
            isDragged || userDragging || !followResponse
        }
    }
    var initialReady by rememberSaveable(conversationId) { mutableStateOf(false) }
    val prewarmContentColor = MaterialTheme.colorScheme.onSurface.toArgb()
    val prewarmLinkColor = MaterialTheme.colorScheme.primary.toArgb()
    val prewarmCodeColor = MaterialTheme.colorScheme.surfaceContainerHigh.toArgb()
    val prewarmOutlineColor = MaterialTheme.colorScheme.outline.toArgb()

    // Pre-parse recent assistant replies (bounded size) before LazyColumn's first measure.
    LaunchedEffect(conversationId) {
        if (initialReady) return@LaunchedEffect
        val initial = container.chatRepository.observeMessages(conversationId).first()
        val warmSources = initial.asReversed()
            .filter { it.isAssistant && it.content.isNotBlank() && it.content.length <= 20_000 }
            .take(2)
            .map { it.content }
        dev.lmchat.ui.components.prewarmAssistantMarkdown(
            context, warmSources, prewarmContentColor, prewarmLinkColor, prewarmCodeColor, prewarmOutlineColor,
        )
        initialReady = true
    }

    val messageScrollConnection = remember(listState, conversationId) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput && available.y > 0f) {
                    followResponse = false
                }
                return Offset.Zero
            }
        }
    }
    LaunchedEffect(listState, conversationId) {
        var lastLatestId: String? = null
        var lastLatestHeight: Int? = null
        var lastItemCount = -1
        snapshotFlow {
            val info = listState.layoutInfo
            FollowSnapshot(
                latestId = messages.lastOrNull()?.id,
                latestHeight = info.visibleItemsInfo.firstOrNull { it.index == 0 }?.size,
                itemCount = info.totalItemsCount,
                scrolling = listState.isScrollInProgress,
                canScrollBackward = listState.canScrollBackward,
                index = listState.firstVisibleItemIndex,
                offset = listState.firstVisibleItemScrollOffset,
            )
        }.collect { snap ->
            val contentChanged = snap.latestId != lastLatestId ||
                snap.itemCount != lastItemCount ||
                (snap.latestHeight != null && lastLatestHeight != null && snap.latestHeight != lastLatestHeight)
            lastLatestId = snap.latestId
            lastItemCount = snap.itemCount
            if (snap.latestHeight != null) lastLatestHeight = snap.latestHeight
            if (!followResponse) {
                // reverseLayout: canScrollBackward == can scroll toward index 0 (latest message at bottom).
                if (!snap.scrolling && !snap.canScrollBackward) followResponse = true
                return@collect
            }
            if (contentChanged) {
                delay(16)
                if (followResponse && !listState.isScrollInProgress && listState.canScrollBackward) {
                    listState.scrollToItem(0, 0)
                }
            } else if (
                !snap.scrolling && snap.canScrollBackward &&
                (snap.index != 0 || snap.offset != 0) &&
                !isDragged && !userDragging
            ) {
                // Viewport moved away without new content (accessibility, keyboard, or programmatic scroll).
                followResponse = false
            }
        }
    }

    val serverDisplayLabel = server?.let { active ->
        savedServers.firstOrNull { it.info.baseUrl == active.baseUrl }?.name?.takeIf { it.isNotBlank() }
            ?: active.label.removePrefix("https://")
    } ?: if (connection == ConnectionStatus.CHECKING) "Connecting…" else "No server configured"

    Scaffold(
        topBar = {
            TopAppBar(
                expandedHeight = 84.dp,
                title = {
                    Column {
                        Text(
                            conversation?.title.orEmpty(),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable(enabled = !isStreaming) { showModelPicker = true }
                                .padding(vertical = 1.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                selectedModel ?: if (conversation == null) "" else "Select model",
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (selectedModel == null) MaterialTheme.colorScheme.onSurfaceVariant
                                    else MaterialTheme.colorScheme.primary,
                                modifier = Modifier.weight(1f, fill = false),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Icon(
                                Icons.Outlined.KeyboardArrowDown,
                                contentDescription = "Choose model",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable { showServerDialog = true }
                                .semantics(mergeDescendants = true) {
                                    contentDescription = "Server $serverDisplayLabel"
                                    stateDescription = when (connection) {
                                        ConnectionStatus.CONNECTED -> "Connected"
                                        ConnectionStatus.ERROR -> "Connection error"
                                        ConnectionStatus.CHECKING -> "Checking connection"
                                    }
                                }
                                .padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = when (connection) {
                                    ConnectionStatus.CONNECTED -> LMConnectionOk
                                    ConnectionStatus.ERROR -> MaterialTheme.colorScheme.error
                                    ConnectionStatus.CHECKING -> MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.size(7.dp),
                            ) {}
                            Text(
                                serverDisplayLabel,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = { viewModel.exitChat(onBack) }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    Box {
                        IconButton(onClick = { optionsMenuOpen = true }) {
                            Icon(Icons.Default.MoreVert, contentDescription = "Chat options")
                        }
                        DropdownMenu(
                            expanded = optionsMenuOpen,
                            onDismissRequest = { optionsMenuOpen = false },
                        ) {
                            DropdownMenuItem(
                                text = { Text("Choose server") },
                                onClick = {
                                    optionsMenuOpen = false
                                    showServerDialog = true
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("Rename chat") },
                                onClick = {
                                    optionsMenuOpen = false
                                    renameText = conversation?.title.orEmpty()
                                    showRenameDialog = true
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("Delete chat", color = MaterialTheme.colorScheme.error) },
                                onClick = {
                                    optionsMenuOpen = false
                                    showDeleteDialog = true
                                },
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                ),
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .consumeWindowInsets(padding),
        ) {
            Box(Modifier.weight(1f).fillMaxWidth()) {
                if (initialReady && messages.isEmpty()) {
                    EmptyChatWelcome(
                        model = selectedModel,
                        serverLabel = serverDisplayLabel,
                        modifier = Modifier.align(Alignment.Center),
                    )
                }
                if (!initialReady) return@Box
                LazyColumn(
                    state = listState,
                    // Bottom-anchored: index 0 is the latest message pinned to the bottom even as Markdown grows.
                    reverseLayout = true,
                    modifier = Modifier
                        .fillMaxSize()
                        .nestedScroll(messageScrollConnection)
                        .pointerInput(listState, conversationId) {
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                                var dragging = false
                                try {
                                    while (true) {
                                        val event = awaitPointerEvent(PointerEventPass.Initial)
                                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                        val delta = change.position - down.position
                                        if (!dragging &&
                                            abs(delta.y) > viewConfiguration.touchSlop &&
                                            abs(delta.y) > abs(delta.x)
                                        ) {
                                            dragging = true
                                            followResponse = false
                                            userDragging = true
                                        }
                                        if (!change.pressed) break
                                    }
                                } finally {
                                    if (dragging) userDragging = false
                                }
                            }
                        },
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 16.dp),
                ) {

                    itemsIndexed(messages.asReversed(), key = { _, message -> message.id }) { reversedIndex, message ->
                        val canRetry = reversedIndex == 0 &&
                            message.isAssistant &&
                            message.status == "error"
                        MessageBubble(
                            message = message,
                            isLatest = reversedIndex == 0,
                            isScrolling = isScrolling,
                            onRetry = if (canRetry) ({ viewModel.retryResponse(message.id) }) else null,
                            actionsEnabled = !isBusy,
                            onResend = { resendTarget = message },
                            onEdit = if (message.isUser) ({
                                editTarget = message
                                editText = message.content
                            }) else null,
                            onDelete = { deleteTarget = message },
                            toolStatus = if (message.status == "streaming") toolStatus else null,
                            expandThinking = showThinking,
                        )
                    }
                }

                if (showJumpToBottom) {
                    SmallFloatingActionButton(
                        onClick = {
                            followResponse = true
                            launchScope.launch {
                                listState.scrollToItem(0, 0)
                            }
                        },
                        modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp),
                        shape = CircleShape,
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                    ) {
                        Icon(Icons.Default.ArrowDownward, contentDescription = "Jump to latest message")
                    }
                }
            }

            // Pending attachments preview
            if (pending.isNotEmpty()) {
                PendingAttachmentsRow(
                    attachments = pending,
                    onRemove = { viewModel.removePendingAttachment(it) },
                )
            }

            // Input bar
            InputBar(
                text = text,
                onTextChange = { text = it },
                isStreaming = isStreaming,
                canSend = !isBusy && (text.isNotBlank() || pending.isNotEmpty()),
                onSend = {
                    if (!isStreaming && viewModel.send(text)) {
                        followResponse = true
                        text = ""
                    }
                },
                onStop = { viewModel.stop() },
                onAttachClick = {
                    focusManager.clearFocus()
                    keyboardController?.hide()
                    launchScope.launch {
                        delay(250)
                        showAttachMenu = true
                    }
                },
                attachMenuExpanded = showAttachMenu,
                supportsImages = supportsImages,
                allowImagesOverride = allowImagesOverride,
                canOverrideImages = server != null && selectedModel != null,
                onAllowImagesChange = viewModel::setAllowImages,
                onAttachMenuDismiss = { showAttachMenu = false },
                contextChip = {
                    ContextChip(
                        estimatedTokens = estimateContextTokens(
                            systemPrompt = server?.let { container.settings.systemPromptFor(it) }?.trim()?.ifBlank { null }
                                ?: conversation?.systemPrompt,
                            messages = messages,
                            pendingAttachments = pending,
                        ),
                        exactContextTokens = currentContextTokens,
                        contextTokensEstimated = contextTokensEstimated,
                        contextLimit = contextLimit,
                        contextLimitLoading = contextLimitLoading,
                        isGoServer = server?.type == ServerType.OPENCODE_GO,
                        goUsage = if (server?.type == ServerType.OPENCODE_GO) goUsage else null,
                        onRefreshGoUsage = viewModel::refreshGoUsage,
                    )
                },
                onPickImage = {
                    showAttachMenu = false
                    launchPickerAfterKeyboardCloses { imagePicker.launch("image/*") }
                },
                onTakePhoto = {
                    showAttachMenu = false
                    launchPickerAfterKeyboardCloses {
                        cameraPermission.launch(Manifest.permission.CAMERA)
                    }
                },
                onPickDocument = {
                    showAttachMenu = false
                    launchPickerAfterKeyboardCloses(::pickDocument)
                },
            )
        }
    }

    // Server dialog
    if (showServerDialog) {
        ServerDialog(
            savedServers = savedServers,
            currentServer = server,
            initialHost = conversation?.host ?: (server?.host ?: ""),
            initialPort = conversation?.port ?: (server?.port ?: 0),
            initialType = server?.type ?: ServerType.AUTO,
            initialContextLimit = server?.contextLimitOverride,
            onDismiss = { showServerDialog = false },
            onSelectSaved = { saved ->
                viewModel.selectSavedServer(saved)
                showServerDialog = false
            },
            onConnect = { info ->
                viewModel.updateServerInfo(info)
                showServerDialog = false
            },
            onScan = {
                showServerDialog = false
                onOpenScanner()
            },
        )
    }

    editTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { editTarget = null },
            title = { Text("Edit and resend") },
            text = {
                Column {
                    Text("Messages after this one will be deleted and a new reply generated.")
                    TextField(value = editText, onValueChange = { editText = it },
                        label = { Text("Message") }, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                TextButton(enabled = !isBusy && (editText.isNotBlank() || target.attachments.isNotEmpty()),
                    onClick = {
                        followResponse = true
                        viewModel.editAndResend(target.id, editText)
                        editTarget = null
                    }) { Text("Resend") }
            },
            dismissButton = { TextButton(onClick = { editTarget = null }) { Text("Cancel") } },
        )
    }
    resendTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { resendTarget = null },
            title = { Text("Regenerate reply?") },
            text = { Text("The reply and all later messages will be deleted and a new reply generated.") },
            confirmButton = {
                TextButton(enabled = !isBusy, onClick = {
                    followResponse = true
                    viewModel.resend(target)
                    resendTarget = null
                }) { Text("Regenerate") }
            },
            dismissButton = { TextButton(onClick = { resendTarget = null }) { Text("Cancel") } },
        )
    }
    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Delete this message?") },
            text = { Text("This message and its attachments will be permanently deleted.") },
            confirmButton = {
                TextButton(enabled = !isBusy, onClick = {
                    viewModel.deleteMessage(target.id)
                    deleteTarget = null
                }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text("Cancel") } },
        )
    }

    // Delete dialog
    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = { Text("Delete this chat?") },
            text = { Text("All messages in this conversation will be permanently deleted.") },
            confirmButton = {
                TextButton(onClick = {
                    showDeleteDialog = false
                    viewModel.deleteConversation(onBack)
                }) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) { Text("Cancel") }
            },
        )
    }

    if (showRenameDialog) {
        AlertDialog(
            onDismissRequest = { showRenameDialog = false },
            title = { Text("Rename chat") },
            text = {
                TextField(
                    value = renameText,
                    onValueChange = { renameText = it },
                    label = { Text("Title") },
                    singleLine = true,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    if (renameText.isNotBlank()) viewModel.renameConversation(renameText)
                    showRenameDialog = false
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showRenameDialog = false }) { Text("Cancel") }
            },
        )
    }

    if (showModelPicker) {
        ModalBottomSheet(
            onDismissRequest = { showModelPicker = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        ) {
            ModelPickerContent(
                models = models,
                selected = selectedModel,
                isStreaming = isStreaming,
                onRefresh = viewModel::refreshModels,
                onSelect = { model ->
                    if (!isStreaming) viewModel.selectModel(model)
                    showModelPicker = false
                },
            )
        }
    }
}

/* ==================================================================== */

@Composable
private fun EmptyChatWelcome(
    model: String?,
    serverLabel: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 32.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.size(64.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    Icons.AutoMirrored.Outlined.Chat,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(30.dp),
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            "Start a conversation",
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
        )
        Text(
            text = model?.let { "Ask $it anything" } ?: "Choose a model above to get started",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = serverLabel,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun ModelPickerContent(
    models: List<String>,
    selected: String?,
    isStreaming: Boolean,
    onRefresh: () -> Unit,
    onSelect: (String) -> Unit,
) {
    var query by remember { mutableStateOf("") }
    val filtered = if (query.isBlank()) models else models.filter { it.contains(query.trim(), ignoreCase = true) }
    Column(
        Modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 20.dp, bottom = 36.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text("Select model", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            IconButton(onClick = onRefresh, enabled = !isStreaming) {
                Icon(
                    Icons.Default.Refresh,
                    contentDescription = "Refresh models",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (models.size > 12) {
            Spacer(Modifier.height(4.dp))
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("Filter models") },
                singleLine = true,
            )
        }
        Spacer(Modifier.height(8.dp))
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 440.dp)) {
            if (filtered.isEmpty()) {
                item {
                    Text(
                        if (models.isEmpty()) "No models found" else "No matching models",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 16.dp),
                    )
                }
            }
            items(filtered, key = { it }) { model ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(enabled = !isStreaming) { onSelect(model) }
                        .padding(horizontal = 8.dp, vertical = 13.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        model,
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyLarge,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    if (model == selected) {
                        Spacer(Modifier.width(12.dp))
                        Icon(
                            Icons.Default.Check,
                            contentDescription = "Selected model",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
        }
    }
}

/** Read-only tap detector (Initial pass, never consumes events) so native selectable TextViews still select/scroll. */
private fun Modifier.tapObserver(onTap: () -> Unit): Modifier = pointerInput(onTap) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        var moved = false
        var upTime = down.uptimeMillis
        var done = false
        while (!done) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            val change = event.changes.firstOrNull { it.id == down.id } ?: break
            if ((change.position - down.position).getDistance() > viewConfiguration.touchSlop) moved = true
            upTime = change.uptimeMillis
            if (!change.pressed) done = true
        }
        if (!moved && upTime - down.uptimeMillis < 500) onTap()
    }
}

private data class FollowSnapshot(
    val latestId: String?,
    val latestHeight: Int?,
    val itemCount: Int,
    val scrolling: Boolean,
    val canScrollBackward: Boolean,
    val index: Int,
    val offset: Int,
)

private fun estimateContextTokens(
    systemPrompt: String?,
    messages: List<UiMessage>,
    pendingAttachments: List<Attachment>,
): Int {
    val characterCount = (systemPrompt.orEmpty().length) +
        messages.sumOf { message ->
            message.content.length + message.attachments.sumOf { it.text?.length ?: 0 }
        } + pendingAttachments.sumOf { it.text?.length ?: 0 }
    return (characterCount / 4) + (messages.size * 4)
}

@Composable
private fun ContextChip(
    estimatedTokens: Int,
    exactContextTokens: Int?,
    contextTokensEstimated: Boolean,
    contextLimit: Int?,
    contextLimitLoading: Boolean,
    isGoServer: Boolean,
    goUsage: GoUsage?,
    onRefreshGoUsage: () -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    val usedTokens = exactContextTokens ?: estimatedTokens
    val approximate = exactContextTokens == null || contextTokensEstimated
    val hasLimit = contextLimit != null && contextLimit > 0
    val percent = if (hasLimit) {
        ((usedTokens.toDouble() / contextLimit) * 100).roundToInt().coerceAtLeast(0)
    } else null
    val progressColor = when {
        percent == null -> MaterialTheme.colorScheme.outlineVariant
        percent >= 90 -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.primary
    }
    val trackColor = MaterialTheme.colorScheme.outline
    val label = percent?.let { "$it%" } ?: "Context"

    Box {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier
                .height(30.dp)
                .clip(RoundedCornerShape(15.dp))
                .background(MaterialTheme.colorScheme.surfaceContainer)
                .semantics(mergeDescendants = true) {
                    contentDescription = if (percent != null) {
                        "Context $percent percent used. Tap for details"
                    } else "Context usage unknown limit. Tap for details"
                }
                .clickable {
                    open = true
                    if (isGoServer) onRefreshGoUsage()
                }
                .padding(horizontal = 10.dp),
        ) {
            Canvas(Modifier.size(14.dp)) {
                val strokeWidth = 2.5.dp.toPx()
                val radius = (size.minDimension - strokeWidth) / 2
                drawCircle(color = trackColor, radius = radius, style = Stroke(width = strokeWidth))
                if (percent != null && percent > 0) {
                    drawArc(
                        color = progressColor,
                        startAngle = -90f,
                        sweepAngle = 360f * (percent.coerceIn(0, 100) / 100f),
                        useCenter = false,
                        topLeft = Offset(center.x - radius, center.y - radius),
                        size = Size(radius * 2, radius * 2),
                        style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
                    )
                }
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                softWrap = false,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        androidx.compose.material3.DropdownMenu(
            expanded = open,
            onDismissRequest = { open = false },
        ) {
            Column(
                Modifier
                    .padding(horizontal = 16.dp, vertical = 12.dp)
                    .widthIn(min = 210.dp),
            ) {
                Text(
                    "Context",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
                Spacer(Modifier.height(4.dp))
                val prefix = if (approximate) "~" else ""
                Text(
                    text = if (hasLimit) {
                        "${prefix}${formatTokens(usedTokens)} / ${formatTokens(contextLimit)} tokens"
                    } else {
                        "${prefix}${formatTokens(usedTokens)} tokens used"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = if (hasLimit) {
                        if (approximate) "Estimated from message size" else "Reported by server"
                    } else {
                        if (contextLimitLoading) "Context limit loading…" else "Context limit unavailable"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                val windows = goUsage?.let { usage ->
                    listOf(
                        "5h" to usage.rolling,
                        "Week" to usage.weekly,
                        "Month" to usage.monthly,
                    ).mapNotNull { (label, window) -> window?.let { label to it } }
                }.orEmpty()
                if (isGoServer) {
                    // Ticks only while the popup is open so reset countdowns stay current.
                    var now by remember { mutableStateOf(System.currentTimeMillis()) }
                    LaunchedEffect(Unit) {
                        while (true) {
                            delay(30_000)
                            now = System.currentTimeMillis()
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    HorizontalDivider()
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Text(
                            "Go limits (used)",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(onClick = onRefreshGoUsage, modifier = Modifier.size(30.dp)) {
                            Icon(
                                Icons.Default.Refresh,
                                contentDescription = "Refresh usage",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(15.dp),
                            )
                        }
                    }
                    if (windows.isEmpty()) {
                        Text(
                            "Usage unavailable — tap refresh to retry",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 4.dp),
                        )
                    }
                    windows.forEach { (label, window) ->
                        val textColor = if (window.rateLimited) MaterialTheme.colorScheme.error
                            else MaterialTheme.colorScheme.onSurface
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = 2.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(label, style = MaterialTheme.typography.bodySmall, color = textColor)
                            Text(
                                "${(window.percent ?: 0.0).roundToInt()}%",
                                style = MaterialTheme.typography.bodySmall,
                                color = textColor,
                            )
                        }
                        if (window.rateLimited) {
                            val secondsLeft = runCatching {
                                java.time.Duration.between(
                                    java.time.Instant.ofEpochMilli(now),
                                    java.time.Instant.parse(window.resetsAt),
                                ).seconds
                            }.getOrNull()
                            Text(
                                if (secondsLeft != null && secondsLeft > 0) {
                                    "Resets in ${formatDurationShort(secondsLeft)}"
                                } else "Resets soon",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun InputBar(
    text: String,
    onTextChange: (String) -> Unit,
    isStreaming: Boolean,
    canSend: Boolean,
    onSend: () -> Unit,
    onStop: () -> Unit,
    onAttachClick: () -> Unit,
    attachMenuExpanded: Boolean,
    supportsImages: Boolean?,
    allowImagesOverride: Boolean,
    canOverrideImages: Boolean,
    onAllowImagesChange: (Boolean) -> Unit,
    onAttachMenuDismiss: () -> Unit,
    contextChip: @Composable () -> Unit,
    onPickImage: () -> Unit,
    onTakePhoto: () -> Unit,
    onPickDocument: () -> Unit,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .imePadding()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) {
            androidx.compose.foundation.text.BasicTextField(
                value = text,
                onValueChange = onTextChange,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 32.dp)
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                maxLines = 5,
                cursorBrush = Brush.linearGradient(
                    listOf(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.primary),
                    Offset.Zero,
                    Offset.Infinite,
                ),
                textStyle = MaterialTheme.typography.bodyLarge.copy(
                    color = MaterialTheme.colorScheme.onSurface,
                ),
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions.Default.copy(
                    imeAction = ImeAction.Send,
                ),
                keyboardActions = androidx.compose.foundation.text.KeyboardActions(
                    onSend = { if (canSend && !isStreaming) onSend() },
                ),
            ) { innerTextField ->
                if (text.isEmpty()) {
                    Text(
                        "Message…",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
                innerTextField()
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onAttachClick, modifier = Modifier.size(38.dp)) {
                    Icon(
                        Icons.Default.AttachFile,
                        contentDescription = "Attach",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(21.dp),
                    )
                }
                Spacer(Modifier.width(4.dp))
                contextChip()
                Spacer(Modifier.weight(1f))
                if (isStreaming) {
                    Surface(
                        onClick = onStop,
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(38.dp),
                    ) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Default.Stop,
                                contentDescription = "Stop",
                                tint = MaterialTheme.colorScheme.onError,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                } else {
                    val enabled = canSend
                    Surface(
                        onClick = { if (enabled) onSend() },
                        shape = CircleShape,
                        color = if (enabled) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier.size(38.dp),
                    ) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.AutoMirrored.Filled.Send,
                                contentDescription = "Send",
                                tint = if (enabled) MaterialTheme.colorScheme.onPrimary
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
            }
        }
    }

    if (attachMenuExpanded) {
        ModalBottomSheet(
            onDismissRequest = onAttachMenuDismiss,
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ) {
            val imageHint = when (supportsImages) {
                true -> "Pick a photo from your device"
                false -> "This model does not support images"
                null -> "Image support not confirmed"
            }
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 20.dp, bottom = 32.dp),
            ) {
                Text(
                    "Attach",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(start = 8.dp, bottom = 8.dp),
                )
                AttachSheetRow(
                    icon = Icons.Outlined.Image,
                    title = "Choose image",
                    subtitle = imageHint,
                    enabled = supportsImages == true,
                    onClick = onPickImage,
                )
                AttachSheetRow(
                    icon = Icons.Outlined.PhotoCamera,
                    title = "Take photo",
                    subtitle = if (supportsImages == true) "Capture a photo with the camera" else imageHint,
                    enabled = supportsImages == true,
                    onClick = onTakePhoto,
                )
                if (canOverrideImages) {
                    AttachSheetRow(
                        icon = Icons.Outlined.CheckCircle,
                        title = "Allow images for this model",
                        subtitle = "Use when you know this model supports vision",
                        onClick = { onAllowImagesChange(!allowImagesOverride) },
                        trailing = {
                            Switch(checked = allowImagesOverride, onCheckedChange = null)
                        },
                    )
                }
                AttachSheetRow(
                    icon = Icons.Outlined.Description,
                    title = "Attach document",
                    subtitle = "Extract text from PDF, text, or code files",
                    onClick = onPickDocument,
                )
            }
        }
    }
}

@Composable
private fun AttachSheetRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = if (enabled) MaterialTheme.colorScheme.onSurfaceVariant
            else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
            modifier = Modifier.size(22.dp),
        )
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.titleSmall,
                color = if (enabled) MaterialTheme.colorScheme.onSurface
                else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
            )
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (enabled) 1f else 0.6f),
            )
        }
        trailing?.invoke()
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PendingAttachmentsRow(
    attachments: List<Attachment>,
    onRemove: (Attachment) -> Unit,
) {
    FlowRow(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        attachments.forEach { attachment ->
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
            ) {
                Row(
                    Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (attachment.kind == AttachmentKind.IMAGE) {
                        AsyncImage(
                            model = attachment.dataUri(),
                            contentDescription = attachment.name,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(48.dp).clip(RoundedCornerShape(6.dp)),
                        )
                    } else {
                        Icon(
                            Icons.Default.Description,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(
                        attachment.name ?: "attachment",
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    IconButton(onClick = { onRemove(attachment) }) {
                        Icon(
                            Icons.Outlined.Close,
                            contentDescription = "Remove",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
        }
    }
}

private sealed interface StoredImageState {
    data object Loading : StoredImageState
    data class Loaded(val bitmap: ImageBitmap) : StoredImageState
    data object Failed : StoredImageState
}

/** Decodes the image bytes persisted in Room, independent of the source URI or Coil data-URI support. */
@Composable
private fun StoredImage(
    base64: String?,
    cacheKey: String,
    contentDescription: String?,
    contentScale: ContentScale,
    modifier: Modifier = Modifier,
) {
    val state by produceState<StoredImageState>(StoredImageState.Loading, cacheKey) {
        value = withContext(Dispatchers.IO) {
            runCatching { decodeStoredImage(base64) }
                .getOrNull()
                ?.let(StoredImageState::Loaded)
                ?: StoredImageState.Failed
        }
    }

    when (val imageState = state) {
        is StoredImageState.Loaded -> Image(
            bitmap = imageState.bitmap,
            contentDescription = contentDescription,
            contentScale = contentScale,
            modifier = modifier,
        )
        StoredImageState.Loading -> Box(
            modifier.background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
        }
        StoredImageState.Failed -> Box(
            modifier.background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                "Image unavailable",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

private fun decodeStoredImage(base64: String?): ImageBitmap? {
    if (base64.isNullOrBlank()) return null
    val bytes = Base64.decode(base64, Base64.DEFAULT)
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

    val longestSide = maxOf(bounds.outWidth, bounds.outHeight)
    var sampleSize = 1
    while (longestSide / sampleSize > 512) sampleSize *= 2
    val bitmap = BitmapFactory.decodeByteArray(
        bytes,
        0,
        bytes.size,
        BitmapFactory.Options().apply { inSampleSize = sampleSize },
    ) ?: return null

    val orientation = runCatching {
        ExifInterface(ByteArrayInputStream(bytes)).getAttributeInt(
            ExifInterface.TAG_ORIENTATION,
            ExifInterface.ORIENTATION_NORMAL,
        )
    }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
    val matrix = Matrix()
    when (orientation) {
        ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.setScale(-1f, 1f)
        ExifInterface.ORIENTATION_ROTATE_180 -> matrix.setRotate(180f)
        ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.setScale(1f, -1f)
        ExifInterface.ORIENTATION_TRANSPOSE -> {
            matrix.setRotate(90f)
            matrix.postScale(-1f, 1f)
        }
        ExifInterface.ORIENTATION_ROTATE_90 -> matrix.setRotate(90f)
        ExifInterface.ORIENTATION_TRANSVERSE -> {
            matrix.setRotate(270f)
            matrix.postScale(-1f, 1f)
        }
        ExifInterface.ORIENTATION_ROTATE_270 -> matrix.setRotate(270f)
    }
    val oriented = if (matrix.isIdentity) bitmap else Bitmap.createBitmap(
        bitmap,
        0,
        0,
        bitmap.width,
        bitmap.height,
        matrix,
        true,
    ).also { if (it !== bitmap) bitmap.recycle() }
    return oriented.asImageBitmap()
}

/* ---------------- Message bubble ---------------- */

@Composable
private fun MessageBubble(
    message: UiMessage,
    isLatest: Boolean,
    isScrolling: Boolean,
    onRetry: (() -> Unit)?,
    actionsEnabled: Boolean,
    onResend: () -> Unit,
    onEdit: (() -> Unit)?,
    onDelete: () -> Unit,
    toolStatus: String? = null,
    expandThinking: Boolean = false,
) {
    val isUser = message.isUser
    var actionsRevealed by remember { mutableStateOf(false) }
    var openTool by remember { mutableStateOf<TraceEntry?>(null) }
    val maxBubbleWidth = minOf(420.dp, (LocalConfiguration.current.screenWidthDp * 0.78f).dp)
    val tapRevealModifier = if (isLatest) Modifier else Modifier.tapObserver { actionsRevealed = !actionsRevealed }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalAlignment = if (isUser) Alignment.End else Alignment.Start,
    ) {
        // Attachments above the text.
        if (message.attachments.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                message.attachments.take(4).forEachIndexed { index, attachment ->
                    if (attachment.kind == AttachmentKind.IMAGE) {
                        StoredImage(
                            base64 = attachment.base64,
                            cacheKey = "${message.id}:$index",
                            contentDescription = attachment.name,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(96.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .border(
                                    1.dp,
                                    MaterialTheme.colorScheme.outlineVariant,
                                    RoundedCornerShape(12.dp),
                                ),
                        )
                    } else {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                        ) {
                            Row(
                                Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    Icons.Default.Description,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    attachment.name ?: "attachment",
                                    style = MaterialTheme.typography.labelLarge,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        }

        // Legacy messages stored one reasoning string; newer turns store an ordered trace.
        val legacyReasoning = if (message.trace.isEmpty()) message.reasoning?.takeIf { it.isNotBlank() } else null
        if (message.isAssistant && legacyReasoning != null) {
            ThinkingBlock(
                text = legacyReasoning,
                active = message.status == "streaming" && message.content.isBlank(),
                expandable = expandThinking,
            )
            Spacer(Modifier.height(6.dp))
        }
        val lastTrace = message.trace.lastOrNull()
        if (message.isAssistant && message.trace.isNotEmpty()) {
            message.trace.forEach { entry ->
                when (entry.kind) {
                    TraceKind.THOUGHT -> {
                        ThinkingBlock(
                            text = entry.text,
                            active = message.status == "streaming" &&
                                message.content.isBlank() &&
                                entry === lastTrace,
                            expandable = expandThinking,
                            durationMs = entry.durationMs,
                        )
                        Spacer(Modifier.height(6.dp))
                    }
                    TraceKind.TEXT -> {
                        AssistantMarkdown(
                            text = entry.text,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).then(tapRevealModifier),
                            isScrolling = isScrolling,
                        )
                    }
                    TraceKind.TOOL -> {
                        ToolCallRow(
                            entry = entry,
                            running = message.status == "streaming" && entry.result == null,
                            onClick = { openTool = entry },
                        )
                    }
                }
            }
        }

        val traceIsActive = lastTrace?.let { entry ->
            entry.kind == TraceKind.THOUGHT && message.status == "streaming" && message.content.isBlank() ||
                (entry.kind == TraceKind.TOOL && entry.result == null && message.status == "streaming")
        } == true
        if (message.status == "streaming" && message.content.isBlank() && !traceIsActive) {
            Column(Modifier.padding(horizontal = 16.dp), horizontalAlignment = Alignment.Start) {
                TypingIndicator()
                if (toolStatus != null) {
                    Text(
                        text = toolStatus,
                        modifier = Modifier.padding(vertical = 4.dp),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        } else if (message.content.isNotBlank()) {
            if (message.isAssistant) {
                // Assistant replies flow on the canvas like a document, without a bubble.
                AssistantMarkdown(
                    message.content,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).then(tapRevealModifier),
                    isScrolling = isScrolling,
                )
            } else {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.widthIn(max = maxBubbleWidth).then(tapRevealModifier),
                ) {
                    SelectionContainer {
                        Text(
                            text = message.content,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 11.dp),
                            color = MaterialTheme.colorScheme.onSurface,
                            style = MaterialTheme.typography.bodyLarge,
                        )
                    }
                }
            }
        }

        if (message.status == "error" && message.error != null) {
            Text(
                message.error,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.labelLarge,
            )
        }
        if (isLatest || actionsRevealed) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                modifier = Modifier.padding(horizontal = 6.dp),
            ) {
                if (message.isAssistant && message.content.isNotBlank()) {
                    var copied by remember { mutableStateOf(false) }
                    val clipboard = LocalClipboardManager.current
                    LaunchedEffect(copied) {
                        if (copied) {
                            delay(1500)
                            copied = false
                        }
                    }
                    BubbleActionIcon(
                        icon = if (copied) Icons.Default.Check else Icons.Outlined.ContentCopy,
                        desc = if (copied) "Copied" else "Copy message",
                        enabled = true,
                        onClick = {
                            clipboard.setText(AnnotatedString(message.content))
                            copied = true
                        },
                    )
                }
                if (onEdit != null) {
                    BubbleActionIcon(Icons.Outlined.Edit, "Edit and resend", actionsEnabled, onEdit)
                }
                BubbleActionIcon(
                    icon = Icons.Outlined.Refresh,
                    desc = if (onRetry != null) "Retry reply" else "Regenerate reply",
                    enabled = actionsEnabled,
                    onClick = { (onRetry ?: onResend)() },
                )
                BubbleActionIcon(Icons.Outlined.Delete, "Delete message", actionsEnabled, onDelete)
            }
        }
    }

    openTool?.let { entry ->
        ToolDetailSheet(entry = entry, onDismiss = { openTool = null })
    }
}

@Composable
private fun ToolCallRow(entry: TraceEntry, running: Boolean, onClick: () -> Unit) {
    val clickable = !running && entry.result != null
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 2.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(enabled = clickable, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (running) {
            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 1.5.dp)
        } else {
            Icon(
                imageVector = if (entry.toolName == WebTools.TOOL_SEARCH) Icons.Outlined.Language else Icons.Default.Description,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }
        Text(
            text = toolRowTitle(entry, running),
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium,
            color = if (clickable) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (clickable) {
            Icon(
                imageVector = Icons.Default.ChevronRight,
                contentDescription = "View tool details",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

private data class ToolOverviewItem(
    val title: String,
    val subtitle: String?,
    val body: String,
)

private fun shortToolHost(url: String): String =
    url.substringAfter("://", url)
        .substringBefore("/")
        .substringBefore("?")
        .removePrefix("www.")
        .ifBlank { url }

private fun parseToolOverview(entry: TraceEntry, result: String): List<ToolOverviewItem> {
    val trimmed = result.trim()
    if (entry.toolName == WebTools.TOOL_SEARCH) {
        val blocks = trimmed.split(Regex("\\n\\s*\\n"))
        if (blocks.size > 1) {
            val items = blocks.drop(1).mapNotNull { block ->
                val lines = block.lines()
                val first = lines.firstOrNull()?.trim().orEmpty()
                if (first.isBlank() || first.startsWith("[")) return@mapNotNull null
                val title = first.replaceFirst(Regex("^\\d+\\.\\s*"), "").trim()
                if (title.isEmpty()) return@mapNotNull null
                val url = lines.firstOrNull { it.trim().startsWith("URL:") }
                    ?.trim()?.removePrefix("URL:")?.trim()?.takeIf { it.isNotEmpty() }
                val snippet = lines.drop(1)
                    .filterNot { it.trim().startsWith("URL:") }
                    .joinToString("\n").trim()
                ToolOverviewItem(
                    title = title,
                    subtitle = url?.let(::shortToolHost),
                    body = listOfNotNull(url, snippet.takeIf { it.isNotBlank() }).joinToString("\n\n"),
                )
            }
            if (items.isNotEmpty()) return items
        }
    }
    if (entry.toolName == WebTools.TOOL_FETCH) {
        val url = toolArgument(entry, "url")
        val prefix = url?.let { "Content of $it:" }
        if (prefix != null && trimmed.startsWith(prefix)) {
            return listOf(
                ToolOverviewItem(
                    title = url,
                    subtitle = shortToolHost(url),
                    body = trimmed.removePrefix(prefix).trim(),
                ),
            )
        }
    }
    return emptyList()
}

@Composable
private fun ToolOverviewItemRow(item: ToolOverviewItem) {
    var expanded by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .clickable { expanded = !expanded }
                .padding(vertical = 10.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = if (expanded) Int.MAX_VALUE else 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (expanded && !item.subtitle.isNullOrBlank()) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = item.subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Icon(
                imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                contentDescription = if (expanded) "Collapse result" else "Expand result",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp).size(18.dp),
            )
        }
        if (expanded && item.body.isNotBlank()) {
            SelectionContainer {
                Text(
                    text = item.body,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 10.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ToolDetailSheet(entry: TraceEntry, onDismiss: () -> Unit) {
    val overview = remember(entry) {
        entry.result?.let { parseToolOverview(entry, it) }.orEmpty()
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, bottom = 32.dp),
        ) {
            Text(
                text = toolRowTitle(entry, running = entry.result == null),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = entry.toolName,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(14.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            if (overview.isNotEmpty()) {
                Spacer(Modifier.height(4.dp))
                overview.forEachIndexed { index, item ->
                    if (index > 0) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
                    }
                    ToolOverviewItemRow(item)
                }
            } else {
                Spacer(Modifier.height(14.dp))
                SelectionContainer {
                    Text(
                        text = entry.result ?: "Still running…",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
    }
}

private fun toolArgument(entry: TraceEntry, name: String): String? = runCatching {
    JSON.parseToJsonElement(entry.arguments.ifBlank { "{}" }).jsonObject[name]?.jsonPrimitive?.contentOrNull
}.getOrNull()?.trim()?.takeIf { it.isNotBlank() }

private fun toolRowTitle(entry: TraceEntry, running: Boolean): String {
    fun preview(value: String, max: Int): String =
        if (value.length > max) value.take(max).trimEnd() + "…" else value
    return when (entry.toolName) {
        WebTools.TOOL_SEARCH -> {
            val query = toolArgument(entry, "query")
            if (query != null) {
                (if (running) "Searching for “" else "Searched for “") + preview(query, 72) + "”"
            } else if (running) "Searching the web…" else "Searched the web"
        }
        WebTools.TOOL_FETCH -> {
            val url = toolArgument(entry, "url")
            val target = url?.substringAfter("://")?.removePrefix("www.")?.trimEnd('/')?.substringBefore("?")
            when {
                target != null -> (if (running) "Reading " else "Read ") + preview(target, 64)
                running -> "Reading a web page…"
                else -> "Read a web page"
            }
        }
        else -> (if (running) "Running " else "Ran ") + entry.toolName
    }
}

@Composable
private fun BubbleActionIcon(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    desc: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(34.dp)
            .clip(CircleShape)
            .clickable(enabled = enabled, onClick = onClick),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = desc,
            modifier = Modifier.size(16.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (enabled) 1f else 0.4f),
        )
    }
}

@Composable
private fun ThinkingBlock(
    text: String,
    active: Boolean,
    expandable: Boolean,
    durationMs: Long? = null,
) {
    var override by rememberSaveable { mutableStateOf<Boolean?>(null) }
    val expanded = override ?: expandable
    val scrollState = rememberScrollState()
    val density = LocalDensity.current
    val maxTextHeight = with(density) { MaterialTheme.typography.bodySmall.lineHeight.toDp() * 6 }
    val containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    Surface(
        color = containerColor,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 2.dp),
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { override = !expanded }
                    .semantics(mergeDescendants = true) {}
                    .padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (active) {
                    CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 1.5.dp)
                }
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        if (active) "Thinking…" else "Thoughts",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (!active && durationMs != null) {
                        Text(
                            text = formatThoughtDuration(durationMs),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                        )
                    }
                }
                Icon(
                    imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = if (expanded) "Collapse thinking" else "Expand thinking",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )

            }
            if (!expanded) {
                Spacer(Modifier.height(4.dp))
                // Inspect only the tail so long thoughts don't rescan on every recomposition.
                val preview = remember(text) {
                    val tail = text.trimEnd().takeLast(64)
                    val line = tail.substringAfterLast('\n').trim()
                    if (line.length >= 64 || text.trimEnd().length > 64) "…${line.takeLast(64)}" else line
                }
                Text(
                    text = preview,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            } else {
                if (active) {
                    // Key only on scrollState: restarting on every text delta can starve scrollTo during long thoughts.
                    LaunchedEffect(scrollState) {
                        snapshotFlow { scrollState.maxValue }.collect { max ->
                            // Separate job so a user drag cancelling scrollTo cannot kill the follower.
                            if (max != Int.MAX_VALUE) launch { scrollState.scrollTo(max) }
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                val fadeHeight = 20.dp
                val fadeHeightPx = with(density) { fadeHeight.toPx() }
                val fadeBrush = remember(containerColor, fadeHeightPx) {
                    Brush.verticalGradient(
                        listOf(containerColor.copy(alpha = 0.92f), containerColor.copy(alpha = 0f)),
                    )
                }
                Box(Modifier.fillMaxWidth()) {
                    // Bounded inner scroll without SelectionContainer gesture interception.
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(max = maxTextHeight)
                            .clip(RoundedCornerShape(4.dp))
                            .verticalScroll(scrollState),
                    ) {
                        Text(
                            text = text,
                            modifier = Modifier.fillMaxWidth(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    // graphicsLayer updates only layer alpha on scroll: no recomposition or Brush allocation.
                    Spacer(
                        Modifier
                            .align(Alignment.TopCenter)
                            .fillMaxWidth()
                            .height(fadeHeight)
                            .graphicsLayer {
                                alpha = (scrollState.value / fadeHeightPx).coerceIn(0f, 1f)
                            }
                            .background(fadeBrush),
                    )
                }
            }
        }
    }
}

private fun formatThoughtDuration(durationMs: Long): String {
    val seconds = durationMs / 1000
    return if (seconds < 1) "<1s" else formatDurationShort(seconds)
}

@Composable
private fun TypingIndicator() {
    val transition = rememberInfiniteTransition(label = "typing")
    val alpha by transition.animateFloat(
        initialValue = 0.25f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = androidx.compose.animation.core.tween(500),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "typingAlpha",
    )
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(topEnd = 16.dp, bottomEnd = 16.dp, topStart = 16.dp, bottomStart = 4.dp),
    ) {
        Row(
            Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            repeat(3) { i ->
                Box(
                    Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(
                            MaterialTheme.colorScheme.onSurfaceVariant.copy(
                                alpha = alpha * (0.4f + 0.3f * i),
                            ),
                        ),
                )
                if (i < 2) Spacer(Modifier.width(6.dp))
            }
        }
    }
}

@Composable
private fun ServerDialog(
    savedServers: List<dev.lmchat.data.local.ServerEntity>,
    currentServer: ServerInfo?,
    initialHost: String,
    initialPort: Int,
    initialType: ServerType,
    initialContextLimit: Int?,
    onDismiss: () -> Unit,
    onSelectSaved: (dev.lmchat.data.local.ServerEntity) -> Unit,
    onConnect: (ServerInfo) -> Unit,
    onScan: () -> Unit,
) {
    var host by remember { mutableStateOf(initialHost) }
    var port by remember { mutableStateOf(initialPort.toString()) }
    // Never pre-fill another server's key into a manual server form.
    var apiKey by remember { mutableStateOf("") }
    var showManualForm by remember { mutableStateOf(false) }
    var type by remember { mutableStateOf(initialType) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (showManualForm) "Enter server details" else "Choose a server") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (showManualForm) {
                    ServerTypePicker(type) { selected ->
                        if (port.toIntOrNull() == type.defaultPort || port.toIntOrNull() !in 1..65535) {
                            port = selected.defaultPort.toString()
                        }
                        host = selected.hostAfterSwitchFrom(type, host)
                        // A key belongs to one provider; never carry it to or from a hosted one.
                        if (selected != type && (selected.fixedUrl != null || type.fixedUrl != null)) apiKey = ""
                        type = selected
                    }
                    if (type.fixedUrl == null) {
                        TextField(
                            value = host,
                            onValueChange = { host = it },
                            label = { Text("Host or full URL") },
                            supportingText = { Text("Full HTTP(S) URLs override the Port field.") },
                            placeholder = { Text("e.g. 192.168.1.20") },
                            singleLine = true,
                            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions.Default.copy(
                                keyboardType = KeyboardType.Uri,
                            ),
                        )
                        TextField(
                            value = if (isFullUrl(host)) serverPort(host, port)?.toString().orEmpty() else port,
                            onValueChange = { port = it.filter(Char::isDigit) },
                            label = { Text("Port") },
                            placeholder = { Text("1234") },
                            enabled = !isFullUrl(host),
                            supportingText = if (isFullUrl(host)) {{ Text("Set by the URL") }} else null,
                            singleLine = true,
                            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions.Default.copy(
                                keyboardType = KeyboardType.Number,
                            ),
                        )
                    }
                    TextField(
                        value = apiKey,
                        onValueChange = { apiKey = it },
                        label = { Text(if (type.isOpenCode) "OpenCode API key" else "API key (optional)") },
                        supportingText = if (type == ServerType.OPENCODE_GO) {{ Text("Go is meant for coding agents; OpenCode monitors its traffic.") }} else null,
                        singleLine = true,
                    )
                } else if (savedServers.isEmpty()) {
                    Text("No saved servers yet. Scan your network in Settings or enter a server address.")
                } else {
                    Text("Select a saved server to connect.")
                    LazyColumn(
                        modifier = Modifier.heightIn(max = 280.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(savedServers, key = { it.id }) { saved ->
                            val isSelected = saved.info.baseUrl == currentServer?.baseUrl
                            Surface(
                                onClick = {
                                    onSelectSaved(saved)
                                },
                                shape = RoundedCornerShape(12.dp),
                                color = if (isSelected) MaterialTheme.colorScheme.primaryContainer
                                    else MaterialTheme.colorScheme.surfaceVariant,
                            ) {
                                val address = serverAddress(saved.host, saved.port)
                                Column(Modifier.fillMaxWidth().padding(12.dp)) {
                                    Text(
                                        saved.name.ifBlank { address },
                                        style = MaterialTheme.typography.titleSmall,
                                    )
                                    if (saved.name.isNotBlank() && !saved.name.equals(address, ignoreCase = true)) {
                                        Text(
                                            address,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    if (isSelected) {
                                        Text(
                                            "Current server",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (showManualForm) {
                TextButton(enabled = host.isNotBlank() && serverPort(host, port) != null &&
                    (!type.isOpenCode || apiKey.isNotBlank()), onClick = {
                    val portValue = serverPort(host, port) ?: 0
                    if (host.isNotBlank() && portValue in 1..65535) {
                        onConnect(ServerInfo(host.trim(), portValue, apiKey, type,
                            initialContextLimit.takeIf { host.trim() == initialHost && portValue == initialPort }))
                    }
                }) { Text("Connect") }
            } else {
                TextButton(onClick = { showManualForm = true }) {
                    Text("Enter manually")
                }
            }
        },
        dismissButton = {
            Row {
                TextButton(onClick = onScan) { Text("Scan in Settings") }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        },
    )
}

private suspend fun importAttachment(
    viewModel: ChatViewModel,
    failureMessage: String,
    load: suspend () -> Attachment?,
) {
    try {
        val attachment = load()
        if (attachment != null) viewModel.addPendingAttachment(attachment)
        else viewModel.notice(failureMessage)
    } catch (error: AttachmentImportException) {
        viewModel.notice(error.message ?: failureMessage)
    }
}
