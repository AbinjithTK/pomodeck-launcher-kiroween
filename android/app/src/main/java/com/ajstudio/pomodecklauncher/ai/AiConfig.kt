package com.ajstudio.pomodecklauncher.ai

import android.util.Log
import com.ajstudio.pomodecklauncher.BuildConfig
import com.ajstudio.pomodecklauncher.domain.LiveCfg
import com.ajstudio.pomodecklauncher.widget.BuildCfg
import com.google.firebase.Firebase
import com.google.firebase.remoteconfig.FirebaseRemoteConfig
import com.google.firebase.remoteconfig.remoteConfig
import com.google.firebase.remoteconfig.remoteConfigSettings

/** Jobs that may use the cloud. A job not in the set stays on the phone. */
enum class Job(val key: String) { LINE("line"), ASK("ask"), CHAT("chat"), TASK("task"), WIDGET("widget") }

/** Plain values read from Remote Config. Sanitised in [Routing.of] so a bad value can never break the app. */
data class Routing(val cloudModel: String, val tokenCap: Int, val cloudJobs: Set<Job>, val widgetOn: Boolean = true) {
    /** The widget builder is on unless the list says "none" or "nowidget": a list published before widgets existed must not switch it off. */
    fun allows(job: Job) = if (job == Job.WIDGET) widgetOn else job in cloudJobs

    /** shortcut: 4 characters per token, a rough guess; use the SDK's countTokens if exact budgets matter. */
    fun fitsOnDevice(prompt: String) = prompt.length / 4 <= tokenCap

    companion object {
        const val KEY_MODEL = "cloud_model"
        const val KEY_TOKEN_CAP = "ondevice_prompt_token_cap"
        const val KEY_CLOUD_JOBS = "cloud_jobs"
        const val DEFAULT_TOKEN_CAP = 2500
        const val DEFAULT_JOBS = "line,ask,chat,task,widget"

        /** "none" turns the cloud off for every job. Blank or unknown words fall back to the default list. */
        fun parseJobs(csv: String): Set<Job> {
            val words = csv.lowercase().split(',').map { it.trim() }.filter { it.isNotEmpty() }
            if (words == listOf("none")) return emptySet()
            val jobs = Job.values().filter { it.key in words }.toSet()
            return if (jobs.isEmpty()) parseJobs(DEFAULT_JOBS) else jobs
        }

        fun of(model: String, cap: Long, jobs: String, defaultModel: String): Routing = Routing(
            cloudModel = model.trim().ifEmpty { defaultModel },
            tokenCap = if (cap in 200..8000) cap.toInt() else DEFAULT_TOKEN_CAP,
            cloudJobs = parseJobs(jobs),
            widgetOn = jobs.lowercase().split(',').map { it.trim() }.let { w -> w != listOf("none") && "nowidget" !in w },
        )

        const val KEY_W_MODEL = "widget_model"
        const val KEY_W_TOKENS = "widget_max_output_tokens"
        const val KEY_W_REPAIR = "widget_repair_max"
        const val KEY_W_CAP = "widget_daily_cap"
        const val KEY_W_BYTES = "widget_spec_max_bytes"
        const val KEY_W_SCHEMA = "widget_use_schema"
    }
}

/**
 * Firebase Remote Config for routing. Defaults live in code (the model name comes from local.properties through
 * BuildConfig), so the app behaves the same with no template published and with no network.
 * shortcut: a fetched value is used from the next time a model is built (the models are created on first use), not mid-session.
 */
object AiConfig {
    @Volatile var routing: Routing = Routing.of("", 0, Routing.DEFAULT_JOBS, BuildConfig.CLOUD_MODEL)
        private set

    /** The widget builder numbers. Defaults in code, so a blank or failed fetch never turns the builder off. */
    @Volatile var build: BuildCfg = BuildCfg.of("", 0, -1, -1, 0, BuildConfig.CLOUD_MODEL)
        private set

