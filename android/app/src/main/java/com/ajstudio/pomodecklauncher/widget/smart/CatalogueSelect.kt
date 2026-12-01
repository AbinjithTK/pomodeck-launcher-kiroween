package com.ajstudio.pomodecklauncher.widget.smart

import com.ajstudio.pomodecklauncher.widget.store.StoreEntry

/**
 * Which store entries a widget idea needs. Whole words only, one hit per concept, so "heart rate" never picks Exchange rates and
 * "sunday" never picks Sunrise and sunset. Pure: the catalogue comes in as a list.
 */
object CatalogueSelect {
    const val MAX = 3

    /** Words that name each store entry's data. An entry the table does not know falls back to the words of its own name. */
    private val CONCEPTS: Map<String, Set<String>> = mapOf(
        "weather" to setOf("weather", "temperature", "temp", "forecast", "rain", "raining", "wind", "windy", "humidity", "humid", "climate", "sky", "celsius", "fahrenheit", "cloudy", "sunny", "hot", "cold"),
        "air_quality" to setOf("air", "aqi", "pollution", "polluted", "pm25", "smog", "dust", "breathe", "breathing"),
        "exchange_rates" to setOf("currency", "currencies", "exchange", "forex", "dollar", "dollars", "rupee", "rupees", "euro", "euros", "pound", "pounds", "yen", "dirham", "usd", "inr", "eur", "gbp", "jpy", "aud", "cad", "chf", "cny", "aed", "sgd", "sar", "myr"),
        "public_holidays" to setOf("holiday", "holidays", "festival", "festivals", "vacation"),
        "earthquakes" to setOf("earthquake", "earthquakes", "quake", "quakes", "seismic", "tremor", "tremors"),
        "sun_times" to setOf("sunrise", "sunset", "sunrises", "sunsets", "dawn", "dusk", "daylight", "moon", "twilight"),
    )

    private val SPLIT = Regex("[^a-z0-9]+")

    fun words(ask: String): Set<String> = ask.lowercase().split(SPLIT).filter { it.isNotEmpty() }.toSet()

    private fun keywords(e: StoreEntry): Set<String> =
        CONCEPTS[e.id] ?: words(e.name).filter { it.length >= 4 }.toSet()

    /** The entries the idea names, best match first, at most [MAX]. Empty when nothing in the store fits. */
    fun pick(ask: String, catalogue: List<StoreEntry>): List<StoreEntry> {
        val w = words(ask)
        return catalogue
            .map { e -> e to keywords(e).count { it in w } }
            .filter { it.second > 0 }
            .sortedByDescending { it.second }
            .take(MAX)
            .map { it.first }
    }

    /** Ids the model named, kept only when they are real catalogue ids, each once. A guess the catalogue does not hold is dropped. */
    fun fromIds(ids: List<String>, catalogue: List<StoreEntry>): List<StoreEntry> =
        ids.map { it.trim().lowercase() }.distinct().mapNotNull { id -> catalogue.firstOrNull { it.id == id } }.take(MAX)

    /** The fallback question for the model: the catalogue's ids and one-line summaries, then the idea. No personal data goes in. */
    fun pickPrompt(ask: String, catalogue: List<StoreEntry>): String =
        "Pick the data services a phone widget needs for the request. Reply with only a JSON list of ids, like [\"weather\"], or [] when none fits.\n" +
            catalogue.joinToString("\n") { "- ${it.id}: ${it.summary}" } + "\nRequest: " + ask.filter { !it.isISOControl() }.take(200)

    fun parseIds(reply: String): List<String> {
        val a = reply.indexOf('['); val b = reply.lastIndexOf(']')
        if (a < 0 || b <= a) return emptyList()
        return try {
            val arr = org.json.JSONArray(reply.substring(a, b + 1))
            (0 until arr.length()).mapNotNull { (arr.opt(it) as? String) }
        } catch (_: org.json.JSONException) { emptyList() }
    }

    /** True when the entry's settings take a place, so the widget needs a city. */
    fun needsPlace(e: StoreEntry): Boolean = e.paths.any { p -> p.query.any { q -> q.substringBefore('=').trim().lowercase() in LAT_NAMES } }

    val LAT_NAMES = setOf("latitude", "lat")
    val LON_NAMES = setOf("longitude", "lng", "lon")
}
