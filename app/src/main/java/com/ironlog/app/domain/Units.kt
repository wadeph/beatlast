package com.ironlog.app.domain

import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Display unit. All weights are stored canonically in kilograms so switching units
 * never rewrites recorded data.
 */
enum class WeightUnit(val label: String, val kgPerUnit: Double) {
    KG("kg", 1.0),
    LB("lb", 0.45359237);

    companion object {
        fun fromName(value: String?): WeightUnit =
            entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: KG
    }
}

object Units {

    /** Stored kg -> value shown in [unit]. */
    fun toDisplay(kg: Double, unit: WeightUnit): Double = kg / unit.kgPerUnit

    /** Value typed in [unit] -> canonical kg. */
    fun toKg(display: Double, unit: WeightUnit): Double = display * unit.kgPerUnit

    /** Rounds a display value to a sensible precision (0.01) without touching storage. */
    fun roundDisplay(value: Double): Double {
        val scaled = (value * 100.0).roundToInt() / 100.0
        return if (abs(scaled) < 0.005) 0.0 else scaled
    }

    /** "80" / "82.5" / "176.37" — trailing zeros trimmed. */
    fun formatNumber(value: Double): String {
        val rounded = roundDisplay(value)
        return if (rounded == rounded.toLong().toDouble()) {
            rounded.toLong().toString()
        } else {
            String.format(Locale.US, "%.2f", rounded).trimEnd('0').trimEnd('.')
        }
    }

    /** Weight with unit suffix, e.g. "82.5 kg". */
    fun formatWeight(kg: Double, unit: WeightUnit): String =
        "${formatNumber(toDisplay(kg, unit))} ${unit.label}"

    /** Weight without suffix, for dense table cells. */
    fun formatWeightValue(kg: Double, unit: WeightUnit): String =
        formatNumber(toDisplay(kg, unit))

    /** Default plate increment for a unit: 2.5 kg or 5 lb, expressed in kg. */
    fun defaultIncrementKg(unit: WeightUnit): Double = when (unit) {
        WeightUnit.KG -> 2.5
        WeightUnit.LB -> toKg(5.0, WeightUnit.LB)
    }
}
