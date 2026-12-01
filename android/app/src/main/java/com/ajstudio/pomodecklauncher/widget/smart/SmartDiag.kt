package com.ajstudio.pomodecklauncher.widget.smart

import android.content.Context
import com.ajstudio.pomodecklauncher.ai.AiConfig
import com.ajstudio.pomodecklauncher.ai.AiDiag
import com.ajstudio.pomodecklauncher.widget.connector.Connection

/**
 * Diagnosis builds only: builds two real widgets end to end against the live cloud model and the live data services, with fixed test
 * sentences, and logs what was chosen, each test call's result, how many tries it took, the fields bound and the values rendered.
 * Connections are made in memory, so nothing is saved on the phone and no widget is created.
 */
object SmartDiag {
    val ASKS = listOf(
        "weather and sunrise for Kochi" to "Kochi",
        "price of USD in INR" to "",
    )

    suspend fun run(ctx: Context) {
        if (!AiDiag.on) return
        for ((ask, city) in ASKS) {
            val base = SmartRuntime.deps(ctx, com.ajstudio.pomodecklauncher.data.SqliteUsageStore.get(ctx)) { AiDiag.d { "smartdiag progress: $it" } }
            val deps = SmartDeps(
                catalogue = base.catalogue, model = base.model, geocode = base.geocode, probe = base.probe,
                connect = { es -> es.associate { it.id to Connection(Connection.newId(), Connection.HTTP, it.name, it.baseUrl, it.host, it.auth, it.authName, "", System.currentTimeMillis()) } },
                fetcher = base.fetcher, progress = base.progress,
            )
            val b = SmartBuild(deps, AiConfig.build)
            val chosen = b.choose(ask)
            AiDiag.d { "smartdiag: '$ask' chosen=${chosen.map { it.id }}" }
            val out = b.run(ask, chosen, city.ifBlank { null })
            val t = out.trace
            AiDiag.d { "smartdiag: place=${t.place?.let { it.name + " " + it.latText() + "," + it.lonText() }} probes=${t.probes} tries=${t.tries}" }
            when (out) {
                is SmartResult.Ready -> AiDiag.d { "smartdiag READY '$ask': bound=${t.bound.map { it.call + ":" + it.target + "=" + it.value }} rendered=${t.rendered} sources=${out.sources}" }
                is SmartResult.Failed -> AiDiag.d { "smartdiag FAILED '$ask': ${out.line} errors=${t.errors}" }
            }
        }
    }
}
