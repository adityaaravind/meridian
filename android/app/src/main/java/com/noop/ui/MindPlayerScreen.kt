package com.noop.ui

import androidx.compose.ui.platform.LocalContext
import android.app.Activity
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Water
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.noop.R
import com.noop.data.MoodStore
import com.noop.mind.MindPlayer
import com.noop.mind.PlayKind
import com.noop.mind.Playing
import com.noop.mind.Practice
import com.noop.mind.PracticeStore
import kotlin.math.sin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** What plays now, on moving colour. Leaving the page does not stop it; the cross does. */
@Composable
fun MindPlayerScreen(vm: AppViewModel, onClose: () -> Unit) {
    val playing by MindPlayer.now.collectAsStateWithLifecycle()
    val activity = LocalContext.current as? Activity
    DisposableEffect(Unit) {
        vm.requestRealtimeHr()
        onDispose {
            vm.releaseRealtimeHr()
            // Turning the phone builds this page again, which is not leaving it.
            if (activity?.isChangingConfigurations != true) MindPlayer.clearFinished()
        }
    }
    // Once a second, not on change: a steady heart sends no changes.
    LaunchedEffect(Unit) { while (true) { vm.bpm.value?.let(MindPlayer::heart); delay(1000) } }
    // Ended from the lock screen, or a sleep sound that ran out.
    LaunchedEffect(playing == null) { if (playing == null) onClose() }
    val p = playing ?: return
    Box(Modifier.fillMaxSize().auraFlow(sessionFlow(p.session, p.bed).copy(base = 0), orb = floatArrayOf(0.5f, 0.36f, 0.40f, 0.40f), orbScale = { 0.82f + 0.12f * sin(AuraClock.time * 0.52f) })) {
        if (p.finished) Finished(vm, p, onClose) else Player(p, onClose)
    }
}

@Composable
private fun Player(p: Playing, onClose: () -> Unit) {
    var tuning by remember { mutableStateOf(false) }
    val faint = Color.White.copy(alpha = 0.75f)
    Column(Modifier.fillMaxSize().navigationBarsPadding().padding(horizontal = 24.dp, vertical = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            RoundButton(Icons.Filled.GraphicEq, uiString(R.string.mind_sound)) { tuning = !tuning }
            Text(p.title, style = NoopType.headline, color = Color.White, textAlign = TextAlign.Center, maxLines = 1, modifier = Modifier.weight(1f).padding(horizontal = 8.dp))
            RoundButton(Icons.Filled.Close, uiString(R.string.mind_end)) { MindPlayer.stop(); onClose() }
        }
        Box(Modifier.weight(1.1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val r = minOf(size.width, size.height) * 0.30f
                if (p.kind == PlayKind.Sound) soundArt(p.bed, center, r * 1.15f, AuraClock.time)
                else p.session?.let { techniqueArt(it.technique, center, r, AuraClock.time * 0.05f) } ?: bloom(center, r * 0.62f, AuraClock.time * 0.05f, 0.8f)
            }
            var bounds by remember { mutableStateOf<Rect?>(null) }
            RoundButton(Icons.Filled.Water, uiString(R.string.zen_title), Modifier.align(Alignment.BottomEnd).trackBounds { bounds = it }) { Zen.open(bounds) }
        }
        if (tuning) Column(Modifier.fillMaxWidth().padding(bottom = 14.dp).matteGlass(Squircle(40.dp)).padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            BedChoice(p.bed) { MindPlayer.bed(it) }
            LevelRulers()
        } else Box(Modifier.weight(0.8f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
            AnimatedContent(p.line, transitionSpec = { fadeIn(tween(900)) togetherWith fadeOut(tween(500)) }, label = "line") { line ->
                Text(
                    line.orEmpty(), style = NoopType.title2, color = Color.White, textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                )
            }
        }
        val total = p.totalMs
        if (total != null) Canvas(Modifier.fillMaxWidth().height(20.dp)) { dotProgress(6 * density, size.width - 6 * density, center.y, 41, p.posMs.toFloat() / total) }
        Row(Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 14.dp)) {
            Text(playClock(p.posMs), style = NoopType.captionNumber, color = faint)
            Spacer(Modifier.weight(1f))
            Text(total?.let(::playClock) ?: uiString(R.string.mind_open_end), style = NoopType.captionNumber, color = faint)
        }
        if (p.kind != PlayKind.Guided) EndIn(p, Modifier.padding(bottom = 18.dp))
        val skips = total != null && p.kind != PlayKind.Sound
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(26.dp)) {
            if (skips) RoundButton(Icons.Filled.FastRewind, uiString(R.string.mind_back), size = 56.dp) { MindPlayer.skip(-15_000) }
            Box(Modifier.size(84.dp).background(Color.White, CircleShape).clickable(role = Role.Button) { MindPlayer.toggle() }, contentAlignment = Alignment.Center) {
                Icon(if (p.running) Icons.Filled.Pause else Icons.Filled.PlayArrow, uiString(if (p.running) R.string.mind_pause else R.string.mind_play), tint = Color.Black, modifier = Modifier.size(38.dp))
            }
            if (skips) RoundButton(Icons.Filled.FastForward, uiString(R.string.mind_forward), size = 56.dp) { MindPlayer.skip(15_000) }
        }
    }
}

