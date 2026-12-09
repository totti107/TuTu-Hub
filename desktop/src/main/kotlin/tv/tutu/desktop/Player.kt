package tv.tutu.desktop

import uk.co.caprica.vlcj.factory.discovery.NativeDiscovery
import uk.co.caprica.vlcj.player.base.MediaPlayer
import uk.co.caprica.vlcj.player.base.MediaPlayerEventAdapter
import uk.co.caprica.vlcj.player.component.EmbeddedMediaPlayerComponent

/** Video through VLC's engine: the copy bundled with TuTu, or an installed VLC. */
class Player(private val onState: (String) -> Unit) {
    val component: EmbeddedMediaPlayerComponent = EmbeddedMediaPlayerComponent()
    private val mp get() = component.mediaPlayer()

    init {
        mp.events().addMediaPlayerEventListener(object : MediaPlayerEventAdapter() {
            override fun buffering(mediaPlayer: MediaPlayer, newCache: Float) { if (newCache < 100f) onState("Loading… ${newCache.toInt()}%") else onState("") }
            override fun playing(mediaPlayer: MediaPlayer) = onState("")
            override fun error(mediaPlayer: MediaPlayer) = onState("This channel didn't start. It may be offline, or your account is busy on another device.")
            override fun finished(mediaPlayer: MediaPlayer) = onState("The stream ended.")
        })
    }

    fun play(ch: Channel) {
        onState("Loading…")
        val ua = ch.userAgent?.ifBlank { null } ?: "TuTuTV/1.0 (Windows)"
        mp.media().play(ch.url, ":http-user-agent=$ua", ":network-caching=1500", ":http-reconnect")
    }
    fun togglePause() = mp.controls().pause()
    fun stop() = mp.controls().stop()
    fun setVolume(v: Int) { mp.audio().setVolume(v) }
    fun release() = component.release()

    companion object {
        /** Finds VLC's engine (the bundled copy first, see [BundledVlc]). @return false when there is none (the app then explains it). */
        fun findEngine(): Boolean = runCatching { NativeDiscovery().discover() }.getOrDefault(false)
    }
}
