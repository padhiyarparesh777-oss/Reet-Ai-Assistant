package com.reet.reetu2.monitor

import android.app.ActivityManager
import android.app.Application
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.os.Debug
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.Process
import android.os.SystemClock
import com.reet.reetu2.BuildConfig
import com.reet.reetu2.ai.ChatRequest
import com.reet.reetu2.ai.ChatTurn
import com.reet.reetu2.ai.ProviderChain
import com.reet.reetu2.ai.ProviderCooldownTracker
import com.reet.reetu2.ai.ProviderFactory
import com.reet.reetu2.core.ProviderType
import com.reet.reetu2.data.ProviderRepository
import com.reet.reetu2.data.ReetDatabase
import com.reet.reetu2.phone.ReetForegroundBus
import com.reet.reetu2.settings.SettingsRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.ThreadFactory
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

/**
 * Reet System Guardian: autonomous real-time diagnostic monitor and AI bug hunter.
 *
 * - Captures structured app-level events from every subsystem via [GuardianLog] hooks.
 * - Persists events and the AI-analyzed bug notebook in dedicated SQLite tables.
 * - Samples real runtime metrics (memory, CPU where available, battery, network, uptime).
 * - Watches the main thread for ANR/freeze indicators and uncaught crashes.
 * - Batches error events to an existing FREE LLM with retry/backoff, dedupe and
 *   recursion protection. Strictly read-only: never records audio, chat bodies,
 *   passwords, OTPs, API keys or auth tokens.
 */
