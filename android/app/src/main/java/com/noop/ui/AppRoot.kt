package com.noop.ui

import androidx.compose.material.icons.filled.Vibration
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.semantics.Role
import androidx.compose.animation.AnimatedContentScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeIn
import androidx.navigation.NavBackStackEntry
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CompareArrows
import androidx.compose.material.icons.automirrored.filled.DirectionsRun
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.Air
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.HealthAndSafety
import androidx.compose.material.icons.filled.Hexagon
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.MonitorHeart
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.automirrored.filled.Rule
import androidx.compose.material.icons.filled.Sensors
import androidx.compose.material.icons.filled.BatteryStd
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SelfImprovement
import androidx.compose.material.icons.filled.Spa
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Timeline
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.noop.R
import com.noop.analytics.FusionSource
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NamedNavArgument
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable as navComposable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.noop.push.SelfHostedPushScreen

// MARK: - Navigation model
//
// The macOS app's sidebar holds many sections; on Android (mirroring the iOS RootTabView) we surface
// them through a unified floating "glass" bottom bar (Today · Trends · Sleep · More) for the everyday
// screens, with a "More" sheet that lists the full grouped set — so every destination is one tap away
// without a global hamburger/drawer. Destinations are grouped exactly as the sidebar groups them.
// Routes whose screens belong to later waves point at a ComingSoon placeholder so the app compiles today.

/** A single drawer destination: stable route, display title (localized via [titleRes]), sidebar icon. */
internal enum class Destination(
    val route: String,
    @StringRes val titleRes: Int,
    val icon: ImageVector,
) {
    // Group: Today
    Today("today", R.string.nav_today, Icons.Filled.Home),
    Intelligence("intelligence", R.string.nav_intelligence, Icons.Filled.Psychology),
    // Optional, default-OFF (task #43): the Coupled view (WHOOP-style day read). Reached ONLY via the
    // Today dashboard "Coupled view" card tap-through, so it is deliberately not a [Door] of any room.
    CoupledView("coupled_view", R.string.nav_coupled_view, Icons.Filled.Hexagon),

    // Group: Live
    Live("live", R.string.nav_live, Icons.Filled.FavoriteBorder),
    Intervals("intervals", R.string.nav_intervals, Icons.Filled.Timeline),

    // Group: Recovery
    Sleep("sleep", R.string.nav_sleep, Icons.Filled.Bedtime),
    Breathe("breathe", R.string.nav_breathe, Icons.Filled.Air),
    Stress("stress", R.string.nav_stress, Icons.Filled.Spa),
    Meditate("meditate", R.string.nav_meditate, Icons.Filled.SelfImprovement),
    // Opened from Meditate: a course or a technique, one session, and what plays now.
    MindList("meditate_list/{id}", R.string.nav_meditate, Icons.Filled.SelfImprovement),
    MindSession("meditate_session/{id}", R.string.nav_meditate, Icons.Filled.SelfImprovement),
    MindPlayer(PLAYER_ROUTE, R.string.nav_meditate, Icons.Filled.SelfImprovement),

    // Group: Activity
    Workouts("workouts", R.string.nav_workouts, Icons.AutoMirrored.Filled.DirectionsRun),
    Strength("strength", R.string.nav_strength, Icons.Filled.FitnessCenter),
    Trends("trends", R.string.nav_trends, Icons.AutoMirrored.Filled.TrendingUp),
    // Opened from a card on Trends, or on Home on a Monday; {week} counts back from this week (0, -1, ...).
    WeeklyStory("weekly_story/{week}", R.string.story_title, Icons.Filled.AutoAwesome),

    // The rooms that are not a page of their own already (see [Room]).
    Body("body", R.string.room_body, Icons.Filled.MonitorHeart),
    Move("move", R.string.room_move, Icons.Filled.FitnessCenter),
    Mind("mind", R.string.room_mind, Icons.Filled.Air),
    Touch("touch", R.string.room_touch, Icons.Filled.Vibration),

    // Group: Insight
    Coach("coach", R.string.nav_coach, Icons.Filled.AutoAwesome),
    // Coach settings (#2243), reached ONLY from the strip on the Coach page, so like [CoupledView]
    // it is deliberately not a [Door] of any room.
    CoachSettings("coach_settings", R.string.coach_settings, Icons.Filled.Tune),
    InsightsHub("insights_hub", R.string.nav_insights_hub, Icons.Filled.Insights),
    Insights("insights", R.string.nav_insights, Icons.Filled.Insights),
    Explore("explore", R.string.nav_explore, Icons.Filled.Explore),
    Compare("compare", R.string.nav_compare, Icons.AutoMirrored.Filled.CompareArrows),

    // Group: Health
    Health("health", R.string.nav_health, Icons.Filled.MonitorHeart),
    Hydration("hydration", R.string.nav_hydration, Icons.Filled.WaterDrop),
    VitalSigns("vital_signs", R.string.nav_vital_signs, Icons.Filled.HealthAndSafety),
    VitalSignsDetail("vital_detail/{key}", R.string.nav_vital_signs, Icons.Filled.HealthAndSafety),
    LabBook("lab_book", R.string.nav_lab_book, Icons.Filled.HealthAndSafety),
    Rhythm("rhythm", R.string.nav_rhythm, Icons.Filled.MonitorHeart),
    AppleHealth("apple_health", R.string.nav_apple_health, Icons.Filled.HealthAndSafety),

    // Group: System
    Automations("automations", R.string.nav_automations, Icons.Filled.Bolt),
    // "Alarms" is the ONE alarm surface (#766): the phone-based Wake Window (light-sleep detection with a
    // guaranteed OS backup), the strap's own firmware wake-alarm, and the wind-down reminder, all in one
    // place. Previously "Wake Window" (#730), but the strap alarm moved in from Automations so the broader
    // name fits. Route id stays "smart_alarm" (display string only).
    SmartAlarm("smart_alarm", R.string.nav_alarms, Icons.Filled.Alarm),
    Devices("devices", R.string.nav_devices, Icons.Filled.Sensors),
    // The plain 4.0 vs 5.0/MG capability grid — what NOOP reads live off each strap vs import-only.
    NoopLimitations("noop_limitations", R.string.nav_noop_limitations, Icons.AutoMirrored.Filled.Rule),
    DataSources("data_sources", R.string.nav_data_sources, Icons.Filled.Storage),
    BackupSync("backup_sync", R.string.nav_backup_sync, Icons.Filled.CloudSync),
    FusedRecord("fused_record", R.string.nav_fused_record, Icons.AutoMirrored.Filled.CompareArrows),
    Notifications("notifications", R.string.nav_notifications, Icons.Filled.Notifications),
    PowerSaving("power_saving", R.string.nav_power_saving, Icons.Filled.BatteryStd),
    Settings("settings", R.string.nav_settings, Icons.Filled.Settings),
    // Experimental and intentionally absent from More: reachable only through Settings > Advanced.
    SelfHostedPush("self_hosted_push", R.string.nav_self_hosted_push, Icons.Filled.CloudSync),
    // Nested Settings destination shared by the Settings row and a blank WHOOP 4.0 Steps tile (#1515).
    // Deliberately not a [Door] of any room: it is contextual.
    StepsCalibration(
        "steps_calibration",
        R.string.l10n_settings_screen_steps_estimate_ce7a604d,
        Icons.Filled.Tune,
    ),
    TestCentre("test_centre", R.string.nav_test_centre, Icons.Filled.BugReport),
    GroundTruthCollector("ground_truth_collector", R.string.ground_truth_title, Icons.Filled.Sensors),

    // The strap, the data and the app's own settings. Opened from the picture at the top of Now.
    More("more", R.string.room_you, Icons.Filled.Tune);


    companion object {
        /** Resolve the destination owning the current back-stack route (defaults to Today). */
        fun forRoute(route: String?): Destination =
            entries.firstOrNull {
                // Match parameterised routes (e.g. "vital_detail/rhr" vs "vital_detail/{key}") by
                // base path so the top-bar title resolves correctly on a detail screen, not "Today".
                it.route == route || it.route.substringBefore('/') == route?.substringBefore('/')
            } ?: Today
    }
}

