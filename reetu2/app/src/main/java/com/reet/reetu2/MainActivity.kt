package com.reet.reetu2

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.fragment.app.FragmentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.reet.reetu2.core.AppSettings
import com.reet.reetu2.phone.ReetFloatingPetService
import com.reet.reetu2.phone.ReetQuickTileService
import com.reet.reetu2.ui.chat.ChatScreen
import com.reet.reetu2.ui.components.ReetLogo
import com.reet.reetu2.ui.explore.ExploreScreen
import com.reet.reetu2.ui.image.ImageGenScreen
import com.reet.reetu2.ui.library.LibraryScreen
import com.reet.reetu2.ui.misc.HelpScreen
import com.reet.reetu2.ui.projects.ProjectsScreen
import com.reet.reetu2.ui.settings.SettingsScreen
import com.reet.reetu2.ui.settings.SettingsStartPage
import com.reet.reetu2.ui.theme.ReetTheme
import com.reet.reetu2.ui.voice.VoiceModeScreen
import com.reet.reetu2.vm.ChatViewModel
import com.reet.reetu2.vm.ExploreViewModel
import com.reet.reetu2.vm.ImageViewModel
import com.reet.reetu2.vm.LibraryViewModel
import com.reet.reetu2.vm.ProjectsViewModel
import com.reet.reetu2.vm.SettingsViewModel

class MainActivity : FragmentActivity() {
    private var voiceTriggerSeq by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (intent?.getBooleanExtra(ReetQuickTileService.EXTRA_OPEN_VOICE, false) == true) {
            voiceTriggerSeq++
        }
        setContent { ReetAIApp(voiceTriggerSeq = voiceTriggerSeq) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra(ReetQuickTileService.EXTRA_OPEN_VOICE, false)) {
            voiceTriggerSeq++
        }
    }
}

private enum class Screen { CHAT, LIBRARY, EXPLORE, PROJECTS, SETTINGS, IMAGE, HELP, VOICE }

