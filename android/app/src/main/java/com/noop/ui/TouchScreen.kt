package com.noop.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Vibration
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.noop.R
import com.noop.touch.BuzzEvent
import com.noop.touch.BuzzPattern
import com.noop.touch.DoubleTapAction
import com.noop.touch.StrapTouch
import com.noop.touch.TouchTalk
import kotlinx.coroutines.delay

/** The strap as a way to give and get signals without a screen: tap it, feel it, set it. */
@Composable
fun TouchScreen(vm: AppViewModel, onOpen: (String) -> Unit) {
    val context = LocalContext.current
    val live by vm.live.collectAsStateWithLifecycle()
    var order by remember { mutableStateOf(TodayLayoutPrefs.order(context)) }
    var hidden by remember { mutableStateOf(TodayLayoutPrefs.hidden(context)) }
    var arranging by remember { mutableStateOf(false) }
    LazyScreenScaffold(title = uiString(R.string.room_touch), subtitle = uiString(if (live.bonded) R.string.touch_strap_on else R.string.touch_strap_off)) {
        order.filter { it.room == Room.Touch && it !in hidden }.forEach { section ->
            item(key = section.name) {
                when (section) {
                    TodaySection.TOUCH_TAP -> Column(verticalArrangement = Arrangement.spacedBy(Metrics.gap)) {
                        AskCard()
                        ReadCard()
                    }
                    TodaySection.TOUCH_PATTERNS -> PatternCard()
                    TodaySection.TOUCH_TIMER -> WristTimerCard()
                    TodaySection.TOUCH_CUES -> CuesCard(vm) { onOpen(Destination.Notifications.route) }
                    TodaySection.TOUCH_WATER -> WaterCard()
                    TodaySection.TOUCH_HOUR -> HourCard()
                    else -> Unit
                }
            }
        }
        item { Doors(Room.Touch.doors, onOpen) }
        item { CustomizeButton { arranging = true } }
    }
    if (arranging) RoomLayoutDialog(Room.Touch, order, hidden, onDismiss = { arranging = false }) { o, h -> order = o; hidden = h; arranging = false }
}

/** The name of a quiet card with one line on what it is for. */
@Composable
private fun CardTitle(title: String, about: String) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        CardHead(title)
        Text(about, style = NoopType.subhead, color = Palette.textSecondary)
    }
}

