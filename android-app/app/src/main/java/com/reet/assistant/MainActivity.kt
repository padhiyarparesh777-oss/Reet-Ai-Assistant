package com.reet.assistant

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.reet.assistant.plugins.CompanionCheckInScheduler
import com.reet.assistant.ui.ReetAppScreen
import com.reet.assistant.ui.ReetTheme
import com.reet.assistant.ui.ReetViewModel
import com.reet.assistant.ui.resolveIsDarkGlass
import com.reet.assistant.voice.WakeWordBus
import com.reet.assistant.voice.WakeWordService
import com.reet.assistant.widget.ReetWidgetProvider
import kotlinx.coroutines.launch
import rikka.shizuku.Shizuku
import java.io.File

class MainActivity : FragmentActivity() {
    private val viewModel: ReetViewModel by viewModels()
    private var pendingVoiceCallback: ((String) -> Unit)? = null
    private var pendingCameraUri: Uri? = null
    private val shizukuPermissionListener = Shizuku.OnRequestPermissionResultListener { _, _ ->
        viewModel.refreshSystemBridgesStatus()
    }

    private val attachDocLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) viewModel.attachDocumentUri(uri)
    }

    private val pickImageLauncher = registerForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) viewModel.attachImageUri(uri, "gallery")
    }

    private val takePictureLauncher = registerForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { success ->
        val uri = pendingCameraUri
        pendingCameraUri = null
        if (success && uri != null) {
            viewModel.attachImageUri(uri, "camera")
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

    private val createBackupLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            lifecycleScope.launch {
                val backup = viewModel.buildFullBackupJson()
                contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(backup.toByteArray(Charsets.UTF_8))
                }
            }
        }
    }

    private val restoreBackupLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) viewModel.restoreBackupUri(uri)
    }

    private val contactsPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        viewModel.refreshContactsPermission()
    }

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        viewModel.refreshNotificationPermission()
    }

    private val wakePermissionsLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        viewModel.refreshNotificationPermission()
        viewModel.refreshAudioPermission(
            startWakeIfGranted = results[Manifest.permission.RECORD_AUDIO] == true
        )
    }

    private val speechLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        viewModel.notifyVoiceCaptureActive(false)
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
        runCatching { Shizuku.addRequestPermissionResultListener(shizukuPermissionListener) }
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
        )
        handleIncomingIntent(intent)

        setContent {
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()
            val isDarkGlass = resolveIsDarkGlass(uiState.themeMode)

            LaunchedEffect(isDarkGlass) {
                val barStyle = if (isDarkGlass) {
                    SystemBarStyle.dark(Color.TRANSPARENT)
                } else {
                    SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                }
                enableEdgeToEdge(
                    statusBarStyle = barStyle,
                    navigationBarStyle = barStyle,
                )
            }

            LaunchedEffect(uiState.isAppLocked) {
                if (uiState.isAppLocked) {
                    launchBiometricPrompt()
                }
            }

            LaunchedEffect(Unit) {
                viewModel.voiceAutoListenEvent.collect {
                    startSpeechRecognizer { spoken ->
                        viewModel.sendMessage(spoken)
                    }
                }
            }

            LaunchedEffect(Unit) {
                viewModel.wakePromptVoiceEvent.collect {
                    startSpeechRecognizer { spoken ->
                        viewModel.markNextVoiceReplySpeak()
                        viewModel.sendMessage(spoken)
                    }
                }
            }

            LaunchedEffect(Unit) {
                if (intent?.getBooleanExtra(ReetWidgetProvider.EXTRA_START_VOICE, false) == true && !uiState.isAppLocked) {
                    intent.removeExtra(ReetWidgetProvider.EXTRA_START_VOICE)
                    startSpeechRecognizer { spoken ->
                        viewModel.sendMessage(spoken)
                    }
                }
            }

            ReetTheme(themeMode = uiState.themeMode) {
                ReetAppScreen(
                    state = uiState,
                    incomingDraftFlow = viewModel.incomingDraftEvent,
                    onRequestBiometricUnlock = ::launchBiometricPrompt,
                    onActivateGeminiKey = viewModel::activateGeminiKey,
                    onSendMessage = viewModel::sendMessage,
                    onStopGenerating = viewModel::stopGenerating,
                    onRegenerateLast = viewModel::regenerateLastReply,
                    onResolvePendingAction = viewModel::resolvePendingAction,
                    onToggleSpeak = viewModel::toggleSpeakMessage,
                    onToggleHandsFree = viewModel::toggleHandsFreeMode,
                    onStartVoiceInput = { callback -> startSpeechRecognizer(callback) },
                    onTakeCameraPhoto = ::launchCameraCapture,
                    onPickGalleryImage = { pickImageLauncher.launch("image/*") },
                    onClearImage = viewModel::clearAttachedImage,
                    onAttachDocument = {
                        attachDocLauncher.launch(
                            arrayOf("application/pdf", "text/*", "application/json", "*/*")
                        )
                    },
                    onClearAttachment = viewModel::clearAttachment,
                    onReadClipboardPrompt = viewModel::readClipboardPrompt,
                    onNewChat = viewModel::startNewChat,
                    onStartTemporaryChat = viewModel::startTemporaryChat,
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
                    onRequestContactsPermission = {
                        contactsPermissionLauncher.launch(Manifest.permission.READ_CONTACTS)
                    },
                    onRequestNotificationPermission = {
                        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    },
                    onRunQuickPhoneAction = viewModel::runQuickPhoneAction,
                    onSavePluginSettings = viewModel::savePluginSettings,
                    onTestInstagramConnection = viewModel::testInstagramConnection,
                    onOpenAccessibilitySettings = viewModel::openAccessibilitySettings,
                    onRequestShizukuPermission = viewModel::requestShizukuPermission,
                    onAddCustomSkill = viewModel::addCustomSkill,
                    onDeleteCustomSkill = viewModel::deleteCustomSkill,
                    onToggleMcpServer = viewModel::setMcpServerEnabled,
                    onRegenerateMcpToken = viewModel::regenerateMcpToken,
                    onCopyMcpClientConfig = viewModel::buildMcpClientConfigJson,
                    onAddMcpServer = viewModel::addMcpServer,
                    onSyncMcpServer = viewModel::syncMcpServer,
                    onToggleRemoteMcpServer = viewModel::toggleMcpServer,
                    onDeleteMcpServer = viewModel::deleteMcpServer,
                    onAddTask = viewModel::addManualTask,
                    onToggleTaskDone = viewModel::toggleTaskDone,
                    onDeleteTask = viewModel::deleteTask,
                    onAddHabit = viewModel::addHabit,
                    onStepHabit = viewModel::stepHabit,
                    onDeleteHabit = viewModel::deleteHabit,
                    onAddExpense = viewModel::addManualExpense,
                    onDeleteExpense = viewModel::deleteExpense,
                    onSaveGeneratedImage = viewModel::saveImageToGallery,
                    onShareGeneratedImage = { path, caption ->
                        val intent = viewModel.buildShareImageIntent(path, caption)
                        if (intent != null) {
                            startActivity(Intent.createChooser(intent, "Share Reet Image"))
                        }
                    },
                    onAddMemory = viewModel::addManualMemory,
                    onDeleteMemory = viewModel::deleteMemory,
                    onSaveFirebaseConfig = viewModel::saveFirebaseConfig,
                    onImportFirebaseConfigJson = viewModel::importFirebaseConfigJson,
                    onCloudSignUp = viewModel::cloudSignUp,
                    onCloudSignIn = viewModel::cloudSignIn,
                    onCloudSignOut = viewModel::cloudSignOut,
                    onSyncCloudNow = { viewModel.syncCloudNow(silent = false) },
                    onExportTrainingJsonl = {
                        createJsonlLauncher.launch("reet_learned_data.jsonl")
                    },
                    onExportFullBackup = {
                        createBackupLauncher.launch("reet_backup.json")
                    },
                    onRestoreFullBackup = {
                        restoreBackupLauncher.launch(arrayOf("application/json", "*/*"))
                    },
                    onRateMessage = viewModel::rateMessage,
                    onApplyPersona = viewModel::applyPersonaPreset,
                    onSelectAiProvider = viewModel::setAiProvider,
                    onSelectGeminiModel = viewModel::setGeminiModel,
                    onSyncGeminiModels = viewModel::syncGeminiModelsNow,
                    onActivateGroqKey = viewModel::activateGroqKey,
                    onSelectGroqModel = viewModel::setGroqModel,
                    onSyncGroqModels = viewModel::syncGroqModelsNow,
                    onActivateOpenRouterKey = viewModel::activateOpenRouterKey,
                    onSelectOpenRouterModel = viewModel::setOpenRouterModel,
                    onSelectSquadChip = viewModel::selectSquadChip,
                    onSaveCustomProvider = viewModel::saveCustomProvider,
                    onSelectActiveCustomProvider = viewModel::selectActiveCustomProvider,
                    onToggleCustomProviderSquad = viewModel::toggleCustomProviderSquad,
                    onDeleteCustomProvider = viewModel::deleteCustomProvider,
                    onTestCustomProvider = { url, key, model ->
                        viewModel.testAndFetchCustomProviderModels(url, key, model)
                    },
                    onAddAiPlugin = viewModel::addAiPlugin,
                    onToggleAiPluginEnabled = viewModel::toggleAiPluginEnabled,
                    onToggleAiPluginAgent = viewModel::toggleAiPluginAgent,
                    onDeleteAiPlugin = viewModel::deleteAiPlugin,
                    onRestorePreInstalledPlugins = viewModel::restorePreInstalledPlugins,
                    onSaveCompanionSettings = viewModel::saveCompanionSettings,
                    onTestCompanionCheckIn = viewModel::testCompanionCheckInNow,
                    onSelectThemeMode = viewModel::setThemeMode,
                    onToggleWakeWord = { enabled ->
                        if (enabled && !viewModel.hasAudioPermission()) {
                            wakePermissionsLauncher.launch(
                                arrayOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.POST_NOTIFICATIONS)
                            )
                        } else {
                            viewModel.setWakeWordEnabled(enabled)
                        }
                    },
                    onSaveWakeWordConfig = viewModel::updateWakeWordConfig,
                    onSaveSettings = viewModel::updateSettings,
                    onToggleFastGroqFallback = viewModel::toggleFastGroqFallback,
                    onToggleWorkspacePlugin = viewModel::toggleWorkspaceToolsPlugin,
                    onSaveGitHubSettings = viewModel::saveGitHubSettings,
                    onTestGitHubConnection = viewModel::testGitHubConnection,
                    onRunTerminalCommand = viewModel::runTerminalCommand,
                    onClearTerminalLogs = viewModel::clearTerminalLogs,
                    onSelectWorkspace = viewModel::selectOrCreateWorkspace,
                    onReadWorkspaceFile = viewModel::readWorkspaceFilePreview,
                    onSaveWorkspaceFile = viewModel::saveWorkspaceFileFromUi,
                    onDeleteWorkspaceFile = viewModel::deleteWorkspaceFileFromUi,
                    onOpenAppPreview = viewModel::openAppPreview,
                    onOpenActiveWorkspacePreview = viewModel::openActiveWorkspacePreview,
                    onCloseAppPreview = viewModel::closeAppPreview,
                    onPushWorkspaceToGitHub = { repo -> viewModel.pushActiveWorkspaceToGitHub(repo) },
                    onDismissBanner = viewModel::clearBanner,
                )
            }
        }
    }

    override fun onStart() {
        super.onStart()
        WakeWordBus.setAppForeground(true)
        viewModel.refreshSystemBridgesStatus()
        if (viewModel.uiState.value.wakeWordEnabled && viewModel.hasAudioPermission() && !WakeWordBus.isServiceRunning.value) {
            WakeWordService.start(this)
        }
    }

    override fun onDestroy() {
        runCatching { Shizuku.removeRequestPermissionResultListener(shizukuPermissionListener) }
        super.onDestroy()
    }

    override fun onStop() {
        WakeWordBus.setAppForeground(false)
        super.onStop()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
        if (intent.getBooleanExtra(ReetWidgetProvider.EXTRA_START_VOICE, false) && !viewModel.uiState.value.isAppLocked) {
            intent.removeExtra(ReetWidgetProvider.EXTRA_START_VOICE)
            startSpeechRecognizer { spoken ->
                viewModel.sendMessage(spoken)
            }
        }
    }

    private fun handleIncomingIntent(intent: Intent?) {
        val companionGreeting = intent?.getStringExtra(CompanionCheckInScheduler.EXTRA_COMPANION_GREETING)
        if (!companionGreeting.isNullOrBlank()) {
            intent.removeExtra(CompanionCheckInScheduler.EXTRA_COMPANION_GREETING)
            viewModel.handleIncomingCompanionGreeting(companionGreeting)
        }
        if (intent?.action != Intent.ACTION_SEND) return
        val streamUri = intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
        val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)
        if (streamUri != null) {
            if (intent.type?.startsWith("image/") == true) {
                viewModel.attachImageUri(streamUri, "shared")
            } else {
                viewModel.attachDocumentUri(streamUri)
            }
        }
        if (!sharedText.isNullOrBlank()) {
            viewModel.receiveSharedText(sharedText)
        }
        intent.action = null
    }

    private fun startSpeechRecognizer(callback: (String) -> Unit) {
        pendingVoiceCallback = callback
        viewModel.notifyVoiceCaptureActive(true)
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-IN")
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak to Reet...")
        }
        try {
            speechLauncher.launch(intent)
        } catch (_: Exception) {
            pendingVoiceCallback = null
            viewModel.notifyVoiceCaptureActive(false)
            Toast.makeText(this, "Voice input app not available.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun launchCameraCapture() {
        val dir = File(cacheDir, "captures").apply { mkdirs() }
        val photoFile = File(dir, "capture_${System.currentTimeMillis()}.jpg")
        val uri = FileProvider.getUriForFile(this, "${packageName}.fileprovider", photoFile)
        pendingCameraUri = uri
        takePictureLauncher.launch(uri)
    }

    private fun launchBiometricPrompt() {
        val authenticators = BiometricManager.Authenticators.BIOMETRIC_STRONG or
            BiometricManager.Authenticators.DEVICE_CREDENTIAL
        val canAuth = BiometricManager.from(this).canAuthenticate(authenticators)
        if (canAuth != BiometricManager.BIOMETRIC_SUCCESS) {
            viewModel.unlockApp()
            return
        }

        val executor = ContextCompat.getMainExecutor(this)
        val prompt = BiometricPrompt(
            this,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    viewModel.unlockApp()
                }
            },
        )
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Unlock Reet AI")
            .setSubtitle("Verify Fingerprint or Device PIN")
            .setAllowedAuthenticators(authenticators)
            .build()
        prompt.authenticate(info)
    }
}
