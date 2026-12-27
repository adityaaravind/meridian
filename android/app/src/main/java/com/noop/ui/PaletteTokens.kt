package com.noop.ui

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color

// MARK: - PaletteTokens — the per-scheme colour set behind `object Palette`
//
// Compose has no OS-dynamic colour (unlike iOS UIColor(light:dark:)), so the light theme is built
// the same way conceptually: ONE set of colour tokens, swapped wholesale per scheme. `Palette.active`
// is snapshot state, so every `Palette.X` read (in a composable OR a Canvas DrawScope) re-resolves
// automatically when the theme flips — ZERO call-site changes across the ~1,740 references.
//
// Dark values mirror StrandPalette.swift's dark; light values are the approved "Warm Paper" set
// (docs/superpowers/specs/2026-06-16-light-theme-design.md). Names/order match the Swift palette.

data class PaletteTokens(
    val surfaceBase: Color,
    val surfaceRaised: Color,
    val surfaceOverlay: Color,
    val surfaceInset: Color,
    val hairline: Color,
    val hairlineStrong: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textTertiary: Color,
    val glowAmbient: Color,
    val accent: Color,
    val accentHover: Color,
    val accentMuted: Color,
    val focusRing: Color,
    val recovery000: Color,
    val recovery030: Color,
    val recovery055: Color,
    val recovery078: Color,
    val recovery100: Color,
    val strain000: Color,
    val strain033: Color,
    val strain066: Color,
    val strain100: Color,
    val sleepAwake: Color,
    val sleepLight: Color,
    val sleepDeep: Color,
    val sleepREM: Color,
    val zone1: Color,
    val zone2: Color,
    val zone3: Color,
    val zone4: Color,
    val zone5: Color,
    val statusPositive: Color,
    val statusWarning: Color,
    val statusCritical: Color,
    val metricCyan: Color,
    val metricPurple: Color,
    val metricAmber: Color,
    val metricRose: Color,
    val chargeColor: Color,
    val chargeDeep: Color,
    val chargeBright: Color,
    val chargeGlow: Color,
    val effortColor: Color,
    val effortDeep: Color,
    val effortBright: Color,
    val effortGlow: Color,
    val restColor: Color,
    val restDeep: Color,
    val restBright: Color,
    val restGlow: Color,
    val stressColor: Color,
    val stressDeep: Color,
    val stressBright: Color,
    val stressGlow: Color,
    val scenicCenter: Color,
    val scenicEdge: Color,
    val scenicStar: Color,
    val cardFillTop: Color,
    val cardFillBottom: Color,
    val gold: Color,
    val goldLight: Color,
    val goldDeep: Color,
    val goldDeepText: Color,
    val signalYellow: Color,
    val titaniumTop: Color,
    val titaniumMid: Color,
    val titaniumLow: Color,
    val titaniumDeep: Color,
    // The bright gauge-tip / sparkline-head core: white reads as a highlight on dark; on light it
    // would vanish into the white card, so it flips to a deep ink (crisp centre on the coloured bead).
    val tipCore: Color,
    // #1160/#1161: the Liquid hero card surface (Today's Charge/Effort/Rest vessel + every screen's hero).
    // Pinned near-black in DARK; in LIGHT it flips to a frosted white so the hero fits in with the other
    // cards instead of reading as a broken dark block (was a raw literal inlined in 11 screens). heroBorder
    // + heroLabel flip with it so the edge stays subtle and the source-badge text stays readable in both.
    val heroFill: Color,
    val heroBorder: Color,
)