/** Ends the sound in so many minutes from now. */
@Composable
private fun EndIn(p: Playing, modifier: Modifier = Modifier) {
    var picked by rememberSaveable { mutableStateOf<Int?>(null) }
    Row(modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(null, 10, 20, 30, 45, 60).forEach { m ->
            Pill(m?.let { uiString(R.string.mind_minutes, it) } ?: uiString(R.string.mind_open_end), if (p.totalMs == null) m == null else m != null && m == picked) { picked = m; MindPlayer.endIn(m) }
        }
    }
}

/** What plays, above the bar on every page: open it, pause it, let it end by itself, or stop it. */
@Composable
internal fun MiniPlayer(onOpen: () -> Unit) {
    val p = MindPlayer.now.collectAsStateWithLifecycle().value ?: return
    var timing by rememberSaveable { mutableStateOf(false) }
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 8.dp).aura(Aura.Dawn, radius = 28.dp).padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Column(Modifier.weight(1f).clip(Squircle(20.dp)).clickable(role = Role.Button, onClick = onOpen).padding(horizontal = 12.dp, vertical = 4.dp)) {
                Text(p.title, style = NoopType.headline, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val left = p.totalMs?.let { uiString(R.string.mind_left, playClock(it - p.posMs)) } ?: playClock(p.posMs)
                Text(if (p.finished) uiString(R.string.mind_done) else left, style = NoopType.captionNumber, color = Color.White.copy(alpha = 0.8f), maxLines = 1)
            }
            if (!p.finished) {
                if (p.kind != PlayKind.Guided) RoundButton(Icons.Filled.Timer, uiString(R.string.mind_timer)) { timing = !timing }
                RoundButton(if (p.running) Icons.Filled.Pause else Icons.Filled.PlayArrow, uiString(if (p.running) R.string.mind_pause else R.string.mind_play)) { MindPlayer.toggle() }
            }
            RoundButton(Icons.Filled.Close, uiString(R.string.mind_end)) { MindPlayer.stop() }
        }
        if (timing && !p.finished && p.kind != PlayKind.Guided) EndIn(p)
    }
}

/** After a session: minutes, days in a row, what the heart did, and one question. */
@Composable
private fun Finished(vm: AppViewModel, p: Playing, onClose: () -> Unit) {
    val scope = rememberCoroutineScope()
    val day = rememberPractice(vm, Practice.Meditate)
    var feel by remember { mutableIntStateOf(0) }
    val heart = remember { MindPlayer.heartChange() }
    Column(
        Modifier.fillMaxSize().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp), horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Canvas(Modifier.fillMaxWidth().height(190.dp)) { bloom(center, 62 * density, AuraClock.time * 0.12f, 0.95f) }
        Text(uiString(R.string.mind_done), style = AuraType.screenTitle, color = Color.White)
        Text(p.title, style = NoopType.subhead, color = Color.White.copy(alpha = 0.75f))
        NumberRow(
            listOfNotNull(
                Triple(uiString(R.string.nav_today), "${minutesShown(day.minutes)}", uiString(R.string.practice_of_goal, day.goal)),
                heart?.let { (from, to) -> Triple(uiString(R.string.mind_heart), "$from-$to", "bpm") },
            ),
        )
        if (day.streak > 0) NoopCard(padding = 18.dp) { Text(uiString(R.string.practice_streak, day.streak), style = NoopType.headline, color = Palette.textPrimary, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) }
        NoopCard {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text(uiString(R.string.mind_feel), style = NoopType.headline, color = Palette.textPrimary)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    for (level in 1..5) {
                        val name = uiString(R.string.mind_feel_level, level)
                        Canvas(
                            Modifier.size(52.dp).clickable(role = Role.RadioButton) {
                                feel = level
                                scope.launch { runCatching { MoodStore(vm.repo).setMood(PracticeStore.today(), level.toDouble()) } }
                            }.semantics { contentDescription = name },
                        ) { face(level, level == feel) }
                    }
                }
            }
        }
        AuraCta(uiString(R.string.mind_close), Modifier.fillMaxWidth(), icon = Icons.Filled.Check, onClick = onClose)
    }
}

/** A face in dots, from sad (1) to glad (5). */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.face(level: Int, on: Boolean) {
    val ink = if (on) Aura.Lime else Color.White
    dottedCircle(center, size.minDimension * 0.46f, if (on) 1f else 0.5f, ink)
    for (x in listOf(-1, 1)) drawCircle(ink, 2.2f * density, Offset(center.x + x * 8 * density, center.y - 6 * density))
    for (i in -3..3) drawCircle(ink, 1.5f * density, Offset(center.x + i * 3.6f * density, center.y + (9 + (level - 3) * (4 - i * i) * 0.55f) * density))
}

internal fun playClock(ms: Long): String {
    val s = ms / 1000
    return if (s >= 3600) "%d:%02d:%02d".format(java.util.Locale.US, s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(java.util.Locale.US, s / 60, s % 60)
}
