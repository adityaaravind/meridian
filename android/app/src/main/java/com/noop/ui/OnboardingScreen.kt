package com.noop.ui

import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.foundation.interaction.MutableInteractionSource
import com.noop.R
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.PermissionController
import com.noop.analytics.Baselines
import com.noop.ble.WhoopModel
import com.noop.data.DataBackup
import com.noop.data.ImportSummary
import com.noop.ingest.AppleHealthImporter
import com.noop.ingest.HealthConnectImporter
import com.noop.ingest.WhoopCsvImporter
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// MARK: - Setup
//
// Six pages between accepting the terms and the app: what it is, what to expect, the strap, you, your
// history and alerts, and the look. Each page has its own moving colour, and the colour flows from one
// page to the next. Everything can be skipped and changed later in Settings.

private enum class SetupPage(val flow: FlowPreset, val titleRes: Int, val ctaRes: Int) {
    Welcome(Flow.Welcome, 0, R.string.onboarding_cta_begin),
    Expect(FlowPreset(0x6B62C8, 0x121A66, 0xC35399, 0), R.string.l10n_onboarding_screen_what_to_expect_ed98f851, R.string.onboarding_cta_continue),
    Strap(FlowPreset(0x2A87DD, 0x0A1A5C, 0x62C6D8, 0), R.string.l10n_onboarding_screen_find_your_strap_fe460461, R.string.onboarding_cta_continue),
    You(FlowPreset(0xD968A8, 0x4C0F3A, 0xF08A6E, 0), R.string.l10n_onboarding_screen_about_you_5c4698b6, R.string.onboarding_cta_continue),
    History(FlowPreset(0x5FA98C, 0x123A34, 0xC9D86A, 0), R.string.setup_history_title, R.string.onboarding_cta_continue),
    Look(FlowPreset(0xE0532F, 0x3A1250, 0xF2A24A, 0), R.string.l10n_onboarding_screen_make_it_yours_54135155, R.string.onboarding_cta_enter),
}

@Composable
fun OnboardingScreen(viewModel: AppViewModel, onFinished: () -> Unit) {
    val context = LocalContext.current
    val pages = SetupPage.entries
    // Saved, so turning the phone or changing its language does not send anyone back to page one.
    var at by rememberSaveable { mutableIntStateOf(0) }
    val page = pages[at.coerceIn(0, pages.lastIndex)]
    val live by viewModel.live.collectAsState()
    var alerts by rememberSaveable { mutableStateOf(true) }

    val bluetooth = remember { blePermissions() }
    fun missing(permission: String) = ContextCompat.checkSelfPermission(context, permission) != PackageManager.PERMISSION_GRANTED
    // Android's own prompt is raised only by the button that explains it, once. After an answer, either
    // way, the same button moves on.
    var askedBluetooth by rememberSaveable { mutableStateOf(bluetooth.none { missing(it) }) }
    val bluetoothPrompt = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        askedBluetooth = true
        if (bluetooth.none { missing(it) }) viewModel.connect(promoteService = false)
    }
    val alertsPrompt = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { at++ }

    fun next() {
        // Read here, not captured: references to one local function count as equal, so the button may keep the first.
        val page = pages[at]
        when {
            page == SetupPage.Strap && !askedBluetooth -> bluetoothPrompt.launch(bluetooth)
            page == SetupPage.History && alerts && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                missing(Manifest.permission.POST_NOTIFICATIONS) -> alertsPrompt.launch(Manifest.permission.POST_NOTIFICATIONS)
            at < pages.lastIndex -> at++
            else -> {
                // Setup held back the foreground service; start it now if a strap is connected.
                viewModel.promoteBackgroundConnectionIfActive()
                onFinished()
            }
        }
    }
    BackHandler(enabled = at > 0) { at-- }

    Box(Modifier.fillMaxSize().background(Palette.surfaceBase)) {
        AuraCanvas(Modifier.matchParentSize())
        SetupBackdrop(page, Modifier.matchParentSize())
        Column(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = Metrics.screenPadding).padding(top = 14.dp, bottom = 14.dp),
        ) {
            Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically) {
                if (at > 0) RoundButton(Icons.AutoMirrored.Filled.ArrowBack, uiString(R.string.l10n_onboarding_screen_back_b52b36b7)) { at-- }
                Spacer(Modifier.weight(1f))
                PageDots(at, pages.size, uiString(R.string.l10n_onboarding_screen_page_total_50b38f9a, at + 1, pages.size))
            }
            AnimatedContent(
                page, Modifier.weight(1f).fillMaxWidth(),
                transitionSpec = {
                    val way = if (targetState.ordinal > initialState.ordinal) 1 else -1
                    (slideInHorizontally(spring(0.9f, 260f)) { it / 3 * way } + fadeIn(tween(320, 80))) togetherWith
                        (slideOutHorizontally(tween(260)) { -it / 5 * way } + fadeOut(tween(180)))
                },
            ) { shown ->
                Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = 18.dp, bottom = 16.dp),
                    verticalArrangement = if (shown == SetupPage.Welcome) Arrangement.Bottom else Arrangement.spacedBy(10.dp),
                ) {
                    if (shown.titleRes != 0) Text(
                        uiString(shown.titleRes).lowercase(), style = AuraType.dot(42f).copy(lineHeight = androidx.compose.ui.unit.TextUnit(44f, androidx.compose.ui.unit.TextUnitType.Sp)),
                        color = onFlow, modifier = Modifier.padding(start = 6.dp, bottom = 14.dp).semantics { heading() },
                    )
                    when (shown) {
                        SetupPage.Welcome -> WelcomePage()
                        SetupPage.Expect -> ExpectPage()
                        SetupPage.Strap -> StrapPage(viewModel, askedBluetooth)
                        SetupPage.You -> YouPage()
                        SetupPage.History -> HistoryPage(viewModel, alerts) { alerts = it }
                        SetupPage.Look -> LookPage()
                    }
                }
            }
            AuraCta(
                uiString(if (page == SetupPage.Strap && !askedBluetooth) R.string.setup_allow_bluetooth else page.ctaRes),
                Modifier.fillMaxWidth(),
                icon = when {
                    page == SetupPage.Strap && !askedBluetooth -> Icons.Filled.Bluetooth
                    page == SetupPage.Strap && live.bonded || page == SetupPage.Look -> Icons.Filled.Check
                    else -> Icons.AutoMirrored.Filled.ArrowForward
                },
                onClick = ::next,
            )
        }
    }
}