// WHOOP-reset dark palette (gold killed 2026-06-22). Values match StrandPalette.swift's DARK
// Titanium column byte-for-byte: blue-grey canvas, WHOOP red→yellow→green recovery, green Charge,
// blue Effort, slate Rest, amber Stress. NO gold anywhere — accent/gold tokens point to WHOOP blue.
val DarkTokens = PaletteTokens(
    surfaceBase = Color(0xFF000000), surfaceRaised = Color(0xFF17171A), surfaceOverlay = Color(0xFF1A1A1E),
    surfaceInset = Color(0xFF222227), hairline = Color(0xFF26262B), hairlineStrong = Color(0xFF3A3A41),
    textPrimary = Color(0xFFFFFFFF), textSecondary = Color(0xFFC4C4CB), textTertiary = Color(0xFF8E8E97),
    glowAmbient = Color(0xFF26071D),
    accent = Color(0xFFF2F2F5), accentHover = Color(0xFFFFFFFF), accentMuted = Color(0xFF2B2B31), focusRing = Color(0xFFD8F04A),
    recovery000 = Color(0xFFF0564A), recovery030 = Color(0xFFF08A4A), recovery055 = Color(0xFFF3C64E),
    recovery078 = Color(0xFFD8F04A), recovery100 = Color(0xFF7FE8B2),
    strain000 = Color(0xFF9A3A2C), strain033 = Color(0xFFC94735), strain066 = Color(0xFFF0653F), strain100 = Color(0xFFFFA36B),
    sleepAwake = Color(0xFFF2F3FF), sleepLight = Color(0xFF6FB7EA), sleepDeep = Color(0xFF6469E8), sleepREM = Color(0xFF9FDCF2),
    zone1 = Color(0xFF7B80F2), zone2 = Color(0xFF6FB7EA), zone3 = Color(0xFFF3C64E), zone4 = Color(0xFFF08A4A), zone5 = Color(0xFFF0564A),
    statusPositive = Color(0xFFD8F04A), statusWarning = Color(0xFFF08A4A), statusCritical = Color(0xFFF0564A),
    metricCyan = Color(0xFF6FE0A8), metricPurple = Color(0xFFA98CFF), metricAmber = Color(0xFFF08A4A), metricRose = Color(0xFFF0529C),
    chargeColor = Color(0xFFE27BBB), chargeDeep = Color(0xFF8A2F78), chargeBright = Color(0xFFF7B3DA), chargeGlow = Color(0xFFD968A8),
    effortColor = Color(0xFFF0653F), effortDeep = Color(0xFF9A3A2C), effortBright = Color(0xFFFFA36B), effortGlow = Color(0xFFE0532F),
    restColor = Color(0xFF8A8FF5), restDeep = Color(0xFF3A3F9E), restBright = Color(0xFFB4B8FF), restGlow = Color(0xFF4A49A0),
    stressColor = Color(0xFFE06FB0), stressDeep = Color(0xFF86AE9A), stressBright = Color(0xFFF0564A), stressGlow = Color(0xFFDA82BC),
    scenicCenter = Color(0xFF17171A), scenicEdge = Color(0xFF000000), scenicStar = Color(0xFFC4C4CB),
    cardFillTop = Color(0xFF1C1C20), cardFillBottom = Color(0xFF111113),
    gold = Color(0xFFE9E9ED), goldLight = Color(0xFFFFFFFF), goldDeep = Color(0xFFC6C6CC),
    goldDeepText = Color(0xFF000000), signalYellow = Color(0xFFD8F04A),
    titaniumTop = Color(0xFFF4F4F6), titaniumMid = Color(0xFFD2D2D8), titaniumLow = Color(0xFF9C9CA4), titaniumDeep = Color(0xFF6E6E76),
    tipCore = Color(0xFFFFFFFF),
    heroFill = Color(0xCC111113), heroBorder = Color(0x1CFFFFFF),
)

