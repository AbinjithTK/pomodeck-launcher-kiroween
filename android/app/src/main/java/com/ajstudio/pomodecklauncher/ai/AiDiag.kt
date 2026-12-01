package com.ajstudio.pomodecklauncher.ai

import android.content.Context
import android.util.Log
import com.ajstudio.pomodecklauncher.BuildConfig

/**
 * Trace of which lane answered a chat ask, tag "PomoAi". On in debug builds, or in a build made with -PaiDiag=true.
 * Never logs the person's text, only lane names, model names, sources and exception types. Silent in a normal release. Uses Log.w because the release rules strip Log.v/d/i; with `on` false nothing is ever written.
 */
object AiDiag {
    const val TAG = "PomoAi"
    val on: Boolean get() = BuildConfig.DEBUG || BuildConfig.AI_DIAG

    inline fun d(msg: () -> String) {
        // Log is not available in plain JVM tests; a trace must never break a call.
        if (on) try { Log.w(TAG, msg()) } catch (e: RuntimeException) { }
    }

    /** Exception type plus a short, cut message. The message can name a service, never the person's words. */
    fun why(e: Throwable): String {
        var t: Throwable? = e
        val parts = ArrayList<String>()
        repeat(4) { val x = t ?: return@repeat; parts += x.javaClass.simpleName + ":" + (x.message ?: "").replace('\n', ' ').take(160); t = x.cause }
        return parts.joinToString(" <- ")
    }

    /** Row count of every table, to prove an update kept the phone's data. Counts only, no content. */
    fun rowCounts(c: Context) {
        if (!on) return
        runCatching {
            val db = com.ajstudio.pomodecklauncher.data.SqliteUsageStore.get(c).readableDatabase
            val names = ArrayList<String>()
            db.rawQuery("SELECT name FROM sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite_%' AND name NOT LIKE 'android_%' ORDER BY name", null)
                .use { while (it.moveToNext()) names += it.getString(0) }
            val out = names.joinToString(" ") { n -> db.rawQuery("SELECT COUNT(*) FROM `$n`", null).use { cur -> cur.moveToFirst(); n + "=" + cur.getLong(0) } }
            Log.w(TAG, "rows: $out")
        }.onFailure { Log.w(TAG, "rows failed: " + why(it)) }
    }
}
