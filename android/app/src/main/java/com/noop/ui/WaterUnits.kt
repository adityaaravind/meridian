package com.noop.ui

import com.noop.R
import java.util.Locale
import kotlin.math.roundToInt

private const val ML_PER_FL_OZ = 29.5735

/** Millilitres as US fluid ounces, or as they are. Water is always stored in millilitres. */
internal fun waterFromMl(ml: Double, system: UnitSystem): Double = if (system == UnitSystem.IMPERIAL) ml / ML_PER_FL_OZ else ml

internal fun waterToMl(amount: Int, system: UnitSystem): Double = if (system == UnitSystem.IMPERIAL) amount * ML_PER_FL_OZ else amount.toDouble()

/** The bare number for a day's water: litres with one decimal, or whole ounces. */
internal fun waterDayNumber(ml: Double, system: UnitSystem): String =
    if (system == UnitSystem.IMPERIAL) waterFromMl(ml, system).roundToInt().toString() else String.format(Locale.getDefault(), "%.1f", ml / 1000)

/** A day's water with its unit: "2.8 L" or "95 fl oz". */
internal fun waterDay(ml: Double, system: UnitSystem): String =
    uiString(if (system == UnitSystem.IMPERIAL) R.string.water_oz else R.string.plan_litres, waterDayNumber(ml, system))

/** One drink with its unit: "237 ml" or "8 fl oz". */
internal fun waterDrink(ml: Int, system: UnitSystem): String =
    uiString(if (system == UnitSystem.IMPERIAL) R.string.water_oz else R.string.l10n_hydration_screen_totalml_toint_ml_522b262a, waterFromMl(ml.toDouble(), system).roundToInt())
