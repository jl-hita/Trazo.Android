package com.trazo.android.data.repo

import com.trazo.android.data.api.PlansApi
import com.trazo.android.data.local.PendingLog
import com.trazo.android.data.local.PendingLogQueue
import com.trazo.android.data.local.PlanCache
import com.trazo.android.data.model.*
import com.trazo.android.data.net.ApiError
import com.trazo.android.data.net.ApiResult
import com.trazo.android.data.net.ErrorKind
import com.trazo.android.data.net.apiCall
import com.trazo.android.data.sync.SyncScheduler
import com.trazo.android.diagnostics.Diagnostics
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** A value and whether it came from the local copy because the server could not answer. */
data class Fetched<T>(val value: T, val fromCache: Boolean = false)

sealed interface LogOutcome {
    /** The server stored the log; [result] holds the updated session and the adaptation report. */
    data class Sent(val result: LogResult) : LogOutcome

    /** No connection: the log is saved locally and will be sent when possible. */
    data object Queued : LogOutcome

    data class Rejected(val error: ApiError) : LogOutcome
}

class PlanRepository(
    private val api: PlansApi,
    private val cache: PlanCache,
    private val queue: PendingLogQueue,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val clearDrafts: () -> Unit = {},
    private val sync: SyncScheduler = SyncScheduler.None,
    /** Puts the sets of a rejected log back in the workout screen, so it can be corrected. */
    private val restoreDraft: (PendingLog) -> Unit = {},
    /** Puts the sets of an undone log back in the workout screen. */
    private val restoreSets: (SessionView, LogView) -> Unit = { _, _ -> },
    private val deleteDraft: (String) -> Unit = {},
    private val forgetDraftHealthData: () -> Unit = {},
    /** The sessions with a workout begun and not finished. */
    private val startedDrafts: () -> List<String> = { emptyList() },
    /**
     * Runs before anything that may carry health data is sent: a consent given without a connection must reach the server first,
     * or the server leaves that data out.
     */
    private val beforeHealthData: suspend () -> Unit = {},
    /** Keeps a manual plan written without a connection until it can be sent. */
    private val pendingPlanStore: com.trazo.android.data.local.PendingPlanStore? = null,
    /** The time zone of the device now; a workout is dated in the zone it ended in, not in the one it is sent from. */
    private val zone: () -> String = { java.time.ZoneId.systemDefault().id }
) {
    /** Cache and queue are JSON files: reading or writing them must never happen on the main thread. */
    private suspend fun <T> disk(block: () -> T): T = withContext(io) { block() }

    private val _week = MutableStateFlow<WeekView?>(null)

    /** The current week as last seen, shared by the plan, session and workout screens. */
    val week: StateFlow<WeekView?> = _week.asStateFlow()

    private val _pending = MutableStateFlow(0)
    val pendingCount: StateFlow<Int> = _pending.asStateFlow()

    private val _queued = MutableStateFlow<Set<String>>(emptySet())

    /** The sessions whose log waits on the phone to be sent: done for the user, still pending for the server. */
    val queuedSessions: StateFlow<Set<String>> = _queued.asStateFlow()

    private val _rejected = MutableStateFlow<List<PendingLog>>(emptyList())

    private val _delivered = MutableStateFlow(0)

    /** Grows every time queued workouts stop waiting (sent or refused), so a screen showing the plan knows it is out of date. */
    val delivered: StateFlow<Int> = _delivered.asStateFlow()

    /** Logs the server refused. They stay on the phone until the user sends them again, corrects them or deletes them. */
    val rejected: StateFlow<List<PendingLog>> = _rejected.asStateFlow()

    /** One delivery at a time: the queue, and a log being sent from the workout screen. */
    private val flushLock = Mutex()

    private suspend fun publishQueue() {
        val entries = disk { queue.all() }
        publish(entries)
    }

    /** After the consent for health data is withdrawn: what is still queued loses it, and the cached copies (injured areas) are dropped. */
    suspend fun forgetHealthData() {
        disk {
            queue.all().forEach { queue.replace(it.withoutHealthData()) }
            forgetDraftHealthData()
            cache.clear()
        }
        publishQueue()
    }

    private fun publish(entries: List<PendingLog>) {
        _pending.value = entries.count { !it.isRejected }
        _queued.value = entries.filterNot { it.isRejected }.map { it.sessionId }.toSet()
        _rejected.value = entries.filter { it.isRejected }
    }

    /**
     * Counts the logs an earlier run left in the queue (app killed, no connection) and hands them to the background sync.
     * Called at start-up off the main thread: the queue is encrypted, so reading it touches the Keystore.
     */
    suspend fun resumePendingSync() {
        publishQueue()
        if (_pending.value > 0) sync.schedule()
    }

    suspend fun options(): ApiResult<PlanOptions> = apiCall { api.options() }

    suspend fun previewPlan(request: PlanProfileRequest): ApiResult<PlanPreview> {
        beforeHealthData()
        return apiCall { api.preview(request) }
    }

    suspend fun createPlan(request: PlanProfileRequest): ApiResult<PlanView> {
        beforeHealthData()
        val result = apiCall { api.create(request) }
        if (result is ApiResult.Success) { _week.value = null; disk { cache.clear(); cache.savePlan(result.value) } }
        return result
    }

    /** Creates a plan written by the user; free for every account. */
    /** Rewrites the routines of the user's own plan from today on; the cached week is dropped so the next read is fresh. */
    suspend fun updateManualPlan(request: ManualPlanRequest): ApiResult<PlanView> {
        val result = apiCall { api.updateManual(request) }
        if (result is ApiResult.Success) { _week.value = null; disk { cache.clear(); cache.savePlan(result.value) } }
        return result
    }

    /** Rewrites a pending session of a generated plan. It can reach other sessions, so the week is read again. */
    suspend fun editSession(sessionId: String, request: SessionEditRequest): ApiResult<SessionView> {
        val result = apiCall { api.editSession(sessionId, request) }
        if (result is ApiResult.Success) {
            _week.value = null; carried = null; disk { cache.clear() }
            // The current week may not hold it (a later one): the screen it was edited from still has to show it.
            edited = result.value
            currentWeek()
        }
        return result
    }

    /** What a new time per session would change in the weeks not started. Nothing is stored. */
    suspend fun previewSessionMinutes(minutes: Int): ApiResult<SessionMinutesPreview> {
        val started = startedSessionIds()
        return apiCall { api.previewSessionMinutes(SessionMinutesRequest(minutes, startedSessionIds = started)) }
    }

    /**
     * Changes the time per session. From the next block on by default; with [applyToPendingWeeks] also in the weeks written
     * that have not started, so the cached week is dropped and read again.
     */
    suspend fun updateSessionMinutes(minutes: Int, applyToPendingWeeks: Boolean = false): ApiResult<PlanView> {
        val request = if (applyToPendingWeeks) SessionMinutesRequest(minutes, true, startedSessionIds()) else SessionMinutesRequest(minutes)
        val result = apiCall { api.sessionMinutes(request) }
        if (result is ApiResult.Success) {
            if (applyToPendingWeeks) { _week.value = null; carried = null; disk { cache.clear() } }
            disk { cache.savePlan(result.value) }
        }
        return result
    }

    /** A workout begun on this phone, or finished and not sent yet, has already started its week. */
    private suspend fun startedSessionIds(): List<String> = disk { (startedDrafts() + queue.all().map { it.sessionId }).distinct() }

    suspend fun previewTrainingDays(days: List<String>, split: String?): ApiResult<TrainingDaysPreview> =
        apiCall { api.previewTrainingDays(TrainingDaysRequest(days, split)) }

    /** Changes the training days and split from next week on. */
    suspend fun updateTrainingDays(days: List<String>, split: String): ApiResult<PlanView> {
        val result = apiCall { api.updateTrainingDays(TrainingDaysRequest(days, split)) }
        if (result is ApiResult.Success) disk { cache.savePlan(result.value) }
        return result
    }

    /** Forgets the lasting changes: blocks generated from now on are the plan's own proposal again. */
    suspend fun clearAdjustments(): ApiResult<Unit> = apiCall { api.clearAdjustments() }

    suspend fun programs(): ApiResult<List<ProgramView>> = apiCall { api.programs() }

    suspend fun programSheet(id: String, request: PlanProfileRequest): ApiResult<ProgramSheetView> = apiCall { api.programSheet(id, request) }

    suspend fun createProgramPlan(id: String, request: PlanProfileRequest): ApiResult<PlanView> {
        beforeHealthData()
        val result = apiCall { api.createProgram(id, request) }
        if (result is ApiResult.Success) { _week.value = null; disk { cache.clear(); cache.savePlan(result.value) } }
        return result
    }

    suspend fun createManualPlan(request: ManualPlanRequest): ApiResult<PlanView> {
        val result = apiCall { api.createManual(request) }
        if (result is ApiResult.Success) { _week.value = null; disk { cache.clear(); cache.savePlan(result.value) } }
        return result
    }

    private val _pendingPlan = MutableStateFlow<PendingManualPlan?>(null)

    /** The manual plan waiting on the phone, if any. */
    val pendingPlan: StateFlow<PendingManualPlan?> = _pendingPlan.asStateFlow()

    private val planLock = Mutex()

    /** Saves a manual plan that could not be sent; false when there is nowhere to save it. */
    suspend fun keepManualPlan(request: ManualPlanRequest, now: Long = System.currentTimeMillis()): Boolean {
        val store = pendingPlanStore ?: return false
        val plan = PendingManualPlan(request, now)
        planLock.withLock { disk { store.save(plan) }; _pendingPlan.value = plan }
        return true
    }

    /**
     * Sends the waiting plan. Without a connection it stays; if the server refuses it, it stays marked with the reason until the
     * user retries or discards it. An answer lost on the way is recognised by finding that same manual plan already active.
     */
    suspend fun sendPendingPlan(retryRejected: Boolean = false) = planLock.withLock {
        val store = pendingPlanStore ?: return@withLock
        val pending = disk { store.read() }
        _pendingPlan.value = pending
        if (pending == null || (pending.rejected && !retryRejected)) return@withLock
        val result = apiCall { api.createManual(pending.request) }
        var sent = result is ApiResult.Success
        if (result is ApiResult.Success) {
            _week.value = null; disk { cache.clear(); cache.savePlan(result.value) }
        } else if (result is ApiResult.Failure) {
            if (result.error.retryable || result.error.kind == ErrorKind.Unauthorized) return@withLock
            if (result.error.code == ACTIVE_PLAN_EXISTS) {
                val active = (apiCall { api.current() } as? ApiResult.Success)?.value
                sent = active?.origin == "Manual" && active.macrocycle?.name == pending.request.name
            }
            if (!sent) {
                val refused = pending.copy(rejected = true, error = result.error.serverMessage)
                disk { store.save(refused) }
                _pendingPlan.value = refused
                return@withLock
            }
        }
        disk { store.delete() }
        _pendingPlan.value = null
    }

    suspend fun discardPendingPlan() = planLock.withLock {
        disk { pendingPlanStore?.delete() }
        _pendingPlan.value = null
    }

    suspend fun painHolds(): ApiResult<List<PainHoldView>> = apiCall { api.painHolds() }

    /** The person confirms that one pain is gone. The week is read again: what it held may go up now. */
    suspend fun resolvePainHold(holdId: String): ApiResult<Unit> {
        val result = apiCall { api.resolvePainHold(holdId) }
        if (result is ApiResult.Success) currentWeek()
        return result
    }

    suspend fun currentPlan(): ApiResult<Fetched<PlanView>> {
        val result = apiCall { api.current() }
        return when {
            result is ApiResult.Success -> { disk { cache.savePlan(result.value) }; ApiResult.Success(Fetched(result.value)) }
            result is ApiResult.Failure && result.error.retryable -> disk { cache.plan() }?.let { ApiResult.Success(Fetched(it, true)) } ?: result
            result is ApiResult.Failure -> { if (result.error.code == NO_ACTIVE_PLAN) disk { cache.clear() }; result }
            else -> result as ApiResult.Failure
        }
    }

    suspend fun currentWeek(): ApiResult<Fetched<WeekView>> {
        sendPendingPlan()
        flushPending()
        val result = apiCall { api.week() }
        return when (result) {
            is ApiResult.Success -> { disk { cache.saveWeek(result.value) }; _week.value = result.value; ApiResult.Success(Fetched(result.value)) }
            is ApiResult.Failure -> {
                if (result.error.retryable) {
                    val cached = _week.value ?: disk { cache.week() }
                    if (cached != null) { _week.value = cached; return ApiResult.Success(Fetched(cached, true)) }
                }
                if (result.error.code == NO_ACTIVE_PLAN) { _week.value = null; disk { cache.clear() } }
                result
            }
        }
    }

    suspend fun load(): ApiResult<PlanLoadView> = apiCall { api.load() }

    suspend fun block(): ApiResult<BlockView> = apiCall { api.block() }

    suspend fun loadRecommendations(): ApiResult<com.trazo.android.data.model.LoadRecommendationsView> =
        apiCall { api.loadRecommendations() }

    /**
     * Saves an accepted load. It is never queued: without an answer nothing is taken as done. With one, the copies of the sessions
     * are read again; a workout not yet sent keeps what was written in it.
     */
    suspend fun acceptLoad(
        id: String, request: com.trazo.android.data.model.AcceptLoadRequest
    ): ApiResult<com.trazo.android.data.model.LoadAcceptedView> {
        val result = apiCall { api.acceptLoad(id, request) }
        if (result is ApiResult.Success) {
            _week.value = null; carried = null; disk { cache.clear() }
            // The current week may not hold the session (a later one): the screen still has to show it.
            edited = result.value.session
            currentWeek()
        }
        return result
    }

    suspend fun dismissLoad(id: String, request: com.trazo.android.data.model.DismissLoadRequest): ApiResult<Unit> =
        apiCall { api.dismissLoad(id, request) }

    /**
     * The session to do next, decided by the backend (program order, whatever its date), with its position and recovery advice.
     * When the server cannot answer, the last one seen is given without the advice, which would be stale by then.
     */
    suspend fun next(): ApiResult<NextSessionView> {
        val result = apiCall { api.next() }
        if (result is ApiResult.Success) {
            carried = result.value.session
            disk { cache.saveNext(result.value) }
            return result
        }
        if (result !is ApiResult.Failure || !result.error.retryable) return result
        val saved = disk { cache.next() } ?: return result
        val session = saved.session?.takeIf { it.id !in _queued.value } ?: return result
        carried = session
        return ApiResult.Success(
            saved.copy(availability = null, availabilityLocked = false, overdue = emptyList(), reentry = null, reschedule = null, adjustment = null)
        )
    }

    /** The session [id] from what the phone holds, for a screen opened again without the plan having been loaded. */
    suspend fun recall(id: String): SessionView? {
        session(id)?.let { return it }
        val week = disk { cache.week() }
        if (week != null && _week.value == null) _week.value = week
        session(id)?.let { return it }
        return disk { cache.next() }?.session?.takeIf { it.id == id }?.also { carried = it }
    }

    /**
     * The next session as last seen. In a calendar plan it can be one of an earlier week (a late workout still to log), which the
     * current week does not hold, so the session and workout screens can still open it.
     */
    private var carried: SessionView? = null

    /** The last session edited, as the server answered it. */
    private var edited: SessionView? = null
    suspend fun progress(): ApiResult<ProgressView> = apiCall { api.progress() }

    /** The blocks of the active plan, asked against done; it fails without a plan. */
    suspend fun blockSummaries(): ApiResult<BlockSummaries> = apiCall { api.blockSummaries() }

    suspend fun recommendations(): ApiResult<Recommendations> = apiCall { api.recommendations() }

    suspend fun history(take: Int = 30): ApiResult<List<HistoryItem>> = apiCall { api.history(take) }

    /** What the engine adjusted in the plan and why, newest first. */
    suspend fun adaptations(wholePlan: Boolean = false, take: Int = 50): ApiResult<AdaptationHistoryView> =
        apiCall { api.adaptations(take, if (wholePlan) "plan" else "block") }

    /** The latest manual-review request of the active plan; success with null when none was made yet. */
    suspend fun reviewRequest(messages: Boolean = false): ApiResult<ReviewRequestView?> {
        val result = apiCall { api.reviewRequest(messages) }
        return when {
            result is ApiResult.Success -> ApiResult.Success(result.value)
            result is ApiResult.Failure && result.error.code == "no_review_request" -> ApiResult.Success(null)
            else -> result as ApiResult.Failure
        }
    }

    suspend fun requestReview(note: String?): ApiResult<ReviewRequestView> =
        apiCall { api.requestReview(ReviewRequestBody(note?.trim()?.takeIf { it.isNotEmpty() })) }

    /** [clientRequestId] must be the same on every attempt to send one message: the server then stores it once. */
    suspend fun sendReviewMessage(body: String, clientRequestId: String): ApiResult<ReviewRequestView> =
        apiCall { api.sendReviewMessage(ReviewMessageBody(body.trim(), clientRequestId)) }

    /** Replaces the muscle priorities; they shape the blocks generated from now on, so the cached plan is refreshed and the week is kept. */
    suspend fun updateMusclePriorities(priorities: Map<String, String>): ApiResult<PlanView> {
        val result = apiCall { api.updateMusclePriorities(UpdateMusclePrioritiesRequest(priorities)) }
        if (result is ApiResult.Success) disk { cache.savePlan(result.value) }
        return result
    }

    /** Replaces the injured areas; the backend swaps what they rule out in the pending sessions, so the cached week is dropped and the plan refreshed. */
    suspend fun updateLimitations(areas: List<String>): ApiResult<PlanView> {
        beforeHealthData()
        val result = apiCall { api.updateLimitations(UpdateLimitationsRequest(areas)) }
        if (result is ApiResult.Success) { _week.value = null; disk { cache.clear(); cache.savePlan(result.value) } }
        return result
    }

    /** Moves the pending program of a calendar plan to the current week; the cached week is dropped so the next read is fresh. */
    suspend fun reschedule(): ApiResult<RescheduleResult> {
        val result = apiCall { api.reschedule() }
        if (result is ApiResult.Success) { _week.value = null; disk { cache.clear() } }
        return result
    }

    /** Omits a pending session on purpose; the cached week is dropped so the next read shows it resolved. */
    suspend fun skip(sessionId: String, reason: String): ApiResult<SkipResult> {
        beforeHealthData()
        val result = apiCall { api.skip(sessionId, SkipSessionRequest(reason)) }
        if (result is ApiResult.Success) { _week.value = null; disk { cache.clear() } }
        return result
    }

    suspend fun archive(planId: String? = null, reason: ArchiveReason? = null): ApiResult<Unit> {
        val result = apiCall { api.archive(ArchivePlanRequest(reason?.code, planId)) }
        if (result is ApiResult.Success) { _week.value = null; disk { cache.clear() } }
        return result
    }

    suspend fun alternatives(sessionId: String, exerciseId: String): ApiResult<AlternativesResult> =
        apiCall { api.alternatives(sessionId, exerciseId) }

    /** The stored reasons behind an exercise of a generated plan. Read only: it changes nothing and is never rebuilt on the phone. */
    suspend fun explanation(sessionId: String, exerciseId: String): ApiResult<com.trazo.android.data.model.ExplanationResult> =
        apiCall { api.explanation(sessionId, exerciseId) }

    suspend fun addExercise(sessionId: String, exerciseId: String): ApiResult<SessionView> {
        val result = apiCall { api.addExercise(sessionId, AddExerciseRequest(exerciseId)) }
        if (result is ApiResult.Success) replaceSession(result.value)
        return result
    }

    suspend fun swap(sessionId: String, exerciseId: String, replacementId: String, remainingBlock: Boolean): ApiResult<SessionView> {
        val result = apiCall { api.swap(sessionId, exerciseId, SwapRequest(replacementId, remainingBlock)) }
        if (result is ApiResult.Success) {
            replaceSession(result.value)
            // The answer holds only this session; the others the change reached are read again so the saved week does not keep the old exercise.
            if (remainingBlock) currentWeek()
        }
        return result
    }

    /**
     * Deletes the last registered workout so it can be corrected. What was recorded is left as the draft of the session, and the
     * saved copies are dropped: the server also takes back the changes that log made to later sessions.
     */
    suspend fun undoLog(session: SessionView): ApiResult<SessionView> {
        val result = apiCall { api.undoLog(session.id) }
        if (result is ApiResult.Success) {
            disk {
                session.log?.let { restoreSets(result.value, it) }
                cache.clear()
            }
            _week.value = null
            carried = result.value
            currentWeek()
        }
        return result
    }

    /**
     * Sends the finished workout. The log is saved in the local queue BEFORE it is sent and leaves it only when the server
     * answers for good, so a process killed (or a screen closed) in the middle of the request loses nothing. On a connection
     * failure or a server error it stays queued for [flushPending]; other rejections are returned to the user.
     */
    suspend fun submitLog(sessionId: String, request: LogSessionRequest, now: Long = System.currentTimeMillis()): LogOutcome {
        // The moment of the workout and the identity of the request are fixed HERE, once: the first attempt, every retry and a
        // later send from the queue carry the same values, so a log delivered late is still dated when the workout happened.
        val entry = PendingLog(sessionId, stamp(sessionId, request, now), now, timeZoneId = zone())
        // A phone that cannot save it can still send it: the failure is reported and the request goes on.
        try { disk { queue.add(entry) } } catch (e: CancellationException) { throw e } catch (e: Exception) { Diagnostics.report(e) }
        var answered = false
        try {
            return flushLock.withLock {
                beforeHealthData()
                when (val result = apiCall { api.log(sessionId, entry.request, entry.timeZoneId) }) {
                    is ApiResult.Success -> {
                        answered = true
                        disk { queue.remove(entry) }
                        replaceSession(result.value.session)
                        LogOutcome.Sent(result.value)
                    }
                    is ApiResult.Failure -> when {
                        // The server answers a repeated log with success, so the session holds something else: as when it comes from the
                        // queue, the log is kept with the reason until the user retries or deletes it.
                        result.error.code == SESSION_ALREADY_LOGGED -> {
                            answered = true; disk { queue.replace(entry.rejected(result.error)) }; LogOutcome.Rejected(result.error)
                        }
                        // The server rejected it only because another change reached the plan at the same moment and stored nothing: the same log
                        // (same ClientRequestId) will be accepted later. Any other 409 stays a final answer.
                        // A session that expired is no verdict on the log: it waits for the user to sign in again.
                        result.error.retryable || result.error.code == PLAN_MODIFIED_CONCURRENTLY || result.error.kind == ErrorKind.Unauthorized -> {
                            disk { queue.add(entry) }; LogOutcome.Queued
                        }
                        // The user is looking at the error and keeps the draft: nothing to keep in the queue.
                        else -> { answered = true; disk { queue.remove(entry) }; LogOutcome.Rejected(result.error) }
                    }
                }
            }
        } finally {
            withContext(NonCancellable) {
                publishQueue()
                if (!answered && _pending.value > 0) sync.schedule()
            }
        }
    }

    /**
     * Serializes delivery so a foreground refresh and WorkManager cannot submit the same queue entries concurrently.
     * Logs are processed oldest-first: a transient network failure stops the pass (preserving order), while a permanent
     * validation/not-found/conflict response marks the entry as rejected, so it neither blocks the later workouts nor
     * disappears. Returns how many entries stopped waiting (delivered or rejected).
     */
    suspend fun flushPending(): Int = flushLock.withLock {
        var settled = 0
        for (item in disk { queue.all() }.filterNot { it.isRejected }.sortedBy { it.createdAtMillis }) {
            beforeHealthData()
            // Logs queued by an older version have no date: the moment they were queued is when the workout ended.
            val result = apiCall { api.log(item.sessionId, stamp(item.sessionId, item.request, item.createdAtMillis), item.timeZoneId) }
            if (result is ApiResult.Success) {
                replaceSession(result.value.session)
                disk { queue.remove(item) }
                settled++
                continue
            }
            val error = (result as ApiResult.Failure).error
            // Not final: the entry stays, untouched, and is sent again by a later pass.
            // Without a session none of the others can go either: they all wait for the next sign-in.
            if (error.kind == ErrorKind.Network || error.kind == ErrorKind.Unauthorized || error.code == PLAN_MODIFIED_CONCURRENTLY) break
            // Sending the same data again cannot fix these (the server answers a repeated log with success, so
            // "already logged" means the session holds something else): keep it and let the user decide.
            // Without Premium (402) a generated plan takes no logs: the user is told why and can retry after subscribing.
            if (error.kind == ErrorKind.Validation || error.kind == ErrorKind.NotFound || error.kind == ErrorKind.Conflict ||
                error.kind == ErrorKind.SubscriptionRequired
            ) {
                disk {
                    queue.replace(item.rejected(error))
                    try { restoreDraft(item) } catch (e: Exception) { Diagnostics.report(e) }
                }
                settled++
            }
        }
        publishQueue()
        if (settled > 0) _delivered.value += settled
        settled
    }

    /** Sends a rejected log again, for instance after the cause was solved. */
    suspend fun retryRejected(entry: PendingLog): Int {
        flushLock.withLock {
            disk { queue.replace(entry.waiting()) }
            publishQueue()
        }
        sync.schedule()
        return flushPending()
    }

    /** The user gives the log up: it is deleted with the draft made from it. */
    suspend fun discardRejected(entry: PendingLog) = flushLock.withLock {
        disk { queue.remove(entry); deleteDraft(entry.sessionId) }
        publishQueue()
    }

    fun session(id: String): SessionView? =
        _week.value?.sessions?.firstOrNull { it.id == id } ?: carried?.takeIf { it.id == id } ?: edited?.takeIf { it.id == id }

    /** The session ended without the user asking: the copy of the plan goes, the unsent workouts and drafts stay. */
    fun forgetCachedPlan() {
        edited = null
        _week.value = null
        cache.clear()
        sync.cancel()
    }

    /** Wipes every local copy: used on sign-out, account deletion and when someone else signs in. */
    /** The week the phone keeps, if it is still good; never asks the server. */
    suspend fun cachedWeek(): WeekView? = disk { cache.week() }

    fun clearLocal() {
        edited = null
        _week.value = null
        cache.clear()
        queue.clear()
        pendingPlanStore?.clear()
        _pendingPlan.value = null
        sync.cancel()
        clearDrafts()
        publish(emptyList())
    }

    private suspend fun replaceSession(updated: SessionView) {
        if (carried?.id == updated.id) carried = updated
        val current = _week.value ?: return
        val week = current.copy(sessions = current.sessions.map { if (it.id == updated.id) updated else it })
        _week.value = week
        disk { cache.saveWeek(week) }
    }

    companion object {
        /**
         * Gives the request the time of the workout (when it was not chosen) and a request id derived from the session and the
         * moment it was stamped, so stamping the same log again always gives exactly the same values.
         */
        fun stamp(sessionId: String, request: LogSessionRequest, createdAtMillis: Long): LogSessionRequest {
            val performedAt = request.performedAt ?: java.time.Instant.ofEpochMilli(createdAtMillis).toString()
            val requestId = request.clientRequestId
                ?: java.util.UUID.nameUUIDFromBytes("$sessionId|$createdAtMillis".toByteArray()).toString()
            return if (performedAt == request.performedAt && requestId == request.clientRequestId) request
            else request.copy(performedAt = performedAt, clientRequestId = requestId)
        }

        const val NO_ACTIVE_PLAN = "no_active_plan"
        const val ACTIVE_PLAN_EXISTS = "active_plan_exists"
        const val SESSION_ALREADY_LOGGED = "session_already_logged"
        const val PLAN_MODIFIED_CONCURRENTLY = "plan_modified_concurrently"
    }
}
