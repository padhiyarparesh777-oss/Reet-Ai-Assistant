package com.reet.reetu2

import android.app.Activity
import android.content.Intent
import android.content.pm.ActivityInfo
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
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
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import com.reet.reetu2.core.DashboardOrientation
import com.reet.reetu2.core.HudDashboardMode
import com.reet.reetu2.monitor.GuardianComponent
import com.reet.reetu2.monitor.GuardianLog
import com.reet.reetu2.phone.FloatingOverlayVisualPolicy
import com.reet.reetu2.phone.ReetFloatingPetService
import com.reet.reetu2.phone.ReetForegroundBus
import com.reet.reetu2.phone.ReetQuickTileService
import com.reet.reetu2.ui.about.AboutScreen
import com.reet.reetu2.ui.chat.ChatScreen
import com.reet.reetu2.ui.components.ReetuMark
import com.reet.reetu2.ui.explore.ExploreScreen
import com.reet.reetu2.ui.hud.AgentActivityScreen
import com.reet.reetu2.ui.hud.OrbCaptionBus
import com.reet.reetu2.ui.hud.ReetuOrbStateBus
import com.reet.reetu2.ui.hud.VoiceHudScreen
import com.reet.reetu2.ui.hud.reduceOrbState
import com.reet.reetu2.ui.image.ImageGenScreen
import com.reet.reetu2.ui.library.LibraryScreen
import com.reet.reetu2.ui.memory.MemoryScreen
import com.reet.reetu2.ui.misc.HelpScreen
import com.reet.reetu2.ui.permissions.PermissionsScreen
import com.reet.reetu2.ui.projects.ProjectsScreen
import com.reet.reetu2.ui.settings.SettingsScreen
import com.reet.reetu2.ui.settings.SettingsStartPage
import com.reet.reetu2.ui.settings.TermuxTerminalScreen
import com.reet.reetu2.ui.sidebar.SidebarContent
import com.reet.reetu2.ui.teams.TeamsScreen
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
import com.reet.reetu2.vm.TeamsViewModel
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch

