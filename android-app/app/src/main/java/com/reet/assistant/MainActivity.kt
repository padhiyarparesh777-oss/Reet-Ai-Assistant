package com.reet.assistant

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.reet.assistant.ui.ReetAppScreen
import com.reet.assistant.ui.ReetTheme
import com.reet.assistant.ui.ReetViewModel
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val viewModel: ReetViewModel by viewModels()
    private var pendingVoiceCallback: ((String) -> Unit)? = null

    private val pickModelLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.importModelUri(uri)
        }
    }

    private val attachFileLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.attachTextFile(uri)
        }
    }

    private val createJsonlLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        if (uri != null) {
            lifecycleScope.launch {
                val jsonl = viewModel.buildExportJsonl()
                if (jsonl.isNotBlank()) {
                    contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(jsonl.toByteArray(Charsets.UTF_8))
                    }
                }
            }
        }
    }

    private val speechLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val matches = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            val spoken = matches?.firstOrNull()?.trim().orEmpty()
            if (spoken.isNotEmpty()) {
                pendingVoiceCallback?.invoke(spoken)
            }
        }
        pendingVoiceCallback = null
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
        )

        setContent {
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()
            ReetTheme {
                ReetAppScreen(
                    state = uiState,
                    onSendMessage = viewModel::sendMessage,
                    onStopGenerating = viewModel::stopGenerating,
                    onRegenerateLast = viewModel::regenerateLastReply,
                    onToggleSpeak = viewModel::toggleSpeakMessage,
                    onStartVoiceInput = { callback ->
                        pendingVoiceCallback = callback
                        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                            putExtra(
                                RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                                RecognizerIntent.LANGUAGE_MODEL_FREE_FORM,
                            )
                            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-IN")
                            putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak to Reet...")
                        }
                        try {
                            speechLauncher.launch(intent)
                        } catch (_: Exception) {
                            pendingVoiceCallback = null
                            Toast.makeText(
                                this@MainActivity,
                                "Voice input app not available on this device.",
                                Toast.LENGTH_SHORT,
                            ).show()
                        }
                    },
                    onAttachTextFile = {
                        attachFileLauncher.launch(arrayOf("text/*", "application/json", "*/*"))
                    },
                    onClearAttachment = viewModel::clearAttachment,
                    onNewChat = viewModel::startNewChat,
                    onSelectSession = viewModel::selectSession,
                    onTogglePinSession = viewModel::togglePinSession,
                    onRenameSession = viewModel::renameSession,
                    onDeleteSession = viewModel::deleteSession,
                    onShareCurrentChat = {
                        val markdown = viewModel.buildSessionMarkdownExport()
                        if (markdown.isNotBlank()) {
                            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, markdown)
                            }
                            startActivity(Intent.createChooser(shareIntent, "Export Chat"))
                        }
                    },
                    onPickModelFile = {
                        pickModelLauncher.launch(arrayOf("*/*"))
                    },
                    onDownloadPreset = viewModel::downloadPreset,
                    onLoadSavedModel = viewModel::loadSavedModel,
                    onDeleteSavedModel = viewModel::deleteSavedModel,
                    onDownloadModelUrl = viewModel::downloadModelFromUrl,
                    onCancelDownload = viewModel::cancelDownload,
                    onAddMemory = viewModel::addManualMemory,
                    onDeleteMemory = viewModel::deleteMemory,
                    onRateMessage = viewModel::rateMessage,
                    onExportTrainingJsonl = {
                        createJsonlLauncher.launch("reet_learned_data.jsonl")
                    },
                    onApplyPersona = viewModel::applyPersonaPreset,
                    onSaveSettings = viewModel::updateSettings,
                    onDismissBanner = viewModel::clearBanner,
                )
            }
        }
    }
}