/** The pages on You: what the strap does, what happens to the data, and the app itself. */
internal val youTiles: List<Door> = listOf(
    Door(Destination.Devices, Aura.Moss), Door(Destination.PowerSaving, Aura.Forest),
    Door(Destination.BackupSync, Aura.Azure), Door(Destination.DataSources, Aura.Indigo),
    Door(Destination.AppleHealth, Aura.Ocean), Door(Destination.NoopLimitations, Aura.LampG),
    Door(Destination.Settings, Aura.Dusk),
)

/** Screens outside the core set. They open from Settings > Advanced and work as before. */
internal val advancedScreens: List<Destination> = listOf(
    Destination.InsightsHub, Destination.Intelligence, Destination.Explore,
    Destination.Compare, Destination.LabBook, Destination.Rhythm, Destination.FusedRecord, Destination.TestCentre,
)

/**
 * #1839: should the overlay bar be hidden right now?
 *
 * Pure so the decision is testable without Compose — the separation the #90 prototype got right.
 *
 * Gated on [overlay] deliberately. In the slot layout the Scaffold has RESERVED the bar's space, so
 * translating the bar away would leave an empty band rather than handing the space back to content —
 * visibly worse than not hiding at all. Auto-hide only makes sense over content.
 */
internal fun shouldHideBar(
    autoHide: Boolean,
    overlay: Boolean,
    scrollingDown: Boolean,
    pinned: Boolean = false,
): Boolean = !pinned && autoHide && overlay && scrollingDown

/**
 * #1839: does this scroll delta change the direction, or is it noise?
 *
 * Returns true for "scrolling down into the page", false for up, and null when the movement is under
 * [threshold] and should be ignored — without that, a fingertip tremor flickers the bar continuously.
 * A NEGATIVE delta means content moved up, which is the user scrolling down.
 */
internal fun scrollDirectionChange(delta: Float, threshold: Float): Boolean? = when {
    delta <= -threshold -> true
    delta >= threshold -> false
    else -> null
}

/**
 * #1839: the 0..1 collapse fraction the bar's transform rides.
 *
 * Reduce Motion pins it to 0 — VISIBLE — rather than snapping between hidden and shown. A bar that
 * teleports away without animation reads as a glitch, and someone who has asked for less motion is the
 * last person who should get that. #90 snapped to 0/1 instead; keeping the bar put is the kinder reading.
 */
internal fun barCollapseFraction(hidden: Boolean, reduceMotion: Boolean): Float =
    if (reduceMotion) 0f else if (hidden) 1f else 0f

/**
 * #1836: which bottom-bar layout to use, snapshot-backed so the Settings toggle applies without a
 * relaunch (the same shape as `BackgroundImageStore.enabled`).
 *
 * Default ON as of #1841. It shipped switchable and default-off first so it could be tried without being
 * imposed; the overlay was then confirmed on a device. The switch stays, so anyone who dislikes it — or
 * hits a screen that misbehaves — can put the reserved-slot layout back.
 *
 * An explicit choice is preserved either way: `getBoolean(key, true)` returns a stored `false` for someone
 * who turned it off, and only an install that never touched the setting picks up the new default.
 */
object BottomBarStyleStore {
    /** True = the overlay bar (glass over the screen's own backdrop). False = the reserved slot. */
    var overlay by mutableStateOf(true)
        private set

    /**
     * The bar's MEASURED height, published so [ScreenScaffold] can clear it.
     *
     * This is the half that makes the overlay actually do something. Moving the bar out of the slot is not
     * enough on its own: a screen's backdrop is painted INSIDE the screen, so while the screen is inset
     * above the bar the backdrop stops there too and the glass has nothing behind it but the shell's
     * container colour. The screen has to reach the bottom edge, with its scrolling CONTENT clearing the
     * bar instead — which is what this height is for.
     */
    var barHeight by mutableStateOf(0.dp)
        internal set

    /**
     * The inset a screen's CONTENT should add, which is the bar height only while the overlay is on.
     * A single accessor so callers cannot forget the `overlay` half and inset content in the slot
     * layout, where the Scaffold has already reserved that space.
     */
    fun barHeightForContent(): Dp = if (overlay) barHeight else 0.dp

    /**
     * How see-through the bar's glass is, in EIGHT steps: 1 the most transparent, 8 solid.
     *
     * A step rather than a raw float so the two ends are reachable and every stop is repeatable - a
     * continuous slider on a bar this small mostly produces values a user cannot tell apart or return to.
     * The mapping is linear from 0.30 to 1.00, which puts the SHIPPED 0.80 exactly on step 6, so an
     * install that never touches this is byte-identical to before.
     */
    var opacityStep by mutableStateOf(DEFAULT_OPACITY_STEP)
        private set

    /** The alpha for [opacityStep]. Step 1 = 0.30 ... step 6 = 0.80 (the shipped value) ... step 8 = 1.00. */
    val barAlpha: Float get() = alphaForOpacityStep(opacityStep)

    /**
     * How much bigger the bar is drawn, from 1x to 2x.
     *
     * Scales the bar's CONTENT - icon, label and the padding around them - rather than applying a
     * graphics scale to the finished bar, which would blur it and leave the touch targets where they
     * were. The bar's height is measured and republished either way ([barHeight]), so screens keep
     * clearing it correctly at any size without a second number to maintain.
     */
    var scale by mutableStateOf(DEFAULT_SCALE)
        private set

