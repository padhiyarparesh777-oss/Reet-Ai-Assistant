package com.reet.reetu2.vm

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.reet.reetu2.ReetApp
import com.reet.reetu2.core.Assistant
import com.reet.reetu2.data.AssistantRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class ExploreUiState(
    val assistants: List<Assistant> = emptyList(),
    val query: String = "",
    val category: String? = null,
    val message: String? = null,
) {
    val visible: List<Assistant>
        get() {
            val clean = query.trim()
            return assistants.filter { assistant ->
                (category == null || assistant.category == category) &&
                    (clean.isEmpty() ||
                        assistant.name.contains(clean, ignoreCase = true) ||
                        assistant.description.contains(clean, ignoreCase = true))
            }
        }
}

class ExploreViewModel(application: Application) : AndroidViewModel(application) {

    private val app: ReetApp get() = getApplication()
    private val _state = MutableStateFlow(ExploreUiState())
    val state: StateFlow<ExploreUiState> = _state.asStateFlow()

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            val assistants = withContext(Dispatchers.IO) {
                app.assistantRepository.list()
            }
            _state.update { it.copy(assistants = assistants) }
        }
    }

    fun setQuery(query: String) = _state.update { it.copy(query = query) }

    fun setCategory(category: String?) = _state.update { it.copy(category = category) }

    fun create(
        name: String,
        description: String,
        instructions: String,
        category: String,
        knowledge: String,
    ) {
        if (name.isBlank() || instructions.isBlank()) {
            _state.update { it.copy(message = "A name and instructions are required.") }
            return
        }
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                app.assistantRepository.add(
                    Assistant(
                        name = name.trim(),
                        description = description.trim(),
                        instructions = instructions.trim(),
                        category = category,
                        emoji = "✨",
                        custom = true,
                        knowledge = knowledge.trim(),
                    ),
                )
            }
            _state.update { it.copy(message = "Assistant \"${name.trim()}\" created.") }
            refresh()
        }
    }

    fun delete(assistant: Assistant) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { app.assistantRepository.delete(assistant.id) }
            refresh()
        }
    }

    fun dismissMessage() = _state.update { it.copy(message = null) }

    val categories: List<String> get() = AssistantRepository.categories
}
