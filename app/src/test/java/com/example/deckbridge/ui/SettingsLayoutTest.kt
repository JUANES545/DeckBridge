package com.example.deckbridge.ui

import com.example.deckbridge.ui.settings.SettingsLayout
import com.example.deckbridge.ui.settings.validPort
import com.example.deckbridge.domain.model.PhysicalKeyboardConnectionState
import com.example.deckbridge.domain.model.PhysicalKeyboardStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsLayoutTest {
    @Test
    fun disconnectStopsKeepAliveWithoutChangingThePreference() {
        val keyboard = PhysicalKeyboardStatus(PhysicalKeyboardConnectionState.CONNECTED, "Deck", "")
        assertEquals(false, keyboard.needsKeepAlive(false))
        assertEquals(true, keyboard.needsKeepAlive(true))
        assertEquals(false, keyboard.copy(state = PhysicalKeyboardConnectionState.DISCONNECTED).needsKeepAlive(true))
        assertEquals(false, keyboard.copy(state = PhysicalKeyboardConnectionState.CONNECTING).needsKeepAlive(true))
    }

    @Test
    fun twoColumnsRequireSpaceForBothFormsAtTheCurrentTextScale() {
        assertEquals(1, SettingsLayout(411f, 1f).columns)
        assertEquals(1, SettingsLayout(683f, 1f).columns)
        assertEquals(2, SettingsLayout(684f, 1f).columns)
        assertEquals(2, SettingsLayout(914f, 1f).columns)
        assertEquals(1, SettingsLayout(914f, 2f).columns)
        assertEquals(1, SettingsLayout(1600f, 2f).columns)
    }

    @Test
    fun fiveCollapsedRowsLeaveSpaceForAppBarAndSystemInsetsOnSamsung() {
        val layout = SettingsLayout(914f, 1f)
        val rows = 10 / layout.columns
        val required = rows * layout.minHeight + (rows + 1) * layout.gap
        assertTrue(layout.minHeight >= 48)
        assertTrue(required <= 411 - 64 - 24 - 24)
    }

    @Test
    fun invalidPortsAreNotSilentlyClampedOrTruncated() {
        listOf("", "0", "65536", "187660", "18a766").forEach { assertNull(validPort(it)) }
        assertEquals(1, validPort("1"))
        assertEquals(18766, validPort("18766"))
        assertEquals(65535, validPort("65535"))
    }
}
