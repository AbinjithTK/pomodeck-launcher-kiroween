package com.ajstudio.pomodecklauncher.widget.smart

import com.ajstudio.pomodecklauncher.widget.WidgetCalc
import org.json.JSONArray
import org.json.JSONObject

/** One field of a real answer: a JSON pointer, its type (text, num, bool, list) and at most one sample value. */
data class ShapeField(val ptr: String, val type: String, val sample: String?)

/**
 * The shape of a real answer, for the model that writes the field mapping: pointers, types and one sample value each.
 * A list contributes only its first item (written with index 0), never more. Samples are cut short. A pointer is always a valid
 * RFC 6901 pointer, so the model can paste it into a `map` entry.
 */
object Shapes {
    const val MAX_FIELDS = 40
    const val MAX_DEPTH = 4
    const val SAMPLE_CHARS = 24
    private val KEY_RE = Regex("^[A-Za-z0-9_.-]{1,40}$")

    fun of(root: Any, withSamples: Boolean): List<ShapeField> {
        val out = ArrayList<ShapeField>()
        fun add(ptr: String, type: String, v: Any?) {
            if (out.size >= MAX_FIELDS || ptr.isEmpty()) return
            out += ShapeField(ptr, type, if (withSamples) sample(v) else null)
        }
        fun walk(v: Any?, ptr: String, depth: Int) {
            if (out.size >= MAX_FIELDS) return
            when (v) {
                is JSONObject -> if (depth < MAX_DEPTH) for (k in v.keys().asSequence().sorted()) if (KEY_RE.matches(k)) walk(v.opt(k), "$ptr/$k", depth + 1)
                is JSONArray -> {
                    add(ptr, "list", null)
                    if (depth < MAX_DEPTH && v.length() > 0) walk(v.opt(0), "$ptr/0", depth + 1)
                }
                is String -> add(ptr, "text", v)
                is Boolean -> add(ptr, "bool", v)
                is Number -> add(ptr, "num", v)
            }
        }
        walk(root, "", 0)
        return out
    }

    private fun sample(v: Any?): String? = when (v) {
        is String -> v.filter { !it.isISOControl() }.trim().take(SAMPLE_CHARS)
        is Number -> WidgetCalc.numText(v.toDouble())
        is Boolean -> v.toString()
        else -> null
    }

    /** `ptr:type=sample`, one line per field, for the prompt. */
    fun lines(f: List<ShapeField>): List<String> = f.map { it.ptr + ":" + it.type + (it.sample?.let { s -> "=$s" } ?: "") }
}

/** A place the person named: the name as typed, and where it is. */
data class Place(val name: String, val lat: Double, val lon: Double, val label: String = name) {
    fun latText() = String.format(java.util.Locale.ROOT, "%.2f", lat)
    fun lonText() = String.format(java.util.Locale.ROOT, "%.2f", lon)
}

/** Finding the city in the words, and the fact that remembers it. */
object PlaceText {
    const val FACT_PREFIX = "Home city: "
    const val LAT = "@LAT"
    const val LON = "@LON"
    private val STOP = setOf("and", "with", "plus", "then", "that", "which", "showing", "shows", "on", "to", "widget", "weather", "today", "now")

    /** "weather for Kochi", "sunrise in New Delhi and the dollar rate". The words after for, in or at that start with a capital. Null when there is none. */
    fun fromAsk(ask: String): String? {
        val m = Regex("""\b(?:for|in|at|of|near)\s+(?:the\s+)?(?:city\s+of\s+)?([A-Z][A-Za-z.'-]*(?:\s+[A-Z][A-Za-z.'-]*){0,2})""").findAll(ask).lastOrNull() ?: return null
        val words = m.groupValues[1].split(Regex("\\s+")).takeWhile { it.lowercase() !in STOP }
        return words.joinToString(" ").trim().takeIf { it.length in 2..40 }
    }

    fun fromFacts(facts: List<String>): String? =
        facts.firstOrNull { it.startsWith(FACT_PREFIX, ignoreCase = true) }?.substring(FACT_PREFIX.length)?.trim()?.takeIf { it.isNotEmpty() }

    fun fact(city: String) = FACT_PREFIX + city.trim().take(40)

    /** The model is told to write the placeholders, so a place read from memory never goes to the cloud. The phone fills them in here. */
    fun fill(specText: String, p: Place?): String =
        if (p == null) specText else specText.replace(LAT, p.latText()).replace(LON, p.lonText())

    /** The reply of the place search: the first result, or null. */
    /** The name to search for: "Kochi, India" searches "Kochi" and keeps only results in a country that matches "India". */
    fun searchName(asked: String): String = asked.substringBefore(',').trim()
    private fun countryHint(asked: String): String? = asked.substringAfter(',', "").trim().lowercase().takeIf { it.isNotEmpty() }

    private fun plain(s: String) = java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "").lowercase().trim()

    /**
     * The place a name most likely means. Many towns share a name (Kochi is a city in India and one in Japan), so the results are filtered by a country
     * the person wrote after a comma, then the most populous exact-name match wins. The label (town, region, country) is shown, so a wrong guess is visible.
     */
    fun parseGeocode(root: Any, asked: String): Place? {
        val arr = (root as? JSONObject)?.optJSONArray("results") ?: return null
        val all = (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }.filter { r ->
            val lat = r.optDouble("latitude", Double.NaN); val lon = r.optDouble("longitude", Double.NaN)
            !lat.isNaN() && !lon.isNaN() && lat in -90.0..90.0 && lon in -180.0..180.0
        }
        if (all.isEmpty()) return null
        val hint = countryHint(asked)
        val inCountry = if (hint == null) all else all.filter { r -> plain(r.optString("country")).contains(plain(hint)) || r.optString("country_code").equals(hint, true) }.ifEmpty { all }
        val name = plain(searchName(asked))
        val exact = inCountry.filter { plain(it.optString("name")) == name }.ifEmpty { inCountry }
        val r = exact.maxByOrNull { it.optDouble("population", 0.0) } ?: return null
        val label = listOf(r.optString("name"), r.optString("admin1"), r.optString("country")).filter { it.isNotBlank() }.distinct().joinToString(", ")
        return Place(searchName(asked), r.getDouble("latitude"), r.getDouble("longitude"), label.ifBlank { searchName(asked) })
    }
}