    /**
     * Hold the bar visible regardless of auto-hide, while something is adjusting how it LOOKS.
     *
     * The transparency slider sits below the fold in Settings, so reaching it means scrolling down -
     * which is exactly what auto-hide reads as "hide the bar". The control's live preview was therefore
     * invisible at the moment it mattered, and touching the slider does not scroll, so nothing brought
     * the bar back. Pinning while the drag is in flight is the narrowest fix: auto-hide is untouched as
     * a setting, and the pin lasts only as long as a finger is down.
     */
    var previewPinned by mutableStateOf(false)
        private set

    /** Named `pinPreview` rather than `setPreviewPinned`: the latter is the property's own generated
     *  setter, and declaring both is a JVM signature clash. */
    fun pinPreview(value: Boolean) {
        previewPinned = value
    }

    /**
     * Move the bar NOW without persisting, for a slider drag.
     *
     * Separate from [setOpacityStep] because a drag emits a value per frame: persisting each one would
     * write SharedPreferences dozens of times to record a decision the user makes once, on release. The
     * card-opacity slider already splits it this way; this is the same split, not a new idea.
     */
    fun previewOpacityStep(step: Int) {
        opacityStep = step.coerceIn(MIN_OPACITY_STEP, MAX_OPACITY_STEP)
    }

    /** Set and persist - for a committed choice, i.e. the end of a drag. */
    fun setOpacityStep(ctx: Context, step: Int) {
        val clamped = step.coerceIn(MIN_OPACITY_STEP, MAX_OPACITY_STEP)
        opacityStep = clamped
        NoopPrefs.of(ctx.applicationContext).edit()
            .putInt(NoopPrefs.KEY_BOTTOM_BAR_OPACITY_STEP, clamped).apply()
    }

    fun setScale(ctx: Context, value: Float) {
        val clamped = nearestScale(value)
        scale = clamped
        NoopPrefs.of(ctx.applicationContext).edit()
            .putFloat(NoopPrefs.KEY_BOTTOM_BAR_SCALE, clamped).apply()
    }

    /** #1839: hide the overlay bar while scrolling down, bring it back on scrolling up. Default ON. */
    var autoHide by mutableStateOf(true)
        private set

    fun setAutoHide(ctx: Context, value: Boolean) {
        autoHide = value
        NoopPrefs.of(ctx.applicationContext).edit()
            .putBoolean(NoopPrefs.KEY_BOTTOM_BAR_AUTO_HIDE, value).apply()
    }

    /**
     * Whether the AI Coach is offered at all. Default ON, so every existing install is unchanged.
     *
     * Lives here rather than being read straight from prefs at the call site because the bar has to
     * RECOMPOSE when it flips: a plain `NoopPrefs.coachEnabled(ctx)` read inside the bar would be a
     * snapshot taken once, and the tab would not appear or vanish until the next process start.
     */
    var coachEnabled by mutableStateOf(true)
        private set

    /**
     * Flip the Coach master switch.
     *
     * Cancels the daily brief here rather than leaving each surface to notice, because the brief is the
     * one Coach surface that runs with no UI attached: it is a separate default-off feature with its own
     * `enabled` flag that calls a provider from the background and posts a notification. Hiding the tab
     * alone would leave a wearer who had switched briefs on still getting AI output from a feature they
     * had just turned off.
     *
     * Called in BOTH directions. `reschedule` already reads the master switch first and the brief's own
     * flag second, so off cancels the work and clears the widget, and on re-arms it only if the wearer
     * had briefs switched on. Doing this on the flip rather than leaving it to the next app start (where
     * MainActivity reschedules anyway) keeps the brief's own settings row honest: it would otherwise read
     * ON while nothing was scheduled, until something happened to relaunch the app.
     */
    fun setCoachEnabled(ctx: Context, value: Boolean) {
        coachEnabled = value
        val app = ctx.applicationContext
        NoopPrefs.setCoachEnabled(app, value)
        // Routed through `reschedule` rather than `cancel`, because cancelling the work is only half of
        // switching the brief off: the widget keeps displaying the LAST generated brief, which is AI output
        // still on the wearer's home screen after they turned the AI off. `reschedule` sees the master
        // switch and does the right thing in both directions, so this is unconditional.
        CoachBriefScheduler.reschedule(app)
    }

    /** The rooms on the bar, in their fixed order. */
    internal var rooms by mutableStateOf(Room.defaultBar)
        private set

    internal fun setRooms(ctx: Context, value: List<Room>) {
        val raw = value.joinToString(",") { it.name }
        rooms = Room.bar(raw)
        NoopPrefs.of(ctx.applicationContext).edit().putString(NoopPrefs.KEY_BAR_ROOMS, raw).apply()
    }

    fun load(ctx: Context) {
        val prefs = NoopPrefs.of(ctx.applicationContext)
        rooms = Room.bar(prefs.getString(NoopPrefs.KEY_BAR_ROOMS, null))
        overlay = prefs.getBoolean(NoopPrefs.KEY_OVERLAY_BOTTOM_BAR, true)
        autoHide = prefs.getBoolean(NoopPrefs.KEY_BOTTOM_BAR_AUTO_HIDE, true)
        coachEnabled = NoopPrefs.coachEnabled(ctx.applicationContext)
        // Both are read through the same clamps the setters use, so a hand-edited or downgraded pref
        // cannot put the bar in a state the UI has no way to leave.
        opacityStep = prefs.getInt(NoopPrefs.KEY_BOTTOM_BAR_OPACITY_STEP, DEFAULT_OPACITY_STEP)
            .coerceIn(MIN_OPACITY_STEP, MAX_OPACITY_STEP)
        scale = nearestScale(prefs.getFloat(NoopPrefs.KEY_BOTTOM_BAR_SCALE, DEFAULT_SCALE))
    }

    fun set(ctx: Context, value: Boolean) {
        overlay = value
        NoopPrefs.of(ctx.applicationContext).edit()
            .putBoolean(NoopPrefs.KEY_OVERLAY_BOTTOM_BAR, value).apply()
    }
}

