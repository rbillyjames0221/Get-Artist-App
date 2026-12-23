package com.gbros.tabslite.ui.practice

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.media.MediaPlayer
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.os.SystemClock
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.util.UUID

@Composable
fun PracticeTools(onClose: () -> Unit) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val prefs = remember { context.getSharedPreferences("get_artist_songs", Context.MODE_PRIVATE) }
    var section by rememberSaveable { mutableStateOf(0) }
    var bpm by rememberSaveable { mutableStateOf(100) }
    var running by remember { mutableStateOf(false) }
    var beat by remember { mutableStateOf(0) }
    var meter by rememberSaveable { mutableStateOf(4) }
    var title by rememberSaveable { mutableStateOf("") }
    var body by rememberSaveable { mutableStateOf("") }
    var selected by rememberSaveable { mutableStateOf("") }
    var songs by remember { mutableStateOf(prefs.all.keys.sorted()) }
    var message by remember { mutableStateOf("") }
    var query by rememberSaveable { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    var audioUri by rememberSaveable { mutableStateOf("") }
    var player by remember { mutableStateOf<MediaPlayer?>(null) }
    var playing by remember { mutableStateOf(false) }
    var position by remember { mutableStateOf(0) }
    var duration by remember { mutableStateOf(0) }
    DisposableEffect(audioUri) {
        val p = if (audioUri.isBlank()) null else runCatching {
            MediaPlayer().apply {
                try { setDataSource(context, Uri.parse(audioUri)) }
                catch (e: Exception) { release(); throw e }
            }
        }.getOrNull()
        player = p
        duration = 0
        position = 0
        playing = false
        p?.setOnPreparedListener { ready -> duration = ready.duration }
        p?.setOnErrorListener { _, _, _ -> playing = false; duration = 0; message = "Audio playback failed"; true }
        p?.prepareAsync()
        p?.setOnCompletionListener { playing = false; position = duration }
        onDispose { p?.release() }
    }
    DisposableEffect(lifecycle, player) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                if (playing) runCatching { player?.pause() }
                playing = false
                running = false
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    val timedChords = remember(body) {
        body.lineSequence().mapNotNull { line ->
            val match = Regex("""^(\d+):(\d+)\s+(.+)$""").find(line) ?: return@mapNotNull null
            val minutes = match.groupValues[1].toLongOrNull() ?: return@mapNotNull null
            val seconds = match.groupValues[2].toLongOrNull() ?: return@mapNotNull null
            if (minutes > 10000 || seconds > 59) return@mapNotNull null
            (minutes * 60 + seconds) * 1000 to match.groupValues[3]
        }.sortedBy { it.first }.toList()
    }
    LaunchedEffect(player, playing) {
        while (playing) {
            position = player?.currentPosition ?: 0
            delay(100)
        }
    }
    val audioPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            audioUri = uri.toString()
        }
    }
    var analyzing by remember { mutableStateOf(false) }
    val wavPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && !analyzing) {
            analyzing = true
            scope.launch {
                try {
                    val chords = analyzeAudio(context, uri)
                    runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
                    audioUri = uri.toString()
                    body = chords.joinToString("\n") { item ->
                        val seconds = item.milliseconds / 1000
                        "%02d:%02d  %s".format(seconds / 60, seconds % 60, item.chord.label)
                    }
                    if (title.isBlank()) title = "Imported audio chords"
                    selected = ""
                    message = "Analysis complete. Review and save the generated chords."
                } catch (cancelled: kotlinx.coroutines.CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    message = failure.message ?: "Audio analysis failed"
                } finally { analyzing = false }
            }
        }
    }
    LaunchedEffect(running, bpm, meter) {
        if (!running) return@LaunchedEffect
        try {
            kotlinx.coroutines.coroutineScope {
                launch { playMetronome(bpm, meter) }
                val period = 60000.0 / bpm
                val startTime = SystemClock.elapsedRealtime()
                while (true) {
                    beat = ((SystemClock.elapsedRealtime() - startTime) / period).toLong().rem(meter).toInt() + 1
                    delay(20)
                }
            }
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            message = "Audio output unavailable"
            running = false
        } finally { beat = 0 }
    }
    Column(Modifier.fillMaxSize().systemBarsPadding().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        TextButton(onClick = onClose) { Text("Back to songs") }
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(20.dp)) {
                Text("GET ARTIST", style = MaterialTheme.typography.labelLarge)
                Text("Practice studio", style = MaterialTheme.typography.headlineMedium)
                Text("Your music. Your pace. Anywhere.")
            }
        }
        TabRow(selectedTabIndex = section) {
            listOf("Practice", "Library", "Discover").forEachIndexed { index, label ->
                Tab(selected = section == index, onClick = { section = index }, text = { Text(label) })
            }
        }
        if (section == 0) {
        Text("Metronome", style = MaterialTheme.typography.titleLarge)
        Text("$bpm BPM  •  Beat $beat / $meter")
        Slider(value = bpm.toFloat(), onValueChange = { bpm = it.toInt() }, valueRange = 30f..240f)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(2, 3, 4, 6).forEach { count ->
                FilterChip(selected = meter == count, onClick = { meter = count }, label = { Text("$count/4") })
            }
        }
        Button(onClick = { running = !running }) { Text(if (running) "Stop" else "Start") }
        HorizontalDivider()
        Text("Backing track", style = MaterialTheme.typography.titleLarge)
        TextButton(onClick = { audioPicker.launch(arrayOf("audio/*")) }) { Text("Choose local audio") }
        if (player != null && duration > 0) {
            val index = timedChords.binarySearchBy(position.toLong()) { it.first }
            val activeChord = timedChords.getOrNull(if (index >= 0) index else -index - 2)?.second
            Text(activeChord ?: "No timed chord", style = MaterialTheme.typography.headlineMedium)
            Slider(value = position.toFloat().coerceIn(0f, duration.coerceAtLeast(1).toFloat()), onValueChange = { position = it.toInt(); player?.seekTo(position) }, valueRange = 0f..duration.coerceAtLeast(1).toFloat())
            Button(onClick = {
                player?.let { p -> if (playing) p.pause() else p.start() }
                playing = !playing
            }) { Text(if (playing) "Pause" else "Play") }
        }
        HorizontalDivider()
        }
        if (section == 1) {
        Text("My chord sheets and tabs", style = MaterialTheme.typography.titleLarge)
        Button(enabled = !analyzing && body.isBlank(), onClick = { wavPicker.launch(arrayOf("audio/*")) }) { Text(if (analyzing) "Analyzing..." else "Generate chords from audio") }
        Text("Device-supported audio formats, up to 30 minutes. Start a new song before importing.")
        TextButton(onClick = { selected = ""; title = ""; body = ""; audioUri = ""; message = "" }) { Text("New song") }
        songs.forEach { id ->
            val song = remember(id, songs) { runCatching { JSONObject(prefs.getString(id, "{}") ?: "{}") }.getOrNull() }
            TextButton(onClick = { selected = id; title = song?.optString("title").orEmpty(); body = song?.optString("body").orEmpty(); audioUri = song?.optString("audioUri").orEmpty() }) { Text(song?.optString("title").orEmpty()) }
        }
        OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Song title") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = body, onValueChange = { body = it }, label = { Text("Lyrics, chords or ASCII tabs") }, minLines = 6, modifier = Modifier.fillMaxWidth())
        Button(enabled = title.isNotBlank() && body.isNotBlank(), onClick = {
            val id = selected.ifBlank { UUID.randomUUID().toString() }
            prefs.edit().putString(id, JSONObject().put("title", title).put("body", body).put("audioUri", audioUri).toString()).apply()
            selected = id
            songs = prefs.all.keys.sorted()
            message = "Saved offline"
        }) { Text("Save song") }
        if (selected.isNotBlank()) TextButton(onClick = {
            prefs.edit().remove(selected).apply()
            songs = prefs.all.keys.sorted()
            selected = ""; title = ""; body = ""; message = "Deleted"
        }) { Text("Delete song") }
        if (title.isNotBlank() && body.isNotBlank()) TextButton(onClick = {
            val share = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, title)
                putExtra(Intent.EXTRA_TEXT, title + "\n\n" + body)
            }
            context.startActivity(Intent.createChooser(share, "Export chord sheet"))
        }) { Text("Export / share song") }
        HorizontalDivider()
        }
        if (section == 2) {
        Text("Discover songs", style = MaterialTheme.typography.titleLarge)
        OutlinedTextField(value = query, onValueChange = { query = it }, label = { Text("Song or artist") }, modifier = Modifier.fillMaxWidth())
        Button(enabled = query.isNotBlank(), onClick = {
            val uri = Uri.parse("https://www.youtube.com/results").buildUpon().appendQueryParameter("search_query", query.trim()).build()
            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, uri)) }.onFailure { message = "No browser available" }
        }) { Text("Search YouTube") }
        Text("Online discovery only. Saved chord sheets remain available offline.")
        }
        Text(message)
    }
}
