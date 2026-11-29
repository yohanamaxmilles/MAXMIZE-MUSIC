package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.OutlinedButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.data.model.AutomixUiState
import com.example.data.model.DeckState
import com.example.data.model.Track

@Composable
fun ManualDjStudioScreen(
    tracks: List<Track>, state: AutomixUiState,
    onLoadTrack: (Int, String) -> Unit, onTogglePlayback: (Int) -> Unit,
    onCue: (Int) -> Unit, onSetCue: (Int) -> Unit, onJog: (Int, Long) -> Unit,
    onPitch: (Int, Float) -> Unit, onEq: (Int, Float, Float, Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Text("MANUAL DJ STUDIO", style = MaterialTheme.typography.titleLarge)
            Text("Independent local playback controls for each deck.", style = MaterialTheme.typography.bodySmall)
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                DeckControlCard(0, state.deckA, onTogglePlayback, onCue, onSetCue, onJog, onPitch, onEq, Modifier.weight(1f))
                DeckControlCard(1, state.deckB, onTogglePlayback, onCue, onSetCue, onJog, onPitch, onEq, Modifier.weight(1f))
            }
        }
        item {
            Text("LOAD TRACK", style = MaterialTheme.typography.titleMedium)
            if (state.isActive) Text("Stop Automix before loading tracks into manual decks.", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
        items(tracks, key = { it.id }) { track ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.fillMaxWidth().padding(12.dp)) {
                    Text(track.title, style = MaterialTheme.typography.titleSmall)
                    Text(track.artist, style = MaterialTheme.typography.bodySmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(enabled = !state.isActive, onClick = { onLoadTrack(0, track.id) }) { Text("Load A") }
                        OutlinedButton(enabled = !state.isActive, onClick = { onLoadTrack(1, track.id) }) { Text("Load B") }
                    }
                }
            }
        }
    }
}

@Composable
private fun DeckControlCard(
    index: Int, deck: DeckState, onTogglePlayback: (Int) -> Unit, onCue: (Int) -> Unit,
    onSetCue: (Int) -> Unit, onJog: (Int, Long) -> Unit, onPitch: (Int, Float) -> Unit,
    onEq: (Int, Float, Float, Float) -> Unit, modifier: Modifier = Modifier,
) {
    var pitch by remember(index, deck.playbackRate) { mutableFloatStateOf(deck.playbackRate.coerceIn(0.8f, 1.2f)) }
    var low by remember(index) { mutableFloatStateOf(1f) }
    var mid by remember(index) { mutableFloatStateOf(1f) }
    var high by remember(index) { mutableFloatStateOf(1f) }
    Card(modifier) {
        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(if (index == 0) "DECK A" else "DECK B", style = MaterialTheme.typography.titleMedium)
            Text(deck.track?.title ?: "No track loaded", style = MaterialTheme.typography.bodySmall, maxLines = 2)
            Text("BPM %.1f · %s".format(deck.bpm, deck.camelotCode), style = MaterialTheme.typography.labelSmall)
            Text("${deck.positionMs / 1000}s / ${deck.durationMs / 1000}s", style = MaterialTheme.typography.labelSmall)
            Button(onClick = { onTogglePlayback(index) }, modifier = Modifier.fillMaxWidth()) {
                Text(if (deck.isPlaying) "Pause" else "Play")
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                OutlinedButton(onClick = { onCue(index) }, modifier = Modifier.weight(1f)) { Text("CUE") }
                OutlinedButton(onClick = { onSetCue(index) }, modifier = Modifier.weight(1f)) { Text("SET") }
            }
            Text("JOG")
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                OutlinedButton(onClick = { onJog(index, -250L) }, modifier = Modifier.weight(1f)) { Text("−") }
                OutlinedButton(onClick = { onJog(index, 250L) }, modifier = Modifier.weight(1f)) { Text("+") }
            }
            Text("PITCH ${((pitch - 1f) * 100f).toInt()}%")
            Slider(value = pitch, onValueChange = { pitch = it; onPitch(index, it) }, valueRange = 0.8f..1.2f)
            Text("LOW")
            Slider(value = low, onValueChange = { low = it; onEq(index, low, mid, high) }, valueRange = 0f..1.8f)
            Text("MID")
            Slider(value = mid, onValueChange = { mid = it; onEq(index, low, mid, high) }, valueRange = 0f..1.8f)
            Text("HIGH")
            Slider(value = high, onValueChange = { high = it; onEq(index, low, mid, high) }, valueRange = 0f..1.8f)
        }
    }
}
