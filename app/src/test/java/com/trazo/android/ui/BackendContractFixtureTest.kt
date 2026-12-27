package com.trazo.android.ui

import com.google.gson.Gson
import com.trazo.android.R
import com.trazo.android.data.model.AlternativesResult
import com.trazo.android.data.model.ExplanationResult
import com.trazo.android.data.model.ProgressView
import com.trazo.android.ui.plan.ExplanationModel
import com.trazo.android.ui.plan.ExplanationState
import com.trazo.android.ui.progress.VolumeBreakdown
import com.trazo.android.ui.workout.SuitabilityPresentation
import org.junit.Assert.*
import org.junit.Test

/**
 * The app reads the answers the backend really sends. The three files in `src/test/resources/contract` were written by the backend's own test
 * (`AppContractShapeTests`, with `TRAZO_CONTRACT_DUMP` set) from a real plan on the real endpoints; they are copies, so a rename on either side fails here or there.
 */
class BackendContractFixtureTest {
    private fun fixture(name: String) = checkNotNull(javaClass.getResourceAsStream("/contract/$name.json")) { "missing fixture $name" }.bufferedReader().readText()
    private val gson = Gson()

    @Test fun `a real explanation is read as recorded and every fact the server sent is a code the app knows`() {
        val result = gson.fromJson(fixture("explanation"), ExplanationResult::class.java)
        assertEquals("explanation-api/1", result.contract)
        val model = ExplanationModel.of(result, name = { "name:$it" }, muscle = { "m:$it" }, pattern = { "p:$it" }, number = { it.toString() }, humanize = { "h:$it" })
        assertEquals(ExplanationState.Recorded, model.state)
        assertTrue("every code of a real response must have a sentence", model.blocks.flatMap { it.lines }.all { it.known })
        assertTrue(model.summary.isNotEmpty())
        // The server names the criterion with an enum value; the app must word it, never show the raw name.
        val criterion = model.blocks.flatMap { it.lines }.first { it.code == "DECISION.CRITERION" }
        assertTrue(criterion.args.single() is com.trazo.android.ui.plan.ResRef)
    }

    @Test fun `a real answer of alternatives carries a suitability the popup can word`() {
        val result = gson.fromJson(fixture("alternatives"), AlternativesResult::class.java)
        val shown = result.alternatives.mapNotNull { SuitabilityPresentation.of(it) }
        assertEquals(result.alternatives.size, shown.size)
        assertTrue(shown.all { it.label in listOf(R.string.suit_matches, R.string.suit_close, R.string.suit_partial, R.string.suit_different) })
    }

    @Test fun `a real progress answer is read and its volume parts add up`() {
        val progress = gson.fromJson(fixture("progress"), ProgressView::class.java)
        assertTrue(progress.muscles.isNotEmpty())
        progress.muscles.forEach { m ->
            val b = VolumeBreakdown.of(m) ?: return@forEach
            if (b.direct != null && b.secondary != null) assertEquals(b.total, b.direct + b.secondary, 1e-9)
        }
    }
}