/**
 * App shell: one [NavHost] under a floating [RoomBar]. The bar holds the rooms the user picked (see [Room]); every other
 * page opens from inside a room or from You. A single [AppViewModel] is created here and shared with every
 * screen, so the BLE connection and cached metrics stay app-wide singletons.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppRoot(viewModel: AppViewModel = viewModel(), startRoute: String? = null) {
    val nav = rememberNavController()
    if (startRoute != null) LaunchedEffect(startRoute) { nav.navigateTopLevel(startRoute) }

    val backStack by nav.currentBackStackEntryAsState()
    val currentRoute = backStack?.destination?.route
    val current = Destination.forRoute(currentRoute)
    // A room that is not on the bar was opened from Now, so Now stays lit.
    val room = Room.of(current).let { if (it in BottomBarStyleStore.rooms) it else Room.Now }
    // The Updates inbox sheet (opened by the Today header bell). The store is a process singleton so
    // the Today cards and the import path post to the same inbox this sheet renders.
    val context = androidx.compose.ui.platform.LocalContext.current
    val updateStore = remember { UpdateStore.from(context) }
    var showUpdatesInbox by remember { mutableStateOf(false) }
    // #984: the changelog sheet a What's New inbox row opens. Held here (not inside the inbox) so it
    // survives the inbox sheet closing — the tap dismisses the inbox and presents this over the app.
    var showWhatsNewFromInbox by remember { mutableStateOf(false) }

    // #1836: an overlay container, not a bottomBar slot. The slot sat OUTSIDE the screen content, so a
    // screen's own backdrop (LiquidScreenSky / BackgroundImageBackdrop) stopped where the bar began and
    // the bar's 0.80 "glass" had nothing behind it but surfaceBase — a bar built to float rendered as a
    // dark strip cut out of the background. As a sibling drawn OVER the Scaffold it sits on the screen's
    // own sky, which is what the translucency was written for.
    // #1836: the inset MEASURED, never assumed. The bar's height includes navigationBarsPadding(), which
    // differs by roughly 24dp between gesture navigation and 3-button navigation, and changes on rotation
    // and on a foldable unfolding. The Scaffold slot used to measure it for us; a constant here would put
    // content behind the bar on exactly the devices the report came from. One extra layout pass at
    // startup, then stable.
    // Only in the rooms: every other page has Back, and often a button of its own where the bar would float.
    val barHere = BottomBarStyleStore.previewPinned || BottomBarStyleStore.rooms.any { it.dest == current }
    var barHeightPx by remember { mutableIntStateOf(0) }
    val density = LocalDensity.current
    val barHeight = with(density) { barHeightPx.toDp() }
    // #1839: auto-hide. ONE NestedScrollConnection on the shell means every screen gets the behaviour with
    // no per-screen wiring — scrollable children dispatch their deltas up to it. onPreScroll only flips a
    // Boolean, and only on a movement past the threshold, so a fingertip tremor cannot flicker the bar.
    var scrollingDown by remember { mutableStateOf(false) }
    val reduceMotion = rememberReduceMotion()
    val hidden = shouldHideBar(BottomBarStyleStore.autoHide, BottomBarStyleStore.overlay, scrollingDown,
                               pinned = BottomBarStyleStore.previewPinned)
    val collapseTarget = barCollapseFraction(hidden, reduceMotion)
    // The transform is a graphicsLayer only — GPU, per frame, NO relayout — so content never reflows as
    // the bar comes and goes and scrolling stays smooth. (The approach #90 got right.)
    // Held as the State, not unwrapped with `by`, ON PURPOSE. Reading a `Float` in composition would
    // recompose this whole shell — Scaffold and NavHost included — on EVERY animation frame, which is the
    // exact jank the graphicsLayer-only approach exists to avoid. Instead:
    //   - the transform reads `.value` INSIDE graphicsLayer, a deferred read that updates the layer with
    //     no recomposition at all;
    //   - presence is a derivedStateOf, so composition is invalidated once when the bar appears or
    //     disappears, not sixty times a second while it moves.
    val collapseState = animateFloatAsState(
        targetValue = collapseTarget,
        animationSpec = tween(durationMillis = 220),
    )
    val barPresent by remember { derivedStateOf { collapseState.value < 1f } }
    // Landing on a new screen with no visible way to navigate is disorienting, and the bar cannot be
    // tapped to fix it because it is the thing that is hidden. Reset on every route change so a screen
    // always opens with its navigation present; scrolling down again hides it as before.
    LaunchedEffect(currentRoute) { scrollingDown = false }
    val autoHideScroll = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                scrollDirectionChange(available.y, threshold = 3f)?.let { scrollingDown = it }
                return Offset.Zero
            }
        }
    }
    Box(Modifier.fillMaxSize().nestedScroll(autoHideScroll)) {
        Scaffold(
            modifier = Modifier.drawWithContent { if (!Zen.covers) drawContent() },
            containerColor = Palette.surfaceBase,
            bottomBar = {
                // One unified "glass" bar: four evenly-spaced tabs — Today · Trends · Sleep · More
                // (matches the iOS FloatingTabBar). The quick-action "+" lives in the Today header's
                // top-right (balancing the avatar), so the bar is clean tabs only. "More" navigates to
                // its own page (mirroring the iOS More tab) that reaches every grouped destination, so no
                // destination is lost without the drawer.
                // DEFAULT path: the shipped reserved slot, unchanged. Empty only when the overlay is
                // on, where the bar is drawn below as a sibling and the slot must reserve nothing.
                if (!BottomBarStyleStore.overlay && barHere) {
                    RoomBar(
                        current = room,
                        onPlayer = { nav.navigate(PLAYER_ROUTE) { launchSingleTop = true } },
                        onPick = { room ->
                            if (room.dest.route != currentRoute) nav.navigateTopLevel(room.dest.route)
                        },
                    )
                }
            },
        ) { inner ->
            val isTab = BottomBarStyleStore.rooms.any { it.dest == current }
            val goBack: () -> Unit = { if (!nav.popBackStack()) nav.navigateTopLevel(Destination.Today.route) }
            val linked by StoryLink.week.collectAsState()
            CompositionLocalProvider(LocalScreenBack provides if (isTab) null else goBack, LocalNav provides nav, LocalTopInset provides inner.calculateTopPadding()) {
            NavHost(
                navController = nav,
                startDestination = Destination.Today.route,
                // The empty slot reserves nothing, so the bar's height is added here — the one place the
                // inset used to come from. A scrollable that later wants content to pass UNDER the glass
                // adds this measured height to its own contentPadding instead; no shared modifier can.
                // Slot layout: the Scaffold measured the bar into `inner`, so use it as-is.
                // Overlay layout: the slot reserves nothing, so the bottom comes from the measured bar.
                modifier = (if (!BottomBarStyleStore.overlay) Modifier.padding(bottom = inner.calculateBottomPadding()) else Modifier.padding(
                    // Take the top and sides from the Scaffold, but REPLACE its bottom rather than adding
                    // to it. Scaffold's default contentWindowInsets is WindowInsets.systemBars, so
                    // `inner.bottom` already carries the navigation-bar inset — and the bar's measured
                    // height carries it too, via its own navigationBarsPadding(). Adding both counted that
                    // inset twice and left roughly a nav-bar's worth of dead space above the bar, widest
                    // on 3-button navigation. The bar owns that inset; content just clears the bar.
                    // The top is ZERO too: each screen is lowered on its own (see `composable`), so a moving screen
                    // may still draw its colour behind the status bar.
                    top = 0.dp,
                    start = inner.calculateStartPadding(LocalLayoutDirection.current),
                    end = inner.calculateEndPadding(LocalLayoutDirection.current),
                    // Bottom is ZERO on purpose: the screen must reach the bottom edge so its own backdrop
                    // paints behind the glass. ScreenScaffold clears the bar from the scrolling CONTENT
                    // instead, using BottomBarStyleStore.barHeight. Insetting here is what made the first
                    // version of this change invisible — the bar moved, the backdrop did not follow.
                    bottom = 0.dp,
                )),
                // README motion: top-level destinations crossfade (~240ms) on the calm,
                // decelerating global easing — nothing slides or bounces between tabs. The
                // same fade is used for back (pop) so the bar never feels jerky. Drill-ins
                // (e.g. vital_detail) are pushed by the same NavHost, so they inherit the
                // same restrained crossfade rather than a hard cut.
                enterTransition = { if (fromCard(targetState)) EnterTransition.None else fadeIn(navFadeSpec) + (roomSlide(initialState, targetState)?.let { way -> slideInHorizontally(tween(420, easing = NavEasing)) { it * way / 4 } } ?: EnterTransition.None) },
                // The screen underneath stays put while a card grows over it.
                exitTransition = { if (fromCard(targetState)) heldExit else fadeOut(navFadeSpec) + (roomSlide(initialState, targetState)?.let { way -> slideOutHorizontally(tween(420, easing = NavEasing)) { -it * way / 4 } } ?: ExitTransition.None) },
                popEnterTransition = { if (fromCard(initialState)) EnterTransition.None else fadeIn(navFadeSpec) },
                popExitTransition = { if (fromCard(initialState)) heldExit else fadeOut(navFadeSpec) },
            ) {
                // --- Live, working screens (existing waves) ---
                composable(Destination.Touch.route) { TouchScreen(viewModel) { nav.openFromCard(it) } }
                for (room in Room.entries - setOf(Room.Night, Room.Touch)) composable(room.dest.route) {
                    TodayScreen(
                        viewModel = viewModel,
                        room = room,
                        onOpen = { nav.openFromCard(it) },
                        updateStore = updateStore,
                        // The picture at the top opens You, the page about the app; the photo is set in Settings there.
                        onOpenSettings = { nav.navigate(Destination.More.route) },
                        onOpenProfile = { nav.navigate(Destination.Settings.route) },
                        // The opt-in Hydration card (only shown when Hydration tracking is on) pushes its
                        // detail. A normal push so the back-stack returns to Today.
                        onOpenHydration = { nav.openFromCard(Destination.Hydration.route) },
                        // #706/#684: the dashboard cards draw a tappable chevron; wire each to its detail,
                        // matching iOS. Stress + the vitals are pushes; Sleep is a top-level tab switch.
                        onOpenStress = { nav.openFromCard(Destination.Stress.route) },
                        onOpenStory = { nav.openFromCard("weekly_story/$it") },
                        onOpenLive = { nav.navigate(Destination.Live.route) },
                        onOpenPractice = { nav.openFromCard((if (it == com.noop.mind.Practice.Breathe) Destination.Breathe else Destination.Meditate).route) },
                        onOpenHealth = { nav.openFromCard(Destination.Health.route) },
                        // Every metric/vital card opens its OWN focused detail trend (vital_detail/<key>),
                        // not the shared Health hub (2026-07-03). Mirrors the iOS liquidCard metricDetail.
                        onOpenMetric = { key ->
                            // Rest has a whole screen of its own; the other metrics share the detail page.
                            nav.openFromCard(if (key == HERO_REST_METRIC_KEY) Destination.Sleep.route else "vital_detail/$key")
                        },
                        // A blank, uncalibrated WHOOP 4.0 Steps tile opens the same calibration screen as
                        // Settings. A normal push returns Back to Today (#1515).
                        onOpenStepsCalibration = { nav.navigate(Destination.StepsCalibration.route) },
                        onOpenSleep = { nav.openFromCard(Destination.Sleep.route) },
                        // Optional Coupled view card (task #43): a normal push so back returns to Today.
                        onOpenCoupled = { nav.navigate(Destination.CoupledView.route) },
                        // #1862: the Coach launcher hands off here. Without this the sheet's buttons
                        // would fall back to the parameter's no-op default and silently do nothing.
                        onOpenCoach = { nav.navigate(Destination.Coach.route) },
                        // The "workout in progress" indicator: raise the one-shot the Live screen consumes to
                        // re-open the in-exercise overlay, then route to Live. One tap from Today (iOS parity).
                        onOpenActiveWorkout = {
                            viewModel.openActiveWorkout()
                            nav.navigate(Destination.Live.route)
                        },
                        // The liquid header's strap battery ring taps through to Devices (iOS parity: the
                        // battery ring → router.openDevices()).
                        onOpenDevices = { nav.navigate(Destination.Devices.route) },
                        // #627: the journal-reminder card opens the journal (hosted in Insights), same
                        // destination the Sleep screen's morning sheet uses.
                        onOpenJournal = { nav.navigate(Destination.Insights.route) },
                    )
                }
                composable(Destination.Live.route) {
                    LiveScreen(
                        viewModel = viewModel,
                        onManageDevices = { nav.navigate(Destination.Devices.route) },
                    )
                }
                composable(Destination.Sleep.route) {
                    SleepScreen(
                        vm = viewModel,
                        onOpenJournal = { nav.navigate(Destination.Insights.route) },
                        onOpenAlarms = { nav.navigate(Destination.SmartAlarm.route) },
                        onOpen = { nav.openFromCard(it) },
                    )
                }
                composable(Destination.CoupledView.route) {
                    CoupledScreen(
                        vm = viewModel,
                        // Tapping Sleep in the coupled read opens the full Sleep screen (iOS parity).
                        onOpenSleep = { nav.navigateTopLevel(Destination.Sleep.route) },
                    )
                }
                composable(Destination.Intervals.route) { IntervalsScreen(viewModel) }
                composable(Destination.Breathe.route) { BreatheScreen(viewModel) }
                composable(Destination.Meditate.route) { MeditateScreen(viewModel) { nav.openFromCard(it) } }
                composable(Destination.MindList.route) { entry -> MindListScreen(entry.arguments?.getString("id").orEmpty()) { nav.openFromCard(it) } }
                composable(Destination.MindSession.route) { entry -> MindSessionScreen(entry.arguments?.getString("id").orEmpty()) { nav.navigate(PLAYER_ROUTE) { launchSingleTop = true } } }
                composable(Destination.MindPlayer.route) { MindPlayerScreen(viewModel) { nav.popBackStack(PLAYER_ROUTE, inclusive = true) } }
                composable(Destination.Coach.route) {
                    // A normal push, so Back returns to the conversation (#2243).
                    CoachScreen(onOpenSettings = { nav.navigate(Destination.CoachSettings.route) })
                }
                composable(Destination.CoachSettings.route) {
                    // The SAME CoachViewModel the conversation is using, not a fresh one.
                    // `viewModel()` resolves against LocalViewModelStoreOwner, which under
                    // Navigation Compose is the NavBackStackEntry, so the default would hand this
                    // destination its own instance. CoachViewModel keeps consent in memory
                    // (`_consent`, seeded once at construction) and `send` passes that value to
                    // `chatStream`, so a revoke made against a second instance would persist to
                    // storage and still leave the conversation sending on the old one until its
                    // entry was destroyed. Coach is always below this on the back stack: this
                    // destination is reachable only from the strip on that screen.
                    val coachEntry = remember(it) { nav.getBackStackEntry(Destination.Coach.route) }
                    CoachSettingsScreen(vm = viewModel(coachEntry))
                }
                composable(Destination.Explore.route) { TrendsExploreScreen(viewModel) }
                composable(Destination.Automations.route) { AutomationsScreen(viewModel) }
                composable(Destination.SmartAlarm.route) { SmartAlarmScreen(viewModel) }
                composable(Destination.Strength.route) { StrengthScreen(viewModel) }
                composable(Destination.Workouts.route) { WorkoutsScreen(viewModel) }
                composable(Destination.Intelligence.route) { IntelligenceScreen(viewModel) }

                // --- Placeholder routes (later waves fill these in) ---
                composable(Destination.Stress.route) {
                    StressScreen(
                        vm = viewModel,
                        onBreathe = { nav.navigate(Destination.Breathe.route) },
                    )
                }
                composable(Destination.Trends.route) { TrendsScreen(viewModel, onOpenStory = { nav.openFromCard("weekly_story/$it") }) }
                composable(Destination.WeeklyStory.route) { entry ->
                    WeeklyStoryScreen(viewModel, entry.arguments?.getString("week")?.toIntOrNull() ?: 0) { nav.popBackStack() }
                }
                composable(Destination.Insights.route) { InsightsScreen(viewModel, onOpenInsightsHub = { nav.navigate(Destination.InsightsHub.route) }) }
                composable(Destination.Compare.route) { CompareScreen(viewModel) }
                composable(Destination.Health.route) {
                    HealthScreen(
                        vm = viewModel,
                        onVitalClick = { nav.openFromCard("vital_detail/$it") },
                        onOpenSettings = { nav.navigate(Destination.Settings.route) },
                    )
                }
                composable(Destination.Hydration.route) { HydrationScreen(viewModel) }
                composable(Destination.VitalSigns.route) {
                    VitalSignsScreen(
                        vm = viewModel,
                        onVitalClick = { nav.openFromCard("vital_detail/$it") },
                    )
                }
                composable(Destination.VitalSignsDetail.route) { backStackEntry ->
                    val key = backStackEntry.arguments?.getString("key").orEmpty()
                    VitalDetailScreen(vm = viewModel, key = key)
                }
                // --- v5 pillar screens (Wave 3 wiring) ---
                composable(Destination.InsightsHub.route) { InsightsHubScreen(viewModel) }
                composable(Destination.LabBook.route) { LabBookScreen(viewModel) }
                composable(Destination.Rhythm.route) {
                    RhythmRoute(viewModel)
                }
                composable(Destination.FusedRecord.route) { FusedRecordRoute(viewModel) }
                composable(Destination.AppleHealth.route) { AppleHealthScreen(viewModel) }
                composable(Destination.Devices.route) {
                    DevicesScreen(
                        viewModel,
                        onUseFileImport = { nav.navigate(Destination.DataSources.route) },
                    )
                }
                composable(Destination.DataSources.route) { DataSourcesScreen(viewModel) }
                composable(Destination.NoopLimitations.route) { NoopLimitationsScreen() }
                composable(Destination.BackupSync.route) { BackupSyncScreen() }
                composable(Destination.Notifications.route) { NotificationsSettingsScreen(viewModel) }
                composable(Destination.PowerSaving.route) { PowerSavingScreen(viewModel) }
                composable(Destination.Settings.route) {
                    SettingsScreen(
                        viewModel,
                        onOpen = { nav.navigate(it.route) },
                        onOpenBackupSync = { nav.navigate(Destination.BackupSync.route) },
                        onOpenSelfHostedPush = { nav.navigate(Destination.SelfHostedPush.route) },
                        onOpenStepsCalibration = { nav.navigate(Destination.StepsCalibration.route) },
                    )
                }
                composable(Destination.StepsCalibration.route) {
                    val profile = remember(context) { ProfileStore.from(context) }
                    var revision by remember { mutableStateOf(0) }
                    // ProfileStore wraps SharedPreferences rather than snapshot state. Reading this counter
                    // makes manual coefficient changes repaint the canonical screen immediately.
                    @Suppress("UNUSED_VARIABLE") val tick = revision
                    StepsCalibrationScreen(
                        vm = viewModel,
                        profile = profile,
                        onProfileChanged = { revision++ },
                        onClose = { nav.popBackStack() },
                    )
                }
                composable(Destination.SelfHostedPush.route) { SelfHostedPushScreen() }
                composable(Destination.TestCentre.route) {
                    TestCentreScreen(viewModel, onOpenGroundTruthCollector = {
                        nav.navigate(Destination.GroundTruthCollector.route)
                    })
                }
                composable(Destination.GroundTruthCollector.route) { GroundTruthCollectorScreen(viewModel) }
                // The "More" page — the iOS More tab's twin: a navigated ScreenScaffold page hosting the
                // full grouped destination list (was a pull-up sheet). A row pushes its destination so
                // Android Back returns to More instead of skipping straight to Today.
                composable(Destination.More.route) {
                    YouScreen(updateStore.unreadCount, onUpdates = { showUpdatesInbox = true }) { nav.navigate(it.route) }
                }
            }
            // After the pages exist: a tap on the Sunday note opens the story of that week.
            LaunchedEffect(linked) { linked?.let { StoryLink.week.value = null; nav.openFromCard("weekly_story/$it") } }
            }
        }

        // Quick-actions sheet, opened by the raised gold centre FAB. Each row routes to an
        // existing destination — nothing new is built here, the FAB is just a faster door in.
        if (showUpdatesInbox) {
            ModalBottomSheet(
                onDismissRequest = { showUpdatesInbox = false },
                // Open full-height (no half-pull) so it reads like the iOS Updates sheet, and use the
                // BEIGE surfaceBase so the white NoopCards POP — surfaceRaised made white cards sit on a
                // white sheet (no contrast), which is why the Android inbox looked flat vs iOS.
                sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
                containerColor = Palette.surfaceBase,
                contentColor = Palette.textPrimary,
            ) {
                UpdatesInboxScreen(
                    store = updateStore,
                    onClose = { showUpdatesInbox = false },
                    onDeepLink = { key ->
                        // Map the inbox deep-link key to a route (only known keys route); unknown keys
                        // just close the sheet.
                        //
                        // #984: What's New is NOT a nav destination — it is a full-screen sheet, the same
                        // one Settings › About opens — so it gets handled here rather than through the
                        // route table. Before this it fell to `else` and the tap did nothing at all.
                        if (key == UpdateStore.WHATS_NEW_DEEP_LINK) {
                            showWhatsNewFromInbox = true
                        } else if (key.startsWith("https://github.com/adityaaravind/meridian/")) {
                            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(key))) }
                        } else {
                            val route = when (key) {
                                "trends" -> Destination.Trends.route
                                else -> null
                            }
                            if (route != null && route != currentRoute) nav.navigateTopLevel(route)
                        }
                    },
                    onRestore = { cardId ->
                        // Flip the shared dismissed flag back off so the card reappears, and signal a
                        // mounted Today to re-read it immediately (SharedPreferences isn't reactive).
                        TodayCardDismissal.setDismissed(context, cardId, false)
                        updateStore.restoreRequest = cardId
                    },
                )
            }
        }

        // #984: the changelog a What's New inbox row opens. Full-screen Dialog, the same idiom
        // Settings > About uses for this sheet — What's New is not a nav destination, so it cannot be
        // reached through the route table the other deep-link keys use.
        if (showWhatsNewFromInbox) {
            Dialog(
                onDismissRequest = { showWhatsNewFromInbox = false },
                properties = DialogProperties(usePlatformDefaultWidth = false),
            ) {
                Surface(modifier = Modifier.fillMaxSize(), color = Palette.surfaceBase) {
                    WhatsNewSheet(onClose = { showWhatsNewFromInbox = false })
                }
            }
        }

        // Drawn OVER the Scaffold, so it floats on whatever backdrop the current screen painted rather
        // than on the shell's own container colour. Same composable, same insets — only its parent moved.
        // `collapse < 1f` and not just `overlay`: at alpha 0 the bar is invisible but still COMPOSED, so
        // TalkBack could focus a bar nobody can see and a tap could land on a control that is not there.
        // Dropping it at the end of the animation removes both. Safe precisely because it is an overlay —
        // it reserves no space, so composing or not composing it never reflows content.
        if (BottomBarStyleStore.overlay && barPresent && barHere) RoomBar(
            current = room,
            onPlayer = { nav.navigate(PLAYER_ROUTE) { launchSingleTop = true } },
            onPick = { room ->
                if (room.dest.route != currentRoute) nav.navigateTopLevel(room.dest.route)
            },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .graphicsLayer {
                    // Slide it out past its own height so the whole capsule clears the edge, and fade so
                    // it does not read as a bar stuck half off-screen mid-animation.
                    val c = collapseState.value      // deferred read: layer only, no recomposition
                    translationY = c * (barHeightPx.toFloat())
                    alpha = 1f - c
                }
                .onSizeChanged {
                    barHeightPx = it.height
                    BottomBarStyleStore.barHeight = with(density) { it.height.toDp() }
                },
        )
        ZenSpace()
    }
}

/** Everything that is about the app and not about you today: the strap, the data and the settings. */
@Composable
private fun YouScreen(unread: Int, onUpdates: () -> Unit, onOpen: (Destination) -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val showDayCycleBackground = remember { NoopPrefs.showDayCycleBackground(context) }
    val skyBehindCards = remember { NoopPrefs.skyBehindCards(context) }
    ScreenScaffold(
        title = uiString(R.string.room_you),
        topBackground = screenBackdropSlot(showDayCycleBackground, skyBehindCards),
        fullBleedBackground = screenBackdropFullBleed(showDayCycleBackground, skyBehindCards),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(Metrics.gap)) {
            val updates = uiString(R.string.l10n_app_root_updates_c76d1807)
            val tiles: List<@Composable (Modifier) -> Unit> =
                youTiles.map<Door, @Composable (Modifier) -> Unit> { door -> { m -> ActionTile(stringResource(door.dest.titleRes), door.dest.icon, door.preset, m) { onOpen(door.dest) } } } +
                    { m -> ActionTile(if (unread > 0) "$updates, $unread" else updates, Icons.Filled.Notifications, Aura.Slate, m, onClick = onUpdates) }
            tiles.chunked(2).forEach { pair ->
                Row(horizontalArrangement = Arrangement.spacedBy(Metrics.gap)) { pair.forEach { it(Modifier.weight(1f)) } }
            }
        }
    }
}

