package com.reet.assistant

import com.reet.assistant.data.TrainingExporter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TrainingExporterTest {
    @Test
    fun exportsValidEscapedJsonlLines() {
        val jsonl = TrainingExporter.buildTrainingJsonl(
            systemPrompt = "You are Reet.",
            examples = listOf(
                "Line1\nLine2" to "Quote \"ok\" \\ slash",
                "Hi" to "Namaste!",
            ),
        )
        val lines = jsonl.lines()
        assertEquals(2, lines.size)
        assertTrue(lines[0].contains(""""role": "system""""))
        assertTrue(lines[0].contains("""Line1\nLine2"""))
        assertTrue(lines[0].contains("""Quote \"ok\" \\ slash"""))
    }
}