class SystemGuardian(
    private val app: Application,
    database: ReetDatabase,
    private val providerRepository: ProviderRepository,
    private val settingsRepository: SettingsRepository,
) {
    private val store = GuardianStore(database)
    private val settingsStore = GuardianSettingsStore(app)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val _events = MutableStateFlow<List<GuardianEvent>>(emptyList())
    val events: StateFlow<List<GuardianEvent>> = _events.asStateFlow()

    private val _bugs = MutableStateFlow<List<GuardianBug>>(emptyList())
    val bugs: StateFlow<List<GuardianBug>> = _bugs.asStateFlow()

    private val _stats = MutableStateFlow(GuardianStats())
    val stats: StateFlow<GuardianStats> = _stats.asStateFlow()

    private val _config = MutableStateFlow(settingsStore.load())
    val config: StateFlow<GuardianConfig> = _config.asStateFlow()

    private val _metrics = MutableStateFlow(GuardianMetrics())
    val metrics: StateFlow<GuardianMetrics> = _metrics.asStateFlow()

    private val runtime = AtomicReference(GuardianRuntimeState())
    private val monitorCallDepth = AtomicInteger(0)
    private val dedupe = GuardianPolicy.DedupeTracker()
    private val analysisMutex = Mutex()
    private val refreshMutex = Mutex()
    private val analysisWake = Channel<Unit>(Channel.CONFLATED)
    private val analysisCooldown = ProviderCooldownTracker()

    private val recentLines = ArrayDeque<String>()
    private val recentLock = Any()

    private val writeExecutor = ThreadPoolExecutor(
        1,
        1,
        0L,
        TimeUnit.MILLISECONDS,
        LinkedBlockingQueue(512),
        object : ThreadFactory {
            override fun newThread(r: Runnable): Thread =
                Thread(r, "reet-guardian-writer").apply { isDaemon = true }
        },
        ThreadPoolExecutor.DiscardOldestPolicy(),
    )

    private val mainHandler = Handler(Looper.getMainLooper())
    private val watchdogScheduler: ScheduledExecutorService = Executors.newSingleThreadScheduledExecutor(
        object : ThreadFactory {
            override fun newThread(r: Runnable): Thread =
                Thread(r, "reet-guardian-watchdog").apply { isDaemon = true }
        },
    )
    private val watchdogLock = Any()
    private var watchdogProbeSeq = 0L
    private var watchdogPendingSeq = 0L
    private var watchdogPostedAtUptime = 0L
    private var watchdogLastTickUptime = 0L
    private var watchdogStallLogged = false
    private var started = false
    private var crashHandlerInstalled = false
    private var lastCpuPercent: Float? = null
    private var prevCpuTotal = 0L
    private var prevCpuIdle = 0L
    private var lastNetworkLabel = ""
    private var lastMemoryWarnAt = 0L
    private var lastBatteryWarnAt = 0L
    private var lastNetworkWarnAt = 0L

    fun start() {
        if (started) return
        started = true
        GuardianLog.sink = { record -> runCatching { logRecord(record) } }
        installCrashHandler()
        scope.launch(Dispatchers.IO) {
            val cleaned = runCatching { store.purgeLegacySelfWatchdogAnr() }.getOrDefault(0)
            if (cleaned > 0) {
                logRecord(
                    GuardianLogRecord(
                        severity = GuardianSeverity.INFO,
                        component = GuardianComponent.MONITOR,
                        message = "Cleared $cleaned legacy watchdog false-positive ANR entries",
                        detail = "Old background-freeze reports captured after the main thread resumed and only showed the watchdog frame; replaced by foreground probe + in-stall stack capture.",
                    ),
                )
            }
            scheduleRefresh()
        }
        runCatching {
            watchdogScheduler.scheduleWithFixedDelay(
                { runCatching { watchdogTick() } },
                GuardianPolicy.WATCHDOG_INTERVAL_MS,
                GuardianPolicy.WATCHDOG_INTERVAL_MS,
                TimeUnit.MILLISECONDS,
            )
        }
        scope.launch { sampleMetricsAndRefresh() }
        scope.launch { monitorLoop() }
        scope.launch { analysisLoop() }
        logRecord(
            GuardianLogRecord(
                severity = GuardianSeverity.INFO,
                component = GuardianComponent.MONITOR,
                message = "Reet System Guardian active",
                detail = "Read-only diagnostics monitor started (monitor ${_config.value.monitorIntervalMs / 1000}s, AI analysis ${_config.value.analysisIntervalMs / 1000}s).",
            ),
        )
    }

    fun stop() {
        started = false
        synchronized(watchdogLock) {
            watchdogPendingSeq = 0L
            watchdogLastTickUptime = 0L
            watchdogStallLogged = false
        }
        runCatching { mainHandler.removeCallbacksAndMessages(null) }
        runCatching { watchdogScheduler.shutdownNow() }
        scope.cancel()
    }

    /**
     * Background-thread probe: posts a tiny task to the main Looper and measures how long
     * the main thread takes to run it. Only active while the Activity is visible and the
     * screen is unlocked/interactive, so OS background freezing/Doze never produces a
     * false ANR. If the probe is still pending past the threshold, the main-thread stack
     * is captured from this watchdog thread *while it is actually blocked*.
     */
    private fun watchdogTick() {
        if (!started) return
        if (!isMainThreadStallContext()) {
            synchronized(watchdogLock) {
                watchdogPendingSeq = 0L
                watchdogLastTickUptime = 0L
                watchdogStallLogged = false
            }
            return
        }
        val now = SystemClock.uptimeMillis()
        val stallLag: Long? = synchronized(watchdogLock) {
            val prevTick = watchdogLastTickUptime
            watchdogLastTickUptime = now
            if (prevTick > 0L && GuardianPolicy.isSchedulerSuspendedGap(now - prevTick)) {
                watchdogPendingSeq = 0L
                watchdogStallLogged = false
                return@synchronized null
            }
            if (watchdogPendingSeq == 0L) {
                val seq = ++watchdogProbeSeq
                watchdogPendingSeq = seq
                watchdogPostedAtUptime = now
                watchdogStallLogged = false
                mainHandler.post {
                    synchronized(watchdogLock) {
                        if (watchdogPendingSeq == seq) {
                            watchdogPendingSeq = 0L
                            watchdogStallLogged = false
                        }
                    }
                }
                null
            } else {
                val lag = GuardianPolicy.mainThreadStallLagMs(now, watchdogPostedAtUptime)
                if (!watchdogStallLogged && GuardianPolicy.isMainThreadStall(lag)) {
                    watchdogStallLogged = true
                    lag
                } else {
                    null
                }
            }
        }
        val lag = stallLag ?: return
        val mainStack = runCatching {
            Looper.getMainLooper().thread.stackTrace.joinToString("\n") { "at $it" }
        }.getOrDefault("")
        logRecord(
            GuardianLogRecord(
                severity = GuardianSeverity.ERROR,
                component = GuardianComponent.ANR,
                message = "UI thread unresponsive for ${lag} ms",
                detail = "Foreground main thread did not respond to a watchdog probe for ${GuardianPolicy.formatDuration(lag)}; stack captured while blocked (screen interactive, app visible).",
                stackTrace = GuardianSanitizer.sanitizeText(mainStack, GuardianSanitizer.DEFAULT_MAX_STACK),
            ),
        )
    }

    private fun isMainThreadStallContext(): Boolean {
        if (Debug.isDebuggerConnected()) return false
        val power = app.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val keyguard = app.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        val screenInteractive = runCatching { power?.isInteractive == true }.getOrDefault(false)
        val deviceIdle = runCatching { power?.isDeviceIdleMode == true }.getOrDefault(false)
        val keyguardLocked = runCatching { keyguard?.isDeviceLocked == true }.getOrDefault(false)
        return GuardianPolicy.shouldReportMainThreadStall(
            activityForeground = ReetForegroundBus.isForeground.value,
            screenInteractive = screenInteractive,
            deviceIdle = deviceIdle,
            keyguardLocked = keyguardLocked,
        )
    }

    /** Updates which agent/provider/model/voice engine is currently in use. */
    fun updateRuntime(
        agent: String? = null,
        provider: String? = null,
        model: String? = null,
        voiceEngine: String? = null,
        voiceModel: String? = null,
    ) {
        runtime.updateAndGet { current ->
            current.copy(
                agent = agent ?: current.agent,
                provider = provider ?: current.provider,
                model = model ?: current.model,
                voiceEngine = voiceEngine ?: current.voiceEngine,
                voiceModel = voiceModel ?: current.voiceModel,
            )
        }
        scheduleRefresh()
    }

    /** True while Guardian itself is talking to an AI model (prevents recursive capture). */
    fun isMonitorAiCallActive(): Boolean = monitorCallDepth.get() > 0

    fun updateConfig(transform: (GuardianConfig) -> GuardianConfig) {
        val previous = _config.value
        val next = GuardianPolicy.clampConfig(transform(previous)).copy(updatedAt = System.currentTimeMillis())
        settingsStore.save(next)
        _config.value = next
        if (next.enabled && !next.paused && next.aiAnalysisEnabled &&
            (!previous.aiAnalysisEnabled || previous.paused || !previous.enabled || next.analysisIntervalMs != previous.analysisIntervalMs)
        ) {
            analysisWake.trySend(Unit)
        }
        scheduleRefresh()
    }

    fun setPaused(paused: Boolean) {
        if (_config.value.paused == paused) return
        if (paused) {
            // Persist a visible pause marker while logging is still active.
            logRecord(
                GuardianLogRecord(
                    severity = GuardianSeverity.INFO,
                    component = GuardianComponent.MONITOR,
                    message = "Monitoring paused",
                    synchronous = true,
                ),
            )
            updateConfig { it.copy(paused = true) }
        } else {
            updateConfig { it.copy(paused = false) }
            logRecord(
                GuardianLogRecord(
                    severity = GuardianSeverity.INFO,
                    component = GuardianComponent.MONITOR,
                    message = "Monitoring resumed",
                    synchronous = true,
                ),
            )
        }
    }

    fun clearLogs() {
        writeExecutor.execute {
            runCatching {
                store.clearAll()
                dedupe.clear()
                synchronized(recentLock) { recentLines.clear() }
            }
            logRecord(
                GuardianLogRecord(
                    severity = GuardianSeverity.INFO,
                    component = GuardianComponent.MONITOR,
                    message = "Diagnostic logs cleared",
                    synchronous = true,
                ),
            )
            scheduleRefresh()
        }
    }

    fun setBugStatus(id: Long, status: GuardianBugStatus) {
        writeExecutor.execute {
            runCatching { store.updateBugStatus(id, status, System.currentTimeMillis()) }
            logRecord(
                GuardianLogRecord(
                    severity = GuardianSeverity.INFO,
                    component = GuardianComponent.MONITOR,
                    message = "Bug #$id marked ${status.label}",
                    synchronous = true,
                ),
            )
            scheduleRefresh()
        }
    }

    fun deleteBug(id: Long) {
        writeExecutor.execute {
            runCatching { store.deleteBug(id) }
            logRecord(
                GuardianLogRecord(
                    severity = GuardianSeverity.INFO,
                    component = GuardianComponent.MONITOR,
                    message = "Bug #$id removed from notebook",
                    synchronous = true,
                ),
            )
            scheduleRefresh()
        }
    }

    /** Manual refresh from the dashboard: resamples real metrics and reloads logs. */
    fun refreshNow() {
        scope.launch { sampleMetricsAndRefresh() }
    }

    private fun scheduleRefresh() {
        scope.launch(Dispatchers.IO) { runCatching { refreshSnapshotNow() } }
    }

    private suspend fun refreshSnapshotNow() {
        refreshMutex.withLock {
            val config = _config.value
            val loadedEvents = runCatching { store.eventsNewestFirst(config.maxStoredEvents) }.getOrNull()
            val loadedBugs = runCatching { store.bugsNewestFirst() }.getOrNull()
            val loadedStats = runCatching { store.stats() }.getOrNull()
            if (loadedEvents != null) _events.value = loadedEvents
            if (loadedBugs != null) _bugs.value = loadedBugs
            if (loadedStats != null) _stats.value = loadedStats
        }
    }

    private suspend fun sampleMetricsAndRefresh() {
        val sampled = runCatching { sampleMetrics() }.getOrNull()
        if (sampled != null) {
            _metrics.value = sampled
            evaluateMetricAnomalies(sampled)
        }
        runCatching { refreshSnapshotNow() }
    }

    private fun monitorLoop() {
        scope.launch {
            while (isActive) {
                val cfg = _config.value
                val interval = cfg.monitorIntervalMs.coerceAtLeast(GuardianPolicy.MIN_MONITOR_INTERVAL_MS)
                delay(interval)
                if (cfg.paused || !cfg.enabled) continue
                runCatching {
                    sampleMetricsAndRefresh()
                    val now = System.currentTimeMillis()
                    runCatching {
                        store.prune(now, _config.value.retentionDays, _config.value.maxStoredEvents)
                    }
                }
            }
        }
    }

    private suspend fun analysisLoop() {
        while (scope.isActive) {
            try {
                val cfg = _config.value
                if (cfg.enabled && !cfg.paused && cfg.aiAnalysisEnabled) {
                    runAnalysisBatch()
                }
                val waitMs = _config.value.analysisIntervalMs.coerceAtLeast(1_000L)
                withTimeoutOrNull(waitMs) { analysisWake.receive() }
            } catch (c: CancellationException) {
                throw c
            } catch (_: Throwable) {
                // Guardian must never crash the app; back off and retry.
                runCatching { delay(10_000L) }
            }
        }
    }

    private suspend fun runAnalysisBatch() {
        analysisMutex.withLock {
            val cfg = _config.value
            if (!cfg.enabled || cfg.paused || !cfg.aiAnalysisEnabled) return
            val net = currentNetworkLabel()
            if (net == "Offline" || net == "Unavailable") return
            val now = System.currentTimeMillis()
            val batch = runCatching {
                store.pendingAnalysisEvents(now, GuardianPolicy.ANALYSIS_BATCH_SIZE)
            }.getOrNull().orEmpty()
            if (batch.isEmpty()) return

            val userPrompt = GuardianAnalysisParser.buildUserPrompt(batch)
            val call = callFreeMonitoringModel(
                systemPrompt = GuardianAnalysisParser.buildSystemPrompt(),
                userPrompt = userPrompt,
            )
            if (!call.ok || call.text.isBlank()) {
                val reason = call.error.ifBlank { "No response from free monitoring model" }
                batch.forEach { markAnalysisFailure(it, now, reason) }
                logRecord(
                    GuardianLogRecord(
                        severity = GuardianSeverity.WARNING,
                        component = GuardianComponent.MONITOR,
                        message = "AI bug analysis unavailable (will retry)",
                        detail = "Free monitoring model call failed for ${batch.size} error(s): " +
                            GuardianSanitizer.sanitizeText(reason, 400),
                    ),
                )
                runCatching { refreshSnapshotNow() }
                return
            }

            val parsed = GuardianAnalysisParser.parseResponse(call.text, batch)
            val byId = batch.associateBy { it.errorId }
            var updated = 0
            parsed.findings.forEach { (errorId, finding) ->
                val event = byId[errorId] ?: return@forEach
                val bug = GuardianAnalysisParser.toBug(
                    event = event,
                    finding = finding,
                    modelLabel = call.modelLabel,
                    nowMs = now,
                )
                runCatching {
                    store.upsertBug(bug)
                    store.updateEventAnalysis(
                        id = event.id,
                        state = GuardianAnalysisState.DONE,
                        attempts = event.analysisAttempts + 1,
                        nextAttemptAt = 0L,
                    )
                    updated += 1
                }
            }
            if (updated > 0) {
                settingsStore.setLastMonitorModel(call.modelLabel)
            }
            val missing = batch.filter { it.errorId !in parsed.findings.keys }
            val reason = parsed.parseError ?: "AI response omitted this error_id"
            missing.forEach { markAnalysisFailure(it, now, reason) }
            if (updated == 0) {
                logRecord(
                    GuardianLogRecord(
                        severity = GuardianSeverity.WARNING,
                        component = GuardianComponent.MONITOR,
                        message = "AI bug analysis returned unusable data (will retry)",
                        detail = GuardianSanitizer.sanitizeText(reason, 400),
                    ),
                )
            }
            runCatching { refreshSnapshotNow() }
        }
    }

    private fun markAnalysisFailure(event: GuardianEvent, now: Long, reason: String) {
        val attempts = event.analysisAttempts + 1
        val nextAttemptAt = GuardianPolicy.nextAnalysisAttemptAt(now, attempts)
        val state = if (nextAttemptAt == null) {
            GuardianAnalysisState.FAILED
        } else {
            GuardianAnalysisState.PENDING
        }
        runCatching {
            store.updateEventAnalysis(event.id, state, attempts, nextAttemptAt ?: 0L)
        }
        if (state == GuardianAnalysisState.FAILED) {
            logRecord(
                GuardianLogRecord(
                    severity = GuardianSeverity.INFO,
                    component = GuardianComponent.MONITOR,
                    message = "AI analysis skipped after $attempts failed attempts",
                    detail = "Error ${event.errorId}: ${GuardianSanitizer.sanitizeText(reason, 300)}",
                ),
            )
        }
    }

    private data class AnalysisCall(
        val ok: Boolean,
        val text: String,
        val error: String,
        val modelLabel: String = "",
    )

    private suspend fun callFreeMonitoringModel(
        systemPrompt: String,
        userPrompt: String,
    ): AnalysisCall {
        val freeTypes = setOf(
            ProviderType.FREE,
            ProviderType.FREELLMAPI,
            ProviderType.GROQ,
            ProviderType.GEMINI,
            ProviderType.OPENROUTER,
        )
        val candidates = runCatching {
            val settings = settingsRepository.current()
            val configs = providerRepository.list()
            val proxy = com.reet.reetu2.ai.ProxyConfig(enabled = false, url = "", token = "")
            val safeSettings = settings.copy(proxyEnabled = false)
            ProviderChain.buildCandidates(
                configs = configs,
                settings = safeSettings,
                proxy = proxy,
                apiKeyFor = { providerRepository.apiKey(it) },
                presetGroqKey = BuildConfig.PRESET_GROQ_KEY,
                presetGeminiKey = BuildConfig.PRESET_GEMINI_KEY,
                presetOpenRouterKey = BuildConfig.PRESET_OPENROUTER_KEY,
            )
                .filter {
                    !it.useProxy &&
                        it.config.type in freeTypes &&
                        (it.config.type != ProviderType.OPENROUTER ||
                            it.model.id.trim().endsWith(":free", ignoreCase = true))
                }
                .sortedBy {
                    when (it.config.type) {
                        ProviderType.FREELLMAPI -> 0
                        ProviderType.GROQ -> 1
                        ProviderType.GEMINI -> 2
                        ProviderType.OPENROUTER -> 3
                        ProviderType.FREE -> 4
                        else -> 5
                    }
                }
        }.getOrElse { emptyList() }
        if (candidates.isEmpty()) {
            return AnalysisCall(false, "", "No free AI provider/model configured", "")
        }
        monitorCallDepth.incrementAndGet()
        return try {
            val result = withTimeoutOrNull(75_000L) {
                ProviderChain.execute(
                    candidates = candidates,
                    requestFor = { candidate ->
                        ChatRequest(
                            model = candidate.model.id,
                            systemPrompt = systemPrompt,
                            turns = listOf(ChatTurn(role = "user", text = userPrompt)),
                            temperature = 0.1,
                            maxTokens = 1_400,
                            tools = emptyList(),
                        )
                    },
                    providerFor = { candidate ->
                        ProviderFactory.create(
                            candidate.config,
                            candidate.apiKey,
                            com.reet.reetu2.ai.ProxyConfig(enabled = false, url = "", token = ""),
                        )
                    },
                    onDelta = {},
                    fastFailover = true,
                    cooldownTracker = analysisCooldown,
                )
            }
            if (result == null) {
                AnalysisCall(false, "", "Free monitoring model timed out", "")
            } else if (result.ok) {
                AnalysisCall(true, result.text, "", result.modelLabel)
            } else {
                AnalysisCall(false, "", result.error.ifBlank { "Free monitoring model failed" }, "")
            }
        } catch (c: CancellationException) {
            throw c
        } catch (t: Throwable) {
            AnalysisCall(false, "", t.message ?: "Free monitoring model error", "")
        } finally {
            monitorCallDepth.decrementAndGet()
        }
    }

    // -- event capture -----------------------------------------------------

    private fun logRecord(record: GuardianLogRecord) {
        val cfg = _config.value
        if (!cfg.enabled || cfg.paused) return
        if (monitorCallDepth.get() > 0 && record.component != GuardianComponent.CRASH) return
        val now = System.currentTimeMillis()
        val currentRuntime = runtime.get()

        val message = GuardianSanitizer.sanitizeText(record.message.ifBlank {
            record.throwable?.message ?: record.throwable?.javaClass?.simpleName ?: "Unknown error"
        }, GuardianSanitizer.DEFAULT_MAX_MESSAGE)
        val detail = GuardianSanitizer.sanitizeText(record.detail, GuardianSanitizer.DEFAULT_MAX_DETAIL)
        val exceptionType = GuardianSanitizer.exceptionTypeOf(record.throwable)
        val stack = if (record.stackTrace.isNotBlank()) {
            GuardianSanitizer.sanitizeText(record.stackTrace, GuardianSanitizer.DEFAULT_MAX_STACK)
        } else {
            GuardianSanitizer.stackTraceOf(record.throwable)
        }
        val agent = record.agent?.takeIf { it.isNotBlank() } ?: currentRuntime.agent
        val component = GuardianSanitizer.shortComponentLabel(record.component, agent)
        val provider = record.provider?.takeIf { it.isNotBlank() } ?: currentRuntime.provider
        val model = record.model?.takeIf { it.isNotBlank() } ?: currentRuntime.model
        val voiceEngine = record.voiceEngine?.takeIf { it.isNotBlank() } ?: currentRuntime.voiceEngine
        val httpCode = record.httpCode ?: GuardianSanitizer.extractHttpCode("$message $detail")
        val fingerprint = GuardianSanitizer.fingerprint(component, message, exceptionType)

        val decision = dedupe.check(fingerprint, now)
        if (!decision.emit) {
            writeExecutor.execute {
                runCatching { store.bumpLatestByFingerprint(fingerprint, now) }
                scheduleRefresh()
            }
            return
        }

        val recent = synchronized(recentLock) { recentLines.joinToString("\n") }
        val analysisState = if (record.severity.isErrorOrCritical && cfg.aiAnalysisEnabled) {
            GuardianAnalysisState.PENDING
        } else {
            GuardianAnalysisState.NONE
        }
        val event = GuardianEvent(
            errorId = GuardianSanitizer.errorId(now, fingerprint),
            timestamp = now,
            lastSeen = now,
            severity = record.severity,
            component = component,
            message = message,
            detail = detail,
            exceptionType = exceptionType,
            stackTrace = stack,
            appVersion = BuildConfig.VERSION_NAME,
            androidVersion = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
            deviceModel = "${Build.MANUFACTURER} ${Build.MODEL}".trim(),
            agent = agent,
            provider = provider,
            model = model,
            voiceEngine = voiceEngine,
            httpCode = httpCode,
            threadName = Thread.currentThread().name,
            fingerprint = fingerprint,
            recentEvents = recent,
            analysisState = analysisState,
        )
        val line = "[${GuardianReportFormatter.formatLineTime(now)}] ${record.severity.label} ${component.label}: $message"
        synchronized(recentLock) {
            recentLines.addLast(line)
            while (recentLines.size > GuardianPolicy.RECENT_CONTEXT_EVENTS) recentLines.removeFirst()
        }

        val persist = Runnable {
            runCatching { store.insertEvent(event) }
            if (analysisState == GuardianAnalysisState.PENDING) {
                analysisWake.trySend(Unit)
            }
            scheduleRefresh()
        }
        if (record.synchronous) {
            runCatching { persist.run() }
        } else {
            writeExecutor.execute(persist)
        }
    }

    private fun installCrashHandler() {
        if (crashHandlerInstalled) return
        crashHandlerInstalled = true
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching {
                logRecord(
                    GuardianLogRecord(
                        severity = GuardianSeverity.CRITICAL,
                        component = GuardianComponent.CRASH,
                        message = throwable.message?.takeIf { it.isNotBlank() }
                            ?: "Uncaught ${throwable.javaClass.simpleName}",
                        throwable = throwable,
                        detail = "Uncaught exception on thread ${thread.name}",
                        synchronous = true,
                    ),
                )
            }
            if (previous != null && previous !== Thread.getDefaultUncaughtExceptionHandler()) {
                previous.uncaughtException(thread, throwable)
            } else {
                runCatching { Process.killProcess(Process.myPid()) }
                runCatching { Runtime.getRuntime().exit(10) }
            }
        }
    }

    // -- metrics -----------------------------------------------------------

    private fun sampleMetrics(): GuardianMetrics {
        val config = _config.value
        val currentRuntime = runtime.get()
        val activityManager = app.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memoryInfo = ActivityManager.MemoryInfo()
        activityManager?.getMemoryInfo(memoryInfo)
        val totalRam = memoryInfo.totalMem
        val usedRam = (memoryInfo.totalMem - memoryInfo.availMem).coerceAtLeast(0L)

        val pssBytes = runCatching {
            val memoryInfo = Debug.MemoryInfo()
            Debug.getMemoryInfo(memoryInfo)
            memoryInfo.totalPss.toLong() * 1024L
        }.getOrNull()?.takeIf { it > 0L } ?: run {
            val rt = Runtime.getRuntime()
            (rt.totalMemory() - rt.freeMemory()).coerceAtLeast(0L)
        }

        val batteryManager = app.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
        val batteryPct = runCatching {
            batteryManager?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)?.takeIf { it in 0..100 }
        }.getOrNull()
        val batteryCharging = runCatching { batteryManager?.isCharging }.getOrNull()

        val network = currentNetworkLabel()
        val cpu = sampleCpuPercent()
        val processStart = runCatching { Process.getStartUptimeMillis() }.getOrNull() ?: 0L
        val uptime = if (processStart > 0L) {
            (SystemClock.elapsedRealtime() - processStart).coerceAtLeast(0L)
        } else {
            SystemClock.elapsedRealtime()
        }

        val monitorStatus = when {
            !config.enabled -> "DISABLED"
            config.paused -> "PAUSED"
            else -> "ACTIVE"
        }
        val modelLabel = settingsStore.lastMonitorModel().takeIf { it.isNotBlank() }
            ?: "Auto (free models)"
        return GuardianMetrics(
            timestamp = System.currentTimeMillis(),
            uptimeMs = uptime,
            appVersion = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
            androidVersion = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
            deviceModel = "${Build.MANUFACTURER} ${Build.MODEL}".trim(),
            deviceRamTotalBytes = totalRam,
            deviceRamUsedBytes = usedRam,
            appMemoryBytes = pssBytes,
            cpuPercent = cpu,
            batteryPercent = batteryPct,
            batteryCharging = batteryCharging,
            networkLabel = network,
            activeAgent = currentRuntime.agent,
            voiceEngine = listOf(currentRuntime.voiceEngine.ifBlank { "Gemini Live" }, currentRuntime.voiceModel)
                .filter { it.isNotBlank() }
                .joinToString(" · "),
            monitorModelLabel = modelLabel,
            monitorStatus = monitorStatus,
            lastProviderModel = currentRuntime.providerModelLabel,
        )
    }

    private fun sampleCpuPercent(): Float? {
        return runCatching {
            val line = File("/proc/stat").bufferedReader().use { it.readLine() } ?: return@runCatching lastCpuPercent
            val parts = line.trim().split(Regex("\\s+")).drop(1).mapNotNull { it.toLongOrNull() }
            if (parts.size < 4) return@runCatching lastCpuPercent
            val idle = parts[3] + (parts.getOrNull(4) ?: 0L)
            val total = parts.take(8).sum()
            if (prevCpuTotal > 0L && total > prevCpuTotal) {
                val deltaTotal = total - prevCpuTotal
                val deltaIdle = idle - prevCpuIdle
                if (deltaTotal > 0L) {
                    lastCpuPercent = ((deltaTotal - deltaIdle).toFloat() / deltaTotal.toFloat() * 100f)
                        .coerceIn(0f, 100f)
                }
            }
            prevCpuTotal = total
            prevCpuIdle = idle
            lastCpuPercent
        }.getOrNull()
    }

    private fun currentNetworkLabel(): String {
        return runCatching {
            val cm = app.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return@runCatching "Unavailable"
            val network = cm.activeNetwork ?: return@runCatching "Offline"
            val caps = cm.getNetworkCapabilities(network) ?: return@runCatching "Offline"
            if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) return@runCatching "Offline"
            val base = when {
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Cellular"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> "VPN"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_BLUETOOTH) -> "Bluetooth"
                else -> "Connected"
            }
            val validated = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
            if (validated) base else "$base (unvalidated)"
        }.getOrDefault("Unavailable")
    }

    private fun evaluateMetricAnomalies(metrics: GuardianMetrics) {
        val now = System.currentTimeMillis()
        if (lastNetworkLabel.isNotEmpty() && metrics.networkLabel != lastNetworkLabel) {
            val wasOffline = lastNetworkLabel == "Offline" || lastNetworkLabel == "Unavailable"
            val nowOnline = metrics.networkLabel != "Offline" && metrics.networkLabel != "Unavailable"
            if (wasOffline && nowOnline) {
                analysisWake.trySend(Unit)
            }
            if (now - lastNetworkWarnAt > 15_000L) {
                lastNetworkWarnAt = now
                logRecord(
                    GuardianLogRecord(
                        severity = GuardianSeverity.INFO,
                        component = GuardianComponent.NETWORK,
                        message = "Network changed: ${metrics.networkLabel}",
                        detail = "Previous: $lastNetworkLabel",
                    ),
                )
            }
        }
        lastNetworkLabel = metrics.networkLabel

        val memoryWarnDue = now - lastMemoryWarnAt > 5 * 60_000L
        if (memoryWarnDue && metrics.deviceRamTotalBytes > 0L) {
            val appRatio = metrics.appMemoryBytes.toDouble() / metrics.deviceRamTotalBytes.toDouble()
            val lowAvailable = metrics.deviceRamUsedBytes >= (metrics.deviceRamTotalBytes * 0.93).toLong()
            if (lowAvailable || appRatio >= 0.40) {
                lastMemoryWarnAt = now
                val message = if (lowAvailable) {
                    "Device memory running low (${GuardianPolicy.formatBytes(metrics.deviceRamUsedBytes)} / ${GuardianPolicy.formatBytes(metrics.deviceRamTotalBytes)} used)"
                } else {
                    "Reetu app memory usage is high (${GuardianPolicy.formatBytes(metrics.appMemoryBytes)})"
                }
                logRecord(
                    GuardianLogRecord(
                        severity = GuardianSeverity.WARNING,
                        component = GuardianComponent.MEMORY,
                        message = message,
                        detail = "App PSS ${GuardianPolicy.formatBytes(metrics.appMemoryBytes)}; available ${GuardianPolicy.formatBytes((metrics.deviceRamTotalBytes - metrics.deviceRamUsedBytes).coerceAtLeast(0L))}.",
                    ),
                )
            }
        }

        val batteryWarnDue = now - lastBatteryWarnAt > 10 * 60_000L
        val pct = metrics.batteryPercent
        if (batteryWarnDue && pct != null && pct <= 15 && metrics.batteryCharging != true) {
            lastBatteryWarnAt = now
            logRecord(
                GuardianLogRecord(
                    severity = GuardianSeverity.WARNING,
                    component = GuardianComponent.BATTERY,
                    message = "Battery low ($pct%) and not charging",
                    detail = "Guardian sampling and analysis stay lightweight; consider charging the device.",
                ),
            )
        }
    }
}
