package com.noop.ui

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.noop.R
import com.noop.analytics.ActivityCost
import com.noop.analytics.ActivityCostEngine
import com.noop.analytics.BehaviorEffect
import com.noop.analytics.EffectRanker
import com.noop.analytics.ScoreConfidence
import com.noop.data.DailyMetric
import com.noop.data.JournalEntry
import com.noop.data.WorkoutRow
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

// MARK: - Insights
//
// The "interrogate what affects what" screen, ported from the macOS InsightsView.
// Two halves:
//
//  1. BEHAVIOUR EFFECTS, split logged journal answers (the days each behaviour was
//     logged "yes" vs the days it was logged "no" — a day it was not logged at all
//     is in neither group) and compare a chosen outcome metric (Charge / HRV /
//     Rest / RHR) between the two groups. Ranked by effect size (Cohen's d), with
//     significant effects first. Each card carries a plain-English sentence, the
//     with/without means, group counts, a significance pill, and the magnitude word.
//     Tint is sign-aware: a behaviour that moves the outcome the "good" way (respecting
//     higherIsBetter) reads positive/green, the "bad" way reads critical/red.
//
//  2. METRIC RELATIONSHIPS, a curated set of Pearson correlations between daily series
//     (HRV ↔ charge, rest ↔ charge, RHR ↔ charge, charge → next-day charge),
//     each rendered as a one-line insight with r and a plain-English reading.
//
// Data note vs macOS: the Swift app computes these via the StrandAnalytics package
// (BehaviorInsights / CorrelationEngine) over a metricSeries store. On Android the
// analytics package isn't ported, and the guaranteed outcome source is the cached
// DailyMetric rows (vm.recentDays). So the outcome series here are read straight off
// those rows (recovery / avgHrv / sleep-efficiency / restingHr) and the simple, honest
// math (group means + Cohen's d, Pearson r) is computed inline below. No fabricated
// values: a behaviour or relationship only appears when there is real overlapping data.

// MARK: - Outcome (segmented selection)

/** One interrogable outcome metric: how to read it off a DailyMetric, its label,
 *  units, and whether higher is the "good" direction (drives sign-aware tint). */
private enum class Outcome(
    val label: String,
    val outcomeName: String,
    val higherIsBetter: Boolean,
    /** The Bevel colour world the outcome belongs to, drives the card wash so the
     *  Behaviour Effects section sits in one world (Charge→green, HRV/Rest→indigo,
     *  RHR→Stress teal), mirroring the Swift Outcome.domain. */
    val domain: DomainTheme,
    val pick: (DailyMetric) -> Double?,
    val format: (Double) -> String,
) {
    Recovery(
        label = uiString(R.string.l10n_insights_screen_charge_d4e1aee4), outcomeName = "Charge", higherIsBetter = true, domain = DomainTheme.Charge,
        pick = { it.recovery }, format = { "${it.roundToInt()}%" },
    ),
    Hrv(
        label = "HRV", outcomeName = "HRV", higherIsBetter = true, domain = DomainTheme.Rest,
        pick = { it.avgHrv }, format = { "${it.roundToInt()} ms" },
    ),
    Sleep(
        label = uiString(R.string.l10n_insights_screen_rest_b79e5f48), outcomeName = "Rest", higherIsBetter = true, domain = DomainTheme.Rest,
        pick = { it.efficiency }, format = { "${it.roundToInt()}%" },
    ),
    Rhr(
        label = uiString(R.string.l10n_insights_screen_rhr_04edf9b3), outcomeName = "Resting HR", higherIsBetter = false, domain = DomainTheme.Stress,
        pick = { it.restingHr?.toDouble() }, format = { "${it.roundToInt()} bpm" },
    ),
}

// MARK: - Computed shapes (plain data; behaviour effects come from the analytics package)

/** Two of the body's numbers and their Pearson correlation. */
private data class Relationship(@StringRes val title: Int, val r: Double, val n: Int)

/** The fully-computed insight inputs for the current data, recomputed off recentDays. */
private data class InsightModel(
    /** behaviour question → set of days it was answered "yes". */
    val behaviours: Map<String, Set<String>>,
    /** Per behaviour, the days it was logged NO — the only legitimate control group. A day with no
     *  journal row for the question is in neither map and takes part in no comparison. */
    val controls: Map<String, Set<String>>,
    /** day → value, per outcome. */
    val outcomeByDay: Map<Outcome, Map<String, Double>>,
    /** ordered (day, value) per outcome for correlations. */
    val seriesByOutcome: Map<Outcome, List<Pair<String, Double>>>,
    /**
     * #322: numeric journal item (question) → [day: value]. A numeric series is the same
     * Map<String, Double> shape EffectRanker.rank's `outcomeByDay` takes, so a numeric journal item
     * ("caffeine mg", "alcohol units") is a first-class series the ranker can consume like any metric
     * outcome (dose-response lands in the v5 hub). Empty for a yes/no-only journal.
     */
    val numericJournalSeries: Map<String, Map<String, Double>> = emptyMap(),
)

// MARK: - Screen

/**
 * Insights, behaviour effects + metric relationships over cached history.
 *
 * Loads the journal (all days) and the per-day outcome series from `vm.recentDays`,
 * then presents the ranked behaviour effects for the selected outcome and the curated
 * Pearson relationships. Empty/sparse states explain what's missing rather than faking
 * numbers, matching the macOS data-display contract.
 */