@Composable
private fun ReetAIApp(voiceTriggerSeq: Int = 0) {
    val context = LocalContext.current
    val app = context.applicationContext as ReetApp
    val settings by app.settingsRepository.settings.collectAsStateWithLifecycle(initialValue = AppSettings())

    val chatViewModel: ChatViewModel = viewModel()
    val libraryViewModel: LibraryViewModel = viewModel()
    val exploreViewModel: ExploreViewModel = viewModel()
    val projectsViewModel: ProjectsViewModel = viewModel()
    val settingsViewModel: SettingsViewModel = viewModel()
    val imageViewModel: ImageViewModel = viewModel()

    var screen by rememberSaveable { mutableStateOf(Screen.CHAT) }
    var settingsStart by remember { mutableStateOf(SettingsStartPage.ROOT) }
    var locked by remember { mutableStateOf(false) }
    var lockError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(voiceTriggerSeq) {
        if (voiceTriggerSeq > 0) screen = Screen.VOICE
    }

    LaunchedEffect(settings.biometricLock) {
        if (settings.biometricLock) locked = true
    }

    LaunchedEffect(settings.floatingPetEnabled) {
        if (settings.floatingPetEnabled && Settings.canDrawOverlays(context)) {
            ReetFloatingPetService.start(context)
        } else if (!settings.floatingPetEnabled) {
            ReetFloatingPetService.stop(context)
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, settings.biometricLock, settings.floatingPetEnabled) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP && settings.biometricLock) {
                locked = true
            }
            if (event == Lifecycle.Event.ON_RESUME && settings.floatingPetEnabled && Settings.canDrawOverlays(context)) {
                ReetFloatingPetService.start(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(screen) {
        when (screen) {
            Screen.CHAT -> {
                chatViewModel.refreshFromSettings()
                chatViewModel.refreshConversations()
            }
            Screen.LIBRARY -> libraryViewModel.refresh()
            Screen.EXPLORE -> exploreViewModel.refresh()
            Screen.PROJECTS -> projectsViewModel.refresh()
            Screen.IMAGE -> imageViewModel.refreshConfig()
            Screen.SETTINGS -> settingsViewModel.load()
            else -> Unit
        }
    }

    fun unlock() {
        val activity = context as? FragmentActivity ?: run {
            lockError = "Unlock needs the app window to be in front."
            return
        }
        lockError = null
        val authenticators = BiometricManager.Authenticators.BIOMETRIC_WEAK
        if (BiometricManager.from(activity).canAuthenticate(authenticators) !=
            BiometricManager.BIOMETRIC_SUCCESS
        ) {
            lockError = "No fingerprint or face unlock is set up on this device. " +
                "Turn off App lock in Settings or add a screen lock first."
            return
        }
        val prompt = BiometricPrompt(
            activity,
            ContextCompat.getMainExecutor(activity),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    locked = false
                    lockError = null
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    lockError = if (
                        errorCode == BiometricPrompt.ERROR_NEGATIVE_BUTTON ||
                        errorCode == BiometricPrompt.ERROR_USER_CANCELED ||
                        errorCode == BiometricPrompt.ERROR_CANCELED
                    ) {
                        null
                    } else {
                        errString.toString()
                    }
                }

                override fun onAuthenticationFailed() {
                    lockError = "Not recognised. Try again."
                }
            },
        )
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Unlock Reetu2.0")
            .setSubtitle("Confirm it's you to open the app")
            .setNegativeButtonText("Cancel")
            .setAllowedAuthenticators(authenticators)
            .build()
        prompt.authenticate(info)
    }

    ReetTheme(
        themeMode = settings.themeMode,
        accent = settings.accent,
        fontScale = settings.fontScale,
        animations = settings.animations,
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .safeDrawingPadding(),
        ) {
            if (locked && settings.biometricLock) {
                LockScreen(
                    error = lockError,
                    onUnlock = { unlock() },
                    onQuit = { (context as? Activity)?.finish() },
                )
            } else {
                BackHandler(enabled = screen != Screen.CHAT) { screen = Screen.CHAT }
                AnimatedContent(
                    targetState = screen,
                    transitionSpec = {
                        if (!settings.animations) {
                            EnterTransition.None togetherWith ExitTransition.None
                        } else if (targetState != Screen.CHAT && initialState == Screen.CHAT) {
                            (fadeIn(tween(260)) +
                                slideInHorizontally(tween(260)) { it / 5 } +
                                scaleIn(initialScale = 0.96f, animationSpec = tween(260))) togetherWith
                                (fadeOut(tween(180)) + slideOutHorizontally(tween(180)) { -it / 8 })
                        } else if (targetState == Screen.CHAT && initialState != Screen.CHAT) {
                            (fadeIn(tween(260)) +
                                slideInHorizontally(tween(260)) { -it / 5 } +
                                scaleIn(initialScale = 0.97f, animationSpec = tween(260))) togetherWith
                                (fadeOut(tween(180)) + slideOutHorizontally(tween(180)) { it / 5 })
                        } else {
                            (fadeIn(tween(220)) +
                                scaleIn(initialScale = 0.97f, animationSpec = tween(220))) togetherWith
                                fadeOut(tween(180))
                        }
                    },
                    label = "screen",
                ) { target ->
                    when (target) {
                        Screen.CHAT -> ChatScreen(
                            viewModel = chatViewModel,
                            onOpenLibrary = { screen = Screen.LIBRARY },
                            onOpenExplore = { screen = Screen.EXPLORE },
                            onOpenProjects = { screen = Screen.PROJECTS },
                            onOpenSettings = {
                                settingsStart = SettingsStartPage.ROOT
                                screen = Screen.SETTINGS
                            },
                            onOpenHelp = { screen = Screen.HELP },
                            onOpenImageGen = { screen = Screen.IMAGE },
                            onOpenVoiceMode = { screen = Screen.VOICE },
                        )

                        Screen.LIBRARY -> LibraryScreen(
                            viewModel = libraryViewModel,
                            onBack = { screen = Screen.CHAT },
                            onOpenChat = { conversationId ->
                                chatViewModel.openConversation(conversationId)
                                screen = Screen.CHAT
                            },
                        )

                        Screen.EXPLORE -> ExploreScreen(
                            viewModel = exploreViewModel,
                            onBack = { screen = Screen.CHAT },
                            onStartAssistant = { id, name ->
                                chatViewModel.startWithAssistant(id, name)
                                screen = Screen.CHAT
                            },
                        )

                        Screen.PROJECTS -> ProjectsScreen(
                            viewModel = projectsViewModel,
                            onBack = { screen = Screen.CHAT },
                            onNewProjectChat = { projectId ->
                                chatViewModel.startInProject(projectId)
                                screen = Screen.CHAT
                            },
                            onOpenChat = { conversationId ->
                                chatViewModel.openConversation(conversationId)
                                screen = Screen.CHAT
                            },
                        )

                        Screen.SETTINGS -> SettingsScreen(
                            viewModel = settingsViewModel,
                            onBack = { screen = Screen.CHAT },
                            startPage = settingsStart,
                        )

                        Screen.IMAGE -> ImageGenScreen(
                            viewModel = imageViewModel,
                            onBack = { screen = Screen.CHAT },
                            onOpenSettings = {
                                settingsStart = SettingsStartPage.WEB_IMAGE
                                screen = Screen.SETTINGS
                            },
                            onOpenLibrary = { screen = Screen.LIBRARY },
                        )

                        Screen.HELP -> HelpScreen(onBack = { screen = Screen.CHAT })

                        Screen.VOICE -> VoiceModeScreen(
                            chatViewModel = chatViewModel,
                            onBack = { screen = Screen.CHAT },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LockScreen(
    error: String?,
    onUnlock: () -> Unit,
    onQuit: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        ReetLogo(size = 64)
        Spacer(Modifier.height(18.dp))
        Text(
            "Reetu2.0 is locked",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            "Unlock with your fingerprint or face to continue.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 6.dp),
        )
        if (error != null) {
            Text(
                error,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 10.dp),
            )
        }
        Spacer(Modifier.height(20.dp))
        Button(onClick = onUnlock) { Text("Unlock") }
        Spacer(Modifier.height(6.dp))
        TextButton(onClick = onQuit) { Text("Close app") }
    }
}
