package com.bibgg.bhakti

import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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

private val Night = Color(0xFF090914)
private val Card = Color(0xFF19182B)
private val Gold = Color(0xFFF59E0B)
private val Violet = Color(0xFF8B5CF6)
private val Soft = Color(0xFFAAA9BE)

private fun formatDuration(sec: Int): String {
    val s = sec.coerceAtLeast(0)
    return if (s < 60) "0:${(s % 60).toString().padStart(2, '0')}"
    else "${s / 60}:${(s % 60).toString().padStart(2, '0')}"
}

private fun assetFile(context: Context, assetPath: String): File {
    val outFile = File(context.cacheDir, File(assetPath).name)
    if (!outFile.exists() || outFile.length() == 0L) {
        context.assets.open(assetPath).use { input ->
            outFile.outputStream().use { output -> input.copyTo(output) }
        }
    }
    return outFile
}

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
        var tracks by remember { mutableStateOf(newLatestRingtones + sampleRingtones) }
        var favorites by remember { mutableStateOf(emptySet<String>()) }
        var query by remember { mutableStateOf("") }
        var tab by remember { mutableStateOf("सभी") }
        var current by remember { mutableStateOf<Ringtone?>(null) }
        var isPlaying by remember { mutableStateOf(false) }
        var selected by remember { mutableStateOf<Ringtone?>(null) }
        var showActions by remember { mutableStateOf(false) }
        var status by remember { mutableStateOf("कैटलॉग लोड हो रहा है…") }
        var loading by remember { mutableStateOf(true) }
        var progress by remember { mutableFloatStateOf(0f) }
        var total by remember { mutableFloatStateOf(1f) }

        fun mergeLatest(remote: List<Ringtone>): List<Ringtone> {
            val latestIds = newLatestRingtones.map { it.id }.toSet()
            return newLatestRingtones + remote.filter { it.id !in latestIds }
        }

        fun playItem(item: Ringtone) {
            current = item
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
        DisposableEffect(Unit) {
            val listener = object : Player.Listener {
                override fun onIsPlayingChanged(value: Boolean) { isPlaying = value }
            }
            player.addListener(listener)
            onDispose { player.removeListener(listener) }
        }

        val tabItems = listOf(
            "सभी" to "🌸 सभी",
            "गणेश जी" to "🕉️ गणेश जी",
            "शिव जी" to "🔱 शिव जी",
            "पसंदीदा" to "❤️ पसंदीदा"
        )
        val visible = tracks.filter { item ->
            (tab == "सभी" || (tab == "पसंदीदा" && item.id in favorites) ||
                (tab != "पसंदीदा" && item.category == tab)) &&
                (query.isBlank() || item.title.contains(query, true) ||
                    item.mood.contains(query, true) || item.toneType.contains(query, true))
        }

        Column(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF191630), Night)))
            .statusBarsPadding().navigationBarsPadding().padding(horizontal = 17.dp)) {

            Box(
                Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 12.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(Brush.linearGradient(listOf(Color(0xFF3B1D5E), Color(0xFF191630))), RoundedCornerShape(24.dp))
                    .border(1.dp, Color(0xFF4A3A6B), RoundedCornerShape(24.dp))
                    .padding(16.dp)
            ) {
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
                                    if (tab == "गणेश जी") Brush.linearGradient(listOf(Color(0xFF7C2D12), Color(0xFF451A03)))
                                    else Brush.linearGradient(listOf(Card, Card)),
                                    RoundedCornerShape(16.dp)
                                )
                                .border(
                                    if (tab == "गणेश जी") 1.5.dp else 1.dp,
                                    if (tab == "गणेश जी") Gold else Color(0xFF393750),
                                    RoundedCornerShape(16.dp)
                                )
                                .clickable { tab = "गणेश जी" }
                                .padding(12.dp)
                        ) {
                            Column {
                                Text("🕉️", fontSize = 22.sp)
                                Spacer(Modifier.height(4.dp))
                                Text("गणेश जी", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                Text("विघ्नहर्ता • वंदना", color = Soft, fontSize = 10.sp)
                            }
                        }
                        Box(
                            Modifier.weight(1f).clip(RoundedCornerShape(16.dp))
                                .background(
                                    if (tab == "शिव जी") Brush.linearGradient(listOf(Color(0xFF4C1D95), Color(0xFF2E1065)))
                                    else Brush.linearGradient(listOf(Card, Card)),
                                    RoundedCornerShape(16.dp)
                                )
                                .border(
                                    if (tab == "शिव जी") 1.5.dp else 1.dp,
                                    if (tab == "शिव जी") Violet else Color(0xFF393750),
                                    RoundedCornerShape(16.dp)
                                )
                                .clickable { tab = "शिव जी" }
                                .padding(12.dp)
                        ) {
                            Column {
                                Text("🔱", fontSize = 22.sp)
                                Spacer(Modifier.height(4.dp))
                                Text("शिव जी", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                Text("महामृत्युंजय • तांडव", color = Soft, fontSize = 10.sp)
                            }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    val stats = listOf(
                        "कुल ${tracks.size} धुनें",
                        "🕉️ गणेश ${tracks.count { it.category == "गणेश जी" }}",
                        "🔱 शिव ${tracks.count { it.category == "शिव जी" }}",
                        "❤️ पसंदीदा ${favorites.size}"
                    )
                    LazyRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        items(stats) { StatPill(it) }
                    }
                }
            }

            OutlinedTextField(
                value = query, onValueChange = { query = it }, modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("मंत्र या मूड खोजें…", color = Soft) },
                leadingIcon = { Icon(Icons.Default.Search, null, tint = Gold) },
                trailingIcon = {
                    if (query.isNotBlank()) IconButton(onClick = { query = "" }) {
                        Icon(Icons.Default.Close, "साफ करें", tint = Soft)
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(15.dp),
                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Gold, unfocusedBorderColor = Color(0xFF393750),
                    focusedTextColor = Color.White, unfocusedTextColor = Color.White, cursorColor = Gold)
            )
            Spacer(Modifier.height(12.dp))

            LazyRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(tabItems, key = { it.first }) { (value, label) ->
                    FilterChip(selected = tab == value, onClick = { tab = value },
                        label = { Text(label, fontSize = 12.sp) },
                        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Gold, selectedLabelColor = Night,
                            containerColor = Card, labelColor = Color.White))
                }
            }

            Row(Modifier.fillMaxWidth().padding(top = 13.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("भक्ति संग्रह", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Color.White)
                Spacer(Modifier.weight(1f))
                Text("${visible.size} धुनें मिलीं", fontSize = 11.sp, color = Soft)
            }

            if (loading) Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = Gold)
                    Spacer(Modifier.height(10.dp))
                    Text("धुनें लोड हो रही हैं…", color = Soft, fontSize = 12.sp)
                }
            } else if (visible.isEmpty()) Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(if (tab == "पसंदीदा") "💔" else "🔍", fontSize = 36.sp)
                    Spacer(Modifier.height(10.dp))
                    Text(
                        if (tab == "पसंदीदा") "अभी कोई पसंदीदा धुन नहीं है" else "यहाँ अभी कोई धुन नहीं है",
                        color = Soft, fontSize = 13.sp
                    )
                    Spacer(Modifier.height(14.dp))
                    Button(
                        onClick = { query = ""; tab = "सभी" },
                        colors = ButtonDefaults.buttonColors(containerColor = Gold, contentColor = Night)
                    ) { Text("सभी धुनें देखें", fontWeight = FontWeight.Bold) }
                }
            } else LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(9.dp),
                contentPadding = PaddingValues(bottom = 10.dp)) {
                items(visible, key = { it.id }) { item ->
                    TrackCard(item, item.id in favorites, current?.id == item.id && isPlaying,
                        onFavorite = { lifecycleScope.launch { favoritesStore.toggle(item.id) } },
                        onPlay = {
                            if (current?.id == item.id && player.isPlaying) player.pause() else playItem(item)
                        },
                        onMenu = { selected = item; showActions = true })
                }
            }

            current?.let { item ->
                val idx = visible.indexOfFirst { it.id == item.id }
                val canPrev = idx > 0
                val canNext = idx >= 0 && idx < visible.lastIndex
                Column(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 8.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(Brush.horizontalGradient(listOf(Color(0xFF2A1D45), Color(0xFF191630))), RoundedCornerShape(20.dp))
                    .border(1.dp, Color(0x99F59E0B), RoundedCornerShape(20.dp))
                    .padding(12.dp)) {
                    val equalizer = rememberInfiniteTransition(label = "equalizer")
                    val barOne by equalizer.animateFloat(5f, 17f, infiniteRepeatable(tween(360), RepeatMode.Reverse), label = "bar1")
                    val barTwo by equalizer.animateFloat(9f, 22f, infiniteRepeatable(tween(520), RepeatMode.Reverse), label = "bar2")
                    val barThree by equalizer.animateFloat(6f, 15f, infiniteRepeatable(tween(430), RepeatMode.Reverse), label = "bar3")
                    Row(verticalAlignment = Alignment.CenterVertically) {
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
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = { if (canPrev) playItem(visible[idx - 1]) },
                            enabled = canPrev
                        ) { Icon(Icons.Default.SkipPrevious, "पिछला", tint = if (canPrev) Color.White else Soft, modifier = Modifier.size(28.dp)) }
                        Spacer(Modifier.width(18.dp))
                        IconButton(
                            onClick = { if (player.isPlaying) player.pause() else player.play() },
                            modifier = Modifier.size(56.dp).background(
                                Brush.linearGradient(listOf(Color(0xFFFBBF24), Color(0xFFF97316))), CircleShape
                            )
                        ) { Icon(if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow, null, tint = Night, modifier = Modifier.size(30.dp)) }
                        Spacer(Modifier.width(18.dp))
                        IconButton(
                            onClick = { if (canNext) playItem(visible[idx + 1]) },
                            enabled = canNext
                        ) { Icon(Icons.Default.SkipNext, "अगला", tint = if (canNext) Color.White else Soft, modifier = Modifier.size(28.dp)) }
                    }
                    Slider(value = (progress / total).coerceIn(0f, 1f),
                        onValueChange = { progress = it * total; player.seekTo(progress.toLong()) },
                        colors = SliderDefaults.colors(thumbColor = Gold, activeTrackColor = Violet, inactiveTrackColor = Color(0xFF393750)))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(formatDuration((progress / 1000f).toInt()), color = Soft, fontSize = 10.sp)
                        Text(formatDuration((total / 1000f).toInt()), color = Soft, fontSize = 10.sp)
                    }
                }
            }
        }

        if (showActions && selected != null) AlertDialog(
            onDismissRequest = { showActions = false }, title = { Text(selected!!.title) },
            text = { Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                ToneAction.entries.forEach { action ->
                    OutlinedButton(onClick = {
                        val track = selected!!
                        if (action != ToneAction.SAVE && !ringtoneHelper.requestWriteSettings()) {
                            Toast.makeText(this@MainActivity, "सिस्टम सेटिंग अनुमति दें, फिर दोबारा चुनें।", Toast.LENGTH_LONG).show()
                        } else lifecycleScope.launch {
                            try {
                                ringtoneHelper.saveOrSet(track, action)
                                Toast.makeText(this@MainActivity, "${action.label} सफलतापूर्वक सेट हुआ।", Toast.LENGTH_LONG).show()
                            } catch (e: Exception) {
                                Toast.makeText(this@MainActivity, e.message ?: "ऑडियो सेव नहीं हुआ", Toast.LENGTH_LONG).show()
                            }
                            showActions = false
                        }
                    }, modifier = Modifier.fillMaxWidth()) {
                        val emoji = when (action) {
                            ToneAction.CALL -> "📞"
                            ToneAction.NOTIFICATION -> "🔔"
                            ToneAction.ALARM -> "⏰"
                            ToneAction.SAVE -> "⬇️"
                        }
                        Text("$emoji  ${action.label}", color = Gold, fontWeight = FontWeight.SemiBold)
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
private fun TrackCard(
    track: Ringtone, favorite: Boolean, playing: Boolean,
    onFavorite: () -> Unit, onPlay: () -> Unit, onMenu: () -> Unit
) {
    val isShiva = track.category == "शिव जी"
    val borderColor = when {
        playing && isShiva -> Violet
        playing -> Gold
        else -> Color(0xFF2E2A4A)
    }
    val playsSuffix = if (track.playsCount > 0) " • ▶ ${track.playsCount} बार" else ""
    Row(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(Brush.horizontalGradient(listOf(Color(0xFF241E42), Card)), RoundedCornerShape(20.dp))
            .border(if (playing) 1.5.dp else 1.dp, borderColor, RoundedCornerShape(20.dp))
            .clickable { onPlay() }
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier.size(52.dp).background(
                Brush.linearGradient(
                    if (isShiva) listOf(Violet, Color(0xFF6366F1))
                    else listOf(Color(0xFFF59E0B), Color(0xFFEA580C))
                ),
                RoundedCornerShape(16.dp)
            ),
            contentAlignment = Alignment.Center
        ) { Text(if (isShiva) "🔱" else "🕉️", fontSize = 24.sp) }
        Spacer(Modifier.width(11.dp))
        Column(Modifier.weight(1f)) {
            Text(track.title, color = Color.White, fontWeight = FontWeight.SemiBold,
                fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(5.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.background(
                        if (isShiva) Color(0xFF2E1065) else Color(0xFF451A03),
                        RoundedCornerShape(8.dp)
                    ).padding(horizontal = 7.dp, vertical = 2.dp)
                ) {
                    Text(track.category, color = if (isShiva) Color(0xFFDDD6FE) else Color(0xFFFCD34D),
                        fontSize = 10.sp, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.width(6.dp))
                Text(track.mood, color = Soft, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.height(3.dp))
            Text(
                "⏱ ${formatDuration(track.durationSec)} • ${track.toneType}$playsSuffix",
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
        }
        IconButton(onClick = onFavorite) {
            Icon(if (favorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder, null,
                tint = if (favorite) Color(0xFFFB7185) else Soft, modifier = Modifier.size(22.dp))
        }
        IconButton(
            onClick = onPlay,
            modifier = Modifier.size(48.dp).background(
                if (isShiva) Brush.linearGradient(listOf(Color(0xFFA78BFA), Color(0xFF6366F1)))
                else Brush.linearGradient(listOf(Color(0xFFFBBF24), Color(0xFFF97316))),
                CircleShape
            )
        ) {
            Icon(if (playing) Icons.Default.Pause else Icons.Default.PlayArrow, null,
                tint = if (isShiva) Color.White else Night, modifier = Modifier.size(26.dp))
        }
        IconButton(onClick = onMenu) { Icon(Icons.Default.MoreVert, null, tint = Soft) }
    }
}
