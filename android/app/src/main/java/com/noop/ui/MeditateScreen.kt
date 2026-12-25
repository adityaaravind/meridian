package com.noop.ui

import android.media.MediaPlayer
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.noop.R
import com.noop.mind.Bed
import com.noop.mind.Course
import com.noop.mind.Guide
import com.noop.mind.MindLibrary
import com.noop.mind.MindPlayer
import com.noop.mind.MindShelf
import com.noop.mind.MindToday
import com.noop.mind.MindVoice
import com.noop.mind.Practice
import com.noop.mind.Session
import com.noop.mind.Technique
import java.time.LocalDate
import java.time.LocalTime
import kotlin.math.roundToInt

internal const val PLAYER_ROUTE = "meditate_player"
internal fun sessionRoute(id: String) = "meditate_session/$id"
internal fun listRoute(id: String) = "meditate_list/$id"

/** Meditation: today's session, the daily practice, courses, techniques, sounds, stories and a plain timer. */
@Composable
fun MeditateScreen(vm: AppViewModel, open: (String) -> Unit) {
    val context = LocalContext.current
    val library = remember { MindLibrary.get(context) }
    val shelf = remember { MindShelf(context) }
    // Read each time the page is drawn: a session that just ended moves its course on.
    val done = shelf.done
    var tab by rememberSaveable { mutableIntStateOf(if (LocalTime.now().hour.let { it >= 21 || it < 4 }) 2 else 0) }
    val today = remember(done) { MindToday.pick(library, done, LocalDate.now(), LocalTime.now().hour) }
    val tabs = listOf(R.string.nav_meditate, R.string.breath_goal_focus, R.string.breath_goal_sleep)
    LazyScreenScaffold(title = uiString(R.string.nav_meditate)) {
        item { BeadChoice(tabs.indices.toList(), tab, { uiString(tabs[it]) }, { tab = it }, Modifier.fillMaxWidth()) }
        when (tab) {
            0 -> {
                item { TodayCard(today) { open(sessionRoute(today.id)) } }
                item { PracticeCard(vm, Practice.Meditate) }
                title(R.string.mind_right_now)
                tiles(library.topic("sos"), done, open)
                title(R.string.mind_courses)
                item { CourseCard(library, "basics", done, open) }
                item { CourseCard(library, "ease", done, open) }
                title(R.string.mind_techniques)
                item { TechniqueGrid(open) }
                val saved = shelf.favourites.mapNotNull(library::session)
                if (saved.isNotEmpty()) { title(R.string.mind_saved); tiles(saved, done, open) }
                val recent = shelf.recent.mapNotNull(library::session).filter { it !in saved }.take(4)
                if (recent.isNotEmpty()) { title(R.string.mind_recent); tiles(recent, done, open) }
                title(R.string.mind_singles)
                tiles(library.topic("calm") + library.topic("kindness") + library.topic("energy"), done, open)
                title(R.string.mind_timer)
                item { TimerCard { open(PLAYER_ROUTE) } }
            }
            1 -> {
                item { CourseCard(library, "attention", done, open) }
                title(R.string.mind_singles)
                tiles(library.topic("focus"), done, open)
                title(R.string.mind_sounds)
                item { SoundGrid(Bed.entries.filter { it.focus }, listOf(25, 45, 60, 90)) { open(PLAYER_ROUTE) } }
                title(R.string.mind_timer)
                item { TimerCard { open(PLAYER_ROUTE) } }
            }
            else -> {
                sleepList(library, done, open)
            }
        }
        item { VoiceCard() }
    }
}

/** Everything made for falling asleep. */
private fun LazyListScope.sleepList(library: MindLibrary, done: List<String>, open: (String) -> Unit) {
    title(R.string.mind_stories)
    tiles(library.topic("story"), done, open)
    title(R.string.mind_singles)
    tiles(library.topic("winddown"), done, open)
    item { CourseCard(library, "nights", done, open) }
    title(R.string.mind_sounds)
    item { SoundGrid(Bed.entries.filter { it.sleep }, listOf(15, 30, 60, 120)) { open(PLAYER_ROUTE) } }
}

private fun LazyListScope.title(id: Int) = item { SectionTitle(uiString(id)) }

@Composable
private fun SectionTitle(text: String) {
    Text(text, style = NoopType.title2, color = Palette.textPrimary, modifier = Modifier.padding(start = 6.dp, top = 8.dp).semantics { heading() })
}

