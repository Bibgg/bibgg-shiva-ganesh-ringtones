package com.bibgg.bhakti

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.*
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.WebSocket
import java.io.File
import java.util.Calendar

private val Night = Color(0xFF090914)
private val Card = Color(0xFF19182B)
private val Gold = Color(0xFFF59E0B)
private val Violet = Color(0xFF8B5CF6)
private val Soft = Color(0xFFAAA9BE)
private val PlaybackSpeeds = listOf(1f, 1.25f, 1.5f, 0.75f)

private fun formatDuration(sec: Int): String {
    val s = sec.coerceAtLeast(0)
    return if (s < 60) "0:${(s % 60).toString().padStart(2, '0')}"
    else "${s / 60}:${(s % 60).toString().padStart(2, '0')}"
}

private fun formatPlays(count: Int): String = if (count < 1000) count.toString() else "${count / 1000}k+"

private fun assetFile(context: Context, assetPath: String): File {
    val outFile = File(context.cacheDir, File(assetPath).name)
    if (!outFile.exists() || outFile.length() == 0L) {
        context.assets.open(assetPath).use { input ->
            outFile.outputStream().use { output -> input.copyTo(output) }
        }
    }
    return outFile
}

private fun shareTrack(context: Context, track: Ringtone) {
    val text = if (track.audioUrl.startsWith("http"))
        "${track.title} — Bibgg भक्ति रिंगटोन\n${track.audioUrl}"
    else
        "${track.title} — Bibgg भक्ति रिंगटोन ऐप से सुनें 🎵"
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, track.title)
        putExtra(Intent.EXTRA_TEXT, text)
    }
    context.startActivity(Intent.createChooser(intent, "शेयर करें"))
}

private enum class SortMode(val label: String) {
    Latest("Latest पहले"),
    NameAZ("नाम A–Z"),
    Popular("सबसे लोकप्रिय"),
    Longest("सबसे लंबा"),
    Shortest("सबसे छोटा")
}

private data class DailyMantra(val text: String, val meaning: String, val trackId: String)

private val dailyMantras = listOf(
    DailyMantra("ॐ गं गणपतये नमः", "विघ्नहर्ता श्री गणेश का पवित्र मंत्र", "latest-01"),
    DailyMantra("ॐ नमः शिवाय", "पंचाक्षर मंत्र — शिव की कृपा का आधार", "shiva-02"),
    DailyMantra("ॐ त्र्यम्बकं यजामहे सुगन्धिं पुष्टिवर्धनम्", "महामृत्युंजय मंत्र (अंश)", "shiva-01"),
    DailyMantra("वक्रतुण्ड महाकाय सूर्यकोटि समप्रभ", "श्री गणेश वंदना श्लोक (अंश)", "ganesh-01")
)

