package com.reet.reetu2

import android.app.Application
import com.reet.reetu2.ai.AudioTranscriber
import com.reet.reetu2.ai.ChatEngine
import com.reet.reetu2.ai.HostedFreeLlmApi
import com.reet.reetu2.ai.ImageGenerator
import com.reet.reetu2.ai.WebSearchClient
import com.reet.reetu2.cloud.CloudMemorySync
import com.reet.reetu2.data.AssistantRepository
import com.reet.reetu2.data.ChatRepository
import com.reet.reetu2.data.LibraryRepository
import com.reet.reetu2.data.MemoryRepository
import com.reet.reetu2.data.NotesRepository
import com.reet.reetu2.data.ProjectRepository
import com.reet.reetu2.data.ProviderRepository
import com.reet.reetu2.data.ReetDatabase
import com.reet.reetu2.data.ReminderRepository
import com.reet.reetu2.data.UsageRepository
import com.reet.reetu2.monitor.GuardianComponent
import com.reet.reetu2.monitor.GuardianLog
import com.reet.reetu2.monitor.SystemGuardian
import com.reet.reetu2.security.SecretsStore
import com.reet.reetu2.settings.SettingsRepository
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Application-level service locator: one instance of every repository. */
class ReetApp : Application() {

    lateinit var database: ReetDatabase
        private set
    lateinit var secretsStore: SecretsStore
        private set
    lateinit var settingsRepository: SettingsRepository
        private set
    lateinit var providerRepository: ProviderRepository
        private set
    lateinit var chatRepository: ChatRepository
        private set
    lateinit var libraryRepository: LibraryRepository
        private set
    lateinit var assistantRepository: AssistantRepository
        private set
    lateinit var projectRepository: ProjectRepository
        private set
    lateinit var usageRepository: UsageRepository
        private set
    lateinit var memoryRepository: MemoryRepository
        private set
    lateinit var notesRepository: NotesRepository
        private set
    lateinit var reminderRepository: ReminderRepository
        private set
    lateinit var cloudMemorySync: CloudMemorySync
        private set
    lateinit var searchClient: WebSearchClient
        private set
    lateinit var audioTranscriber: AudioTranscriber
        private set
    lateinit var chatEngine: ChatEngine
        private set
    lateinit var imageGenerator: ImageGenerator
        private set
    lateinit var guardian: SystemGuardian
        private set

    private val seedMutex = Mutex()

    override fun onCreate() {
        super.onCreate()
        database = ReetDatabase(this)
        secretsStore = SecretsStore(this)
        com.reet.reetu2.ai.GeminiKeyPool.attach(this)
        settingsRepository = SettingsRepository(this)
        providerRepository = ProviderRepository(database, secretsStore)
        chatRepository = ChatRepository(database)
        libraryRepository = LibraryRepository(database)
        assistantRepository = AssistantRepository(database)
        projectRepository = ProjectRepository(database)
        usageRepository = UsageRepository(database)
        memoryRepository = MemoryRepository(database)
        notesRepository = NotesRepository(database)
        reminderRepository = ReminderRepository(database)
        cloudMemorySync = CloudMemorySync(memoryRepository, secretsStore)
        searchClient = WebSearchClient(providerRepository)
        audioTranscriber = AudioTranscriber(providerRepository)
        chatEngine = ChatEngine(providerRepository, usageRepository, searchClient)
        imageGenerator = ImageGenerator(providerRepository)
        guardian = SystemGuardian(this, database, providerRepository, settingsRepository)
        guardian.start()
        GuardianLog.info(
            GuardianComponent.APP,
            "Reetu2.0 process started",
            detail = "Version ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) on Android ${android.os.Build.VERSION.RELEASE}",
        )
        runCatching { PDFBoxResourceLoader.init(this) }.onFailure {
            GuardianLog.warning(GuardianComponent.APP, "PDFBox resource init failed", it)
        }
        HostedFreeLlmApi.current()?.let { hosted ->
            Thread({ runCatching { HostedFreeLlmApi.warmUp(hosted) } }, "reet-hosted-warmup")
                .apply { isDaemon = true }
                .start()
        }
    }

    suspend fun ensureReetMemoriesSeeded() {
        seedMutex.withLock {
            val current = settingsRepository.current()
            if (!current.romanceMemoriesCleaned) {
                withContext(Dispatchers.IO) { memoryRepository.cleanupLegacyRomanceFacts() }
                settingsRepository.update {
                    it.copy(
                        romanceMemoriesCleaned = true,
                        reetBackstorySeeded = true,
                    )
                }
            }
        }
    }
}