/** The same row for a list inside another card, where the card already gives the side padding. */
@Composable
internal fun ScreenRow(dest: Destination, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).padding(vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Icon(dest.icon, contentDescription = null, tint = Palette.textPrimary, modifier = Modifier.size(20.dp))
        Text(stringResource(dest.titleRes), style = NoopType.body, color = Palette.textPrimary, modifier = Modifier.weight(1f))
        Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = Palette.textTertiary, modifier = Modifier.size(Metrics.iconSmall))
    }
}

// MARK: - The bar

/** The rooms the user picked on one pill of matte glass. The room you are in opens into its name, in its own moving colour. */
@Composable
private fun RoomBar(current: Room, onPick: (Room) -> Unit, onPlayer: () -> Unit, modifier: Modifier = Modifier) {
    val scale = BottomBarStyleStore.scale
    val slot = 52.dp * scale
    val base = Palette.surfaceBase
    Box(
        modifier = modifier
            .fillMaxWidth()
            // Content fades out under the bar instead of being cut by it.
            .drawBehind {
                val lift = 48.dp.toPx()
                drawRect(
                    Brush.verticalGradient(listOf(Color.Transparent, base.copy(alpha = 0.92f)), startY = -lift, endY = size.height * 0.75f),
                    topLeft = Offset(0f, -lift), size = Size(size.width, size.height + lift),
                )
            }
            .navigationBarsPadding()
            .padding(top = 4.dp, bottom = Metrics.space10),
        contentAlignment = Alignment.Center,
    ) {
      Column(horizontalAlignment = Alignment.CenterHorizontally) {
        MiniPlayer(onPlayer)
        Row(
            Modifier
                .matteGlass(
                    RoundedCornerShape(50),
                    if (Palette.isLight) Palette.surfaceRaised.copy(alpha = BottomBarStyleStore.barAlpha)
                    else Color(0xFF1D1D21).copy(alpha = BottomBarStyleStore.barAlpha),
                )
                .horizontalScroll(rememberScrollState())
                .padding(6.dp).selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            BottomBarStyleStore.rooms.forEach { room ->
                val on = room == current
                val name = stringResource(room.nameRes)
                val ink by animateColorAsState(if (on) Color.White else Palette.textSecondary)
                Row(
                    Modifier.height(slot).widthIn(min = slot).clip(RoundedCornerShape(50))
                        .then(if (on) Modifier.aura(room.preset, radius = slot / 2) else Modifier)
                        .selectable(selected = on, role = Role.Tab, onClick = { onPick(room) })
                        .animateContentSize(tween(320, easing = NavEasing))
                        .padding(horizontal = if (on) 18.dp else 0.dp)
                        .semantics { contentDescription = name },
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                ) {
                    Icon(room.icon, null, tint = ink, modifier = Modifier.size(22.dp * scale))
                    if (on) Text(name, style = NoopType.headline, color = ink, maxLines = 1, softWrap = false, modifier = Modifier.clearAndSetSemantics {})
                }
            }
        }
      }
    }
}

