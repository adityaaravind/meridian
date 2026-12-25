package com.noop.ui

import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Vibration
import androidx.compose.material3.Text
import androidx.compose.ui.platform.LocalContext
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsRun
import androidx.compose.material.icons.filled.MonitorHeart
import androidx.compose.material.icons.filled.SelfImprovement
import androidx.compose.material.icons.outlined.Adjust
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.noop.R

/** One way out of a room: the screen it opens and the colour it opens in. [route] and the name differ from the screen's own for one list out of many. */
internal class Door(
    val dest: Destination, val preset: AuraPreset, val route: String = dest.route,
    @StringRes val nameRes: Int = dest.titleRes, val icon: ImageVector = dest.icon,
)

/**
 * The places of the app, in the order of the bar. Everything about one subject lives in one room. [doors] are
 * the full pages behind it. The bar holds the few the user picked ([BottomBarStyleStore.rooms]); the others are
 * doors on Now.
 */
internal enum class Room(val dest: Destination, val icon: ImageVector, @StringRes val nameRes: Int, val preset: AuraPreset, val doors: List<Door>) {
    Night(
        Destination.Sleep, Icons.Outlined.Bedtime, R.string.room_night, Aura.Rest,
        listOf(Door(Destination.SmartAlarm, Aura.Indigo)),
    ),
    Body(
        Destination.Body, Icons.Filled.MonitorHeart, R.string.room_body, Aura.Azure,
        listOf(Door(Destination.Trends, Aura.Charge), Door(Destination.Health, Aura.Indigo), Door(Destination.VitalSigns, Aura.Heart), Door(Destination.Hydration, Aura.Ocean)),
    ),
    Now(Destination.Today, Icons.Outlined.Adjust, R.string.room_now, Aura.Charge, emptyList()),
    Move(
        Destination.Move, Icons.AutoMirrored.Filled.DirectionsRun, R.string.room_move, Aura.Effort,
        listOf(Door(Destination.Live, Aura.Heart), Door(Destination.Workouts, Aura.Effort)),
    ),
    Mind(
        Destination.Mind, Icons.Filled.SelfImprovement, R.string.room_mind, Aura.Dawn,
        listOf(Door(Destination.Stress, Aura.Sage), Door(Destination.Insights, Aura.Dawn, nameRes = R.string.today_section_journal), Door(Destination.Coach, Aura.LampB)),
    ),
    Touch(
        Destination.Touch, Icons.Filled.Vibration, R.string.room_touch, Aura.Moss,
        listOf(Door(Destination.Automations, Aura.Orange), Door(Destination.Notifications, Aura.Magenta)),
    );

    companion object {
        val defaultBar = listOf(Night, Now, Move, Mind)

        /** The rooms on the bar from a stored list. Now is always there: it leads to every other room. */
        fun bar(raw: String?): List<Room> {
            val picked = raw?.split(",")?.mapNotNull { n -> entries.firstOrNull { it.name == n } } ?: return defaultBar
            return entries.filter { it in picked || it == Now }.take(MAX_ON_BAR)
        }

        const val MAX_ON_BAR = 5

        /** The room a screen belongs to, so the bar keeps showing where you are on a page inside it. */
        fun of(d: Destination): Room = entries.firstOrNull { it.dest == d || it.doors.any { door -> door.route == d.route } } ?: when (d) {
            Destination.VitalSignsDetail, Destination.WeeklyStory -> Body
            Destination.Strength, Destination.Intervals -> Move
            Destination.Breathe, Destination.Meditate, Destination.MindList, Destination.MindSession, Destination.MindPlayer, Destination.CoachSettings, Destination.InsightsHub -> Mind
            else -> Now
        }
    }
}

/** The pages behind a room as one row of round buttons. Each page grows out of its own button. */
@Composable
internal fun Doors(doors: List<Door>, onOpen: (String) -> Unit) {
    val shown = if (BottomBarStyleStore.coachEnabled) doors else doors.filterNot { it.dest == Destination.Coach }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
        shown.forEach { door ->
            val press = remember { MutableInteractionSource() }
            var bounds by remember { mutableStateOf<Rect?>(null) }
            Column(
                Modifier.weight(1f).liquidPress(press)
                    .clickable(press, indication = null, role = Role.Button) { CardMorph.tap(bounds, door.preset); onOpen(door.route) }
                    .semantics(mergeDescendants = true) {},
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(Modifier.trackBounds { bounds = it }.size(64.dp).aura(door.preset, radius = 32.dp), contentAlignment = Alignment.Center) {
                    Icon(door.icon, null, tint = Color.White, modifier = Modifier.size(24.dp))
                }
                AutoSizeValue(stringResource(door.nameRes), style = NoopType.footnote, color = Palette.textPrimary, textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 4.dp))
            }
        }
    }
}

/** The way to a page's card list, the same at the foot of every room. */
@Composable
internal fun CustomizeButton(onClick: () -> Unit) {
    Box(Modifier.fillMaxWidth().padding(top = 6.dp), contentAlignment = Alignment.Center) {
        Row(
            Modifier.matteGlass(RoundedCornerShape(50)).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 24.dp, vertical = 15.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(Icons.Filled.Tune, null, tint = Palette.textPrimary, modifier = Modifier.size(20.dp))
            Text(uiString(R.string.customize_page), style = NoopType.headline, color = Palette.textPrimary)
        }
    }
}

/** Which rooms sit on the bar. Now always does. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun BarRooms() {
    val context = LocalContext.current
    val on = BottomBarStyleStore.rooms
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(uiString(R.string.bar_rooms), style = NoopType.headline, color = Palette.textPrimary)
        Text(uiString(R.string.bar_rooms_note, Room.MAX_ON_BAR), style = NoopType.footnote, color = Palette.textSecondary)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            (Room.entries - Room.Now).forEach { r ->
                Pill(uiString(r.nameRes), r in on) { if (r in on) BottomBarStyleStore.setRooms(context, on - r) else if (on.size < Room.MAX_ON_BAR) BottomBarStyleStore.setRooms(context, on + r) }
            }
        }
    }
}
