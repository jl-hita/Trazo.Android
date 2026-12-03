package com.trazo.android.ui

import com.trazo.android.ui.onboarding.GoalHelp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class GoalHelpTest {
    @Test fun `every goal of the API has its own explanation`() {
        val texts = listOf("GeneralFitness", "Hypertrophy", "Strength").map { GoalHelp.textFor(it).also(::assertNotNull) }
        assertEquals(3, texts.toSet().size)
    }

    @Test fun `an unknown goal is left out`() = assertNull(GoalHelp.textFor("Endurance"))
}
