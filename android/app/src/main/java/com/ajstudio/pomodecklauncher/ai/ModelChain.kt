package com.ajstudio.pomodecklauncher.ai

import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout

/**
 * The cloud models, in the order they are tried. The first is the main model (Remote Config `cloud_model`), then the
 * fallbacks (Remote Config `cloud_fallback_models`, a comma list, or local.properties `firebase.cloudFallbacks`).
 *
 * When a model answers "over quota" or "too many requests" it rests for a while and the next one is tried at once, so
 * one tired model never breaks chat. A model the project cannot use (wrong name, not served) rests for six hours.
 * Rests only live in memory: a restart tries the main model again.
 */
object ModelChain {
    /** A first quota hit rests a model for a minute (per-minute limits). Hits again soon after mean a daily limit, so the rest grows. */
    val QUOTA_RESTS_MS = longArrayOf(65_000L, 30 * 60_000L, 6 * 3600_000L)
    const val MODEL_REST_MS = 6 * 3600_000L
    /** A model that has been fine for this long is forgiven its earlier quota hits. */
    const val FORGIVE_MS = 3 * 3600_000L

    @Volatile var clock: () -> Long = { System.currentTimeMillis() }

    private class Rest(val until: Long, val strikes: Int, val at: Long)
    private val rests = ConcurrentHashMap<String, Rest>()

    /** The full list: main model first, then fallbacks, blanks and repeats removed. */
    fun all(primary: String, fallbacks: List<String>): List<String> =
        (listOf(primary) + fallbacks).map { it.trim() }.filter { it.isNotEmpty() }.distinct()

    fun parse(raw: String?): List<String> = raw.orEmpty().split(',', ';', ' ', '\n').map { it.trim() }.filter { it.isNotEmpty() }

    /** The models to try now, in order. When every model rests, all are tried anyway (the soonest awake first), so a call is never refused outright. */
    fun order(primary: String, fallbacks: List<String>): List<String> {
        val list = all(primary, fallbacks)
        val now = clock()
        val awake = list.filter { (rests[it]?.until ?: 0L) <= now }
        return awake.ifEmpty { list.sortedBy { rests[it]?.until ?: 0L } }
    }

    fun current(): List<String> = order(AiConfig.routing.cloudModel, AiConfig.fallbacks)

    /** True for the failures another model may not have: quota, rate limit, or a model this project cannot use. */
    fun worthNext(f: CloudFail) = f == CloudFail.QUOTA || f == CloudFail.MODEL

    fun rest(model: String, f: CloudFail) {
        val now = clock()
        when (f) {
            CloudFail.QUOTA -> {
                val prev = rests[model]
                val strikes = if (prev != null && now - prev.at < FORGIVE_MS) prev.strikes + 1 else 1
                val ms = QUOTA_RESTS_MS[(strikes - 1).coerceAtMost(QUOTA_RESTS_MS.lastIndex)]
                rests[model] = Rest(now + ms, strikes, now)
            }
            CloudFail.MODEL -> rests[model] = Rest(now + MODEL_REST_MS, 0, now)
            else -> Unit
        }
    }

    fun resting(model: String) = (rests[model]?.until ?: 0L) > clock()

    fun reset() = rests.clear()

    /**
     * Runs [block] on each model of [models] in turn until one answers. Each try has its own [ms] time limit. Quota and
     * model failures move on to the next model; any other failure (offline, App Check, timeout) stops at once, because
     * another model would fail the same way. When every model is over quota the reason given is QUOTA.
     */
    suspend fun <T> run(ms: Long, models: List<String>, fail: (CloudFail) -> T, block: suspend (String) -> T): T {
        var last = CloudFail.OTHER
        for (m in models) {
            try {
                return withTimeout(ms) { block(m) }
            } catch (e: TimeoutCancellationException) {
                AiDiag.d { "cloud call timed out after $ms ms on $m" }
                return fail(CloudFail.TIMEOUT)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val f = CloudFail.of(e)
                AiDiag.d { "cloud call failed on $m: " + AiDiag.why(e) + " => " + f }
                if (!worthNext(f)) return fail(f)
                rest(m, f); if (last != CloudFail.QUOTA) last = f
                AiDiag.d { "switching model: $m rests ($f)" }
            }
        }
        return fail(last)
    }

    suspend fun <T> run(ms: Long, fail: (CloudFail) -> T, block: suspend (String) -> T): T = run(ms, current(), fail, block)
}
