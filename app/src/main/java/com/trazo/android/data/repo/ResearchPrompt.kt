package com.trazo.android.data.repo

import android.content.Context
import com.trazo.android.data.net.ApiResult
import com.trazo.android.diagnostics.Diagnostics
import kotlinx.coroutines.CancellationException

/** Whether this phone has already put the research question to the account signed in. */
interface ResearchPromptStore {
    fun asked(): Boolean
    fun markAsked()
    fun clear()
}

class SharedPreferencesResearchPromptStore(context: Context) : ResearchPromptStore {
    private val prefs = context.applicationContext.getSharedPreferences("research_prompt", Context.MODE_PRIVATE)
    override fun asked() = prefs.getBoolean(KEY, false)
    override fun markAsked() { prefs.edit().putBoolean(KEY, true).apply() }
    override fun clear() { prefs.edit().clear().apply() }
    private companion object { const val KEY = "asked" }
}

/**
 * The research consent offered right after generating a plan with free Premium, so nobody has to look for the switch in Account.
 * It is asked once, never assumed, and nothing depends on the answer: the plan is already created.
 */
class ResearchPrompt(
    private val freePremium: suspend () -> Boolean,
    private val consent: suspend () -> ApiResult<Boolean>,
    private val save: suspend (Boolean) -> ApiResult<Unit>,
    private val store: ResearchPromptStore
) {
    /** False whenever it cannot be known: a question that is not essential never gets in the way of the new plan. */
    suspend fun shouldAsk(): Boolean = try {
        !store.asked() && freePremium() && (consent() as? ApiResult.Success)?.value == false
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Diagnostics.report(e)
        false
    }

    /** Only the server keeps the consent: the question counts as answered once it has it. */
    suspend fun accept(): ApiResult<Unit> = save(true).also { if (it is ApiResult.Success) store.markAsked() }

    fun decline() = store.markAsked()
}
