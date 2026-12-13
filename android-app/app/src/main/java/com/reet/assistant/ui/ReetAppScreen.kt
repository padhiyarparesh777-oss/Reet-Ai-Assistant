package com.reet.assistant.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.ThumbDown
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.reet.assistant.data.AppPreferences
import com.reet.assistant.data.ChatMessage
import com.reet.assistant.data.ChatSession
import com.reet.assistant.data.PersonaPreset
import com.reet.assistant.engine.WebCitation
import kotlinx.coroutines.launch

private val STARTER_PROMPTS = listOf(
    "Live News" to "Aaj ki top India aur technology news web search karke batao.",
    "Phone Status" to "Mere phone ki battery, RAM, aur free storage check karo.",
    "Flashlight ON" to "Mere phone ki flashlight ON kar do.",
    "6:30 AM Alarm" to "Subah 6:30 AM ka alarm set kar do.",
    "IG Stats" to "Mere Instagram profile stats aur latest 3 posts dikhao.",
    "What do you know?" to "Mere baare mein abhi tak aapko kya-kya yaad hai?",
)

@Composable
fun ReetAppScreen(
    state: ReetUiState,
    onRequestBiometricUnlock: () -> Unit,
    onActivateGeminiKey: (String) -> Unit,
    onSendMessage: (String) -> Unit,
    onStopGenerating: () -> Unit,
    onRegenerateLast: () -> Unit,
    onResolvePendingAction: (Boolean) -> Unit,
    onToggleSpeak: (ChatMessage) -> Unit,
    onToggleHandsFree: () -> Unit,
    onStartVoiceInput: ((String) -> Unit) -> Unit,
    onTakeCameraPhoto: () -> Unit,
    onPickGalleryImage: () -> Unit,
    onClearImage: () -> Unit,
    onAttachDocument: () -> Unit,
    onClearAttachment: () -> Unit,
    onReadClipboardPrompt: () -> String,
    onNewChat: () -> Unit,
    onSelectSession: (Long) -> Unit,
    onTogglePinSession: (Long, Boolean) -> Unit,
    onRenameSession: (Long, String) -> Unit,
    onDeleteSession: (Long) -> Unit,
    onShareCurrentChat: () -> Unit,
    onRequestContactsPermission: () -> Unit,
    onRunQuickPhoneAction: (String) -> Unit,
    onSavePluginSettings: (Boolean, Boolean, Boolean, String, String) -> Unit,
    onTestInstagramConnection: () -> Unit,
    onAddMemory: (String) -> Unit,
    onDeleteMemory: (Long) -> Unit,
    onExportTrainingJsonl: () -> Unit,
    onExportFullBackup: () -> Unit,
    onRestoreFullBackup: () -> Unit,
    onRateMessage: (Long, Int, String?) -> Unit,
    onApplyPersona: (PersonaPreset) -> Unit,
    onSelectThemeMode: (AppThemeMode) -> Unit,
    onToggleQuickTheme: (Boolean) -> Unit,
    onSaveSettings: (String, String, String, Boolean, Float, Boolean, AppThemeMode) -> Unit,
    onDismissBanner: () -> Unit,
) {
    val glass = LocalGlassPalette.current
    if (state.isAppLocked) {
        LiquidGlassBackground {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                LiquidGlassSurface(
                    shape = RoundedCornerShape(28.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(28.dp),
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(
                            Icons.Rounded.Lock,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(44.dp),
                        )
                        Text(
                            text = "Reet AI Locked",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = "Apni private chats aur Memory Bank unlock karne ke liye Fingerprint ya Device PIN verify karein.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        WaterDropButton(
                            onClick = onRequestBiometricUnlock,
                            accent = true,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.Fingerprint, null, tint = Color.White, modifier = Modifier.size(20.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Unlock Reet AI", color = Color.White, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
        return
    }

    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    var selectedTab by remember { mutableIntStateOf(0) }
    var correctionTarget by remember { mutableStateOf<ChatMessage?>(null) }
    var renameTarget by remember { mutableStateOf<ChatSession?>(null) }
    var draftPrompt by remember { mutableStateOf("") }

    val tabItems = listOf(
        WaterTabItem("chat", "Chat", Icons.Rounded.AutoAwesome),
        WaterTabItem(
            "memory",
            "Memory",
            Icons.Rounded.Psychology,
            badge = if (state.memories.isNotEmpty()) "${state.memories.size}" else null,
        ),
        WaterTabItem("plugins", "Plugins", Icons.Rounded.Extension),
        WaterTabItem("settings", "Settings", Icons.Rounded.Tune),
    )

    LiquidGlassBackground {
        ModalNavigationDrawer(
            drawerState = drawerState,
            drawerContent = {
                ChatHistoryDrawer(
                    sessions = state.sessions,
                    currentSessionId = state.currentSessionId,
                    onNewChat = {
                        onNewChat()
                        selectedTab = 0
                        scope.launch { drawerState.close() }
                    },
                    onSelectSession = { id ->
                        onSelectSession(id)
                        selectedTab = 0
                        scope.launch { drawerState.close() }
                    },
                    onTogglePin = onTogglePinSession,
                    onRequestRename = { renameTarget = it },
                    onDeleteSession = onDeleteSession,
                    onShareCurrentChat = {
                        onShareCurrentChat()
                        scope.launch { drawerState.close() }
                    },
                )
            },
        ) {
            Scaffold(
                containerColor = Color.Transparent,
                topBar = {
                    GlassTopHeader(
                        state = state,
                        onOpenDrawer = { scope.launch { drawerState.open() } },
                        onToggleQuickTheme = { onToggleQuickTheme(glass.isDark) },
                        onToggleHandsFree = onToggleHandsFree,
                        onNewChat = {
                            onNewChat()
                            selectedTab = 0
                        },
                        onTapStatus = { selectedTab = if (state.isGeminiReady) 2 else 3 },
                    )
                },
                bottomBar = {
                    Column(modifier = Modifier.navigationBarsPadding()) {
                        WaterDropBottomBar(
                            items = tabItems,
                            selectedIndex = selectedTab,
                            onSelect = { selectedTab = it },
                        )
                    }
                },
            ) { innerPadding ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    state.statusBanner?.let { banner ->
                        LiquidGlassSurface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 4.dp),
                            shape = RoundedCornerShape(18.dp),
                            tint = glass.bannerTint,
                            alphaTop = 0.90f,
                            alphaBottom = 0.72f,
                            elevation = 4.dp,
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = banner,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = glass.bannerText,
                                    modifier = Modifier.weight(1f),
                                )
                                IconButton(
                                    onClick = onDismissBanner,
                                    modifier = Modifier.size(22.dp),
                                ) {
                                    Icon(
                                        Icons.Rounded.Close,
                                        contentDescription = "Dismiss",
                                        modifier = Modifier.size(16.dp),
                                        tint = glass.bannerText,
                                    )
                                }
                            }
                        }
                    }

                    when (selectedTab) {
                        0 -> ChatView(
                            state = state,
                            input = draftPrompt,
                            onInputChange = { draftPrompt = it },
                            onActivateGeminiKey = onActivateGeminiKey,
                            onSendMessage = { msg ->
                                draftPrompt = ""
                                onSendMessage(msg)
                            },
                            onStopGenerating = onStopGenerating,
                            onRegenerateLast = onRegenerateLast,
                            onResolvePendingAction = onResolvePendingAction,
                            onToggleSpeak = onToggleSpeak,
                            onStartVoiceInput = {
                                onStartVoiceInput { spoken ->
                                    draftPrompt = if (draftPrompt.isBlank()) spoken else "$draftPrompt $spoken"
                                }
                            },
                            onTakeCameraPhoto = onTakeCameraPhoto,
                            onPickGalleryImage = onPickGalleryImage,
                            onClearImage = onClearImage,
                            onAttachDocument = onAttachDocument,
                            onClearAttachment = onClearAttachment,
                            onPasteClipboard = {
                                val pasted = onReadClipboardPrompt()
                                if (pasted.isNotEmpty()) draftPrompt = pasted
                            },
                            onRateMessage = onRateMessage,
                            onRequestCorrection = { correctionTarget = it },
                        )
                        1 -> MemoryView(
                            state = state,
                            onAddMemory = onAddMemory,
                            onDeleteMemory = onDeleteMemory,
                            onExportTrainingJsonl = onExportTrainingJsonl,
                            onExportFullBackup = onExportFullBackup,
                            onRestoreFullBackup = onRestoreFullBackup,
                        )
                        2 -> PluginsView(
                            state = state,
                            onRequestContactsPermission = onRequestContactsPermission,
                            onRunQuickPhoneAction = onRunQuickPhoneAction,
                            onSavePluginSettings = onSavePluginSettings,
                            onTestInstagramConnection = onTestInstagramConnection,
                        )
                        3 -> SettingsView(
                            state = state,
                            onApplyPersona = onApplyPersona,
                            onSelectThemeMode = onSelectThemeMode,
                            onSaveSettings = onSaveSettings,
                        )
                    }
                }
            }
        }
    }

    correctionTarget?.let { targetMsg ->
        CorrectionDialog(
            initialReply = targetMsg.correctedReply ?: targetMsg.content,
            onDismiss = { correctionTarget = null },
            onSave = { corrected ->
                onRateMessage(targetMsg.id, -1, corrected)
                correctionTarget = null
            },
        )
    }

    renameTarget?.let { targetSession ->
        RenameChatDialog(
            currentTitle = targetSession.title,
            onDismiss = { renameTarget = null },
            onSave = { newTitle ->
                onRenameSession(targetSession.id, newTitle)
                renameTarget = null
            },
        )
    }
}

