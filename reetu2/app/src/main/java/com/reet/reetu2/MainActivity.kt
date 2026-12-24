package com.reet.reetu2

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.reet.reetu2.core.AppSettings
import com.reet.reetu2.phone.ReetFloatingPetService
import com.reet.reetu2.phone.ReetQuickTileService
import com.reet.reetu2.ui.about.AboutScreen
import com.reet.reetu2.ui.chat.ChatScreen
import com.reet.reetu2.ui.components.ReetuMark
import com.reet.reetu2.ui.explore.ExploreScreen
import com.reet.reetu2.ui.hud.VoiceHudScreen
import com.reet.reetu2.ui.image.ImageGenScreen
import com.reet.reetu2.ui.library.LibraryScreen
import com.reet.reetu2.ui.memory.MemoryScreen
import com.reet.reetu2.ui.misc.HelpScreen
import com.reet.reetu2.ui.permissions.PermissionsScreen
import com.reet.reetu2.ui.projects.ProjectsScreen
import com.reet.reetu2.ui.settings.SettingsScreen
import com.reet.reetu2.ui.settings.SettingsStartPage
import com.reet.reetu2.ui.theme.LocalAnimationsEnabled
import com.reet.reetu2.ui.theme.LocalReetuTypography
import com.reet.reetu2.ui.theme.ReetuColors
import com.reet.reetu2.ui.theme.ReetuMotion
import com.reet.reetu2.ui.theme.ReetuRadius
import com.reet.reetu2.ui.theme.ReetuSpacing
import com.reet.reetu2.ui.theme.ReetuTheme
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
        WindowCompat.setDecorFitsSystemWindows(window, false)
        if (intent?.getBooleanExtra(ReetQuickTileService.EXTRA_OPEN_VOICE, false) == true) {
            voiceTriggerSeq++
        }
        setContent { ReetuAppShell(voiceTriggerSeq = voiceTriggerSeq) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra(ReetQuickTileService.EXTRA_OPEN_VOICE, false)) {
            voiceTriggerSeq++
        }
    }
}

private enum class Screen {
    HUD,
    CHAT,
    PERMISSIONS,
    SETTINGS,
    MEMORY,
    ABOUT,
    LIBRARY,
    EXPLORE,
    PROJECTS,
    IMAGE,
    HELP,
}