/** The page's moving colour. Changing page pours one set of colours into the next. */
@Composable
private fun SetupBackdrop(page: SetupPage, modifier: Modifier) {
    @Composable fun blend(rgb: Int): Int = animateColorAsState(Color(0xFF000000.toInt() or rgb), tween(1100), label = "flow").value.toArgb() and 0xFFFFFF
    val flow = FlowPreset(blend(page.flow.a), blend(page.flow.b), blend(page.flow.c), Palette.surfaceBase.toArgb() and 0xFFFFFF)
    // The welcome colour ends above the text. Later pages let it run on behind the cards.
    val from by animateFloatAsState(if (page == SetupPage.Welcome) 0.30f else 0.10f, tween(900), label = "from")
    val to by animateFloatAsState(if (page == SetupPage.Welcome) 0.72f else 0.94f, tween(900), label = "to")
    Box(modifier.auraFlow(flow, fadeFrom = from, fadeTo = to))
}

@Composable
private fun PageDots(at: Int, total: Int, spoken: String) {
    Row(
        Modifier.padding(end = 8.dp).semantics { contentDescription = spoken },
        horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(total) { i ->
            val w by animateFloatAsState(if (i == at) 22f else 7f, spring(0.7f, 400f), label = "dot")
            Box(Modifier.width(w.dp).height(7.dp).background(if (i == at) Aura.Lime else onFlow.copy(alpha = if (i < at) 0.9f else 0.35f), CircleShape))
        }
    }
}

/** Words on the upper, coloured part of a page. Before Android 13 that part is pale in the light theme. */
private val onFlow: Color
    get() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU || !Palette.isLight) Color.White else Palette.textPrimary

// MARK: - Pages

