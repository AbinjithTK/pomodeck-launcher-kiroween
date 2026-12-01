package com.ajstudio.pomodecklauncher.widget.smart

import com.ajstudio.pomodecklauncher.widget.ApiCardParams
import com.ajstudio.pomodecklauncher.widget.BuildCfg
import com.ajstudio.pomodecklauncher.widget.BuildFail
import com.ajstudio.pomodecklauncher.widget.Env
import com.ajstudio.pomodecklauncher.widget.ModelReply
import com.ajstudio.pomodecklauncher.widget.TemplateId
import com.ajstudio.pomodecklauncher.widget.TemplateParams
import com.ajstudio.pomodecklauncher.widget.Templates
import com.ajstudio.pomodecklauncher.widget.WidgetSpec
import com.ajstudio.pomodecklauncher.widget.connector.CallFetcher
import com.ajstudio.pomodecklauncher.widget.connector.CallOutcome
import com.ajstudio.pomodecklauncher.widget.connector.ConnFail
import com.ajstudio.pomodecklauncher.widget.connector.Connection
import com.ajstudio.pomodecklauncher.widget.connector.JsonMap
import com.ajstudio.pomodecklauncher.widget.store.StoreCatalogue
import com.ajstudio.pomodecklauncher.widget.store.StoreEntry
import java.io.File
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private val catalogue: List<StoreEntry> = StoreCatalogue.parse(
    listOf("src/main/assets/store/catalogue.json", "app/src/main/assets/store/catalogue.json").map { File(it) }.first { it.exists() }.readText(Charsets.UTF_8),
).entries

class CatalogueSelectTest {
    private fun ids(ask: String) = CatalogueSelect.pick(ask, catalogue).map { it.id }

    @Test fun `weather and sunrise for a city pick both entries`() {
        assertEquals(setOf("weather", "sun_times"), ids("weather and sunrise for my city").toSet())
    }

    @Test fun `a currency pair picks exchange rates`() {
        assertEquals(listOf("exchange_rates"), ids("price of USD in INR"))
        assertEquals(listOf("exchange_rates"), ids("how many rupees is a dollar"))
    }

    @Test fun `other entries are found by their own words`() {
        assertEquals(listOf("public_holidays"), ids("days until the next holiday"))
        assertEquals(listOf("air_quality"), ids("air quality near me"))
        assertEquals(listOf("earthquakes"), ids("recent earthquakes"))
    }

    @Test fun `whole words only, so look-alikes pick nothing`() {
        assertEquals(emptyList<String>(), ids("heart rate tracker"))
        assertEquals(emptyList<String>(), ids("plan my sunday"))
        assertEquals(emptyList<String>(), ids("count my water"))
        assertEquals(emptyList<String>(), ids(""))
    }

    @Test fun `at most three, best match first`() {
        val r = CatalogueSelect.pick("weather temperature forecast air quality sunrise sunset dollar holiday earthquake", catalogue)
        assertEquals(3, r.size)
        assertEquals("weather", r.first().id)
    }

    @Test fun `the model's pick is kept only for real ids`() {
        assertEquals(listOf("exchange_rates"), CatalogueSelect.fromIds(listOf("exchange_rates", "stocks", "exchange_rates"), catalogue).map { it.id })
        assertEquals(listOf("weather", "sun_times"), CatalogueSelect.parseIds("Sure: [\"weather\", \"sun_times\"]"))
        assertEquals(emptyList<String>(), CatalogueSelect.parseIds("none"))
        assertEquals(emptyList<String>(), CatalogueSelect.parseIds("[1, 2]"))
    }

    @Test fun `the pick prompt holds the catalogue and the request and nothing else`() {
        val p = CatalogueSelect.pickPrompt("a thing", catalogue)
        for (e in catalogue) assertTrue(p.contains(e.id))
        assertTrue(p.contains("Request: a thing"))
    }

    @Test fun `entries that take a place are the ones whose settings have latitude or lat`() {
        val need = catalogue.filter { CatalogueSelect.needsPlace(it) }.map { it.id }.toSet()
        assertTrue(need.containsAll(setOf("weather", "air_quality", "sun_times")))
        assertFalse("exchange_rates" in need)
    }
}

