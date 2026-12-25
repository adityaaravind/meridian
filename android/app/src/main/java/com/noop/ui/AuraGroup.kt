package com.noop.ui

import androidx.compose.animation.AnimatedContentScope
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import kotlin.math.roundToInt
import kotlinx.coroutines.launch


/**
 * One look per part of the app. [flow] moves behind the screen, [hero] is its main card and [tint]
 * colours its ordinary cards, so each place is recognisable by colour alone.
 */
enum class Group(val flow: FlowPreset, val hero: AuraPreset, val tint: Color) {
    Home(Flow.Welcome, Aura.Charge, Color(0xFF9A8FA8)),
    Charge(FlowPreset(0xD968A8, 0x67266F, 0xF08A6E, 0), Aura.Charge, Color(0xFFD968A8)),
    Rest(FlowPreset(0x6B62C8, 0x121A66, 0x8FA8FF, 0), Aura.Dusk, Color(0xFF7C78E0)),
    Effort(FlowPreset(0xE0532F, 0x4A160E, 0xF2A24A, 0), Aura.Effort, Color(0xFFE0643C)),
    Stress(FlowPreset(0x6FAE96, 0x123A34, 0xC9D86A, 0), Aura.Sage, Color(0xFF7FB79F)),
    Heart(FlowPreset(0xC22A3C, 0x3A0716, 0xF06A5A, 0), Aura.Heart, Color(0xFFD8485A)),
    Nerve(FlowPreset(0x4A40C0, 0x0E0A36, 0x8F7BF0, 0), Aura.Indigo, Color(0xFF7A6FEA)),
    Breath(FlowPreset(0x1E8A58, 0x04261A, 0x8FC86A, 0), Aura.Resp, Color(0xFF3FAE7A)),
    Oxygen(FlowPreset(0x6A35C8, 0x160838, 0xB07BF0, 0), Aura.Spo2, Color(0xFF9A6BE8)),
    Warmth(FlowPreset(0xB8482A, 0x34100A, 0xF0A050, 0), Aura.Body, Color(0xFFE07A4C)),
    Mind(FlowPreset(0xF09A78, 0x2A1658, 0x9A7BF0, 0), Aura.Dawn, Color(0xFFE79A82)),
    Body(FlowPreset(0x2A87DD, 0x0A1A5C, 0x62C6D8, 0), Aura.Azure, Color(0xFF4E9BE0)),
    Coach(FlowPreset(0x8489D5, 0x2A2456, 0xE59F8E, 0), Aura.LampB, Color(0xFF9A92E0)),
    System(FlowPreset(0x4A4C5C, 0x15161C, 0x6E6A78, 0), Aura.LampG, Color(0xFF85868F)),
}

val LocalGroup = staticCompositionLocalOf { Group.System }

/** Which look a screen belongs to. */
internal fun groupFor(d: Destination): Group = when (d) {
    Destination.Today, Destination.Trends, Destination.WeeklyStory, Destination.Intelligence, Destination.Explore, Destination.Compare, Destination.CoupledView -> Group.Home
    Destination.Sleep, Destination.SmartAlarm -> Group.Rest
    Destination.Stress, Destination.Breathe -> Group.Stress
    Destination.Mind, Destination.Insights, Destination.InsightsHub, Destination.Meditate, Destination.MindList, Destination.MindSession, Destination.MindPlayer -> Group.Mind
    Destination.Move, Destination.Workouts, Destination.Strength, Destination.Intervals -> Group.Effort
    Destination.Live, Destination.Rhythm -> Group.Heart
    Destination.Body, Destination.Health, Destination.VitalSigns, Destination.VitalSignsDetail, Destination.Hydration, Destination.LabBook -> Group.Body
    Destination.Coach, Destination.CoachSettings -> Group.Coach
    else -> Group.System
}

