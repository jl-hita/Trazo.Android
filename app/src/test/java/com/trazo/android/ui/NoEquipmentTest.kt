package com.trazo.android.ui

import com.trazo.android.ui.onboarding.NO_EQUIPMENT
import com.trazo.android.ui.onboarding.equipmentSent
import org.junit.Assert.assertEquals
import org.junit.Test

class NoEquipmentTest {
    private val offered = listOf("barbell", "dumbbell")

    @Test fun `having nothing is sent although the server does not offer it`() =
        assertEquals(listOf(NO_EQUIPMENT), equipmentSent(offered, setOf(NO_EQUIPMENT)))

    @Test fun `an empty choice stays empty, which means everything`() =
        assertEquals(emptyList<String>(), equipmentSent(offered, emptySet()))

    @Test fun `only what the server offers is sent otherwise`() =
        assertEquals(listOf("dumbbell"), equipmentSent(offered, setOf("dumbbell", "unknown")))
}
