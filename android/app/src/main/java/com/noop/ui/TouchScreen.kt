package com.noop.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.TouchApp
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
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
                    TodaySection.TOUCH_TAP -> TapCard()
                    TodaySection.TOUCH_PATTERNS -> PatternCard()
                    TodaySection.TOUCH_TIMER -> WristTimerCard()
                    TodaySection.TOUCH_CUES -> CuesCard(vm)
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

@Composable
private fun CardTitle(title: String, about: String, color: Color = Color.White) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, style = NoopType.title2, color = color, modifier = Modifier.semantics { heading() })
        Text(about, style = NoopType.subhead, color = color.copy(alpha = 0.8f))
    }
}

/** What a double tap does: one choice out of a list, with the strap drawn above it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TapCard() {
    val action by StrapTouch.action.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxWidth().aura(Aura.Moss, radius = 56.dp).padding(26.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Canvas(Modifier.fillMaxWidth().height(120.dp)) { strapArt(action != DoubleTapAction.NONE, AuraClock.time) }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(uiString(R.string.touch_tap), style = NoopType.subhead, color = Color.White.copy(alpha = 0.8f))
            AutoSizeValue(uiString(action.nameRes), style = AuraType.dot(32f), color = Color.White)
            Text(uiString(action.aboutRes), style = NoopType.subhead, color = Color.White.copy(alpha = 0.8f))
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            DoubleTapAction.entries.forEach { a -> GlassPill(uiString(a.nameRes), a == action) { StrapTouch.choose(a) } }
        }
        AuraCta(uiString(R.string.touch_try), Modifier.fillMaxWidth(), icon = Icons.Filled.TouchApp, enabled = action != DoubleTapAction.NONE) { StrapTouch.run(action) }
    }
}

/** A choice on a coloured card: white when chosen. */
@Composable
private fun GlassPill(text: String, on: Boolean, onPick: () -> Unit) {
    Text(
        text, style = NoopType.subhead, color = if (on) Color.Black else Color.White, maxLines = 1,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = if (on) 1f else 0.16f))
            .selectable(on, role = Role.RadioButton, onClick = onPick).padding(horizontal = 16.dp, vertical = 14.dp),
    )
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
private const val LOOP_MS = 280
private val BuzzPattern.lengthMs: Int get() = steps.last().let { (at, loops) -> at + loops * LOOP_MS }

/** Pick a moment, then tap a pad to feel a pattern and keep it for that moment. */
@Composable
private fun PatternCard() {
    var event by rememberSaveable { mutableStateOf(BuzzEvent.Timer) }
    var chosen by remember(event) { mutableStateOf(StrapTouch.pattern(event)) }
    var played by remember { mutableIntStateOf(0) }
    Column(Modifier.fillMaxWidth().aura(Aura.Magenta, radius = 56.dp).padding(vertical = 26.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Box(Modifier.padding(horizontal = 26.dp)) { CardTitle(uiString(R.string.touch_patterns), uiString(R.string.touch_patterns_about)) }
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 26.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BuzzEvent.entries.forEach { e -> GlassPill(uiString(e.nameRes), e == event) { event = e; played = 0 } }
        }
        Column(Modifier.padding(horizontal = 26.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            BuzzPattern.entries.chunked(2).forEach { pair ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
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
    val sweep = remember { Animatable(1f) }
    LaunchedEffect(play) {
        if (play > 0) {
            sweep.snapTo(0f)
            sweep.animateTo(1f, tween(p.lengthMs, easing = LinearEasing))
        } else sweep.snapTo(1f)
    }
    Column(
        modifier.liquidPress(press).clip(Squircle(32.dp)).background(if (on) Color.White.copy(alpha = 0.26f) else Color.Black.copy(alpha = 0.22f))
            .selectable(on, press, indication = null, role = Role.RadioButton, onClick = onTap).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Canvas(Modifier.fillMaxWidth().height(30.dp)) {
            val perMs = size.width / BuzzPattern.entries.maxOf { it.lengthMs }
            p.steps.forEach { (at, loops) ->
                val lit = sweep.value * p.lengthMs >= at
                drawRoundRect(
                    if (on) Aura.Lime else Color.White, Offset(at * perMs, 0f), Size((loops * LOOP_MS * perMs - 2 * density).coerceAtLeast(6 * density), size.height),
                    CornerRadius(4 * density), alpha = if (lit) 1f else 0.3f,
                )
            }
        }
        Text(uiString(p.nameRes), style = NoopType.subhead, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** A countdown that ends on the wrist: for rests between sets, tea or a sauna. */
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
    val left = end?.let { ((it - now + 999) / 1000).coerceIn(0, minutes * 60L) }
    Column(Modifier.fillMaxWidth().aura(Aura.Orange, radius = 56.dp).padding(vertical = 26.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Box(Modifier.padding(horizontal = 26.dp)) { CardTitle(uiString(R.string.touch_timer), uiString(R.string.touch_timer_about)) }
        Text(
            playClock((left ?: (minutes * 60L)) * 1000), style = AuraType.dot(64f), color = Color.White, maxLines = 1,
            modifier = Modifier.padding(horizontal = 26.dp),
        )
        if (left == null) Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 26.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(1, 2, 3, 5, 10, 15, 20, 30).forEach { m -> GlassPill(uiString(R.string.mind_minutes, m), m == minutes) { minutes = m; StrapTouch.timerMinutes = m } }
        }
        AuraCta(
            uiString(if (left == null) R.string.touch_timer_start else R.string.touch_timer_stop), Modifier.fillMaxWidth().padding(horizontal = 26.dp),
            icon = if (left == null) Icons.Filled.PlayArrow else Icons.Filled.Stop,
        ) { if (left == null) StrapTouch.startTimer() else StrapTouch.stopTimer() }
    }
}

/** Which moments buzz at all. */
@Composable
private fun CuesCard(vm: AppViewModel) {
    val context = LocalContext.current
    val zone by vm.zoneCoaching.collectAsStateWithLifecycle()
    val easy by vm.zoneCoachRecovery.collectAsStateWithLifecycle()
    var sitting by remember { mutableStateOf(InactivityPrefs.enabled(context)) }
    NoopCard(padding = 26.dp) {
        Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
            CardTitle(uiString(R.string.touch_cues), uiString(R.string.touch_cues_about), Palette.textPrimary)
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
                Text(uiString(R.string.l10n_automations_screen_notifications_are_off_so_this_can_b3dba7ee), style = NoopType.footnote, color = Palette.statusWarning)
        }
    }
}

/** A light buzz as the hour turns, inside the hours you set. */
@Composable
private fun HourCard() {
    var every by remember { mutableIntStateOf(StrapTouch.hourEvery) }
    var from by remember { mutableIntStateOf(StrapTouch.hourFrom) }
    var to by remember { mutableIntStateOf(StrapTouch.hourTo) }
    NoopCard(padding = 26.dp) {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            CardTitle(uiString(R.string.touch_hour), uiString(R.string.touch_hour_about), Palette.textPrimary)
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
    NoopCard(padding = 26.dp) {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            CardTitle(uiString(R.string.touch_water), uiString(R.string.touch_water_about), Palette.textPrimary)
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