@Composable
fun InsightsScreen(vm: AppViewModel, onOpenInsightsHub: () -> Unit = {}) {
    val days by vm.recentDays.collectAsStateWithLifecycle()

    // Journal answers (all history): imported "my-whoop" rows UNIONED with native "noop-journal"
    // rows (native wins per (day, question)). Keyed on journalSeq so the logging card's saves and
    // clears refresh the effects immediately; re-loaded too when the cached days change underneath.
    var behaviours by remember { mutableStateOf<Map<String, Set<String>>>(emptyMap()) }
    var controls by remember { mutableStateOf<Map<String, Set<String>>>(emptyMap()) }
    // #322: numeric journal item (question) -> [day: value]. A numeric journal series is a daily series
    // the effect ranker consumes exactly like a metric series (EffectRanker.effect already takes a
    // Map<String, Double> outcome), so "caffeine mg" / "alcohol units" can rank as a numeric outcome.
    var numericJournalSeries by remember { mutableStateOf<Map<String, Map<String, Double>>>(emptyMap()) }
    var journalLoaded by remember { mutableStateOf(false) }
    var journalSeq by remember { mutableStateOf(0) }
    var dayOffset by remember { mutableStateOf(0L) }
    // #656: honour a day the Today journal widget deep-linked to (tapping a bar opens the journal at THAT
    // day). Consumed once on arrival, then cleared so it doesn't re-apply on the next recomposition.
    val pendingJournalDay by vm.pendingJournalDayOffset.collectAsStateWithLifecycle()
    androidx.compose.runtime.LaunchedEffect(pendingJournalDay) {
        pendingJournalDay?.let { dayOffset = it; vm.requestJournalDay(null) }
    }
    var importedQuestions by remember { mutableStateOf<List<String>>(emptyList()) }
    var dayAnswers by remember { mutableStateOf<Map<String, Boolean>>(emptyMap()) }
    // #322: the selected day's native numeric values (question -> value), drives the numeric fields.
    var dayNumeric by remember { mutableStateOf<Map<String, Double>>(emptyMap()) }
    var dayBefore by remember { mutableStateOf<Map<String, Boolean>>(emptyMap()) }
    var written by remember { mutableStateOf<Set<String>>(emptySet()) }
    var editing by remember { mutableStateOf(false) }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    // #322: the v2 catalog (rename + numeric type + group + order), folding the legacy custom/hidden
    // arrays on first run. Held in state so edits (rename/regroup/convert/add/remove) recompose.
    var catalogItems by remember { mutableStateOf(loadJournalCatalogItems(ctx)) }

    // #860 item 4: today's local calendar-day key. The journal day chips ("Today"/"Yesterday"/"Tomorrow")
    // are relative to the CURRENT date, but the answers (`dayAnswers`) and the resolved key are derived from
    // `LocalDate.now()` only inside the load effect below, which re-keys on `journalSeq`/`dayOffset`. A day
    // can pass with the screen alive and no save (the app simply backgrounded overnight), leaving the
    // previous day's answers pinned under "Today" instead of the new day starting blank. We re-stamp this on
    // every lifecycle RESUME, and fold it into the load effect's keys, so the moment the date rolls over the
    // journal reloads for the new day and prior answers move to their real date. iOS parity in InsightsView.
    var currentDayKey by remember { mutableStateOf(LocalDate.now().toString()) }
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                val key = LocalDate.now().toString()
                if (key != currentDayKey) currentDayKey = key
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    androidx.compose.runtime.LaunchedEffect(journalSeq, dayOffset, currentDayKey) {
        val imported = vm.repo.journal("my-whoop", "0000-01-01", "9999-12-31")
        val native = vm.repo.journal(JOURNAL_DEVICE_ID, "0000-01-01", "9999-12-31")
        val entries = mergeJournalEntries(imported, native)
        val byBehaviour = mutableMapOf<String, MutableSet<String>>()
        val controlsByBehaviour = mutableMapOf<String, MutableSet<String>>()
        // #322: a numeric log writes answeredYes=true too, so a numeric item lands in the with/without
        // split here unchanged; its per-day value is captured separately for a numeric series the effect
        // ranker can consume like any metric outcome (dose-response lands in the v5 hub). Additive.
        val numericByBehaviour = mutableMapOf<String, MutableMap<String, Double>>()
        for (e in entries) {
            val bucket = if (e.answeredYes) byBehaviour else controlsByBehaviour
            bucket.getOrPut(e.question) { mutableSetOf() }.add(e.day)
            e.numericValue?.let { v -> numericByBehaviour.getOrPut(e.question) { mutableMapOf() }[e.day] = v }
        }
        behaviours = byBehaviour.mapValues { it.value.toSet() }
        controls = controlsByBehaviour.mapValues { it.value.toSet() }
        numericJournalSeries = numericByBehaviour.mapValues { it.value.toMap() }
        importedQuestions = imported.map { it.question }.distinct()
        val key = journalDayKey(dayOffset)
        val answers = native.filter { it.day == key }.associate { it.question to it.answeredYes }
        // #322: the selected day's numeric values (native-only; imported WHOOP rows carry none).
        dayNumeric = native.filter { it.day == key && it.numericValue != null }
            .associate { it.question to it.numericValue!! }
        // The day before is only offered as one tap; nothing is written that the user did not answer.
        dayBefore = native.filter { it.day == journalDayKey(dayOffset + 1) && it.numericValue == null }.associate { it.question to it.answeredYes }
        written = entries.mapTo(HashSet()) { it.day }
        dayAnswers = answers
        journalLoaded = true
    }

    // Selected outcome metric for the behaviour-effects half.
    var outcome by remember { mutableStateOf(Outcome.Recovery) }

    // --- Personal-experiment state (LOCAL ONLY, SharedPreferences, parity with the
    //     Swift @AppStorage keys). `experimentSeq` bumps after a save so the snapshot
    //     and compliance refresh immediately, matching the journal card's pattern. ---
    var experimentSeq by remember { mutableStateOf(0) }
    var experimentBehaviour by remember { mutableStateOf(loadExperimentString(ctx, EXP_BEHAVIOUR)) }
    var experimentOutcomeName by remember { mutableStateOf(loadExperimentString(ctx, EXP_OUTCOME)) }
    var experimentStartedDay by remember { mutableStateOf(loadExperimentString(ctx, EXP_STARTED)) }
    var experimentDurationDays by remember { mutableStateOf(loadExperimentInt(ctx, EXP_DURATION, ExperimentLength.TwoWeeks.days)) }
    var experimentBaselineDays by remember { mutableStateOf(loadExperimentInt(ctx, EXP_BASELINE, ExperimentLength.TwoWeeks.days)) }

    // Build outcome day-maps + ordered series off the cached daily metrics. Cheap and
    // recomputed only when `days` changes (not on every recomposition).
    val model = remember(days, behaviours, controls, numericJournalSeries) {
        buildModel(days, behaviours, controls, numericJournalSeries)
    }

    // Ranked behaviour effects for the current outcome (recomputed when outcome/data change).
    val ranked = remember(model, outcome) { rankEffects(model, outcome) }
    // Curated relationships (independent of the selected outcome).
    val relationships = remember(model) { computeRelationships(model) }

    // --- Activity Cost (#439): the engine is pure + unit-tested; shape its inputs HERE. ---
    // Load the sessions (ALL sources, dismissed-filtered) the same way the Workouts screen does, then
    // build [sport: Set<localDayKey>] + [localDayKey: Charge] and rank the per-sport recovery cost.
    val workouts by vm.workouts.collectAsStateWithLifecycle()
    androidx.compose.runtime.LaunchedEffect(Unit) { vm.loadWorkouts() }
    val activityCosts = remember(workouts, days) { computeActivityCosts(workouts, days) }

    // PERF (#707): migrate to the lazy scaffold so only on-screen sections compose + get
    // accessibility-walked. Each eager child becomes its own `item { }`, INCLUDING the standalone
    // `Spacer(sectionGap - 20)` separators, which are real Column children that already sat inside the
    // eager `spacedBy(20.dp)`; a LazyColumn with the same `spacedBy(20.dp)` flanks each item identically,
    // so the rendered spacing is byte-for-byte unchanged. Conditional sections use `if (cond) { item {} }`
    // (never `item { if (cond) }`) so a hidden section emits NO item, an unconditional empty item would
    // otherwise insert a 0-height row that the 20dp arrangement flanks, shifting layout. The one
    // composable-only block (`run { … remember(snapshot) … }`) moves inside its `item { }` (which is
    // @Composable). Order is preserved exactly.
    // LIQUID SKY BACKDROP (the pilot pattern — LiquidScreenSky.kt): the static time-of-day liquid sky
    // settles into the theme canvas behind the header + the first cards (and bleeds full-width up behind the
    // status bar via the scaffold's topBackground plumbing), top-aligned, so the analysis cards float OVER
    // the sky on the flat surface below. The Android equivalent of the iOS
    // `ScreenScaffold(topBackground: liquidScaffoldSky())`; reuses the shared LiquidScreenSky() slot verbatim.
    // Insights has no day-cycle gate of its own, so the sky is always drawn (matching the liquid explorer).
    // Day-cycle sky + sky-behind-cards: the SAME two Appearance gates every other screen honours.
    // (This screen previously drew the sky unconditionally - it now matches Today/Trends/Sleep,
    // including turning OFF with the day-cycle setting.) Read once; SharedPreferences isn't reactive.
    val skyCtx = androidx.compose.ui.platform.LocalContext.current
    val showDayCycleBackground = remember { NoopPrefs.showDayCycleBackground(skyCtx) }
    val skyBehindCards = remember { NoopPrefs.skyBehindCards(skyCtx) }
    LazyScreenScaffold(
        title = uiString(R.string.today_section_journal),
        subtitle = uiString(R.string.jr_sub),
        rowSpacing = Metrics.gap,
        topBackground = screenBackdropSlot(showDayCycleBackground, skyBehindCards),
        // Sky-behind-cards fills the viewport so the transparent cards reveal the sky the whole way
        // down (Today / Trends / Sleep / metric-detail parity - same two prefs, same two behaviours).
        fullBleedBackground = screenBackdropFullBleed(showDayCycleBackground, skyBehindCards),
    ) {

        item {
            // The pure edit helpers never touch the canonical key, so a rename keeps history joined (#322).
            fun applyCatalog(next: List<JournalCatalogItem>) {
                saveJournalCatalogItems(ctx, next)
                catalogItems = next
            }
            fun write(rows: List<JournalEntry>) = scope.launch { vm.repo.upsertJournal(rows); journalSeq++ }
            val everyItem = resolveJournalItems(importedQuestions, catalogItems, includeHidden = true)
            JournalDayCard(
                items = everyItem, answers = dayAnswers, numbers = dayNumeric, before = dayBefore, dayOffset = dayOffset, written = written,
                onDay = { dayOffset = it },
                onAnswers = { given -> write(given.map { (q, yes) -> JournalEntry(JOURNAL_DEVICE_ID, journalDayKey(dayOffset), q, yes) }) },
                // A number also counts as a yes, so the days with and without it stay comparable (#322).
                onNumber = { q, value -> write(listOf(JournalEntry(JOURNAL_DEVICE_ID, journalDayKey(dayOffset), q, answeredYes = true, numericValue = value))) },
                onClear = { q -> scope.launch { vm.repo.deleteJournalEntry(JOURNAL_DEVICE_ID, journalDayKey(dayOffset), q); journalSeq++ } },
                onEdit = { editing = true },
            )
            if (editing) JournalEditSheet(
                items = everyItem, onDismiss = { editing = false },
                onAdd = { q, kind, group -> applyCatalog(addCustomJournalItem(catalogItems, q, kind, group)) },
                onRename = { q, name -> applyCatalog(renameJournalItem(catalogItems, q, name)) },
                onGroup = { q, group -> applyCatalog(setJournalItemGroup(catalogItems, q, group)) },
                onKind = { q, kind -> applyCatalog(setJournalItemKind(catalogItems, q, kind)) },
                onRemove = { q -> applyCatalog(removeJournalItem(catalogItems, q)) },
                onRestore = { q -> applyCatalog(restoreJournalItem(catalogItems, q)) },
            )
        }

        item { MindSection(vm) }

        item { CaffeineLogCard() }

        // --- What the answers show ---
        item {
            AuraCard(onOpen = onOpenInsightsHub, gap = 6.dp) {
                CardHead(uiString(R.string.moves_title), arrow = true)
                Text(uiString(R.string.moves_note), style = NoopType.subhead, color = Palette.textSecondary)
            }
        }

        item { if (journalLoaded) EffectsCard(outcome, { outcome = it }, ranked, catalogItems) }

        // --- Personal experiment (LOCAL ONLY n-of-1 protocol) ------------------
        item {
        run {
            // Candidates are gated to behaviours the user actually has data for, 
            // logged journal questions ∪ imported wording, minus hidden, NOT the
            // starter catalog (triage fix a/b). Empty → real empty-state guard.
            // Hidden canonicals come from the v2 catalog now (#322), same triage-fix semantics.
            val hiddenQuestions = catalogItems.filter { it.hidden }.map { it.canonical }
            val candidates = experimentCandidates(behaviours, importedQuestions, hiddenQuestions, experimentBehaviour)
            val expOutcome = Outcome.entries.firstOrNull { it.outcomeName == experimentOutcomeName } ?: Outcome.Recovery
            val resolvedBehaviour = resolveExperimentBehaviour(candidates, experimentBehaviour)
            val snapshot = remember(model, behaviours, experimentStartedDay, experimentOutcomeName, experimentDurationDays, experimentBaselineDays, experimentSeq) {
                buildExperimentSnapshot(
                    model = model,
                    behaviours = behaviours,
                    startedDay = experimentStartedDay,
                    outcome = expOutcome,
                    behaviour = resolvedBehaviour,
                    durationDays = experimentDurationDays,
                    baselineDays = experimentBaselineDays,
                )
            }

            ExperimentCard(
                items = catalogItems,
                snapshot = snapshot,
                candidates = candidates,
                resolvedBehaviour = resolvedBehaviour,
                outcome = expOutcome,
                length = ExperimentLength.fromDays(experimentDurationDays),
                onBehaviour = {
                    experimentBehaviour = it
                    saveExperimentString(ctx, EXP_BEHAVIOUR, it)
                },
                onOutcome = {
                    experimentOutcomeName = it.outcomeName
                    saveExperimentString(ctx, EXP_OUTCOME, it.outcomeName)
                },
                onLength = {
                    experimentDurationDays = it.days
                    saveExperimentInt(ctx, EXP_DURATION, it.days)
                },
                onStart = {
                    val behaviour = resolvedBehaviour
                    if (behaviour != null) {
                        experimentBehaviour = behaviour
                        saveExperimentString(ctx, EXP_BEHAVIOUR, behaviour)
                        experimentBaselineDays = experimentDurationDays
                        saveExperimentInt(ctx, EXP_BASELINE, experimentDurationDays)
                        val today = journalDayKey(0L)
                        experimentStartedDay = today
                        saveExperimentString(ctx, EXP_STARTED, today)
                    }
                },
                onEnd = {
                    experimentStartedDay = ""
                    saveExperimentString(ctx, EXP_STARTED, "")
                },
                onMark = { answeredYes ->
                    val behaviour = snapshot?.behavior
                    if (behaviour != null) {
                        scope.launch {
                            vm.repo.upsertJournal(
                                listOf(JournalEntry(JOURNAL_DEVICE_ID, journalDayKey(0L), behaviour, answeredYes)),
                            )
                            journalSeq++       // refresh behaviours map (logged-today, compliance)
                            experimentSeq++    // refresh the snapshot
                        }
                    }
                },
            )
        }
        }

        item { CostCard(activityCosts) }

        item { LinksCard(relationships) }
    }
}