@Composable
private fun GlassTopHeader(
    state: ReetUiState,
    onOpenDrawer: () -> Unit,
    onToggleQuickTheme: () -> Unit,
    onToggleHandsFree: () -> Unit,
    onNewChat: () -> Unit,
    onTapStatus: () -> Unit,
) {
    val glass = LocalGlassPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        WaterDropButton(
            onClick = onOpenDrawer,
            contentPadding = PaddingValues(10.dp),
        ) {
            Icon(Icons.Rounded.Menu, contentDescription = "Menu", modifier = Modifier.size(20.dp))
        }

        Spacer(Modifier.width(10.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "Reet AI",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
            )
            val sub = if (state.isGeminiReady) {
                val active = buildList {
                    if (state.enableWebSearch) add("Web")
                    if (state.enablePhonePlugin) add("Phone")
                    if (state.enableInstagramPlugin) add("IG")
                }
                if (active.isNotEmpty()) "${state.geminiModel} • ${active.joinToString("+")}" else state.geminiModel
            } else {
                "Liquid Glass Assistant"
            }
            Text(
                text = sub,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        WaterDropButton(
            onClick = onToggleQuickTheme,
            contentPadding = PaddingValues(10.dp),
        ) {
            Icon(
                imageVector = if (glass.isDark) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                contentDescription = "Switch theme",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp),
            )
        }

        Spacer(Modifier.width(6.dp))

        WaterDropButton(
            onClick = onToggleHandsFree,
            accent = state.handsFreeVoice,
            contentPadding = PaddingValues(10.dp),
        ) {
            Icon(
                Icons.Rounded.GraphicEq,
                contentDescription = "Hands-free voice mode",
                tint = if (state.handsFreeVoice) Color.White else MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp),
            )
        }

        Spacer(Modifier.width(6.dp))

        WaterDropButton(
            onClick = onTapStatus,
            accent = state.isGeminiReady,
            contentPadding = PaddingValues(horizontal = 11.dp, vertical = 7.dp),
        ) {
            Text(
                text = if (state.isGeminiReady) "Plugins" else "Add Key",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = if (state.isGeminiReady) Color.White else MaterialTheme.colorScheme.primary,
            )
        }

        Spacer(Modifier.width(6.dp))

        WaterDropButton(
            onClick = onNewChat,
            contentPadding = PaddingValues(10.dp),
        ) {
            Icon(Icons.Rounded.Add, contentDescription = "New chat", modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
private fun ChatHistoryDrawer(
    sessions: List<ChatSession>,
    currentSessionId: Long,
    onNewChat: () -> Unit,
    onSelectSession: (Long) -> Unit,
    onTogglePin: (Long, Boolean) -> Unit,
    onRequestRename: (ChatSession) -> Unit,
    onDeleteSession: (Long) -> Unit,
    onShareCurrentChat: () -> Unit,
) {
    val glass = LocalGlassPalette.current
    var query by remember { mutableStateOf("") }
    val filtered = remember(sessions, query) {
        if (query.isBlank()) sessions else sessions.filter {
            it.title.contains(query, ignoreCase = true)
        }
    }

    ModalDrawerSheet(
        drawerContainerColor = glass.drawerContainer,
        modifier = Modifier.width(310.dp),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = "Reet AI",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = "Liquid Glass Personal Assistant",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                WaterDropButton(
                    onClick = onNewChat,
                    accent = true,
                    modifier = Modifier.weight(1f),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Add, null, tint = Color.White, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("New Chat", color = Color.White, fontWeight = FontWeight.SemiBold)
                    }
                }
                WaterDropButton(
                    onClick = onShareCurrentChat,
                    contentPadding = PaddingValues(11.dp),
                ) {
                    Icon(Icons.Rounded.Share, contentDescription = "Export chat", modifier = Modifier.size(18.dp))
                }
            }
            Spacer(Modifier.height(10.dp))
            LiquidGlassSurface(
                shape = CircleShape,
                elevation = 2.dp,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        Icons.Rounded.Search,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(17.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    BasicTextField(
                        value = query,
                        onValueChange = { query = it },
                        singleLine = true,
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        textStyle = MaterialTheme.typography.bodySmall.copy(
                            color = MaterialTheme.colorScheme.onBackground,
                        ),
                        decorationBox = { inner ->
                            if (query.isEmpty()) {
                                Text(
                                    "Search chats...",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            inner()
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }

        HorizontalDivider(color = glass.glassBorderStart.copy(alpha = 0.6f))

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            items(filtered, key = { it.id }) { session ->
                val isCurrent = session.id == currentSessionId
                LiquidGlassSurface(
                    shape = RoundedCornerShape(16.dp),
                    tint = if (isCurrent) glass.userBubbleTint else null,
                    alphaTop = if (isCurrent) 0.90f else 0.72f,
                    alphaBottom = if (isCurrent) 0.70f else 0.50f,
                    elevation = if (isCurrent) 4.dp else 1.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSelectSession(session.id) },
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (session.isPinned) {
                            Icon(
                                Icons.Rounded.PushPin,
                                contentDescription = "Pinned",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(14.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                        }
                        Text(
                            text = session.title,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                        )
                        IconButton(
                            onClick = { onTogglePin(session.id, session.isPinned) },
                            modifier = Modifier.size(26.dp),
                        ) {
                            Icon(
                                Icons.Rounded.PushPin,
                                contentDescription = "Pin",
                                tint = if (session.isPinned) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.size(14.dp),
                            )
                        }
                        IconButton(
                            onClick = { onRequestRename(session) },
                            modifier = Modifier.size(26.dp),
                        ) {
                            Icon(Icons.Rounded.Edit, contentDescription = "Rename", modifier = Modifier.size(14.dp))
                        }
                        IconButton(
                            onClick = { onDeleteSession(session.id) },
                            modifier = Modifier.size(26.dp),
                        ) {
                            Icon(Icons.Rounded.Delete, contentDescription = "Delete", modifier = Modifier.size(14.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChatView(
    state: ReetUiState,
    input: String,
    onInputChange: (String) -> Unit,
    onActivateGeminiKey: (String) -> Unit,
    onSendMessage: (String) -> Unit,
    onStopGenerating: () -> Unit,
    onRegenerateLast: () -> Unit,
    onResolvePendingAction: (Boolean) -> Unit,
    onToggleSpeak: (ChatMessage) -> Unit,
    onStartVoiceInput: () -> Unit,
    onTakeCameraPhoto: () -> Unit,
    onPickGalleryImage: () -> Unit,
    onClearImage: () -> Unit,
    onAttachDocument: () -> Unit,
    onClearAttachment: () -> Unit,
    onPasteClipboard: () -> Unit,
    onRateMessage: (Long, Int, String?) -> Unit,
    onRequestCorrection: (ChatMessage) -> Unit,
) {
    val listState = rememberLazyListState()
    val uriHandler = LocalUriHandler.current
    val glass = LocalGlassPalette.current
    var inlineKey by remember { mutableStateOf("") }

    LaunchedEffect(state.messages.size, state.messages.lastOrNull()?.content?.length) {
        if (state.messages.isNotEmpty()) {
            listState.animateScrollToItem(state.messages.lastIndex)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
    ) {
        if (!state.isGeminiReady) {
            LiquidGlassSurface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                shape = RoundedCornerShape(24.dp),
                elevation = 10.dp,
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "Quick Start: Connect Gemini AI",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "1 tap mein Google AI Studio se free key banayein aur niche paste karein — Vision, Web Search, Phone Control & IG plugins turant chal jayenge.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    WaterDropButton(
                        onClick = { uriHandler.openUri(AppPreferences.GEMINI_API_KEY_URL) },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("1. Get Free Gemini API Key", fontWeight = FontWeight.SemiBold)
                    }
                    OutlinedTextField(
                        value = inlineKey,
                        onValueChange = { inlineKey = it },
                        label = { Text("2. Paste Gemini API Key here") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    WaterDropButton(
                        onClick = { onActivateGeminiKey(inlineKey) },
                        enabled = inlineKey.isNotBlank(),
                        accent = inlineKey.isNotBlank(),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = "3. Activate Reet AI",
                            color = if (inlineKey.isNotBlank()) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
        }

        if (state.messages.isEmpty()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    LiquidGlassSurface(
                        shape = CircleShape,
                        tint = glass.bannerTint,
                        elevation = 12.dp,
                        modifier = Modifier.size(64.dp),
                    ) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(30.dp),
                            )
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    Text(
                        text = "Namaste! Main Reet hoon.",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Photo Vision, PDF Reader, Live Web Search, Phone Control, Voice Chat & Memory — sab taiyaar hai.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(16.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        WaterDropButton(
                            onClick = onPickGalleryImage,
                            accent = true,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 9.dp),
                        ) {
                            Text(
                                text = "Photo -> IG Caption",
                                color = Color.White,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                        for ((label, template) in STARTER_PROMPTS) {
                            WaterDropButton(
                                onClick = { onInputChange(template) },
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 9.dp),
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    }
                }
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item { Spacer(Modifier.height(4.dp)) }
                items(state.messages, key = { it.id }) { msg ->
                    val isLastAssistant = msg.id == state.messages.lastOrNull()?.id && msg.role == "assistant"
                    ChatBubble(
                        message = msg,
                        citations = state.citationsByMessage[msg.id].orEmpty(),
                        isSpeaking = state.speakingMessageId == msg.id,
                        showRegenerate = isLastAssistant && !state.isGenerating && state.pendingAction == null,
                        onToggleSpeak = { onToggleSpeak(msg) },
                        onRegenerate = onRegenerateLast,
                        onEditUserMessage = { onInputChange(msg.content) },
                        onRate = { fb -> onRateMessage(msg.id, fb, null) },
                        onCorrect = { onRequestCorrection(msg) },
                    )
                }
                item { Spacer(Modifier.height(4.dp)) }
            }
        }

        state.pendingAction?.let { pending ->
            LiquidGlassSurface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                shape = RoundedCornerShape(22.dp),
                tint = glass.confirmTint,
                alphaTop = 0.94f,
                alphaBottom = 0.78f,
                elevation = 10.dp,
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Rounded.Bolt,
                            contentDescription = null,
                            tint = glass.confirmTitle,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "Confirm Plugin Action",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = glass.confirmTitle,
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = pending.summary,
                        style = MaterialTheme.typography.bodySmall,
                        color = glass.confirmBody,
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        WaterDropButton(
                            onClick = { onResolvePendingAction(true) },
                            accent = true,
                            modifier = Modifier.weight(1f),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.Check, null, tint = Color.White, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Approve & Run", color = Color.White, fontWeight = FontWeight.Bold)
                            }
                        }
                        WaterDropButton(
                            onClick = { onResolvePendingAction(false) },
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("Cancel", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }

        // Attachment & Clipboard row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            state.attachedImage?.let { img ->
                LiquidGlassSurface(
                    shape = RoundedCornerShape(16.dp),
                    tint = glass.userBubbleTint,
                    elevation = 4.dp,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Image(
                            bitmap = img.previewBitmap.asImageBitmap(),
                            contentDescription = "Attached photo",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(30.dp)
                                .clip(RoundedCornerShape(8.dp)),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "${img.sizeKb} KB",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Spacer(Modifier.width(4.dp))
                        Icon(
                            Icons.Rounded.Close,
                            contentDescription = "Remove photo",
                            modifier = Modifier
                                .size(16.dp)
                                .clickable { onClearImage() },
                        )
                    }
                }
            }

            state.attachedDoc?.let { doc ->
                LiquidGlassSurface(
                    shape = CircleShape,
                    tint = glass.attachmentTint,
                    elevation = 4.dp,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Rounded.AttachFile, null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = "${doc.name} (${doc.chunks.size} parts)",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Spacer(Modifier.width(6.dp))
                        Icon(
                            Icons.Rounded.Close,
                            contentDescription = "Remove attachment",
                            modifier = Modifier
                                .size(16.dp)
                                .clickable { onClearAttachment() },
                        )
                    }
                }
            }

            if (input.isEmpty() && state.attachedDoc == null && state.attachedImage == null && !state.isGenerating) {
                WaterDropButton(
                    onClick = onPasteClipboard,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 5.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.ContentPaste, null, modifier = Modifier.size(13.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Ask Clipboard", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }

        // Floating glass composer bar
        LiquidGlassSurface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 6.dp),
            shape = RoundedCornerShape(28.dp),
            alphaTop = 0.90f,
            alphaBottom = 0.72f,
            elevation = 10.dp,
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = onTakeCameraPhoto,
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(
                        Icons.Rounded.PhotoCamera,
                        contentDescription = "Camera",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(19.dp),
                    )
                }

                IconButton(
                    onClick = onPickGalleryImage,
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(
                        Icons.Rounded.Image,
                        contentDescription = "Gallery image",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(19.dp),
                    )
                }

                IconButton(
                    onClick = onAttachDocument,
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(
                        Icons.Rounded.AttachFile,
                        contentDescription = "Attach PDF or document",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(19.dp),
                    )
                }

                IconButton(
                    onClick = onStartVoiceInput,
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(
                        Icons.Rounded.Mic,
                        contentDescription = "Voice input",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(19.dp),
                    )
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 6.dp, vertical = 6.dp),
                ) {
                    BasicTextField(
                        value = input,
                        onValueChange = onInputChange,
                        maxLines = 4,
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        textStyle = MaterialTheme.typography.bodyMedium.copy(
                            color = MaterialTheme.colorScheme.onBackground,
                        ),
                        decorationBox = { inner ->
                            if (input.isEmpty()) {
                                Text(
                                    text = "Ask Reet...",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            inner()
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                if (state.isGenerating) {
                    WaterDropButton(
                        onClick = onStopGenerating,
                        accent = true,
                        contentPadding = PaddingValues(10.dp),
                    ) {
                        Icon(
                            Icons.Rounded.Stop,
                            contentDescription = "Stop",
                            tint = Color.White,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                } else {
                    val canSend = (input.isNotBlank() || state.attachedDoc != null || state.attachedImage != null) &&
                        state.pendingAction == null
                    WaterDropButton(
                        onClick = { onSendMessage(input.trim()) },
                        enabled = canSend,
                        accent = canSend,
                        contentPadding = PaddingValues(10.dp),
                    ) {
                        Icon(
                            Icons.AutoMirrored.Rounded.Send,
                            contentDescription = "Send",
                            tint = if (canSend) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ChatBubble(
    message: ChatMessage,
    citations: List<WebCitation>,
    isSpeaking: Boolean,
    showRegenerate: Boolean,
    onToggleSpeak: () -> Unit,
    onRegenerate: () -> Unit,
    onEditUserMessage: () -> Unit,
    onRate: (Int) -> Unit,
    onCorrect: () -> Unit,
) {
    val isUser = message.role == "user"
    val clipboard = LocalClipboardManager.current
    val uriHandler = LocalUriHandler.current
    val glass = LocalGlassPalette.current

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (isUser) Alignment.End else Alignment.Start,
    ) {
        LiquidGlassSurface(
            shape = RoundedCornerShape(
                topStart = 20.dp,
                topEnd = 20.dp,
                bottomStart = if (isUser) 20.dp else 6.dp,
                bottomEnd = if (isUser) 6.dp else 20.dp,
            ),
            tint = if (isUser) glass.userBubbleTint else glass.assistantBubbleTint,
            alphaTop = if (isUser) 0.90f else 0.88f,
            alphaBottom = if (isUser) 0.72f else 0.66f,
            elevation = 6.dp,
            modifier = Modifier.widthIn(max = 325.dp),
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                if (isUser) {
                    Text(
                        text = message.content,
                        style = MaterialTheme.typography.bodyMedium,
                        color = glass.userBubbleText,
                    )
                } else {
                    MarkdownMessageText(
                        markdown = message.content.ifBlank { "Thinking..." },
                        textColor = MaterialTheme.colorScheme.onBackground,
                    )
                }
                if (citations.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        for (cite in citations) {
                            WaterDropButton(
                                onClick = { uriHandler.openUri(cite.url) },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Rounded.Public, null, modifier = Modifier.size(12.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        text = cite.title.take(24),
                                        style = MaterialTheme.typography.labelSmall,
                                    )
                                }
                            }
                        }
                    }
                }
                if (!message.correctedReply.isNullOrBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Saved ideal reply: ${message.correctedReply}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.secondary,
                    )
                }
                if (!isUser && !message.responseMeta.isNullOrBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = message.responseMeta,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        if (isUser) {
            IconButton(
                onClick = onEditUserMessage,
                modifier = Modifier.size(26.dp),
            ) {
                Icon(
                    Icons.Rounded.Edit,
                    contentDescription = "Reuse prompt",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(14.dp),
                )
            }
        } else if (message.content.isNotBlank()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = { clipboard.setText(AnnotatedString(message.content)) },
                    modifier = Modifier.size(28.dp),
                ) {
                    Icon(Icons.Rounded.ContentCopy, "Copy", modifier = Modifier.size(15.dp))
                }
                IconButton(
                    onClick = onToggleSpeak,
                    modifier = Modifier.size(28.dp),
                ) {
                    Icon(
                        Icons.Rounded.VolumeUp,
                        "Speak",
                        tint = if (isSpeaking) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.size(15.dp),
                    )
                }
                if (showRegenerate) {
                    IconButton(
                        onClick = onRegenerate,
                        modifier = Modifier.size(28.dp),
                    ) {
                        Icon(Icons.Rounded.Refresh, "Regenerate", modifier = Modifier.size(15.dp))
                    }
                }
                IconButton(
                    onClick = { onRate(1) },
                    modifier = Modifier.size(28.dp),
                ) {
                    Icon(
                        Icons.Rounded.ThumbUp,
                        "Good reply",
                        tint = if (message.feedback == 1) {
                            MaterialTheme.colorScheme.secondary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.size(15.dp),
                    )
                }
                IconButton(
                    onClick = onCorrect,
                    modifier = Modifier.size(28.dp),
                ) {
                    Icon(
                        Icons.Rounded.ThumbDown,
                        "Fix reply",
                        tint = if (message.feedback == -1) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.size(15.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun PluginsView(
    state: ReetUiState,
    onRequestContactsPermission: () -> Unit,
    onRunQuickPhoneAction: (String) -> Unit,
    onSavePluginSettings: (Boolean, Boolean, Boolean, String, String) -> Unit,
    onTestInstagramConnection: () -> Unit,
) {
    var enablePhone by remember(state.enablePhonePlugin) { mutableStateOf(state.enablePhonePlugin) }
    var enableIg by remember(state.enableInstagramPlugin) { mutableStateOf(state.enableInstagramPlugin) }
    var enableSearch by remember(state.enableWebSearch) { mutableStateOf(state.enableWebSearch) }
    var igAccountId by remember(state.instagramAccountId) { mutableStateOf(state.instagramAccountId) }
    var igToken by remember(state.instagramAccessToken) { mutableStateOf(state.instagramAccessToken) }
    val uriHandler = LocalUriHandler.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        LiquidGlassSurface(shape = RoundedCornerShape(22.dp), modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Live Google Web Search", fontWeight = FontWeight.Bold)
                    Text(
                        text = "Latest news, scores, aur real-time web answers with source links.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(checked = enableSearch, onCheckedChange = { enableSearch = it })
            }
        }

        LiquidGlassSurface(shape = RoundedCornerShape(22.dp), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Phone Control Plugin", fontWeight = FontWeight.Bold)
                        Text(
                            text = "Apps, Flashlight, Battery/RAM/Storage, Contacts, WhatsApp, Calendar, Alarm, Timer, Clipboard & Settings.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = enablePhone, onCheckedChange = { enablePhone = it })
                }

                WaterDropButton(
                    onClick = onRequestContactsPermission,
                    accent = !state.contactsPermissionGranted,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = if (state.contactsPermissionGranted) {
                            "Contacts Permission: Granted"
                        } else {
                            "Grant Contacts Permission (For Call/WhatsApp by Name)"
                        },
                        color = if (!state.contactsPermissionGranted) Color.White else MaterialTheme.colorScheme.secondary,
                        fontWeight = FontWeight.SemiBold,
                    )
                }

                Text(
                    text = "Quick Test Buttons",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    WaterDropButton(
                        onClick = { onRunQuickPhoneAction("status") },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    ) {
                        Text("Device Status", style = MaterialTheme.typography.labelMedium)
                    }
                    WaterDropButton(
                        onClick = { onRunQuickPhoneAction("flash_on") },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    ) {
                        Text("Flashlight ON", style = MaterialTheme.typography.labelMedium)
                    }
                    WaterDropButton(
                        onClick = { onRunQuickPhoneAction("flash_off") },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    ) {
                        Text("Flashlight OFF", style = MaterialTheme.typography.labelMedium)
                    }
                    WaterDropButton(
                        onClick = { onRunQuickPhoneAction("wifi") },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    ) {
                        Text("Wi-Fi Panel", style = MaterialTheme.typography.labelMedium)
                    }
                    WaterDropButton(
                        onClick = { onRunQuickPhoneAction("instagram") },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    ) {
                        Text("Open Instagram", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }

        LiquidGlassSurface(shape = RoundedCornerShape(22.dp), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Instagram Official Plugin", fontWeight = FontWeight.Bold)
                        Text(
                            text = "Meta Graph API (Business/Creator account): profile stats, posts, comments, comment replies, & image posts with confirmation.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = enableIg, onCheckedChange = { enableIg = it })
                }

                WaterDropButton(
                    onClick = { uriHandler.openUri(AppPreferences.META_DEV_URL) },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Meta Instagram API Docs", fontWeight = FontWeight.SemiBold)
                }

                OutlinedTextField(
                    value = igAccountId,
                    onValueChange = { igAccountId = it },
                    label = { Text("Instagram Business Account ID") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = igToken,
                    onValueChange = { igToken = it },
                    label = { Text("Meta Graph API Access Token") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth(),
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    WaterDropButton(
                        onClick = {
                            onSavePluginSettings(enablePhone, enableIg, enableSearch, igAccountId, igToken)
                            onTestInstagramConnection()
                        },
                        enabled = igAccountId.isNotBlank() && igToken.isNotBlank(),
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Test IG", fontWeight = FontWeight.SemiBold)
                    }
                    WaterDropButton(
                        onClick = { onSavePluginSettings(enablePhone, enableIg, enableSearch, igAccountId, igToken) },
                        accent = true,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Save Plugins", color = Color.White, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun MemoryView(
    state: ReetUiState,
    onAddMemory: (String) -> Unit,
    onDeleteMemory: (Long) -> Unit,
    onExportTrainingJsonl: () -> Unit,
    onExportFullBackup: () -> Unit,
    onRestoreFullBackup: () -> Unit,
) {
    var newFact by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        LiquidGlassSurface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(22.dp),
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Backup & Learning Data (${state.trainingPairsCount} liked pairs)",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    WaterDropButton(
                        onClick = onExportFullBackup,
                        accent = true,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Backup JSON", color = Color.White, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                    }
                    WaterDropButton(
                        onClick = onRestoreFullBackup,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Restore JSON", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                    }
                }
                WaterDropButton(
                    onClick = onExportTrainingJsonl,
                    enabled = state.trainingPairsCount > 0,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Share, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Export Training JSONL", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = newFact,
                onValueChange = { newFact = it },
                label = { Text("Add memory manually") },
                modifier = Modifier.weight(1f),
                singleLine = true,
                shape = RoundedCornerShape(20.dp),
            )
            Spacer(Modifier.width(8.dp))
            WaterDropButton(
                onClick = {
                    onAddMemory(newFact)
                    newFact = ""
                },
                enabled = newFact.isNotBlank(),
                accent = newFact.isNotBlank(),
            ) {
                Text(
                    text = "Save",
                    color = if (newFact.isNotBlank()) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }

        Spacer(Modifier.height(12.dp))
        Text(
            text = "Stored Memories (${state.memories.size})",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(Modifier.height(8.dp))

        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(state.memories, key = { it.id }) { item ->
                LiquidGlassSurface(
                    shape = RoundedCornerShape(18.dp),
                    elevation = 4.dp,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(item.fact, style = MaterialTheme.typography.bodyMedium)
                            Text(
                                text = "Source: ${item.source}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        IconButton(onClick = { onDeleteMemory(item.id) }) {
                            Icon(Icons.Rounded.Delete, contentDescription = "Delete memory")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsView(
    state: ReetUiState,
    onApplyPersona: (PersonaPreset) -> Unit,
    onSelectThemeMode: (AppThemeMode) -> Unit,
    onSaveSettings: (String, String, String, Boolean, Float, Boolean, AppThemeMode) -> Unit,
) {
    var systemPrompt by remember(state.systemPrompt) { mutableStateOf(state.systemPrompt) }
    var apiKey by remember(state.geminiApiKey) { mutableStateOf(state.geminiApiKey) }
    var modelName by remember(state.geminiModel) { mutableStateOf(state.geminiModel) }
    var handsFree by remember(state.handsFreeVoice) { mutableStateOf(state.handsFreeVoice) }
    var voiceRate by remember(state.voiceRate) { mutableFloatStateOf(state.voiceRate) }
    var biometricLock by remember(state.biometricLockEnabled) { mutableStateOf(state.biometricLockEnabled) }
    var selectedTheme by remember(state.themeMode) { mutableStateOf(state.themeMode) }
    val uriHandler = LocalUriHandler.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = "Liquid Glass Theme",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            for (mode in AppThemeMode.entries) {
                val active = selectedTheme == mode
                WaterDropButton(
                    onClick = {
                        selectedTheme = mode
                        onSelectThemeMode(mode)
                    },
                    accent = active,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 9.dp),
                ) {
                    Text(
                        text = mode.label,
                        color = if (active) Color.White else MaterialTheme.colorScheme.onBackground,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
        Text(
            text = "Gemini Model",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            for (option in AppPreferences.GEMINI_MODEL_CHOICES) {
                val active = modelName == option.id
                WaterDropButton(
                    onClick = { modelName = option.id },
                    accent = active,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 9.dp),
                ) {
                    Text(
                        text = option.label,
                        color = if (active) Color.White else MaterialTheme.colorScheme.onBackground,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }

        LiquidGlassSurface(shape = RoundedCornerShape(22.dp), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Gemini API Key", fontWeight = FontWeight.SemiBold)
                WaterDropButton(
                    onClick = { uriHandler.openUri(AppPreferences.GEMINI_API_KEY_URL) },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Get Free Gemini API Key (Google AI Studio)", fontWeight = FontWeight.SemiBold)
                }
                OutlinedTextField(
                    value = apiKey,
                    onValueChange = { apiKey = it },
                    label = { Text("Paste Gemini API Key") },
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                )
                OutlinedTextField(
                    value = modelName,
                    onValueChange = { modelName = it },
                    label = { Text("Custom Gemini Model ID") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                )
            }
        }

        LiquidGlassSurface(shape = RoundedCornerShape(22.dp), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Hands-Free Voice Conversation", fontWeight = FontWeight.SemiBold)
                        Text(
                            text = "Auto-speaks replies & restarts Mic after speaking.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = handsFree, onCheckedChange = { handsFree = it })
                }
                Text(
                    text = "Voice Speed: %.2fx".format(voiceRate),
                    style = MaterialTheme.typography.labelMedium,
                )
                Slider(
                    value = voiceRate,
                    onValueChange = { voiceRate = it },
                    valueRange = 0.75f..1.5f,
                )
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Fingerprint / PIN App Lock", fontWeight = FontWeight.SemiBold)
                        Text(
                            text = "Protects your chats & personal memories on startup.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = biometricLock, onCheckedChange = { biometricLock = it })
                }
            }
        }

        Text(
            text = "Personality Modes",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            for (preset in AppPreferences.PERSONA_PRESETS) {
                val active = systemPrompt.trim() == preset.prompt.trim()
                WaterDropButton(
                    onClick = {
                        systemPrompt = preset.prompt
                        onApplyPersona(preset)
                    },
                    accent = active,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                ) {
                    Text(
                        text = preset.label,
                        color = if (active) Color.White else MaterialTheme.colorScheme.onBackground,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }

        LiquidGlassSurface(shape = RoundedCornerShape(22.dp), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp)) {
                OutlinedTextField(
                    value = systemPrompt,
                    onValueChange = { systemPrompt = it },
                    label = { Text("Reet System Prompt") },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 3,
                    shape = RoundedCornerShape(16.dp),
                )
            }
        }

        WaterDropButton(
            onClick = {
                onSaveSettings(
                    systemPrompt,
                    apiKey,
                    modelName,
                    handsFree,
                    voiceRate,
                    biometricLock,
                    selectedTheme,
                )
            },
            accent = true,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("Save Settings", color = Color.White, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun CorrectionDialog(
    initialReply: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    var edited by remember { mutableStateOf(initialReply) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Teach Reet Better Answer") },
        text = {
            OutlinedTextField(
                value = edited,
                onValueChange = { edited = it },
                label = { Text("Ideal reply for training export") },
                minLines = 3,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            Button(
                onClick = { onSave(edited.trim()) },
                enabled = edited.isNotBlank(),
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
    )
}

@Composable
private fun RenameChatDialog(
    currentTitle: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    var title by remember { mutableStateOf(currentTitle) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Rename Chat") },
        text = {
            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            Button(
                onClick = { onSave(title.trim()) },
                enabled = title.isNotBlank(),
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
    )
}
