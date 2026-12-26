package dev.lmchat.ui.screens

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import dev.lmchat.AppContainer
import dev.lmchat.data.local.ConversationSearchMatch
import dev.lmchat.data.local.ConversationWithPreview
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class ChatListUiState(
    val conversations: List<ConversationWithPreview> = emptyList(),
    val defaultHost: String = "",
    val defaultPort: Int = 0,
    val connected: Boolean = false,
    val searchQuery: String = "",
    val searchResults: List<ConversationSearchMatch> = emptyList(),
    val searching: Boolean = false,
)

class ChatListViewModel(private val container: AppContainer) : ViewModel() {

    private val repo = container.chatRepository
    private val settings = container.settings

    private val defaultHost = MutableStateFlow(settings.host)
    private val defaultPort = MutableStateFlow(settings.port)
    private val searchQuery = MutableStateFlow("")

    private data class SearchOutcome(val query: String, val results: List<ConversationSearchMatch>)

    @OptIn(ExperimentalCoroutinesApi::class)
    private val searchOutcome: StateFlow<SearchOutcome> =
        searchQuery.flatMapLatest { raw ->
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) flowOf(SearchOutcome("", emptyList()))
            else repo.observeConversationSearch(trimmed).map { SearchOutcome(trimmed, it) }
        }.stateIn(viewModelScope, SharingStarted.Eagerly, SearchOutcome("", emptyList()))

    val uiState: StateFlow<ChatListUiState> =
        combine(
            repo.observeConversationsWithPreview(),
            defaultHost,
            defaultPort,
            searchQuery,
            searchOutcome,
        ) { list, host, port, query, outcome ->
            val trimmed = query.trim()
            val ready = outcome.query == trimmed
            ChatListUiState(
                conversations = list,
                defaultHost = host,
                defaultPort = port,
                connected = host.isNotBlank() && port > 0,
                searchQuery = query,
                searchResults = if (ready) outcome.results else emptyList(),
                searching = trimmed.isNotEmpty() && !ready,
            )
        }.stateIn(viewModelScope, SharingStarted.Eagerly, ChatListUiState())

    fun setSearchQuery(query: String) {
        searchQuery.value = query
    }

    private var creatingChat = false

    fun newChat(onCreated: (String) -> Unit) {
        if (creatingChat) return
        creatingChat = true
        viewModelScope.launch {
            try {
            // Settings can change while this ViewModel remains on the navigation
            // back stack, so read the persisted values when creating the chat.
            val hostValue = settings.host
            val portValue = settings.port
            defaultHost.value = hostValue
            defaultPort.value = portValue
            val server = hostValue.trim().takeIf { it.isNotBlank() }?.let { host ->
                settings.serverInfo()
            }
            val conv = repo.createConversation(
                server = server,
                model = server?.let { settings.preferredModelFor(it).ifBlank { null } },
                systemPrompt = server?.let { settings.systemPromptFor(it) },
            )
                onCreated(conv.id)
            } finally {
                creatingChat = false
            }
        }
    }

    fun rename(id: String, title: String) {
        viewModelScope.launch { repo.renameConversation(id, title) }
    }

    fun delete(id: String) {
        viewModelScope.launch { repo.deleteConversation(id) }
    }

    companion object {
        fun factory(container: AppContainer): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    ChatListViewModel(container) as T
            }
    }
}