// MARK: - Activity Cost section (#439)
//
// "What each activity costs your recovery": one ranked NoopCard per sport that cleared the engine's
// minSessions gate, each carrying next-morning Charge vs rest baseline, days-to-baseline, the sample
// count + confidence pill, and the engine's plain-English sentence. Sign-aware tint: a positive cost
// (recovery dipped) reads warm/critical, a recovery-POSITIVE delta reads green. Mirrors the Swift
// InsightsView.activityCostSection exactly.

/**
 * Shape the [ActivityCostEngine] inputs from the loaded sessions + cached daily metrics, then rank.
 * [workouts] → [sport: Set<localDayKey>] (displaySport collapses detected/"Activity" into one bucket
 * and de-camelCases WHOOP names; manual/imported labels pass through), keyed by the LOCAL calendar
 * day the session STARTED via the SAME AnalyticsEngine.dayString path [DailyMetric.day] uses, so the
 * engine's D+1 next-morning alignment is honest. [days] → [localDayKey: Charge] off DailyMetric.recovery.
 */
internal fun computeActivityCosts(
    workouts: List<WorkoutRow>,
    days: List<DailyMetric>,
): List<com.noop.analytics.ActivityCost> {
    // Single "now" offset for every session, the SAME tz-offset basis IntelligenceEngine.kt uses to
    // key DailyMetric.day (getOffset(now)/1000 applied across the run), via the SAME
    // AnalyticsEngine.dayString(ts, offsetSec) path, so the engine's D+1 next-morning lookups align
    // byte-for-byte with the recovery keys (and match the Swift TimeZone.current.secondsFromGMT path).
    val offsetSec = java.util.TimeZone.getDefault().getOffset(System.currentTimeMillis()) / 1_000L
    val activityDaysBySport = HashMap<String, MutableSet<String>>()
    for (w in workouts) {
        val sport = WorkoutEditing.displaySport(w.sport)
        if (sport.isEmpty()) continue
        val day = com.noop.analytics.AnalyticsEngine.dayString(w.startTs, offsetSec)
        activityDaysBySport.getOrPut(sport) { mutableSetOf() }.add(day)
    }
    val recoveryByDay = HashMap<String, Double>()
    for (d in days) {
        d.recovery?.let { recoveryByDay[d.day] = it }
    }
    return com.noop.analytics.ActivityCostEngine.evaluate(
        activityDaysBySport = activityDaysBySport.mapValues { it.value.toSet() },
        recoveryByDay = recoveryByDay,
    )
}

