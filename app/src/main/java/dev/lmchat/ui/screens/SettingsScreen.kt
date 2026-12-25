package dev.lmchat.ui.screens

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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.lmchat.LMChatApplication
import dev.lmchat.data.local.ServerEntity
import dev.lmchat.data.repository.SettingsStore
import dev.lmchat.domain.ServerInfo
import dev.lmchat.domain.isFullUrl
import dev.lmchat.domain.serverAddress
import dev.lmchat.domain.serverPort
import dev.lmchat.domain.ServerType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    updates: UpdateViewModel,
    onBack: () -> Unit,
) {

    val context = androidx.compose.ui.platform.LocalContext.current
    val container = (context.applicationContext as LMChatApplication).container
    val settings = container.settings
    val servers by container.serverRepository.observeAll().collectAsState(initial = emptyList())
    val serverRepo = container.serverRepository

    var confirmDelete by remember { mutableStateOf<ServerEntity?>(null) }
    var editingServer by remember { mutableStateOf<ServerEntity?>(null) }
    var addingServer by remember { mutableStateOf(false) }
    var selectedDefault by remember { mutableStateOf(settings.host to settings.port) }
    var webSearch by remember { mutableStateOf(settings.webSearchEnabled) }
    var scannerExpanded by remember { mutableStateOf(false) }
    val showThinking by settings.showThinking.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    suspend fun selectDefaultIfNeeded(server: ServerEntity) {
        val hasSavedDefault = serverRepo.observeAll().first().any {
            it.host.equals(settings.host, ignoreCase = true) && it.port == settings.port
        }
        if (!hasSavedDefault) {
            settings.useServer(server.info)
            selectedDefault = server.host to server.port
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text("Settings") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                ),
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(
                start = 16.dp, end = 16.dp, top = 4.dp, bottom = 32.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            item {
                Column {
                    SectionHeader("Servers")
                    Card {
                        Column {
                            if (servers.isEmpty()) {
                                Text(
                                    "No saved servers yet. Add one below or scan your network.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(16.dp),
                                )
                            }
                            servers.forEachIndexed { index, server ->
                                if (index > 0) HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                                val isDefault = selectedDefault.first.equals(server.host, ignoreCase = true) &&
                                    selectedDefault.second == server.port
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            settings.useServer(server.info)
                                            selectedDefault = server.host to server.port
                                        }
                                        .padding(start = 16.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    val address = serverAddress(server.host, server.port)
                                    val hasCustomName = server.name.isNotBlank() &&
                                        !server.name.equals(address, ignoreCase = true)
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            text = server.name.ifBlank { address },
                                            style = MaterialTheme.typography.titleSmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        val subtitle = when {
                                            hasCustomName && isDefault -> "Default · $address"
                                            hasCustomName -> address
                                            isDefault -> "Default server"
                                            else -> null
                                        }
                                        if (subtitle != null) {
                                            Text(
                                                text = subtitle,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = if (isDefault) MaterialTheme.colorScheme.primary
                                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                    IconButton(onClick = { editingServer = server }) {
                                        Icon(
                                            Icons.Outlined.Edit,
                                            contentDescription = "Edit ${server.name}",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    IconButton(onClick = { confirmDelete = server }) {
                                        Icon(
                                            Icons.Outlined.Delete,
                                            contentDescription = "Delete",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                            HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { addingServer = true }
                                    .padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Icon(
                                    Icons.Default.Add,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp),
                                )
                                Text(
                                    "Add server manually",
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { scannerExpanded = !scannerExpanded }
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Icon(
                                    Icons.Outlined.Wifi,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(22.dp),
                                )
                                Column(Modifier.weight(1f)) {
                                    Text("Find server on local network", style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        "Scan for local LLM servers over Wi-Fi",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Icon(
                                    if (scannerExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (scannerExpanded) {
                                HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                                Box(Modifier.padding(16.dp)) {
                                    ScannerSection(
                                        onServerSaved = ::selectDefaultIfNeeded,
                                        showHeader = false,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item {
                Column {
                    SectionHeader("Chat")
                    Card {
                        Column {
                            SettingsToggleRow(
                                icon = Icons.Outlined.Language,
                                label = "Enable Web Access",
                                subtitle = "Let models search and read web pages",
                                checked = webSearch,
                                onCheckedChange = {
                                    webSearch = it
                                    settings.webSearchEnabled = it
                                },
                            )
                            HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                            SettingsToggleRow(
                                icon = Icons.Outlined.Psychology,
                                label = "Expand Thinking",
                                subtitle = "Show full thoughts instead of a one-line preview",
                                checked = showThinking,
                                onCheckedChange = settings::setShowThinking,
                            )
                        }
                    }
                }
            }

            item {
                Column {
                    SectionHeader("About")
                    Card {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Icon(
                                Icons.Outlined.Info,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(22.dp),
                            )
                            Text(
                                "Version ${updates.installedVersion}",
                                modifier = Modifier.weight(1f),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            val updateState by updates.state.collectAsState()
                            TextButton(
                                onClick = { updates.check(manual = true) },
                                enabled = !updateState.checking && !updateState.downloading,
                            ) {
                                Text(if (updateState.checking) "Checking…" else "Check for updates")
                            }
                        }
                    }
                }
            }
        }
    }

    confirmDelete?.let { server ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text("Delete server?") },
            text = { Text("Remove ${serverAddress(server.host, server.port)} from saved servers?") },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        val deletingDefault = settings.host.equals(server.host, ignoreCase = true) &&
                            settings.port == server.port
                        container.serverRepository.delete(server.id)
                        if (deletingDefault) {
                            val nextDefault = container.serverRepository.observeAll().first().firstOrNull()
                            settings.host = nextDefault?.host ?: "127.0.0.1"
                            settings.port = nextDefault?.port ?: SettingsStore.DEFAULT_PORT
                            settings.apiKey = nextDefault?.apiKey ?: ""
                            settings.serverType = nextDefault?.info?.type ?: ServerType.AUTO
                            settings.contextLimitOverride = nextDefault?.contextLimitOverride
                            selectedDefault = settings.host to settings.port
                        }
                        confirmDelete = null
                        snackbarHostState.showSnackbar(
                            if (deletingDefault) {
                                "Server deleted. Default updated to ${serverAddress(settings.host, settings.port)}."
                            } else {
                                "Server deleted"
                            },
                        )
                    }
                }) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = null }) { Text("Cancel") }
            },
        )
    }

    editingServer?.let { server ->
        EditServerDialog(
            server = server,
            settings = settings,
            loadModels = container.client::probeModels,
            onDismiss = { editingServer = null },
            onSave = { updated, preferredModel, systemPrompt ->
                scope.launch {
                    serverRepo.save(updated)
                    val isDefault = settings.host.equals(server.host, ignoreCase = true) && settings.port == server.port
                    if (isDefault) {
                        settings.useServer(updated.info)
                        selectedDefault = updated.host to updated.port
                    }
                    settings.setPreferredModelFor(updated.info, preferredModel)
                    settings.setSystemPromptFor(updated.info, systemPrompt)
                    editingServer = null
                    snackbarHostState.showSnackbar("Server updated")
                }
            },
        )
    }

    if (addingServer) {
        EditServerDialog(
            server = null,
            settings = settings,
            loadModels = container.client::probeModels,
            onDismiss = { addingServer = false },
            onSave = { added, preferredModel, systemPrompt ->
                scope.launch {
                    val existing = servers.firstOrNull { it.host.equals(added.host, ignoreCase = true) && it.port == added.port }
                    val serverToSave = if (existing == null) added else added.copy(id = existing.id)
                    serverRepo.save(serverToSave)
                    settings.setPreferredModelFor(serverToSave.info, preferredModel)
                    settings.setSystemPromptFor(serverToSave.info, systemPrompt)
                    selectDefaultIfNeeded(serverToSave)
                    addingServer = false
                    snackbarHostState.showSnackbar("Server added")
                }
            },
        )
    }
}

@Composable
private fun EditServerDialog(
    server: ServerEntity?,
    settings: SettingsStore,
    loadModels: suspend (ServerInfo) -> List<String>,
    onDismiss: () -> Unit,
    onSave: (ServerEntity, String, String) -> Unit,
) {
    val key = server?.id ?: "new"
    var name by remember(key) { mutableStateOf(server?.name.orEmpty()) }
    var host by remember(key) { mutableStateOf(server?.host ?: settings.host.takeUnless { it == "127.0.0.1" }.orEmpty()) }
    var portText by remember(key) { mutableStateOf((server?.port ?: settings.port).toString()) }
    // Never carry one server's key to another.
    var apiKey by remember(key) { mutableStateOf(server?.apiKey.orEmpty()) }
    var type by remember(key) { mutableStateOf(server?.info?.type ?: settings.serverType) }
    // A new server starts blank: another server's limit or model rarely applies to it.
    var contextLimitText by remember(key) { mutableStateOf(server?.contextLimitOverride?.toString().orEmpty()) }
    var preferredModel by remember(key) {
        mutableStateOf(server?.let { settings.preferredModelFor(it.info) }.orEmpty())
    }
    var systemPrompt by remember(key) {
        mutableStateOf(server?.let { settings.systemPromptFor(it.info) }.orEmpty())
    }
    var availableModels by remember(key) { mutableStateOf<List<String>>(emptyList()) }
    var modelsLoading by remember(key) { mutableStateOf(false) }
    var modelsExpanded by remember(key) { mutableStateOf(false) }
    val port = serverPort(host, portText)
    val contextLimit = when {
        contextLimitText.isBlank() -> null
        else -> contextLimitText.toIntOrNull()?.takeIf { it > 0 }
    }
    val canSave = host.isNotBlank() && port != null && (contextLimitText.isBlank() || contextLimit != null) &&
        (!type.isOpenCode || apiKey.isNotBlank())

    LaunchedEffect(host, portText, apiKey, type) {
        val candidateHost = host.trim()
        val candidatePort = serverPort(host, portText)
        if (candidateHost.isBlank() || candidatePort == null || candidatePort !in 1..65535 ||
            (type.isOpenCode && apiKey.isBlank())
        ) {
            availableModels = emptyList()
            modelsLoading = false
            return@LaunchedEffect
        }
        delay(400)
        modelsLoading = true
        val info = ServerInfo(candidateHost, candidatePort, apiKey.trim().ifBlank { null }, type)
        availableModels = try {
            loadModels(info)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            emptyList()
        }
        modelsLoading = false
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (server == null) "Add server manually" else "Edit saved server") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text("Name") }, singleLine = true)
                ServerTypePicker(type) { selected ->
                    if (type.fixedUrl != null || portText.toIntOrNull() == type.defaultPort ||
                        portText.toIntOrNull() !in 1..65535
                    ) {
                        portText = selected.defaultPort.toString()
                    }
                    host = selected.hostAfterSwitchFrom(type, host)
                    // A key belongs to one provider; never carry it to or from a hosted one.
                    if (selected != type && (selected.fixedUrl != null || type.fixedUrl != null)) apiKey = ""
                    type = selected
                }
                if (type.fixedUrl == null) {
                    OutlinedTextField(host, { host = it }, label = { Text("Host or full URL") }, supportingText = { Text("Full HTTP(S) URLs override the Port field.") }, singleLine = true)
                    OutlinedTextField(
                        if (isFullUrl(host)) port?.toString().orEmpty() else portText,
                        { portText = it.filter(Char::isDigit) }, label = { Text("Port") }, singleLine = true,
                        enabled = !isFullUrl(host),
                        supportingText = if (isFullUrl(host)) {{ Text("Set by the URL") }} else null,
                        keyboardOptions = KeyboardOptions.Default.copy(keyboardType = KeyboardType.Number),
                    )
                }
                OutlinedTextField(apiKey, { apiKey = it }, singleLine = true,
                    label = { Text(if (type.isOpenCode) "OpenCode API key" else "API key (optional)") },
                    supportingText = if (type == ServerType.OPENCODE_GO) {{ Text("Go is meant for coding agents; OpenCode monitors its traffic.") }} else null)
                OutlinedTextField(
                    contextLimitText, { contextLimitText = it.filter(Char::isDigit) },
                    label = { Text("Context limit override") }, singleLine = true,
                    keyboardOptions = KeyboardOptions.Default.copy(keyboardType = KeyboardType.Number),
                )
                Box {
                    OutlinedTextField(
                        preferredModel, { preferredModel = it }, label = { Text("Preferred model (optional)") }, singleLine = true,
                        placeholder = { Text("Auto-picks the first model") },
                        supportingText = when {
                            modelsLoading -> {{ Text("Loading models…") }}
                            availableModels.isNotEmpty() -> {{ Text("${availableModels.size} models available") }}
                            else -> null
                        },
                        trailingIcon = if (availableModels.isNotEmpty()) {
                            {
                                IconButton(onClick = { modelsExpanded = true }) {
                                    Icon(Icons.Default.ArrowDropDown, contentDescription = "Show available models")
                                }
                            }
                        } else null,
                    )
                    DropdownMenu(
                        expanded = modelsExpanded && availableModels.isNotEmpty(),
                        onDismissRequest = { modelsExpanded = false },
                        modifier = Modifier.heightIn(max = 280.dp),
                    ) {
                        availableModels.forEach { model ->
                            DropdownMenuItem(
                                text = { Text(model, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                onClick = {
                                    preferredModel = model
                                    modelsExpanded = false
                                },
                            )
                        }
                    }
                }
                OutlinedTextField(
                    systemPrompt, { systemPrompt = it }, label = { Text("System prompt") },
                    placeholder = { Text("Optional instructions sent to this server") }, minLines = 3, maxLines = 5,
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = canSave,
                onClick = {
                    onSave(
                        (server ?: ServerEntity(
                            id = "srv_${host.trim()}_${port}", name = name.trim(), host = host.trim(), port = port!!,
                            apiKey = null, createdAt = System.currentTimeMillis(),
                        )).copy(
                            name = name.trim().ifBlank { if (type.fixedUrl != null) type.label else serverAddress(host, port!!) },
                            host = host.trim(),
                            port = port!!,
                            apiKey = apiKey.trim().ifBlank { null },
                            serverType = type.name,
                            contextLimitOverride = contextLimit,
                        ),
                        preferredModel,
                        systemPrompt,
                    )
                },
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun SettingsToggleRow(
    icon: ImageVector,
    label: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(22.dp),
        )
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyLarge)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                checkedTrackColor = MaterialTheme.colorScheme.primary,
                uncheckedThumbColor = MaterialTheme.colorScheme.outline,
                uncheckedTrackColor = MaterialTheme.colorScheme.surfaceVariant,
                uncheckedBorderColor = MaterialTheme.colorScheme.outline,
            ),
        )
    }
}

@Composable
private fun SectionHeader(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 4.dp, bottom = 8.dp),
    )
}
