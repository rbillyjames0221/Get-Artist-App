package com.gbros.tabslite.ui.practice

import android.content.Context
import android.content.Intent
import android.net.Uri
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
    val prefs = remember { context.getSharedPreferences("get_artist_songs", Context.MODE_PRIVATE) }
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
    var analyzing by remember { mutableStateOf(false) }
    val wavPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && !analyzing) {
            analyzing = true
            scope.launch {
                try {
                    val input = context.contentResolver.openInputStream(uri) ?: error("Cannot open audio")
                    val chords = analyzeWav(input)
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
        Text("Practice studio", style = MaterialTheme.typography.headlineMedium)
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
        Text("My chord sheets and tabs", style = MaterialTheme.typography.titleLarge)
        Button(enabled = !analyzing && body.isBlank(), onClick = { wavPicker.launch(arrayOf("audio/wav", "audio/x-wav", "audio/*")) }) { Text(if (analyzing) "Analyzing..." else "Generate chords from WAV") }
        Text("16-bit PCM WAV, up to 30 minutes. Start a new song before importing.")
        TextButton(onClick = { selected = ""; title = ""; body = ""; message = "" }) { Text("New song") }
        songs.forEach { id ->
            val song = remember(id, songs) { runCatching { JSONObject(prefs.getString(id, "{}") ?: "{}") }.getOrNull() }
            TextButton(onClick = { selected = id; title = song?.optString("title").orEmpty(); body = song?.optString("body").orEmpty() }) { Text(song?.optString("title").orEmpty()) }
        }
        OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Song title") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = body, onValueChange = { body = it }, label = { Text("Lyrics, chords or ASCII tabs") }, minLines = 6, modifier = Modifier.fillMaxWidth())
        Button(enabled = title.isNotBlank() && body.isNotBlank(), onClick = {
            val id = selected.ifBlank { UUID.randomUUID().toString() }
            prefs.edit().putString(id, JSONObject().put("title", title).put("body", body).toString()).apply()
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
        Text("Discover songs", style = MaterialTheme.typography.titleLarge)
        OutlinedTextField(value = query, onValueChange = { query = it }, label = { Text("Song or artist") }, modifier = Modifier.fillMaxWidth())
        Button(enabled = query.isNotBlank(), onClick = {
            val uri = Uri.parse("https://www.youtube.com/results").buildUpon().appendQueryParameter("search_query", query.trim()).build()
            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, uri)) }.onFailure { message = "No browser available" }
        }) { Text("Search YouTube") }
        Text("Online discovery only. Saved chord sheets remain available offline.")
        Text(message)
    }
}
