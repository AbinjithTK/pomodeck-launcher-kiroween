package com.ajstudio.pomodecklauncher.ai

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout

/** Why a cloud call did not give an answer. Each one has its own plain line, so a failure is never shown as a normal reply. */
enum class CloudFail {
    /** App Check or the API key was refused: the project is not set up for this build. */
    DENIED,
    /** No network, or the service could not be reached. */
    OFFLINE,
    /** Over the free quota or too many requests. */
    QUOTA,
    TIMEOUT,
    /** The model name is not served, or the AI API is not switched on for the project. */
    MODEL,
    OTHER;

    companion object {
        /** Looks through the cause chain by exception type name and message words only, so it is testable without the SDK. */
        /** The plain line for a failed ask. It says what failed. It is shown as an error, never as Pomo's answer. */
        fun line(f: CloudFail): String = when (f) {
            DENIED -> "The cloud turned this copy of the app away, so I can't answer. That is a setup problem (App Check), not your question."
            OFFLINE -> "I can't reach the internet right now."
            QUOTA -> "The cloud helper is out of its free allowance for now. Try again later."
            TIMEOUT -> "The cloud took too long to answer. Nothing was changed."
            MODEL -> "The cloud helper's model isn't available for this project."
            OTHER -> "The cloud helper failed. Nothing was changed."
        }

        fun of(e: Throwable): CloudFail {
            var t: Throwable? = e
            val seen = StringBuilder()
            repeat(5) { val x = t ?: return@repeat; seen.append(x.javaClass.simpleName).append(' ').append(x.message.orEmpty()).append(' '); t = x.cause }
            val s = seen.toString().lowercase()
            return when {
                "unknownhost" in s || "unable to resolve" in s || "unavailable" in s && "network" in s || "connectexception" in s || "sockettimeout" in s && "connect" in s -> OFFLINE
                "app check" in s || "appcheck" in s || "permission_denied" in s || "permission denied" in s || "api key" in s || "api_key" in s ||
                    "403" in s || "401" in s || "unauthenticated" in s || "ipratelimit" in s -> DENIED
                "quota" in s || "429" in s || "resource_exhausted" in s || "rate limit" in s -> QUOTA
                "timeout" in s || "timed out" in s -> TIMEOUT
                "not found" in s || "404" in s || "not_found" in s || "serviceDisabled".lowercase() in s || "has not been used" in s || "unsupported" in s -> MODEL
                else -> OTHER
            }
        }
    }
}

/**
 * Runs one cloud call with a time limit. A timeout or any other failure gives [fail] with the reason, so a stalled
 * request never leaves "Sending" on screen and a failure is never mistaken for an answer. A cancel from the caller still passes through.
 */
object CloudGuard {
    suspend fun <T> runOr(ms: Long, fail: (CloudFail) -> T, block: suspend () -> T): T = try {
        withTimeout(ms) { block() }
    } catch (e: TimeoutCancellationException) {
        AiDiag.d { "cloud call timed out after $ms ms" }
        fail(CloudFail.TIMEOUT)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        AiDiag.d { "cloud call failed: " + AiDiag.why(e) + " => " + CloudFail.of(e) }
        fail(CloudFail.of(e))
    }

    suspend fun <T> run(ms: Long, fail: () -> T, block: suspend () -> T): T = runOr(ms, { fail() }, block)
}
