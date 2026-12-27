package com.trazo.android.ui

import com.google.gson.Gson
import com.trazo.android.R
import com.trazo.android.data.model.AlternativeView
import com.trazo.android.data.model.AlternativesResult
import com.trazo.android.ui.workout.SuitabilityPresentation
import org.junit.Assert.*
import org.junit.Test

/** What the swap popup says about an alternative from the suitability the server derived: four categories, nothing invented. */
class AlternativeSuitabilityTest {
    private fun alt(category: String?, dims: String, extra: String = "") = Gson().fromJson(
        """{"exerciseId":"x","name":"X","movementPattern":"HorizontalPush","primaryMuscles":["Chest"],"requiredEquipment":[],"matchLevel":"pattern",
            "similarity":"similar","lostMuscles":[],"lostFunctions":[],"lessLoadable":false $extra,
            "suitability":{"category":${if (category == null) "null" else "\"$category\""},"dimensions":[$dims]}}""", AlternativeView::class.java
    )

    private fun dim(name: String, state: String, vararg items: String) = """{"dimension":"$name","state":"$state","items":[${items.joinToString(",") { "\"$it\"" }}]}"""
    private val notCompared = listOf(dim("hypertrophyEquivalence", "notCompared"), dim("progressionBeyondLoad", "notCompared"), dim("knownLimitations", "notCompared"))
    private fun dims(vararg d: String) = (d.toList() + notCompared).joinToString(",")

    @Test fun `the four categories keep their own label and are never ordered or scored`() {
        val labels = listOf("matches", "close", "partial", "different").map { SuitabilityPresentation.of(alt(it, dims()))!!.label }
        assertEquals(listOf(R.string.suit_matches, R.string.suit_close, R.string.suit_partial, R.string.suit_different), labels)
        assertEquals(4, labels.toSet().size)
    }

    @Test fun `a category the app does not know falls back to the earlier presentation`() {
        assertNull(SuitabilityPresentation.of(alt("equivalent", dims())))
        assertNull(SuitabilityPresentation.of(alt(null, dims())))
    }

    @Test fun `an older server without suitability keeps the earlier presentation`() {
        val old = Gson().fromJson("""{"exerciseId":"x","name":"X","movementPattern":"p","primaryMuscles":["Chest"],"requiredEquipment":[],"matchLevel":"pattern","similarity":"same"}""", AlternativeView::class.java)
        assertNull(old.suitability)
        assertNull(SuitabilityPresentation.of(old))
        val r = Gson().fromJson("""{"exerciseId":"x","alternatives":[{"exerciseId":"y","name":"Y","movementPattern":"p","primaryMuscles":[],"requiredEquipment":[],"matchLevel":"pattern"}],"message":null}""", AlternativesResult::class.java)
        assertNull(r.alternatives.single().suitability)
    }

    @Test fun `what is not compared is named as not compared and never as kept or lost`() {
        val p = SuitabilityPresentation.of(alt("close", dims(dim("primaryMuscles", "kept"))))!!
        assertEquals(listOf(R.string.suit_dim_growth, R.string.suit_dim_progression, R.string.suit_dim_limitations), p.notCompared)
        val none = SuitabilityPresentation.of(alt("close", dim("primaryMuscles", "kept")))!!
        assertTrue(none.notCompared.isEmpty())
    }

    @Test fun `kept muscles and functions are only claimed when the server says they are kept`() {
        val kept = SuitabilityPresentation.of(alt("matches", dims(dim("primaryMuscles", "kept"), dim("directFunctions", "kept"))))!!
        assertEquals(listOf("Chest"), kept.keepsMuscles); assertTrue(kept.keepsFunctions)
        val lost = SuitabilityPresentation.of(alt("different", dims(dim("primaryMuscles", "lost", "Chest"), dim("directFunctions", "lost", "KneeFlexion"))))!!
        assertTrue(lost.keepsMuscles.isEmpty()); assertFalse(lost.keepsFunctions)
        val unsaid = SuitabilityPresentation.of(alt("close", dims(dim("primaryMuscles", "notCompared"))))!!
        assertTrue(unsaid.keepsMuscles.isEmpty()); assertFalse(unsaid.keepsFunctions)
    }

    @Test fun `a different pattern and a lower load are stated from their dimensions`() {
        val p = SuitabilityPresentation.of(alt("partial", dims(dim("movementPattern", "differs"), dim("loadCapacity", "lower"))))!!
        assertTrue(p.patternDiffers); assertTrue(p.lessLoadable)
        val same = SuitabilityPresentation.of(alt("close", dims(dim("movementPattern", "kept"), dim("loadCapacity", "kept")), ""))!!
        assertFalse(same.patternDiffers); assertFalse(same.lessLoadable)
    }

    @Test fun `no dimension for hypertrophy equivalence is invented and nothing says equivalent`() {
        val p = SuitabilityPresentation.of(alt("matches", dims()))!!
        assertEquals(R.string.suit_hint_matches, p.hint)
        // The only way the app speaks of growth is as something not compared.
        assertTrue(R.string.suit_dim_growth in p.notCompared)
    }

    @Test fun `a different alternative is not presented as invalid`() {
        val p = SuitabilityPresentation.of(alt("different", dims()))!!
        assertEquals(R.string.suit_hint_different, p.hint)
    }
}
