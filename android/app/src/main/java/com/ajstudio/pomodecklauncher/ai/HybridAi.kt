package com.ajstudio.pomodecklauncher.ai

import com.ajstudio.pomodecklauncher.chat.AgentModel
import com.ajstudio.pomodecklauncher.chat.ChatPrompts
import com.ajstudio.pomodecklauncher.chat.FnResult
import com.ajstudio.pomodecklauncher.chat.ModelTurn
import com.ajstudio.pomodecklauncher.chat.ToolCall
import com.ajstudio.pomodecklauncher.chat.ToolRegistry
import com.ajstudio.pomodecklauncher.domain.CloudPrompt
import com.ajstudio.pomodecklauncher.domain.DevicePrompt
import com.ajstudio.pomodecklauncher.domain.Warm
import com.ajstudio.pomodecklauncher.widget.BuildCfg
import com.ajstudio.pomodecklauncher.widget.BuildFail
import com.ajstudio.pomodecklauncher.widget.FailKind
import com.ajstudio.pomodecklauncher.widget.ModelReply
import com.ajstudio.pomodecklauncher.widget.WidgetSchema
import com.google.firebase.ai.type.generationConfig
import kotlinx.coroutines.withTimeout
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.InferenceMode
import com.google.firebase.ai.OnDeviceConfig
import com.google.firebase.ai.type.GenerativeBackend
import com.google.firebase.ai.type.FunctionDeclaration
import com.google.firebase.ai.type.PublicPreviewAPI
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.Tool

/** Where an answer came from. Shown on the chip; never guessed. */
enum class Source { ON_DEVICE, CLOUD, LOCAL, NONE }

/**
 * [error] is always a short, warm line that is safe to show. Raw library text never leaves this file.
 * [unavailable] is true when the phone has no on-device model, so the caller can offer the cloud.
 */
data class AiReply(
    val text: String, val source: Source, val error: String? = null, val unavailable: Boolean = false,
    /** Set when an on-device call failed: why, so the line can say "getting ready" or "busy" honestly. */
    val device: OnDevice? = null,
)

/**
 * One place for all model calls. Every call is single-turn and short, so it can run on
 * Gemini Nano when the phone has it, and falls back to cloud Gemini when it doesn't.
 */
@OptIn(PublicPreviewAPI::class)
object HybridAi {
    @Volatile var configured = false
    /** The application context, for diagnosis builds only (the probe builds widgets with it). */
    @Volatile var appContext: android.content.Context? = null

    // One model object per cloud model name, made on first use, so the chain can switch names without rebuilding the rest.
    private val preferCache = java.util.concurrent.ConcurrentHashMap<String, GenerativeModel>()
    private val cloudCache = java.util.concurrent.ConcurrentHashMap<String, GenerativeModel>()
    private val toolsCache = java.util.concurrent.ConcurrentHashMap<String, GenerativeModel>()

    private fun prefer(name: String): GenerativeModel = preferCache.getOrPut(name) {
        Firebase.ai(backend = GenerativeBackend.googleAI())
            .generativeModel(modelName = name, onDeviceConfig = OnDeviceConfig(mode = InferenceMode.PREFER_ON_DEVICE))
    }

    private fun cloud(name: String): GenerativeModel = cloudCache.getOrPut(name) {
        Firebase.ai(backend = GenerativeBackend.googleAI())
            .generativeModel(modelName = name, onDeviceConfig = OnDeviceConfig(mode = InferenceMode.ONLY_IN_CLOUD))
    }

    /** ONLY_ON_DEVICE: used for anything built from usage data, which must not leave the phone. */
    private val deviceOnly: GenerativeModel by lazy {
        Firebase.ai(backend = GenerativeBackend.googleAI())
            .generativeModel(
                modelName = AiConfig.routing.cloudModel,
                onDeviceConfig = OnDeviceConfig(mode = InferenceMode.ONLY_ON_DEVICE),
            )
    }

    /** Cloud only, for big thinks. The prompt holds goal text and nothing else (see TaskPrompts.big). */
    suspend fun askCloud(prompt: String, job: Job = Job.TASK): AiReply {
        if (!configured) return AiReply("", Source.NONE, Warm.NOT_SET_UP)
        if (!AiConfig.routing.allows(job)) return AiReply("", Source.NONE, Warm.CLOUD_PAUSED)
        return ModelChain.run(ASK_CALL_MS, { AiReply("", Source.NONE, Warm.CANT_REACH) }) { name ->
            AiReply(cloud(name).generateContent(prompt).text?.trim().orEmpty(), Source.CLOUD)
        }
    }

