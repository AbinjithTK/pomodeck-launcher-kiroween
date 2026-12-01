package com.ajstudio.pomodecklauncher.widget.smart

import android.content.Context
import com.ajstudio.pomodecklauncher.ai.AiConfig
import com.ajstudio.pomodecklauncher.ai.HybridAi
import com.ajstudio.pomodecklauncher.data.SqliteUsageStore
import com.ajstudio.pomodecklauncher.widget.CallDef
import com.ajstudio.pomodecklauncher.widget.Env
import com.ajstudio.pomodecklauncher.widget.WState
import com.ajstudio.pomodecklauncher.widget.WidgetSpec
import com.ajstudio.pomodecklauncher.widget.connector.CallFetcher
import com.ajstudio.pomodecklauncher.widget.connector.CallRequest
import com.ajstudio.pomodecklauncher.widget.connector.CallRunner
import com.ajstudio.pomodecklauncher.widget.connector.ConnFail
import com.ajstudio.pomodecklauncher.widget.connector.Connection
import com.ajstudio.pomodecklauncher.widget.connector.ConnectorHttp
import com.ajstudio.pomodecklauncher.widget.connector.ConnectorStore
import com.ajstudio.pomodecklauncher.widget.connector.Fetch
import com.ajstudio.pomodecklauncher.widget.connector.HttpUrlTransport
import com.ajstudio.pomodecklauncher.widget.connector.Meta
import com.ajstudio.pomodecklauncher.widget.connector.SystemResolver
import com.ajstudio.pomodecklauncher.widget.connector.WidgetRefresh
import com.ajstudio.pomodecklauncher.widget.store.StoreCatalogue
import com.ajstudio.pomodecklauncher.widget.store.StoreEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.ZoneId

/**
 * The real pieces under [SmartBuild]: the bundled catalogue, the real network through the same host guard every widget call uses,
 * the real saved connections, and the cloud model. Every request goes through [CallRequest] and [ConnectorHttp]: https only, one host,
 * public addresses only, no redirects, a size cap.
 */
object SmartRuntime {
    private const val GEO_HOST = "geocoding-api.open-meteo.com"

    private fun env() = Env(com.ajstudio.pomodecklauncher.widget.WidgetSpec(1, "x", 1, 1, null, emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), "r", emptyList()),
        WState(), emptyMap(), System.currentTimeMillis(), ZoneId.systemDefault())

    fun catalogue(ctx: Context): List<StoreEntry> =
        StoreCatalogue.bundled { ctx.assets.open(StoreCatalogue.ASSET) }.entries

    /** City to place, through the public place search. A name that finds nothing, or a service that does not answer, gives null. */
    suspend fun geocode(city: String, resolver: com.ajstudio.pomodecklauncher.widget.connector.Resolver = SystemResolver,
                        transport: com.ajstudio.pomodecklauncher.widget.connector.HttpTransport = HttpUrlTransport()): Place? = withContext(Dispatchers.IO) {
        val conn = Connection(Connection.newId(), Connection.HTTP, "Places", "https://$GEO_HOST", GEO_HOST, "none", "", "", System.currentTimeMillis())
        val asked = city.filter { !it.isISOControl() }.trim().take(40)
        val req = CallRequest.build(conn, CallDef("geo", "x", "http", "GET", "/v1/search", query = listOf("name='" + PlaceText.searchName(asked), "count='10", "language='en")), env(), null)
            ?: return@withContext null
        (ConnectorHttp.fetch(req, conn.host, resolver, transport) as? Fetch.Json)?.let { PlaceText.parseGeocode(it.root, asked) }
    }

    /** The settings of an entry's first path as call literals, with the place's numbers in the latitude and longitude settings. */
    fun queryFor(e: StoreEntry, place: Place?): List<String> = StoreCatalogue.literals(e.paths.first().query.map { s ->
        val k = s.substringBefore('=').trim().lowercase()
        when {
            place != null && k in CatalogueSelect.LAT_NAMES -> s.substringBefore('=') + "=" + place.latText()
            place != null && k in CatalogueSelect.LON_NAMES -> s.substringBefore('=') + "=" + place.lonText()
            else -> s
        }
    })

    suspend fun probe(e: StoreEntry, place: Place?, resolver: com.ajstudio.pomodecklauncher.widget.connector.Resolver = SystemResolver,
                      transport: com.ajstudio.pomodecklauncher.widget.connector.HttpTransport = HttpUrlTransport()): Probe = withContext(Dispatchers.IO) {
        val conn = Connection(Connection.newId(), Connection.HTTP, e.name, e.baseUrl, e.host, e.auth, e.authName, "", System.currentTimeMillis())
        val p = e.paths.first()
        val req = CallRequest.build(conn, CallDef("try", "x", "http", "GET", p.path, query = queryFor(e, place)), env(), null)
            ?: return@withContext Probe(e, null, ConnFail.ADDRESS)
        when (val f = ConnectorHttp.fetch(req, conn.host, resolver, transport)) {
            is Fetch.Fail -> Probe(e, null, f.why)
            is Fetch.Json -> Probe(e, f.root, null)
        }
    }

    /** The saved connection for each entry, added when missing. Only called after the person confirmed. A key is never involved: entries that need one never reach here. */
    fun connect(store: SqliteUsageStore, entries: List<StoreEntry>): Map<String, Connection> {
        val saved = store.connections()
        return entries.associate { e ->
            e.id to (saved.firstOrNull { it.host == e.host && it.kind == Connection.HTTP }
                ?: Connection(Connection.newId(), Connection.HTTP, e.name, e.baseUrl, e.host, e.auth, e.authName, "", System.currentTimeMillis()).also { store.saveConnection(it) })
        }
    }

    /** Which of these entries are not saved as connections yet. */
    fun missing(store: SqliteUsageStore, entries: List<StoreEntry>): List<StoreEntry> {
        val saved = store.connections()
        return entries.filter { e -> saved.none { it.host == e.host && it.kind == Connection.HTTP } }
    }

    /** The fetcher a placed widget uses, with a throwaway counter, so building a widget does not use up its call allowance. */
    fun fetcher(spec: WidgetSpec, conns: Collection<Connection>): CallFetcher {
        val store = object : ConnectorStore {
            override fun connections() = conns.toList()
            override fun connection(id: String) = conns.firstOrNull { it.id == id }
            override fun saveConnection(c: Connection) {}
            override fun deleteConnection(id: String) {}
        }
        val mem = HashMap<String, String>()
        val meta = object : Meta { override fun get(key: String) = mem[key]; override fun put(key: String, value: String) { mem[key] = value } }
        return CallRunner("smart-check", spec, store, WidgetRefresh.vault(), meta)
    }

    /** One build request to the cloud model, with the widget builder's own settings. */
    suspend fun model(prompt: String) = HybridAi.buildWidget(prompt, AiConfig.build)

    fun deps(ctx: Context, store: SqliteUsageStore, progress: (String) -> Unit): SmartDeps = SmartDeps(
        catalogue = catalogue(ctx),
        model = ::model,
        geocode = { geocode(it) },
        probe = { e, p -> probe(e, p) },
        connect = { connect(store, it) },
        fetcher = ::fetcher,
        progress = progress,
    )
}
