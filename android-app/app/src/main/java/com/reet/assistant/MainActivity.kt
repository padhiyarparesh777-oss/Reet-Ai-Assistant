package com.reet.assistant

import android.os.Bundle
import androidx.activity.ComponentActivity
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

    private val pickModelLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.importModelUri(uri)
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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()
            ReetTheme {
                ReetAppScreen(
                    state = uiState,
                    onSendMessage = viewModel::sendMessage,
                    onStopGenerating = viewModel::stopGenerating,
                    onNewChat = viewModel::startNewChat,
                    onSelectSession = viewModel::selectSession,
                    onDeleteSession = viewModel::deleteSession,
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
                    onSaveSettings = viewModel::updateSettings,
                    onDismissBanner = viewModel::clearBanner,
                )
            }
        }
    }
}