// MARK: - Navigation motion (README §Motion)
//
// The global easing is the calm, decelerating cubic-bezier(0.22, 1, 0.36, 1) — nothing
// bounces or overshoots. Top-level destination switches crossfade over ~240ms (README
// "Tab crossfade"); the same spec drives back navigation so the bar never feels jerky.

/** The calm global easing curve from the handoff (cubic-bezier 0.22, 1, 0.36, 1). */
private val NavEasing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

/** ~240ms crossfade on the calm easing — the README "Tab crossfade" between roots. */
private val navFadeSpec = tween<Float>(durationMillis = 240, easing = NavEasing)

/**
 * BrandMark — the NOOP logo glyph at a small in-app size: an OPEN recovery ring (≈80%
 * arc, round caps, starting at −90° / 12 o'clock, clockwise) in the gold gradient with a
 * solid gold core dot at the centre. This is the same brand glyph the RecoveryRing hero
 * carries (the "O" of NOOP), shrunk for the top bar / drawer header so the logo reads in
 * app. CLEAN/flat per the v3 restraint brief — no bloom, no halo, just the gradient ring.
 * Token-only (gold gradient + hairline track); decorative, so it carries no content label.
 */
@Composable
internal fun BrandMark(size: Dp = 22.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val stroke = this.size.minDimension * 0.13f          // ~2px-equivalent at 22dp
        val radius = (this.size.minDimension - stroke) / 2f
        val topLeft = Offset(center.x - radius, center.y - radius)
        val arcSize = Size(radius * 2f, radius * 2f)
        val capStroke = Stroke(width = stroke, cap = StrokeCap.Round)

        // Faint full-ring track (navy hairline) behind the open arc.
        drawCircle(
            color = Palette.hairline.copy(alpha = 0.5f),
            radius = radius,
            center = center,
            style = capStroke,
        )
        // Open recovery-ring arc: ~80% (288°), −90° start (12 o'clock), clockwise.
        drawArc(
            color = Palette.chargeColor,
            startAngle = -90f,
            sweepAngle = 288f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = capStroke,
        )
        // Solid WHITE "on-device core" dot at the centre (green ring + white core — iOS parity, no gold).
        drawCircle(color = Color.White, radius = stroke * 0.62f, center = center)
    }
}

