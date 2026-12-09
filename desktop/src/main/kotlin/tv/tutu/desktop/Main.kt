package tv.tutu.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.awt.SwingPanel
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.awt.KeyEventDispatcher
import java.awt.KeyboardFocusManager
import java.awt.event.KeyEvent
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import java.text.DateFormat
import java.util.Date

// Same colours as the TV app.
object C {
    val Bg = Color(0xFF060607); val Panel = Color(0xFF0F0F11); val Surface = Color(0xFF17181B); val SurfaceHi = Color(0xFF26272B)
    val Outline = Color(0xFF34353A); val Accent = Color(0xFF22C55E); val Live = Color(0xFFEF4444); val Gold = Color(0xFFFACC15)
    val Text = Color(0xFFF3F3F4); val Muted = Color(0xFF8E9097)
}

private const val ALL = "__all"
private const val FAV = "__fav"

fun main() {
    val engine = Player.findEngine()
    application {
        val state = rememberWindowState(size = DpSize(1440.dp, 860.dp))
        Window(onCloseRequest = ::exitApplication, title = "TuTu TV", state = state) {
            MaterialTheme(colorScheme = darkColorScheme(primary = C.Accent, background = C.Bg, surface = C.Surface, onSurface = C.Text)) {
                Surface(Modifier.fillMaxSize(), color = C.Bg) { App(engine, state) }
            }
        }
    }
}

@Composable
private fun App(engine: Boolean, window: androidx.compose.ui.window.WindowState) {
    var settings by remember { mutableStateOf(Store.settings()) }
    var editing by remember { mutableStateOf(settings.playlist == null) }
    fun save(s: Settings) { settings = s; Store.save(s) }
    if (editing) SetupScreen(settings.playlist) { p -> save(settings.copy(playlist = p)); editing = false }
    else LiveScreen(engine, window, settings, ::save) { editing = true }
}

// ------------------------------------------------------------ setup

@Composable
internal fun SetupScreen(start: Playlist?, onSave: (Playlist) -> Unit) {
    var p by remember { mutableStateOf(start ?: Playlist()) }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(Modifier.width(520.dp).clip(RoundedCornerShape(24.dp)).background(C.Panel).padding(28.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("tutu", fontSize = 34.sp, fontWeight = FontWeight.Black, color = C.Text)
            Text("Add your provider", fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(p.type == "xtream", { p = p.copy(type = "xtream") }, { Text("Xtream (server + login)") })
                FilterChip(p.type == "m3u", { p = p.copy(type = "m3u") }, { Text("M3U link") })
            }
            OutlinedTextField(p.name, { p = p.copy(name = it) }, Modifier.fillMaxWidth(), label = { Text("Name") }, singleLine = true)
            if (p.type == "m3u") OutlinedTextField(p.url, { p = p.copy(url = it) }, Modifier.fillMaxWidth(), label = { Text("M3U link (http…)") }, singleLine = true)
            else {
                OutlinedTextField(p.server, { p = p.copy(server = it) }, Modifier.fillMaxWidth(), label = { Text("Server, e.g. http://example.com:8080") }, singleLine = true)
                OutlinedTextField(p.user, { p = p.copy(user = it) }, Modifier.fillMaxWidth(), label = { Text("Username") }, singleLine = true)
                OutlinedTextField(p.pass, { p = p.copy(pass = it) }, Modifier.fillMaxWidth(), label = { Text("Password") }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation())
            }
            Text("Use the same details as on your TV (TuTu on the TV: Settings → Playlists → Edit).", color = C.Muted, fontSize = 13.sp)
            Button(onClick = { onSave(p) }, enabled = p.valid, modifier = Modifier.fillMaxWidth().height(48.dp)) { Text("Save and load channels") }
        }
    }
}

// ------------------------------------------------------------ live TV

