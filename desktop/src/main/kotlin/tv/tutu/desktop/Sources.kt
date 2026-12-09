package tv.tutu.desktop

import com.arena.tv.data.M3uParser
import com.arena.tv.data.ParsedChannel
import com.arena.tv.data.XtreamClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit

/** A show in the guide (now / next). */
data class Show(val title: String, val start: Long, val stop: Long, val description: String?)

/** Loads channels from the provider (same code as the Android app) and the now / next guide. */
object Sources {
    val http: OkHttpClient = OkHttpClient.Builder().connectTimeout(20, TimeUnit.SECONDS).readTimeout(60, TimeUnit.SECONDS).build()
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val streamId = Regex("""/live/[^/]+/[^/]+/(\d+)\.\w+""")

    /** @return channels and a one-line account summary ("Status: Active · Expires …"). */
    suspend fun load(p: Playlist): Pair<List<Channel>, String> = withContext(Dispatchers.IO) {
        when (p.type) {
            "m3u" -> {
                val r = http.newCall(Request.Builder().url(p.url).header("User-Agent", "TuTuTV/1.0 (Windows)").build()).execute()
                r.use {
                    if (!it.isSuccessful) throw IOException("The provider answered HTTP ${it.code}")
                    val parsed = M3uParser.parse(it.body!!.byteStream().bufferedReader(), liveOnly = true).channels
                    val ids = M3uParser.ids(parsed)
                    parsed.mapIndexed { i, c -> toChannel(c, ids[i]) } to ""
                }
            }
            else -> {
                val (list, account) = XtreamClient(http).load(p.server.trim(), p.user.trim(), p.pass.trim(), "ts", null)
                list.mapIndexed { i, c -> toChannel(c, streamId.find(c.url)?.groupValues?.get(1) ?: "x$i") } to account
            }
        }
    }

    fun toChannel(c: ParsedChannel, id: String) = Channel(
        id = id, name = c.name, group = c.group, logo = c.logo, url = c.url, userAgent = c.userAgent,
        streamId = streamId.find(c.url)?.groupValues?.get(1), adult = c.adult,
    )

    /** Now and next for an Xtream channel (empty for M3U). */
    suspend fun nowNext(p: Playlist, ch: Channel): List<Show> = withContext(Dispatchers.IO) {
        val id = ch.streamId ?: return@withContext emptyList()
        if (p.type != "xtream") return@withContext emptyList()
        val base = p.server.trim().trimEnd('/').let { if (it.startsWith("http")) it else "http://$it" }
        val url = "$base/player_api.php?username=${enc(p.user)}&password=${enc(p.pass)}&action=get_short_epg&stream_id=$id&limit=4"
        runCatching {
            http.newCall(Request.Builder().url(url).build()).execute().use { r ->
                val root = json.parseToJsonElement(r.body?.string() ?: return@use emptyList()) as? JsonObject ?: return@use emptyList()
                (root["epg_listings"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }.mapNotNull { o ->
                    val start = o.str("start_timestamp")?.toLongOrNull()?.times(1000) ?: return@mapNotNull null
                    val stop = o.str("stop_timestamp")?.toLongOrNull()?.times(1000) ?: return@mapNotNull null
                    Show(b64(o.str("title")) ?: "", start, stop, b64(o.str("description")))
                }.filter { it.stop > System.currentTimeMillis() }.sortedBy { it.start }
            }
        }.getOrDefault(emptyList())
    }

    private fun enc(s: String) = java.net.URLEncoder.encode(s.trim(), "UTF-8")
    private fun JsonObject.str(k: String) = (this[k] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() && it != "null" }
    private fun b64(v: String?) = v?.let { runCatching { String(java.util.Base64.getMimeDecoder().decode(it)) }.getOrDefault(it) }?.trim()
}
