package com.trazo.android.ui

import com.trazo.android.data.local.ThemeChoice
import com.trazo.android.data.local.ThemeSettings
import com.trazo.android.data.local.ThemeStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeChoiceTest {
    private class MemoryStore(var saved: String? = null) : ThemeStore {
        override fun choice() = ThemeChoice.normalize(saved)
        override fun save(choice: String) { saved = choice }
    }

    @Test fun `the app is dark until the person chooses otherwise`() {
        assertEquals(ThemeChoice.DARK, ThemeSettings(MemoryStore()).choice.value)
        assertEquals(ThemeChoice.DARK, ThemeChoice.normalize("sepia"))
        assertTrue(ThemeChoice.isDark(ThemeChoice.normalize(null), systemDark = false))
    }

    @Test fun `only automatic follows the system`() {
        for (system in listOf(true, false)) {
            assertTrue(ThemeChoice.isDark(ThemeChoice.DARK, system))
            assertFalse(ThemeChoice.isDark(ThemeChoice.LIGHT, system))
            assertEquals(system, ThemeChoice.isDark(ThemeChoice.AUTO, system))
        }
    }

    @Test fun `a choice is applied at once and remembered`() {
        val store = MemoryStore()
        val settings = ThemeSettings(store)
        settings.choose(ThemeChoice.LIGHT)
        assertEquals(ThemeChoice.LIGHT, settings.choice.value)
        assertEquals(ThemeChoice.LIGHT, ThemeSettings(store).choice.value)
    }
}
