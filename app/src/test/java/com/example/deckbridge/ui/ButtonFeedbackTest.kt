package com.example.deckbridge.ui

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.example.deckbridge.data.preferences.buttonFeedback
import com.example.deckbridge.data.preferences.writeButtonFeedback
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ButtonFeedbackTest {
    @get:Rule val files = TemporaryFolder()

    @Test
    fun aTouchCanActivateOnceAndRapidTapsRemainIndependent() {
        val touch = ButtonTouch()
        repeat(9) {
            touch.begin(true)
            assertTrue(touch.activate(true))
            assertFalse(touch.activate(true))
            touch.end()
        }
    }

    @Test
    fun noPulseAfterCancellationOrWithoutAnEnabledTouch() {
        val touch = ButtonTouch()
        assertFalse(touch.activate(true))
        touch.begin(true)
        touch.end()
        assertFalse(touch.activate(true))
        touch.begin(false)
        assertFalse(touch.activate(true))
        touch.begin(true)
        assertFalse(touch.activate(false))
        assertFalse(touch.activate(true))
    }

    @Test
    fun delayedSingleTapUsesOneLocalReleaseButNotACancelledOrExpiredTouch() {
        val tile = ButtonTouch()
        tile.begin(true)
        tile.releaseForDoubleTap(100, 400)
        assertTrue(tile.activateDeferred(true, 410))
        assertFalse(tile.activateDeferred(true, 411))
        tile.begin(true)
        tile.end()
        assertFalse(tile.activateDeferred(true, 450))
        tile.begin(true)
        tile.releaseForDoubleTap(500, 400)
        assertFalse(tile.activateDeferred(true, 901))
        tile.begin(true)
        tile.releaseForDoubleTap(1000, 400)
        tile.begin(true)
        assertTrue(tile.activateDeferred(true, 1100))
        tile.releaseForDoubleTap(1101, 400)
        assertFalse(tile.activateDeferred(true, 1400))
    }

    @Test
    fun modalPulsesBeforeDismissalAndDoesNotShareTheOpeningTouch() {
        val activity = ButtonTouch()
        val sheet = ButtonTouch()
        val events = mutableListOf<String>()
        val pulse: () -> Unit = { events += "pulse" }
        activity.begin(true)
        activity.click(true, pulse) { events += "open" }
        sheet.begin(true)
        activity.end()
        sheet.click(true, pulse) {
            sheet.end()
            events += "dismiss"
        }
        assertEquals(listOf("pulse", "open", "pulse", "dismiss"), events)
        assertFalse(sheet.activate(true))
    }

    @Test
    fun feedbackIsOptInAndSurvivesReopeningTheStore() = runBlocking {
        val file = files.root.resolve("deck.preferences_pb")
        for (expected in listOf(false, true, false)) {
            val job = Job()
            try {
                val store = PreferenceDataStoreFactory.create(scope = CoroutineScope(Dispatchers.IO + job)) { file }
                assertTrue(store.buttonFeedback().first() == expected)
                store.writeButtonFeedback(!expected)
            } finally {
                job.cancelAndJoin()
            }
        }
    }
}