@Composable
private fun WelcomePage() {
    // The colour has melted into the page by the time it reaches the words.
    val ink = Palette.textPrimary
    Column(Modifier.fillMaxWidth().padding(start = 8.dp, bottom = 22.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        AutoSizeValue("meridian", style = AuraType.dot(96f), color = ink, minScale = 0.4f)
        Text(uiString(R.string.l10n_onboarding_screen_all_your_data_none_of_the_6fc6f26d), style = NoopType.title2, color = ink)
    }
}

@Composable
private fun ExpectPage() {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        FactCard("0", uiString(R.string.setup_fact_cloud), Aura.Rest, Modifier.weight(1f)) { f ->
            // An empty row: nothing is sent anywhere.
            dotRail(18 * density, size.width - 18 * density, 18, { size.height - 30 * density }) { Triple(1.1f, 0.5f * f, Color.White) }
        }
        FactCard("3", uiString(R.string.setup_fact_scores), Aura.Charge, Modifier.weight(1f)) { f ->
            for (k in 0..2) dotProgress(18 * density, size.width - 18 * density, size.height - (20 + k * 17) * density, 18, f * (0.45f + 0.2f * k), marker = null)
        }
    }
    val nights = Baselines.minNightsSeed
    FactCard("$nights", uiString(R.string.setup_fact_nights), Aura.Effort, Modifier.fillMaxWidth()) { f ->
        // One mark per night: the ones that teach the app your normal are lit.
        val n = 14
        for (i in 0 until n) {
            val x = 24 * density + (size.width - 48 * density) * i / (n - 1)
            val lit = i < nights
            drawCircle(if (lit) Aura.Lime else Color.White, (if (lit) 6f * f else 3f) * density, Offset(x, size.height - 32 * density), alpha = if (lit) 1f else 0.4f)
        }
    }
    Text(uiString(R.string.setup_fact_honest), style = NoopType.subhead, color = Palette.textPrimary.copy(alpha = 0.75f), modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp))
}

/** One fact: a big figure, a few words and a small drawing of it. */
@Composable
private fun FactCard(figure: String, words: String, preset: AuraPreset, modifier: Modifier, art: DrawScope.(Float) -> Unit) {
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    val f by animateFloatAsState(if (shown) 1f else 0f, tween(1000, 200), label = "fact")
    Column(modifier.height(188.dp).aura(preset, radius = 52.dp).drawBehind { art(f) }.padding(start = 22.dp, end = 14.dp, top = 18.dp)) {
        Text(figure, style = AuraType.dot(60f), color = Color.White)
        Text(words, style = NoopType.subhead, color = Color.White.copy(alpha = 0.85f), maxLines = 2)
    }
}