/** A metric's own detail page wears the look of the score it belongs to. */
fun groupForMetric(key: String): Group = when (key) {
    HERO_CHARGE_METRIC_KEY -> Group.Charge
    HERO_REST_METRIC_KEY -> Group.Rest
    HERO_EFFORT_METRIC_KEY -> Group.Effort
    "rhr" -> Group.Heart
    "hrv" -> Group.Nerve
    "resp" -> Group.Breath
    "spo2", "vitality" -> Group.Oxygen
    "skin", "active_kcal" -> Group.Warmth
    "fitness_age", "vo2max_est" -> Group.Charge
    "steps_est" -> Group.System
    else -> Group.Body
}

private val BACKDROP = 460.dp

/** The group's moving colour at the top of a screen, melting into the dotted canvas. */
@Composable
fun BoxScope.GroupBackdrop(height: Dp = BACKDROP) {
    val flow = LocalGroup.current.flow
    val base = Palette.surfaceBase.toArgb() and 0xFFFFFF
    AuraCanvas(Modifier.matchParentSize())
    val lift = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    Box(
        // The shell starts screens below the status bar; the colour belongs behind it too.
        Modifier.fillMaxWidth().offset(y = -lift).height(height).alpha(if (Palette.isLight) 0.45f else 0.8f)
            .auraFlow(remember(flow, base) { flow.copy(base = base) }, fadeFrom = 0f, fadeTo = 0.98f),
    )
}

// MARK: - Opening a card into its screen

/** The look a card hands to the screen that grows out of it. [value] is its big number, if it has one. */
class CardFace(val bounds: Rect, val preset: AuraPreset, val value: String? = null)

/** The card a screen is growing out of, read by [CardOpening] while the screen moves. */
object CardMorph {
    private var tapped: CardFace? = null
    private var from: CardFace? = null
    private var route: String? = null

    /** Where screens sit in the window, so card and page share one set of coordinates. */
    var host by mutableStateOf(Rect.Zero)

    /** Called by the card, just before it asks to open its screen. */
    fun tap(bounds: Rect?, preset: AuraPreset, value: String? = null) {
        tapped = bounds?.let { CardFace(it, preset, value) }
    }

    /** Called by the shell with the screen that tap leads to. Null forgets it, so a tab never grows out of an old card. */
    fun claim(route: String?) {
        from = tapped
        tapped = null
        this.route = route
    }

    fun startFor(route: String?): CardFace? = from?.takeIf { route != null && this.route == route }
}

/** Remembers where this card sits, so its screen can grow out of it. */
fun Modifier.trackBounds(into: (Rect) -> Unit): Modifier = onGloballyPositioned { into(it.boundsInRoot()) }

const val OPEN_MS = 460
private const val APPEAR_MS = 220
private const val BUILD_AT = 0.8f
/** The longest frame the movement may count, so a busy phone slows it for a moment instead of skipping ahead. */
private const val MAX_FRAME_MS = 24f
/** After this long the movement stops waiting for a slow phone and frames count in full. */
private const val PATIENCE_MS = 700L
/** How long the shell keeps both screens alive, so a slowed movement still finishes. */
const val OPEN_HOLD_MS = 1500
private val openEase = CubicBezierEasing(0.3f, 0.0f, 0.1f, 1f)

private suspend fun MutableFloatState.moveTo(target: Float, millis: Int) {
    var last = withFrameNanos { it }
    val patient = last + PATIENCE_MS * 1_000_000
    while (floatValue != target) {
        val now = withFrameNanos { it }
        val step = ((now - last) / 1_000_000f).coerceAtMost(if (now < patient) MAX_FRAME_MS else Float.MAX_VALUE) / millis
        last = now
        floatValue = if (target > floatValue) (floatValue + step).coerceAtMost(target) else (floatValue - step).coerceAtLeast(target)
    }
}

/**
 * Hosts a screen that may have been opened from a card. The card's own surface grows until it fills the
 * display, and only then is the page built and faded in, so building it cannot break the movement. Back
 * plays it in reverse. A screen opened any other way is shown as it is, and the shell fades it.
 *
 * [closing] says whether the screen is really going away, as opposed to being covered by the next one.
 */
