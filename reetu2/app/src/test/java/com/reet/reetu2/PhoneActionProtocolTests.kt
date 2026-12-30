package com.reet.reetu2

import com.reet.reetu2.ai.PhoneActionProtocol
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PhoneActionProtocolTests {

    @Test
    fun fastPathMatchesAtLeastFortyPositivesAcrossLanguages() {
        val positives: List<Pair<String, Pair<String, Map<String, String>>>> = listOf(
            // Apps (Hinglish, Devanagari, English)
            "WhatsApp kholo" to ("open_app" to mapOf("app" to "WhatsApp")),
            "YouTube चालू करो" to ("open_app" to mapOf("app" to "youtube")),
            "open Instagram" to ("open_app" to mapOf("app" to "Instagram")),
            "व्हाट्सएप खोलो" to ("open_app" to mapOf("app" to "whatsapp")),
            "Instagram band karo" to ("close_app" to mapOf("app" to "Instagram")),
            "ये ऐप बंद करो" to ("close_app" to mapOf("app" to "current")),
            "installed apps batao" to ("list_apps" to emptyMap()),
            "kaun kaun se apps hain" to ("list_apps" to emptyMap()),
            // Global nav & screen
            "back" to ("global_action" to mapOf("action" to "back")),
            "पीछे जाओ" to ("global_action" to mapOf("action" to "back")),
            "home jao" to ("global_action" to mapOf("action" to "home")),
            "recents kholo" to ("global_action" to mapOf("action" to "recents")),
            "notification dekho" to ("global_action" to mapOf("action" to "notifications")),
            "screenshot lo" to ("global_action" to mapOf("action" to "screenshot")),
            "screen pe kya hai" to ("read_screen" to emptyMap()),
            "स्क्रीन पढ़ो" to ("read_screen" to emptyMap()),
            // Tap, scroll, swipe, type (with quote stripping + quoted negative preservation)
            "Send pe tap karo" to ("tap_text" to mapOf("text" to "Send")),
            "niche scroll karo" to ("scroll" to mapOf("direction" to "down")),
            "upar scroll karo" to ("scroll" to mapOf("direction" to "up")),
            "next page swipe karo" to ("swipe" to mapOf("direction" to "left")),
            "send dabao" to ("press_send" to emptyMap()),
            "send karo" to ("press_send" to emptyMap()),
            "send it" to ("press_send" to emptyMap()),
            "likho kal milte hain aur send karo" to ("type_text" to mapOf("text" to "kal milte hain", "submit" to "true")),
            "type \"hello world\"" to ("type_text" to mapOf("text" to "hello world", "submit" to "false")),
            "type \"don't worry\"" to ("type_text" to mapOf("text" to "don't worry", "submit" to "false")),
            // Brightness (absolute + relative + Devanagari)
            "brightness 40% karo" to ("set_brightness" to mapOf("percent" to "40")),
            "ब्राइटनेस 40% करो" to ("set_brightness" to mapOf("percent" to "40")),
            "brightness aadha karo" to ("set_brightness" to mapOf("percent" to "50")),
            "brightness kam karo" to ("set_brightness" to mapOf("action" to "down")),
            "brightness badhao" to ("set_brightness" to mapOf("action" to "up")),
            // Volume
            "volume 30%" to ("set_volume" to mapOf("stream" to "media", "percent" to "30")),
            "aawaz badhao" to ("set_volume" to mapOf("action" to "up")),
            "mute karo" to ("set_volume" to mapOf("action" to "mute")),
            "alarm volume full" to ("set_volume" to mapOf("stream" to "alarm", "action" to "max")),
            // DND, Torch, Media, Lock
            "DND on karo" to ("set_dnd" to mapOf("enabled" to "true")),
            "do not disturb चालू करो" to ("set_dnd" to mapOf("enabled" to "true")),
            "do not disturb band karo" to ("set_dnd" to mapOf("enabled" to "false")),
            "torch jalao" to ("toggle_flashlight" to mapOf("enabled" to "true")),
            "torch chalao" to ("toggle_flashlight" to mapOf("enabled" to "true")),
            "टॉर्च जलाओ" to ("toggle_flashlight" to mapOf("enabled" to "true")),
            "टॉर्च बंद करो" to ("toggle_flashlight" to mapOf("enabled" to "false")),
            "pause karo" to ("media_control" to mapOf("command" to "pause")),
            "agla gaana" to ("media_control" to mapOf("command" to "next")),
            "फ़ोन लॉक करो" to ("lock_device" to emptyMap()),
            // New P1 settings & toggles
            "auto rotate band karo" to ("set_auto_rotate" to mapOf("enabled" to "false")),
            "auto-rotate on" to ("set_auto_rotate" to mapOf("enabled" to "true")),
            "screen timeout 30 second karo" to ("set_screen_timeout" to mapOf("seconds" to "30")),
            "screen 2 minute pe band ho" to ("set_screen_timeout" to mapOf("seconds" to "120")),
            "phone silent karo" to ("set_ringer_mode" to mapOf("mode" to "silent")),
            "vibrate mode karo" to ("set_ringer_mode" to mapOf("mode" to "vibrate")),
            "ringtone wapas chalu karo" to ("set_ringer_mode" to mapOf("mode" to "normal")),
            "Wi-Fi on karo" to ("quick_toggle" to mapOf("setting" to "wifi", "enabled" to "true")),
            "turn wifi on" to ("quick_toggle" to mapOf("setting" to "wifi", "enabled" to "true")),
            "wifi on kar do" to ("quick_toggle" to mapOf("setting" to "wifi", "enabled" to "true")),
            "Bluetooth band karo" to ("quick_toggle" to mapOf("setting" to "bluetooth", "enabled" to "false")),
            "mobile data off karo" to ("quick_toggle" to mapOf("setting" to "mobile_data", "enabled" to "false")),
            "airplane mode on" to ("quick_toggle" to mapOf("setting" to "airplane", "enabled" to "true")),
            "hotspot chalu karo" to ("quick_toggle" to mapOf("setting" to "hotspot", "enabled" to "true")),
            "location on karo" to ("quick_toggle" to mapOf("setting" to "location", "enabled" to "true")),
            // Settings panels
            "wifi settings kholo" to ("open_settings" to mapOf("panel" to "wifi")),
            "Bluetooth settings kholo" to ("open_settings" to mapOf("panel" to "bluetooth")),
            "open dnd" to ("open_settings" to mapOf("panel" to "dnd")),
            "notifications settings kholo" to ("open_settings" to mapOf("panel" to "notifications")),
            "open apps" to ("open_settings" to mapOf("panel" to "apps")),
            // Battery, status, clipboard
            "battery kitni hai" to ("get_battery" to emptyMap()),
            "kitni charge bachi hai" to ("get_battery" to emptyMap()),
            "बैटरी कितनी है" to ("get_battery" to emptyMap()),
            "phone status batao" to ("device_status" to emptyMap()),
            "clipboard me kya hai" to ("read_clipboard" to emptyMap()),
            // Alarm, timer, reminder
            "7 baje ka alarm lagao" to ("set_alarm" to mapOf("hour" to "7", "minute" to "0")),
            "सुबह 6:30 का अलार्म" to ("set_alarm" to mapOf("hour" to "6", "minute" to "30")),
            "saade 7 ka alarm lagao" to ("set_alarm" to mapOf("hour" to "7", "minute" to "30")),
            "paune 8 ka alarm lagao" to ("set_alarm" to mapOf("hour" to "7", "minute" to "45")),
            "do baje ka alarm lagao" to ("set_alarm" to mapOf("hour" to "2", "minute" to "0")),
            "10 minute ka timer lagao" to ("set_timer" to mapOf("seconds" to "600")),
            "do minute ka timer lagao" to ("set_timer" to mapOf("seconds" to "120")),
            "15 minute me yaad dilana chai" to ("set_reminder" to mapOf("title" to "chai", "delay_minutes" to "15")),
            "remind me at 5 to call mom" to ("set_reminder" to mapOf("title" to "call mom", "hour" to "5", "minute" to "0")),
            // Notes, memories, calls, Devanagari boundaries
            "note banao: doodh aur bread lana hai" to ("save_note" to mapOf("content" to "doodh aur bread lana hai")),
            "note banao: \"पेमेंट और मेसेज केवल कल\"" to ("save_note" to mapOf("content" to "पेमेंट और मेसेज केवल कल")),
            "yaad rakho mujhe subah 6 baje uthna hai" to ("remember_fact" to mapOf("fact" to "mujhe subah 6 baje uthna hai")),
            "yaad rakho \"मेरे दोस्त राहुल हैं\"" to ("remember_fact" to mapOf("fact" to "मेरे दोस्त राहुल हैं")),
            "remember that my office starts at 10" to ("remember_fact" to mapOf("fact" to "my office starts at 10")),
            "याद रखो मेरा birthday 5 मार्च है" to ("remember_fact" to mapOf("fact" to "मेरा birthday 5 मार्च है")),
            "tum kya yaad rakhti ho" to ("list_memories" to emptyMap()),
            "9876543210 pe call karo" to ("call_number" to mapOf("phone" to "9876543210")),
            "Rahul ko call karo" to ("call_number" to mapOf("name" to "Rahul")),
            "Mummy ko call kar do" to ("call_number" to mapOf("name" to "Mummy")),
            "Papa ko phone lagao" to ("call_number" to mapOf("name" to "Papa")),
            "Call lagao Aman ko" to ("call_number" to mapOf("name" to "Aman")),
            "Please call Neha" to ("call_number" to mapOf("name" to "Neha")),
            "राहुल को कॉल करो" to ("call_number" to mapOf("name" to "राहुल")),
            "मम्मी को कॉल कर दो" to ("call_number" to mapOf("name" to "मम्मी")),
            "મમ્મી ને કોલ કરો" to ("call_number" to mapOf("name" to "મમ્મી")),
            "dial 9876543210" to ("dial_number" to mapOf("phone" to "9876543210")),
            "dial Rahul" to ("dial_number" to mapOf("name" to "Rahul")),
        )

        assertTrue("Expected at least 40 positive cases", positives.size >= 40)

        positives.forEach { (phrase, expected) ->
            val call = PhoneActionProtocol.matchDirectCommand(phrase)
            assertNotNull("Expected fast-path match for: $phrase", call)
            assertEquals("Wrong tool for '$phrase'", expected.first, call!!.tool)
            expected.second.forEach { (k, v) ->
                assertEquals("Wrong arg '$k' for '$phrase'", v, call.args[k])
            }
        }
    }

    @Test
    fun fastPathRejectsQuestionsNegativeImperativesNumberCollisionsAndMultiStepNegatives() {
        val negatives = listOf(
            "YouTube kaise chalao?",
            "Reetu kaun ho",
            "Reet ka birthday kab hai?",
            "Reet kaha rehti hai batao",
            "Reetu mujhe kitna pyar karti hai?",
            "Reetly kaha rehti hai batao",
            "aaj ka mausam kaisa hai",
            "best laptop under 50k batao",
            "mera naam kya hai?",
            "kya tum Bluetooth on kar sakti ho?",
            "alarm kaise lagate hain",
            "battery kitna hai?",
            "hello Reetu",
            "kaise ho aap",
            "good morning",
            "thank you so much",
            "Settings kholo aur display me jao",
            "WhatsApp kholo aur Rahul ko hi bhejo",
            "torch on karo then brightness 50 karo",
            "wifi on karo fir chrome kholo",
            // Negative imperatives
            "7 baje ka alarm mat lagao",
            "don't set 10 minute timer",
            "type mat karo",
            "call mat karo Rahul",
            "open mat karo WhatsApp",
            "alarm na lagao",
            "do not open Instagram",
            "never call Rahul",
            "व्हाट्सएप मत खोलो",
            "कॉल नहीं करो राहुल को",
            // Number word collisions ("no" / "do")
            "volume no",
            "brightness no",
            "set timer no minutes",
            "brightness do",
            // Expanded question / non-command guards
            "should I set an alarm at 7",
            "my alarm at 7 didn't ring",
            "open source software batao",
            "start typing a poem",
            "type of phone",
            "click here to see meaning",
            "call me Ishmael",
            "koi gaana chalao",
            "is it going to rain",
            "would you open Instagram",
            "can you set alarm",
            "could you call Rahul",
            "open app",
        )

        assertTrue("Expected at least 15 negative cases", negatives.size >= 15)

        negatives.forEach { phrase ->
            val call = PhoneActionProtocol.matchDirectCommand(phrase)
            assertNull("Must NOT fast-path: '$phrase' (matched ${call?.tool})", call)
        }
    }

    @Test
    fun devanagariNormalizationDoesNotCorruptWholeWords() {
        val normalized = PhoneActionProtocol.normalizeCommandInput("मेरे दोस्त को पेमेंट और मेसेज केवल कल")
        assertTrue(normalized.contains("दोस्त"))
        assertTrue(normalized.contains("पेमेंट"))
        assertTrue(normalized.contains("मेसेज"))
        assertTrue(normalized.contains("केवल"))
    }

    @Test
    fun newPhoneIntegrationsMatchDirectCommandsAndValidateArgs() {
        assertEquals("play_music", PhoneActionProtocol.matchDirectCommand("Play Kesariya on music")?.tool)
        assertEquals("Kesariya", PhoneActionProtocol.matchDirectCommand("Play Kesariya on music")?.args?.get("query"))
        assertEquals("now_playing", PhoneActionProtocol.matchDirectCommand("now playing")?.tool)
        assertEquals("query_calendar", PhoneActionProtocol.matchDirectCommand("aaj ka schedule")?.tool)
        assertEquals("1", PhoneActionProtocol.matchDirectCommand("aaj ka schedule")?.args?.get("days"))
        assertEquals("query_calendar", PhoneActionProtocol.matchDirectCommand("calendar dikhao")?.tool)
        assertEquals("7", PhoneActionProtocol.matchDirectCommand("calendar dikhao")?.args?.get("days"))
        assertEquals("files", PhoneActionProtocol.matchDirectCommand("files kholo")?.args?.get("app"))
        assertEquals("calendar", PhoneActionProtocol.matchDirectCommand("calendar kholo")?.args?.get("app"))
        assertEquals("find_files", PhoneActionProtocol.matchDirectCommand("find file report")?.tool)
        assertEquals("report", PhoneActionProtocol.matchDirectCommand("find file report")?.args?.get("query"))

        val emailCall = PhoneActionProtocol.matchDirectCommand("email to rahul@example.com about leave")
        assertEquals("compose_email", emailCall?.tool)
        assertEquals("rahul@example.com", emailCall?.args?.get("to"))
        assertEquals("leave", emailCall?.args?.get("subject"))

        val contactCall = PhoneActionProtocol.matchDirectCommand("Rahul ko email karo about meeting")
        assertEquals("compose_email", contactCall?.tool)
        assertEquals("Rahul", contactCall?.args?.get("name"))
        assertEquals("meeting", contactCall?.args?.get("subject"))

        val saveContact = PhoneActionProtocol.matchDirectCommand("save contact Priya 9876543210")
        assertEquals("add_contact", saveContact?.tool)
        assertEquals("Priya", saveContact?.args?.get("name"))
        assertEquals("9876543210", saveContact?.args?.get("phone"))

        // Validation guarantees required args and rejects insecure/incomplete payloads.
        val validContact = PhoneActionProtocol.validateAndSanitizeCall(
            com.reet.reetu2.ai.PhoneActionCall("add_contact", mapOf("name" to "Priya", "phone" to "9876543210")),
        )
        assertEquals(true, validContact is com.reet.reetu2.ai.CallValidationResult.Valid)
        val invalidContact = PhoneActionProtocol.validateAndSanitizeCall(
            com.reet.reetu2.ai.PhoneActionCall("add_contact", mapOf("name" to "Priya")),
        )
        assertEquals(true, invalidContact is com.reet.reetu2.ai.CallValidationResult.Invalid)
        val invalidEmail = PhoneActionProtocol.validateAndSanitizeCall(
            com.reet.reetu2.ai.PhoneActionCall("compose_email", emptyMap()),
        )
        assertEquals(true, invalidEmail is com.reet.reetu2.ai.CallValidationResult.Invalid)
    }

    @Test
    fun timeNumberDurationAndTagParsingWork() {
        assertEquals(7 to 30, PhoneActionProtocol.parseAlarmTime("saade 7"))
        assertEquals(7 to 45, PhoneActionProtocol.parseAlarmTime("paune 8"))
        assertEquals(7 to 15, PhoneActionProtocol.parseAlarmTime("sawa 7"))
        assertEquals(19 to 30, PhoneActionProtocol.parseAlarmTime("shaam 7:30"))
        assertEquals(6 to 30, PhoneActionProtocol.parseAlarmTime("सुबह 6:30 का अलार्म"))
        assertEquals(12 to 45, PhoneActionProtocol.parseAlarmTime("paune 1"))

        assertEquals(300, PhoneActionProtocol.parseDurationSeconds("paanch minute"))
        assertEquals(1800, PhoneActionProtocol.parseDurationSeconds("aadha ghanta"))
        assertEquals(45, PhoneActionProtocol.parseDurationSeconds("45 second"))

        assertEquals(5, PhoneActionProtocol.parseNumberWordOrInt("paanch"))
        assertEquals(50, PhoneActionProtocol.parseNumberWordOrInt("aadha"))
        assertEquals(40, PhoneActionProtocol.parseNumberWordOrInt("40%"))
        assertNull(PhoneActionProtocol.parseNumberWordOrInt("no"))
        assertNull(PhoneActionProtocol.parseNumberWordOrInt("do"))

        val tagWithExtras = """
            Theek hai.
            [[REET_ACTION: {"id":"step_1","risk":"T1","unknown_obj":{"tool":"evil","args":{"percent":"99"}},"tool":"set_brightness","args":{"percent":"40","note":"\u0041\\\"ok\/","escaped":"\\u0041\\n","extraNum":12,"flag":true}}]]
        """.trimIndent()
        val (visible, calls) = PhoneActionProtocol.extractActionTags(tagWithExtras)
        assertEquals("Theek hai.", visible)
        assertEquals(1, calls.size)
        assertEquals("step_1", calls[0].id)
        assertEquals("T1", calls[0].risk)
        assertEquals("set_brightness", calls[0].tool)
        assertEquals("40", calls[0].args["percent"])
        assertEquals("A\\\"ok/", calls[0].args["note"])
        assertEquals("\\u0041\\n", calls[0].args["escaped"])
        assertEquals("12", calls[0].args["extraNum"])
        assertEquals("true", calls[0].args["flag"])
    }
}