/** Every sport done often enough, by what it does to Charge the next morning. */
@Composable
private fun CostCard(costs: List<ActivityCost>) {
    if (costs.isEmpty()) return ExampleCard(uiString(R.string.cost_title), uiString(R.string.cost_need)) {
        CostRows(listOf(ActivityCost("Running", 9.0, 58.0, 67.0, 2, 8, ScoreConfidence.SOLID), ActivityCost("Yoga", -4.0, 71.0, 67.0, null, 6, ScoreConfidence.BUILDING)))
    }
    CostRows(costs)
}

@Composable
private fun CostRows(costs: List<ActivityCost>) = NoopCard {
    Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
        CardHead(uiString(R.string.cost_title))
        costs.forEachIndexed { i, c ->
            if (i > 0) RowLine()
            val points = abs(c.delta).roundToInt()
            val change = when {
                abs(c.delta) < ActivityCostEngine.barelyMovesPoints || points == 0 -> uiString(R.string.cost_same)
                c.delta > 0 -> uiString(R.string.cost_lower, points)
                else -> uiString(R.string.cost_higher, points)
            }
            val back = c.daysToBaseline?.takeIf { it > 0 && c.delta >= ActivityCostEngine.barelyMovesPoints }?.let { " " + uiString(R.string.cost_back, uiPlural(R.plurals.trends_n_days, it, it)) }.orEmpty()
            CompareRow(
                c.sport, uiString(if (c.confidence == ScoreConfidence.SOLID) R.string.exp_strong else R.string.exp_some),
                Side(uiString(R.string.cost_after), c.meanNextMorning, "${c.meanNextMorning.roundToInt()}"), Side(uiString(R.string.cost_usual), c.baselineMean, "${c.baselineMean.roundToInt()}"),
                change + back, full = 100.0,
            )
        }
    }
}

