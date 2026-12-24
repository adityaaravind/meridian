package com.noop.ui

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FluidColorTest {
    /** The colours go round without a jump, however long somebody stays. */
    @Test
    fun theColoursGoRound() {
        assertArrayEquals(fluidColor(0f), fluidColor(1f), 1e-4f)
        assertArrayEquals(fluidColor(0.25f), fluidColor(-0.75f), 1e-4f)
        for (i in 0..700) {
            val a = fluidColor(i / 700f); val b = fluidColor((i + 1) / 700f)
            assertTrue((0..2).all { kotlin.math.abs(a[it] - b[it]) < 0.01f && a[it] in 0f..0.17f })
        }
        assertEquals(0.94f * 0.94f * 0.16f, fluidColor(0f)[0], 1e-3f)
    }
}