/** Sessions two to a row. */
private fun LazyListScope.tiles(sessions: List<Session>, done: List<String>, open: (String) -> Unit, numbered: Boolean = false) =
    items(sessions.chunked(2).size) { row ->
        Row(horizontalArrangement = Arrangement.spacedBy(Metrics.gap)) {
            val pair = sessions.chunked(2)[row]
            pair.forEachIndexed { i, s ->
                SessionTile(s, s.id in done, if (numbered) row * 2 + i + 1 else null, Modifier.weight(1f)) { open(sessionRoute(s.id)) }
            }
            if (pair.size == 1) Spacer(Modifier.weight(1f))
        }
    }

/** A card that grows into the page it opens. */
@Composable
private fun MorphCard(preset: AuraPreset, modifier: Modifier, radius: Int = Metrics.cardRadius.value.toInt(), label: String? = null, onOpen: () -> Unit, content: @Composable () -> Unit) {
    val press = remember { MutableInteractionSource() }
    var bounds by remember { mutableStateOf<Rect?>(null) }
    Box(
        modifier.trackBounds { bounds = it }.liquidPress(press).aura(preset, radius = radius.dp)
            .clickable(press, indication = null, role = Role.Button, onClickLabel = label) { CardMorph.tap(bounds, preset); onOpen() },
    ) { content() }
}

@Composable
private fun SessionTile(s: Session, done: Boolean, number: Int?, modifier: Modifier, onOpen: () -> Unit) {
    MorphCard(topicPreset(s.topic), modifier.height(Metrics.halfCardHeight), onOpen = onOpen) {
        Column(Modifier.padding(18.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                Canvas(Modifier.size(58.dp)) { techniqueArt(s.technique, center, size.minDimension / 2.1f) }
                Spacer(Modifier.weight(1f))
                if (done) Icon(Icons.Filled.Check, uiString(R.string.mind_finished_part), tint = Aura.Lime, modifier = Modifier.size(20.dp))
                else if (number != null) Text(number.toString(), style = AuraType.dot(22f), color = Color.White.copy(alpha = 0.7f))
            }
            Spacer(Modifier.weight(1f))
            Text(s.title, style = NoopType.headline, color = Color.White, maxLines = 3, overflow = TextOverflow.Ellipsis)
            Text(uiString(R.string.mind_minutes, s.usual), style = NoopType.footnote, color = Color.White.copy(alpha = 0.72f))
        }
    }
}

@Composable
private fun TodayCard(s: Session, onOpen: () -> Unit) {
    val preset = topicPreset(s.topic)
    MorphCard(preset, Modifier.fillMaxWidth().height(250.dp), radius = 60, onOpen = onOpen) {
        Box(Modifier.fillMaxWidth().height(250.dp).drawBehind { techniqueArt(s.technique, Offset(size.width - 92 * density, 92 * density), 58 * density, AuraClock.time * 0.05f) }) {
            Text(uiString(R.string.nav_today), style = NoopType.subhead, color = Color.White.copy(alpha = 0.75f), modifier = Modifier.padding(start = 28.dp, top = 28.dp))
            Row(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(28.dp), verticalAlignment = Alignment.Bottom) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(s.title, style = AuraType.screenTitle, color = Color.White, maxLines = 2)
                    Text(uiString(techniqueName(s.technique)) + "  " + uiString(R.string.mind_minutes, s.usual), style = NoopType.subhead, color = Color.White.copy(alpha = 0.75f))
                }
                Box(Modifier.size(56.dp).background(Color.White, CircleShape), contentAlignment = Alignment.Center) { Icon(Icons.Filled.PlayArrow, null, tint = Color.Black, modifier = Modifier.size(28.dp)) }
            }
        }
    }
}

/** A course: its name and one dot per part, lit once that part is done. */
@Composable
private fun CourseCard(library: MindLibrary, id: String, done: List<String>, open: (String) -> Unit) {
    val course: Course = library.courses.first { it.id == id }
    val parts = library.topic(id)
    val finished = parts.count { it.id in done }
    MorphCard(topicPreset(id), Modifier.fillMaxWidth(), radius = 48, onOpen = { open(listRoute(id)) }) {
        Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(course.title, style = NoopType.title2, color = Color.White)
            Text(course.about, style = NoopType.footnote, color = Color.White.copy(alpha = 0.75f))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Canvas(Modifier.weight(1f).height(24.dp)) {
                    parts.forEachIndexed { i, s ->
                        val on = s.id in done
                        val next = !on && parts.take(i).all { it.id in done }
                        drawCircle(if (next) Aura.Lime else Color.White, (if (on || next) 5f else 2.6f) * density, Offset((6 + i * 19) * density, center.y), alpha = if (on || next) 1f else 0.5f)
                    }
                }
                Text(uiString(R.string.mind_part, finished, parts.size), style = NoopType.captionNumber, color = Color.White.copy(alpha = 0.8f))
            }
        }
    }
}