// MARK: - What the habits do

/** Every habit answered both ways, on the number the user picks: the days with it against the days without. */
@Composable
private fun EffectsCard(outcome: Outcome, onOutcome: (Outcome) -> Unit, ranked: List<BehaviorEffect>, items: List<JournalCatalogItem>) = when {
    ranked.isEmpty() && outcome == Outcome.Recovery -> ExampleCard(uiString(R.string.eff_title), uiString(R.string.eff_need)) {
        EffectRows(Outcome.Recovery, {}, listOf(ExampleEffect.of(STARTER_JOURNAL_QUESTIONS[0], 52.0, 68.0), ExampleEffect.of(STARTER_JOURNAL_QUESTIONS[9], 71.0, 63.0)), items)
    }
    else -> EffectRows(outcome, onOutcome, ranked, items)
}

private object ExampleEffect {
    fun of(question: String, with: Double, without: Double) = BehaviorEffect(
        behavior = question, outcome = Outcome.Recovery.outcomeName, nWith = 9, nWithout = 14, meanWith = with, meanWithout = without, delta = with - without,
        pctChange = null, cohensD = 0.8, pApprox = 0.01, significant = true,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EffectRows(outcome: Outcome, onOutcome: (Outcome) -> Unit, ranked: List<BehaviorEffect>, items: List<JournalCatalogItem>) = NoopCard {
    Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
        CardHead(uiString(R.string.eff_title))
        OutcomePills(outcome, onOutcome)
        if (ranked.isEmpty()) Text(uiString(R.string.eff_need), style = NoopType.subhead, color = Palette.textSecondary)
        ranked.forEachIndexed { i, e ->
            if (i > 0) RowLine()
            CompareRow(
                journalName(e.behavior, items), uiString(if (e.significant) R.string.eff_clear else R.string.eff_maybe),
                Side(uiString(R.string.eff_with), e.meanWith, outcome.format(e.meanWith)), Side(uiString(R.string.eff_without), e.meanWithout, outcome.format(e.meanWithout)),
                changeText(outcome, e.meanWith, e.meanWithout), full = if (outcome == Outcome.Recovery || outcome == Outcome.Sleep) 100.0 else null,
            )
        }
    }
}

/** "Charge: 3% lower on those days.", from the two numbers as they are shown. */
private fun changeText(outcome: Outcome, with: Double, without: Double): String {
    val change = with.roundToInt() - without.roundToInt()
    return if (change == 0) uiString(R.string.eff_same, outcome.label)
    else uiString(if (change > 0) R.string.eff_higher else R.string.eff_lower, outcome.label, outcome.format(abs(change).toDouble()))
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OutcomePills(selected: Outcome, onPick: (Outcome) -> Unit) =
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Outcome.entries.forEach { o -> Pill(o.label, o == selected) { onPick(o) } }
    }

// MARK: - Personal experiment section
//
// A LOCAL-ONLY n-of-1 protocol mirroring the Swift InsightsView experiment section:
// pick ONE behaviour you actually log, one outcome, and a short window, then compare
// the outcome on days you logged the behaviour (the intervention) against your
// behaviour-ABSENT days before the start (the baseline). The absent-day baseline
// matches the with/without model used by Behaviour Effects above, so "Baseline" vs
// "Intervention" is an honest present-vs-absent contrast, not a raw pre/post window.
// Nothing leaves the device: state is SharedPreferences and "Mark done" writes a
// normal journal answer.

/** One experiment window length (and the matching baseline span). */
private enum class ExperimentLength(val days: Int, val label: String) {
    OneWeek(7, "7d"),
    TwoWeeks(14, "14d"),
    FourWeeks(28, "28d");

