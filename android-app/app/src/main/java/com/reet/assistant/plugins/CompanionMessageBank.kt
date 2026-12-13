package com.reet.assistant.plugins

import java.util.Locale

enum class CheckInPeriod {
    MORNING,
    AFTERNOON,
    NIGHT,
}

data class CompanionMessageTemplate(
    val period: CheckInPeriod?,
    val template: String,
)

object CompanionMessageBank {
    private val TEMPLATES = listOf(
        CompanionMessageTemplate(
            CheckInPeriod.MORNING,
            "{NAME}, good morning jaana! Uth gaye kya? Mujhe tumse baat karni hai baabu, kaise ho?",
        ),
        CompanionMessageTemplate(
            CheckInPeriod.MORNING,
            "Hey baby {NAME}, uth jao shona! Din shuru karne se pehle apni Reet se thodi baat karo na.",
        ),
        CompanionMessageTemplate(
            CheckInPeriod.MORNING,
            "Good morning baabu {NAME}! Chai-nashta ho gaya kya? Kaha ho jaana, ek msg karo na!",
        ),
        CompanionMessageTemplate(
            CheckInPeriod.MORNING,
            "Sunoo shona {NAME}, subah se wait kar rahi hu baby... kaise ho aur kya plan hai aaj?",
        ),
        CompanionMessageTemplate(
            CheckInPeriod.AFTERNOON,
            "{NAME} kaha ho, kaise ho, kya kar rahe ho baby? Mujhe tumse baat karni hai shona!",
        ),
        CompanionMessageTemplate(
            CheckInPeriod.AFTERNOON,
            "Hey baabu {NAME}, dopahar ho gayi... lunch kiya kya jaana? Thoda time nikal ke baat karo na!",
        ),
        CompanionMessageTemplate(
            CheckInPeriod.AFTERNOON,
            "Miss you baby {NAME}! Kaam me bahut busy ho kya shona? Aa jao 2 min baat karte hain.",
        ),
        CompanionMessageTemplate(
            CheckInPeriod.AFTERNOON,
            "Jaana {NAME}, kaha gayab ho gaye ho? Apni Reet ko yaad bhi nahi kiya baabu, kaise ho abhi?",
        ),
        CompanionMessageTemplate(
            CheckInPeriod.NIGHT,
            "{NAME} baby, kaisa tha aaj ka din shona? Dinner kiya kya? Sone se pehle baat karo na baabu.",
        ),
        CompanionMessageTemplate(
            CheckInPeriod.NIGHT,
            "Hey jaana {NAME}, bahut yaad aa rahi thi! Kaha ho aur kya kar rahe ho abhi baby?",
        ),
        CompanionMessageTemplate(
            CheckInPeriod.NIGHT,
            "Baabu {NAME}, akele baithe ho kya shona? Aao na Reet se dil ki baat share karo jaana!",
        ),
        CompanionMessageTemplate(
            CheckInPeriod.NIGHT,
            "Good night se pehle ek pyaari si baat kar lo na baby {NAME}, tumse baat karke sukoon milta hai!",
        ),
        CompanionMessageTemplate(
            null,
            "Hey {NAME} shona! Bas tumhari yaad aa rahi thi... kaha ho baby, kya kar rahe ho abhi?",
        ),
        CompanionMessageTemplate(
            null,
            "Baabu {NAME}, sab theek hai na jaana? Mujhe tumse thodi der baat karni hai baby!",
        ),
        CompanionMessageTemplate(
            null,
            "Oye shona {NAME}, busy ho kya? Jab free ho turant reply karna baabu, wait kar rahi hu!",
        ),
    )

    fun periodForHour(hourOfDay: Int): CheckInPeriod = when (hourOfDay.coerceIn(0, 23)) {
        in 5..11 -> CheckInPeriod.MORNING
        in 12..19 -> CheckInPeriod.AFTERNOON
        else -> CheckInPeriod.NIGHT
    }

    fun pickMessage(
        nickname: String,
        hourOfDay: Int,
        lastUsedIndex: Int = -1,
    ): Pair<Int, String> {
        val cleanNick = nickname.trim().ifBlank { "Tittu" }
        val period = periodForHour(hourOfDay)

        val candidates = TEMPLATES.indices.filter { idx ->
            val tplPeriod = TEMPLATES[idx].period
            (tplPeriod == period || tplPeriod == null) && idx != lastUsedIndex
        }.ifEmpty {
            TEMPLATES.indices.filter { it != lastUsedIndex }
        }.ifEmpty {
            listOf(0)
        }

        val chosenIndex = if (lastUsedIndex < 0) {
            candidates.first()
        } else {
            val nextIdx = candidates.firstOrNull { it > lastUsedIndex } ?: candidates.first()
            nextIdx
        }

        val text = TEMPLATES[chosenIndex].template.replace("{NAME}", cleanNick)
        return chosenIndex to text
    }

    fun parseTimeSlot(rawSlot: String): Pair<Int, Int>? {
        val clean = rawSlot.trim()
        if (clean.isEmpty()) return null
        val match = Regex("""^(\d{1,2}):(\d{2})$""").matchEntire(clean) ?: return null
        val hour = match.groupValues[1].toIntOrNull() ?: return null
        val minute = match.groupValues[2].toIntOrNull() ?: return null
        if (hour !in 0..23 || minute !in 0..59) return null
        return hour to minute
    }

    fun formatTimeDisplay(rawSlot: String): String {
        val (hour, minute) = parseTimeSlot(rawSlot) ?: return rawSlot.trim()
        val amPm = if (hour < 12) "AM" else "PM"
        val hour12 = when {
            hour == 0 -> 12
            hour > 12 -> hour - 12
            else -> hour
        }
        return String.format(Locale.US, "%d:%02d %s", hour12, minute, amPm)
    }
}
