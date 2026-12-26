package com.reet.reetu2.ui.hud

import com.reet.reetu2.core.AppSettings
import com.reet.reetu2.core.GirlfriendPersonality
import com.reet.reetu2.core.ReetIdleAnim
import com.reet.reetu2.core.ReetuStyle

/**
 * Full-body animation pose states derived from the single transparent `res/drawable/reet.png`
 * sticker. Face contours and the pink polka-dot bow stay 100% identical in every pose;
 * expressions animate smoothly via pixel-aligned eye/blush/paw/heart overlays and motion.
 */
enum class ReetPose {
    IDLE_BREATHING,
    IDLE_BLINK,
    IDLE_TAIL_WAG,
    IDLE_SWAY,
    IDLE_LOOK_AROUND,
    HAPPY_JUMP,
    WINK_WAVE,
    LISTENING,
    TALKING,
    SLEEPING,
    SHY,
    SAD,
    LOVE_EYES,
}

/**
 * Normalized anchor geometry measured directly on `719x719` `res/drawable/reet.png`.
 * Used identically by Jetpack Compose [ReetStickerCharacter] and overlay [ReetStickerOverlayView].
 */
object ReetStickerAnchors {
    const val LEFT_EYE_CX = 0.385f
    const val LEFT_EYE_CY = 0.449f
    const val LEFT_EYE_W = 0.145f
    const val LEFT_EYE_H = 0.114f

    const val RIGHT_EYE_CX = 0.569f
    const val RIGHT_EYE_CY = 0.375f
    const val RIGHT_EYE_W = 0.132f
    const val RIGHT_EYE_H = 0.114f

    const val LEFT_CHEEK_CX = 0.335f
    const val LEFT_CHEEK_CY = 0.530f
    const val RIGHT_CHEEK_CX = 0.620f
    const val RIGHT_CHEEK_CY = 0.465f

    const val NOSE_CX = 0.513f
    const val NOSE_CY = 0.503f

    const val WAVE_PAW_CX = 0.695f
    const val WAVE_PAW_CY = 0.805f

    const val TAIL_CX = 0.815f
    const val TAIL_CY = 0.720f
}

/**
 * Shared pure-Kotlin animation selection and white thought-bubble message engine.
 */
object ReetThoughtBubbleEngine {

    const val IDLE_CHANGE_INTERVAL_MS = 7_000L

    fun poseFor(
        orbState: OrbState,
        tapReactPose: ReetPose?,
        idleStep: Int,
        settings: AppSettings,
    ): ReetPose {
        if (tapReactPose != null && orbState == OrbState.IDLE) {
            return tapReactPose
        }
        return when (orbState) {
            OrbState.LISTENING -> ReetPose.LISTENING
            OrbState.SPEAKING -> ReetPose.TALKING
            OrbState.THINKING, OrbState.ANALYZING_SCREEN -> ReetPose.IDLE_LOOK_AROUND
            OrbState.ACTING -> ReetPose.HAPPY_JUMP
            OrbState.SUCCESS -> ReetPose.WINK_WAVE
            OrbState.ERROR -> ReetPose.SAD
            OrbState.IDLE -> {
                if (!settings.idleAnimationEnabled) {
                    ReetPose.IDLE_BREATHING
                } else {
                    idlePoseForStep(settings.enabledIdleAnimations, idleStep)
                }
            }
        }
    }

    fun idlePoseForStep(enabledIdleAnimations: Set<String>, step: Int): ReetPose {
        val pool = ReetIdleAnim.entries
            .filter { enabledIdleAnimations.contains(it.name) }
            .map { toPose(it) }
        if (pool.isEmpty()) return ReetPose.IDLE_BREATHING
        val index = ((step % pool.size) + pool.size) % pool.size
        return pool[index]
    }

