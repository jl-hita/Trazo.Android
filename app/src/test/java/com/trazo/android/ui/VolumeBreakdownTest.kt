package com.trazo.android.ui

import com.google.gson.Gson
import com.trazo.android.data.model.MuscleVolume
import com.trazo.android.data.model.ProgressView
import com.trazo.android.ui.progress.VolumeBreakdown
import org.junit.Assert.*
import org.junit.Test

/** The split of a muscle's equivalent total into direct and secondary, and the sets that are in neither: arithmetic and honesty. */
class VolumeBreakdownTest {
    private fun vol(total: List<Double>, direct: List<Double>? = null, notEstimated: List<Double>? = null, unknown: List<Double>? = null) =
        MuscleVolume("Chest", total, directSetsByWeek = direct, notEstimatedSetsByWeek = notEstimated, unknownSetsByWeek = unknown)

    @Test fun `direct plus secondary is the total the server reports`() {
        val b = VolumeBreakdown.of(vol(listOf(4.0, 8.5), direct = listOf(3.0, 6.0)))!!
        assertEquals(8.5, b.total, 0.0); assertEquals(6.0, b.direct!!, 0.0); assertEquals(2.5, b.secondary!!, 1e-12)
        assertEquals(b.total, b.direct!! + b.secondary!!, 1e-12)
    }

    @Test fun `only the latest week is read and each list is matched to its own week`() {
        val b = VolumeBreakdown.of(vol(listOf(10.0, 2.0), direct = listOf(9.0, 1.0)))!!
        assertEquals(1.0, b.direct!!, 0.0); assertEquals(1.0, b.secondary!!, 1e-12)
    }

    @Test fun `sets without a magnitude and with unknown participation are neither in the total nor added to it`() {
        val b = VolumeBreakdown.of(vol(listOf(6.0), direct = listOf(4.0), notEstimated = listOf(3.0), unknown = listOf(2.0)))!!
        assertEquals(6.0, b.total, 0.0)
        assertEquals(b.total, b.direct!! + b.secondary!!, 1e-12)
        assertEquals(3.0, b.notEstimated, 0.0); assertEquals(2.0, b.unknown, 0.0)
        assertTrue(b.worthShowing)
    }

    @Test fun `unknown participation is not turned into zero and none reported means none to show`() {
        val none = VolumeBreakdown.of(vol(listOf(5.0)))!!
        assertNull(none.direct); assertNull(none.secondary)
        assertFalse(none.worthShowing)
        val unknownOnly = VolumeBreakdown.of(vol(listOf(0.0), unknown = listOf(4.0)))!!
        assertEquals(4.0, unknownOnly.unknown, 0.0)
        assertEquals(0.0, unknownOnly.total, 0.0)
        assertTrue(unknownOnly.worthShowing)
    }

    @Test fun `a list that does not match the weeks is ignored and nothing is guessed`() {
        val b = VolumeBreakdown.of(vol(listOf(4.0, 5.0), direct = listOf(3.0), notEstimated = listOf(1.0, 1.0, 1.0)))!!
        assertNull(b.direct); assertNull(b.secondary); assertEquals(0.0, b.notEstimated, 0.0)
    }

    @Test fun `a direct part larger than the total is incoherent and is not shown as a split`() {
        val b = VolumeBreakdown.of(vol(listOf(3.0), direct = listOf(4.0)))!!
        assertNull(b.direct); assertNull(b.secondary)
    }

    @Test fun `no double counting a muscle that is all direct has no secondary part and a rounding speck is not one`() {
        val all = VolumeBreakdown.of(vol(listOf(6.0), direct = listOf(6.0)))!!
        assertEquals(0.0, all.secondary!!, 0.0)
        val speck = VolumeBreakdown.of(vol(listOf(0.3), direct = listOf(0.1 + 0.2)))!!
        assertEquals(0.0, speck.secondary!!, 1e-12)
        assertTrue(speck.secondary!! >= 0.0)
    }

    @Test fun `a muscle without weeks has no breakdown`() {
        assertNull(VolumeBreakdown.of(vol(emptyList())))
    }

    @Test fun `the payload is read with every field and an old payload without the new ones still is`() {
        val full = Gson().fromJson(
            """{"summary":{"totalSessions":1,"sessionsLast30Days":1,"sessionsThisWeek":1,"weeklyGoal":3,"streakWeeks":1,"totalSets":3,"totalVolumeKg":100},
                "weekStarts":["2026-12-14","2026-12-21"],"muscles":[{"muscle":"Chest","setsByWeek":[4.5,6],"directSetsByWeek":[3,4],
                "notEstimatedSetsByWeek":[0,2],"unknownSetsByWeek":null,"somethingNew":1}],"exercises":[]}""", ProgressView::class.java
        ).muscles.single()
        assertEquals(listOf(3.0, 4.0), full.directSetsByWeek); assertEquals(listOf(0.0, 2.0), full.notEstimatedSetsByWeek); assertNull(full.unknownSetsByWeek)
        val old = Gson().fromJson("""{"muscle":"Chest","setsByWeek":[4.5,6]}""", MuscleVolume::class.java)
        assertNull(old.directSetsByWeek); assertNull(old.notEstimatedSetsByWeek)
        assertFalse(VolumeBreakdown.of(old)!!.worthShowing)
    }
}