    /** Longest a typed ask waits for the cloud. shortcut: a constant, not Remote Config; add a key if it needs tuning in the field. */
    const val ASK_CALL_MS = 25_000L

    /** One cloud call that may name a tool. [call] is set when the model asked for one; [text] otherwise. */
    class ToolReply(val call: ToolCall?, val text: String, val source: Source, val error: String? = null)

    /** Cloud only, with the tool declarations (names, descriptions and argument names: static, no apps, no usage). */
    private fun cloudWithTools(name: String): GenerativeModel = toolsCache.getOrPut(name) {
        val decls = ChatPrompts.cloudDeclarations(ToolRegistry()).map { (n, desc, params) ->
            FunctionDeclaration(n, desc, params.associate { it.name to Schema.string(it.desc) }, params.filter { !it.required }.map { it.name })
        }
        Firebase.ai(backend = GenerativeBackend.googleAI())
            .generativeModel(
                modelName = name,
                tools = listOf(Tool.functionDeclarations(decls)),
                onDeviceConfig = OnDeviceConfig(mode = InferenceMode.ONLY_IN_CLOUD),
            )
    }

    /**
     * Chat lane 3. One request, no chat session, no automatic function loop, and no function result is ever sent
     * back: the call is read here and run on the phone. The prompt comes from ChatPrompts.cloud only.
     */
    suspend fun askCloudTool(prompt: String): ToolReply {
        if (!configured) return ToolReply(null, "", Source.NONE, Warm.NOT_SET_UP)
        if (!AiConfig.routing.allows(Job.CHAT)) return ToolReply(null, "", Source.NONE, Warm.CLOUD_PAUSED)
        return ModelChain.run(ASK_CALL_MS, { ToolReply(null, "", Source.NONE, Warm.CANT_REACH) }) { name ->
            val r = cloudWithTools(name).generateContent(prompt)
            val fc = r.functionCalls.firstOrNull()
            if (fc != null) ToolReply(ToolCall(fc.name, fc.args.mapValues { it.value.toString().trim('"') }), "", Source.CLOUD)
            else ToolReply(null, r.text?.trim().orEmpty(), Source.CLOUD)
        }
    }

    /**
     * One live line on the phone. The only call that takes a [DevicePrompt], so a prompt with usage in it cannot reach the cloud.
     * Null when there is no on-device model, the prompt is too long for it, or the answer did not really come from the phone.
     * shortcut: no output token cap on the device model (the prompt asks for one short sentence and the reply is length-checked); add one if the SDK accepts it for ONLY_ON_DEVICE.
     */
    suspend fun lineDevice(p: DevicePrompt, maxTokens: Int): String? {
        if (!configured) return null
        if (!AiConfig.routing.fitsOnDevice(p.text)) return null
        return try {
            val r = deviceOnly.generateContent(p.text)
            if (sourceOf(r.inferenceSource) != Source.ON_DEVICE) null else r.text?.trim()
        } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { null }
    }

    private val lineCloudModels = HashMap<String, GenerativeModel>()
    /** A live line has no time limit of its own here before; callers already cap it, so this is only a backstop. */
    private const val LINE_CALL_MS = 20_000L