val LightTokens = PaletteTokens(
    surfaceBase = Color(0xFFEAE3D4), surfaceRaised = Color(0xFFFFFFFF), surfaceOverlay = Color(0xFFFFFFFF),
    surfaceInset = Color(0xFFDFD8C8), hairline = Color(0xFFD8D0BD), hairlineStrong = Color(0xFFC7BCA4),
    textPrimary = Color(0xFF1A2230), textSecondary = Color(0xFF4C5564), textTertiary = Color(0xFF7C8696),
    glowAmbient = Color(0xFFF0E4C0),
    // Light chrome accent → brand mint, parity with iOS #1068 (NoopVisualStyle.mint/mintGlow, light side).
    // accentMuted is a pale mint tint (green-shifted analog of the old pale blue 0xFFE4ECF6); note Android's
    // light theme is a WARM paper theme, so this shade may want an on-device tweak. Gold stays in recovery.
    accent = Color(0xFF149A78), accentHover = Color(0xFF38C99E), accentMuted = Color(0xFFDCEDE6), focusRing = Color(0xFF149A78),
    recovery000 = Color(0xFF8F6212), recovery030 = Color(0xFFA87718), recovery055 = Color(0xFFC28E26),
    recovery078 = Color(0xFFD2A23A), recovery100 = Color(0xFFE0B44C),
    strain000 = Color(0xFF7E460E), strain033 = Color(0xFFA4621B), strain066 = Color(0xFFC2792E), strain100 = Color(0xFFD89240),
    sleepAwake = Color(0xFF97A2B2), sleepLight = Color(0xFF3A80D6), sleepDeep = Color(0xFF234F9E), sleepREM = Color(0xFF5790DA),
    zone1 = Color(0xFF3A80D6), zone2 = Color(0xFF2E92B4), zone3 = Color(0xFFC28E26), zone4 = Color(0xFFC2792E), zone5 = Color(0xFFC84E1E),
    statusPositive = Color(0xFFB07D17), statusWarning = Color(0xFFC2792E), statusCritical = Color(0xFFC84E1E),
    metricCyan = Color(0xFF2E92B4), metricPurple = Color(0xFF3A80D6), metricAmber = Color(0xFFC2792E), metricRose = Color(0xFFC84E1E),
    chargeColor = Color(0xFFB88421), chargeDeep = Color(0xFF8F6212), chargeBright = Color(0xFFE0B44C), chargeGlow = Color(0xFFC8902F),
    effortColor = Color(0xFFB26A1C), effortDeep = Color(0xFF7E460E), effortBright = Color(0xFFD89240), effortGlow = Color(0xFFB26A1C),
    restColor = Color(0xFF3A80D6), restDeep = Color(0xFF234F9E), restBright = Color(0xFF5790DA), restGlow = Color(0xFF3A80D6),
    stressColor = Color(0xFFB88421), stressDeep = Color(0xFF3A80D6), stressBright = Color(0xFFC84E1E), stressGlow = Color(0xFFB88421),
    scenicCenter = Color(0xFFFBF6EA), scenicEdge = Color(0xFFEDE6D6), scenicStar = Color(0xFFD8CDB6),
    cardFillTop = Color(0xFFFFFFFF), cardFillBottom = Color(0xFFFAF7F0),
    gold = Color(0xFFDBA52A), goldLight = Color(0xFFECC766), goldDeep = Color(0xFF9A6B12),
    goldDeepText = Color(0xFF3A2708), signalYellow = Color(0xFFE8A800),
    titaniumTop = Color(0xFFDDE1E6), titaniumMid = Color(0xFFBBC2C9), titaniumLow = Color(0xFF98A0A8), titaniumDeep = Color(0xFF6B737B),
    tipCore = Color(0xFF241B06),
    // Frosted WHITE hero in light mode (#1160), subtle dark edge. (Hero text uses the flip-able text*
    // tokens now, so no separate label token is needed.)
    heroFill = Color(0xD9FFFFFF), heroBorder = Color(0x1A000000),
)

/** How a custom background image is scaled to the screen (#custom-background). [storageValue] is
 *  byte-identical to the iOS `BackgroundFillMode` rawValue so the pref reads the same on both
 *  platforms: fill → aspect-crop, fit → aspect-fit, stretch → no-aspect fill, tile → repeat. Labels
 *  are localized at the Settings call site (not in the enum), so no hardcoded UI literal lives here. */
enum class BackgroundFillMode(val storageValue: String) {
    FILL("fill"),
    FIT("fit"),
    STRETCH("stretch"),
    TILE("tile");

    companion object {
        /** Tolerant parse — an unknown/legacy rawValue falls back to [FILL] (the default). */
        fun fromStorage(raw: String?): BackgroundFillMode =
            entries.firstOrNull { it.storageValue == raw } ?: FILL
    }
}

// MARK: - Appearance preference (System / Light / Dark)

enum class AppearanceMode(val storageValue: String, val label: String) {
    SYSTEM("system", "System"),
    LIGHT("light", "Light"),
    DARK("dark", "Dark");

    companion object {
        fun fromStorage(raw: String?): AppearanceMode =
            entries.firstOrNull { it.storageValue == raw } ?: SYSTEM
    }
}

/** Theme preference, persisted in `noop_prefs` and mirrored in snapshot state so the toggle is live.
 *  [load] is called once from MainActivity before first composition (no flash); [set] writes + flips. */
object AppearancePrefs {
    private const val FILE = "noop_prefs"
    private const val KEY = "theme.appearance"

    private fun prefs(ctx: Context): SharedPreferences =
        ctx.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    /** Live appearance mode read by NoopTheme; defaults to Dark until [load] runs. */
    var mode by mutableStateOf(AppearanceMode.DARK)
        private set

    fun load(ctx: Context) {
        mode = AppearanceMode.fromStorage(prefs(ctx).getString(KEY, AppearanceMode.DARK.storageValue))
    }

    fun set(ctx: Context, value: AppearanceMode) {
        mode = value
        prefs(ctx).edit().putString(KEY, value.storageValue).apply()
    }
}
