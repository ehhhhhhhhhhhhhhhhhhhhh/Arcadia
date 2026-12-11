package com.bibliotecayt.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerLogicTest {
    @Test fun bgModesValidateAndDefaultToSmooth() {
        assertEquals(PlayerBg.SMOOTH, PlayerBg.valid("cualquier cosa"))
        assertEquals(PlayerBg.OFF, PlayerBg.valid("off"))
        assertTrue(PlayerBg.usesCover(PlayerBg.SMOOTH) && PlayerBg.usesCover(PlayerBg.INSTANT))
        assertFalse(PlayerBg.usesCover(PlayerBg.STATIC) || PlayerBg.usesCover(PlayerBg.OFF))
        assertTrue(PlayerBg.colored(PlayerBg.STATIC)); assertFalse(PlayerBg.colored(PlayerBg.OFF))
    }

    @Test fun onlySmoothAnimatesAndItRespectsSpeedAndPowerMode() {
        assertEquals(700, PlayerBg.transitionMs(PlayerBg.SMOOTH, 100, false))
        assertEquals(490, PlayerBg.transitionMs(PlayerBg.SMOOTH, 70, false))
        assertEquals(0, PlayerBg.transitionMs(PlayerBg.SMOOTH, 0, false))          // sin animaciones
        assertEquals(280, PlayerBg.transitionMs(PlayerBg.SMOOTH, 100, true))       // ultra rendimiento: más corta
        assertEquals(0, PlayerBg.transitionMs(PlayerBg.INSTANT, 100, false))
        assertEquals(0, PlayerBg.transitionMs(PlayerBg.STATIC, 100, false))
        assertEquals(0, PlayerBg.transitionMs(PlayerBg.OFF, 100, false))
    }

    @Test fun prevRestartsAfterThresholdElseGoesBack() {
        assertEquals(PrevAction.PREVIOUS, prevAction(2_000, 5, true))
        assertEquals(PrevAction.PREVIOUS, prevAction(5_000, 5, true))              // justo en el umbral: anterior
        assertEquals(PrevAction.RESTART, prevAction(5_001, 5, true))
        assertEquals(PrevAction.RESTART, prevAction(60_000, 3, true))
    }

    @Test fun prevWithZeroThresholdAlwaysGoesBack() {
        assertEquals(PrevAction.PREVIOUS, prevAction(90_000, 0, true))
        assertEquals(PrevAction.PREVIOUS, prevAction(0, 0, true))
    }

    @Test fun prevWithoutPreviousSongRestarts() {
        assertEquals(PrevAction.RESTART, prevAction(0, 5, false))
        assertEquals(PrevAction.RESTART, prevAction(90_000, 0, false))
    }

    @Test fun twoQuickPrevTapsGoBackOneSong() {
        // 1.er toque a los 40 s reinicia; el 2.º ocurre cerca del inicio y pasa a la anterior
        assertEquals(PrevAction.RESTART, prevAction(40_000, 5, true))
        assertEquals(PrevAction.PREVIOUS, prevAction(800, 5, true))
    }

    @Test fun playerInfoLineSkipsMissingData() {
        assertEquals("2019 · Rock · Pista 3", playerInfoLine(listOf("year", "genre", "trackNo"), 2019, "Rock", 3))
        assertEquals("Rock · 2019", playerInfoLine(listOf("genre", "year"), 2019, "Rock", 0))
        assertEquals("", playerInfoLine(listOf("year", "genre"), 0, "  ", 0))
        assertEquals("Pista 7", playerInfoLine(listOf("album", "trackNo"), 0, null, 7))
    }

    @Test fun rowFxStates() {
        assertEquals(RowFx.NONE, rowFx(false, true, false, true, false, 70))
        assertEquals(RowFx.NONE, rowFx(true, true, false, false, false, 70))
        assertEquals(RowFx.BARS, rowFx(true, true, false, true, false, 70))
        assertEquals(RowFx.BARS_STILL, rowFx(true, false, false, true, false, 70))
        assertEquals(RowFx.LOADING, rowFx(true, false, true, true, false, 70))
        // sin animaciones o con modo que reduce lo visual: quietas
        assertEquals(RowFx.BARS_STILL, rowFx(true, true, false, true, true, 70))
        assertEquals(RowFx.BARS_STILL, rowFx(true, true, false, true, false, 0))
    }

    @Test fun searchTapModes() {
        assertTrue(tapSingle("single", true))
        assertFalse(tapSingle("list", false))
        assertTrue(tapSingle("inherit", false))
        assertFalse(tapSingle("inherit", true))
        assertFalse(tapSingle("cualquiera", true))
    }

    @Test fun searchWarmRespectsDataRules() {
        assertEquals(1, searchWarmCount(1, true, true, false, false))
        assertEquals(3, searchWarmCount(3, true, true, true, false))
        assertEquals(0, searchWarmCount(3, false, true, false, false))
        assertEquals(0, searchWarmCount(3, true, false, false, false))
        assertEquals(0, searchWarmCount(3, true, true, true, true))
        assertEquals(5, searchWarmCount(99, true, true, false, true))
        assertEquals(0, searchWarmCount(-4, true, true, false, false))
    }
}