@OptIn(ExperimentalAnimationApi::class)
@Composable
fun AnimatedContentScope.CardOpening(route: String?, closing: () -> Boolean, content: @Composable () -> Unit) {
    val face = remember { CardMorph.startFor(route) }
    val still = rememberPoseStill()
    if (face == null || still) return content()
    var opened by rememberSaveable { mutableStateOf(false) }
    val grow = remember { mutableFloatStateOf(if (opened) 1f else 0f) }
    val appear = remember { mutableFloatStateOf(if (opened) 1f else 0f) }
    var built by remember { mutableStateOf(opened) }
    val leaving = transition.targetState == EnterExitState.PostExit && remember(transition.targetState) { closing() }
    LaunchedEffect(leaving) {
        if (leaving) {
            launch { appear.moveTo(0f, OPEN_MS / 2) }
            grow.moveTo(0f, OPEN_MS)
            built = false
        } else {
            // By here the easing has the card at full size to the eye, so the pause of building the page is hidden.
            grow.moveTo(BUILD_AT, OPEN_MS)
            built = true
            opened = true
            launch { grow.moveTo(1f, OPEN_MS) }
            withFrameNanos { }
            appear.moveTo(1f, APPEAR_MS)
        }
    }
    val gone by remember { derivedStateOf { grow.floatValue == 0f } }
    if (leaving && gone) return
    val surface by remember { derivedStateOf { grow.floatValue < 1f || appear.floatValue < 1f } }
    val host = CardMorph.host
    val card = face.bounds.translate(-host.left, -host.top)
    fun window(size: Size): Rect {
        val p = openEase.transform(grow.floatValue)
        return Rect(lerp(card.left, 0f, p), lerp(card.top, -host.top, p), lerp(card.right, size.width, p), lerp(card.bottom, size.height, p))
    }
    Box(Modifier.fillMaxSize()) {
        if (surface) Box(
            Modifier.layout { measurable, c ->
                val r = window(Size(c.maxWidth.toFloat(), c.maxHeight.toFloat()))
                val placed = measurable.measure(Constraints.fixed(r.width.roundToInt().coerceAtLeast(1), r.height.roundToInt().coerceAtLeast(1)))
                layout(c.maxWidth, c.maxHeight) { placed.place(r.left.roundToInt(), r.top.roundToInt()) }
            }.aura(face.preset, radius = Metrics.cardRadius),
        )
        if (built) Box(
            Modifier.matchParentSize().graphicsLayer { alpha = appear.floatValue }.drawWithContent {
                if (grow.floatValue >= 1f) return@drawWithContent drawContent()
                val r = window(size)
                val path = squirclePath(Size(r.width, r.height), Metrics.cardRadius.toPx()).apply { translate(Offset(r.left, r.top)) }
                clipPath(path) { this@drawWithContent.drawContent() }
            },
        ) { content() }
        // The number stays where the eye already is, until the page's own takes over.
        if (surface && face.value != null) Box(
            Modifier.offset { IntOffset(card.left.roundToInt(), card.top.roundToInt()) }
                .size(with(LocalDensity.current) { DpSize(card.width.toDp(), card.height.toDp()) })
                .graphicsLayer { alpha = (1f - appear.floatValue * 2.5f).coerceAtLeast(0f) }.clearAndSetSemantics { },
            contentAlignment = Alignment.Center,
        ) { Text(face.value, style = AuraType.dot(84f), color = Color.White, maxLines = 1, softWrap = false) }
    }
}

/**
 * Brings a long screen back to where it was left. Its charts load a moment after the screen returns, and
 * until then it is too short to hold the old position, so the position is asked for again while it fills up.
 */
@Composable
internal fun HoldPlace(list: LazyListState) {
    var index by rememberSaveable { mutableIntStateOf(0) }
    var offset by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(list) {
        var frames = if (index > 0 || offset > 0) HOLD_FRAMES else 0
        while (frames-- > 0 && !list.isScrollInProgress) {
            if (list.firstVisibleItemIndex != index || list.firstVisibleItemScrollOffset != offset) list.scrollToItem(index, offset)
            withFrameNanos { }
        }
        snapshotFlow { list.firstVisibleItemIndex to list.firstVisibleItemScrollOffset }.collect { (i, o) -> index = i; offset = o }
    }
}

private const val HOLD_FRAMES = 45