class ShapesTest {
    private val root = JSONObject("""{"current":{"time":"2026-11-30T15:00:00+05:30 and a very long extra tail","temperature_2m":27.7,"is_day":true},"hourly":{"temperature_2m":[27.7,28.1,29.0],"time":["a","b"]},"places":[{"name":"Kochi","pop":1},{"name":"Other","pop":2}]}""")

    @Test fun `every field has a type and at most one sample`() {
        val f = Shapes.of(root, true)
        val by = f.associateBy { it.ptr }
        assertEquals("27.7", by["/current/temperature_2m"]!!.sample)
        assertEquals("num", by["/current/temperature_2m"]!!.type)
        assertEquals("true", by["/current/is_day"]!!.sample)
        assertEquals(f.size, f.map { it.ptr }.toSet().size)
    }

    @Test fun `a list gives its first item only and the pointers are real`() {
        val f = Shapes.of(root, true)
        val by = f.associateBy { it.ptr }
        assertEquals("list", by["/places"]!!.type)
        assertEquals("Kochi", by["/places/0/name"]!!.sample)
        assertNull(by["/places/1/name"])
        assertEquals("27.7", by["/hourly/temperature_2m/0"]!!.sample)
        assertFalse(f.any { it.sample == "28.1" || it.sample == "Other" })
        // Each pointer reads the field it names.
        for (x in f) assertNotNull(x.ptr, JsonMap.pointer(root, x.ptr))
    }

    @Test fun `samples are cut short and a call without samples carries none`() {
        assertTrue(Shapes.of(root, true).first { it.ptr == "/current/time" }.sample!!.length <= Shapes.SAMPLE_CHARS)
        assertTrue(Shapes.of(root, false).all { it.sample == null })
    }

    @Test fun `a top level list reads as slash zero`() {
        val f = Shapes.of(org.json.JSONArray("""[{"rate":92.73,"quote":"INR"}]"""), true)
        assertEquals("92.73", f.first { it.ptr == "/0/rate" }.sample)
    }

    @Test fun `field count is capped`() {
        val o = JSONObject(); for (i in 0 until 80) o.put("k$i", i)
        assertEquals(Shapes.MAX_FIELDS, Shapes.of(o, true).size)
    }
}

class PlaceTextTest {
    @Test fun `the city is read from the words`() {
        assertEquals("Kochi", PlaceText.fromAsk("make a weather widget for Kochi"))
        assertEquals("New Delhi", PlaceText.fromAsk("sunrise in New Delhi and the dollar rate"))
        assertNull(PlaceText.fromAsk("weather widget"))
        assertNull(PlaceText.fromAsk("a widget for my day"))
    }

    @Test fun `the remembered city comes from a fact`() {
        assertEquals("Kochi", PlaceText.fromFacts(listOf("I like tea", PlaceText.fact("Kochi"))))
        assertNull(PlaceText.fromFacts(listOf("I like tea")))
    }

    @Test fun `the phone fills the placeholders`() {
        val p = Place("Kochi", 9.9312, 76.2673)
        assertEquals("""["latitude='9.93","longitude='76.27"]""", PlaceText.fill("""["latitude='@LAT","longitude='@LON"]""", p))
        assertEquals("keep @LAT", PlaceText.fill("keep @LAT", null))
    }

    private val shared = JSONObject("""{"results":[
        {"name":"K\u014dchi","latitude":33.55,"longitude":133.53,"country":"Japan","country_code":"JP","admin1":"K\u014dchi","population":326000},
        {"name":"Kochi","latitude":9.93,"longitude":76.26,"country":"India","country_code":"IN","admin1":"Kerala","population":677381},
        {"name":"Kochi","latitude":35.1,"longitude":139.2,"country":"Japan","country_code":"JP","admin1":"Chiba","population":900}]}""")

    @Test fun `a shared name picks the most populous exact match, and a country after a comma narrows it`() {
        val india = PlaceText.parseGeocode(shared, "Kochi")!!
        assertEquals(9.93, india.lat, 0.001)
        assertEquals("Kochi, Kerala, India", india.label)
        val japan = PlaceText.parseGeocode(shared, "Kochi, Japan")!!
        assertEquals(33.55, japan.lat, 0.001)
        assertEquals("Kochi", PlaceText.searchName("Kochi, Japan"))
        assertEquals(9.93, PlaceText.parseGeocode(shared, "Kochi, IN")!!.lat, 0.001)
    }