/** One to four double taps, each with a question or a job of its own, and the last thing the strap heard and said. */
@Composable
private fun AskCard() {
    val slots by StrapTouch.slots.collectAsStateWithLifecycle()
    val heard by StrapTouch.heard.collectAsStateWithLifecycle()
    val silent by StrapTouch.silent.collectAsStateWithLifecycle()
    LaunchedEffect(silent) { while (StrapTouch.checkSilent()) delay(5_000) }
    var picking by remember { mutableStateOf<Int?>(null) }
    val white = Color.White
    AuraCard(Aura.Moss, gap = 14.dp) {
        CardHead(uiString(R.string.touch_ask), Aura.Moss)
        Canvas(Modifier.fillMaxWidth().height(96.dp)) { strapArt(slots.any { it != DoubleTapAction.NONE }, AuraClock.time) }
        val h = heard
        Column(Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite }, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            AutoSizeValue(if (h == null) uiString(R.string.touch_ask_ready) else h.text ?: uiString(R.string.touch_heard, h.taps), style = AuraType.dot(36f), color = white)
            Text(
                if (silent) uiString(R.string.touch_silent) else if (h == null) uiString(R.string.touch_ask_about) else h.action?.let { uiString(it.nameRes) } ?: uiString(R.string.touch_counting),
                style = NoopType.subhead, color = white.copy(alpha = 0.82f),
            )
            if (h?.groups != null) TalkBars(h.groups, h.at, white, Modifier.padding(top = 8.dp))
            if (silent) AuraCta(uiString(R.string.touch_listen_again), Modifier.padding(top = 8.dp)) { StrapTouch.listenAgain() }
            AuraCta(uiString(R.string.touch_hush), Modifier.padding(top = 8.dp), icon = Icons.Filled.Stop) { StrapTouch.hush() }
        }
        slots.forEachIndexed { i, action ->
            val times = uiString(R.string.touch_times, i + 1)
            Row(
                Modifier.fillMaxWidth().clip(Squircle(Metrics.innerRadius)).background(Color.Black.copy(alpha = 0.24f))
                    .clickable(role = Role.Button, onClickLabel = uiString(R.string.touch_change)) { picking = i }
                    .padding(start = 16.dp, top = 6.dp, bottom = 6.dp, end = 6.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Canvas(Modifier.size(44.dp, 24.dp).semantics { contentDescription = times }) { tapDots(i + 1, white) }
                Text(
                    uiString(action.nameRes), style = NoopType.body, color = white.copy(alpha = if (action == DoubleTapAction.NONE) 0.6f else 1f),
                    maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                )
                Box(
                    Modifier.size(48.dp).clip(CircleShape).background(white.copy(alpha = if (action == DoubleTapAction.NONE) 0f else 0.14f))
                        .clickable(enabled = action != DoubleTapAction.NONE, role = Role.Button) { StrapTouch.run(action, i + 1) },
                    contentAlignment = Alignment.Center,
                ) { if (action != DoubleTapAction.NONE) Icon(Icons.Filled.PlayArrow, uiString(R.string.touch_try), tint = white, modifier = Modifier.size(22.dp)) }
            }
        }
    }
    picking?.let { slot ->
        NoopBottomSheet({ picking = null }) {
            Text(uiString(R.string.touch_times, slot + 1), style = NoopType.title2, color = Palette.textPrimary, modifier = Modifier.padding(vertical = 12.dp).semantics { heading() })
            DoubleTapAction.offered.sortedBy { it == DoubleTapAction.NONE }.forEach { a ->
                val on = slots[slot] == a
                Row(
                    Modifier.fillMaxWidth().clip(Squircle(Metrics.innerRadius)).background(if (on) Palette.textPrimary.copy(alpha = 0.12f) else Color.Transparent)
                        .selectable(on, role = Role.RadioButton) { StrapTouch.choose(slot, a); picking = null }.padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(uiString(a.nameRes), style = NoopType.body, color = Palette.textPrimary)
                        Text(uiString(a.aboutRes), style = NoopType.footnote, color = Palette.textSecondary)
                    }
                    if (on) Icon(Icons.Filled.Check, null, tint = Aura.Lime, modifier = Modifier.size(20.dp))
                }
            }
        }
    }
}

/** [n] double taps as pairs of dots, two pairs a line. */
internal fun DrawScope.tapDots(n: Int, color: Color) {
    val r = 3.2f * density
    val rows = (n + 1) / 2
    for (i in 0 until n) {
        val x = (i % 2) * 24 * density + r
        val y = center.y + (i / 2 - (rows - 1) / 2f) * 13 * density
        for (k in 0..1) drawCircle(color, r, Offset(x + k * 8.5f * density, y))
    }
}

/** A number as the strap buzzes it, left to right: long bars are fives, short ones are ones. They light up in time with the motor. */
@Composable
private fun TalkBars(groups: List<Int>, play: Long, ink: Color, modifier: Modifier = Modifier) {
    val steps = remember(groups) { TouchTalk.steps(groups) }
    val end = steps.last().let { (at, loops) -> at + loops * LOOP_MS }
    val sweep = remember { Animatable(1f) }
    LaunchedEffect(play) {
        if (System.currentTimeMillis() - play > 2_000) return@LaunchedEffect
        sweep.snapTo(0f)
        sweep.animateTo(1f, tween(end, easing = LinearEasing))
    }
    Canvas(modifier.fillMaxWidth().height(26.dp)) {
        // The same scale for every answer up to eight seconds, so a long buzz always looks as long.
        val perMs = size.width / maxOf(end, 8_000)
        steps.forEach { (at, loops) ->
            drawRoundRect(
                if (loops >= TouchTalk.LONG) Aura.Lime else ink, Offset(at * perMs, 0f), Size((loops * LOOP_MS * perMs).coerceAtLeast(7 * density), size.height),
                CornerRadius(5 * density), alpha = if (sweep.value * end >= at) 1f else 0.28f,
            )
        }
    }
}