@Composable
internal fun LiveScreen(engine: Boolean, window: androidx.compose.ui.window.WindowState, settings: Settings, save: (Settings) -> Unit, onEdit: () -> Unit) {
    val scope = rememberCoroutineScope()
    val playlist = settings.playlist ?: return
    var channels by remember { mutableStateOf(Store.channels()) }
    var account by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var group by remember { mutableStateOf(ALL) }
    var query by remember { mutableStateOf("") }
    var current by remember { mutableStateOf<Channel?>(null) }
    var status by remember { mutableStateOf("") }
    var shows by remember { mutableStateOf<List<Show>>(emptyList()) }
    var full by remember { mutableStateOf(false) }
    var paused by remember { mutableStateOf(false) }
    val player = remember { if (engine) Player { s -> status = s } else null }
    DisposableEffect(Unit) { onDispose { player?.release() } }

    fun reload() {
        loading = true; error = null
        scope.launch {
            runCatching { Sources.load(playlist) }
                .onSuccess { (list, acc) -> channels = list; account = acc; withContext(Dispatchers.IO) { Store.saveChannels(list) } }
                .onFailure { error = it.message ?: "Couldn't load the playlist" }
            loading = false
        }
    }
    LaunchedEffect(playlist) { if (channels.isEmpty()) reload() }

    val groups = remember(channels) { channels.filter { !it.adult }.map { it.group }.distinct() }
    val shown = remember(channels, group, query, settings.favorites) {
        val q = query.trim().lowercase()
        channels.filter { !it.adult }.filter { c ->
            if (q.isNotEmpty()) c.name.lowercase().contains(q)
            else when (group) { ALL -> true; FAV -> c.id in settings.favorites; else -> c.group == group }
        }
    }
    fun play(c: Channel) {
        current = c; paused = false; shows = emptyList()
        player?.play(c)
        save(settings.copy(lastChannel = c.id))
        scope.launch { shows = Sources.nowNext(playlist, c) }
    }
    fun zap(d: Int) {
        val list = shown.ifEmpty { channels }
        val i = list.indexOfFirst { it.id == current?.id }
        if (list.isNotEmpty()) play(list[((if (i < 0) 0 else i + d) + list.size) % list.size])
    }
    fun toggleFull() { full = !full; window.placement = if (full) WindowPlacement.Fullscreen else WindowPlacement.Floating }
    // Start on the last channel watched.
    LaunchedEffect(channels.isNotEmpty()) { if (current == null) channels.firstOrNull { it.id == settings.lastChannel }?.let(::play) }

    // Keyboard: F11 / F full screen, Esc leaves it, ↑ ↓ change channel and Space pauses in full screen.
    val keys = rememberUpdatedState(Triple(full, ::toggleFull, ::zap))
    DisposableEffect(Unit) {
        val d = KeyEventDispatcher { e ->
            if (e.id != KeyEvent.KEY_PRESSED) return@KeyEventDispatcher false
            val (isFull, toggle, zapBy) = keys.value
            when {
                e.keyCode == KeyEvent.VK_F11 -> { toggle(); true }
                isFull && e.keyCode == KeyEvent.VK_ESCAPE -> { toggle(); true }
                isFull && e.keyCode == KeyEvent.VK_F -> { toggle(); true }
                isFull && (e.keyCode == KeyEvent.VK_UP || e.keyCode == KeyEvent.VK_PAGE_UP) -> { zapBy(-1); true }
                isFull && (e.keyCode == KeyEvent.VK_DOWN || e.keyCode == KeyEvent.VK_PAGE_DOWN) -> { zapBy(1); true }
                isFull && e.keyCode == KeyEvent.VK_SPACE -> { player?.togglePause(); paused = !paused; true }
                else -> false
            }
        }
        KeyboardFocusManager.getCurrentKeyboardFocusManager().addKeyEventDispatcher(d)
        // Double-click the picture for full screen.
        val mouse = object : MouseAdapter() { override fun mouseClicked(e: MouseEvent) { if (e.clickCount == 2) keys.value.second() } }
        player?.component?.videoSurfaceComponent()?.addMouseListener(mouse)
        onDispose {
            KeyboardFocusManager.getCurrentKeyboardFocusManager().removeKeyEventDispatcher(d)
            player?.component?.videoSurfaceComponent()?.removeMouseListener(mouse)
        }
    }

    Column(Modifier.fillMaxSize().padding(if (full) 0.dp else 14.dp)) {
        if (!full) TopBar(playlist, account, loading, ::reload, onEdit)
        if (!full) Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(if (full) 0.dp else 12.dp)) {
            // The panels keep their place (width 0 in full screen) so the video isn't rebuilt.
            Box(Modifier.width(if (full) 0.dp else 250.dp).fillMaxHeight()) {
                if (!full) Categories(groups, group, settings.favorites.size) { group = it; query = "" }
            }
            Box(Modifier.width(if (full) 0.dp else 400.dp).fillMaxHeight()) {
                if (!full) ChannelList(shown, current, settings.favorites, query, { query = it }, loading, error, ::play) { c ->
                    save(settings.copy(favorites = if (c.id in settings.favorites) settings.favorites - c.id else settings.favorites + c.id))
                }
            }
            Column(Modifier.weight(1f).fillMaxHeight()) {
                Box(Modifier.fillMaxWidth().then(if (full) Modifier.fillMaxHeight() else Modifier.aspectRatio(16f / 9f))
                    .clip(RoundedCornerShape(if (full) 0.dp else 18.dp)).background(Color.Black), contentAlignment = Alignment.Center) {
                    if (player != null) SwingPanel(background = Color.Black, factory = { player.component }, modifier = Modifier.fillMaxSize())
                    else Text("Video engine missing. Reinstall TuTu TV, or install VLC (videolan.org).", color = C.Muted)
                }
                if (!full) NowPlaying(current, status, shows, paused, settings.favorites,
                    onPause = { player?.togglePause(); paused = !paused }, onFull = ::toggleFull,
                    onFav = { c -> save(settings.copy(favorites = if (c.id in settings.favorites) settings.favorites - c.id else settings.favorites + c.id)) })
            }
        }
    }
}

