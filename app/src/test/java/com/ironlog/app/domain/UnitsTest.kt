package com.ironlog.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class UnitsTest {

    @Test
    fun `kilograms display unchanged`() {
        assertEquals(80.0, Units.toDisplay(80.0, WeightUnit.KG), 0.0001)
    }

    @Test
    fun `pounds convert from kilograms`() {
        val lb = Units.toDisplay(100.0, WeightUnit.LB)
        assertEquals(220.46, lb, 0.01)
    }

    @Test
    fun `switching unit preserves the recorded weight`() {
        // The stored value must never change when the display unit changes.
        val storedKg = 82.5
        val shownLb = Units.toDisplay(storedKg, WeightUnit.LB)
        val backToKg = Units.toKg(shownLb, WeightUnit.LB)
        assertEquals(storedKg, backToKg, 0.0001)
    }

    @Test
    fun `round trip through pounds stays stable`() {
        val original = 100.0
        val lb = Units.toDisplay(original, WeightUnit.LB)
        val roundTrip = Units.toKg(lb, WeightUnit.LB)
        assertEquals(original, roundTrip, 0.0001)
    }

    @Test
    fun `formatting trims trailing zeros`() {
        assertEquals("80", Units.formatNumber(80.0))
        assertEquals("82.5", Units.formatNumber(82.5))
        assertEquals("176.37", Units.formatNumber(176.3699))
    }

    @Test
    fun `formatting includes unit label`() {
        assertEquals("80 kg", Units.formatWeight(80.0, WeightUnit.KG))
        assertTrue(Units.formatWeight(80.0, WeightUnit.LB).endsWith("lb"))
    }

    @Test
    fun `default increment is 2_5 kg or 5 lb`() {
        assertEquals(2.5, Units.defaultIncrementKg(WeightUnit.KG), 0.0001)
        assertEquals(Units.toKg(5.0, WeightUnit.LB), Units.defaultIncrementKg(WeightUnit.LB), 0.0001)
    }

    @Test
    fun `zero formats as zero`() {
        assertEquals("0", Units.formatNumber(0.0))
        assertEquals(0.0, Units.roundDisplay(-0.001), 0.0001)
    }
}
