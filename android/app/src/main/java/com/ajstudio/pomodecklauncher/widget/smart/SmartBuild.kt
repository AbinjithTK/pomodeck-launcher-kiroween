package com.ajstudio.pomodecklauncher.widget.smart

import com.ajstudio.pomodecklauncher.widget.BuildCfg
import com.ajstudio.pomodecklauncher.widget.BuildCopy
import com.ajstudio.pomodecklauncher.widget.BuildFail
import com.ajstudio.pomodecklauncher.widget.ModelReply
import com.ajstudio.pomodecklauncher.widget.ReplyJson
import com.ajstudio.pomodecklauncher.widget.SpecError
import com.ajstudio.pomodecklauncher.widget.ValidationResult
import com.ajstudio.pomodecklauncher.widget.WState
import com.ajstudio.pomodecklauncher.widget.WidgetPrompts
import com.ajstudio.pomodecklauncher.widget.WidgetSpec
import com.ajstudio.pomodecklauncher.widget.WidgetValidator
import com.ajstudio.pomodecklauncher.widget.connector.CallFetcher
import com.ajstudio.pomodecklauncher.widget.connector.ConnFail
import com.ajstudio.pomodecklauncher.widget.connector.ConnShape
import com.ajstudio.pomodecklauncher.widget.connector.Connection
import com.ajstudio.pomodecklauncher.widget.store.StoreCatalogue
import com.ajstudio.pomodecklauncher.widget.store.StoreEntry
import java.time.ZoneId

/** What one real test call said. [root] is the parsed answer (kept on the phone), [fail] is why there is none. */
class Probe(val entry: StoreEntry, val root: Any?, val fail: ConnFail?) {
    val ok get() = fail == null && root != null
    /** "200" for an answer, else the plain failure code, for the log. */
    val status get() = if (ok) "200" else (fail?.code ?: "none")
}

/** Everything the builder needs from the phone. Tests give fakes; the app gives the real network, the real saved connections and the real model. */
class SmartDeps(
    val catalogue: List<StoreEntry>,
    val model: suspend (String) -> ModelReply,
    /** Looks a city up. Null when it is not found or the service did not answer. */
    val geocode: suspend (String) -> Place?,
    /** One real call to the entry's first path, with the place filled in for entries that take one. Goes through the host guard. */
    val probe: suspend (StoreEntry, Place?) -> Probe,
    /** The saved connection for each entry, adding it first when it is missing (the caller has already had the person's yes). */
    val connect: (List<StoreEntry>) -> Map<String, Connection>,
    /** The fetcher a placed widget would use, over those connections. */
    val fetcher: (WidgetSpec, Collection<Connection>) -> CallFetcher,
    val progress: (String) -> Unit = {},
    val now: () -> Long = System::currentTimeMillis,
    val zone: ZoneId = ZoneId.systemDefault(),
)

/** What the log shows: the choices, each call's status, how many tries, and the values the fields really got. */
class SmartTrace(
    val chosen: List<String>, val place: Place?, val probes: List<String>, val tries: Int,
    val bound: List<Bound>, val rendered: List<String>, val errors: List<String>,
)

sealed class SmartResult(val trace: SmartTrace) {
    class Ready(val json: String, val spec: WidgetSpec, val state: WState, val sources: List<String>, trace: SmartTrace) : SmartResult(trace)
    /** [line] says what failed, in plain words. The caller shows it as a plain card. No widget is made. */
    class Failed(val line: String, trace: SmartTrace) : SmartResult(trace)
}

/**
 * The intelligent builder: choose store entries, make one real test call each, give the model only the answer's shape, write the spec,
 * run it once against the live answers, repair twice at most, otherwise fail plainly. Never returns a mock widget.
 */
class SmartBuild(private val d: SmartDeps, private val cfg: BuildCfg) {
    companion object {
        const val REPAIRS = 2
        const val CHECKING = "Checking data"
        const val BUILDING = "Building"
        const val TESTING = "Testing with live data"
        const val FIXING = "Fixing a detail"

        /** The line for a data service that did not answer. */
        fun probeLine(name: String, f: ConnFail?) = "$name did not answer (${f?.code ?: "no reply"}), so I made no widget. Nothing was changed."
    }

    /** The entries this idea needs, from the words, else from the model's pick. */
    suspend fun choose(ask: String): List<StoreEntry> {
        val byWords = CatalogueSelect.pick(ask, d.catalogue)
        if (byWords.isNotEmpty() || d.catalogue.isEmpty()) return byWords
        val r = d.model(CatalogueSelect.pickPrompt(ask, d.catalogue))
        return if (r.fail != null) emptyList() else CatalogueSelect.fromIds(CatalogueSelect.parseIds(r.text), d.catalogue)
    }