@Composable
private fun TopBar(p: Playlist, account: String, loading: Boolean, reload: () -> Unit, edit: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("tutu", fontSize = 26.sp, fontWeight = FontWeight.Black)
        Box(Modifier.padding(start = 4.dp, bottom = 14.dp).size(7.dp).clip(CircleShape).background(C.Accent))
        Spacer(Modifier.width(18.dp))
        Column(Modifier.weight(1f)) {
            Text(p.name, fontWeight = FontWeight.SemiBold)
            if (account.isNotBlank()) Text(account, color = C.Muted, fontSize = 12.sp)
        }
        if (loading) { CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp); Spacer(Modifier.width(10.dp)) }
        OutlinedButton(onClick = reload, enabled = !loading) { Icon(Icons.Rounded.Refresh, null); Spacer(Modifier.width(6.dp)); Text("Reload") }
        Spacer(Modifier.width(8.dp))
        OutlinedButton(onClick = edit) { Icon(Icons.Rounded.Settings, null); Spacer(Modifier.width(6.dp)); Text("Playlist") }
    }
}

@Composable
private fun Categories(groups: List<String>, selected: String, favCount: Int, pick: (String) -> Unit) {
    LazyColumn(Modifier.fillMaxSize().clip(RoundedCornerShape(20.dp)).background(C.Panel), contentPadding = PaddingValues(10.dp)) {
        item { PaneRow("All channels", selected == ALL) { pick(ALL) } }
        item { PaneRow("★ Favorites ($favCount)", selected == FAV) { pick(FAV) } }
        item { Text("CATEGORIES", color = C.Muted, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 12.dp, top = 12.dp, bottom = 6.dp)) }
        items(groups) { g -> PaneRow(g, selected == g) { pick(g) } }
    }
}

@Composable
private fun PaneRow(text: String, selected: Boolean, onClick: () -> Unit) {
    Text(text, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (selected) C.SurfaceHi else Color.Transparent)
            .clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 10.dp))
}

