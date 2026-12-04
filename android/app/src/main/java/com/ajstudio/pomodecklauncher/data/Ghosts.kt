package com.ajstudio.pomodecklauncher.data

import android.app.AppOpsManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Process
import android.provider.Settings
import com.ajstudio.pomodecklauncher.domain.Graveyard

/**
 * Ghost apps: apps you have not opened for a while fade to a ghost in their own spot.
 * Needs Usage Access (opt-in). Without it there are no ghosts and nothing else changes.
 * All of this runs and stays on the phone.
 */
object Ghosts {
    const val GHOST_AFTER_DAYS = 21
    private const val DAY = 24L * 60 * 60 * 1000

    fun hasAccess(c: Context): Boolean {
        val ops = c.getSystemService(AppOpsManager::class.java)
        val mode = ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), c.packageName)
        return mode == AppOpsManager.MODE_ALLOWED
    }

    fun accessIntent(c: Context): Intent =
        Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS, Uri.parse("package:" + c.packageName))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    /** packageName -> last time used (0 = not in the last 60 days). Only ghost-worthy apps. */
    fun find(c: Context, apps: List<AppEntry>): Map<String, Long> {
        if (!hasAccess(c)) return emptyMap()
        val now = System.currentTimeMillis()
        val usm = c.getSystemService(UsageStatsManager::class.java)
        val stats = usm.queryAndAggregateUsageStats(now - 60 * DAY, now)
        val kept = keptSet(c)
        val pm = c.packageManager
        val cutoff = now - GHOST_AFTER_DAYS * DAY
        // Only judge once the phone has kept usage history for longer than the cut-off. A new phone, a reset or a fresh
        // Usage access grant has days of history at most, and every app would look unused.
        // The oldest real open of any app is the proof; a bucket's start time is not, it can predate any data.
        // Only apps the person can open count; a system setup service can show an old open on a phone nobody has used.
        val own = apps.map { it.component.packageName }.toSet()
        val since = stats.filterKeys { it in own && it != c.packageName }.values.map { it.lastTimeUsed }.filter { it > 0L }.minOrNull() ?: now
        if (!com.ajstudio.pomodecklauncher.domain.Graveyard.historyLongEnough(since, now)) return emptyMap()
        val out = HashMap<String, Long>()
        for (app in apps) {
            val pkg = app.component.packageName
            if (pkg in kept) continue
            // A newly installed app is not a ghost just because it has no history yet.
            val installed = runCatching { pm.getPackageInfo(pkg, 0).firstInstallTime }.getOrDefault(0L)
            if (installed > cutoff) continue
            val last = stats[pkg]?.lastTimeUsed ?: 0L
            if (last < cutoff) out[pkg] = last
        }
        return out
    }

    /** Apps resting in the graveyard: unused for 21 days or more, looking back a year. Empty without Usage access. */
    fun graves(c: Context, apps: List<AppEntry>): List<Graveyard.Grave> {
        if (!hasAccess(c)) return emptyList()
        val now = System.currentTimeMillis()
        val usm = c.getSystemService(UsageStatsManager::class.java)
        val stats = usm.queryAndAggregateUsageStats(now - 365 * DAY, now)
        val kept = keptSet(c)
        val pm = c.packageManager
        val out = ArrayList<Graveyard.Grave>()
        for (app in apps) {
            val pkg = app.component.packageName
            if (pkg == c.packageName) continue
            val installed = runCatching { pm.getPackageInfo(pkg, 0).firstInstallTime }.getOrDefault(0L)
            val last = stats[pkg]?.lastTimeUsed ?: 0L
            if (Graveyard.isUnused(last, installed, now, pkg in kept)) out.add(Graveyard.Grave(pkg, app.label, last, sizeOf(c, pkg)))
        }
        return Graveyard.sorted(out)
    }

    /** App, data and cache bytes for one app. Usage access is enough to read another app's size. -1 if the phone refuses. */
    private fun sizeOf(c: Context, pkg: String): Long = runCatching {
        val ssm = c.getSystemService(android.app.usage.StorageStatsManager::class.java)
        val s = ssm.queryStatsForPackage(android.os.storage.StorageManager.UUID_DEFAULT, pkg, Process.myUserHandle())
        s.appBytes + s.dataBytes + s.cacheBytes
    }.getOrDefault(-1L)

    /** "Bring back": the user wants this app solid even if it stays unused. */
    fun keep(c: Context, pkg: String) {
        prefs(c).edit().putStringSet("kept", keptSet(c) + pkg).apply()
    }

    /** Part of "delete everything": forget which apps were kept solid. */
    fun forgetKept(c: Context) = prefs(c).edit().remove("kept").apply()

    fun uninstallIntent(pkg: String): Intent =
        Intent(Intent.ACTION_DELETE, Uri.parse("package:$pkg")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun offerDismissed(c: Context) = prefs(c).getBoolean("offer_dismissed", false)
    fun dismissOffer(c: Context) = prefs(c).edit().putBoolean("offer_dismissed", true).apply()

    private fun keptSet(c: Context): Set<String> = prefs(c).getStringSet("kept", emptySet()) ?: emptySet()
    private fun prefs(c: Context) = c.getSharedPreferences("ghosts", Context.MODE_PRIVATE)

    /** What a ghost prompt can say: the app name and the month it was last opened. No sentence; Pomo words it live. */
    fun facts(label: String, lastUsed: Long): Map<String, String> =
        if (lastUsed == 0L) mapOf("label" to label)
        else mapOf("label" to label, "month" to java.text.SimpleDateFormat("MMMM", java.util.Locale.getDefault()).format(java.util.Date(lastUsed)))
}
