package com.reet.reetu2.monitor

/**
 * Process-wide bridge so existing pure-Kotlin modules (provider chain, voice engine,
 * repositories, services) can report diagnostics to [SystemGuardian] without holding
 * an Android [android.content.Context] or importing the app locator. When Guardian is
 * not started (JVM tests, previews) every call is a cheap no-op.
 */
data class GuardianLogRecord(
    val severity: GuardianSeverity,
    val component: GuardianComponent,
    val message: String,
    val throwable: Throwable? = null,
    val detail: String = "",
    val httpCode: Int? = null,
    val agent: String? = null,
    val provider: String? = null,
    val model: String? = null,
    val voiceEngine: String? = null,
    val stackTrace: String = "",
    val synchronous: Boolean = false,
)

object GuardianLog {
    @Volatile
    var sink: ((GuardianLogRecord) -> Unit)? = null

    private fun emit(record: GuardianLogRecord) {
        val current = sink ?: return
        // Diagnostics must never crash the feature that is reporting an error.
        runCatching { current(record) }
    }

    fun log(
        severity: GuardianSeverity,
        component: GuardianComponent,
        message: String,
        throwable: Throwable? = null,
        detail: String = "",
        httpCode: Int? = null,
        agent: String? = null,
        provider: String? = null,
        model: String? = null,
        voiceEngine: String? = null,
        stackTrace: String = "",
        synchronous: Boolean = false,
    ) = emit(
        GuardianLogRecord(
            severity = severity,
            component = component,
            message = message,
            throwable = throwable,
            detail = detail,
            httpCode = httpCode,
            agent = agent,
            provider = provider,
            model = model,
            voiceEngine = voiceEngine,
            stackTrace = stackTrace,
            synchronous = synchronous,
        ),
    )

    fun info(
        component: GuardianComponent,
        message: String,
        detail: String = "",
        agent: String? = null,
        provider: String? = null,
        model: String? = null,
        voiceEngine: String? = null,
    ) = log(
        GuardianSeverity.INFO, component, message, detail = detail, agent = agent,
        provider = provider, model = model, voiceEngine = voiceEngine,
    )

    fun warning(
        component: GuardianComponent,
        message: String,
        throwable: Throwable? = null,
        detail: String = "",
        httpCode: Int? = null,
        agent: String? = null,
        provider: String? = null,
        model: String? = null,
        voiceEngine: String? = null,
    ) = log(
        GuardianSeverity.WARNING, component, message, throwable = throwable, detail = detail,
        httpCode = httpCode, agent = agent, provider = provider, model = model, voiceEngine = voiceEngine,
    )

    fun error(
        component: GuardianComponent,
        message: String,
        throwable: Throwable? = null,
        detail: String = "",
        httpCode: Int? = null,
        agent: String? = null,
        provider: String? = null,
        model: String? = null,
        voiceEngine: String? = null,
        synchronous: Boolean = false,
    ) = log(
        GuardianSeverity.ERROR, component, message, throwable = throwable, detail = detail,
        httpCode = httpCode, agent = agent, provider = provider, model = model,
        voiceEngine = voiceEngine, synchronous = synchronous,
    )

    fun critical(
        component: GuardianComponent,
        message: String,
        throwable: Throwable? = null,
        detail: String = "",
        agent: String? = null,
        synchronous: Boolean = false,
    ) = log(
        GuardianSeverity.CRITICAL, component, message, throwable = throwable, detail = detail,
        agent = agent, synchronous = synchronous,
    )
}