/** The underlying screen holds still for as long as a card takes to open or close over it. */
private val heldExit = fadeOut(snap(OPEN_HOLD_MS))

/** Which way to move between two rooms: 1 to the one on the right, -1 to the left. Null when either page is not a room. */
private fun roomSlide(from: NavBackStackEntry, to: NavBackStackEntry): Int? {
    fun place(e: NavBackStackEntry) = Room.entries.indexOfFirst { it.dest.route == e.destination.route }.takeIf { it >= 0 }
    val a = place(from) ?: return null
    val b = place(to) ?: return null
    return if (b > a) 1 else -1
}

/** True when this entry's screen grew out of a tapped card. */
private fun fromCard(entry: NavBackStackEntry): Boolean = CardMorph.startFor(entry.openedRoute()) != null

private fun NavBackStackEntry.openedRoute(): String? = destination.route?.let { r -> Regex("\\{(\\w+)\\}").replace(r) { arguments?.getString(it.groupValues[1]).orEmpty() } }

private val LocalNav = staticCompositionLocalOf<NavHostController> { error("no nav") }
private val LocalTopInset = compositionLocalOf { 0.dp }

/** The way on from a page that is empty because nothing was imported. */
@Composable
internal fun OpenDataSources() {
    val nav = LocalNav.current
    QuietButton(uiString(R.string.nav_data_sources)) { nav.navigate(Destination.DataSources.route) }
}

