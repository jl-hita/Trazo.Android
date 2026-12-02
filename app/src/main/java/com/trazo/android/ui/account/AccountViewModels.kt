package com.trazo.android.ui.account

import android.app.Activity
import com.trazo.android.data.net.ErrorKind
import com.trazo.android.R
import com.trazo.android.diagnostics.launchGuarded
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.trazo.android.data.model.ReviewMessage
import com.trazo.android.data.model.ReviewRequestView
import com.trazo.android.data.model.SubscriptionStatus
import com.trazo.android.data.net.ApiError
import com.trazo.android.data.net.ApiResult
import com.trazo.android.data.repo.BillingOffer
import com.trazo.android.data.repo.BillingRepository
import com.trazo.android.data.repo.ArchiveQuestion
import com.trazo.android.data.repo.ArchiveReason
import com.trazo.android.data.repo.PlanRepository
import com.trazo.android.data.repo.PurchaseResult
import com.trazo.android.data.repo.SubscriptionRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AccountState(
    val status: SubscriptionStatus? = null,
    val statusError: ApiError? = null,
    val archiving: Boolean = false,
    /** Waiting for the person to say why the plan is archived. */
    val archiveQuestion: ArchiveQuestion? = null,
    val archived: Boolean = false,
    val archiveError: ApiError? = null,
    val pendingLogs: Int = 0,
    /** A manual plan written without a connection and not sent yet: signing out deletes it. */
    val planWaiting: Boolean = false,
    val rejectedLogs: List<com.trazo.android.data.local.PendingLog> = emptyList(),
    val review: ReviewRequestView? = null,
    val requestingReview: Boolean = false,
    val reviewError: ApiError? = null,
    val threadOpen: Boolean = false,
    val thread: List<ReviewMessage> = emptyList(),
    val draft: String = ""
)

/** Account tab: subscription state, archiving the plan, and the number of workouts waiting to be sent. */
class AccountViewModel(
    private val subscription: SubscriptionRepository,
    private val plans: PlanRepository,
    private val archiveQuestion: suspend () -> ArchiveQuestion? = { null }
) : ViewModel() {
    private val _state = MutableStateFlow(AccountState())
    val state: StateFlow<AccountState> = _state.asStateFlow()

    init {
        load()
        viewModelScope.launchGuarded(R.string.feature_account) { plans.pendingPlan.collect { p -> _state.update { it.copy(planWaiting = p != null) } } }
        viewModelScope.launchGuarded(R.string.feature_account) { plans.pendingCount.collect { n -> _state.update { it.copy(pendingLogs = n) } } }
        viewModelScope.launchGuarded(R.string.feature_account) { plans.rejected.collect { logs -> _state.update { it.copy(rejectedLogs = logs) } } }
    }

    fun load() {
        viewModelScope.launchGuarded(R.string.feature_account) {
            when (val r = plans.reviewRequest()) {
                is ApiResult.Success -> _state.update { it.copy(review = r.value) }
                is ApiResult.Failure -> Unit // no plan yet or offline: keep what the section last showed
            }
        }
        viewModelScope.launchGuarded(R.string.feature_account) {
            when (val r = subscription.status()) {
                is ApiResult.Success -> _state.update { it.copy(status = r.value, statusError = null) }
                is ApiResult.Failure -> _state.update { it.copy(statusError = r.error) }
            }
        }
    }

    /** The plan the person asked to archive, so the archive and its reason never reach another one. */
    private var archivedPlanId: String? = null

    /** Asked after the confirmation: archives at once, or asks why first when that applies. */
    fun archivePlan(planId: String? = null) {
        if (_state.value.archiving || _state.value.archiveQuestion != null) return
        archivedPlanId = planId
        _state.update { it.copy(archiving = true, archiveError = null) }
        archiving {
            val question = archiveQuestion()
            if (question == null) archive(null) else _state.update { it.copy(archiving = false, archiveQuestion = question) }
        }
    }

    /** The answer to the question; null is "prefer not to say". */
    fun archiveBecause(reason: ArchiveReason?) {
        if (_state.value.archiveQuestion == null) return
        _state.update { it.copy(archiving = true, archiveQuestion = null) }
        archiving { archive(reason) }
    }

    /** Closing the question leaves the plan as it was. */
    fun cancelArchive() { _state.update { it.copy(archiveQuestion = null) } }

    private fun archiving(block: suspend () -> Unit) {
        viewModelScope.launchGuarded(R.string.feature_account, onFailure = { _state.update { it.copy(archiving = false, archiveError = ApiError(ErrorKind.Unknown)) } }) { block() }
    }

    private suspend fun archive(reason: ArchiveReason?) {
        when (val r = plans.archive(archivedPlanId, reason)) {
            is ApiResult.Success -> _state.update { it.copy(archiving = false, archived = true) }
            is ApiResult.Failure -> _state.update { it.copy(archiving = false, archiveError = r.error) }
        }
    }

    /** Creates the request; the optional note is the first message, and the conversation opens. */
    fun requestReview(note: String?) {
        _state.update { it.copy(requestingReview = true, reviewError = null) }
        viewModelScope.launchGuarded(R.string.feature_account, onFailure = { _state.update { it.copy(requestingReview = false, reviewError = ApiError(ErrorKind.Unknown)) } }) {
            when (val r = plans.requestReview(note)) {
                is ApiResult.Success -> _state.update {
                    it.copy(requestingReview = false, review = r.value, thread = r.value.messages.orEmpty(), threadOpen = true)
                }.also { if (r.value.messages == null) refreshThread() }
                is ApiResult.Failure -> _state.update { it.copy(requestingReview = false, reviewError = r.error) }
            }
        }
    }

    /** Opens the conversation (and marks the team's messages as read). */
    fun openThread() {
        _state.update { it.copy(threadOpen = true, reviewError = null) }
        refreshThread()
    }

    fun closeThread() {
        _state.update { it.copy(threadOpen = false) }
        load()
    }

    fun refreshThread() {
        viewModelScope.launchGuarded(R.string.feature_account) {
            when (val r = plans.reviewRequest(messages = true)) {
                is ApiResult.Success -> _state.update { it.copy(review = r.value, thread = r.value?.messages.orEmpty()) }
                is ApiResult.Failure -> _state.update { it.copy(reviewError = r.error) }
            }
        }
    }

    /** The message being sent and its identity: trying the same text again must not post it twice. */
    private var outgoing: Pair<String, String>? = null

    fun setDraft(text: String) = _state.update { it.copy(draft = text.take(1000)) }

    fun sendMessage() {
        val text = _state.value.draft.trim()
        if (text.isEmpty() || _state.value.requestingReview) return
        _state.update { it.copy(requestingReview = true, reviewError = null) }
        viewModelScope.launchGuarded(R.string.feature_account, onFailure = { _state.update { it.copy(requestingReview = false, reviewError = ApiError(ErrorKind.Unknown)) } }) {
            val message = outgoing?.takeIf { it.first == text } ?: (text to java.util.UUID.randomUUID().toString()).also { outgoing = it }
            when (val r = plans.sendReviewMessage(text, message.second)) {
                is ApiResult.Success -> _state.update {
                    outgoing = null
                    it.copy(requestingReview = false, review = r.value, thread = r.value.messages ?: it.thread, draft = "")
                }.also { if (r.value.messages == null) refreshThread() }
                is ApiResult.Failure -> _state.update { it.copy(requestingReview = false, reviewError = r.error) }
            }
        }
    }

    fun sendPending() { viewModelScope.launchGuarded(R.string.feature_account) { plans.flushPending() } }

    fun retryRejected(log: com.trazo.android.data.local.PendingLog) { viewModelScope.launchGuarded(R.string.feature_account) { plans.retryRejected(log) } }

    fun discardRejected(log: com.trazo.android.data.local.PendingLog) { viewModelScope.launchGuarded(R.string.feature_account) { plans.discardRejected(log) } }

    fun consumeArchived() = _state.update { it.copy(archived = false) }
}

