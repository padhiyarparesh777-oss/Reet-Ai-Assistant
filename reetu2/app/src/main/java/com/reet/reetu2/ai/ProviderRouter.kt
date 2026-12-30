package com.reet.reetu2.ai

import com.reet.reetu2.core.ModelSpec
import com.reet.reetu2.core.ProviderConfig
import com.reet.reetu2.core.ProviderType

data class ProviderCapabilityReport(
    val modelLabel: String,
    val supportsVision: Boolean,
    val supportsNativeTools: Boolean,
    val supportsStreaming: Boolean,
    val supportsAudioInput: Boolean,
)

data class VisionRoutingDecision(
    val candidates: List<ProviderChain.Candidate>,
    val visionSupported: Boolean,
    val switchedForVision: Boolean,
    val capabilityNotice: String = "",
)

/**
 * Capability-aware routing for multimodal screen vision and native tool calling.
 */
object ProviderRouter {

    private const val GROQ_VISION_MODEL_ID = "meta-llama/llama-4-scout-17b-16e-instruct"

    fun inspectCapabilities(model: ModelSpec?): ProviderCapabilityReport = ProviderCapabilityReport(
        modelLabel = model?.label ?: "None",
        supportsVision = model?.supportsImages == true,
        supportsNativeTools = model?.supportsToolCalling == true,
        supportsStreaming = model?.supportsStreaming ?: true,
        supportsAudioInput = model?.supportsAudioInput == true,
    )

    /**
     * When a turn includes live Screen Vision or image frames, ensures a vision-capable
     * candidate leads if available (promoting Groq Llama 4 Scout or another configured
     * vision provider like Gemini / OpenAI / Anthropic). If no vision-capable provider is
     * usable, keeps existing candidates but marks [visionSupported = false] with an honest notice.
     */
    fun routeForVision(
        candidates: List<ProviderChain.Candidate>,
        hasImages: Boolean,
    ): VisionRoutingDecision {
        if (!hasImages || candidates.isEmpty()) {
            return VisionRoutingDecision(
                candidates = candidates,
                visionSupported = candidates.firstOrNull()?.model?.supportsImages == true,
                switchedForVision = false,
            )
        }

        val primary = candidates.first()
        if (primary.model.supportsImages) {
            return VisionRoutingDecision(
                candidates = candidates,
                visionSupported = true,
                switchedForVision = false,
            )
        }

        // Keep the proxy invariant: when the leading candidate is routed through the proxy,
        // never promote a direct-key candidate that would bypass it.
        val requireProxy = primary.useProxy

        // 1. Prefer any already-configured candidate that supports images.
        val existingVision = candidates.firstOrNull {
            it.model.supportsImages && (!requireProxy || it.useProxy)
        }
        if (existingVision != null) {
            val reordered = listOf(existingVision) + candidates.filterNot { it === existingVision }
            return VisionRoutingDecision(
                candidates = reordered,
                visionSupported = true,
                switchedForVision = true,
                capabilityNotice = "Switched to vision-capable ${existingVision.label} for screen analysis.",
            )
        }

        // 2. If Groq is usable (e.g. default GPT-OSS 20B), promote Groq's built-in Llama 4 Scout vision model.
        val groqCandidate = candidates.firstOrNull {
            it.config.type == ProviderType.GROQ && (!requireProxy || it.useProxy)
        }
        if (groqCandidate != null) {
            val scoutSpec = ModelCatalog.modelsFor(groqCandidate.config)
                .firstOrNull { it.id == GROQ_VISION_MODEL_ID }
            if (scoutSpec != null) {
                val visionGroq = groqCandidate.copy(
                    model = scoutSpec,
                    label = "${scoutSpec.label} · ${groqCandidate.config.label}",
                    useProxy = groqCandidate.useProxy,
                )
                return VisionRoutingDecision(
                    candidates = listOf(visionGroq) + candidates,
                    visionSupported = true,
                    switchedForVision = true,
                    capabilityNotice = "Switched to vision-capable ${visionGroq.label} for screen analysis.",
                )
            }
        }

        // 3. No usable vision provider exists: fall back honestly to text/accessibility context.
        return VisionRoutingDecision(
            candidates = candidates,
            visionSupported = false,
            switchedForVision = false,
            capabilityNotice = "Active model (${primary.label}) image/screen vision support nahi karta — " +
                "Accessibility text context use kar rahi hoon. Live visual vision ke liye Gemini, OpenRouter, OpenAI, Claude, ya Groq key configure karein.",
        )
    }

    /** Strips image payloads when dispatching to a non-vision model so requests never fail 400. */
    fun sanitizeTurnsForModel(turns: List<ChatTurn>, modelSupportsImages: Boolean): List<ChatTurn> =
        if (modelSupportsImages) {
            turns
        } else {
            turns.map { turn ->
                if (turn.imageDataUris.isEmpty()) turn
                else turn.copy(imageDataUris = emptyList())
            }
        }

    fun buildOpenAiToolSpecMaps(tools: List<ToolSpec>): List<Map<String, Any>> =
        tools.map { spec ->
            val props = linkedMapOf<String, Map<String, String>>()
            spec.argKeys.forEach { key ->
                props[key] = mapOf("type" to "string")
            }
            mapOf(
                "type" to "function",
                "function" to mapOf(
                    "name" to spec.name,
                    "description" to spec.description,
                    "parameters" to mapOf(
                        "type" to "object",
                        "properties" to props,
                    ),
                ),
            )
        }

    fun buildOpenAiToolSchemas(tools: List<ToolSpec>): List<org.json.JSONObject> =
        tools.map { spec ->
            val props = org.json.JSONObject()
            spec.argKeys.forEach { key ->
                props.put(key, org.json.JSONObject().put("type", "string"))
            }
            org.json.JSONObject()
                .put("type", "function")
                .put(
                    "function",
                    org.json.JSONObject()
                        .put("name", spec.name)
                        .put("description", spec.description)
                        .put(
                            "parameters",
                            org.json.JSONObject()
                                .put("type", "object")
                                .put("properties", props),
                        ),
                )
        }
}
