package com.arena.tv

import android.content.Context
import com.arena.tv.data.ArenaDb
import com.arena.tv.data.ChannelFinder
import com.arena.tv.data.IptvRepository
import com.arena.tv.data.SettingsStore
import com.arena.tv.data.TraktRepository
import com.arena.tv.data.VodRepository
import com.arena.tv.sports.SportsApi
import com.arena.tv.sports.SportsRepository
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/** Simple manual dependency container, created once in [ArenaApp]. */
class AppContainer(context: Context) {
    val appContext: Context = context.applicationContext
    val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .retryOnConnectionFailure(true)
        .build()

    val db = ArenaDb.create(context)
    val settings = SettingsStore(context)
    val vod = VodRepository(http, db, settings)
    val stalker = com.arena.tv.data.StalkerClient(http)
    val iptv = IptvRepository(http, db, settings, vod, stalker, context.cacheDir)
    val streams = com.arena.tv.data.StreamResolver(settings, stalker)
    val catchup = com.arena.tv.data.Catchup(http, db, settings, stalker)
    val newEpisodes = com.arena.tv.data.NewEpisodes(http)
    val trakt = TraktRepository(http, db, settings)
    val sports = SportsRepository(SportsApi(http))
    val finder = ChannelFinder(db, iptv, settings)
    val parental = com.arena.tv.data.ParentalLock(settings)
    val updater = com.arena.tv.data.Updater(context.applicationContext, http)
    val backup = com.arena.tv.data.BackupManager(settings, db)
    val reminders = com.arena.tv.data.Reminders(context.applicationContext)
    val recordings = com.arena.tv.data.Recordings(context.applicationContext)
    val translator = com.arena.tv.data.SubtitleTranslator()
    /** Opens Settings on a given page (e.g. "RECORDING" from the Home screen). */
    val settingsPage = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)

    /** Latest playback/browsing options, readable without waiting (players read them when they start). */
    val prefs = kotlinx.coroutines.flow.MutableStateFlow(com.arena.tv.data.Prefs())
    /** The channel in the mini player (bottom corner while browsing), if any. */
    val miniPlayer = kotlinx.coroutines.flow.MutableStateFlow<com.arena.tv.MiniPlayback?>(null)
    /** A planner reminder that just went off, shown on screen by whichever screen is open. */
    val dueReminder = kotlinx.coroutines.flow.MutableStateFlow<com.arena.tv.ui.components.DueReminder?>(null)
    /** "Your subscription ends in 3 days" — shown once as a message on screen. */
    val expiryNotice = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)
    /** Home screen shortcuts into Live TV: "favorites" or "guide". */
    val liveRequest = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)

    init {
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Default).launch {
            settings.flow.collect {
                prefs.value = it.prefs; com.arena.tv.ui.components.Time.clockPref = it.prefs.clock
                com.arena.tv.data.TitleOptimizer.config = com.arena.tv.data.TitleOptimizer.configOf(it.prefs)
            }
        }
        // Team reminders: alarms are set from every scoreboard the app loads, plus a periodic check.
        val bg = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO)
        sports.onGames = { games -> bg.launch { runCatching { reminders.schedule(games) } } }
        reminders.startDailyCheck()
        translator.refreshPacks()
        // Planned recordings / reminders: alarms again after an app update, expired recordings cleaned up.
        bg.launch { kotlinx.coroutines.delay(3_000); runCatching { recordings.rearm() } }
    }
}
