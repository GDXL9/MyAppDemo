package com.example.myappdemo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ShiftPaletteTest {

    @Test
    fun parseHexColorAcceptsSixDigitsWithOrWithoutHash() {
        val expected = 0xFF64B5F6.toInt()
        assertEquals(expected, ShiftPalette.parseHexColor("#64B5F6"))
        assertEquals(expected, ShiftPalette.parseHexColor("64b5f6"))
        assertEquals(expected, ShiftPalette.parseHexColor("  #64b5F6  "))
    }

    @Test
    fun parseHexColorRejectsMalformedInput() {
        assertNull(ShiftPalette.parseHexColor(""))
        assertNull(ShiftPalette.parseHexColor("#FFF"))
        assertNull(ShiftPalette.parseHexColor("#12345678"))
        assertNull(ShiftPalette.parseHexColor("#GGGGGG"))
        assertNull(ShiftPalette.parseHexColor("##123456"))
    }

    @Test
    fun toHexColorUsesUppercaseRgbAndDropsAlpha() {
        assertEquals("#64B5F6", ShiftPalette.toHexColor(0xFF64B5F6.toInt()))
        assertEquals("#123456", ShiftPalette.toHexColor(0x00123456))
    }

    @Test
    fun contrastTextColorUsesBlackOnLightAndWhiteOnDark() {
        assertEquals(0xFF000000.toInt(), ShiftPalette.contrastTextColor(0xFFFFFFFF.toInt()))
        assertEquals(0xFFFFFFFF.toInt(), ShiftPalette.contrastTextColor(0xFF000000.toInt()))
        assertEquals(0xFF000000.toInt(), ShiftPalette.contrastTextColor(0xFF64B5F6.toInt()))
    }

    @Test
    fun nextUnusedColorSkipsColorsAlreadyInUse() {
        val used = listOf(
            ShiftPalette.PRESET_COLORS[0],
            ShiftPalette.PRESET_COLORS[1],
            ShiftPalette.PRESET_COLORS[2]
        )
        assertEquals(ShiftPalette.PRESET_COLORS[3], ShiftPalette.nextUnusedColor(used))
    }

    @Test
    fun nextUnusedColorFallsBackToFirstPresetWhenAllAreUsed() {
        assertEquals(
            ShiftPalette.PRESET_COLORS.first(),
            ShiftPalette.nextUnusedColor(ShiftPalette.PRESET_COLORS)
        )
    }

    @Test
    fun presetColorsAreOpaqueAndDistinct() {
        assertEquals(ShiftPalette.PRESET_COLORS.size, ShiftPalette.PRESET_COLORS.toSet().size)
        assertTrue(ShiftPalette.PRESET_COLORS.all { (it ushr 24) == 0xFF })
    }
}
