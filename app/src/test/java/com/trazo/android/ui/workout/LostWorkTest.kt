package com.trazo.android.ui.workout

import com.trazo.android.R
import com.trazo.android.data.model.AlternativeView
import org.junit.Assert.assertEquals
import org.junit.Test

class LostWorkTest {
    private fun alternative(muscles: List<String>?, functions: List<String>?) = AlternativeView(
        "x", "X", "Hinge", listOf("Glutes"), emptyList(), "pattern", "different", muscles, functions
    )

    private fun lost(muscles: List<String>?, functions: List<String>?) =
        lostWork(alternative(muscles, functions), { "muscle $it" }) { "string $it" }

    @Test fun aLostMuscleIsNotRepeatedByItsFunctions() =
        assertEquals(listOf("muscle Hamstrings"), lost(listOf("Hamstrings"), listOf("HamstringHipExtension", "KneeFlexion")))

    @Test fun aLostPartOfAMuscleThatStaysIsNamed() =
        assertEquals(listOf("string ${R.string.muscle_function_lateral_delt}"), lost(emptyList(), listOf("LateralDeltoid")))

    @Test fun anOlderServerOrAnUnknownFunctionShowsNothing() {
        assertEquals(emptyList<String>(), lost(null, null))
        assertEquals(emptyList<String>(), lost(emptyList(), listOf("SomethingNew")))
    }
}
