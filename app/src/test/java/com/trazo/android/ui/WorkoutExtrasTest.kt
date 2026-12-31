package com.trazo.android.ui

import com.trazo.android.ui.workout.Plates
import com.trazo.android.ui.workout.WarmupLoads
import org.junit.Assert.*
import org.junit.Test

class WorkoutExtrasTest {
    @Test fun `plates on each side make the weight or the nearest below`() {
        assertEquals(listOf(25.0, 5.0, 1.25), Plates.of(82.5, 20.0).perSide)
        assertEquals(82.5, Plates.of(82.5, 20.0).total, 0.001)
        assertEquals(80.0, Plates.of(81.0, 20.0).total, 0.001)
        assertTrue(Plates.of(15.0, 20.0).perSide.isEmpty())
    }

    @Test fun `warm-up loads stay below the working weight`() {
        assertEquals(listOf(40.0 to 8, 55.0 to 5), WarmupLoads.of(80.0, 2))
        assertTrue(WarmupLoads.of(5.0, 2).isEmpty())
        assertTrue(WarmupLoads.of(100.0, 3).all { it.first < 100.0 })
    }
}