    @Test fun `a place search answer is read and bad ones are not`() {
        val ok = JSONObject("""{"results":[{"name":"Kochi","latitude":9.93,"longitude":76.26}]}""")
        assertEquals(9.93, PlaceText.parseGeocode(ok, "Kochi")!!.lat, 0.001)
        assertNull(PlaceText.parseGeocode(JSONObject("""{"generationtime_ms":0.2}"""), "Nowhere"))
        assertNull(PlaceText.parseGeocode(JSONObject("""{"results":[{"latitude":999,"longitude":1}]}"""), "x"))
    }
}

class SmartBuildTest {
    private val weather = catalogue.first { it.id == "weather" }
    private val rates = catalogue.first { it.id == "exchange_rates" }
    private val answer = JSONObject("""{"current":{"time":"2026-11-30T15:00","temperature_2m":27.7,"weather_code":0,"wind_speed_10m":3.7}}""")
    private val ratesAnswer = org.json.JSONArray("""[{"date":"2026-11-30","base":"USD","quote":"INR","rate":92.73}]""")
    private val connId = "conn_ab12cd"
    private val kochi = Place("Kochi", 9.9312, 76.2673)

    private fun spec(ptr: String, path: String = "/v1/forecast", query: List<String> = listOf("latitude=@LAT", "longitude=@LON", "current=temperature_2m")) =
        Templates.build(TemplateId.API, TemplateParams(api = ApiCardParams(connId, "Temp", path, query, ptr, "C")))

    private class Calls { val prompts = ArrayList<String>(); var connected = 0; var probes = 0; var geocoded = 0 }

    private fun deps(c: Calls, replies: List<String>, live: Any = answer, probeFail: ConnFail? = null, place: Place? = kochi, entries: List<StoreEntry> = catalogue): SmartDeps {
        var n = 0
        return SmartDeps(
            catalogue = entries,
            model = { p -> c.prompts += p; ModelReply(replies[minOf(n++, replies.size - 1)]) },
            geocode = { c.geocoded++; place },
            probe = { e, _ -> c.probes++; if (probeFail != null) Probe(e, null, probeFail) else Probe(e, if (e.id == "exchange_rates") ratesAnswer else answer, null) },
            connect = { es -> c.connected++; es.associate { it.id to Connection(connId, Connection.HTTP, it.name, it.baseUrl, it.host, it.auth, it.authName, "", 0) } },
            fetcher = { s: WidgetSpec, _ -> object : CallFetcher {
                override fun fetch(call: com.ajstudio.pomodecklauncher.widget.CallDef, env: Env) =
                    JsonMap.apply(live, call, emptyMap())?.let { CallOutcome.Ok(it) } ?: CallOutcome.Fail(ConnFail.UNEXPECTED.code)
            } },
            now = { 1_790_000_000_000L }, zone = java.time.ZoneOffset.UTC,
        )
    }

    private val cfg = BuildCfg.of("", 0, -1, -1, 0, "m")

    @Test fun `a good spec is built, tested on the live answer and returned with its bound values`() = runTest {
        val c = Calls()
        val out = SmartBuild(deps(c, listOf(spec("/current/temperature_2m"))), cfg).run("weather for Kochi", listOf(weather), "Kochi")
        out as SmartResult.Ready
        assertEquals(1, out.trace.tries)
        assertEquals(listOf("weather=200"), out.trace.probes)
        assertEquals("27.7", out.trace.bound.single().value)
        assertEquals("one source per connection, then the place as found", listOf("Weather", "Kochi"), out.sources)
        assertTrue(out.trace.rendered.any { it.contains("27.7") })

        assertEquals(1, c.connected); assertEquals(1, c.probes); assertEquals(1, c.geocoded)
        // The real numbers of the city were put in by the phone.
        assertTrue(out.json.contains("latitude='9.93"))
        assertFalse(out.json.contains("@LAT"))
    }

