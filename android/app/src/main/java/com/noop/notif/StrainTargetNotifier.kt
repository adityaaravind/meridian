package com.noop.notif

import android.content.Context
import com.noop.R
import com.noop.ui.NoopPrefs
import com.noop.ui.uiString

// MARK: - Target-strain notification (#593)
//
// A single opt-in, default-OFF celebratory nudge: once per day, when the day's Effort (strain) reaches the
// LOW end of today's recovery-derived OPTIMAL strain band (the #43 coupled read), post a "reached your
// optimal strain" notification.
//
// CLEAN-ROOM: this reimplements the BEHAVIOUR only. The copy is NOOP's own — NOT WHOOP's decompiled
// strings — and the target is NOOP's own recovery→strain band (#43), not a value read off another app.
//
// The gate runs on the 0-21 coupled axis: the day's stored Effort (0-100) is converted with the shipped
// UnitFormatter.effortValue(_, WHOOP) at the call site, and the target is the optimal band's `low` (already
// 0-21). It is NOT "the instant" you cross the target — day strain is a per-analytics-pass rollup, so it
// fires on the first pass at/after the crossing. Once-per-day dedupe via a persisted day flag, the same
// crossing-dedupe idiom as ScheduledReportPolicy / BatteryAlertPolicy. Default OFF like every automation.

/** Pure, JVM-testable policy + copy for the target-strain notification — no Android types, so the decision
 *  logic is pinned by StrainTargetPolicyTest independently of the notification plumbing. */
object StrainTargetPolicy {

    /** Fire at most once per day: only when enabled, BOTH the day strain and the target are known, the day
     *  strain has reached the target, and we haven't already posted for [today]. [dayStrain] and [target]
     *  must be on the SAME axis (the 0-21 coupled axis, per the call site). A null [target] means recovery
     *  is unknown (calibrating / unscored) ⇒ no target ⇒ never fires (never guess a target). */
    fun shouldNotify(
        enabled: Boolean,
        dayStrain: Double?,
        target: Double?,
        lastNotifiedDay: String?,
        today: String,
    ): Boolean = enabled &&
        dayStrain != null && target != null &&
        dayStrain >= target &&
        lastNotifiedDay != today
}

object StrainTargetNotifier {
    // #297: distinct id so this never silently replaces another notifier's (4208 morning, 4209 workout).
    private const val STRAIN_TARGET_NOTIF_ID = 4210

    /**
     * Post the optimal-strain nudge if enabled and not already posted [day]. [dayStrain21]/[target21] are
     * on the 0-21 coupled axis (the caller converts the stored 0-100 Effort via UnitFormatter and reads the
     * target off the #43 optimal band). No-op on every path that fails the policy, so the caller can fire it
     * freely each time the days collector republishes.
     */
    fun onStrainTarget(context: Context, day: String, dayStrain21: Double?, target21: Int?) {
        if (!StrainTargetPolicy.shouldNotify(
                enabled = NoopPrefs.strainTargetEnabled(context),
                dayStrain = dayStrain21,
                target = target21?.toDouble(),
                lastNotifiedDay = NoopPrefs.reportStrainTargetDay(context),
                today = day,
            )
        ) return
        // Marked only when it was posted, so a day with notifications off still gets its note once they are on.
        if (Say.post(context, STRAIN_TARGET_NOTIF_ID, uiString(R.string.say_effort_title), uiString(R.string.say_effort_body))) NoopPrefs.setReportStrainTargetDay(context, day)
    }
}