    companion object {
        fun fromDays(d: Int): ExperimentLength = entries.firstOrNull { it.days == d } ?: TwoWeeks
    }
}

/** A snapshot of the running experiment, computed off the cached outcome day-maps. */
private data class ExperimentSnapshot(
    val behavior: String,
    val outcome: Outcome,
    val startDay: String,
    val durationDays: Int,
    val daysElapsed: Int,
    val baselineMean: Double?,
    val baselineCount: Int,
    val interventionMean: Double?,
    val interventionCount: Int,
    val loggedToday: Boolean,
    /** 0…100 percent. */
    val compliance: Double,
    val confidence: ExperimentConfidence,
) {
    val progress: Float get() = (daysElapsed.toFloat() / durationDays.coerceAtLeast(1)).coerceIn(0f, 1f)
}

private data class ExperimentConfidence(val label: String)

/** One habit, one number, a few weeks: the days with it against the days without it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ExperimentCard(
    items: List<JournalCatalogItem>, snapshot: ExperimentSnapshot?, candidates: List<String>, resolvedBehaviour: String?, outcome: Outcome, length: ExperimentLength,
    onBehaviour: (String) -> Unit, onOutcome: (Outcome) -> Unit, onLength: (ExperimentLength) -> Unit, onStart: () -> Unit, onEnd: () -> Unit, onMark: (Boolean) -> Unit,
) = NoopCard {
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        if (snapshot == null) {
            CardHead(uiString(R.string.exp_title))
            Text(uiString(if (candidates.isEmpty()) R.string.exp_first else R.string.exp_note), style = NoopType.subhead, color = Palette.textSecondary)
            if (candidates.isEmpty()) return@Column
            Choice(uiString(R.string.exp_habit)) { candidates.forEach { q -> Pill(journalName(q, items), q == resolvedBehaviour) { onBehaviour(q) } } }
            Choice(uiString(R.string.exp_number)) { Outcome.entries.forEach { o -> Pill(o.label, o == outcome) { onOutcome(o) } } }
            Choice(uiString(R.string.exp_length)) { ExperimentLength.entries.forEach { l -> Pill(uiPlural(R.plurals.trends_n_days, l.days, l.days), l == length) { onLength(l) } } }
            AuraCta(uiString(R.string.exp_start), Modifier.fillMaxWidth(), enabled = resolvedBehaviour != null, onClick = onStart)
            return@Column
        }
        val over = snapshot.daysElapsed >= snapshot.durationDays
        CardHead(uiString(R.string.exp_title), trailing = if (over) uiString(R.string.exp_over) else uiString(R.string.exp_day, snapshot.daysElapsed, snapshot.durationDays))
        LiquidTube(snapshot.progress.toDouble(), if (Palette.isLight) Palette.textPrimary else Aura.Lime, height = 10.dp)
        fun shown(v: Double?) = v?.let { snapshot.outcome.format(it) } ?: "--"
        CompareRow(
            journalName(snapshot.behavior, items), snapshot.confidence.label,
            Side(uiString(R.string.eff_with), snapshot.interventionMean, shown(snapshot.interventionMean)), Side(uiString(R.string.eff_without), snapshot.baselineMean, shown(snapshot.baselineMean)),
            if (snapshot.interventionMean != null && snapshot.baselineMean != null) changeText(snapshot.outcome, snapshot.interventionMean, snapshot.baselineMean) else uiString(R.string.exp_wait),
            full = if (snapshot.outcome == Outcome.Recovery || snapshot.outcome == Outcome.Sleep) 100.0 else null,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!over) {
                Pill(uiString(R.string.exp_did), snapshot.loggedToday) { onMark(true) }
                Pill(uiString(R.string.exp_not), false) { onMark(false) }
            }
            QuietButton(uiString(R.string.exp_end), onEnd)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Choice(name: String, options: @Composable () -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Text(name, style = NoopType.footnote, color = Palette.textSecondary)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { options() }
}

// MARK: - Experiment computation (mirrors Swift activeExperimentSnapshot)

/**
 * Behaviours the user actually has data for: distinct logged journal questions
 * (`behaviours.keys`) ∪ imported-export questions, minus the catalog's hidden set.
 * The full catalog resolver includes starter questions without history. Experiment eligibility
 * instead includes only behaviours with history and excludes hidden questions.
 */
private fun experimentCandidates(
    behaviours: Map<String, Set<String>>,
    importedQuestions: List<String>,
    hidden: List<String>,
    saved: String,
): List<String> {
    val hiddenSet = hidden.map { it.trim().lowercase(Locale.US) }.toHashSet()
    val savedTrim = saved.trim()
    val raw = behaviours.keys.sorted() + importedQuestions +
        (if (savedTrim.isEmpty()) emptyList() else listOf(savedTrim))
    val seen = HashSet<String>()
    val out = mutableListOf<String>()
    for (q in raw) {
        val t = q.trim()
        val key = t.lowercase(Locale.US)
        if (t.isNotEmpty() && key !in hiddenSet && seen.add(key)) out.add(t)
    }
    return out
}

/** The saved behaviour if still eligible, else the first candidate (or null when empty). */
private fun resolveExperimentBehaviour(candidates: List<String>, saved: String): String? {
    val savedTrim = saved.trim()
    if (savedTrim.isNotEmpty() && candidates.contains(savedTrim)) return savedTrim
    return candidates.firstOrNull()
}

private fun buildExperimentSnapshot(
    model: InsightModel,
    behaviours: Map<String, Set<String>>,
    startedDay: String,
    outcome: Outcome,
    behaviour: String?,
    durationDays: Int,
    baselineDays: Int,
): ExperimentSnapshot? {
    if (startedDay.isEmpty() || behaviour == null) return null

    val today = journalDayKey(0L)
    val duration = durationDays.coerceAtLeast(1)
    val outcomeDays = model.outcomeByDay[outcome] ?: emptyMap()
    val loggedDays = behaviours[behaviour] ?: emptySet()

    // Baseline = behaviour-ABSENT days BEFORE the start (with/without model, matching
    // Behaviour Effects). Restricting to absent days is triage fix (c): "Baseline" vs
    // "Intervention" is an honest present-vs-absent contrast, not a raw pre/post window.
    val baselineKeys = outcomeDays.keys
        .filter { it < startedDay && it !in loggedDays }
        .sorted()
        .takeLast(baselineDays.coerceAtLeast(1))
    // Intervention = the first `duration` outcome days from the start where the
    // behaviour WAS logged.
    val interventionWindow = outcomeDays.keys
        .filter { it >= startedDay && it <= today }
        .sorted()
        .take(duration)
    val interventionKeys = interventionWindow.filter { it in loggedDays }

    val baselineValues = baselineKeys.mapNotNull { outcomeDays[it] }
    val interventionValues = interventionKeys.mapNotNull { outcomeDays[it] }
    val daysElapsed = (dayDistance(startedDay, today) + 1).coerceIn(1, duration)
    val complianceFraction = interventionKeys.size.toDouble() / daysElapsed.coerceAtLeast(1)
    val confidence = experimentConfidence(baselineValues.size, interventionValues.size, complianceFraction)

    return ExperimentSnapshot(
        behavior = behaviour,
        outcome = outcome,
        startDay = startedDay,
        durationDays = duration,
        daysElapsed = daysElapsed,
        baselineMean = mean(baselineValues),
        baselineCount = baselineValues.size,
        interventionMean = mean(interventionValues),
        interventionCount = interventionValues.size,
        loggedToday = today in loggedDays,
        compliance = complianceFraction * 100,
        confidence = confidence,
    )
}

private fun experimentConfidence(
    baselineCount: Int,
    interventionCount: Int,
    compliance: Double,
): ExperimentConfidence {
    val paired = minOf(baselineCount, interventionCount)
    return when {
        paired >= 10 && compliance >= 0.65 -> ExperimentConfidence(uiString(R.string.exp_strong))
        paired >= 5 -> ExperimentConfidence(uiString(R.string.exp_some))
        else -> ExperimentConfidence(uiString(R.string.exp_low))
    }
}

/** Whole-day distance between two yyyy-MM-dd keys (0 if either is unparseable). */
private fun dayDistance(start: String, end: String): Int {
    return try {
        ChronoUnit.DAYS.between(LocalDate.parse(start), LocalDate.parse(end)).toInt()
    } catch (_: Exception) {
        0
    }
}

private fun mean(values: List<Double>): Double? =
    if (values.isEmpty()) null else values.sum() / values.size

// MARK: - Experiment persistence (SharedPreferences, parity with Swift @AppStorage keys)

private const val EXP_PREFS = "noop_prefs"
private const val EXP_BEHAVIOUR = "noop.experiment.behaviour"
private const val EXP_OUTCOME = "noop.experiment.outcome"
private const val EXP_STARTED = "noop.experiment.startedDay"
private const val EXP_DURATION = "noop.experiment.durationDays"
private const val EXP_BASELINE = "noop.experiment.baselineDays"

private fun loadExperimentString(context: Context, key: String): String =
    context.getSharedPreferences(EXP_PREFS, Context.MODE_PRIVATE).getString(key, "") ?: ""

private fun saveExperimentString(context: Context, key: String, value: String) {
    context.getSharedPreferences(EXP_PREFS, Context.MODE_PRIVATE).edit().putString(key, value).apply()
}

private fun loadExperimentInt(context: Context, key: String, default: Int): Int =
    context.getSharedPreferences(EXP_PREFS, Context.MODE_PRIVATE).getInt(key, default)

private fun saveExperimentInt(context: Context, key: String, value: Int) {
    context.getSharedPreferences(EXP_PREFS, Context.MODE_PRIVATE).edit().putInt(key, value).apply()
}

// MARK: - Metric relationships section

/** Which of the body's own numbers move together. */
@Composable
private fun LinksCard(links: List<Relationship>) {
    if (links.isEmpty()) return ExampleCard(uiString(R.string.link_title), uiString(R.string.link_need)) {
        LinkRows(listOf(Relationship(R.string.link_hrv, 0.81, 28), Relationship(R.string.link_rest, 0.52, 28)))
    }
    LinkRows(links)
}

@Composable
private fun LinkRows(links: List<Relationship>) = NoopCard {
    Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
        CardHead(uiString(R.string.link_title))
        links.forEachIndexed { i, l ->
            if (i > 0) RowLine()
            LinkRow(uiString(l.title), l.r, l.n, linkIsClear(l.r, l.n))
        }
    }
}