    /** One live line from the cloud. Takes a [CloudPrompt], which cannot hold usage. Null when the line job is off or the answer did not come from the cloud. */
    suspend fun lineCloud(p: CloudPrompt, maxTokens: Int): String? {
        if (!configured || !AiConfig.routing.allows(Job.LINE)) return null
        fun m(name: String) = synchronized(lineCloudModels) {
            lineCloudModels.getOrPut("$name|$maxTokens") {
                Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
                    modelName = name,
                    generationConfig = generationConfig { maxOutputTokens = maxTokens },
                    onDeviceConfig = OnDeviceConfig(mode = InferenceMode.ONLY_IN_CLOUD),
                )
            }
        }
        return ModelChain.run(LINE_CALL_MS, { null }) { name ->
            val r = m(name).generateContent(p.text)
            if (sourceOf(r.inferenceSource) != Source.CLOUD) null else r.text?.trim()
        }
    }

    /**
     * ONLY_ON_DEVICE for typed asks: the text never leaves the phone here. When the phone has no
     * on-device model the reply says so ([AiReply.unavailable]) and the caller asks the person first.
     */
    suspend fun askOnDevice(prompt: String): AiReply {
        if (!configured) return AiReply("", Source.NONE, Warm.NOT_SET_UP)
        // Too long for the small model: treat like "no model" so the person is asked before anything is sent.
        if (!AiConfig.routing.fitsOnDevice(prompt)) return AiReply("", Source.NONE, Warm.CANT_REACH, unavailable = true, device = OnDevice.Unsupported)
        return try {
            val r = deviceOnly.generateContent(prompt)
            val text = r.text?.trim().orEmpty()
            if (sourceOf(r.inferenceSource) != Source.ON_DEVICE || text.isBlank()) deviceReply(OnDevice.Unsupported)
            else AiReply(text, Source.ON_DEVICE)
        } catch (e: Exception) {
            var state = OnDevice.fromError(e)
            // The call failed for a reason that may be temporary: ask the SDK what the model is doing right now.
            if (state == OnDevice.Unsupported || state == OnDevice.Error) {
                val s = runCatching { deviceOnly.onDeviceExtension?.checkStatus()?.let { OnDevice.fromStatus(it) } }.getOrNull()
                if (s == OnDevice.Downloading) state = s
            }
            deviceReply(state)
        }
    }

    private fun deviceReply(state: OnDevice) =
        AiReply("", Source.NONE, state.line ?: Warm.CANT_REACH, unavailable = state.needsCloudOffer, device = state)

    suspend fun ask(prompt: String, job: Job = Job.ASK): AiReply {
        if (!configured) return AiReply("", Source.NONE, Warm.NOT_SET_UP)
        // This job may not use the cloud (Remote Config): answer on the phone only.
        if (!AiConfig.routing.allows(job)) return askOnDevice(prompt)
        return ModelChain.run(ASK_CALL_MS, { AiReply("", Source.NONE, Warm.CANT_REACH) }) { name ->
            val response = prefer(name).generateContent(prompt)
            AiReply(response.text?.trim().orEmpty(), sourceOf(response.inferenceSource))
        }
    }

    /**
     * The cloud agent for one ask: a Firebase AI chat with every tool declared, so the model can take several steps.
     * Cloud only. The caller runs [com.ajstudio.pomodecklauncher.chat.AgentLoop] on it. Null when the cloud is off for chat.
     * Declarations are static text (names, descriptions, argument names and fixed choices): no apps, no usage.
     */
    /** The function declarations for chat and for the Live voice: names, descriptions, argument names and fixed choices. Static text, no apps, no usage. */
    fun declarations(registry: ToolRegistry, excludeSearch: Boolean = false): List<FunctionDeclaration> =
        registry.tools.filter { !(excludeSearch && it.name == "search") }.map { t ->
            FunctionDeclaration(
                t.name, t.description,
                t.params.associate { p -> p.name to (if (p.choices.isEmpty()) Schema.string(p.desc) else Schema.enumeration(p.choices, p.desc)) },
                t.params.filter { !it.required }.map { it.name },
            )
        }

    /**
     * [file] is an attached picture or document (bytes and its MIME type, such as image/jpeg or application/pdf).
     * It goes with the first message only, so the model can see it and still call phone tools about it.
     */
    fun cloudAgent(prompt: String, registry: ToolRegistry, panelMode: Boolean, file: Pair<ByteArray, String>? = null): AgentModel? {
        if (!configured || !AiConfig.routing.allows(Job.CHAT)) return null
        val decls = declarations(registry, excludeSearch = panelMode)
        fun model(name: String) = Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
            modelName = name,
            tools = listOf(Tool.functionDeclarations(decls)),
            systemInstruction = com.google.firebase.ai.type.content { text(ChatPrompts.AGENT_SYSTEM) },
            onDeviceConfig = OnDeviceConfig(mode = InferenceMode.ONLY_IN_CLOUD),
        )
        // The chat in use and its model name. When a model runs out of quota mid-loop, the next model picks up the
        // same conversation (the history so far), so the steps already taken are not lost or repeated.
        var chatName: String? = null
        var chat: com.google.firebase.ai.Chat? = null
        fun chatFor(name: String): com.google.firebase.ai.Chat {
            val c = chat
            if (c != null && chatName == name) return c
            val next = model(name).startChat(c?.history?.toList() ?: emptyList())
            chat = next; chatName = name
            return next
        }
        AiDiag.d { "agent: models=${ModelChain.current()} tools=${decls.size}" }
        fun turn(r: com.google.firebase.ai.type.GenerateContentResponse): ModelTurn {
            val fcs = r.functionCalls
            AiDiag.d { "agent: source=${r.inferenceSource} functionCalls=${fcs.map { it.name }} textLen=${r.text?.length ?: 0}" }
            return if (fcs.isNotEmpty()) ModelTurn.Calls(fcs.map { fc ->
                ToolCall(fc.name, fc.args.mapValues { (_, v) -> (v as? kotlinx.serialization.json.JsonPrimitive)?.content ?: v.toString() })
            }) else ModelTurn.Text(r.text?.trim().orEmpty())
        }
        return object : AgentModel {
            override suspend fun first(): ModelTurn =
                ModelChain.run(if (file != null) ASK_CALL_MS * 2 else ASK_CALL_MS, { ModelTurn.Failed(it) }) { name ->
                    val chat = chatFor(name)
                    turn(if (file == null) chat.sendMessage(prompt)
                        else chat.sendMessage(com.google.firebase.ai.type.content("user") { inlineData(file.first, file.second); text(prompt) }))
                }

            override suspend fun answer(results: List<FnResult>): ModelTurn =
                // The model that took the last step goes first, so a working loop does not hop between models.
                ModelChain.run(ASK_CALL_MS, (listOfNotNull(chatName?.takeIf { !ModelChain.resting(it) }) + ModelChain.current()).distinct(), { ModelTurn.Failed(it) }) { name ->
                    turn(chatFor(name).sendMessage(com.google.firebase.ai.type.content("user") {
                        results.forEach { r ->
                            part(com.google.firebase.ai.type.FunctionResponsePart(r.tool, kotlinx.serialization.json.buildJsonObject {
                                r.json.forEach { (k, v) -> put(k, if (v is Int) kotlinx.serialization.json.JsonPrimitive(v) else kotlinx.serialization.json.JsonPrimitive(v.toString())) }
                            }))
                        }
                    }))
                }
        }
    }

    /**
     * Debug builds only: one probe at start that says, in logcat tag PomoAi, whether App Check gives a token and whether the
     * cloud answers a plain request and a tool request. Sends a fixed test sentence, nothing from the phone.
     */
    suspend fun diagProbe() {
        if (!AiDiag.on || !configured) return
        AiDiag.d { "probe: model=${AiConfig.routing.cloudModel} jobs=${AiConfig.routing.cloudJobs}" }
        runCatching {
            com.google.firebase.appcheck.FirebaseAppCheck.getInstance().getToken(false).addOnCompleteListener { t ->
                AiDiag.d { "probe: appcheck token ok=${t.isSuccessful} " + (t.exception?.let { AiDiag.why(it) } ?: "len=${t.result?.token?.length}") }
            }
        }.onFailure { AiDiag.d { "probe: appcheck threw " + AiDiag.why(it) } }
        try {
            val r = cloud(ModelChain.current().first()).generateContent("Reply with the single word: ok")
            AiDiag.d { "probe: plain ok source=${r.inferenceSource} text='${r.text?.trim()?.take(40)}'" }
        } catch (e: Exception) { AiDiag.d { "probe: plain FAILED " + AiDiag.why(e) } }
        try {
            val r = cloudWithTools(ModelChain.current().first()).generateContent("Call the open_app function for the app Maps.")
            AiDiag.d { "probe: tools ok source=${r.inferenceSource} calls=${r.functionCalls.map { it.name }} text='${r.text?.trim()?.take(40)}'" }
        } catch (e: Exception) { AiDiag.d { "probe: tools FAILED " + AiDiag.why(e) } }
        // Live voice, connection only (no microphone): proves the model id and the websocket are accepted.
        try {
            val live = Firebase.ai(backend = GenerativeBackend.googleAI()).liveModel(
                modelName = com.ajstudio.pomodecklauncher.BuildConfig.LIVE_MODEL,
                generationConfig = com.google.firebase.ai.type.liveGenerationConfig { responseModality = com.google.firebase.ai.type.ResponseModality.AUDIO },
            )
            val s = withTimeout(20_000) { live.connect() }
            AiDiag.d { "probe: live connect ok model=${com.ajstudio.pomodecklauncher.BuildConfig.LIVE_MODEL}" }
            runCatching { s.close() }
        } catch (e: Exception) { AiDiag.d { "probe: live connect FAILED model=${com.ajstudio.pomodecklauncher.BuildConfig.LIVE_MODEL} " + AiDiag.why(e) } }
        try { appContext?.let { com.ajstudio.pomodecklauncher.widget.smart.SmartDiag.run(it) } } catch (e: Exception) { AiDiag.d { "smartdiag FAILED " + AiDiag.why(e) } }
        try { com.ajstudio.pomodecklauncher.chat.AgentDiag.run() } catch (e: Exception) { AiDiag.d { "agentdiag FAILED " + AiDiag.why(e) } }
    }

    // --- Widget builder (lane C): cloud only, one single-turn request per call, no tools, no chat session ---

    /** Remembers for this run of the app whether the server took the response shape; null until the first answer. */
    @Volatile private var schemaAccepted: Boolean? = null

    private fun widgetModel(cfg: BuildCfg, withSchema: Boolean): GenerativeModel =
        Firebase.ai(backend = GenerativeBackend.googleAI(), useLimitedUseAppCheckTokens = true).generativeModel(
            modelName = cfg.model,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                if (withSchema) responseSchema = WidgetSchema.firebase
                maxOutputTokens = cfg.maxOutputTokens
            },
            onDeviceConfig = OnDeviceConfig(mode = InferenceMode.ONLY_IN_CLOUD),
        )

    const val WIDGET_CALL_MS = 45_000L

    /**
     * One build or repair request for [com.ajstudio.pomodecklauncher.widget.RepairLoop]. Only the text from WidgetPrompts goes.
     * The source comes from the SDK's own report. A rejected response shape is retried once without it.
     */
    suspend fun buildWidget(prompt: String, cfg: BuildCfg = AiConfig.build): ModelReply {
        if (!configured) return ModelReply("", BuildFail.NOT_SET_UP)
        if (!AiConfig.routing.allows(Job.WIDGET)) return ModelReply("", BuildFail.OFF)
        // Same chain as chat: the widget model first, then the fallbacks, moving on only for quota or model failures.
        var last: ModelReply? = null
        for (name in ModelChain.order(cfg.model, AiConfig.fallbacks)) {
            var why: CloudFail? = null
            val r = buildWidgetOn(prompt, cfg.copy(model = name)) { why = it }
            val f = why
            if (r.fail == null || f == null || !ModelChain.worthNext(f)) return r
            ModelChain.rest(name, f); last = r
            AiDiag.d { "widget: switching model, $name rests ($f)" }
        }
        return last ?: ModelReply("", BuildFail.BUSY)
    }

    private suspend fun buildWidgetOn(prompt: String, cfg: BuildCfg, saw: (CloudFail) -> Unit): ModelReply {
        suspend fun once(withSchema: Boolean): ModelReply {
            val r = withTimeout(WIDGET_CALL_MS) { widgetModel(cfg, withSchema).generateContent(prompt) }
            return ModelReply(r.text.orEmpty(), null, sourceOf(r.inferenceSource))
        }
        return try {
            if (!cfg.useSchema || schemaAccepted == false) once(false) else once(true).also { schemaAccepted = true }
        } catch (e: kotlinx.coroutines.CancellationException) {
            if (e is kotlinx.coroutines.TimeoutCancellationException) ModelReply("", BuildFail.TIMEOUT) else throw e
        } catch (e: Exception) {
            if (cfg.useSchema && schemaAccepted == null && FailKind.looksLikeSchemaProblem(e) && FailKind.of(e) != BuildFail.OFFLINE) {
                schemaAccepted = false
                try { once(false) } catch (e2: kotlinx.coroutines.CancellationException) {
                    if (e2 is kotlinx.coroutines.TimeoutCancellationException) ModelReply("", BuildFail.TIMEOUT) else throw e2
                } catch (e2: Exception) { saw(CloudFail.of(e2)); ModelReply("", FailKind.of(e2)) }
            } else { saw(CloudFail.of(e)); ModelReply("", FailKind.of(e)) }
        }
    }
}