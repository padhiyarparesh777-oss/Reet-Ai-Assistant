package com.reet.assistant.data

object TrainingExporter {
    fun escapeJson(text: String): String {
        val sb = StringBuilder(text.length + 16)
        for (ch in text) {
            when (ch) {
                '\\' -> sb.append("\\\\")
                '"' -> sb.append("\\\"")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> {
                    if (ch.code < 0x20) {
                        sb.append("\\u%04x".format(ch.code))
                    } else {
                        sb.append(ch)
                    }
                }
            }
        }
        return sb.toString()
    }

    fun buildTrainingJsonl(
        systemPrompt: String,
        examples: List<Pair<String, String>>,
    ): String {
        if (examples.isEmpty()) return ""
        val sysEscaped = escapeJson(systemPrompt.trim())
        return examples.joinToString("\n") { (user, assistant) ->
            val u = escapeJson(user.trim())
            val a = escapeJson(assistant.trim())
            """{"messages": [{"role": "system", "content": "$sysEscaped"}, {"role": "user", "content": "$u"}, {"role": "assistant", "content": "$a"}]}"""
        }
    }
}
