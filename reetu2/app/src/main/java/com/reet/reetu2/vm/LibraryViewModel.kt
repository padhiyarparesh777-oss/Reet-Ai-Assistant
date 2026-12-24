package com.reet.reetu2.vm

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.reet.reetu2.ReetApp
import com.reet.reetu2.core.LibraryItem
import com.reet.reetu2.core.LibraryKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class LibraryFilter(val label: String) {
    ALL("All"),
    IMAGES("Images"),
    DOCUMENTS("Documents"),
    AUDIO("Audio"),
    CHATS("Chats"),
}

enum class LibrarySort(val label: String) {
    NEWEST("Newest first"),
    OLDEST("Oldest first"),
    NAME("Name A–Z"),
}

data class LibraryUiState(
    val items: List<LibraryItem> = emptyList(),
    val query: String = "",
    val filter: LibraryFilter = LibraryFilter.ALL,
    val sort: LibrarySort = LibrarySort.NEWEST,
    val loaded: Boolean = false,
) {
    val visible: List<LibraryItem>
        get() {
            val filtered = items.filter { item ->
                val matchesFilter = when (filter) {
                    LibraryFilter.ALL -> true
                    LibraryFilter.IMAGES -> item.kind == LibraryKind.IMAGE || item.kind == LibraryKind.GENERATED_IMAGE
                    LibraryFilter.DOCUMENTS ->
                        item.kind == LibraryKind.DOCUMENT || item.kind == LibraryKind.FILE
                    LibraryFilter.AUDIO -> item.kind == LibraryKind.AUDIO
                    LibraryFilter.CHATS -> item.kind == LibraryKind.CONVERSATION
                }
                val matchesQuery = query.isBlank() || item.title.contains(query.trim(), ignoreCase = true)
                matchesFilter && matchesQuery
            }
            return when (sort) {
                LibrarySort.NEWEST -> filtered.sortedByDescending { it.createdAt }
                LibrarySort.OLDEST -> filtered.sortedBy { it.createdAt }
                LibrarySort.NAME -> filtered.sortedBy { it.title.lowercase() }
            }
        }
}

class LibraryViewModel(application: Application) : AndroidViewModel(application) {

    private val app: ReetApp get() = getApplication()
    private val _state = MutableStateFlow(LibraryUiState())
    val state: StateFlow<LibraryUiState> = _state.asStateFlow()

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            val items = withContext(Dispatchers.IO) {
                val files = app.libraryRepository.list()
                val chats = app.chatRepository.conversations().map { conversation ->
                    LibraryItem(
                        id = -conversation.id,
                        kind = LibraryKind.CONVERSATION,
                        title = conversation.title,
                        uri = "chat:${conversation.id}",
                        mime = "text/x-reet-chat",
                        createdAt = conversation.updatedAt,
                        conversationId = conversation.id,
                        textPreview = "",
                    )
                }
                files + chats
            }
            _state.update { it.copy(items = items, loaded = true) }
        }
    }

    fun setQuery(query: String) = _state.update { it.copy(query = query) }

    fun setFilter(filter: LibraryFilter) = _state.update { it.copy(filter = filter) }

    fun setSort(sort: LibrarySort) = _state.update { it.copy(sort = sort) }

    fun rename(item: LibraryItem, title: String) {
        val clean = title.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                if (item.kind == LibraryKind.CONVERSATION && item.conversationId != null) {
                    app.chatRepository.rename(item.conversationId, clean)
                } else {
                    app.libraryRepository.rename(item.id, clean)
                }
            }
            refresh()
        }
    }

    fun delete(item: LibraryItem) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                if (item.kind == LibraryKind.CONVERSATION && item.conversationId != null) {
                    app.chatRepository.delete(item.conversationId)
                } else {
                    app.libraryRepository.delete(item.id)
                }
            }
            refresh()
        }
    }

    suspend fun exportText(item: LibraryItem): String? = withContext(Dispatchers.IO) {
        val conversationId = item.conversationId ?: return@withContext null
        app.chatRepository.exportAsText(conversationId)
    }
}