    suspend fun run(ask: String, entries: List<StoreEntry>, city: String?): SmartResult {
        val chosen = entries.map { it.id }
        fun fail(line: String, probes: List<String> = emptyList(), place: Place? = null, tries: Int = 0, errors: List<String> = emptyList()) =
            SmartResult.Failed(line, SmartTrace(chosen, place, probes, tries, emptyList(), emptyList(), errors))
        if (entries.isEmpty()) return fail("I could not match that to any data service I can read.")
        entries.firstOrNull { it.keyNeeded }?.let { return fail("${it.name} needs a key. Add it from the Store first, then ask again.") }

        // The place: a city typed or remembered, found by a real lookup. Never a silent location read.
        var place: Place? = null
        if (entries.any { CatalogueSelect.needsPlace(it) }) {
            if (city.isNullOrBlank()) return fail("Which city should this use?")
            place = d.geocode(city)
            if (place == null) return fail("I could not find a place called $city. Try the name with its country.")
        }

        d.progress(CHECKING)
        // One real test call per entry first. Connections are only added once every one of them answered.
        val probes = ArrayList<Probe>()
        for (e in entries) {
            val p = d.probe(e, place)
            probes += p
            if (!p.ok) return fail(probeLine(e.name, p.fail), probes.map { it.entry.id + "=" + it.status }, place)
        }
        val probeLog = probes.map { it.entry.id + "=" + it.status }
        val conns = d.connect(entries)

        val shapes = probes.map { p ->
            val e = p.entry
            // A sample value is only offered for a service whose answer is public data from the bundled catalogue. A saved connection with a key gets names and types only.
            val fields = Shapes.of(p.root!!, withSamples = !e.keyNeeded).map { it.ptr to (it.type + (it.sample?.let { s -> "=$s" } ?: "")) }
            ConnShape(conns.getValue(e.id).id, e.host, "http", listOf(e.paths.first().path), fields, emptyList(), howToAsk(e))
        }
        val w = if (entries.size > 1) 4 else 2
        val h = 2
        val ids = conns.values.map { it.id }.toSet()

        var prompt = WidgetPrompts.build(ask, w, h, shapes) + placeNote(place)
        var lastErrors: List<SpecError> = emptyList()
        var lastSig: Set<String>? = null
        for (n in 1..(1 + REPAIRS)) {
            d.progress(if (n == 1) BUILDING else FIXING)
            val reply = d.model(prompt)
            if (reply.fail != null) return fail(BuildCopy.line(reply.fail), probeLog, place, n - 1)
            val found = ReplyJson.find(reply.text)
            if (found is ReplyJson.Found.Cut) return fail(BuildCopy.line(BuildFail.TOO_LONG), probeLog, place, n)
            // [raw] keeps the placeholders: a repair request carries it, so the city's numbers never go back to the cloud.
            val raw = (found as? ReplyJson.Found.Json)?.text ?: reply.text.take(WidgetPrompts.MAX_SPEC_IN_REPAIR)
            val text = PlaceText.fill(raw, place)
            val v: ValidationResult = if (found is ReplyJson.Found.Json) WidgetValidator.validate(text)
                else ValidationResult(listOf(SpecError("E_JSON", "$", "not a JSON object")), null)
            var errors: List<SpecError> = v.errors
            val spec = v.spec
            if (v.ok && spec != null && text.toByteArray(Charsets.UTF_8).size <= cfg.specMaxBytes) {
                d.progress(TESTING)
                val live = LiveCheck.run(spec, ids, d.fetcher(spec, conns.values), d.now(), d.zone)
                if (live.ok) {
                    // The place as found is shown too, so a wrong guess for a shared name can be seen and fixed.
                    val sources = entries.map { it.name } + listOfNotNull(place?.label)
                    return SmartResult.Ready(text, spec, live.state!!, sources, SmartTrace(chosen, place, probeLog, n, live.bound, live.rendered, emptyList()))
                }
                errors = live.errors
            } else if (v.ok) errors = listOf(SpecError("E_SIZE", "$", "too big"))
            lastErrors = errors
            // Stops early only when the model gave the same spec again with the same problems; a different spec is a real new try.
            val sig = errors.map { it.code + " " + it.path + " " + it.reason }.toSet() + ("spec" + raw.hashCode())
            if (n == 1 + REPAIRS || sig == lastSig) break
            lastSig = sig
            prompt = WidgetPrompts.repair(ask, w, h, raw, errors, shapes) + placeNote(place)
        }
        val why = lastErrors.take(2).joinToString("; ") { it.reason }.take(160)
        return fail("I could not build a widget that works with live data (${why.ifBlank { "unknown" }}). Nothing was made.", probeLog, place, 1 + REPAIRS, lastErrors.map { it.toString() })
    }

    /** How to ask this service, with the place as placeholders the phone fills in. The model never sees a remembered city. */
    internal fun howToAsk(e: StoreEntry): String {
        val p = e.paths.first()
        val q = p.query.joinToString(", ") { s ->
            val k = s.substringBefore('=').trim(); val v = s.substringAfter('=').trim()
            val lit = when (k.lowercase()) { in CatalogueSelect.LAT_NAMES -> PlaceText.LAT; in CatalogueSelect.LON_NAMES -> PlaceText.LON; else -> v }
            "\"$k='$lit\""
        }
        return "path ${p.path} with query [$q]. ${e.hint}".take(400)
    }

    private fun placeNote(p: Place?) = if (p == null) "" else
        "\nPlace: write the latitude as the literal ${PlaceText.LAT} and the longitude as ${PlaceText.LON} exactly, in the settings that take a place. The phone fills in the real numbers.\n"
}