/** Every screen of the app: below the status bar, in the colours of its own group, able to grow out of a card. */
private fun NavGraphBuilder.composable(
    route: String,
    arguments: List<NamedNavArgument> = emptyList(),
    content: @Composable AnimatedContentScope.(NavBackStackEntry) -> Unit,
) = navComposable(route, arguments) { entry ->
    val nav = LocalNav.current
    val group = entry.arguments?.getString("key")?.let(::groupForMetric) ?: groupFor(Destination.forRoute(route))
    CompositionLocalProvider(LocalGroup provides group) {
        Box(Modifier.fillMaxSize().padding(top = LocalTopInset.current).trackBounds { CardMorph.host = it }) {
            CardOpening(
                entry.openedRoute(),
                closing = { fromCard(entry) && runCatching { nav.getBackStackEntry(entry.destination.id) }.getOrNull()?.id != entry.id },
            ) { content(entry) }
        }
    }
}

/** Push [route] so that it grows out of the card that was just tapped. Back shrinks it into the card again. */
private fun NavHostController.openFromCard(route: String) {
    CardMorph.claim(route)
    navigate(route) { launchSingleTop = true }
}

/** Navigate to a top-level destination with single-top + state save/restore. */
private fun NavHostController.navigateTopLevel(route: String) {
    CardMorph.claim(null)
    // Tapping the tab you are in goes back to its first page. Restoring its state would reopen the page on top.
    if (route != graph.startDestinationRoute && popBackStack(route, inclusive = false)) return
    navigate(route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

/**
 * Loader for the v5 "Your Data, Fused" screen: assembles today's [FusedRecord] off the repository via
 * [AppViewModel.fusedRecordForToday] (the pure FusionResolver per metric) and hands the pure
 * [FusedRecordScreen] its read-model. Keeps the screen itself I/O-free + previewable. Re-loads on entry.
 */
@Composable
private fun FusedRecordRoute(viewModel: AppViewModel) {
    var record by remember {
        mutableStateOf(FusedRecord(rows = emptyList(), dayOwner = null as FusionSource?, contributingSourceCount = 0))
    }
    LaunchedEffect(Unit) {
        record = runCatching { viewModel.fusedRecordForToday() }.getOrDefault(record)
    }
    FusedRecordScreen(record = record)
}

/**
 * Placeholder screen for routes later waves will build. Uses [ScreenScaffold] so the
 * dark, instrument-grade chrome is already correct when a real screen replaces it.
 */
@Composable
fun ComingSoon(text: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        NoopCard(padding = 28.dp) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    Icons.Filled.Sensors,
                    contentDescription = null,
                    tint = Palette.textTertiary,
                )
                Spacer(Modifier.height(4.dp))
                Text(text, style = NoopType.title2, color = Palette.textPrimary, textAlign = TextAlign.Center)
                Overline("Coming soon", color = Palette.textSecondary)
                Text(
                    uiString(R.string.l10n_app_root_this_section_is_on_the_way_ca7c4a32),
                    style = NoopType.footnote,
                    color = Palette.textTertiary,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}
