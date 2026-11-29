package com.example.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.consume
import androidx.compose.ui.unit.dp
import com.example.data.model.AutomixUiState
import com.example.data.model.DeckState
import com.example.data.model.Track
import com.example.player.RealtimeWaveformBus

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
    var wheelRotation by remember(index) { mutableFloatStateOf(0f) }
    val waveformFlow = if (index == 0) RealtimeWaveformBus.deckA else RealtimeWaveformBus.deckB
    val waveform by waveformFlow.collectAsState()
    Card(modifier) {
        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(if (index == 0) "DECK A" else "DECK B", style = MaterialTheme.typography.titleMedium)
            Text(deck.track?.title ?: "No track loaded", style = MaterialTheme.typography.bodySmall, maxLines = 2)
            Text("BPM %.1f · %s".format(deck.bpm, deck.camelotCode), style = MaterialTheme.typography.labelSmall)
            Text("${deck.positionMs / 1000}s / ${deck.durationMs / 1000}s", style = MaterialTheme.typography.labelSmall)
            Text("LIVE PCM WAVEFORM", style = MaterialTheme.typography.labelSmall)
            Canvas(Modifier.fillMaxWidth().height(42.dp)) {
                val centerY = size.height / 2f
                val step = size.width / waveform.size.coerceAtLeast(1)
                waveform.forEachIndexed { i, sample ->
                    val x = i * step + step / 2f
                    val amplitude = sample.coerceIn(0f, 1f) * size.height * 0.46f
                    drawLine(Color(0xFFE2F36B), Offset(x, centerY - amplitude), Offset(x, centerY + amplitude), strokeWidth = (step * 0.68f).coerceAtLeast(1f))
                }
            }
            Text("TOUCH & ROTATE JOG", style = MaterialTheme.typography.labelSmall)
            Canvas(
                Modifier.size(116.dp).pointerInput(index) {
                    detectDragGestures { change, dragAmount ->
                        change.consume()
                        wheelRotation = (wheelRotation + dragAmount.x * 1.8f + dragAmount.y * 1.8f) % 360f
                        val deltaMs = (dragAmount.x - dragAmount.y * 0.35f).times(18f).toLong()
                        if (deltaMs != 0L) onJog(index, deltaMs)
                    }
                }
            ) {
                val center = Offset(size.width / 2f, size.height / 2f)
                val radius = size.minDimension * 0.46f
                drawCircle(Color(0xFF202A35), radius, center)
                drawCircle(Color(0xFF596675), radius * 0.84f, center, style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.dp.toPx()))
                rotate(wheelRotation, center) {
                    drawLine(Color(0xFFE2F36B), Offset(center.x, center.y - radius * 0.78f), Offset(center.x, center.y - radius * 0.30f), strokeWidth = 4.dp.toPx())
                    drawLine(Color(0xFF8D9AA8), Offset(center.x - radius * 0.58f, center.y), Offset(center.x + radius * 0.58f, center.y), strokeWidth = 1.dp.toPx())
                }
                drawCircle(Color(0xFF0C1219), radius * 0.27f, center)
                drawCircle(Color(0xFFE2F36B), radius * 0.055f, center)
            }
            Button(onClick = { onTogglePlayback(index) }, modifier = Modifier.fillMaxWidth()) {
                Text(if (deck.isPlaying) "Pause" else "Play")
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                OutlinedButton(onClick = { onCue(index) }, modifier = Modifier.weight(1f)) { Text("CUE") }
                OutlinedButton(onClick = { onSetCue(index) }, modifier = Modifier.weight(1f)) { Text("SET") }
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
