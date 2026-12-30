package com.reet.reetu2.vm

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.reet.reetu2.ReetApp
import com.reet.reetu2.core.Conversation
import com.reet.reetu2.core.Project
import com.reet.reetu2.core.ProjectFile
import com.reet.reetu2.util.FileIngest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class ProjectSummary(
    val project: Project,
    val chatCount: Int = 0,
    val fileCount: Int = 0,
)

data class ProjectsUiState(
    val projects: List<ProjectSummary> = emptyList(),
    val selectedProject: Project? = null,
    val files: List<ProjectFile> = emptyList(),
    val conversations: List<Conversation> = emptyList(),
    val busy: Boolean = false,
    val loaded: Boolean = false,
    val message: String? = null,
)

class ProjectsViewModel(application: Application) : AndroidViewModel(application) {

    private val app: ReetApp get() = getApplication()
    private val _state = MutableStateFlow(ProjectsUiState())
    val state: StateFlow<ProjectsUiState> = _state.asStateFlow()

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            val activeId = _state.value.selectedProject?.id
            val summaries = withContext(Dispatchers.IO) {
                app.projectRepository.list().map { project ->
                    ProjectSummary(
                        project = project,
                        chatCount = app.chatRepository.conversationsForProject(project.id).size,
                        fileCount = app.projectRepository.files(project.id).size,
                    )
                }
            }
            val detail = activeId?.let { id ->
                withContext(Dispatchers.IO) {
                    val project = app.projectRepository.get(id) ?: return@withContext null
                    Triple(
                        project,
                        app.projectRepository.files(id),
                        app.chatRepository.conversationsForProject(id),
                    )
                }
            }
            _state.update {
                it.copy(
                    projects = summaries,
                    selectedProject = detail?.first,
                    files = detail?.second.orEmpty(),
                    conversations = detail?.third.orEmpty(),
                    loaded = true,
                )
            }
        }
    }

    fun openProject(projectId: Long) {
        viewModelScope.launch {
            val detail = withContext(Dispatchers.IO) {
                val project = app.projectRepository.get(projectId) ?: return@withContext null
                Triple(
                    project,
                    app.projectRepository.files(projectId),
                    app.chatRepository.conversationsForProject(projectId),
                )
            }
            _state.update {
                it.copy(
                    selectedProject = detail?.first,
                    files = detail?.second.orEmpty(),
                    conversations = detail?.third.orEmpty(),
                )
            }
        }
    }

    fun closeProject() {
        _state.update {
            it.copy(selectedProject = null, files = emptyList(), conversations = emptyList())
        }
        refresh()
    }

    fun createProject(name: String, instructions: String) {
        val cleanName = name.trim()
        if (cleanName.isEmpty()) return
        viewModelScope.launch {
            val id = withContext(Dispatchers.IO) {
                app.projectRepository.create(cleanName, instructions.trim())
            }
            refresh()
            openProject(id)
        }
    }

    fun updateProject(id: Long, name: String, instructions: String) {
        val cleanName = name.trim()
        if (cleanName.isEmpty()) return
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                app.projectRepository.update(id, cleanName, instructions.trim())
            }
            refresh()
            _state.update { it.copy(message = "Project saved.") }
        }
    }

    fun deleteProject(project: Project) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { app.projectRepository.delete(project.id) }
            if (_state.value.selectedProject?.id == project.id) {
                _state.update {
                    it.copy(selectedProject = null, files = emptyList(), conversations = emptyList())
                }
            }
            refresh()
            _state.update { it.copy(message = "Deleted \"${project.name}\".") }
        }
    }

    fun addProjectFile(projectId: Long, uri: Uri) {
        viewModelScope.launch {
            _state.update { it.copy(busy = true) }
            val outcome = withContext(Dispatchers.IO) {
                runCatching { FileIngest.inspect(app, uri) }.getOrNull()
            }
            if (outcome == null) {
                _state.update { it.copy(busy = false, message = "Could not read the selected file.") }
                return@launch
            }
            withContext(Dispatchers.IO) {
                app.projectRepository.addFile(
                    ProjectFile(
                        projectId = projectId,
                        name = outcome.name,
                        mime = outcome.mime,
                        sizeBytes = outcome.sizeBytes,
                        uri = outcome.uri,
                        extractedText = outcome.extractedText.take(40_000),
                    ),
                )
            }
            _state.update {
                it.copy(
                    busy = false,
                    message = if (outcome.extractedText.isNotBlank()) {
                        "Added ${outcome.name} (text extracted for project chats)."
                    } else {
                        "Added ${outcome.name}."
                    },
                )
            }
            refresh()
        }
    }

    fun deleteProjectFile(file: ProjectFile) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { app.projectRepository.deleteFile(file.id) }
            refresh()
        }
    }

    fun dismissMessage() = _state.update { it.copy(message = null) }
}
