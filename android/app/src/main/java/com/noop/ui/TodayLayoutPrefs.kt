package com.noop.ui

import android.content.Context
import androidx.annotation.StringRes
import com.noop.R

// MARK: - Reorderable Today sections (#today-layout)
//
// The Today screen's sections — the Charge/Effort/Rest hero, the Start-session entry, Synthesis, Key
// Metrics, Workouts, Heart Rate, Recovery Vitals, Your Cards — rendered in one fixed order. This lets the
// user REORDER or HIDE them, with the default being the original order so nothing changes for anyone who
// never customizes Today. Display-only — no metric is computed or stored differently; this only decides
// which already-built sections render and in what sequence.
//
// Stored as a single comma-joined string of section keys in SharedPreferences ("today.sectionOrder"), the
// same mechanism KeyMetricPrefs/DashboardCards use. Mirrors the macOS TodayLayoutPrefs.swift +
// @AppStorage("today.sectionOrder"). Every known section stays in the order registry: unknown tokens are
// dropped, and missing known sections are inserted at their default positions. Explicit reversible
// visibility lives separately in "today.hiddenSections", byte-identical to the Apple-platform key.

/**
 * One reorderable Today section. The [raw] is the stable persisted identifier — keep it byte-identical to
 * the macOS `TodaySection` enum so a backup/restore reads the same layout on either OS.
 */
enum class TodaySection(val raw: String, @StringRes val titleRes: Int, internal val room: Room = Room.Body) {
    HERO("hero", R.string.today_section_hero, Room.Now),
    LIVE_SESSION("liveSession", R.string.today_section_live_session, Room.Move),
    SYNTHESIS("synthesis", R.string.plan_title, Room.Now),
    KEY_METRICS("keyMetrics", R.string.today_section_key_metrics),
    WORKOUTS("workouts", R.string.today_section_workouts, Room.Move),
    HEART_RATE("heartRate", R.string.today_section_heart_rate),
    RECOVERY_VITALS("recoveryVitals", R.string.today_section_recovery_vitals),
    YOUR_CARDS("yourCards", R.string.today_section_your_cards),
    MENSTRUAL_CYCLE("menstrualCycle", R.string.today_section_menstrual_cycle),
    JOURNAL("journal", R.string.today_section_journal, Room.Mind),

    /** Cards hosted from the Trends / Sleep tabs (#today-hosted-cards). Renders the [HostedCardPrefs]
     *  selection in order; empty (and effectively invisible) until the user adds a card in Customise.
     *  Appended LAST so [decodeOrder]'s back-fill lands it predictably for existing saved orders. */
    ADDED_CARDS("addedCards", R.string.today_section_added_cards),

    // Cards every room had in a fixed place before each room could be arranged.
    WEEK("week", R.string.story_title, Room.Now),
    WEEK_GOALS("weekGoals", R.string.goals_title, Room.Now),
    CHECK_IN("checkIn", R.string.ck_section, Room.Now),
    HEARTBEATS("heartbeats", R.string.hb_section, Room.Now),
    MOVE_PLAN("movePlan", R.string.section_move_plan, Room.Move),
    TREND_EFFORT("trendEffort", R.string.trends_effort, Room.Move),
    TRAINING_LOAD("trainingLoad", R.string.section_training_load, Room.Move),
    TREND_HRV("trendHrv", R.string.trends_hrv_full),
    TREND_RESTING_HR("trendRestingHr", R.string.trends_resting_hr_full),
    SOURCES("sources", R.string.section_sources),
    PRACTICE("practice", R.string.section_practice, Room.Mind),
    ZEN("zen", R.string.zen_title, Room.Mind),
    STRESS_TODAY("stressToday", R.string.section_stress_today, Room.Mind),
    TOUCH_TAP("touchTap", R.string.touch_tap, Room.Touch),
    TOUCH_PATTERNS("touchPatterns", R.string.touch_patterns, Room.Touch),
    TOUCH_TIMER("touchTimer", R.string.touch_timer, Room.Touch),
    TOUCH_CUES("touchCues", R.string.touch_cues, Room.Touch),
    TOUCH_WATER("touchWater", R.string.touch_water, Room.Touch),
    TOUCH_HOUR("touchHour", R.string.touch_hour, Room.Touch);

