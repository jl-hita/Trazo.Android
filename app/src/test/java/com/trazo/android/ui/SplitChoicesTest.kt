package com.trazo.android.ui

import com.trazo.android.data.model.SplitSupport
import com.trazo.android.ui.plan.SplitChoices
import org.junit.Assert.assertEquals
import org.junit.Test

class SplitChoicesTest {
    private val splits = listOf("FullBody", "UpperLower", "PushPullLegs")
    private val support = listOf(
        SplitSupport("FullBody", listOf(2, 3, 4), listOf(2, 3, 4, 5, 6)),
        SplitSupport("UpperLower", listOf(2, 4), listOf(2, 3, 4, 5, 6)),
        SplitSupport("PushPullLegs", listOf(3, 5, 6), listOf(3, 4, 5, 6))
    )

    @Test
    fun onlyTheSplitsThatFitTheDaysAreOffered() {
        assertEquals(listOf("Automatic", "FullBody", "UpperLower"), SplitChoices.offered(splits, support, false, 2))
        assertEquals(listOf("Automatic", "PushPullLegs"), SplitChoices.offered(splits, support, false, 6))
        assertEquals(listOf("Automatic", "FullBody", "UpperLower"), SplitChoices.offered(splits, support, true, 2))
    }

    @Test
    fun anOlderServerOrNoDaysYetKeepTheWholeList() {
        val all = listOf("Automatic") + splits
        assertEquals(all, SplitChoices.offered(splits, null, false, 2))
        assertEquals(all, SplitChoices.offered(splits, support, false, 0))
    }

    @Test
    fun aChoiceThatNoLongerFitsBecomesAutomatic() {
        assertEquals("Automatic", SplitChoices.effective("PushPullLegs", support, false, 2))
        assertEquals("UpperLower", SplitChoices.effective("UpperLower", support, false, 2))
        assertEquals("UpperLower", SplitChoices.effective("UpperLower", null, false, 5))
    }
}