/** The one rule behind every answer, and a way to learn it: the strap buzzes a number and you say which. */
@Composable
private fun ReadCard() {
    var asked by rememberSaveable { mutableStateOf<Int?>(null) }
    var picked by rememberSaveable { mutableStateOf<Int?>(null) }
    var right by rememberSaveable { mutableIntStateOf(0) }
    val choices = remember(asked) { asked?.let { TouchTalk.choices(it) }.orEmpty() }
    val ink = Palette.textPrimary
    NoopCard {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            CardTitle(uiString(R.string.touch_read), uiString(R.string.touch_read_about))
            for ((groups, words) in listOf(listOf(7) to R.string.touch_read_seven, listOf(6, 3) to R.string.touch_read_hours, listOf(0) to R.string.touch_read_none)) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    TalkBars(groups, 0, ink)
                    Text(uiString(words), style = NoopType.footnote, color = Palette.textSecondary)
                }
            }
            val n = asked
            if (n != null) {
                Text(
                    when (picked) {
                        null -> uiString(R.string.touch_practice_ask)
                        n -> uiString(R.string.touch_practice_right, n, right)
                        else -> uiString(R.string.touch_practice_wrong, n)
                    },
                    style = NoopType.body, color = ink, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
                if (picked == null) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    choices.forEach { c -> Pill(c.toString(), false) { picked = c; if (c == n) right++ else right = 0 } }
                } else TalkBars(listOf(n), 0, ink)
            }
            AuraCta(uiString(if (n != null && picked == null) R.string.touch_practice_repeat else R.string.touch_practice), Modifier.fillMaxWidth(), icon = Icons.Filled.Vibration) {
                if (asked == null || picked != null) { asked = ((1..10) - listOfNotNull(asked).toSet()).random(); picked = null }
                StrapTouch.feel(TouchTalk.steps(listOf(asked!!)))
            }
        }
    }
}

/** The band with its sensor in the middle. While a tap does something, two rings run out of it. */
private fun DrawScope.strapArt(live: Boolean, t: Float) {
    val h = size.height
    val body = Size(h * 0.92f, h * 0.62f)
    val band = h * 0.46f
    drawRoundRect(Color.White, Offset(0f, center.y - band / 2), Size(size.width, band), CornerRadius(band / 2), alpha = 0.14f)
    if (live) for (i in 0..1) {
        val p = (t * 0.45f + i * 0.16f) % 1f
        val grow = p * h * 0.75f
        drawRoundRect(
            Aura.Lime, Offset(center.x - body.width / 2 - grow, center.y - body.height / 2 - grow * 0.25f), Size(body.width + grow * 2, body.height + grow * 0.5f),
            CornerRadius(h * 0.2f + grow * 0.25f), style = Stroke(2.4f * density), alpha = (1f - p) * 0.8f,
        )
    }
    drawRoundRect(Color(0xFF141416), Offset(center.x - body.width / 2, center.y - body.height / 2), body, CornerRadius(h * 0.2f))
    drawCircle(if (live) Aura.Lime else Color.White.copy(alpha = 0.4f), 5 * density, center)
}

/** How long one loop of the motor lasts, about. */
private const val LOOP_MS = 500
private val BuzzPattern.lengthMs: Int get() = steps.last().let { (at, loops) -> at + loops * LOOP_MS }