    companion object {
        fun fromRaw(raw: String?): TodaySection? = entries.firstOrNull { it.raw == raw }

        /** The original, hard-coded section order — the default when the layout isn't customised. The
         *  journal widget (#656) is last by default, where it was first added, above the data-sources card. */
        val defaultOrder: List<TodaySection> = listOf(
            WEEK, HERO, MOVE_PLAN, LIVE_SESSION, SYNTHESIS, WEEK_GOALS, CHECK_IN, KEY_METRICS, HEARTBEATS, WORKOUTS, HEART_RATE, RECOVERY_VITALS, YOUR_CARDS,
            MENSTRUAL_CYCLE, PRACTICE, ZEN, STRESS_TODAY, JOURNAL, ADDED_CARDS, TREND_HRV, TREND_RESTING_HR, SOURCES, TREND_EFFORT, TRAINING_LOAD,
            TOUCH_TAP, TOUCH_PATTERNS, TOUCH_TIMER, TOUCH_CUES, TOUCH_WATER, TOUCH_HOUR,
        )

        /** Off until asked for, so every room opens with its few main cards. */
        val defaultHidden: List<TodaySection> = listOf(RECOVERY_VITALS, YOUR_CARDS, TREND_RESTING_HR, SOURCES, TRAINING_LOAD, TOUCH_HOUR)
    }
}

/**
 * Display-only persistence for the Today section order and explicit hidden set. Every known section remains
 * in the order registry, while visibility is stored separately so hiding stays reversible.
 * SharedPreferences isn't reactive, so Today reads this into remembered state and refreshes it after save.
 * Mirrors the Apple-platform TodayLayoutPrefs.
 */
object TodayLayoutPrefs {
    private const val KEY_ORDER = "today.sectionOrder"
    private const val KEY_HIDDEN = "today.hiddenSections"

    /** Every known section in display order (saved order first, then any newly-added section appended). */
    fun order(context: Context): List<TodaySection> =
        decodeOrder(NoopPrefs.of(context).getString(KEY_ORDER, null))

    /** Persist the section order. */
    fun setOrder(context: Context, sections: List<TodaySection>) {
        NoopPrefs.of(context).edit().putString(KEY_ORDER, encode(sections)).apply()
    }

    /** The hidden sections: the user's own choice once made, the short default pages until then. */
    fun hidden(context: Context): List<TodaySection> =
        NoopPrefs.of(context).getString(KEY_HIDDEN, null)?.let(::decodeHidden) ?: TodaySection.defaultHidden

    /** Persist the explicit reversible hidden list. */
    fun setHidden(context: Context, sections: List<TodaySection>) {
        NoopPrefs.of(context).edit().putString(KEY_HIDDEN, encodeHidden(sections)).apply()
    }

    /** Encode an ordered list of sections into the stored comma-joined string. */
    fun encode(sections: List<TodaySection>): String = sections.joinToString(",") { it.raw }

    fun encodeHidden(sections: List<TodaySection>): String = sections.joinToString(",") { it.raw }

    /**
     * Decode the stored string into the FULL ordered section list. An empty/unset string yields the
     * default order. Unknown tokens are ignored, duplicates collapsed, and any known section missing from
     * the saved order is INSERTED at its default-order position relative to the saved sections (before the
     * first saved section of its room that follows it in the default order; appended when none does) — so every
     * section always renders, and one added in a later app version surfaces where users expect it instead
     * of teleporting to the bottom of an existing saved order (the hero joined the set after the first cut).
     */
    fun decodeOrder(raw: String?): List<TodaySection> {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty()) return TodaySection.defaultOrder
        val saved = ArrayList<TodaySection>()
        trimmed.split(",").forEach { token ->
            TodaySection.fromRaw(token.trim())?.let { if (it !in saved) saved.add(it) }
        }
        if (saved.isEmpty()) return TodaySection.defaultOrder
        // Iterate entries (not defaultOrder) so a future enum case accidentally left out of defaultOrder
        // can never be silently hidden; a section without a default index sorts after everything. Twin of
        // the Swift decodeOrder's degraded path; defaultOrder covering every entry is pinned by the tests.
        fun defIdx(s: TodaySection): Int =
            TodaySection.defaultOrder.indexOf(s).let { if (it == -1) TodaySection.defaultOrder.size else it }
        for (missing in TodaySection.entries) {
            if (missing in saved) continue
            // Only cards of the same room count: a rearranged Move page must not lift a new Now card above the circle.
            val insertAt = saved.indexOfFirst { it.room == missing.room && defIdx(it) > defIdx(missing) }
            if (insertAt == -1) saved.add(missing) else saved.add(insertAt, missing)
        }
        return saved
    }

    /**
     * Decode only explicitly hidden sections. Unknown tokens are ignored and duplicates collapsed. Missing
     * entries stay visible, so a section added by a future release automatically surfaces.
     */
    fun decodeHidden(raw: String?): List<TodaySection> {
        val hidden = LinkedHashSet<TodaySection>()
        raw?.split(",")?.forEach { token -> TodaySection.fromRaw(token.trim())?.let(hidden::add) }
        return hidden.toList()
    }

    /** The full saved order filtered by the explicit hidden set. */
    fun visibleOrder(orderRaw: String?, hiddenRaw: String?): List<TodaySection> {
        val hidden = decodeHidden(hiddenRaw).toSet()
        return decodeOrder(orderRaw).filterNot { it in hidden }
    }
}
