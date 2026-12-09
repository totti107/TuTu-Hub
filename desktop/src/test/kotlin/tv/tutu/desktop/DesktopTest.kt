package tv.tutu.desktop

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.use
import androidx.compose.ui.window.WindowState
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File

class DesktopTest {
    private val server = MockWebServer()
    @Before fun setUp() { server.start(); Store.dir = File(System.getProperty("java.io.tmpdir"), "tutu-desktop-${System.nanoTime()}") }
    @After fun tearDown() { server.shutdown(); Store.dir.deleteRecursively() }

    @Test fun loadsAnM3uLink() = runBlocking {
        server.enqueue(MockResponse().setBody("#EXTM3U\n#EXTINF:-1 tvg-id=\"bbc1\" tvg-logo=\"http://x/l.png\" group-title=\"UK\",BBC One\nhttp://s/live/1.ts\n" +
            "#EXTINF:-1 group-title=\"Sports\",Sky Sports\nhttp://s/live/2.ts\n"))
        val (list, _) = Sources.load(Playlist(type = "m3u", url = server.url("/list.m3u").toString()))
        assertEquals(listOf("BBC One", "Sky Sports"), list.map { it.name })
        assertEquals(listOf("UK", "Sports"), list.map { it.group })
        assertEquals("http://x/l.png", list[0].logo)
    }

    @Test fun loadsAnXtreamLoginAndNowNext() = runBlocking {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val q = request.path ?: ""
                return MockResponse().setBody(when {
                    "get_live_categories" in q -> """[{"category_id":"1","category_name":"UK"}]"""
                    "get_live_streams" in q -> """[{"stream_id":"77","name":"BBC One","category_id":"1","stream_icon":"","num":"1"}]"""
                    "get_short_epg" in q -> """{"epg_listings":[{"title":"${b64("News at Six")}","description":"","start_timestamp":"${now() - 600}","stop_timestamp":"${now() + 1200}"}]}"""
                    else -> """{"user_info":{"auth":1,"status":"Active","exp_date":"1800000000"},"server_info":{"timezone":"UTC"}}"""
                })
            }
        }
        val p = Playlist(type = "xtream", server = server.url("/").toString().trimEnd('/'), user = "u", pass = "p")
        val (list, account) = Sources.load(p)
        assertEquals("BBC One", list.single().name)
        assertEquals("77", list.single().streamId)
        assertTrue(account, account.contains("Active"))
        assertEquals("News at Six", Sources.nowNext(p, list.single()).first().title)
    }

    /** Draws the Live TV screen (without video) to a picture, to check the layout. */
    @Test fun rendersLiveScreen() {
        Store.saveChannels((1..30).map { Channel("$it", "Channel $it HD", if (it % 3 == 0) "Sports" else "Entertainment", url = "http://x/$it.ts") })
        val settings = Settings(playlist = Playlist(name = "wicked", type = "m3u", url = "http://x"), favorites = listOf("3"))
        ImageComposeScene(1440, 860).use { scene ->
            scene.setContent {
                MaterialTheme(colorScheme = darkColorScheme(primary = C.Accent, background = C.Bg, surface = C.Surface, onSurface = C.Text)) {
                    Surface(Modifier.fillMaxSize(), color = C.Bg) { LiveScreen(false, WindowState(), settings, {}) {} }
                }
            }
            val img = scene.render()
            val out = File(System.getProperty("user.dir"), "build/live-screen.png")
            out.writeBytes(img.encodeToData()!!.bytes)
        }
    }

    private fun now() = System.currentTimeMillis() / 1000
    private fun b64(s: String) = java.util.Base64.getEncoder().encodeToString(s.toByteArray())
}
