package com.reet.reetu2

import android.content.Intent
import com.reet.reetu2.ai.ChatEngine
import com.reet.reetu2.ai.PhoneActionProtocol
import com.reet.reetu2.core.AppSettings
import com.reet.reetu2.core.CompanionVisualMode
import com.reet.reetu2.core.GirlfriendPersonality
import com.reet.reetu2.core.ReetAnimSpeed
import com.reet.reetu2.core.ReetIdleAnim
import com.reet.reetu2.core.ReetuStyle
import com.reet.reetu2.data.ReminderBootReceiver
import com.reet.reetu2.phone.EdgePeekPolicy
import com.reet.reetu2.ui.hud.OrbState
import com.reet.reetu2.ui.hud.ReetPose
import com.reet.reetu2.ui.hud.ReetThoughtBubbleEngine
import com.reet.reetu2.voice.WakeWordMatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReetCompanionTests {

    @Test
    fun companionSettingsDefaultsPreserveSafetyAndPinkKittenMode() {
        val defaults = AppSettings()
        assertTrue(defaults.cutePinkThemeEnabled)
        assertEquals(CompanionVisualMode.KITTEN_STICKER, defaults.companionVisualMode)
        assertEquals(ReetuStyle.GIRLFRIEND, defaults.reetuStyle)
        assertEquals(GirlfriendPersonality.SWEET, defaults.girlfriendPersonality)
        assertEquals("Babyyy", defaults.petNameForUser)
        assertEquals("Reet", defaults.customWakeWord)
        assertTrue(defaults.wakeWordEnabled)
        assertTrue(defaults.thoughtBubbleEnabled)
        assertEquals(6, defaults.bubbleCycleSeconds)
        assertEquals(ReetAnimSpeed.NORMAL, defaults.animationSpeed)
        assertTrue(defaults.idleAnimationEnabled)
        assertEquals(ReetIdleAnim.entries.size, defaults.enabledIdleAnimations.size)
        assertTrue(defaults.autoHideOnEdge)
        assertEquals(45, defaults.edgeHidePercent)
        assertTrue(defaults.snapToEdge)
        assertTrue(defaults.voiceEnabled)
        assertEquals(1.0f, defaults.voicePitch, 0.001f)
        assertFalse(defaults.startOnBoot)
        assertFalse(defaults.showOnLockScreen)
        assertTrue(defaults.vibrateOnTap)
        assertFalse(defaults.soundEffectsEnabled)
    }

    @Test
    fun wakeWordMatcherHandlesPrefixesBoundaryCasesAndHindi() {
        val basic = WakeWordMatcher.extractCommandAfterWakeWord("Reet, Instagram kholo", "Reet")
        assertTrue(basic.matched)
        assertEquals("Instagram kholo", basic.strippedCommand)

        val greetingPrefix = WakeWordMatcher.extractCommandAfterWakeWord("Hey Reetu: WhatsApp open karo", "Reet")
        assertTrue(greetingPrefix.matched)
        assertEquals("WhatsApp open karo", greetingPrefix.strippedCommand)

        val devanagariLongU = WakeWordMatcher.extractCommandAfterWakeWord("रीतु, यूट्यूब चलाओ", "Reet")
        assertTrue(devanagariLongU.matched)
        assertEquals("यूट्यूब चलाओ", devanagariLongU.strippedCommand)

        val devanagariLongUu = WakeWordMatcher.extractCommandAfterWakeWord("रीतू, टॉर्च चालू करो", "Reet")
        assertTrue(devanagariLongUu.matched)
        assertEquals("टॉर्च चालू करो", devanagariLongUu.strippedCommand)

        val bareWake = WakeWordMatcher.extractCommandAfterWakeWord("Reet", "Reet")
        assertTrue(bareWake.matched)
        assertEquals("", bareWake.strippedCommand)

        val customWake = WakeWordMatcher.extractCommandAfterWakeWord("Ok Honey, torch on karo", "Honey")
        assertTrue(customWake.matched)
        assertEquals("torch on karo", customWake.strippedCommand)

        // Boundary safety: substrings inside unrelated words must NOT trigger wake word.
        val insideWord = WakeWordMatcher.extractCommandAfterWakeWord("street light on karo", "Reet")
        assertFalse(insideWord.matched)
        val greetingWord = WakeWordMatcher.extractCommandAfterWakeWord("greeting bhejo", "Reet")
        assertFalse(greetingWord.matched)
        val possessive = WakeWordMatcher.extractCommandAfterWakeWord("Reet's birthday kab hai", "Reet")
        assertFalse(possessive.matched)

        // Outside grace window requires wake word; disabled wake word or active grace strips if present and passes.
        val rejectedAmbient = WakeWordMatcher.processTranscript(
            transcript = "kya chal raha hai",
            wakeWordEnabled = true,
            customWakeWord = "Reet",
            inActiveGraceWindow = false,
        )
        assertFalse(rejectedAmbient.matched)

        val graceCommand = WakeWordMatcher.processTranscript(
            transcript = "Reet volume kam karo",
            wakeWordEnabled = true,
            customWakeWord = "Reet",
            inActiveGraceWindow = true,
        )
        assertTrue(graceCommand.matched)
        assertEquals("volume kam karo", graceCommand.strippedCommand)

        val noWakeSetting = WakeWordMatcher.processTranscript(
            transcript = "screenshot lo",
            wakeWordEnabled = false,
            customWakeWord = "Reet",
            inActiveGraceWindow = false,
        )
        assertTrue(noWakeSetting.matched)
        assertEquals("screenshot lo", noWakeSetting.strippedCommand)
    }

    @Test
    fun phoneActionProtocolRecognizesWakePrefixesWithBareReetAndDevanagari() {
        val c1 = PhoneActionProtocol.matchDirectCommand("Reet, Instagram kholo")
        assertNotNull(c1)
        assertEquals("open_app", c1?.tool)

        val c2 = PhoneActionProtocol.matchDirectCommand("रीतू, torch on karo")
        assertNotNull(c2)
        assertEquals("toggle_flashlight", c2?.tool)
    }

    @Test
    fun edgePeekPolicyComputesLeftRightClampsAndVisibleAttachment() {
        assertEquals(0, EdgePeekPolicy.computeEdgeX(onLeftEdge = true, screenWidthPx = 1080, characterSizePx = 200, peeking = false, hidePercent = 45))
        assertEquals(880, EdgePeekPolicy.computeEdgeX(onLeftEdge = false, screenWidthPx = 1080, characterSizePx = 200, peeking = false, hidePercent = 45))

        assertEquals(-90, EdgePeekPolicy.computeEdgeX(onLeftEdge = true, screenWidthPx = 1080, characterSizePx = 200, peeking = true, hidePercent = 45))
        assertEquals(970, EdgePeekPolicy.computeEdgeX(onLeftEdge = false, screenWidthPx = 1080, characterSizePx = 200, peeking = true, hidePercent = 45))

        // Clamp bounds 15..65%
        assertEquals(-30, EdgePeekPolicy.computeEdgeX(onLeftEdge = true, screenWidthPx = 1080, characterSizePx = 200, peeking = true, hidePercent = 5))
        assertEquals(1010, EdgePeekPolicy.computeEdgeX(onLeftEdge = false, screenWidthPx = 1080, characterSizePx = 200, peeking = true, hidePercent = 95))

        assertEquals(0, EdgePeekPolicy.attachedVisibleOrbX(rawOrbX = -90, screenWidthPx = 1080, orbSizePx = 200))
        assertEquals(880, EdgePeekPolicy.attachedVisibleOrbX(rawOrbX = 970, screenWidthPx = 1080, orbSizePx = 200))
    }

    @Test
    fun thoughtBubbleAndPoseEngineCoverAllStatesMoodsAndIdleSelections() {
        val settings = AppSettings()
        assertEquals(ReetPose.LISTENING, ReetThoughtBubbleEngine.poseFor(OrbState.LISTENING, ReetPose.HAPPY_JUMP, 0, settings))
        assertEquals(ReetPose.TALKING, ReetThoughtBubbleEngine.poseFor(OrbState.SPEAKING, null, 0, settings))
        assertEquals(ReetPose.IDLE_LOOK_AROUND, ReetThoughtBubbleEngine.poseFor(OrbState.THINKING, null, 0, settings))
        assertEquals(ReetPose.IDLE_LOOK_AROUND, ReetThoughtBubbleEngine.poseFor(OrbState.ANALYZING_SCREEN, null, 0, settings))
        assertEquals(ReetPose.HAPPY_JUMP, ReetThoughtBubbleEngine.poseFor(OrbState.ACTING, null, 0, settings))
        assertEquals(ReetPose.WINK_WAVE, ReetThoughtBubbleEngine.poseFor(OrbState.SUCCESS, null, 0, settings))
        assertEquals(ReetPose.SAD, ReetThoughtBubbleEngine.poseFor(OrbState.ERROR, null, 0, settings))
        assertEquals(ReetPose.WINK_WAVE, ReetThoughtBubbleEngine.poseFor(OrbState.IDLE, ReetPose.WINK_WAVE, 2, settings))

        // Empty allowed idle set falls back cleanly to IDLE_BREATHING
        assertEquals(ReetPose.IDLE_BREATHING, ReetThoughtBubbleEngine.idlePoseForStep(emptySet(), 3))

        // Listening defaults to "Sun rahi hu..."
        assertEquals(
            "Sun rahi hu...",
            ReetThoughtBubbleEngine.resolveBubbleText(ReetPose.LISTENING, OrbState.LISTENING, 10, 0, settings),
        )
        assertEquals(
            "Zzz...",
            ReetThoughtBubbleEngine.resolveBubbleText(ReetPose.SLEEPING, OrbState.IDLE, 23, 0, settings),
        )

        // All 5 girlfriend moods & rotating phrases include petNameForUser
        GirlfriendPersonality.entries.forEach { mood ->
            val customSettings = settings.copy(girlfriendPersonality = mood, petNameForUser = "Jaanu")
            val collected = (0..9).map { step ->
                ReetThoughtBubbleEngine.resolveBubbleText(ReetPose.IDLE_BREATHING, OrbState.IDLE, 9, step, customSettings)
            }
            assertTrue(collected.contains("Main Reet Hu"))
            assertTrue(collected.any { it.contains("Jaanu") })
        }
    }

    @Test
    fun girlfriendSystemPromptCoversAllMoodsWithoutBreakingWarmAndJarvisContracts() {
        GirlfriendPersonality.entries.forEach { mood ->
            val prompt = ChatEngine.buildSystemPrompt(
                settings = AppSettings(
                    reetuStyle = ReetuStyle.GIRLFRIEND,
                    girlfriendPersonality = mood,
                    petNameForUser = "   ",
                    userName = "Paresh",
                    language = "Hinglish",
                ),
            )
            assertTrue(prompt.contains("girlfriend", ignoreCase = true))
            assertTrue(prompt.contains("Babyyy"))
            assertTrue(prompt.contains("Paresh"))
            assertTrue(prompt.contains(mood.label))
            assertTrue(prompt.contains("Always reply in Hinglish."))
        }
        val warmPrompt = ChatEngine.buildSystemPrompt(settings = AppSettings(reetuStyle = ReetuStyle.WARM))
        assertFalse(warmPrompt.contains("girlfriend", ignoreCase = true))
    }

    @Test
    fun wakeWordsForJarvisAndReetWorkEvenWithCustomWakeWord() {
        val jarvisCmd = WakeWordMatcher.extractCommandAfterWakeWord("Hey Jarvis, WhatsApp open karo", "Honey")
        assertTrue(jarvisCmd.matched)
        assertEquals("WhatsApp open karo", jarvisCmd.strippedCommand)

        val hindiJarvis = WakeWordMatcher.extractCommandAfterWakeWord("जार्विस, स्क्रीन पढ़ो", "Reet")
        assertTrue(hindiJarvis.matched)
        assertEquals("स्क्रीन पढ़ो", hindiJarvis.strippedCommand)

        val reetCmd = WakeWordMatcher.extractCommandAfterWakeWord("Reetu, YouTube kholo", "Jarvis")
        assertTrue(reetCmd.matched)
        assertEquals("YouTube kholo", reetCmd.strippedCommand)
    }

    @Test
    fun animSpeedMultipliersAndBootReceiverActionsMatchExpectedContracts() {
        assertTrue(ReetAnimSpeed.SLOW.durationMultiplier > ReetAnimSpeed.NORMAL.durationMultiplier)
        assertTrue(ReetAnimSpeed.NORMAL.durationMultiplier > ReetAnimSpeed.FAST.durationMultiplier)
        assertTrue(ReminderBootReceiver.BOOT_LAUNCH_ACTIONS.contains(Intent.ACTION_BOOT_COMPLETED))
        assertTrue(ReminderBootReceiver.BOOT_LAUNCH_ACTIONS.contains(Intent.ACTION_MY_PACKAGE_REPLACED))
        assertTrue(ReminderBootReceiver.HANDLED_ACTIONS.containsAll(ReminderBootReceiver.BOOT_LAUNCH_ACTIONS))
    }
}