// MARK: - Model building + math (simple, honest, no external analytics)

/** Build the per-outcome day maps + ordered series from cached daily metrics. */
private fun buildModel(
    days: List<DailyMetric>,
    behaviours: Map<String, Set<String>>,
    controls: Map<String, Set<String>>,
    numericJournalSeries: Map<String, Map<String, Double>> = emptyMap(),
): InsightModel {
    val outcomeByDay = mutableMapOf<Outcome, Map<String, Double>>()
    val seriesByOutcome = mutableMapOf<Outcome, List<Pair<String, Double>>>()
    for (o in Outcome.entries) {
        // Oldest → newest; one value per day (DailyMetric PK is (deviceId, day)).
        val series = days.mapNotNull { d -> o.pick(d)?.let { d.day to it } }
        seriesByOutcome[o] = series
        outcomeByDay[o] = series.toMap()
    }
    return InsightModel(behaviours, controls, outcomeByDay, seriesByOutcome, numericJournalSeries)
}

/** Rank behaviour effects for one outcome by |Cohen's d|, significant first. */
private fun rankEffects(model: InsightModel, outcome: Outcome): List<BehaviorEffect> {
    val outcomeDays = model.outcomeByDay[outcome] ?: emptyMap()
    if (outcomeDays.isEmpty()) return emptyList()
    // Through the shared engine, not a local copy. This screen used to carry its own with/without split,
    // its own pooled-SD Cohen's d and a "crude significance" (|d| >= 0.5 with >= 3 a side) where iOS's
    // same screen ran a Welch p — so identical journals could flag different behaviours on the two
    // platforms. EffectRanker.rankNoLag is the byte-identical twin of Swift's BehaviorInsights.rank,
    // which is what iOS calls here.
    return EffectRanker.rankNoLag(model.behaviours, model.controls, outcomeDays, outcome.outcomeName)
}