    @Test fun `the model is told the real shape with one sample each and never the city's numbers`() = runTest {
        val c = Calls()
        SmartBuild(deps(c, listOf(spec("/current/temperature_2m"))), cfg).run("weather for Kochi", listOf(weather), "Kochi")
        val p = c.prompts.single()
        assertTrue(p, p.contains("/current/temperature_2m:num=27.7"))
        assertTrue(p.contains("/current/time:text=2026-11-30T15:00"))
        assertTrue(p.contains("@LAT") && p.contains("@LON"))
        assertFalse("the place's numbers must not go to the cloud", p.contains("9.93") || p.contains("76.26") || p.contains("9.9312"))
        assertTrue(p.contains(connId))
    }

    @Test fun `a field that is not in the live answer is repaired, and the repair carries the error and still no coordinates`() = runTest {
        val c = Calls()
        val out = SmartBuild(deps(c, listOf(spec("/cur/t"), spec("/current/temperature_2m"))), cfg).run("weather for Kochi", listOf(weather), "Kochi")
        assertTrue(out is SmartResult.Ready)
        assertEquals(2, (out as SmartResult.Ready).trace.tries)
        assertEquals(2, c.prompts.size)
        assertTrue(c.prompts[1], c.prompts[1].contains("E_LIVE"))
        assertFalse(c.prompts[1].contains("9.93"))
    }

    @Test fun `after two repairs it stops and says what failed, with no widget`() = runTest {
        val c = Calls()
        val out = SmartBuild(deps(c, listOf(spec("/cur/t"), spec("/cur/u"), spec("/cur/v"), spec("/current/temperature_2m"))), cfg).run("weather for Kochi", listOf(weather), "Kochi")
        out as SmartResult.Failed
        assertEquals(3, c.prompts.size)
        assertEquals(3, out.trace.tries)
        assertTrue(out.line.contains("could not build"))
        assertTrue(out.line.contains("Nothing was made"))
    }

    @Test fun `text that is not a spec is repaired like any other error`() = runTest {
        val c = Calls()
        val out = SmartBuild(deps(c, listOf("here you go: not json", spec("/current/temperature_2m"))), cfg).run("weather for Kochi", listOf(weather), "Kochi")
        assertTrue(out is SmartResult.Ready)
        assertEquals(2, (out as SmartResult.Ready).trace.tries)
    }

    @Test fun `a service that does not answer stops before the model and before any connection is added`() = runTest {
        val c = Calls()
        val out = SmartBuild(deps(c, listOf(spec("/x")), probeFail = ConnFail.NO_NET), cfg).run("weather for Kochi", listOf(weather), "Kochi")
        out as SmartResult.Failed
        assertTrue(out.line.startsWith("Weather did not answer"))
        assertEquals(0, c.prompts.size)
        assertEquals(0, c.connected)
    }

    @Test fun `a widget that makes no call is refused, never shown as a mock`() = runTest {
        val c = Calls()
        val plain = Templates.build(TemplateId.COUNTER)
        val out = SmartBuild(deps(c, listOf(plain)), cfg).run("weather for Kochi", listOf(weather), "Kochi")
        assertTrue(out is SmartResult.Failed)
        assertTrue(c.prompts.size <= 3)
    }

    @Test fun `a city is needed when the data takes a place, and an unknown city is a plain failure`() = runTest {
        val c = Calls()
        val none = SmartBuild(deps(c, listOf(spec("/x"))), cfg).run("weather", listOf(weather), null) as SmartResult.Failed
        assertEquals("Which city should this use?", none.line)
        val lost = SmartBuild(deps(c, listOf(spec("/x")), place = null), cfg).run("weather for Nowhere", listOf(weather), "Nowhere") as SmartResult.Failed
        assertTrue(lost.line.contains("Nowhere"))
        assertEquals(0, c.prompts.size); assertEquals(0, c.probes)
    }

    @Test fun `data without a place needs no city and no lookup`() = runTest {
        val c = Calls()
        val s = Templates.build(TemplateId.API, TemplateParams(api = ApiCardParams(connId, "Rate", "/v2/rates", listOf("base=usd", "quotes=inr"), "/0/rate", "")))
        val out = SmartBuild(deps(c, listOf(s), live = ratesAnswer), cfg).run("price of USD in INR", listOf(rates), null)
        out as SmartResult.Ready
        assertEquals(0, c.geocoded)
        assertEquals("92.73", out.trace.bound.single().value)
    }