@Composable
private fun StrapPage(viewModel: AppViewModel, allowed: Boolean) {
    val context = LocalContext.current
    val live by viewModel.live.collectAsState()
    val model by viewModel.selectedModel.collectAsState()
    // Setup connects without the foreground service. OnboardingScreen starts it at the end.
    val scan = rememberRequestScan { viewModel.connect(promoteService = false) }
    var started by rememberSaveable { mutableStateOf(false) }
    // Read again on return, since the answer may have been changed on Android's own settings page.
    val resumes by LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsState()
    val granted = remember(allowed, resumes, live) { blePermissions().all { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED } }
    val refused = allowed && !granted
    LaunchedEffect(granted) {
        if (granted && !started && !live.bonded && !live.connected && !live.scanning) {
            started = true
            viewModel.connect(promoteService = false)
        }
    }
    val state = when {
        live.encryptedBond -> uiString(R.string.onboarding_state_bonded_streaming)
        live.bonded -> uiString(R.string.onboarding_state_live_hr_unpaired)
        live.connected -> uiString(R.string.onboarding_state_connected_pairing)
        live.scanning -> uiString(R.string.onboarding_state_searching)
        refused -> uiString(R.string.setup_not_allowed)
        else -> uiString(R.string.onboarding_state_ready_scan)
    }
    val lit by animateFloatAsState(if (live.bonded) 1f else 0f, tween(900), label = "bond")
    Box(Modifier.fillMaxWidth().aura(Aura.Azure, radius = 64.dp).padding(vertical = 26.dp), contentAlignment = Alignment.Center) {
        Box(
            Modifier.size(if (LocalConfiguration.current.screenHeightDp < 760) 190.dp else 248.dp).drawBehind {
                val r = size.minDimension / 2
                val sweep = AuraClock.time * 26f
                tickRing(center, r * 0.80f, r * 0.94f, 80) { i ->
                    // Searching: a bright wedge turns. Connected: every tick is lit.
                    val behind = ((sweep - i) % 80f + 80f) % 80f
                    val glow = if (live.scanning || live.connected) (1f - behind / 22f).coerceAtLeast(0f) else 0f
                    val a = maxOf(0.22f, glow, lit)
                    Tick(a, if (glow > 0.93f && lit < 1f) Aura.Lime else Color.White, 1.8f, 4f * glow)
                }
                dottedCircle(center, r * 0.68f, 0.45f)
            },
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                val battery = live.batteryPct
                if (live.bonded && battery != null) {
                    Text(uiString(R.string.l10n_today_screen_pct_ee63e247, battery.toInt()), style = AuraType.dot(54f), color = Color.White)
                } else {
                    Icon(if (live.bonded) Icons.Filled.Check else Icons.Filled.Bluetooth, null, tint = Color.White, modifier = Modifier.size(38.dp))
                    Spacer(Modifier.height(10.dp))
                }
                Text(state, style = NoopType.subhead, color = Color.White, textAlign = TextAlign.Center, modifier = Modifier.width(150.dp))
            }
        }
    }
    live.statusNote?.let { Text(it, style = NoopType.footnote, color = Palette.textPrimary.copy(alpha = 0.8f), modifier = Modifier.padding(horizontal = 10.dp)) }
    if (live.bonded) return
    BeadChoice(
        WhoopModel.entries.toList(), model, { it.displayName },
        onSelect = {
            viewModel.setSelectedModel(it)
            if (allowed) { viewModel.disconnect(); scan() }
        },
        Modifier.fillMaxWidth(), tint = Color(0xFF4E9BE0),
    )
    if (allowed) Row(
        Modifier.fillMaxWidth().height(48.dp).matteGlass(RoundedCornerShape(50), Color.White.copy(alpha = 0.06f))
            .clickable(role = Role.Button) { if (live.scanning || live.connected) viewModel.disconnect() else scan() },
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            uiString(if (refused) R.string.setup_allow_bluetooth else if (live.scanning || live.connected) R.string.l10n_onboarding_screen_stop_9e253470 else R.string.onboarding_rescan),
            style = NoopType.subhead, color = Palette.textPrimary,
        )
    }
    Text(uiString(R.string.setup_strap_hint), style = NoopType.subhead, color = Palette.textPrimary.copy(alpha = 0.75f), modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp))
}

private val YOU_TINT = Color(0xFFD968A8)

@Composable
private fun YouPage() {
    val context = LocalContext.current
    val profile = remember { ProfileStore.from(context.applicationContext) }
    // Stored values are always metric. The pills only change how they are shown.
    var units by remember { mutableStateOf(UnitPrefs.system(context)) }
    var distanceRaw by remember { mutableStateOf(NoopPrefs.of(context).getString(NoopPrefs.KEY_DISTANCE_UNIT_SYSTEM, "") ?: "") }
    var age by remember { mutableIntStateOf(profile.age) }
    var weight by remember { mutableStateOf(profile.weightKg) }
    var height by remember { mutableStateOf(profile.heightCm) }
    var sex by remember { mutableStateOf(profile.sex.takeIf { profile.sexKnown }) }
    // A preset is shown in grey until it is dragged or tapped, and stays unset if it never is.
    var ageSet by rememberSaveable { mutableStateOf(false) }
    var weightSet by remember { mutableStateOf(profile.weightKnown) }
    var heightSet by remember { mutableStateOf(profile.heightKnown) }

    Text(uiString(R.string.setup_grey_numbers), style = NoopType.subhead, color = Palette.textPrimary.copy(alpha = 0.85f), modifier = Modifier.padding(horizontal = 10.dp))

    val ageName = uiString(R.string.l10n_onboarding_screen_age_ff9f1ff3)
    fun setAge(v: Int) { age = v; ageSet = true; profile.setAge(v) }
    MeasureCard(ageName, "$age", uiString(R.string.onboarding_years), ageSet, { setAge(age) }) {
        RulerPicker(age - 13, 88, { setAge(it + 13) }, ageName, uiString(R.string.onboarding_age_accessibility, age), longEvery = 10)
    }
    val weightName = uiString(R.string.l10n_onboarding_screen_weight_69c0b815)
    val weightText = UnitFormatter.massFromKilograms(weight, units)
    fun setWeight(v: Double) { weight = v; weightSet = true; profile.weightKg = v }
    MeasureCard(weightName, weightText.substringBefore(' '), weightText.substringAfter(' ', ""), weightSet, { setWeight(weight) }) {
        RulerPicker(
            ((weight - 30.0) * 2).roundToInt().coerceIn(0, 440), 441, { setWeight(30.0 + it / 2.0) },
            weightName, weightText, longEvery = 10, stepWidth = 8.dp,
        )
    }
    val heightName = uiString(R.string.l10n_onboarding_screen_height_3f608b49)
    val heightText = UnitFormatter.heightFromCentimeters(height, units)
    fun setHeight(v: Double) { height = v; heightSet = true; profile.heightCm = v }
    MeasureCard(heightName, if (units == UnitSystem.METRIC) heightText.substringBefore(' ') else heightText, if (units == UnitSystem.METRIC) "cm" else "", heightSet, { setHeight(height) }) {
        RulerPicker((height.roundToInt() - 120).coerceIn(0, 110), 111, { setHeight((it + 120).toDouble()) }, heightName, heightText, longEvery = 10)
    }
    BeadChoice(
        SEX_OPTIONS.map { it.tag }, sex, { tag -> uiString(SEX_OPTIONS.first { it.tag == tag }.labelRes) },
        { sex = it; profile.sex = it }, Modifier.fillMaxWidth().semantics { contentDescription = uiString(R.string.onboarding_sex) }, tint = YOU_TINT,
    )
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        val both = listOf(UnitSystem.METRIC, UnitSystem.IMPERIAL)
        BeadChoice(both, units, { if (it == UnitSystem.METRIC) "kg" else "lb" }, { units = it; NoopPrefs.setUnitSystem(context, it) }, Modifier.weight(1f), tint = YOU_TINT)
        // Kept apart from weight on purpose: pounds with kilometres is a common mix.
        BeadChoice(both, UnitPrefs.resolveDistance(units, distanceRaw), { if (it == UnitSystem.METRIC) "km" else "mi" }, {
            distanceRaw = it.raw
            NoopPrefs.setDistanceUnitSystem(context, it)
        }, Modifier.weight(1f), tint = YOU_TINT)
    }
}

