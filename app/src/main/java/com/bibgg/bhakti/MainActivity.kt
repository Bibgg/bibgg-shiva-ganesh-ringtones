package com.bibgg.bhakti

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import okhttp3.WebSocket

private val Night = Color(0xFF090914)
private val Card = Color(0xFF19182B)
private val Gold = Color(0xFFF59E0B)
private val Violet = Color(0xFF8B5CF6)
private val Soft = Color(0xFFAAA9BE)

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
        var tracks by remember { mutableStateOf(sampleRingtones) }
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

        LaunchedEffect(Unit) { favoritesStore.favorites.collectLatest { favorites = it } }
        LaunchedEffect(Unit) {
            try {
                tracks = repo.fetchRingtones()
                status = if (repo.configured) "LIVE • Supabase" else "DEMO • keys जोड़ें"
            } catch (_: Exception) { tracks = sampleRingtones; status = "ऑफ़लाइन • नमूना सूची" }
            loading = false
            realtime = repo.subscribe {
                lifecycleScope.launch { try { tracks = repo.fetchRingtones() } catch (_: Exception) { } }
            }
        }
        LaunchedEffect(Unit) {
            while (true) {
                delay(60_000)
                if (repo.configured) {
                    try { tracks = repo.fetchRingtones() } catch (_: Exception) { }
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

        Column(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF191630), Night)))
            .statusBarsPadding().navigationBarsPadding().padding(horizontal = 17.dp)) {
            Row(Modifier.fillMaxWidth().padding(vertical = 17.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(48.dp).background(Brush.linearGradient(listOf(Gold, Violet)), CircleShape), Alignment.Center) {
                    Text("ॐ", fontSize = 27.sp, color = Color.White, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Bibgg भक्ति रिंगटोन", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Color.White)
                    Text("मंत्र • स्तोत्र • पवित्र धुनें", color = Soft, fontSize = 12.sp)
                }
                Text("✦", color = Gold, fontSize = 24.sp)
            }
            OutlinedTextField(
                value = query, onValueChange = { query = it }, modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("मंत्र या मूड खोजें…", color = Soft) },
                leadingIcon = { Icon(Icons.Default.Search, null, tint = Gold) }, singleLine = true,
                shape = RoundedCornerShape(15.dp),
                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Gold, unfocusedBorderColor = Color(0xFF393750),
                    focusedTextColor = Color.White, unfocusedTextColor = Color.White, cursorColor = Gold)
            )
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("सभी", "गणेश जी", "शिव जी", "पसंदीदा").forEach { label ->
                    FilterChip(selected = tab == label, onClick = { tab = label }, label = { Text(label, fontSize = 11.sp) },
                        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Gold, selectedLabelColor = Night,
                            containerColor = Card, labelColor = Color.White))
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 13.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("भक्ति संग्रह", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Color.White)
                Spacer(Modifier.weight(1f))
                Text(status, fontSize = 10.sp, color = Soft)
            }
            val visible = tracks.filter { item ->
                (tab == "सभी" || (tab == "पसंदीदा" && item.id in favorites) ||
                    (tab != "पसंदीदा" && item.category == tab)) &&
                    (query.isBlank() || item.title.contains(query, true) || item.mood.contains(query, true))
            }
            if (loading) Box(Modifier.weight(1f).fillMaxWidth(), Alignment.Center) { CircularProgressIndicator(color = Gold) }
            else if (visible.isEmpty()) Box(Modifier.weight(1f).fillMaxWidth(), Alignment.Center) {
                Text("यहाँ अभी कोई धुन नहीं है", color = Soft)
            } else LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(9.dp),
                contentPadding = PaddingValues(bottom = 10.dp)) {
                items(visible, key = { it.id }) { item ->
                    TrackCard(item, item.id in favorites, current?.id == item.id && isPlaying,
                        onFavorite = { lifecycleScope.launch { favoritesStore.toggle(item.id) } },
                        onPlay = {
                            if (current?.id == item.id && player.isPlaying) player.pause()
                            else {
                                current = item
                                player.setMediaItem(MediaItem.fromUri(item.audioUrl))
                                player.prepare()
                                player.play()
                                lifecycleScope.launch { repo.incrementPlayCount(item.id) }
                            }
                        },
                        onMenu = { selected = item; showActions = true })
                }
            }
            current?.let { item ->
                Column(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 8.dp)
                    .background(Card, RoundedCornerShape(17.dp)).padding(horizontal = 13.dp, vertical = 8.dp)) {
                    val equalizer = rememberInfiniteTransition(label = "equalizer")
                    val barOne by equalizer.animateFloat(5f, 17f, infiniteRepeatable(tween(360), RepeatMode.Reverse), label = "bar1")
                    val barTwo by equalizer.animateFloat(9f, 22f, infiniteRepeatable(tween(520), RepeatMode.Reverse), label = "bar2")
                    val barThree by equalizer.animateFloat(6f, 15f, infiniteRepeatable(tween(430), RepeatMode.Reverse), label = "bar3")
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("अभी चल रहा है", color = Gold, fontSize = 10.sp)
                            Text(item.title, color = Color.White, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        }
                        Row(Modifier.height(24.dp).padding(end = 8.dp), horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
                            listOf(barOne, barTwo, barThree).forEach { height ->
                                Box(Modifier.width(3.dp).height(height.dp).background(Gold, RoundedCornerShape(3.dp)))
                            }
                        }
                        IconButton(onClick = { if (player.isPlaying) player.pause() else player.play() }) {
                            Icon(if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow, null, tint = Gold)
                        }
                    }
                    Slider(value = (progress / total).coerceIn(0f, 1f),
                        onValueChange = { progress = it * total; player.seekTo(progress.toLong()) },
                        colors = SliderDefaults.colors(thumbColor = Gold, activeTrackColor = Violet))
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
                    }, modifier = Modifier.fillMaxWidth()) { Text(action.label, color = Gold) }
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
private fun TrackCard(
    track: Ringtone, favorite: Boolean, playing: Boolean,
    onFavorite: () -> Unit, onPlay: () -> Unit, onMenu: () -> Unit
) {
    Row(Modifier.fillMaxWidth().background(Brush.horizontalGradient(listOf(Color(0xFF211E3D), Card)),
        RoundedCornerShape(17.dp)).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(42.dp).background(Brush.linearGradient(listOf(Color(0xFF5A397E), Color(0xFF9A5A16))),
            CircleShape), Alignment.Center) { Text(if (track.category == "शिव जी") "🔱" else "ॐ", fontSize = 20.sp) }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(track.title, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1)
            Spacer(Modifier.height(4.dp))
            Text("${track.category}  •  ${track.mood}  •  ${track.durationSec}s", color = Soft, fontSize = 10.sp, maxLines = 1)
        }
        IconButton(onClick = onFavorite) {
            Icon(if (favorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder, null,
                tint = if (favorite) Color(0xFFFB7185) else Soft)
        }
        IconButton(onClick = onPlay, modifier = Modifier.size(38.dp).background(Gold, CircleShape)) {
            Icon(if (playing) Icons.Default.Pause else Icons.Default.PlayArrow, null, tint = Night)
        }
        IconButton(onClick = onMenu) { Icon(Icons.Default.MoreVert, null, tint = Soft) }
    }
}