@Composable
private fun TechniqueGrid(open: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(Metrics.gap)) {
        Technique.entries.filter { it != Technique.Story }.chunked(2).forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(Metrics.gap)) {
                pair.forEach { t ->
                    MorphCard(Aura.Indigo, Modifier.weight(1f).height(92.dp.forText), radius = 38, onOpen = { open(listRoute(t.name)) }) {
                        Row(Modifier.fillMaxWidth().height(92.dp.forText).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Canvas(Modifier.size(42.dp)) { techniqueArt(t, center, size.minDimension / 2.1f) }
                            Text(uiString(techniqueName(t)), style = NoopType.subhead, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

/** Every sound as a moving card. A tap plays it for the time picked above. */
@Composable
private fun SoundGrid(beds: List<Bed>, minutes: List<Int>, onPlay: () -> Unit) {
    val context = LocalContext.current
    var length by rememberSaveable { mutableStateOf<Int?>(minutes[1]) }
    Column(verticalArrangement = Arrangement.spacedBy(Metrics.gap)) {
        BeadChoice(minutes + null, length, { it?.toString() ?: uiString(R.string.mind_open_end) }, { length = it }, Modifier.fillMaxWidth())
        beds.chunked(2).forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(Metrics.gap)) {
                pair.forEach { b ->
                    MorphCard(if (b == Bed.Fire) Aura.Ember else if (b.sleep) Aura.Navy else Aura.Azure, Modifier.weight(1f).height(140.dp), onOpen = { MindPlayer.sound(context, uiString(bedName(b)), b, length); onPlay() }) {
                        Box(Modifier.fillMaxWidth().height(140.dp).drawBehind { soundArt(b, Offset(center.x, 52 * density), 52 * density, AuraClock.time) }) {
                            Text(uiString(bedName(b)), style = NoopType.headline, color = Color.White, maxLines = 2, modifier = Modifier.align(Alignment.BottomStart).padding(18.dp))
                        }
                    }
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

/** Background sounds as a row of pills. The one in use when the row opens comes first, so it is never out of sight. */
@Composable
internal fun BedChoice(selected: Bed, onSelect: (Bed) -> Unit) {
    val beds = remember { listOf(selected) + (Bed.entries - selected) }
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        beds.forEach { b -> Pill(uiString(bedName(b)), b == selected) { onSelect(b) } }
    }
}

@Composable
internal fun Pill(text: String, on: Boolean, modifier: Modifier = Modifier, onPick: () -> Unit) {
    val tint = LocalGroup.current.tint
    AutoSizeValue(
        text, style = NoopType.subhead, color = if (on) Color.White else Palette.textSecondary, textAlign = TextAlign.Center,
        modifier = modifier.clip(RoundedCornerShape(50))
            .then(if (on) Modifier.bead(tint) else Modifier.background(Palette.textPrimary.copy(alpha = 0.09f)))
            .selectable(on, role = Role.RadioButton, onClick = onPick).padding(horizontal = if (modifier == Modifier) 18.dp else 2.dp, vertical = 13.dp),
    )
}

/** A silent sit of any length, with a bell on the way if wanted. */
@Composable
private fun TimerCard(onPlay: () -> Unit) {
    val context = LocalContext.current
    var minutes by rememberSaveable { mutableIntStateOf(10) }
    var bell by rememberSaveable { mutableStateOf<Int?>(null) }
    var bed by rememberSaveable { mutableStateOf(Bed.None) }
    val name = uiString(R.string.mind_timer)
    NoopCard {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(minutes.toString(), style = AuraType.dot(56f), color = Palette.textPrimary)
                Text("min", style = NoopType.subhead, color = Palette.textSecondary, modifier = Modifier.padding(bottom = 10.dp))
            }
            RulerPicker(minutes - 1, 90, { minutes = it + 1 }, uiString(R.string.mind_length), uiString(R.string.mind_minutes, minutes), longEvery = 5)
            Text(uiString(R.string.mind_bell), style = NoopType.footnote, color = Palette.textSecondary)
            BeadChoice(listOf(null, 1, 2, 5, 10), bell, { it?.toString() ?: uiString(R.string.mind_off) }, { bell = it }, Modifier.fillMaxWidth())
            Text(uiString(R.string.mind_sound), style = NoopType.footnote, color = Palette.textSecondary)
            BedChoice(bed) { bed = it }
            AuraCta(uiString(R.string.mind_begin), Modifier.fillMaxWidth(), icon = Icons.Filled.PlayArrow) { MindPlayer.timer(context, name, minutes, bell, bed); onPlay() }
        }
    }
}

/** Who speaks, heard as soon as they are picked, and how loud voice and sound are. */
@Composable
private fun VoiceCard() {
    val context = LocalContext.current
    LaunchedEffect(Unit) { MindPlayer.load(context) }
    NoopCard {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            var chosen by remember { mutableStateOf(Guide.chosen(context)) }
            var sample by remember { mutableStateOf<MediaPlayer?>(null) }
            DisposableEffect(Unit) { onDispose { sample?.release() } }
            Text(uiString(R.string.mind_voice), style = NoopType.headline, color = Palette.textPrimary)
            BeadChoice(Guide.pickable, chosen, { it.shown }, { chosen = it; Guide.choose(context, it); sample?.release(); sample = MindVoice.sample(context, it) }, Modifier.fillMaxWidth())
            LevelRulers()
        }
    }
}

/** Voice and background, each on its own ruler from 0 to 20. */
@Composable
internal fun LevelRulers() {
    var voice by remember { mutableIntStateOf((MindPlayer.voiceLevel * 20).roundToInt()) }
    var bed by remember { mutableIntStateOf((MindPlayer.bedLevel * 20).roundToInt()) }
    val voiceName = uiString(R.string.mind_level_voice)
    val bedName = uiString(R.string.mind_level_sound)
    Text(voiceName, style = NoopType.footnote, color = Palette.textSecondary)
    RulerPicker(voice, 21, { voice = it; MindPlayer.levels(voice = it / 20f) }, voiceName, "$voice", longEvery = 5, stepWidth = 14.dp)
    Text(bedName, style = NoopType.footnote, color = Palette.textSecondary)
    RulerPicker(bed, 21, { bed = it; MindPlayer.levels(bed = it / 20f) }, bedName, "$bed", longEvery = 5, stepWidth = 14.dp)
}

/** Every session of one course or one technique. */
@Composable
fun MindListScreen(id: String, open: (String) -> Unit) {
    val context = LocalContext.current
    val library = remember { MindLibrary.get(context) }
    val done = remember { MindShelf(context).done }
    val course = library.courses.firstOrNull { it.id == id }
    val technique = Technique.entries.firstOrNull { it.name == id }
    val sessions = if (course != null) library.topic(id) else library.sessions.filter { it.technique == technique }
    LazyScreenScaffold(title = course?.title ?: technique?.let { uiString(techniqueName(it)) } ?: uiString(R.string.nav_meditate)) {
        if (course != null) {
            val next = MindShelf.next(sessions, done)
            item { TodayCard(next) { open(sessionRoute(next.id)) } }
        }
        tiles(sessions, done, open, numbered = course != null)
    }
}

/** One session before it starts: what it is, how long, and what plays behind the voice. */
@Composable
fun MindSessionScreen(id: String, onPlay: () -> Unit) {
    val context = LocalContext.current
    val s = remember { MindLibrary.get(context).session(id) } ?: return
    val shelf = remember { MindShelf(context) }
    var saved by remember { mutableStateOf(id in shelf.favourites) }
    var minutes by rememberSaveable { mutableIntStateOf(s.usual) }
    var bed by rememberSaveable { mutableStateOf(s.sound) }
    LazyScreenScaffold(
        title = s.title,
        trailing = {
            RoundButton(if (saved) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder, uiString(if (saved) R.string.mind_unsave else R.string.mind_save)) { shelf.toggleFavourite(id); saved = !saved }
        },
    ) {
        item {
            Column(
                Modifier.fillMaxWidth().heroSurface(topicPreset(s.topic), radius = 60.dp)
                    .drawBehind { techniqueArt(s.technique, Offset(center.x, 130 * density), 84 * density, AuraClock.time * 0.05f) }
                    .padding(start = 28.dp, end = 28.dp, top = 244.dp, bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(uiString(techniqueName(s.technique)), style = NoopType.title2, color = if (Palette.isLight) Palette.textPrimary else Color.White)
                Text(s.about, style = NoopType.headline, color = if (Palette.isLight) Palette.textPrimary else Color.White)
            }
        }
        item { AuraCta(uiString(R.string.mind_begin), Modifier.fillMaxWidth(), icon = Icons.Filled.PlayArrow) { MindPlayer.guided(context, s, minutes, bed); onPlay() } }
        item {
            NoopCard {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    if (s.lengths.size > 1) {
                        Text(uiString(R.string.mind_length), style = NoopType.footnote, color = Palette.textSecondary)
                        BeadChoice(s.lengths, minutes, { it.toString() }, { minutes = it }, Modifier.fillMaxWidth())
                    }
                    Text(uiString(R.string.mind_sound), style = NoopType.footnote, color = Palette.textSecondary)
                    BedChoice(bed) { bed = it }
                }
            }
        }
    }
}