/** A measurement: its name, the figure in dots and the ruler that sets it. A tap keeps the figure as it stands. */
@Composable
private fun MeasureCard(name: String, figure: String, unit: String, set: Boolean, onKeep: () -> Unit, ruler: @Composable () -> Unit) {
    val ink = Color.White.copy(alpha = if (set) 1f else 0.4f)
    Column(Modifier.fillMaxWidth().aura(Aura.Orchid, radius = 44.dp).padding(top = 14.dp, bottom = 6.dp)) {
        Row(Modifier.fillMaxWidth().clickable(remember { MutableInteractionSource() }, indication = null, onClick = onKeep).padding(horizontal = 24.dp).clearAndSetSemantics {}, verticalAlignment = Alignment.CenterVertically) {
            Text(name, style = AuraType.cardTitle, color = Color.White, modifier = Modifier.weight(1f))
            Text(figure, style = AuraType.dot(40f), color = ink, maxLines = 1)
            if (unit.isNotEmpty()) Text(unit, style = NoopType.subhead, color = Color.White.copy(alpha = 0.7f), modifier = Modifier.padding(start = 6.dp, top = 12.dp))
        }
        ruler()
    }
}

@Composable
private fun HistoryPage(viewModel: AppViewModel, alerts: Boolean, onAlerts: (Boolean) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // busy stays transient: a config change / process death cancels the import coroutine,
    // so a persisted busy=true would strand the buttons disabled with nothing running.
    var busy by remember { mutableStateOf(false) }
    var status by rememberSaveable { mutableStateOf<String?>(null) }
    var hcReadCategories by remember {
        mutableStateOf(HealthConnectImporter.selectedCategories(context))
    }
    val importingText = uiString(R.string.onboarding_importing)
    val importLabel = uiString(R.string.onboarding_import_label)
    val importFailed = uiString(R.string.onboarding_failed)
    val healthConnectDenied = uiString(R.string.onboarding_health_connect_denied)

    fun runImport(block: suspend () -> ImportSummary) {
        busy = true
        status = importingText
        scope.launch {
            val summary = withContext(Dispatchers.IO) {
                runCatching { block() }.getOrElse { ImportSummary.failure(importLabel, it.message ?: importFailed) }
            }
            // Import & Data Ingest test mode (Test Centre): emit the parser / per-stage / day-delta trace,
            // tagged IMPORT, iff the mode is on. Gated zero-cost when off; shared with the Data Sources flow.
            emitImportTrace(context, viewModel, summary)
            busy = false
            status = summary.message
            Toast.makeText(context, summary.message, Toast.LENGTH_LONG).show()
        }
    }

    // One picker for both: a backup and a WHOOP export are zip files, and easy to mix up.
    val whoopImportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) runImport {
            if (!DataBackup.isBackup(context, uri)) WhoopCsvImporter.importZip(context, uri, viewModel.repo)
            // A restore that lands restarts the app, so only a failure comes back.
            else when (val r = withContext(Dispatchers.Main) { restoreAndRestart(context, uri) }) {
                is DataBackup.ImportResult.Failed -> ImportSummary.failure(importLabel, r.message)
                is DataBackup.ImportResult.TooLarge -> ImportSummary.failure(importLabel, r.message)
                is DataBackup.ImportResult.NeedsRestart -> ImportSummary.failure(importLabel, importingText)
            }
        }
    }

    val appleImportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri -> if (uri != null) runImport { AppleHealthImporter.importExport(context, uri, viewModel.repo) } }

    val hcPermissionLauncher = rememberLauncherForActivityResult(
        PermissionController.createRequestPermissionResultContract(),
    ) { granted ->
        val selectedPermissions = HealthConnectImporter.permissionsFor(hcReadCategories)
        if (granted.any { it in selectedPermissions }) {
            runImport { HealthConnectImporter.import(context, viewModel.repo, ProfileStore.from(context).heightCm) }
        } else {
            val message = healthConnectDenied
            status = message
            Toast.makeText(context, message, Toast.LENGTH_LONG).show()
        }
    }

    val healthConnectAvailable = remember {
        HealthConnectImporter.sdkStatus(context) == HealthConnectClient.SDK_AVAILABLE
    }

    fun startHealthConnect() {
        scope.launch {
            val granted = runCatching {
                HealthConnectImporter.client(context).permissionController.getGrantedPermissions()
            }.getOrDefault(emptySet())
            // #645: a user who predates the selector has nothing stored. Recover their real scope from
            // what Android already grants BEFORE the checkboxes are read back, or a first visit would
            // show Recovery-only and saving it would lock in the narrowing.
            HealthConnectImporter.migrateSelectionFromGrants(context, granted)
            hcReadCategories = HealthConnectImporter.selectedCategories(context)
            val selectedPermissions = HealthConnectImporter.permissionsFor(hcReadCategories)
            if (granted.any { it in selectedPermissions } &&
                !HealthConnectImporter.hasUnaskedPermissions(context, hcReadCategories)
            ) {
                runImport { HealthConnectImporter.import(context, viewModel.repo, ProfileStore.from(context).heightCm) }
            } else {
                // Marked before launching so the request is made ONCE per permission set: a user who
                // declines is not asked again on every visit (#949).
                HealthConnectImporter.markPermissionsAsked(context, hcReadCategories)
                hcPermissionLauncher.launch(selectedPermissions)
            }
        }
    }

    var choosing by rememberSaveable { mutableStateOf(false) }
    val source = @Composable { title: String, preset: AuraPreset, enabled: Boolean, onClick: () -> Unit ->
        Row(
            Modifier.fillMaxWidth().height(84.dp).aura(preset, radius = 42.dp, alpha = if (enabled) 1f else 0.5f)
                .clickable(enabled = enabled, role = Role.Button, onClick = onClick).padding(start = 26.dp, end = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(title, style = AuraType.cardTitle, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Box(Modifier.size(46.dp).background(Color.White.copy(alpha = if (enabled) 1f else 0.3f), CircleShape), contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.Add, null, tint = Color.Black, modifier = Modifier.size(22.dp))
            }
        }
    }
    source(uiString(R.string.l10n_backup_sync_screen_restore_from_a_backup_c28917c6), Aura.Ember, !busy) { whoopImportLauncher.launch(arrayOf("*/*")) }
    source(uiString(R.string.l10n_onboarding_screen_import_whoop_export_zip_16f4176b), Aura.Forest, !busy) { whoopImportLauncher.launch(arrayOf("*/*")) }
    // Health Connect first shows what would be read, then imports.
    source(uiString(R.string.l10n_onboarding_screen_import_from_health_connect_35d55e21), Aura.Ocean, !busy && healthConnectAvailable) {
        if (choosing) startHealthConnect() else choosing = true
    }
    AnimatedVisibility(choosing) {
        Column(Modifier.fillMaxWidth().aura(Aura.Glass, radius = 42.dp).padding(22.dp)) {
            HealthConnectCategorySelector(hcReadCategories) {
                hcReadCategories = it
                HealthConnectImporter.setSelectedCategories(context, it)
            }
        }
    }
    source(uiString(R.string.l10n_onboarding_screen_import_apple_health_export_077b5624), Aura.Sage, !busy) { appleImportLauncher.launch(arrayOf("*/*")) }
    val line = status ?: if (healthConnectAvailable) null else uiString(R.string.l10n_onboarding_screen_health_connect_is_not_available_on_0336b16d)
    if (line != null) Text(line, style = NoopType.footnote, color = Palette.textPrimary.copy(alpha = 0.8f), modifier = Modifier.padding(horizontal = 10.dp))

    Row(
        Modifier.fillMaxWidth().padding(top = 8.dp).aura(Aura.Moss, radius = 46.dp).padding(horizontal = 26.dp, vertical = 20.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(uiString(R.string.setup_alerts), style = AuraType.cardTitle, color = Color.White)
            Text(uiString(R.string.setup_alerts_body), style = NoopType.footnote, color = Color.White.copy(alpha = 0.8f))
        }
        BeadSwitch(alerts, uiString(R.string.setup_alerts), onAlerts)
    }
}