class MainActivity : FragmentActivity() {
    private var voiceTriggerSeq by mutableIntStateOf(0)
    private var settingsTriggerSeq by mutableIntStateOf(0)
    private var openConversationSeq by mutableIntStateOf(0)
    private var openConversationId by mutableLongStateOf(-1L)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        if (savedInstanceState != null) {
            voiceTriggerSeq = savedInstanceState.getInt(KEY_VOICE_TRIGGER_SEQ, 0)
            settingsTriggerSeq = savedInstanceState.getInt(KEY_SETTINGS_TRIGGER_SEQ, 0)
            openConversationSeq = savedInstanceState.getInt(KEY_OPEN_CONVERSATION_SEQ, 0)
            openConversationId = savedInstanceState.getLong(KEY_OPEN_CONVERSATION_ID, -1L)
            // A restored activity must not replay a previously consumed trigger.
            intent?.removeExtra(ReetQuickTileService.EXTRA_OPEN_VOICE)
            intent?.removeExtra(EXTRA_OPEN_SETTINGS)
            intent?.removeExtra(EXTRA_OPEN_CONVERSATION_ID)
        } else {
            consumeLaunchIntent(intent)
        }
        setContent {
            ReetuAppShell(
                voiceTriggerSeq = voiceTriggerSeq,
                settingsTriggerSeq = settingsTriggerSeq,
                openConversationSeq = openConversationSeq,
                openConversationId = openConversationId,
            )
        }
    }

    override fun onStart() {
        super.onStart()
        ReetForegroundBus.setForeground(true)
    }

    override fun onStop() {
        if (!isChangingConfigurations) {
            ReetForegroundBus.setForeground(false)
        }
        super.onStop()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        consumeLaunchIntent(intent)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(KEY_VOICE_TRIGGER_SEQ, voiceTriggerSeq)
        outState.putInt(KEY_SETTINGS_TRIGGER_SEQ, settingsTriggerSeq)
        outState.putInt(KEY_OPEN_CONVERSATION_SEQ, openConversationSeq)
        outState.putLong(KEY_OPEN_CONVERSATION_ID, openConversationId)
    }

    private fun consumeLaunchIntent(target: Intent?) {
        if (target == null) return
        var mutated = false
        val isAssistLaunch = target.action == Intent.ACTION_ASSIST ||
            target.action == Intent.ACTION_VOICE_COMMAND
        if (isAssistLaunch) {
            target.action = Intent.ACTION_MAIN
            voiceTriggerSeq++
            mutated = true
        }
        if (target.getBooleanExtra(ReetQuickTileService.EXTRA_OPEN_VOICE, false)) {
            target.removeExtra(ReetQuickTileService.EXTRA_OPEN_VOICE)
            if (!isAssistLaunch) {
                voiceTriggerSeq++
            }
            mutated = true
        }
        if (target.getBooleanExtra(EXTRA_OPEN_SETTINGS, false)) {
            target.removeExtra(EXTRA_OPEN_SETTINGS)
            settingsTriggerSeq++
            mutated = true
        }
        if (target.hasExtra(EXTRA_OPEN_CONVERSATION_ID)) {
            val conversationId = target.getLongExtra(EXTRA_OPEN_CONVERSATION_ID, -1L)
            target.removeExtra(EXTRA_OPEN_CONVERSATION_ID)
            if (conversationId > 0L) {
                openConversationId = conversationId
                openConversationSeq++
            }
            mutated = true
        }
        if (mutated) {
            setIntent(target)
        }
    }

    companion object {
        const val EXTRA_OPEN_SETTINGS = "com.reet.reetu2.EXTRA_OPEN_SETTINGS"
        const val EXTRA_OPEN_CONVERSATION_ID = "com.reet.reetu2.EXTRA_OPEN_CONVERSATION_ID"
        private const val KEY_VOICE_TRIGGER_SEQ = "voice_trigger_seq"
        private const val KEY_SETTINGS_TRIGGER_SEQ = "settings_trigger_seq"
        private const val KEY_OPEN_CONVERSATION_SEQ = "open_conversation_seq"
        private const val KEY_OPEN_CONVERSATION_ID = "open_conversation_id"
    }
}

private enum class Screen {
    CHAT,
    HUD,
    TEAMS,
    TERMINAL,
    PERMISSIONS,
    SETTINGS,
    MEMORY,
    ACTIVITY_LOG,
    ABOUT,
    LIBRARY,
    EXPLORE,
    PROJECTS,
    IMAGE,
    HELP,
}