/** Pick a moment, then tap a pad to feel a pattern and keep it for that moment. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PatternCard() {
    var event by rememberSaveable { mutableStateOf(BuzzEvent.Timer) }
    var chosen by remember(event) { mutableStateOf(StrapTouch.pattern(event)) }
    var played by remember { mutableIntStateOf(0) }
    NoopCard {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            CardTitle(uiString(R.string.touch_patterns), uiString(R.string.touch_patterns_about))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                BuzzEvent.entries.forEach { e -> Pill(uiString(e.nameRes), e == event) { event = e; played = 0 } }
            }
            BuzzPattern.entries.chunked(2).forEach { pair ->
                Row(horizontalArrangement = Arrangement.spacedBy(Metrics.gap)) {
                    pair.forEach { p ->
                        PatternPad(p, p == chosen, if (p == chosen) played else 0, Modifier.weight(1f)) {
                            chosen = p
                            StrapTouch.setPattern(event, p)
                            StrapTouch.feel(p)
                            played++
                        }
                    }
                }
            }
        }
    }
}

/** One pattern: its buzzes as bars from left to right, longer for a longer buzz. They light up as it plays; [play] counts the taps. */
@Composable
private fun PatternPad(p: BuzzPattern, on: Boolean, play: Int, modifier: Modifier, onTap: () -> Unit) {
    val press = remember { MutableInteractionSource() }
    val ink = Palette.textPrimary
    val sweep = remember { Animatable(1f) }
    LaunchedEffect(play) {
        if (play > 0) {
            sweep.snapTo(0f)
            sweep.animateTo(1f, tween(p.lengthMs, easing = LinearEasing))
        } else sweep.snapTo(1f)
    }
    Column(
        modifier.liquidPress(press).clip(Squircle(Metrics.innerRadius)).background(ink.copy(alpha = if (on) 0.18f else 0.07f))
            .selectable(on, press, indication = null, role = Role.RadioButton, onClick = onTap).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Canvas(Modifier.fillMaxWidth().height(30.dp)) {
            val perMs = size.width / BuzzPattern.entries.maxOf { it.lengthMs }
            p.steps.forEach { (at, loops) ->
                val lit = sweep.value * p.lengthMs >= at
                drawRoundRect(
                    if (on) Aura.Lime else ink, Offset(at * perMs, 0f), Size((loops * LOOP_MS * perMs - 2 * density).coerceAtLeast(6 * density), size.height),
                    CornerRadius(4 * density), alpha = if (lit) 1f else 0.3f,
                )
            }
        }
        Text(uiString(p.nameRes), style = NoopType.subhead, color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** A countdown that ends on the wrist: for rests between sets, tea or a sauna. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WristTimerCard() {
    val end by StrapTouch.timerEnd.collectAsStateWithLifecycle()
    var minutes by remember { mutableIntStateOf(StrapTouch.timerMinutes) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(end) {
        while (end != null) {
            now = System.currentTimeMillis()
            delay(500)
        }
    }
    val left = end?.let { ((it - now + 999) / 1000).coerceAtLeast(0) }
    NoopCard {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            CardTitle(uiString(R.string.touch_timer), uiString(R.string.touch_timer_about))
            Text(playClock((left ?: (minutes * 60L)) * 1000), style = AuraType.dot(64f), color = Palette.textPrimary, maxLines = 1)
            if (left == null) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(1, 2, 3, 5, 10, 15, 20, 30).forEach { m -> Pill(uiString(R.string.mind_minutes, m), m == minutes) { minutes = m; StrapTouch.timerMinutes = m } }
            }
            AuraCta(
                uiString(if (left == null) R.string.touch_timer_start else R.string.touch_timer_stop), Modifier.fillMaxWidth(),
                icon = if (left == null) Icons.Filled.PlayArrow else Icons.Filled.Stop,
            ) { if (left == null) StrapTouch.startTimer() else StrapTouch.stopTimer() }
        }
    }
}

/** Which moments buzz at all. */
@Composable
private fun CuesCard(vm: AppViewModel, onNotifications: () -> Unit) {
    val context = LocalContext.current
    val zone by vm.zoneCoaching.collectAsStateWithLifecycle()
    val easy by vm.zoneCoachRecovery.collectAsStateWithLifecycle()
    var sitting by remember { mutableStateOf(InactivityPrefs.enabled(context)) }
    NoopCard {
        Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
            CardTitle(uiString(R.string.touch_cues), uiString(R.string.touch_cues_about))
            val buzzes by StrapTouch.buzzes.collectAsStateWithLifecycle()
            SettingsToggleRow(uiString(R.string.touch_all), uiString(R.string.touch_all_about), buzzes) { StrapTouch.setBuzzes(it) }
            if (!buzzes) return@Column
            for ((key, name, about) in listOf(
                Triple(HapticPrefs.BREATHING, R.string.haptics_breathing_label, R.string.cue_breathing),
                Triple(HapticPrefs.INTERVALS, R.string.haptics_intervals_label, R.string.cue_intervals),
                Triple(HapticPrefs.LIVE_SESSION, R.string.haptics_live_session_label, R.string.cue_live),
                Triple(HapticPrefs.WORKOUT, R.string.haptics_workout_label, R.string.cue_workout),
            )) {
                var on by remember { mutableStateOf(HapticPrefs.enabled(context, key)) }
                SettingsToggleRow(uiString(name), uiString(about), on) { on = it; HapticPrefs.setEnabled(context, key, it) }
            }
            SettingsToggleRow(uiString(R.string.buzz_on_zone), uiString(R.string.cue_zone), zone) { vm.setZoneCoaching(it) }
            if (zone) SettingsToggleRow(uiString(R.string.cue_easy_title), uiString(R.string.cue_easy), easy) { vm.setZoneCoachRecovery(it) }
            SettingsToggleRow(uiString(R.string.buzz_on_sitting), uiString(R.string.cue_sitting), sitting) { sitting = it; InactivityPrefs.setBool(context, InactivityPrefs.ENABLED, it) }
            if (sitting && !NotifPrefs.getBool(context, NotifPrefs.MASTER, false))
                Text(uiString(R.string.l10n_automations_screen_notifications_are_off_so_this_can_b3dba7ee), style = NoopType.footnote, color = Palette.statusWarning,
                    modifier = Modifier.clickable(role = Role.Button, onClick = onNotifications).padding(vertical = 10.dp))
        }
    }
}

/** A light buzz as the hour turns, inside the hours you set. */
@Composable
private fun HourCard() {
    var every by remember { mutableIntStateOf(StrapTouch.hourEvery) }
    var from by remember { mutableIntStateOf(StrapTouch.hourFrom) }
    var to by remember { mutableIntStateOf(StrapTouch.hourTo) }
    NoopCard {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            CardTitle(uiString(R.string.touch_hour), uiString(R.string.touch_hour_about))
            BeadChoice(
                listOf(0, 60, 30), every, { uiString(when (it) { 0 -> R.string.touch_hour_off; 60 -> R.string.touch_hour_full; else -> R.string.touch_hour_half }) },
                { every = it; StrapTouch.setHour(every = it) }, Modifier.fillMaxWidth(),
            )
            if (every != 0) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TimeChip(from, uiString(R.string.touch_hour_from)) { from = it; StrapTouch.setHour(from = it) }
                Text("-", style = NoopType.body, color = Palette.textSecondary)
                TimeChip(to, uiString(R.string.touch_hour_to)) { to = it; StrapTouch.setHour(to = it) }
            }
        }
    }
}