@Composable
private fun LookPage() {
    val context = LocalContext.current
    var mode by remember { mutableStateOf(AppearancePrefs.mode) }
    fun choose(m: AppearanceMode) {
        mode = m
        // The whole app changes at once, so the page itself is the preview.
        AppearancePrefs.set(context, m)
    }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        LookCard(uiString(R.string.l10n_onboarding_screen_dark_ae1ef014), DarkTokens, mode == AppearanceMode.DARK, Modifier.weight(1f)) { choose(AppearanceMode.DARK) }
        LookCard(uiString(R.string.l10n_onboarding_screen_light_a36ef8ab), LightTokens, mode == AppearanceMode.LIGHT, Modifier.weight(1f)) { choose(AppearanceMode.LIGHT) }
    }
    Row(
        Modifier.fillMaxWidth().aura(Aura.Ember, radius = 44.dp).padding(horizontal = 26.dp, vertical = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(uiString(R.string.setup_follow_phone), style = AuraType.cardTitle, color = Color.White, modifier = Modifier.weight(1f))
        BeadSwitch(mode == AppearanceMode.SYSTEM, uiString(R.string.setup_follow_phone), { choose(if (it) AppearanceMode.SYSTEM else if (Palette.isLight) AppearanceMode.LIGHT else AppearanceMode.DARK) })
    }
}