@Composable
private fun ReetuAppShell(
    voiceTriggerSeq: Int = 0,
    settingsTriggerSeq: Int = 0,
    openConversationSeq: Int = 0,
    openConversationId: Long = -1L,
) {
    val context = LocalContext.current
    val app = context.applicationContext as ReetApp
    val settingsState by produceState<AppSettings?>(initialValue = null, app) {
        app.settingsRepository.settings.collect { value = it }
    }
    val settings = settingsState
    if (settings == null) {
        // Wait for the first DataStore emission before deciding whether Biometric Lock applies.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(ReetuColors.bg),
        )
        return
    }

    var pendingJarvisIntro by rememberSaveable { mutableStateOf(false) }
    var jarvisModeWasEnabled by rememberSaveable { mutableStateOf(settings.jarvisModeEnabled) }
    LaunchedEffect(settings.jarvisModeEnabled, settings.hudDashboardMode) {
        if (!jarvisModeWasEnabled && settings.jarvisModeEnabled &&
            settings.hudDashboardMode != HudDashboardMode.JARVIS_DASHBOARD
        ) {
            pendingJarvisIntro = true
        } else if (!settings.jarvisModeEnabled) {
            pendingJarvisIntro = false
        }
        jarvisModeWasEnabled = settings.jarvisModeEnabled
    }

    val chatViewModel: ChatViewModel = viewModel()
    val libraryViewModel: LibraryViewModel = viewModel()
    val exploreViewModel: ExploreViewModel = viewModel()
    val projectsViewModel: ProjectsViewModel = viewModel()
    val settingsViewModel: SettingsViewModel = viewModel()
    val imageViewModel: ImageViewModel = viewModel()
    val teamsViewModel: TeamsViewModel = viewModel()
    val drawerScope = rememberCoroutineScope()
    val drawerState = rememberDrawerState(DrawerValue.Closed)

    var backStackRaw by rememberSaveable { mutableStateOf(Screen.CHAT.name) }
    val backStack = remember(backStackRaw) {
        backStackRaw.split(',')
            .mapNotNull { name -> runCatching { Screen.valueOf(name) }.getOrNull() }
            .ifEmpty { listOf(Screen.CHAT) }
    }
    val screen = backStack.last()

    var settingsStart by rememberSaveable { mutableStateOf(SettingsStartPage.ROOT) }
    var locked by rememberSaveable { mutableStateOf(false) }
    var lockError by rememberSaveable { mutableStateOf<String?>(null) }
    var lastBiometricLock by rememberSaveable { mutableStateOf<Boolean?>(null) }
    var consumedVoiceSeq by rememberSaveable { mutableIntStateOf(0) }
    var handledVoiceNavSeq by rememberSaveable { mutableIntStateOf(0) }
    var handledSettingsNavSeq by rememberSaveable { mutableIntStateOf(0) }
    var handledOpenConversationSeq by rememberSaveable { mutableIntStateOf(0) }
    val stopBusSeq by ReetuOrbStateBus.stopSeq.collectAsStateWithLifecycle()
    var handledStopBusSeq by rememberSaveable { mutableIntStateOf(stopBusSeq) }
    val chatState by chatViewModel.state.collectAsStateWithLifecycle()

    LaunchedEffect(chatViewModel) {
        chatViewModel.attachForegroundTurnBridge()
    }

    var navForward by remember { mutableStateOf(true) }

    fun navigate(target: Screen) {
        if (target == Screen.CHAT) {
            navForward = false
            backStackRaw = Screen.CHAT.name
            return
        }
        if (backStack.lastOrNull() == target) return
        navForward = true
        backStackRaw = (backStack + target).joinToString(",") { it.name }
    }

    fun popBack() {
        if (backStack.size > 1) {
            navForward = false
            backStackRaw = backStack.dropLast(1).joinToString(",") { it.name }
        }
    }

    LaunchedEffect(voiceTriggerSeq) {
        if (voiceTriggerSeq > handledVoiceNavSeq) {
            handledVoiceNavSeq = voiceTriggerSeq
            backStackRaw = listOf(Screen.CHAT.name, Screen.HUD.name).joinToString(",")
        }
    }

    LaunchedEffect(settingsTriggerSeq) {
        if (settingsTriggerSeq > handledSettingsNavSeq) {
            handledSettingsNavSeq = settingsTriggerSeq
            settingsStart = SettingsStartPage.ROOT
            navigate(Screen.SETTINGS)
        }
    }

    LaunchedEffect(openConversationSeq) {
        if (openConversationSeq > handledOpenConversationSeq && openConversationId > 0L) {
            handledOpenConversationSeq = openConversationSeq
            chatViewModel.openConversation(openConversationId)
            backStackRaw = Screen.CHAT.name
        }
    }

    LaunchedEffect(settings.showOnLockScreen) {
        runCatching {
            (context as? Activity)?.setShowWhenLocked(settings.showOnLockScreen)
        }
    }

    LaunchedEffect(settings.biometricLock) {
        val previous = lastBiometricLock
        lastBiometricLock = settings.biometricLock
        if (settings.biometricLock) {
            if (previous == null) {
                locked = true
                OrbCaptionBus.clear()
            }
        } else {
            locked = false
            lockError = null
        }
    }

    LaunchedEffect(
        screen,
        chatState.speaking,
        chatState.isStreaming,
        chatState.currentActionSteps,
        chatState.speechPending,
        chatState.requestInFlight,
        chatState.analyzingScreen,
        chatState.recentOutcomeSuccess,
    ) {
        if (screen != Screen.HUD && screen != Screen.CHAT) {
            ReetuOrbStateBus.publish(
                reduceOrbState(
                    listening = false,
                    speaking = chatState.speaking,
                    isStreaming = chatState.isStreaming,
                    hasLiveSteps = chatState.currentActionSteps.isNotEmpty(),
                    speechPending = chatState.speechPending,
                    requestInFlight = chatState.requestInFlight,
                    analyzingScreen = chatState.analyzingScreen,
                    recentOutcomeSuccess = chatState.recentOutcomeSuccess,
                ),
            )
        }
    }

    LaunchedEffect(stopBusSeq) {
        if (stopBusSeq > handledStopBusSeq) {
            handledStopBusSeq = stopBusSeq
            chatViewModel.stopSpeaking()
            chatViewModel.stop()
        }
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
            if (event == Lifecycle.Event.ON_STOP) {
                val activity = context as? Activity
                val changingConfigurations = activity?.isChangingConfigurations == true
                if (settings.biometricLock && !changingConfigurations) {
                    locked = true
                    lockError = null
                    OrbCaptionBus.clear()
                }
                // SYSTEM_ALERT_WINDOW grants FGS start exemption from background too, so
                // ensure the floating 3D neural core auto-starts/appears immediately on leave/close.
                if (!changingConfigurations &&
                    FloatingOverlayVisualPolicy.shouldAutoStartOverlayOnBackground(
                        settings = settings,
                        canDrawOverlays = Settings.canDrawOverlays(context),
                    )
                ) {
                    ReetFloatingPetService.start(context)
                }
            }
            if (event == Lifecycle.Event.ON_RESUME) {
                if (settings.biometricLock && locked && lockError != null) {
                    val authenticators = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        BiometricManager.Authenticators.BIOMETRIC_STRONG or
                            BiometricManager.Authenticators.DEVICE_CREDENTIAL
                    } else {
                        BiometricManager.Authenticators.BIOMETRIC_WEAK
                    }
                    if (BiometricManager.from(context).canAuthenticate(authenticators) ==
                        BiometricManager.BIOMETRIC_SUCCESS
                    ) {
                        lockError = null
                    }
                }
                if (settings.floatingPetEnabled && Settings.canDrawOverlays(context)) {
                    ReetFloatingPetService.start(context)
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(screen) {
        GuardianLog.info(
            component = GuardianComponent.NAVIGATION,
            message = "Screen: ${screen.name}",
            detail = "Back stack: ${backStack.joinToString(" > ") { it.name }}",
        )
        when (screen) {
            Screen.HUD, Screen.CHAT -> {
                chatViewModel.refreshFromSettings()
                chatViewModel.refreshConversations()
            }
            Screen.SETTINGS, Screen.MEMORY, Screen.ABOUT -> settingsViewModel.load()
            Screen.LIBRARY -> libraryViewModel.refresh()
            Screen.EXPLORE -> exploreViewModel.refresh()
            Screen.PROJECTS -> projectsViewModel.refresh()
            Screen.TEAMS -> teamsViewModel.refresh()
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
        val authenticators = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            BiometricManager.Authenticators.BIOMETRIC_STRONG or
                BiometricManager.Authenticators.DEVICE_CREDENTIAL
        } else {
            BiometricManager.Authenticators.BIOMETRIC_WEAK
        }
        val canAuthenticate = BiometricManager.from(activity).canAuthenticate(authenticators)
        if (canAuthenticate != BiometricManager.BIOMETRIC_SUCCESS) {
            lockError = when (canAuthenticate) {
                BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED ->
                    "No fingerprint, face, or screen lock is set up. Add a PIN/pattern or biometric in system settings."
                BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE ->
                    "This device has no biometric hardware. Set a screen lock PIN/pattern to unlock."
                BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE ->
                    "Unlock hardware is temporarily unavailable. Try again."
                BiometricManager.BIOMETRIC_ERROR_SECURITY_UPDATE_REQUIRED ->
                    "A security update is required before biometric unlock can be used."
                else ->
                    "Unlock is unavailable. Set a screen lock PIN/pattern or biometric in system settings."
            }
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
        val infoBuilder = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Unlock Reetu2.0")
            .setSubtitle("Confirm it's you to continue")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            infoBuilder.setAllowedAuthenticators(authenticators)
        } else {
            infoBuilder
                .setNegativeButtonText("Cancel")
                .setAllowedAuthenticators(authenticators)
        }
        runCatching {
            prompt.authenticate(infoBuilder.build())
        }.onFailure { err ->
            lockError = err.message ?: "Unable to open unlock prompt."
        }
    }

    LaunchedEffect(screen, settings.hudDashboardMode, settings.dashboardOrientation, settings.jarvisModeEnabled) {
        val activity = context as? Activity ?: return@LaunchedEffect
        val targetOrientation = if (
            screen == Screen.HUD &&
            (settings.hudDashboardMode == HudDashboardMode.JARVIS_DASHBOARD || settings.jarvisModeEnabled)
        ) {
            when (settings.dashboardOrientation) {
                DashboardOrientation.AUTO -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                DashboardOrientation.LANDSCAPE -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                DashboardOrientation.PORTRAIT -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
            }
        } else {
            ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
        if (activity.requestedOrientation != targetOrientation) {
            activity.requestedOrientation = targetOrientation
        }
    }

    val activeAgent = com.reet.reetu2.agent.AgentConfigPolicy.activeAgent(settings)
    ReetuTheme(
        fontScale = settings.fontScale,
        animations = settings.animations,
        pinkTheme = settings.cutePinkThemeEnabled,
        jarvisCyberTheme = (screen == Screen.HUD) &&
            (settings.hudDashboardMode == HudDashboardMode.JARVIS_DASHBOARD || settings.jarvisModeEnabled),
        activeAgent = activeAgent,
    ) {
        val animationsEnabled = LocalAnimationsEnabled.current
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(ReetuColors.bg)
                .statusBarsPadding()
                .displayCutoutPadding(),
        ) {
            val effectiveLocked = (lastBiometricLock == null && settings.biometricLock) ||
                (locked && settings.biometricLock)
            if (effectiveLocked) {
                LockScreen(
                    error = lockError,
                    onUnlock = { unlock() },
                    onQuit = { (context as? Activity)?.finish() },
                )
            } else {
                BackHandler(enabled = backStack.size > 1) { popBack() }
                if (screen == Screen.HUD) {
                    // Keep the HUD directly in the root composition (outside any
                    // AnimatedContent/graphics layer) and render the particle core via
                    // TextureView-backed OpenGL ES 3.0 so it composites inside the normal
                    // window hierarchy and can never be hidden behind an opaque layer.
                    VoiceHudScreen(
                        chatViewModel = chatViewModel,
                        autoListenTriggerSeq = voiceTriggerSeq,
                        handledAutoListenSeq = consumedVoiceSeq,
                        onAutoListenConsumed = { seq -> consumedVoiceSeq = seq },
                        onOpenChat = { navigate(Screen.CHAT) },
                        onOpenPermissions = { navigate(Screen.PERMISSIONS) },
                        onOpenSettings = {
                            settingsStart = SettingsStartPage.ROOT
                            navigate(Screen.SETTINGS)
                        },
                        onOpenMemory = { navigate(Screen.MEMORY) },
                        onOpenAccount = {
                            settingsStart = SettingsStartPage.ACCOUNT
                            navigate(Screen.SETTINGS)
                        },
                        onOpenProviders = {
                            settingsStart = SettingsStartPage.PROVIDERS
                            navigate(Screen.SETTINGS)
                        },
                        onOpenActivityLog = { navigate(Screen.ACTIVITY_LOG) },
                        onOpenPrivacy = {
                            settingsStart = SettingsStartPage.SECURITY
                            navigate(Screen.SETTINGS)
                        },
                        onOpenExplore = { navigate(Screen.EXPLORE) },
                        onOpenProjects = { navigate(Screen.PROJECTS) },
                        onOpenLibrary = { navigate(Screen.LIBRARY) },
                        onOpenImageGen = { navigate(Screen.IMAGE) },
                        onOpenConversation = { conversationId ->
                            chatViewModel.openConversation(conversationId)
                            navigate(Screen.CHAT)
                        },
                        pendingJarvisIntro = pendingJarvisIntro,
                        onJarvisIntroConsumed = { pendingJarvisIntro = false },
                    )
                } else {
                    AnimatedContent(
                        targetState = screen,
                        transitionSpec = {
                            if (!animationsEnabled) {
                                EnterTransition.None togetherWith ExitTransition.None
                            } else if (navForward) {
                                (fadeIn(tween(ReetuMotion.pushedSlideMs, easing = FastOutSlowInEasing)) +
                                    slideInHorizontally(tween(ReetuMotion.pushedSlideMs, easing = FastOutSlowInEasing)) { (it * 0.14f).toInt() } +
                                    scaleIn(initialScale = 0.97f, animationSpec = tween(ReetuMotion.pushedSlideMs, easing = FastOutSlowInEasing))) togetherWith
                                    (fadeOut(tween(180)) +
                                        slideOutHorizontally(tween(ReetuMotion.pushedSlideMs, easing = FastOutSlowInEasing)) { -(it * 0.06f).toInt() })
                            } else {
                                (fadeIn(tween(ReetuMotion.pushedSlideMs, easing = FastOutSlowInEasing)) +
                                    slideInHorizontally(tween(ReetuMotion.pushedSlideMs, easing = FastOutSlowInEasing)) { -(it * 0.10f).toInt() }) togetherWith
                                    (fadeOut(tween(190)) +
                                        slideOutHorizontally(tween(ReetuMotion.pushedSlideMs, easing = FastOutSlowInEasing)) { (it * 0.14f).toInt() } +
                                        scaleOut(targetScale = 0.97f, animationSpec = tween(200)))
                            }
                        },
                        label = "screen",
                    ) { target ->
                        when (target) {
                            Screen.CHAT -> {
                                BackHandler(enabled = drawerState.isOpen) {
                                    drawerScope.launch { drawerState.close() }
                                }
                                ModalNavigationDrawer(
                                    drawerState = drawerState,
                                    drawerContent = {
                                        ModalDrawerSheet(
                                            drawerContainerColor = ReetuColors.surface1,
                                            drawerContentColor = ReetuColors.textPrimary,
                                        ) {
                                            SidebarContent(
                                                conversations = chatState.conversations,
                                                archivedConversations = chatState.archivedConversations,
                                                searchResults = chatState.searchResults,
                                                searchQuery = chatState.searchQuery,
                                                activeConversationId = chatState.activeConversationId,
                                                userName = settings.userName,
                                                onSearchQueryChange = chatViewModel::searchConversations,
                                                onNewChat = {
                                                    drawerScope.launch { drawerState.close() }
                                                    chatViewModel.newChat()
                                                },
                                                onOpenConversation = { cid ->
                                                    drawerScope.launch { drawerState.close() }
                                                    chatViewModel.openConversation(cid)
                                                },
                                                onRename = { conv ->
                                                    chatViewModel.renameConversation(conv.id, conv.title)
                                                },
                                                onDelete = { conv -> chatViewModel.deleteConversation(conv.id) },
                                                onPin = { conv -> chatViewModel.togglePin(conv.id) },
                                                onArchive = { conv -> chatViewModel.archiveConversation(conv.id) },
                                                onUnarchive = { conv -> chatViewModel.unarchiveConversation(conv.id) },
                                                onOpenLibrary = {
                                                    drawerScope.launch { drawerState.close() }
                                                    navigate(Screen.LIBRARY)
                                                },
                                                onOpenExplore = {
                                                    drawerScope.launch { drawerState.close() }
                                                    navigate(Screen.EXPLORE)
                                                },
                                                onOpenProjects = {
                                                    drawerScope.launch { drawerState.close() }
                                                    navigate(Screen.PROJECTS)
                                                },
                                                onOpenSettings = {
                                                    drawerScope.launch { drawerState.close() }
                                                    settingsStart = SettingsStartPage.ROOT
                                                    navigate(Screen.SETTINGS)
                                                },
                                                onOpenHelp = {
                                                    drawerScope.launch { drawerState.close() }
                                                    navigate(Screen.HELP)
                                                },
                                                onOpenOrb = {
                                                    drawerScope.launch { drawerState.close() }
                                                    navigate(Screen.HUD)
                                                },
                                                onOpenTeams = {
                                                    drawerScope.launch { drawerState.close() }
                                                    navigate(Screen.TEAMS)
                                                },
                                                onOpenTerminal = {
                                                    drawerScope.launch { drawerState.close() }
                                                    navigate(Screen.TERMINAL)
                                                },
                                                onOpenMemory = {
                                                    drawerScope.launch { drawerState.close() }
                                                    navigate(Screen.MEMORY)
                                                },
                                                onOpenPermissions = {
                                                    drawerScope.launch { drawerState.close() }
                                                    navigate(Screen.PERMISSIONS)
                                                },
                                            )
                                        }
                                    },
                                ) {
                                    ChatScreen(
                                        viewModel = chatViewModel,
                                        onBack = { popBack() },
                                        onOpenSettings = {
                                            settingsStart = SettingsStartPage.ROOT
                                            navigate(Screen.SETTINGS)
                                        },
                                        onOpenProjects = { navigate(Screen.PROJECTS) },
                                        onOpenDrawer = { drawerScope.launch { drawerState.open() } },
                                        onOpenOrb = { navigate(Screen.HUD) },
                                        onOpenTeams = { navigate(Screen.TEAMS) },
                                        onOpenTerminal = { navigate(Screen.TERMINAL) },
                                        onOpenMemory = { navigate(Screen.MEMORY) },
                                    )
                                }
                            }

                            Screen.TEAMS -> TeamsScreen(
                                viewModel = teamsViewModel,
                                onBack = { popBack() },
                            )

                            Screen.TERMINAL -> TermuxTerminalScreen(
                                onBack = { popBack() },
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

                            Screen.ACTIVITY_LOG -> {
                                val chatUiState by chatViewModel.state.collectAsStateWithLifecycle()
                                AgentActivityScreen(
                                    agentActive = chatUiState.isStreaming || chatUiState.requestInFlight || chatUiState.speaking || chatUiState.analyzingScreen,
                                    activeModelLabel = chatUiState.lastProviderLabel.ifBlank {
                                        chatUiState.activeModel?.label ?: settings.activeModelKey
                                    },
                                    onStopAgent = { chatViewModel.stop() },
                                    onOpenPermissions = { navigate(Screen.PERMISSIONS) },
                                    onBack = { popBack() },
                                )
                            }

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
                            Screen.HUD -> Unit
                        }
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
            text = "Unlock with fingerprint, face, or your device screen lock to continue.",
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
