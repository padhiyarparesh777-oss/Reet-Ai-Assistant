package com.reet.assistant

import com.reet.assistant.engine.ImageMessageParser
import com.reet.assistant.engine.ImagePromptDetector
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ImageGenTest {
    @Test
    fun extractsEnglishHinglishAndSlashImaginePrompts() {
        assertEquals("neon lotus pond", ImagePromptDetector.extractImagePrompt("/imagine neon lotus pond"))
        assertEquals(
            "royal black sports car at night",
            ImagePromptDetector.extractImagePrompt("Generate an image of a royal black sports car at night"),
        )
        assertEquals(
            "sunset mountain wallpaper",
            ImagePromptDetector.extractImagePrompt("Create a wallpaper of sunset mountain wallpaper"),
        )
        assertEquals(
            "cute white kitten",
            ImagePromptDetector.extractImagePrompt("ek cute white kitten ki photo banao"),
        )
        assertEquals(
            "cyberpunk girl",
            ImagePromptDetector.extractImagePrompt("photo banao cyberpunk girl"),
        )
    }

    @Test
    fun ignoresCodingOrQuestionPrompts() {
        assertNull(ImagePromptDetector.extractImagePrompt("Python code likho image generate karne ka"))
        assertNull(ImagePromptDetector.extractImagePrompt("How to generate image using Kotlin API?"))
        assertNull(ImagePromptDetector.extractImagePrompt("Kya haal hai Reet?"))
    }

    @Test
    fun parsesFormattedImageTagFromMessageContent() {
        val tag = ImageMessageParser.formatTag("/data/user/0/app/files/generated_images/test.jpg", "sunset beach")
        val content = "$tag\nAapki image ready hai!"
        val parsed = ImageMessageParser.parse(content)
        assertEquals("/data/user/0/app/files/generated_images/test.jpg", parsed.imagePath)
        assertEquals("sunset beach", parsed.caption)
        assertEquals("Aapki image ready hai!", parsed.textWithoutTags)
        assertTrue(!parsed.textWithoutTags.contains("REET_IMAGE"))
    }
}
