package com.reet.ai

import android.app.Application
import com.reet.ai.ai.AudioTranscriber
import com.reet.ai.ai.ChatEngine
import com.reet.ai.ai.ImageGenerator
import com.reet.ai.ai.WebSearchClient
import com.reet.ai.data.AssistantRepository
import com.reet.ai.data.ChatRepository
import com.reet.ai.data.LibraryRepository
import com.reet.ai.data.ProjectRepository
import com.reet.ai.data.ProviderRepository
import com.reet.ai.data.ReetDatabase
import com.reet.ai.data.UsageRepository
import com.reet.ai.security.SecretsStore
import com.reet.ai.settings.SettingsRepository
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader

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
    lateinit var searchClient: WebSearchClient
        private set
    lateinit var audioTranscriber: AudioTranscriber
        private set
    lateinit var chatEngine: ChatEngine
        private set
    lateinit var imageGenerator: ImageGenerator
        private set

    override fun onCreate() {
        super.onCreate()
        database = ReetDatabase(this)
        secretsStore = SecretsStore(this)
        settingsRepository = SettingsRepository(this)
        providerRepository = ProviderRepository(database, secretsStore)
        chatRepository = ChatRepository(database)
        libraryRepository = LibraryRepository(database)
        assistantRepository = AssistantRepository(database)
        projectRepository = ProjectRepository(database)
        usageRepository = UsageRepository(database)
        searchClient = WebSearchClient(providerRepository)
        audioTranscriber = AudioTranscriber(providerRepository)
        chatEngine = ChatEngine(providerRepository, usageRepository, searchClient)
        imageGenerator = ImageGenerator(providerRepository)
        runCatching { PDFBoxResourceLoader.init(this) }
    }
}