data class PaywallState(
    val loading: Boolean = true,
    val offer: BillingOffer? = null,
    val unavailable: Boolean = false,
    val purchasing: Boolean = false,
    val pending: Boolean = false,
    val error: ApiError? = null,
    val failed: Boolean = false
)

/**
 * The Premium offer. Whether the account has access is always the backend's call; the app only starts the purchase and
 * asks the backend to confirm it.
 */
class PaywallViewModel(
    private val billing: BillingRepository,
    private val userId: String?,
    private val onAccess: (SubscriptionStatus) -> Unit
) : ViewModel() {
    private val _state = MutableStateFlow(PaywallState())
    val state: StateFlow<PaywallState> = _state.asStateFlow()

    init {
        viewModelScope.launchGuarded(R.string.feature_premium) { billing.results.collect(::onResult) }
        viewModelScope.launchGuarded(R.string.feature_premium, onFailure = { _state.update { it.copy(loading = false, unavailable = true) } }) {
            // A purchase made earlier (or on another device) may only need to be linked to the account again.
            billing.restore()?.let { onResult(it) }
            val offer = billing.loadOffer()
            _state.update { it.copy(loading = false, offer = offer, unavailable = offer == null) }
        }
    }

    fun buy(activity: Activity) {
        val id = userId ?: run { _state.update { it.copy(failed = true) }; return }
        _state.update { it.copy(purchasing = true, failed = false, error = null, pending = false) }
        viewModelScope.launchGuarded(R.string.feature_premium, onFailure = { _state.update { it.copy(purchasing = false, failed = true) } }) {
            if (!billing.launch(activity, id)) _state.update { it.copy(purchasing = false, failed = true) }
        }
    }

    fun restore() {
        _state.update { it.copy(purchasing = true, failed = false, error = null) }
        viewModelScope.launchGuarded(R.string.feature_premium, onFailure = { _state.update { it.copy(purchasing = false, failed = true) } }) {
            val result = billing.restore()
            if (result == null) _state.update { it.copy(purchasing = false, failed = true) } else onResult(result)
        }
    }

    private fun onResult(result: PurchaseResult) {
        when (result) {
            is PurchaseResult.Verified -> { _state.update { it.copy(purchasing = false) }; onAccess(result.status) }
            PurchaseResult.Pending -> _state.update { it.copy(purchasing = false, pending = true) }
            PurchaseResult.Canceled -> _state.update { it.copy(purchasing = false) }
            is PurchaseResult.Failed -> _state.update { it.copy(purchasing = false, failed = result.error == null, error = result.error) }
        }
    }

    override fun onCleared() { billing.close() }
}