/** Reminders to drink, on the wrist and on the phone, until the day's goal is reached. Also on the Hydration page. */
@Composable
internal fun WaterCard() {
    val context = LocalContext.current
    var water by remember { mutableStateOf(StrapTouch.water) }
    var heard by remember { mutableStateOf(true) }
    LifecycleResumeEffect(Unit) {
        heard = NotificationManagerCompat.from(context).areNotificationsEnabled()
        onPauseOrDispose { }
    }
    fun set(w: StrapTouch.Water) { water = w; StrapTouch.setWater(w) }
    NoopCard {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            CardTitle(uiString(R.string.touch_water), uiString(R.string.touch_water_about))
            BeadChoice(
                listOf(0, 60, 120, 180), water.every, { if (it == 0) uiString(R.string.touch_hour_off) else uiString(R.string.touch_water_hours, it / 60) },
                { set(water.copy(every = it)) }, Modifier.fillMaxWidth(),
            )
            if (water.every != 0) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    TimeChip(water.from, uiString(R.string.touch_hour_from)) { set(water.copy(from = it)) }
                    Text("-", style = NoopType.body, color = Palette.textSecondary)
                    TimeChip(water.to, uiString(R.string.touch_hour_to)) { set(water.copy(to = it)) }
                }
                if (!heard) Text(
                    uiString(R.string.touch_water_blocked), style = NoopType.footnote, color = Palette.statusWarning,
                    modifier = Modifier.clickable(role = Role.Button) { openNotificationSettings(context) }.padding(vertical = 10.dp),
                )
            }
        }
    }
}