@Composable
private fun ChannelList(list: List<Channel>, current: Channel?, favs: List<String>, query: String, onQuery: (String) -> Unit,
                        loading: Boolean, error: String?, play: (Channel) -> Unit, fav: (Channel) -> Unit) {
    Column(Modifier.fillMaxSize().clip(RoundedCornerShape(20.dp)).background(C.Panel).padding(10.dp)) {
        OutlinedTextField(query, onQuery, Modifier.fillMaxWidth(), placeholder = { Text("Search channels") }, singleLine = true,
            leadingIcon = { Icon(Icons.Rounded.Search, null) }, shape = RoundedCornerShape(14.dp))
        Spacer(Modifier.height(8.dp))
        when {
            error != null -> Text(error, color = C.Live, modifier = Modifier.padding(12.dp))
            list.isEmpty() && loading -> Text("Loading your channels…", color = C.Muted, modifier = Modifier.padding(12.dp))
            list.isEmpty() -> Text("No channels here.", color = C.Muted, modifier = Modifier.padding(12.dp))
        }
        val state = rememberLazyListState()
        LazyColumn(state = state, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            items(list, key = { it.id }) { c ->
                val on = c.id == current?.id
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (on) C.SurfaceHi else C.Surface)
                    .then(if (on) Modifier.border(1.dp, Color(0x66FFFFFF), RoundedCornerShape(12.dp)) else Modifier)
                    .clickable { play(c) }.padding(horizontal = 10.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                    Logo(c.logo, c.name, 34)
                    Spacer(Modifier.width(10.dp))
                    Text(c.name, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
                    Icon(if (c.id in favs) Icons.Rounded.Star else Icons.Rounded.StarBorder, "Favorite",
                        tint = if (c.id in favs) C.Gold else Color(0x66FFFFFF), modifier = Modifier.size(20.dp).clickable { fav(c) })
                }
            }
        }
    }
}

@Composable
private fun NowPlaying(c: Channel?, status: String, shows: List<Show>, paused: Boolean, favs: List<String>,
                       onPause: () -> Unit, onFull: () -> Unit, onFav: (Channel) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(top = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(c?.name ?: "Pick a channel", fontSize = 22.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (status.isNotBlank()) Text(status, color = if (status.startsWith("Loading")) C.Muted else C.Live, fontSize = 13.sp)
            }
            if (c != null) {
                IconButton(onClick = onPause) { Icon(if (paused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause, "Pause") }
                IconButton(onClick = { onFav(c) }) { Icon(if (c.id in favs) Icons.Rounded.Star else Icons.Rounded.StarBorder, "Favorite", tint = if (c.id in favs) C.Gold else C.Text) }
                Button(onClick = onFull) { Icon(Icons.Rounded.Fullscreen, null); Spacer(Modifier.width(6.dp)); Text("Full screen") }
            }
        }
        val fmt = DateFormat.getTimeInstance(DateFormat.SHORT)
        shows.take(3).forEachIndexed { i, s ->
            val now = s.start <= System.currentTimeMillis()
            Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(if (now) "NOW" else fmt.format(Date(s.start)), color = if (now) C.Accent else C.Muted, fontSize = 13.sp,
                    fontWeight = FontWeight.Bold, modifier = Modifier.width(70.dp))
                Column {
                    Text(s.title, fontWeight = if (i == 0) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (i == 0) s.description?.takeIf { it.isNotBlank() }?.let { Text(it, color = C.Muted, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis) }
                }
            }
        }
        if (c != null) Text("Tip: double-click the picture or press F11 for full screen · ↑ ↓ change channel · Esc to leave", color = C.Muted,
            fontSize = 12.sp, modifier = Modifier.padding(top = 12.dp))
    }
}

// ------------------------------------------------------------ logos

private val logoCache = java.util.concurrent.ConcurrentHashMap<String, ImageBitmap>()

@Composable
private fun Logo(url: String?, name: String, size: Int) {
    val img by produceState(url?.let { logoCache[it] }, url) {
        if (url == null || value != null) return@produceState
        value = withContext(Dispatchers.IO) {
            runCatching {
                Sources.http.newCall(Request.Builder().url(url).build()).execute().use { r ->
                    org.jetbrains.skia.Image.makeFromEncoded(r.body!!.bytes()).toComposeImageBitmap()
                }
            }.getOrNull()?.also { logoCache[url] = it }
        }
    }
    Box(Modifier.size(size.dp).clip(RoundedCornerShape(8.dp)).background(C.SurfaceHi), contentAlignment = Alignment.Center) {
        val i = img
        if (i != null) androidx.compose.foundation.Image(i, name, Modifier.fillMaxSize().padding(3.dp))
        else Text(name.filter { it.isLetterOrDigit() }.take(2).uppercase(), fontSize = 11.sp, color = C.Muted)
    }
}
