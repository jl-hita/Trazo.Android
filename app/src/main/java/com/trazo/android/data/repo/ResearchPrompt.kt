package com.trazo.android.data.repo

import android.content.Context
import com.trazo.android.data.net.ApiResult
import com.trazo.android.data.sync.SyncScheduler
import com.trazo.android.diagnostics.Diagnostics
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** What this phone knows about the research question put to the account signed in. */
interface ResearchPromptStore {
    fun asked(): Boolean
    fun markAsked()
    /** A "yes" given on this phone that the server has not received yet. */
    fun pending(): Boolean
    fun setPending(value: Boolean)
    fun clear()
}

class SharedPreferencesResearchPromptStore(context: Context) : ResearchPromptStore {
    private val prefs = context.applicationContext.getSharedPreferences("research_prompt", Context.MODE_PRIVATE)
    override fun asked() = prefs.getBoolean(KEY, false)
    override fun markAsked() { prefs.edit().putBoolean(KEY, true).apply() }
    override fun pending() = prefs.getBoolean(PENDING, false)
    override fun setPending(value: Boolean) { prefs.edit().putBoolean(PENDING, value).apply() }
    override fun clear() { prefs.edit().clear().apply() }
    private companion object { const val KEY = "asked"; const val PENDING = "pending" }
}

/**
 * The research consent offered right after generating a plan with free Premium, so nobody has to look for the switch in Account.
 * It is asked once, never assumed, and nothing depends on the answer: the plan is already created. The server keeps the consent
 * and nothing counts until it has it; a "yes" it could not receive is retried.
 */
class ResearchPrompt(
    private val freePremium: suspend () -> Boolean,
    private val consent: suspend () -> ApiResult<Boolean>,
    private val save: suspend (Boolean) -> ApiResult<Unit>,
    private val store: ResearchPromptStore,
    /** Delivers a pending "yes" later, without the app being open. */
    private val retry: SyncScheduler = SyncScheduler.None
) {
    /** One change reaches the server at a time, so a late retry never goes over a newer choice. */
    private val sending = Mutex()

    /** False whenever it cannot be known: a question that is not essential never gets in the way of the new plan. */
    suspend fun shouldAsk(): Boolean = try {
        !store.asked() && freePremium() && (consent() as? ApiResult.Success)?.value == false
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Diagnostics.report(e)
        false
    }

    /** The person agreed: it is kept on this phone and sent as soon as the server can be reached. */
    fun accept() {
        store.markAsked()
        store.setPending(true)
        retry.schedule()
    }

    fun decline() = store.markAsked()

    /** An app started with a "yes" still to be sent. */
    fun resume() { if (store.pending()) retry.schedule() }

    /** Sends the pending "yes". True when nothing is left to send. */
    suspend fun sync(): Boolean = sending.withLock {
        if (!store.pending()) return@withLock true
        val sent = save(true) is ApiResult.Success
        if (sent) store.setPending(false)
        sent
    }

    /** The consent as the person left it: a "yes" still on its way counts. */
    suspend fun read(): ApiResult<Boolean> = if (sync()) consent() else ApiResult.Success(true)

    /** A choice made with the switch in Account. It replaces what was pending; a "no" does so even if the server cannot be reached. */
    suspend fun change(wanted: Boolean): ApiResult<Unit> = sending.withLock {
        if (!wanted) store.setPending(false)
        save(wanted).also { if (it is ApiResult.Success) store.setPending(false) }
    }
}