    private fun toPose(idle: ReetIdleAnim): ReetPose = when (idle) {
        ReetIdleAnim.BREATHING -> ReetPose.IDLE_BREATHING
        ReetIdleAnim.BLINK -> ReetPose.IDLE_BLINK
        ReetIdleAnim.TAIL_WAG -> ReetPose.IDLE_TAIL_WAG
        ReetIdleAnim.SWAY -> ReetPose.IDLE_SWAY
        ReetIdleAnim.LOOK_AROUND -> ReetPose.IDLE_LOOK_AROUND
        ReetIdleAnim.WINK -> ReetPose.WINK_WAVE
        ReetIdleAnim.PAW_WAVE -> ReetPose.WINK_WAVE
        ReetIdleAnim.HAPPY_JUMP -> ReetPose.HAPPY_JUMP
        ReetIdleAnim.SHY -> ReetPose.SHY
        ReetIdleAnim.SLEEP -> ReetPose.SLEEPING
        ReetIdleAnim.LOVE -> ReetPose.LOVE_EYES
    }

    fun resolveBubbleText(
        pose: ReetPose,
        orbState: OrbState,
        hourOfDay: Int,
        cycleStep: Int,
        settings: AppSettings,
        liveUtterance: String = "",
        liveReply: String = "",
        liveStatus: String = "",
    ): String {
        val pet = settings.petNameForUser.trim().ifBlank { "Babyyy" }
        val cleanReply = liveReply.trim()
        val cleanStatus = liveStatus.trim()
        val cleanUtterance = liveUtterance.trim()

        if (orbState == OrbState.LISTENING) {
            return if (cleanUtterance.isNotBlank()) cleanUtterance.take(44) else "Sun rahi hu..."
        }
        if (orbState == OrbState.SPEAKING && cleanReply.isNotBlank()) {
            return cleanReply.take(48)
        }
        if (orbState == OrbState.THINKING || orbState == OrbState.ANALYZING_SCREEN || orbState == OrbState.ACTING) {
            return cleanStatus.ifBlank { "Soch rahi hu, $pet..." }.take(44)
        }
        if (orbState == OrbState.ERROR) {
            return cleanStatus.ifBlank { "Oops, phir se bolo $pet..." }.take(44)
        }
        if (orbState == OrbState.SUCCESS) {
            return cleanReply.ifBlank { "Ho gaya $pet! ❤" }.take(44)
        }

        if (pose == ReetPose.SLEEPING) return "Zzz..."

        val candidates = buildIdlePhrases(pose, hourOfDay, settings, pet)
        val idx = ((cycleStep % candidates.size) + candidates.size) % candidates.size
        return candidates[idx]
    }

    private fun buildIdlePhrases(
        pose: ReetPose,
        hourOfDay: Int,
        settings: AppSettings,
        pet: String,
    ): List<String> {
        val core = mutableListOf(
            "Main Reet Hu",
            "Hello",
            "Heyyy",
            pet,
            "Kya kar rahe ho?",
            "Miss kiya mujhe?",
        )

        val timeLine = when (hourOfDay) {
            in 5..11 -> "Good morning $pet!"
            in 12..16 -> "Khana khaya $pet?"
            in 17..20 -> "Shaam kaisi rahi $pet?"
            else -> "Neend nahi aayi $pet?"
        }
        core.add(timeLine)

        val moodLine = when {
            settings.reetuStyle == ReetuStyle.GIRLFRIEND -> when (settings.girlfriendPersonality) {
                GirlfriendPersonality.SWEET -> "Hamesha tumhare saath hu $pet ♥"
                GirlfriendPersonality.ROMANTIC -> "Aaj bahut cute lag rahe ho $pet 💕"
                GirlfriendPersonality.FUNNY -> "Mera itna intezaar? Hehe 😜"
                GirlfriendPersonality.JEALOUS_CUTE -> "Sirf mujhse baat karo na $pet 🥺"
                GirlfriendPersonality.SHY -> "Aise mat dekho $pet... 😊"
            }
            else -> "Tap karo baat karne ke liye!"
        }
        core.add(moodLine)

        when (pose) {
            ReetPose.HAPPY_JUMP, ReetPose.LOVE_EYES -> core.add(0, "Yayyy! ♥ $pet")
            ReetPose.SHY -> core.add(0, "Hehe... shy feel ho raha hai 🌸")
            ReetPose.WINK_WAVE -> core.add(0, "Heyyy $pet! ✨")
            ReetPose.SAD -> core.add(0, "Baat karo na mujhse $pet...")
            else -> Unit
        }
        return core
    }
}
