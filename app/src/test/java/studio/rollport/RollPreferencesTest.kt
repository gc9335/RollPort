package studio.rollport

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RollPreferencesTest {
    @Test fun existingBehaviorIsKeptUntilUserChoosesOtherwise() {
        val prefs = RollPreferences(emptyMap<String, String>(), { _, _ -> error("unexpected save") }) {
            error("loading preferences must not open a connection")
        }
        assertDefaults(prefs)
        prefs.autoConnect = true
        prefs.defaultFormat = DownloadFormat.JPG
    }

    @Test fun eachPreferenceSurvivesRelaunchIndependently() {
        val saved = mutableMapOf<String, String>()
        val observing = mutableListOf<Boolean>()
        fun open() = RollPreferences(saved, { key, value -> saved[key] = value }) { observing += it }
        open().apply {
            defaultFormat = DownloadFormat.BOTH
            startTab = StartTab.MONTH
            autoConnect = false
            prefetchJpeg = false
            showTimeline = false
            vibrate = false
            reduceMotion = true
            keepAwake = false
        }
        assertEquals(8, saved.size)
        open().apply {
            assertEquals(DownloadFormat.BOTH, defaultFormat)
            assertEquals(StartTab.MONTH, startTab)
            assertFalse(autoConnect)
            assertFalse(prefetchJpeg)
            assertFalse(showTimeline)
            assertFalse(vibrate)
            assertTrue(reduceMotion)
            assertFalse(keepAwake)
            autoConnect = false
            assertEquals(listOf(false), observing)
            autoConnect = true
            startTab = StartTab.ALL
        }
        assertEquals(listOf(false, true), observing)
        assertEquals(StartTab.ALL, open().startTab)
        assertEquals(DownloadFormat.BOTH, open().defaultFormat)
    }

    @Test fun obsoleteValuesCannotTurnOnRawDownloadsOrChangeOtherOptions() {
        val saved = mapOf("format" to "NEF", "start_tab" to "YEAR", "vibrate" to 0, "reduce_motion" to "1")
        val preferences = RollPreferences(saved, { _, _ -> error("unexpected save") }) {}
        assertDefaults(preferences)
    }

    private fun assertDefaults(prefs: RollPreferences) {
        assertEquals(DownloadFormat.JPG, prefs.defaultFormat)
        assertEquals(StartTab.DAY, prefs.startTab)
        assertTrue(prefs.autoConnect)
        assertTrue(prefs.prefetchJpeg)
        assertTrue(prefs.showTimeline)
        assertTrue(prefs.vibrate)
        assertFalse(prefs.reduceMotion)
        assertTrue(prefs.keepAwake)
    }
}
