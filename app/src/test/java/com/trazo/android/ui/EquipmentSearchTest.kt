package com.trazo.android.ui

import com.trazo.android.data.model.ProgramView
import com.trazo.android.ui.onboarding.filterEquipment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EquipmentSearchTest {
    private val names = mapOf("dumbbell" to "Mancuernas", "bench" to "Banco", "cable" to "Polea", "pec-deck" to "Contractora (pec deck)", "step" to "Cajón")
    private fun find(query: String) = filterEquipment(names.keys.toList(), query) { names.getValue(it) }

    @Test
    fun `finds by the name shown whatever the capitals and accents`() {
        assertEquals(listOf("step"), find("cajon"))
        assertEquals(listOf("pec-deck"), find("PEC "))
        assertEquals(listOf("dumbbell"), find("manc"))
    }

    @Test
    fun `a blank query shows everything and an unknown one nothing`() {
        assertEquals(names.keys.toList(), find("  "))
        assertEquals(emptyList<String>(), find("zzz"))
    }

    @Test
    fun `an older server says nothing about longer sessions`() {
        val program = com.google.gson.Gson().fromJson(
            """{"id":"a","name":"n","description":"d","minimumExperience":"Beginner","sessionsPerWeek":3,"schedulingMode":"Calendar","split":"Automatic","sessionMinutes":45,"totalWeeks":8}""",
            ProgramView::class.java)
        assertNull(program.sessionsMayExceedMaximum)
    }
}
