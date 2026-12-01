package com.ajstudio.pomodecklauncher.voice

import android.annotation.SuppressLint
import com.ajstudio.pomodecklauncher.BuildConfig
import com.ajstudio.pomodecklauncher.ai.HybridAi
import com.ajstudio.pomodecklauncher.domain.FaceSignal
import com.ajstudio.pomodecklauncher.domain.LivePrompt
import com.ajstudio.pomodecklauncher.domain.StopReason
import com.ajstudio.pomodecklauncher.domain.VoiceCopy
import com.google.firebase.Firebase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.AudioTranscriptionConfig
import com.google.firebase.ai.type.GenerativeBackend
import com.google.firebase.ai.type.LiveSession
import com.google.firebase.ai.type.PublicPreviewAPI
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.liveAudioConversationConfig
import com.google.firebase.ai.type.liveGenerationConfig

/**
 * Live voice with the cloud model (Live API, public preview). Off until the person turns it on.
 * The only text sent as instructions is [LivePrompt.TEXT]. The microphone audio goes to the cloud while a session runs.
 * The caller must hold RECORD_AUDIO before [start].
 *
 * shortcut: the SDK plays the model's audio itself and exposes no output level, so the mouth follows the
 * output transcript pieces (same visemes as the phone voice), not the loudness. Upgrade: tap the AudioTrack.
 */
@OptIn(PublicPreviewAPI::class)
/** The Live voice's tools: the declarations the model sees, and the phone-side handler that runs one call and gives back only a status word. */
class LiveTools(val declarations: List<com.google.firebase.ai.type.FunctionDeclaration>, val handle: (com.ajstudio.pomodecklauncher.chat.ToolCall) -> com.ajstudio.pomodecklauncher.chat.FnResult)

@OptIn(PublicPreviewAPI::class)
class VoiceSession(private val tools: LiveTools? = null, private val onEnded: (String?) -> Unit) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val driver = MouthDriver(scope)
    @Volatile private var session: LiveSession? = null

    val active get() = session != null

    /** Returns null when the session is running, else a warm line safe to show. */
    @SuppressLint("MissingPermission")
    suspend fun start(): String? {
        if (!HybridAi.configured) return VoiceCopy.LIVE_NOT_SET_UP
        if (session != null) return null
        return try {
            val model = Firebase.ai(backend = GenerativeBackend.googleAI()).liveModel(
                modelName = BuildConfig.LIVE_MODEL,
                generationConfig = liveGenerationConfig {
                    responseModality = ResponseModality.AUDIO
                    outputAudioTranscription = AudioTranscriptionConfig()
                },
                tools = tools?.let { listOf(com.google.firebase.ai.type.Tool.functionDeclarations(it.declarations)) },
                systemInstruction = content { text(LivePrompt.TEXT + (if (tools != null) com.ajstudio.pomodecklauncher.chat.LiveAgent.INSTRUCTIONS else "")) },
            )
            val s = model.connect()
            session = s
            s.startAudioConversation(liveAudioConversationConfig {
                tools?.let { t ->
                    functionCallHandler = { fc ->
                        val args = fc.args.mapValues { (_, v) -> (v as? kotlinx.serialization.json.JsonPrimitive)?.content ?: v.toString() }
                        com.ajstudio.pomodecklauncher.ai.AiDiag.d { "live tool: " + fc.name + " args=" + args.keys }
                        val r = t.handle(com.ajstudio.pomodecklauncher.chat.ToolCall(fc.name, args))
                        com.ajstudio.pomodecklauncher.ai.AiDiag.d { "live tool result: " + r.tool + " " + r.json }
                        com.google.firebase.ai.type.FunctionResponsePart(r.tool, kotlinx.serialization.json.buildJsonObject {
                            r.json.forEach { (k, v) -> put(k, if (v is Int) kotlinx.serialization.json.JsonPrimitive(v) else kotlinx.serialization.json.JsonPrimitive(v.toString())) }
                        })
                    }
                }
                transcriptHandler = { _, out -> out?.text?.takeIf { it.isNotBlank() }?.let { driver.say(it) } }
                goAwayHandler = { stop(StopReason.SERVER_END); onEnded(null) }
            })
            FaceSignal.listening.value = true
            null
        } catch (e: Exception) {
            com.ajstudio.pomodecklauncher.ai.AiDiag.d { "live start failed model=${BuildConfig.LIVE_MODEL}: " + com.ajstudio.pomodecklauncher.ai.AiDiag.why(e) }
            stop(StopReason.START_FAILED)
            when (com.ajstudio.pomodecklauncher.ai.CloudFail.of(e)) {
                com.ajstudio.pomodecklauncher.ai.CloudFail.DENIED -> VoiceCopy.LIVE_DENIED
                com.ajstudio.pomodecklauncher.ai.CloudFail.OFFLINE -> VoiceCopy.LIVE_OFFLINE
                else -> VoiceCopy.LIVE_CANT
            }
        }
    }

    fun stop(reason: StopReason = StopReason.USER_TAP) {
        val s = session ?: run { FaceSignal.listening.value = false; return }
        com.ajstudio.pomodecklauncher.ai.AiDiag.d { "voice stop: " + reason.text + "; called from " + Throwable().stackTrace.drop(1).take(4).joinToString(" < ") { it.className.substringAfterLast('.') + "." + it.methodName } }
        session = null
        runCatching { s.stopAudioConversation() }
        scope.launch { runCatching { s.close() } }
        driver.stop()
        FaceSignal.listening.value = false
    }
}