@Composable
private fun ReetuAppShell(voiceTriggerSeq: Int = 0) {
    val context = LocalContext.current
    val app = context.applicationContext as ReetApp
    val settings by app.settingsRepository.settings.collectAsStateWithLifecycle(initialValue = AppSettings())

    val chatViewModel: ChatViewModel = viewModel()
    val libraryViewModel: LibraryViewModel = viewModel()
    val exploreViewModel: ExploreViewModel = viewModel()
    val projectsViewModel: ProjectsViewModel = viewModel()
    val settingsViewModel: SettingsViewModel = viewModel()
    val imageViewModel: ImageViewModel = viewModel()

    var backStackRaw by rememberSaveable { mutableStateOf(Screen.HUD.name) }
    val backStack = remember(backStackRaw) {
        backStackRaw.split(',')
            .mapNotNull { name -> runCatching { Screen.valueOf(name) }.getOrNull() }
            .ifEmpty { listOf(Screen.HUD) }
    }
    val screen = backStack.last()

    var settingsStart by remember { mutableStateOf(SettingsStartPage.ROOT) }
    var locked by remember { mutableStateOf(false) }
    var lockError by remember { mutableStateOf<String?>(null) }

    fun navigate(target: Screen) {
        if (target == Screen.HUD) {
            backStackRaw = Screen.HUD.name
            return
        }
        if (backStack.lastOrNull() == target) return
        backStackRaw = (backStack + target).joinToString(",") { it.name }
    }

    fun popBack() {
        if (backStack.size > 1) {
            backStackRaw = backStack.dropLast(1).joinToString(",") { it.name }
        }
    }

    LaunchedEffect(voiceTriggerSeq) {
        if (voiceTriggerSeq > 0) {
            backStackRaw = Screen.HUD.name
        }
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
            Screen.HUD, Screen.CHAT -> {
                chatViewModel.refreshFromSettings()
                chatViewModel.refreshConversations()
            }
            Screen.SETTINGS, Screen.MEMORY, Screen.ABOUT -> settingsViewModel.load()
            Screen.LIBRARY -> libraryViewModel.refresh()
            Screen.EXPLORE -> exploreViewModel.refresh()
            Screen.PROJECTS -> projectsViewModel.refresh()
            Screen.IMAGE -> imageViewModel.refreshConfig()
            else -> Unit
        }
    }

    fun unlock() {
        val activity = context as? FragmentActivity ?: run {
            lockError = "Unlock needs the app window in front."
            return
        }
        lockError = null
        val authenticators = BiometricManager.Authenticators.BIOMETRIC_WEAK
        if (BiometricManager.from(activity).canAuthenticate(authenticators) !=
            BiometricManager.BIOMETRIC_SUCCESS
        ) {
            lockError = "No fingerprint or face unlock is enrolled on this device."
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
            .setSubtitle("Confirm it's you to continue")
            .setNegativeButtonText("Cancel")
            .setAllowedAuthenticators(authenticators)
            .build()
        prompt.authenticate(info)
    }

    ReetuTheme(
        fontScale = settings.fontScale,
        animations = settings.animations,
    ) {
        val animationsEnabled = LocalAnimationsEnabled.current
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(ReetuColors.bg)
                .statusBarsPadding()
                .displayCutoutPadding(),
        ) {
            if (locked && settings.biometricLock) {
                LockScreen(
                    error = lockError,
                    onUnlock = { unlock() },
                    onQuit = { (context as? Activity)?.finish() },
                )
            } else {
                BackHandler(enabled = backStack.size > 1) { popBack() }
                AnimatedContent(
                    targetState = screen,
                    transitionSpec = {
                        if (!animationsEnabled) {
                            EnterTransition.None togetherWith ExitTransition.None
                        } else if ((initialState == Screen.HUD && targetState == Screen.CHAT) ||
                            (initialState == Screen.CHAT && targetState == Screen.HUD)
                        ) {
                            (fadeIn(tween(ReetuMotion.hudChatTransitionMs)) +
                                slideInVertically(tween(ReetuMotion.hudChatTransitionMs)) { 24 }) togetherWith
                                fadeOut(tween(150))
                        } else if (targetState == Screen.HUD) {
                            fadeIn(tween(ReetuMotion.pushedSlideMs)) togetherWith
                                (fadeOut(tween(ReetuMotion.pushedSlideMs)) +
                                    slideOutHorizontally(tween(ReetuMotion.pushedSlideMs)) { (it * 0.08f).toInt() })
                        } else {
                            (fadeIn(tween(ReetuMotion.pushedSlideMs)) +
                                slideInHorizontally(tween(ReetuMotion.pushedSlideMs)) { (it * 0.08f).toInt() }) togetherWith
                                fadeOut(tween(140))
                        }
                    },
                    label = "screen",
                ) { target ->
                    when (target) {
                        Screen.HUD -> VoiceHudScreen(
                            chatViewModel = chatViewModel,
                            autoListenTriggerSeq = voiceTriggerSeq,
                            onOpenChat = { navigate(Screen.CHAT) },
                            onOpenPermissions = { navigate(Screen.PERMISSIONS) },
                            onOpenSettings = {
                                settingsStart = SettingsStartPage.ROOT
                                navigate(Screen.SETTINGS)
                            },
                        )

                        Screen.CHAT -> ChatScreen(
                            viewModel = chatViewModel,
                            onBack = { popBack() },
                            onOpenSettings = {
                                settingsStart = SettingsStartPage.ROOT
                                navigate(Screen.SETTINGS)
                            },
                            onOpenProjects = { navigate(Screen.PROJECTS) },
                        )

                        Screen.PERMISSIONS -> PermissionsScreen(
                            onBack = { popBack() },
                        )

                        Screen.SETTINGS -> SettingsScreen(
                            viewModel = settingsViewModel,
                            onBack = { popBack() },
                            onOpenPermissions = { navigate(Screen.PERMISSIONS) },
                            onOpenMemory = { navigate(Screen.MEMORY) },
                            onOpenAbout = { navigate(Screen.ABOUT) },
                            onOpenHelp = { navigate(Screen.HELP) },
                            onOpenLibrary = { navigate(Screen.LIBRARY) },
                            onOpenExplore = { navigate(Screen.EXPLORE) },
                            onOpenProjects = { navigate(Screen.PROJECTS) },
                            onOpenImageGen = { navigate(Screen.IMAGE) },
                            startPage = settingsStart,
                        )

                        Screen.MEMORY -> MemoryScreen(
                            settingsViewModel = settingsViewModel,
                            onBack = { popBack() },
                        )

                        Screen.ABOUT -> AboutScreen(
                            settingsViewModel = settingsViewModel,
                            onBack = { popBack() },
                            onOpenPermissions = { navigate(Screen.PERMISSIONS) },
                            onOpenHelp = { navigate(Screen.HELP) },
                        )

                        Screen.LIBRARY -> Box(Modifier.navigationBarsPadding()) {
                            LibraryScreen(
                                viewModel = libraryViewModel,
                                onBack = { popBack() },
                                onOpenChat = { conversationId ->
                                    chatViewModel.openConversation(conversationId)
                                    navigate(Screen.CHAT)
                                },
                            )
                        }

                        Screen.EXPLORE -> Box(Modifier.navigationBarsPadding()) {
                            ExploreScreen(
                                viewModel = exploreViewModel,
                                onBack = { popBack() },
                                onStartAssistant = { id, name ->
                                    chatViewModel.startWithAssistant(id, name)
                                    navigate(Screen.CHAT)
                                },
                            )
                        }

                        Screen.PROJECTS -> Box(Modifier.navigationBarsPadding()) {
                            ProjectsScreen(
                                viewModel = projectsViewModel,
                                onBack = { popBack() },
                                onNewProjectChat = { projectId ->
                                    chatViewModel.startInProject(projectId)
                                    navigate(Screen.CHAT)
                                },
                                onOpenChat = { conversationId ->
                                    chatViewModel.openConversation(conversationId)
                                    navigate(Screen.CHAT)
                                },
                            )
                        }

                        Screen.IMAGE -> Box(Modifier.navigationBarsPadding()) {
                            ImageGenScreen(
                                viewModel = imageViewModel,
                                onBack = { popBack() },
                                onOpenSettings = {
                                    settingsStart = SettingsStartPage.WEB_IMAGE
                                    navigate(Screen.SETTINGS)
                                },
                                onOpenLibrary = { navigate(Screen.LIBRARY) },
                            )
                        }

                        Screen.HELP -> HelpScreen(onBack = { popBack() })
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
    val type = LocalReetuTypography.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .navigationBarsPadding()
            .padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        ReetuMark(size = 64.dp)
        Spacer(Modifier.height(18.dp))
        Text(
            text = "Reetu2.0 is locked",
            style = type.title,
            color = ReetuColors.textPrimary,
        )
        Text(
            text = "Unlock with your fingerprint or face to continue.",
            style = type.bodySmall,
            color = ReetuColors.textSecondary,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 6.dp),
        )
        if (error != null) {
            Text(
                text = error,
                style = type.bodySmall,
                color = ReetuColors.danger,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 10.dp),
            )
        }
        Spacer(Modifier.height(20.dp))
        Button(
            onClick = onUnlock,
            shape = RoundedCornerShape(ReetuRadius.sm),
            colors = ButtonDefaults.buttonColors(
                containerColor = ReetuColors.accent,
                contentColor = ReetuColors.accentInk,
            ),
            modifier = Modifier.sizeIn(minHeight = ReetuSpacing.minTouchTarget),
        ) {
            Text("Unlock", style = type.label, color = ReetuColors.accentInk)
        }
        Spacer(Modifier.height(6.dp))
        TextButton(
            onClick = onQuit,
            modifier = Modifier.sizeIn(minHeight = ReetuSpacing.minTouchTarget),
        ) {
            Text("Close app", style = type.label, color = ReetuColors.textSecondary)
        }
    }
}
