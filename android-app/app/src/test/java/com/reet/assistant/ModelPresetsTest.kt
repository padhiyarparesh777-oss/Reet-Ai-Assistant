package com.reet.assistant

import com.reet.assistant.engine.ModelPresets
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelPresetsTest {
    @Test
    fun offlinePresetsUseValidHttpsGgufUrls() {
        assertTrue(ModelPresets.OFFLINE_PRESETS.isNotEmpty())
        for (preset in ModelPresets.OFFLINE_PRESETS) {
            assertTrue(preset.downloadUrl.startsWith("https://"))
            assertTrue(preset.downloadUrl.endsWith(".gguf"))
            assertTrue(preset.fileName.endsWith(".gguf"))
        }
    }
}