class MainActivity : ComponentActivity() {
    private val repo by lazy { SupabaseRepository() }
    private lateinit var favoritesStore: FavoritesStore
    private lateinit var ringtoneHelper: RingtoneHelper
    private lateinit var player: ExoPlayer
    private var realtime: WebSocket? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        favoritesStore = FavoritesStore(this)
        ringtoneHelper = RingtoneHelper(this)
        player = ExoPlayer.Builder(this).build()
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = Gold, secondary = Violet, background = Night, surface = Card)) {
                HomeScreen()
            }
        }
    }

    @Composable
    private fun HomeScreen() {
        val context = LocalContext.current
        val prefs = remember { context.getSharedPreferences("bibgg_recent", Context.MODE_PRIVATE) }
        var tracks by remember { mutableStateOf(newLatestRingtones + sampleRingtones) }
        var favorites by remember { mutableStateOf(emptySet<String>()) }
        var query by rememberSaveable { mutableStateOf("") }
        var tab by rememberSaveable { mutableStateOf("सभी") }
        var current by remember { mutableStateOf<Ringtone?>(null) }
        var isPlaying by remember { mutableStateOf(false) }
        var selected by remember { mutableStateOf<Ringtone?>(null) }
        var showActions by remember { mutableStateOf(false) }
        var showFullPlayer by remember { mutableStateOf(false) }
        var busyLabel by remember { mutableStateOf<String?>(null) }
        var status by remember { mutableStateOf("कैटलॉग लोड हो रहा है…") }
        var loading by remember { mutableStateOf(true) }
        var progress by remember { mutableFloatStateOf(0f) }
        var total by remember { mutableFloatStateOf(1f) }
        var sortMode by rememberSaveable { mutableStateOf(SortMode.Latest) }
        var shuffleOn by rememberSaveable { mutableStateOf(false) }
        var repeatMode by rememberSaveable { mutableStateOf(Player.REPEAT_MODE_OFF) }
        var speedIndex by rememberSaveable { mutableStateOf(0) }
        var gridMode by rememberSaveable { mutableStateOf(false) }
        var recentIds by remember {
            mutableStateOf(prefs.getString("recent_ids", "")?.split(",")?.filter { it.isNotBlank() } ?: emptyList())
        }

        fun mergeLatest(remote: List<Ringtone>): List<Ringtone> {
            val latestIds = newLatestRingtones.map { it.id }.toSet()
            return newLatestRingtones + remote.filter { it.id !in latestIds }
        }

        fun playItem(item: Ringtone) {
            current = item
            recentIds = (listOf(item.id) + recentIds).distinct().take(6)
            prefs.edit().putString("recent_ids", recentIds.joinToString(",")).apply()
            if (item.audioUrl.startsWith("asset://")) {
                val assetPath = item.audioUrl.removePrefix("asset://").trimStart('/')
                lifecycleScope.launch(Dispatchers.IO) {
                    try {
                        val file = assetFile(context, assetPath)
                        withContext(Dispatchers.Main) {
                            player.setMediaItem(MediaItem.fromUri(Uri.fromFile(file)))
                            player.prepare()
                            player.play()
                        }
                    } catch (e: Exception) {
                        withContext(Dispatchers.Main) {
                            Toast.makeText(context, "गाना चल नहीं पाया: ${e.message}", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            } else {
                player.setMediaItem(MediaItem.fromUri(item.audioUrl))
                player.prepare()
                player.play()
                lifecycleScope.launch { repo.incrementPlayCount(item.id) }
            }
        }

        fun saveDirect(item: Ringtone) {
            lifecycleScope.launch {
                try {
                    ringtoneHelper.saveOrSet(item, ToneAction.SAVE)
                    Toast.makeText(context, "⬇️ सेव हुआ: ${item.title}", Toast.LENGTH_LONG).show()
                } catch (e: Exception) {
                    Toast.makeText(context, e.message ?: "सेव नहीं हुआ", Toast.LENGTH_LONG).show()
                }
            }
        }

        fun copyText(text: String) {
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText("भक्ति मंत्र", text))
            Toast.makeText(context, "📋 मंत्र कॉपी हो गया", Toast.LENGTH_SHORT).show()
        }

        LaunchedEffect(Unit) { favoritesStore.favorites.collectLatest { favorites = it } }
        LaunchedEffect(Unit) {
            try {
                tracks = mergeLatest(repo.fetchRingtones())
                status = if (repo.configured) "LIVE • Supabase" else "DEMO • keys जोड़ें"
            } catch (_: Exception) { tracks = newLatestRingtones + sampleRingtones; status = "ऑफ़लाइन • नमूना सूची" }
            loading = false
            realtime = repo.subscribe {
                lifecycleScope.launch { try { tracks = mergeLatest(repo.fetchRingtones()) } catch (_: Exception) { } }
            }
        }
        LaunchedEffect(Unit) {
            while (true) {
                delay(60_000)
                if (repo.configured) {
                    try { tracks = mergeLatest(repo.fetchRingtones()) } catch (_: Exception) { }
                }
            }
        }
        LaunchedEffect(isPlaying) {
            while (isPlaying) {
                progress = player.currentPosition.coerceAtLeast(0L).toFloat()
                total = player.duration.takeIf { it > 0 }?.toFloat() ?: 1f
                delay(500)
                if (player.playbackState == Player.STATE_ENDED) isPlaying = false
            }
        }

        val visible = tracks.filter { item ->
            (tab == "सभी" || (tab == "पसंदीदा" && item.id in favorites) ||
                (tab != "पसंदीदा" && item.category == tab)) &&
                (query.isBlank() || item.title.contains(query, true) ||
                    item.mood.contains(query, true) || item.toneType.contains(query, true))
        }
        val displayList = when (sortMode) {
            SortMode.Latest -> visible
            SortMode.NameAZ -> visible.sortedBy { it.title.lowercase() }
            SortMode.Popular -> visible.sortedByDescending { it.playsCount }
            SortMode.Longest -> visible.sortedByDescending { it.durationSec }
            SortMode.Shortest -> visible.sortedBy { it.durationSec }
        }
        val recentTracks = recentIds.mapNotNull { id -> tracks.find { it.id == id } }
        val suggestions = listOf("गणपति", "महामृत्युंजय", "ॐ नमः शिवाय", "तांडव", "ध्यान", "वक्रतुण्ड")
        val greeting = remember {
            when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
                in 0..11 -> "सुप्रभात ☀️"
                in 12..16 -> "नमस्ते 🙏"
                in 17..20 -> "शुभ संध्या 🌇"
                else -> "शुभ रात्रि 🌙"
            }
        }
        val dailyMantra = remember { dailyMantras[Calendar.getInstance().get(Calendar.DAY_OF_YEAR) % dailyMantras.size] }

        val latestDisplayList = rememberUpdatedState(displayList)
        val latestCurrent = rememberUpdatedState(current)
        val latestShuffle = rememberUpdatedState(shuffleOn)
        val latestRepeatMode = rememberUpdatedState(repeatMode)
        DisposableEffect(Unit) {
            val listener = object : Player.Listener {
                override fun onIsPlayingChanged(value: Boolean) { isPlaying = value }
                override fun onPlaybackStateChanged(playbackState: Int) {
                    if (playbackState == Player.STATE_ENDED && latestRepeatMode.value != Player.REPEAT_MODE_ONE) {
                        val list = latestDisplayList.value
                        val cur = latestCurrent.value
                        if (latestShuffle.value) {
                            list.filter { it.id != cur?.id }.randomOrNull()?.let { playItem(it) }
                        } else {
                            val idx = list.indexOfFirst { it.id == cur?.id }
                            if (idx in 0 until list.lastIndex) playItem(list[idx + 1])
                        }
                    }
                }
            }
            player.addListener(listener)
            onDispose { player.removeListener(listener) }
        }

        Column(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF191630), Night)))) {
            Column(Modifier.weight(1f).statusBarsPadding().padding(horizontal = 17.dp)) {

                if (gridMode) LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(9.dp),
                    horizontalArrangement = Arrangement.spacedBy(9.dp),
                    contentPadding = PaddingValues(bottom = 10.dp)
                ) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        HeaderSection(status, greeting, tab == "गणेश जी", tab == "शिव जी",
                            tracks.count { it.category == "गणेश जी" }, tracks.count { it.category == "शिव जी" },
                            tracks.size, favorites.size) { cat -> tab = cat; query = "" }
                    }
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        SearchSection(query, { query = it }, suggestions) { query = it }
                    }
                    if (tab == "सभी" && query.isBlank()) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            MantraCard(dailyMantra,
                                onPlay = {
                                    val t = tracks.firstOrNull { it.id == dailyMantra.trackId } ?: tracks.firstOrNull()
                                    if (t != null) playItem(t)
                                },
                                onCopy = { copyText(dailyMantra.text) })
                        }
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            NewSongsSection(newLatestRingtones, current?.id, isPlaying) { playItem(it) }
                        }
                        if (recentTracks.isNotEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                            RecentSection(recentTracks) { playItem(it) }
                        }
                    }
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        ListControlsHeader(displayList.size, gridMode, { gridMode = !gridMode },
                            displayList.isNotEmpty(),
                            { displayList.firstOrNull()?.let { playItem(it) } },
                            { shuffleOn = true; player.shuffleModeEnabled = true; displayList.randomOrNull()?.let { playItem(it) } },
                            sortMode) { sortMode = it }
                    }
                    if (loading) {
                        item(span = { GridItemSpan(maxLineSpan) }) { SkeletonCard() }
                        item(span = { GridItemSpan(maxLineSpan) }) { SkeletonCard() }
                        item(span = { GridItemSpan(maxLineSpan) }) { SkeletonCard() }
                        item(span = { GridItemSpan(maxLineSpan) }) { SkeletonCard() }
                    } else if (displayList.isEmpty()) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            EmptyState(tab) { query = ""; tab = "सभी"; sortMode = SortMode.Latest }
                        }
                    } else {
                        gridItems(displayList, key = { it.id }) { item ->
                            GridTrackCard(item, item.id in favorites, current?.id == item.id && isPlaying,
                                onFavorite = { lifecycleScope.launch { favoritesStore.toggle(item.id) } },
                                onPlay = {
                                    if (current?.id == item.id && player.isPlaying) player.pause() else playItem(item)
                                },
                                onMenu = { selected = item; showActions = true },
                                onSave = { saveDirect(item) })
                        }
                    }
                    item(span = { GridItemSpan(maxLineSpan) }) { FooterSection(tracks.size) }
                } else LazyColumn(
                    Modifier.weight(1f).fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(9.dp),
                    contentPadding = PaddingValues(bottom = 10.dp)
                ) {
                    item {
                        HeaderSection(status, greeting, tab == "गणेश जी", tab == "शिव जी",
                            tracks.count { it.category == "गणेश जी" }, tracks.count { it.category == "शिव जी" },
                            tracks.size, favorites.size) { cat -> tab = cat; query = "" }
                    }
                    item { SearchSection(query, { query = it }, suggestions) { query = it } }
                    if (tab == "सभी" && query.isBlank()) {
                        item {
                            MantraCard(dailyMantra,
                                onPlay = {
                                    val t = tracks.firstOrNull { it.id == dailyMantra.trackId } ?: tracks.firstOrNull()
                                    if (t != null) playItem(t)
                                },
                                onCopy = { copyText(dailyMantra.text) })
                        }
                        item { NewSongsSection(newLatestRingtones, current?.id, isPlaying) { playItem(it) } }
                        if (recentTracks.isNotEmpty()) item { RecentSection(recentTracks) { playItem(it) } }
                    }
                    item {
                        ListControlsHeader(displayList.size, gridMode, { gridMode = !gridMode },
                            displayList.isNotEmpty(),
                            { displayList.firstOrNull()?.let { playItem(it) } },
                            { shuffleOn = true; player.shuffleModeEnabled = true; displayList.randomOrNull()?.let { playItem(it) } },
                            sortMode) { sortMode = it }
                    }
                    if (loading) {
                        items(4) { SkeletonCard() }
                    } else if (displayList.isEmpty()) {
                        item { EmptyState(tab) { query = ""; tab = "सभी"; sortMode = SortMode.Latest } }
                    } else {
                        items(displayList, key = { it.id }) { item ->
                            TrackCard(item, item.id in favorites, current?.id == item.id && isPlaying,
                                onFavorite = { lifecycleScope.launch { favoritesStore.toggle(item.id) } },
                                onPlay = {
                                    if (current?.id == item.id && player.isPlaying) player.pause() else playItem(item)
                                },
                                onMenu = { selected = item; showActions = true },
                                onSave = { saveDirect(item) })
                        }
                    }
                    item { FooterSection(tracks.size) }
                }

                // ---------- Mini Player ----------
                AnimatedVisibility(visible = current != null, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
                    current?.let { item ->
                        val idx = displayList.indexOfFirst { it.id == item.id }
                        val canPrev = idx > 0
                        val canNext = idx >= 0 && idx < displayList.lastIndex
                        val speed = PlaybackSpeeds[speedIndex]
                        val speedLabel = if (speed == 1f) "1.0×" else "${speed}×"
                        Column(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 8.dp)
                            .clip(RoundedCornerShape(20.dp))
                            .background(Brush.horizontalGradient(listOf(Color(0xFF2A1D45), Color(0xFF191630))), RoundedCornerShape(20.dp))
                            .border(1.dp, Color(0x99F59E0B), RoundedCornerShape(20.dp))
                            .padding(12.dp)) {
                            val equalizer = rememberInfiniteTransition(label = "equalizer")
                            val barOne by equalizer.animateFloat(5f, 17f, infiniteRepeatable(tween(360), RepeatMode.Reverse), label = "bar1")
                            val barTwo by equalizer.animateFloat(9f, 22f, infiniteRepeatable(tween(520), RepeatMode.Reverse), label = "bar2")
                            val barThree by equalizer.animateFloat(6f, 15f, infiniteRepeatable(tween(430), RepeatMode.Reverse), label = "bar3")
                            Row(Modifier.clickable { showFullPlayer = true }, verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    Modifier.size(44.dp).background(
                                        Brush.linearGradient(
                                            if (item.category == "शिव जी") listOf(Violet, Color(0xFF6366F1))
                                            else listOf(Gold, Color(0xFFF97316))
                                        ),
                                        RoundedCornerShape(14.dp)
                                    ),
                                    contentAlignment = Alignment.Center
                                ) { Text(if (item.category == "शिव जी") "🔱" else "🕉️", fontSize = 21.sp) }
                                Spacer(Modifier.width(10.dp))
                                Column(Modifier.weight(1f)) {
                                    Text("अभी चल रहा है", color = Gold, fontSize = 10.sp)
                                    Text(item.title, color = Color.White, fontWeight = FontWeight.SemiBold,
                                        fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("${item.category} • ${item.toneType}", color = Soft, fontSize = 10.sp, maxLines = 1)
                                }
                                Text("⤢", color = Soft, fontSize = 13.sp)
                                Spacer(Modifier.width(4.dp))
                                Row(Modifier.height(24.dp).padding(end = 8.dp), horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
                                    listOf(barOne, barTwo, barThree).forEach { height ->
                                        Box(Modifier.width(3.dp).height(height.dp).background(Gold, RoundedCornerShape(3.dp)))
                                    }
                                }
                                Button(
                                    onClick = { selected = item; showActions = true },
                                    colors = ButtonDefaults.buttonColors(containerColor = Violet, contentColor = Color.White),
                                    shape = RoundedCornerShape(12.dp),
                                    contentPadding = PaddingValues(horizontal = 11.dp, vertical = 8.dp)
                                ) { Text("🔔 सेट करें", fontSize = 12.sp, fontWeight = FontWeight.Bold) }
                            }
                            Row(
                                Modifier.fillMaxWidth().padding(top = 6.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                IconButton(onClick = {
                                    shuffleOn = !shuffleOn
                                    player.shuffleModeEnabled = shuffleOn
                                }) { Text("🔀", fontSize = 20.sp, color = if (shuffleOn) Gold else Soft) }
                                IconButton(
                                    onClick = { if (canPrev) playItem(displayList[idx - 1]) },
                                    enabled = canPrev
                                ) { Icon(Icons.Default.SkipPrevious, "पिछला गाना", tint = if (canPrev) Color.White else Soft, modifier = Modifier.size(28.dp)) }
                                IconButton(
                                    onClick = { if (player.isPlaying) player.pause() else player.play() },
                                    modifier = Modifier.size(56.dp).background(
                                        Brush.linearGradient(listOf(Color(0xFFFBBF24), Color(0xFFF97316))), CircleShape
                                    )
                                ) { Icon(if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow, if (isPlaying) "रोकें" else "चलाएं", tint = Night, modifier = Modifier.size(30.dp)) }
                                IconButton(
                                    onClick = { if (canNext) playItem(displayList[idx + 1]) },
                                    enabled = canNext
                                ) { Icon(Icons.Default.SkipNext, "अगला गाना", tint = if (canNext) Color.White else Soft, modifier = Modifier.size(28.dp)) }
                                IconButton(onClick = {
                                    repeatMode = if (repeatMode == Player.REPEAT_MODE_ONE) Player.REPEAT_MODE_OFF else Player.REPEAT_MODE_ONE
                                    player.repeatMode = repeatMode
                                }) { Text(if (repeatMode == Player.REPEAT_MODE_ONE) "🔂" else "🔁", fontSize = 20.sp, color = if (repeatMode == Player.REPEAT_MODE_OFF) Soft else Gold) }
                            }
                            Slider(value = (progress / total).coerceIn(0f, 1f),
                                onValueChange = { progress = it * total; player.seekTo(progress.toLong()) },
                                colors = SliderDefaults.colors(thumbColor = Gold, activeTrackColor = Violet, inactiveTrackColor = Color(0xFF393750)))
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text(formatDuration((progress / 1000f).toInt()), color = Soft, fontSize = 10.sp)
                                Spacer(Modifier.weight(1f))
                                TextButton(
                                    onClick = {
                                        val nextIndex = (speedIndex + 1) % PlaybackSpeeds.size
                                        speedIndex = nextIndex
                                        player.setPlaybackSpeed(PlaybackSpeeds[nextIndex])
                                    },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                ) { Text("⏩ $speedLabel", color = Gold, fontSize = 11.sp, fontWeight = FontWeight.Bold) }
                                Spacer(Modifier.weight(1f))
                                Text(formatDuration((total / 1000f).toInt()), color = Soft, fontSize = 10.sp)
                            }
                        }
                    }
                }
                if (current == null) Box(Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                    Text("ॐ नमः शिवाय • गणपति बप्पा मोरया 🙏", color = Soft, fontSize = 11.sp)
                }
            }

            // ---------- Bottom Navigation ----------
            NavigationBar(containerColor = Color(0xFF141126)) {
                val navItems = listOf("सभी" to "सभी", "गणेश जी" to "गणेश", "शिव जी" to "शिव", "पसंदीदा" to "पसंदीदा")
                navItems.forEach { (value, label) ->
                    NavigationBarItem(
                        selected = tab == value,
                        onClick = { tab = value; query = "" },
                        icon = {
                            when (value) {
                                "सभी" -> Icon(Icons.Default.Home, label)
                                "गणेश जी" -> Text("🕉️", fontSize = 20.sp)
                                "शिव जी" -> Text("🔱", fontSize = 20.sp)
                                else -> Icon(if (favorites.isNotEmpty()) Icons.Default.Favorite else Icons.Default.FavoriteBorder, label)
                            }
                        },
                        label = { Text(label, fontSize = 11.sp, fontWeight = if (tab == value) FontWeight.Bold else FontWeight.Normal) }
                    )
                }
            }
        }

        // ---------- Full Player ----------
        if (showFullPlayer && current != null) {
            val item = current!!
            val idx = displayList.indexOfFirst { it.id == item.id }
            val canPrev = idx > 0
            val canNext = idx >= 0 && idx < displayList.lastIndex
            val speed = PlaybackSpeeds[speedIndex]
            val speedLabel = if (speed == 1f) "1.0×" else "${speed}×"
            val isFav = item.id in favorites
            val avatarEmoji = when (item.category) {
                "शिव जी" -> "🔱"
                "गणेश जी" -> "🕉️"
                else -> "🙏"
            }
            val avatarBrush = when (item.category) {
                "शिव जी" -> Brush.linearGradient(listOf(Violet, Color(0xFF6366F1)))
                "गणेश जी" -> Brush.linearGradient(listOf(Color(0xFFF59E0B), Color(0xFFEA580C)))
                else -> Brush.linearGradient(listOf(Color(0xFFEC4899), Violet))
            }
            val pulseTransition = rememberInfiniteTransition(label = "pulse")
            val pulseScale by pulseTransition.animateFloat(1f, 1.07f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "pulseScale")
            Dialog(onDismissRequest = { showFullPlayer = false }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF2A1D45), Night)))) {
                    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = { showFullPlayer = false }) { Icon(Icons.Default.Close, "बंद करें", tint = Color.White) }
                            Spacer(Modifier.weight(1f))
                            Text("अभी बज रहा है", color = Gold, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            Spacer(Modifier.weight(1f))
                            IconButton(onClick = { shareTrack(context, item) }) { Icon(Icons.Default.Share, "शेयर करें", tint = Color.White) }
                        }
                        Spacer(Modifier.weight(1f))
                        Box(
                            Modifier.size(190.dp).scale(if (isPlaying) pulseScale else 1f).background(avatarBrush, CircleShape),
                            contentAlignment = Alignment.Center
                        ) { Text(avatarEmoji, fontSize = 84.sp) }
                        Spacer(Modifier.height(22.dp))
                        Text(item.title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 22.sp,
                            textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Spacer(Modifier.height(8.dp))
                        Text("${item.category} • ${item.mood} • ${item.toneType}", color = Soft, fontSize = 13.sp, textAlign = TextAlign.Center)
                        Spacer(Modifier.height(18.dp))
                        Slider(value = (progress / total).coerceIn(0f, 1f),
                            onValueChange = { progress = it * total; player.seekTo(progress.toLong()) },
                            colors = SliderDefaults.colors(thumbColor = Gold, activeTrackColor = Violet, inactiveTrackColor = Color(0xFF393750)))
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(formatDuration((progress / 1000f).toInt()), color = Soft, fontSize = 11.sp)
                            Spacer(Modifier.weight(1f))
                            TextButton(
                                onClick = {
                                    val nextIndex = (speedIndex + 1) % PlaybackSpeeds.size
                                    speedIndex = nextIndex
                                    player.setPlaybackSpeed(PlaybackSpeeds[nextIndex])
                                },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                            ) { Text("⏩ $speedLabel", color = Gold, fontSize = 12.sp, fontWeight = FontWeight.Bold) }
                            Spacer(Modifier.weight(1f))
                            Text(formatDuration((total / 1000f).toInt()), color = Soft, fontSize = 11.sp)
                        }
                        Spacer(Modifier.height(10.dp))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = {
                                shuffleOn = !shuffleOn
                                player.shuffleModeEnabled = shuffleOn
                            }) { Text("🔀", fontSize = 22.sp, color = if (shuffleOn) Gold else Soft) }
                            IconButton(
                                onClick = { if (canPrev) playItem(displayList[idx - 1]) },
                                enabled = canPrev
                            ) { Icon(Icons.Default.SkipPrevious, "पिछला गाना", tint = if (canPrev) Color.White else Soft, modifier = Modifier.size(32.dp)) }
                            IconButton(
                                onClick = { if (player.isPlaying) player.pause() else player.play() },
                                modifier = Modifier.size(74.dp).background(
                                    Brush.linearGradient(listOf(Color(0xFFFBBF24), Color(0xFFF97316))), CircleShape
                                )
                            ) { Icon(if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow, if (isPlaying) "रोकें" else "चलाएं", tint = Night, modifier = Modifier.size(40.dp)) }
                            IconButton(
                                onClick = { if (canNext) playItem(displayList[idx + 1]) },
                                enabled = canNext
                            ) { Icon(Icons.Default.SkipNext, "अगला गाना", tint = if (canNext) Color.White else Soft, modifier = Modifier.size(32.dp)) }
                            IconButton(onClick = {
                                repeatMode = if (repeatMode == Player.REPEAT_MODE_ONE) Player.REPEAT_MODE_OFF else Player.REPEAT_MODE_ONE
                                player.repeatMode = repeatMode
                            }) { Text(if (repeatMode == Player.REPEAT_MODE_ONE) "🔂" else "🔁", fontSize = 22.sp, color = if (repeatMode == Player.REPEAT_MODE_OFF) Soft else Gold) }
                        }
                        Spacer(Modifier.height(26.dp))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Button(
                                onClick = { selected = item; showActions = true },
                                colors = ButtonDefaults.buttonColors(containerColor = Violet, contentColor = Color.White),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.weight(1f)
                            ) { Text("🔔 सेट करें", fontWeight = FontWeight.Bold, fontSize = 14.sp) }
                            OutlinedButton(
                                onClick = { saveDirect(item) },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.weight(1f)
                            ) { Text("⬇️ सेव करें", fontSize = 14.sp, fontWeight = FontWeight.SemiBold) }
                            IconButton(onClick = { lifecycleScope.launch { favoritesStore.toggle(item.id) } }) {
                                Icon(if (isFav) Icons.Default.Favorite else Icons.Default.FavoriteBorder, "पसंदीदा",
                                    tint = if (isFav) Color(0xFFFB7185) else Soft, modifier = Modifier.size(26.dp))
                            }
                        }
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
        }

        if (showActions && selected != null) AlertDialog(
            onDismissRequest = { showActions = false }, title = { Text(selected!!.title) },
            text = { Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                OutlinedButton(onClick = { selected?.let { shareTrack(context, it) } }, modifier = Modifier.fillMaxWidth()) {
                    Text("📤  शेयर करें", color = Gold, fontWeight = FontWeight.SemiBold)
                }
                ToneAction.entries.forEach { action ->
                    OutlinedButton(onClick = {
                        val track = selected!!
                        if (action != ToneAction.SAVE && !ringtoneHelper.requestWriteSettings()) {
                            Toast.makeText(this@MainActivity, "सिस्टम सेटिंग अनुमति दें, फिर दोबारा चुनें।", Toast.LENGTH_LONG).show()
                        } else {
                            busyLabel = action.label
                            lifecycleScope.launch {
                                try {
                                    ringtoneHelper.saveOrSet(track, action)
                                    Toast.makeText(this@MainActivity, "${action.label} सफलतापूर्वक सेट हुआ।", Toast.LENGTH_LONG).show()
                                } catch (e: Exception) {
                                    Toast.makeText(this@MainActivity, e.message ?: "ऑडियो सेव नहीं हुआ", Toast.LENGTH_LONG).show()
                                } finally {
                                    busyLabel = null
                                    showActions = false
                                }
                            }
                        }
                    }, modifier = Modifier.fillMaxWidth(), enabled = busyLabel == null) {
                        if (busyLabel == action.label) {
                            CircularProgressIndicator(Modifier.size(16.dp), color = Gold, strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                            Text("हो रहा है…", color = Gold, fontWeight = FontWeight.SemiBold)
                        } else {
                            val emoji = when (action) {
                                ToneAction.CALL -> "📞"
                                ToneAction.NOTIFICATION -> "🔔"
                                ToneAction.ALARM -> "⏰"
                                ToneAction.SAVE -> "⬇️"
                            }
                            Text("$emoji  ${action.label}", color = Gold, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            } },
            confirmButton = { TextButton(onClick = { showActions = false }) { Text("बंद करें") } },
            containerColor = Card, titleContentColor = Color.White, textContentColor = Soft
        )
    }

    override fun onDestroy() {
        realtime?.close(1000, "Activity closed")
        repo.close()
        player.release()
        super.onDestroy()
    }
}

@Composable
private fun StatPill(text: String) {
    Box(
        Modifier.background(Card, RoundedCornerShape(999.dp))
            .border(1.dp, Color(0xFF393750), RoundedCornerShape(999.dp))
            .padding(horizontal = 10.dp, vertical = 5.dp)
    ) { Text(text, color = Soft, fontSize = 11.sp) }
}

@Composable
private fun BadgePill(text: String, bg: Color, fg: Color) {
    Box(
        Modifier.background(bg, RoundedCornerShape(8.dp))
            .padding(horizontal = 7.dp, vertical = 2.dp)
    ) { Text(text, color = fg, fontSize = 10.sp, fontWeight = FontWeight.Bold) }
}

@Composable
private fun HeaderSection(
    status: String, greeting: String, ganeshSelected: Boolean, shivaSelected: Boolean,
    ganeshCount: Int, shivaCount: Int, totalCount: Int, favCount: Int, onSelect: (String) -> Unit
) {
    Box(
        Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 12.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(Brush.linearGradient(listOf(Color(0xFF3B1D5E), Color(0xFF191630))), RoundedCornerShape(24.dp))
            .border(1.dp, Color(0xFF4A3A6B), RoundedCornerShape(24.dp))
            .padding(16.dp)
    ) {
        Text("ॐ", modifier = Modifier.align(Alignment.CenterEnd), color = Color(0x1AFFFFFF), fontSize = 96.sp, fontWeight = FontWeight.Bold)
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(52.dp).background(Brush.linearGradient(listOf(Gold, Violet)), CircleShape),
                    contentAlignment = Alignment.Center
                ) { Text("ॐ", fontSize = 28.sp, color = Color.White, fontWeight = FontWeight.Bold) }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Bibgg भक्ति रिंगटोन", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Color.White)
                    Text("मंत्र • स्तोत्र • पवित्र धुनें", color = Soft, fontSize = 12.sp)
                    Spacer(Modifier.height(2.dp))
                    Text("$greeting • जय श्री गणेश • हर हर महादेव 🔱", color = Color(0xFFFCD34D), fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 2)
                }
                Box(
                    Modifier.background(Color(0xFF241A05), RoundedCornerShape(999.dp))
                        .border(1.dp, Gold, RoundedCornerShape(999.dp))
                        .padding(horizontal = 9.dp, vertical = 5.dp)
                ) {
                    Text(
                        if (status.startsWith("LIVE")) "● LIVE"
                        else if (status.startsWith("DEMO")) "● DEMO" else "● OFFLINE",
                        color = Color(0xFFFCD34D), fontSize = 10.sp, fontWeight = FontWeight.Bold
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    Modifier.weight(1f).clip(RoundedCornerShape(16.dp))
                        .background(
                            if (ganeshSelected) Brush.linearGradient(listOf(Color(0xFF7C2D12), Color(0xFF451A03)))
                            else Brush.linearGradient(listOf(Card, Card)),
                            RoundedCornerShape(16.dp)
                        )
                        .border(
                            if (ganeshSelected) 1.5.dp else 1.dp,
                            if (ganeshSelected) Gold else Color(0xFF393750),
                            RoundedCornerShape(16.dp)
                        )
                        .clickable { onSelect("गणेश जी") }
                        .padding(12.dp)
                ) {
                    Column {
                        Text("🕉️", fontSize = 22.sp)
                        Spacer(Modifier.height(4.dp))
                        Text("गणेश जी", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        Text("विघ्नहर्ता • $ganeshCount धुनें", color = Soft, fontSize = 10.sp)
                    }
                }
                Box(
                    Modifier.weight(1f).clip(RoundedCornerShape(16.dp))
                        .background(
                            if (shivaSelected) Brush.linearGradient(listOf(Color(0xFF4C1D95), Color(0xFF2E1065)))
                            else Brush.linearGradient(listOf(Card, Card)),
                            RoundedCornerShape(16.dp)
                        )
                        .border(
                            if (shivaSelected) 1.5.dp else 1.dp,
                            if (shivaSelected) Violet else Color(0xFF393750),
                            RoundedCornerShape(16.dp)
                        )
                        .clickable { onSelect("शिव जी") }
                        .padding(12.dp)
                ) {
                    Column {
                        Text("🔱", fontSize = 22.sp)
                        Spacer(Modifier.height(4.dp))
                        Text("शिव जी", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        Text("महामृत्युंजय • $shivaCount धुनें", color = Soft, fontSize = 10.sp)
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            val stats = listOf(
                "कुल $totalCount धुनें",
                "🕉️ गणेश $ganeshCount",
                "🔱 शिव $shivaCount",
                "❤️ पसंदीदा $favCount"
            )
            LazyRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                items(stats) { StatPill(it) }
            }
        }
    }
}

@Composable
private fun SearchSection(query: String, onQueryChange: (String) -> Unit, suggestions: List<String>, onSuggestion: (String) -> Unit) {
    Column {
        OutlinedTextField(
            value = query, onValueChange = onQueryChange, modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("मंत्र या मूड खोजें…", color = Soft) },
            leadingIcon = { Icon(Icons.Default.Search, "खोजें", tint = Gold) },
            trailingIcon = {
                if (query.isNotBlank()) IconButton(onClick = { onQueryChange("") }) {
                    Icon(Icons.Default.Close, "साफ करें", tint = Soft)
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(15.dp),
            colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Gold, unfocusedBorderColor = Color(0xFF393750),
                focusedTextColor = Color.White, unfocusedTextColor = Color.White, cursorColor = Gold)
        )
        if (query.isBlank()) {
            Spacer(Modifier.height(8.dp))
            Text("लोकप्रिय खोज:", color = Soft, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(6.dp))
            LazyRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(suggestions) { term ->
                    FilterChip(selected = false, onClick = { onSuggestion(term) },
                        label = { Text(term, fontSize = 12.sp) },
                        colors = FilterChipDefaults.filterChipColors(containerColor = Card, labelColor = Color.White))
                }
            }
        }
    }
}

@Composable
private fun MantraCard(mantra: DailyMantra, onPlay: () -> Unit, onCopy: () -> Unit) {
    Column(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(Brush.horizontalGradient(listOf(Color(0xFF3B1D5E), Color(0xFF451A03))), RoundedCornerShape(20.dp))
            .border(1.dp, Gold.copy(alpha = 0.55f), RoundedCornerShape(20.dp))
            .padding(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("🙏 आज का मंत्र", color = Gold, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            Spacer(Modifier.weight(1f))
            Text("रोज़ बदलता है", color = Soft, fontSize = 10.sp)
        }
        Spacer(Modifier.height(8.dp))
        Text(mantra.text, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 17.sp, lineHeight = 24.sp)
        Spacer(Modifier.height(4.dp))
        Text(mantra.meaning, color = Soft, fontSize = 12.sp)
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = onPlay,
                colors = ButtonDefaults.buttonColors(containerColor = Gold, contentColor = Night),
                shape = RoundedCornerShape(12.dp)
            ) { Text("▶ मंत्र सुनें", fontWeight = FontWeight.Bold, fontSize = 13.sp) }
            OutlinedButton(onClick = onCopy, shape = RoundedCornerShape(12.dp)) {
                Text("📋 कॉपी करें", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun NewSongsSection(songs: List<Ringtone>, currentId: String?, isPlaying: Boolean, onPlay: (Ringtone) -> Unit) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("✨ नए गाने — सबसे ऊपर", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            Spacer(Modifier.weight(1f))
            Text("${songs.size} नए", color = Gold, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(8.dp))
        LazyRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(songs, key = { it.id }) { song ->
                val playingNow = currentId == song.id && isPlaying
                val isShiva = song.category == "शिव जी"
                val emoji = when (song.category) {
                    "शिव जी" -> "🔱"
                    "गणेश जी" -> "🕉️"
                    else -> "🙏"
                }
                val accentBrush = when {
                    isShiva -> Brush.linearGradient(listOf(Violet, Color(0xFF6366F1)))
                    song.category == "गणेश जी" -> Brush.linearGradient(listOf(Color(0xFFF59E0B), Color(0xFFEA580C)))
                    else -> Brush.linearGradient(listOf(Color(0xFFEC4899), Violet))
                }
                Column(
                    Modifier.width(205.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(
                            Brush.horizontalGradient(
                                if (isShiva) listOf(Color(0xFF2E1065), Color(0xFF191630))
                                else listOf(Color(0xFF451A03), Color(0xFF191630))
                            ),
                            RoundedCornerShape(20.dp)
                        )
                        .border(if (playingNow) 1.5.dp else 1.dp, if (playingNow) Gold else Color(0xFF393750), RoundedCornerShape(20.dp))
                        .clickable { onPlay(song) }
                        .padding(14.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier.size(44.dp).background(accentBrush, RoundedCornerShape(14.dp)),
                            contentAlignment = Alignment.Center
                        ) { Text(emoji, fontSize = 21.sp) }
                        Spacer(Modifier.weight(1f))
                        BadgePill("NEW", Color(0xFFDC2626), Color.White)
                        if (song.audioUrl.startsWith("asset://")) {
                            Spacer(Modifier.width(5.dp))
                            BadgePill("OFFLINE", Color(0xFF065F46), Color(0xFFA7F3D0))
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(song.title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(6.dp))
                    Text("${song.category} • ⏱ ${formatDuration(song.durationSec)}", color = Soft, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier.size(40.dp).background(accentBrush, CircleShape).clickable { onPlay(song) },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(if (playingNow) Icons.Default.Pause else Icons.Default.PlayArrow, if (playingNow) "रोकें" else "सुनें",
                                tint = if (isShiva) Color.White else Night, modifier = Modifier.size(22.dp))
                        }
                        Spacer(Modifier.width(8.dp))
                        Text(if (playingNow) "बज रहा है…" else "अभी सुनें", color = if (playingNow) Gold else Color.White, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun RecentSection(recentTracks: List<Ringtone>, onPlay: (Ringtone) -> Unit) {
    Column {
        Text("हाल में सुने", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(6.dp))
        LazyRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(recentTracks, key = { it.id }) { t ->
                Box(
                    Modifier.width(160.dp).clip(RoundedCornerShape(16.dp))
                        .background(Brush.horizontalGradient(listOf(Color(0xFF2A1D45), Color(0xFF191630))), RoundedCornerShape(16.dp))
                        .border(1.dp, Color(0xFF393750), RoundedCornerShape(16.dp))
                        .clickable { onPlay(t) }
                        .padding(10.dp)
                ) {
                    Column {
                        Text(if (t.category == "शिव जी") "🔱" else "🕉️", fontSize = 20.sp)
                        Spacer(Modifier.height(4.dp))
                        Text(t.title, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(t.category, color = Soft, fontSize = 10.sp, maxLines = 1)
                    }
                }
            }
        }
    }
}

@Composable
private fun ListControlsHeader(
    count: Int, gridMode: Boolean, onToggleGrid: () -> Unit, playEnabled: Boolean,
    onPlayAll: () -> Unit, onShufflePlay: () -> Unit, sortMode: SortMode, onSortChange: (SortMode) -> Unit
) {
    Column {
        Row(Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("भक्ति संग्रह", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Color.White)
            Spacer(Modifier.weight(1f))
            TextButton(onClick = onToggleGrid, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)) {
                Text(if (gridMode) "☰ सूची" else "▦ ग्रिड", color = Gold, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
            Text("$count धुनें मिलीं", fontSize = 11.sp, color = Soft)
        }
        Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = onPlayAll,
                enabled = playEnabled,
                colors = ButtonDefaults.buttonColors(containerColor = Gold, contentColor = Night),
                shape = RoundedCornerShape(12.dp)
            ) { Text("▶ सभी सुनें", fontWeight = FontWeight.Bold, fontSize = 13.sp) }
            OutlinedButton(
                onClick = onShufflePlay,
                enabled = playEnabled,
                shape = RoundedCornerShape(12.dp)
            ) { Text("🔀 शफ़ल सुनें", fontSize = 13.sp, fontWeight = FontWeight.SemiBold) }
        }
        LazyRow(Modifier.fillMaxWidth().padding(bottom = 2.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(SortMode.entries.toList(), key = { it.name }) { mode ->
                FilterChip(selected = sortMode == mode, onClick = { onSortChange(mode) },
                    label = { Text(mode.label, fontSize = 12.sp) },
                    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Violet, selectedLabelColor = Color.White,
                        containerColor = Card, labelColor = Color.White))
            }
        }
    }
}

@Composable
private fun EmptyState(tab: String, onReset: () -> Unit) {
    Box(Modifier.fillMaxWidth().padding(vertical = 36.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(if (tab == "पसंदीदा") "💔" else "🔍", fontSize = 36.sp)
            Spacer(Modifier.height(10.dp))
            Text(
                if (tab == "पसंदीदा") "अभी कोई पसंदीदा धुन नहीं है" else "यहाँ अभी कोई धुन नहीं है",
                color = Soft, fontSize = 13.sp
            )
            Spacer(Modifier.height(6.dp))
            Text("दिल ❤️ दबाकर अपनी पसंद जोड़ें", color = Soft, fontSize = 11.sp)
            Spacer(Modifier.height(14.dp))
            Button(
                onClick = onReset,
                colors = ButtonDefaults.buttonColors(containerColor = Gold, contentColor = Night)
            ) { Text("सभी धुनें देखें", fontWeight = FontWeight.Bold) }
        }
    }
}

@Composable
private fun FooterSection(totalCount: Int) {
    Column(Modifier.fillMaxWidth().padding(vertical = 18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("ॐ नमः शिवाय • गणपति बप्पा मोरया 🙏", color = Gold, fontWeight = FontWeight.Bold, fontSize = 13.sp)
        Spacer(Modifier.height(4.dp))
        Text("Bibgg भक्ति रिंगटोन v1.5.0 • कुल $totalCount धुनें", color = Soft, fontSize = 11.sp)
        Text("हर हर महादेव 🔱 • जय श्री गणेश 🕉️", color = Soft, fontSize = 11.sp)
    }
}

@Composable
private fun SkeletonCard() {
    val transition = rememberInfiniteTransition(label = "skeleton")
    val alpha by transition.animateFloat(0.35f, 0.85f, infiniteRepeatable(tween(850), RepeatMode.Reverse), label = "alpha")
    Box(
        Modifier.fillMaxWidth().height(92.dp).clip(RoundedCornerShape(18.dp))
            .background(Card.copy(alpha = alpha))
    )
}

@Composable
private fun TrackCard(
    track: Ringtone, favorite: Boolean, playing: Boolean,
    onFavorite: () -> Unit, onPlay: () -> Unit, onMenu: () -> Unit, onSave: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val isShiva = track.category == "शिव जी"
    val isGanesh = track.category == "गणेश जी"
    val isLatest = track.id.startsWith("latest-")
    val isOffline = track.audioUrl.startsWith("asset://")
    val borderColor = when {
        playing && isShiva -> Violet
        playing -> Gold
        else -> Color(0xFF2E2A4A)
    }
    val playsSuffix = if (track.playsCount > 0) " • ▶ ${formatPlays(track.playsCount)} बार" else ""
    val avatarEmoji = when (track.category) {
        "शिव जी" -> "🔱"
        "गणेश जी" -> "🕉️"
        else -> "🙏"
    }
    val avatarBrush = when {
        isShiva -> Brush.linearGradient(listOf(Violet, Color(0xFF6366F1)))
        isGanesh -> Brush.linearGradient(listOf(Color(0xFFF59E0B), Color(0xFFEA580C)))
        else -> Brush.linearGradient(listOf(Color(0xFFEC4899), Violet))
    }
    Column(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(Brush.horizontalGradient(listOf(Color(0xFF241E42), Card)), RoundedCornerShape(20.dp))
            .border(if (playing) 1.5.dp else 1.dp, borderColor, RoundedCornerShape(20.dp))
    ) {
        Row(
            Modifier.fillMaxWidth().clickable { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); onPlay() }.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier.size(56.dp).background(avatarBrush, RoundedCornerShape(18.dp)),
                contentAlignment = Alignment.Center
            ) { Text(avatarEmoji, fontSize = 26.sp) }
            Spacer(Modifier.width(11.dp))
            Column(Modifier.weight(1f)) {
                Text(track.title, color = Color.White, fontWeight = FontWeight.Bold,
                    fontSize = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(5.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    BadgePill(
                        track.category,
                        if (isShiva) Color(0xFF2E1065) else if (isGanesh) Color(0xFF451A03) else Color(0xFF500724),
                        if (isShiva) Color(0xFFDDD6FE) else Color(0xFFFCD34D)
                    )
                    if (isLatest) BadgePill("NEW", Color(0xFFDC2626), Color.White)
                    if (isOffline) BadgePill("OFFLINE", Color(0xFF065F46), Color(0xFFA7F3D0))
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    "${track.mood} • ⏱ ${formatDuration(track.durationSec)} • ${track.toneType}$playsSuffix",
                    color = Soft, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                if (playing) {
                    Spacer(Modifier.height(5.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.Bottom) {
                        listOf(6, 13, 9, 12).forEach { h ->
                            Box(
                                Modifier.width(3.dp).height(h.dp)
                                    .background(if (isShiva) Violet else Gold, RoundedCornerShape(3.dp))
                            )
                        }
                    }
                }
            }
            IconButton(onClick = { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); onFavorite() }) {
                Icon(if (favorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                    if (favorite) "पसंदीदा हटाएं" else "पसंदीदा जोड़ें",
                    tint = if (favorite) Color(0xFFFB7185) else Soft, modifier = Modifier.size(22.dp))
            }
            IconButton(
                onClick = { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); onPlay() },
                modifier = Modifier.size(52.dp).background(
                    if (isShiva) Brush.linearGradient(listOf(Color(0xFFA78BFA), Color(0xFF6366F1)))
                    else Brush.linearGradient(listOf(Color(0xFFFBBF24), Color(0xFFF97316))),
                    CircleShape
                )
            ) {
                Icon(if (playing) Icons.Default.Pause else Icons.Default.PlayArrow,
                    if (playing) "रोकें" else "सुनें",
                    tint = if (isShiva) Color.White else Night, modifier = Modifier.size(28.dp))
            }
            IconButton(onClick = { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); onMenu() }) { Icon(Icons.Default.MoreVert, "और विकल्प", tint = Soft) }
        }
        Row(
            Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                Modifier.clip(RoundedCornerShape(999.dp))
                    .background(if (isShiva) Violet else Gold, RoundedCornerShape(999.dp))
                    .clickable { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); onMenu() }
                    .padding(horizontal = 14.dp, vertical = 8.dp)
            ) {
                Text("🔔 रिंगटोन सेट करें", color = if (isShiva) Color.White else Night, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
            Box(
                Modifier.clip(RoundedCornerShape(999.dp))
                    .background(Card, RoundedCornerShape(999.dp))
                    .border(1.dp, Color(0xFF393750), RoundedCornerShape(999.dp))
                    .clickable { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); onSave() }
                    .padding(horizontal = 14.dp, vertical = 8.dp)
            ) {
                Text("⬇️ सेव करें", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun GridTrackCard(
    track: Ringtone, favorite: Boolean, playing: Boolean,
    onFavorite: () -> Unit, onPlay: () -> Unit, onMenu: () -> Unit, onSave: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val isShiva = track.category == "शिव जी"
    val isGanesh = track.category == "गणेश जी"
    val isLatest = track.id.startsWith("latest-")
    val borderColor = when {
        playing && isShiva -> Violet
        playing -> Gold
        else -> Color(0xFF2E2A4A)
    }
    val avatarEmoji = when (track.category) {
        "शिव जी" -> "🔱"
        "गणेश जी" -> "🕉️"
        else -> "🙏"
    }
    val avatarBrush = when {
        isShiva -> Brush.linearGradient(listOf(Violet, Color(0xFF6366F1)))
        isGanesh -> Brush.linearGradient(listOf(Color(0xFFF59E0B), Color(0xFFEA580C)))
        else -> Brush.linearGradient(listOf(Color(0xFFEC4899), Violet))
    }
    Column(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Brush.horizontalGradient(listOf(Color(0xFF241E42), Card)), RoundedCornerShape(18.dp))
            .border(if (playing) 1.5.dp else 1.dp, borderColor, RoundedCornerShape(18.dp))
            .clickable { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); onPlay() }
            .padding(10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(44.dp).background(avatarBrush, RoundedCornerShape(14.dp)),
                contentAlignment = Alignment.Center
            ) { Text(avatarEmoji, fontSize = 21.sp) }
            Spacer(Modifier.weight(1f))
            IconButton(onClick = { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); onFavorite() }, modifier = Modifier.size(36.dp)) {
                Icon(if (favorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                    if (favorite) "पसंदीदा हटाएं" else "पसंदीदा जोड़ें",
                    tint = if (favorite) Color(0xFFFB7185) else Soft, modifier = Modifier.size(19.dp))
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(track.title, color = Color.White, fontWeight = FontWeight.Bold,
            fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(5.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
            BadgePill(
                track.category,
                if (isShiva) Color(0xFF2E1065) else if (isGanesh) Color(0xFF451A03) else Color(0xFF500724),
                if (isShiva) Color(0xFFDDD6FE) else Color(0xFFFCD34D)
            )
            if (isLatest) BadgePill("NEW", Color(0xFFDC2626), Color.White)
        }
        Spacer(Modifier.height(4.dp))
        Text(
            "${track.mood} • ⏱ ${formatDuration(track.durationSec)}",
            color = Soft, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
        )
        if (playing) {
            Spacer(Modifier.height(5.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.Bottom) {
                listOf(6, 13, 9, 12).forEach { h ->
                    Box(
                        Modifier.width(3.dp).height(h.dp)
                            .background(if (isShiva) Violet else Gold, RoundedCornerShape(3.dp))
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(
                onClick = { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); onPlay() },
                modifier = Modifier.size(44.dp).background(
                    if (isShiva) Brush.linearGradient(listOf(Color(0xFFA78BFA), Color(0xFF6366F1)))
                    else Brush.linearGradient(listOf(Color(0xFFFBBF24), Color(0xFFF97316))),
                    CircleShape
                )
            ) {
                Icon(if (playing) Icons.Default.Pause else Icons.Default.PlayArrow,
                    if (playing) "रोकें" else "सुनें",
                    tint = if (isShiva) Color.White else Night, modifier = Modifier.size(24.dp))
            }
            Spacer(Modifier.weight(1f))
            IconButton(onClick = { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); onSave() }, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Default.Download, "सेव करें", tint = Soft, modifier = Modifier.size(19.dp))
            }
            IconButton(onClick = { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); onMenu() }, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Default.MoreVert, "और विकल्प", tint = Soft, modifier = Modifier.size(19.dp))
            }
        }
    }
}