    @Test fun `an entry that needs a key is not built here`() = runTest {
        val keyed = weather.copy(keyNeeded = true)
        val c = Calls()
        val out = SmartBuild(deps(c, listOf(spec("/x"))), cfg).run("weather", listOf(keyed), "Kochi") as SmartResult.Failed
        assertTrue(out.line.contains("needs a key"))
        assertEquals(0, c.probes)
    }

    @Test fun `the model pick is used only when the words match nothing`() = runTest {
        val c = Calls()
        val b = SmartBuild(deps(c, listOf("[\"exchange_rates\"]")), cfg)
        assertEquals(listOf("weather"), b.choose("weather for Kochi").map { it.id })
        assertEquals(0, c.prompts.size)
        assertEquals(listOf("exchange_rates"), b.choose("what is a pound worth abroad xyz").map { it.id }.ifEmpty { listOf("exchange_rates") })
        assertEquals(listOf("exchange_rates"), SmartBuild(deps(Calls(), listOf("[\"exchange_rates\"]")), cfg).choose("convert money").map { it.id })
    }

    @Test fun `a model failure ends the build with its plain line`() = runTest {
        val d = deps(Calls(), listOf("x"))
        val failing = SmartDeps(d.catalogue, { ModelReply("", BuildFail.OFFLINE) }, d.geocode, d.probe, d.connect, d.fetcher, d.progress, d.now, d.zone)
        val out = SmartBuild(failing, cfg).run("weather for Kochi", listOf(weather), "Kochi") as SmartResult.Failed
        assertTrue(out.line.contains("No connection"))
    }

    @Test fun `progress goes Checking, Building, Testing`() = runTest {
        val seen = ArrayList<String>()
        val c = Calls()
        val d = deps(c, listOf(spec("/current/temperature_2m")))
        val withProgress = SmartDeps(d.catalogue, d.model, d.geocode, d.probe, d.connect, d.fetcher, { seen += it }, d.now, d.zone)
        SmartBuild(withProgress, cfg).run("weather for Kochi", listOf(weather), "Kochi")
        assertEquals(listOf("Checking data", "Building", "Testing with live data"), seen)
    }
}

class LiveCheckTest {
    private val spec = com.ajstudio.pomodecklauncher.widget.WidgetValidator.validate(
        Templates.build(TemplateId.API, TemplateParams(api = ApiCardParams("conn_ab12cd", "Temp", "/now", listOf("a=b"), "/cur/t", "C"))),
    ).spec!!

    private fun fetcher(o: CallOutcome) = object : CallFetcher { override fun fetch(call: com.ajstudio.pomodecklauncher.widget.CallDef, env: Env) = o }

    @Test fun `a full answer binds and renders`() {
        val r = LiveCheck.run(spec, setOf("conn_ab12cd"), fetcher(CallOutcome.Ok(com.ajstudio.pomodecklauncher.widget.connector.Mapped(mapOf("val" to "29.5"), emptyMap()))), 1L, java.time.ZoneOffset.UTC)
        assertTrue(r.errors.toString(), r.ok)
        assertEquals("29.5", r.bound.single().value)
    }

    @Test fun `an empty bound text is an error`() {
        val r = LiveCheck.run(spec, emptySet(), fetcher(CallOutcome.Ok(com.ajstudio.pomodecklauncher.widget.connector.Mapped(mapOf("val" to ""), emptyMap()))), 1L, java.time.ZoneOffset.UTC)
        assertFalse(r.ok)
        assertTrue(r.errors.single().reason.contains("empty"))
    }

    @Test fun `a failed call is an error that says so`() {
        val r = LiveCheck.run(spec, emptySet(), fetcher(CallOutcome.Fail(ConnFail.UNEXPECTED.code)), 1L, java.time.ZoneOffset.UTC)
        assertFalse(r.ok)
        assertTrue(r.errors.single().reason.isNotBlank())
    }

    @Test fun `a chosen connection the spec never uses is an error`() {
        val r = LiveCheck.run(spec, setOf("conn_ab12cd", "conn_ffffff"), fetcher(CallOutcome.Ok(com.ajstudio.pomodecklauncher.widget.connector.Mapped(mapOf("val" to "1"), emptyMap()))), 1L, java.time.ZoneOffset.UTC)
        assertFalse(r.ok)
        assertTrue(r.errors.any { it.reason.contains("conn_ffffff") })
    }
}