    /** Cloud models tried in order after the main one when it is over quota (see [ModelChain]). */
    const val KEY_FALLBACKS = "cloud_fallback_models"
    @Volatile var fallbacks: List<String> = ModelChain.parse(BuildConfig.CLOUD_FALLBACKS)
        private set

    /** Live line limits. Defaults in code; the cloud lane for haunt lines stays off until Remote Config turns it on. */
    @Volatile var live: LiveCfg = LiveCfg()
        private set

    /** Starts one fetch in the background. Never blocks and never throws; any failure leaves the defaults. */
    fun start() {
        runCatching {
            val rc = Firebase.remoteConfig
            rc.setConfigSettingsAsync(remoteConfigSettings {
                minimumFetchIntervalInSeconds = if (BuildConfig.DEBUG) 60 else 12 * 3600
                fetchTimeoutInSeconds = 10
            })
            rc.setDefaultsAsync(mapOf(
                Routing.KEY_MODEL to BuildConfig.CLOUD_MODEL,
                KEY_FALLBACKS to BuildConfig.CLOUD_FALLBACKS,
                Routing.KEY_TOKEN_CAP to Routing.DEFAULT_TOKEN_CAP.toLong(),
                Routing.KEY_CLOUD_JOBS to Routing.DEFAULT_JOBS,
                Routing.KEY_W_MODEL to "",
                Routing.KEY_W_TOKENS to BuildCfg.DEFAULT_TOKENS.toLong(),
                Routing.KEY_W_REPAIR to BuildCfg.DEFAULT_REPAIRS.toLong(),
                Routing.KEY_W_CAP to BuildCfg.DEFAULT_CAP.toLong(),
                Routing.KEY_W_BYTES to BuildCfg.DEFAULT_BYTES.toLong(),
                Routing.KEY_W_SCHEMA to false,
                LiveCfg.KEY_ON to true,
                LiveCfg.KEY_DEVICE_CAP to 60L,
                LiveCfg.KEY_CLOUD_CAP to 20L,
                LiveCfg.KEY_DEVICE_MS to 8000L,
                LiveCfg.KEY_CLOUD_MS to 8000L,
                LiveCfg.KEY_HAUNT_CLOUD to false,
            )).addOnCompleteListener { read(rc) } // last activated values, if any
            rc.fetchAndActivate().addOnCompleteListener { t ->
                if (t.isSuccessful) read(rc) else Log.i("AiConfig", "Remote Config fetch failed, keeping defaults")
            }
        }.onFailure { Log.i("AiConfig", "Remote Config not started, keeping defaults") }
    }

    private fun read(rc: FirebaseRemoteConfig) {
        runCatching {
            routing = Routing.of(rc.getString(Routing.KEY_MODEL), rc.getLong(Routing.KEY_TOKEN_CAP),
                rc.getString(Routing.KEY_CLOUD_JOBS), BuildConfig.CLOUD_MODEL)
            fallbacks = ModelChain.parse(rc.getString(KEY_FALLBACKS).ifBlank { BuildConfig.CLOUD_FALLBACKS })
            build = BuildCfg.of(rc.getString(Routing.KEY_W_MODEL).ifBlank { routing.cloudModel }, rc.getLong(Routing.KEY_W_TOKENS), rc.getLong(Routing.KEY_W_REPAIR),
                rc.getLong(Routing.KEY_W_CAP), rc.getLong(Routing.KEY_W_BYTES), routing.cloudModel, rc.getBoolean(Routing.KEY_W_SCHEMA))
            live = LiveCfg.of(rc.getBoolean(LiveCfg.KEY_ON), rc.getLong(LiveCfg.KEY_DEVICE_CAP), rc.getLong(LiveCfg.KEY_CLOUD_CAP),
                rc.getLong(LiveCfg.KEY_DEVICE_MS), rc.getLong(LiveCfg.KEY_CLOUD_MS), rc.getBoolean(LiveCfg.KEY_HAUNT_CLOUD))
        }
    }
}
