package com.example.deckbridge.ui

import androidx.compose.ui.graphics.luminance
import com.example.deckbridge.ui.studio.MediaIndicator
import org.junit.Assert.*
import org.junit.Test

class MediaIndicatorTest {
    @Test fun unavailableStatusDoesNotImplyStoppedOrUnmuted() {
        assertNull(MediaIndicator.sound(null))
        assertNull(MediaIndicator.playback(null))
        assertNull(MediaIndicator.playback("unknown"))
    }

    @Test fun distinctStatesHaveDistinctIconsAndReadableLabelsOnTheBadge() {
        val states = listOfNotNull(MediaIndicator.sound(true), MediaIndicator.sound(false),
            MediaIndicator.playback("playing"), MediaIndicator.playback("paused"), MediaIndicator.playback("stopped"))
        assertEquals(5, states.map { it.icon.name }.distinct().size)
        assertEquals(5, states.map { it.label }.distinct().size)
        assertEquals(5, states.map { it.tint }.distinct().size)
        for (state in states) {
            val ratio = (state.tint.luminance() + .05f) / (MediaIndicator.background.luminance() + .05f)
            assertTrue("$state: $ratio", ratio >= 4.5f)
        }
    }
}