/** The curated metric relationships, computed via Pearson r over aligned day pairs. */
private fun computeRelationships(model: InsightModel): List<Relationship> {
    fun series(o: Outcome) = model.seriesByOutcome[o] ?: emptyList()
    val out = mutableListOf<Relationship>()

    pearsonAligned(series(Outcome.Hrv), series(Outcome.Recovery))?.let { (r, n) -> out.add(Relationship(R.string.link_hrv, r, n)) }
    pearsonAligned(series(Outcome.Sleep), series(Outcome.Recovery))?.let { (r, n) -> out.add(Relationship(R.string.link_rest, r, n)) }
    pearsonAligned(series(Outcome.Rhr), series(Outcome.Recovery))?.let { (r, n) -> out.add(Relationship(R.string.link_rhr, r, n)) }
    pearsonLagged(series(Outcome.Recovery), lagDays = 1)?.let { (r, n) -> out.add(Relationship(R.string.link_next, r, n)) }

    return out
}

// MARK: - Statistics (pooled-SD Cohen's d, Pearson r)

/** Pearson r over two (day,value) series aligned on shared days. Returns (r, n) or
 *  null if fewer than 3 overlapping pairs or no variance. */
private fun pearsonAligned(
    xs: List<Pair<String, Double>>,
    ys: List<Pair<String, Double>>,
): Pair<Double, Int>? {
    val ym = ys.toMap()
    val pairs = xs.mapNotNull { (day, x) -> ym[day]?.let { x to it } }
    return pearson(pairs)
}

/** Pearson r of a series against itself shifted forward by [lagDays] days.
 *  Uses index offset on the ordered series (days are oldest → newest). */
private fun pearsonLagged(series: List<Pair<String, Double>>, lagDays: Int): Pair<Double, Int>? {
    if (series.size <= lagDays) return null
    val pairs = (0 until series.size - lagDays).map { i ->
        series[i].second to series[i + lagDays].second
    }
    return pearson(pairs)
}

/** Pearson correlation of paired samples. Null with <3 pairs or no variance. */
private fun pearson(pairs: List<Pair<Double, Double>>): Pair<Double, Int>? {
    val n = pairs.size
    if (n < 3) return null
    val mx = pairs.sumOf { it.first } / n
    val my = pairs.sumOf { it.second } / n
    var sxy = 0.0
    var sxx = 0.0
    var syy = 0.0
    for ((x, y) in pairs) {
        val dx = x - mx
        val dy = y - my
        sxy += dx * dy
        sxx += dx * dx
        syy += dy * dy
    }
    val denom = sqrt(sxx * syy)
    if (denom <= 0.0 || !denom.isFinite()) return null
    return (sxy / denom).coerceIn(-1.0, 1.0) to n
}

/** Whether a correlation over [n] days is more than chance would often give. */
internal fun linkIsClear(r: Double, n: Int): Boolean = n >= 4 && abs(r) >= significanceThreshold(n)

/** Rough |r| threshold for "p < 0.05" at n pairs (critical r for a two-tailed test,
 *  approximated by 2 / sqrt(n), a standard rule-of-thumb). Honest, not exact. */
private fun significanceThreshold(n: Int): Double =
    if (n < 4) 1.1 else (2.0 / sqrt(n.toDouble())).coerceAtMost(1.0)