/** A small picture of the app in one theme. */
@Composable
private fun LookCard(name: String, tokens: PaletteTokens, chosen: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val f by animateFloatAsState(if (chosen) 1f else 0f, tween(500, easing = LinearEasing), label = "look")
    Column(
        modifier.height(260.dp).background(tokens.surfaceBase, RoundedCornerShape(44.dp)).matteLip(RoundedCornerShape(44.dp))
            .selectable(chosen, role = Role.RadioButton, onClick = onClick).padding(18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Canvas(Modifier.fillMaxWidth().weight(1f)) {
            val c = Offset(size.width / 2, size.height / 2)
            val r = size.minDimension / 2
            tickRing(c, r * 0.76f, r * 0.94f, 48) { i ->
                val near = (1f - abs(i - 33) / 4f).coerceAtLeast(0f) * f
                Tick(if (i <= 33) 0.95f else 0.25f, if (i == 33 && f > 0.5f) (if (tokens === LightTokens) tokens.textPrimary else Aura.Lime) else tokens.textPrimary, 1.8f, near * 4f)
            }
            drawCircle(tokens.textPrimary, 5 * density, c, alpha = 0.25f + 0.75f * f)
        }
        Text(name, style = AuraType.cardTitle, color = tokens.textPrimary)
        Spacer(Modifier.height(8.dp))
        Box(Modifier.size(9.dp).background(if (chosen) Aura.Lime else tokens.textPrimary.copy(alpha = 0.25f), CircleShape))
    }
}

