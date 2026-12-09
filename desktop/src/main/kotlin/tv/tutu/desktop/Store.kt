package tv.tutu.desktop

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

/** A provider login: Xtream (server + username + password) or an M3U link. */
@Serializable
data class Playlist(
    val name: String = "My playlist",
    /** "xtream" or "m3u" */
    val type: String = "xtream",
    val server: String = "",
    val user: String = "",
    val pass: String = "",
    val url: String = "",
) {
    val valid get() = if (type == "m3u") url.startsWith("http") else server.isNotBlank() && user.isNotBlank()
}

@Serializable
data class Settings(
    val playlist: Playlist? = null,
    val favorites: List<String> = emptyList(),
    val lastChannel: String? = null,
    val volume: Int = 100,
)

/** A live channel, as kept on disk between runs. */
@Serializable
data class Channel(
    val id: String,
    val name: String,
    val group: String,
    val logo: String? = null,
    val url: String,
    val userAgent: String? = null,
    /** Xtream stream id (for now / next). */
    val streamId: String? = null,
    val adult: Boolean = false,
)

/** Settings and the channel list, saved in the user's folder (C:\Users\<you>\.tututv). */
object Store {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; prettyPrint = false }
    var dir: File = File(System.getProperty("user.home"), ".tututv")
    private val settingsFile get() = File(dir, "settings.json")
    private val channelsFile get() = File(dir, "channels.json")

    fun settings(): Settings = runCatching { json.decodeFromString<Settings>(settingsFile.readText()) }.getOrDefault(Settings())
    fun save(s: Settings) { dir.mkdirs(); settingsFile.writeText(json.encodeToString(s)) }

    fun channels(): List<Channel> = runCatching { json.decodeFromString<List<Channel>>(channelsFile.readText()) }.getOrDefault(emptyList())
    fun saveChannels(list: List<Channel>) { dir.mkdirs(); channelsFile.writeText(json.encodeToString(list)) }
}
