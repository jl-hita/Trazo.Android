package com.trazo.android.ui.community

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.trazo.android.R
import com.trazo.android.data.community.*
import com.trazo.android.data.net.ApiError
import com.trazo.android.data.net.ApiResult
import com.trazo.android.data.net.ErrorKind
import com.trazo.android.diagnostics.launchGuarded
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** One screen of Community: what the server answered, and the outcome of the last thing the person did. */
data class Loaded<T>(
    val loading: Boolean = true,
    val data: T? = null,
    /** Loading failed. When [data] is still there it is kept on screen. */
    val error: ApiError? = null,
    val busy: Boolean = false,
    val actionError: ApiError? = null
)

abstract class CommunityScreenViewModel<T>(private val fetch: suspend () -> ApiResult<T>) : ViewModel() {
    protected val mutable = MutableStateFlow(Loaded<T>())
    val state: StateFlow<Loaded<T>> = mutable.asStateFlow()

    fun load(): Job {
        mutable.update { it.copy(loading = it.data == null, error = null) }
        return viewModelScope.launchGuarded(R.string.nav_community, onFailure = { mutable.update { it.copy(loading = false) } }) { refresh() }
    }

    protected suspend fun refresh() {
        when (val result = fetch()) {
            is ApiResult.Success -> mutable.update { it.copy(loading = false, data = result.value, error = null) }
            // What the server no longer lets this account see is not kept on screen.
            is ApiResult.Failure -> mutable.update {
                it.copy(loading = false, error = result.error, data = if (result.error.kind == ErrorKind.NotFound) null else it.data)
            }
        }
    }

    /** Runs one action at a time; on success reloads (unless [reload] is false) and then calls [done]. */
    protected fun <R> act(block: suspend () -> ApiResult<R>, reload: Boolean = true, done: (R) -> Unit = {}) {
        if (mutable.value.busy) return
        mutable.update { it.copy(busy = true, actionError = null) }
        viewModelScope.launchGuarded(R.string.nav_community, onFailure = { mutable.update { it.copy(busy = false) } }) {
            when (val result = block()) {
                is ApiResult.Success -> {
                    if (reload) refresh()
                    mutable.update { it.copy(busy = false) }
                    done(result.value)
                }
                is ApiResult.Failure -> mutable.update { it.copy(busy = false, actionError = result.error) }
            }
        }
    }

    fun dismissError() = mutable.update { it.copy(actionError = null) }
}

class CommunityHomeViewModel(private val repository: CommunityRepository, private val invites: PendingGroupInviteStore) :
    CommunityScreenViewModel<CommunityOverview>({ repository.overview() }) {

    private val pending = MutableStateFlow(invites.peek())
    val pendingInvite: StateFlow<String?> = pending.asStateFlow()

    private val everyone = MutableStateFlow<GlobalView?>(null)
    /** The challenges for everyone and the badges. Null until known, and with a server that does not have them yet. */
    val global: StateFlow<GlobalView?> = everyone.asStateFlow()

    fun reload(): Job { pending.value = invites.peek(); loadGlobal(); return load() }

    fun loadGlobal() {
        viewModelScope.launchGuarded(R.string.nav_community) {
            when (val result = repository.global()) {
                is ApiResult.Success -> everyone.value = result.value
                is ApiResult.Failure -> if (result.error.kind == ErrorKind.NotFound) everyone.value = null
            }
        }
    }

    fun joinGlobal(id: String) = act({ repository.joinGlobal(id) }) { loadGlobal() }
    fun leaveGlobal(id: String) = act({ repository.leaveGlobal(id) }) { loadGlobal() }
    fun acceptRules() = act({ repository.accept() }) { loadGlobal() }

    fun kudos(item: Activity) = act({ repository.kudos(item.groupId, item.id, !item.myKudos) }, reload = false) { state ->
        mutable.update { s -> s.copy(data = s.data?.let { o -> o.copy(activity = o.activity.map { if (it.groupId == item.groupId && it.id == item.id) it.with(state) else it }) }) }
    }
}

class CreateGroupViewModel(private val repository: CommunityRepository) : CommunityScreenViewModel<Unit>({ ApiResult.Success(Unit) }) {
    fun create(name: String, description: String, alias: String, share: Boolean, onCreated: (String) -> Unit) =
        act({ repository.createGroup(name.trim(), description.trim(), alias.trim(), share) }, reload = false) { onCreated(it.id) }
}

class JoinGroupViewModel(private val repository: CommunityRepository, private val invites: PendingGroupInviteStore) : ViewModel() {
    data class State(val code: String = "", val preview: InvitePreview? = null, val busy: Boolean = false, val error: ApiError? = null,
        /** The server asks for the age confirmation and the rules before it shows or accepts this invitation. */
        val needsRules: Boolean = false
    )

    private val mutable = MutableStateFlow(State(code = invites.peek().orEmpty()))
    val state: StateFlow<State> = mutable.asStateFlow()

    /** What was being done when the server asked for the rules, done again once they are accepted. */
    private var afterRules: (() -> Unit)? = null

    init { if (mutable.value.code.isNotEmpty()) check() }

    fun setCode(value: String) = mutable.update { State(code = value.take(30)) }

    fun check() = run {
        val code = GroupInviteCodes.normalize(mutable.value.code)
        if (code == null) mutable.update { it.copy(error = ApiError(ErrorKind.NotFound, code = "community_invite_invalid")) }
        else work({ repository.preview(code) }, ::check) { preview -> mutable.update { it.copy(preview = preview) } }
    }

    fun join(alias: String, share: Boolean, onJoined: (String) -> Unit) {
        val code = GroupInviteCodes.normalize(mutable.value.code) ?: return
        work({ repository.join(code, alias.trim(), share) }, { join(alias, share, onJoined) }) { invites.clear(); onJoined(it.id) }
    }

    fun decline(onDone: () -> Unit) {
        val code = GroupInviteCodes.normalize(mutable.value.code) ?: return
        work({ repository.decline(code) }) { invites.clear(); onDone() }
    }

    fun acceptRules() = work({ repository.accept() }) {
        mutable.update { it.copy(needsRules = false) }
        val retry = afterRules
        afterRules = null
        retry?.invoke()
    }

    /** The invitation is kept: asking to see it again brings the question back. */
    fun dismissRules() {
        afterRules = null
        mutable.update { it.copy(needsRules = false, error = null) }
    }

    private fun <R> work(block: suspend () -> ApiResult<R>, retry: (() -> Unit)? = null, done: (R) -> Unit) {
        if (mutable.value.busy) return
        mutable.update { it.copy(busy = true, error = null) }
        viewModelScope.launchGuarded(R.string.nav_community, onFailure = { mutable.update { it.copy(busy = false) } }) {
            when (val result = block()) {
                is ApiResult.Success -> { mutable.update { it.copy(busy = false) }; done(result.value) }
                is ApiResult.Failure -> {
                    // A dead invitation, or one for a group already joined, is not offered again.
                    if (result.error.code == "community_invite_invalid" || result.error.code == "community_already_member") invites.clear()
                    if (result.error.code == "community_rules_required" && retry != null) {
                        afterRules = retry
                        mutable.update { it.copy(busy = false, needsRules = true) }
                    } else mutable.update { it.copy(busy = false, error = result.error) }
                }
            }
        }
    }
}

data class GroupScreen(val group: GroupDetail, val activity: List<Activity>, val nextCursor: String?)

/** The month being looked at. [unavailable]: the server has no history yet, so only the recent activity can be shown. */
data class HistoryState(val month: String? = null, val firstMonth: String? = null, val items: List<Activity> = emptyList(),
    val loading: Boolean = false, val error: ApiError? = null, val unavailable: Boolean = false)

class GroupViewModel(private val repository: CommunityRepository, val groupId: String) : CommunityScreenViewModel<GroupScreen>({
    when (val group = repository.group(groupId)) {
        is ApiResult.Failure -> group
        is ApiResult.Success -> when (val page = repository.activity(groupId, null)) {
            is ApiResult.Failure -> page
            is ApiResult.Success -> ApiResult.Success(GroupScreen(group.value, page.value.items, page.value.nextCursor))
        }
    }
}) {
    private val reportSent = MutableStateFlow(false)
    val reported: StateFlow<Boolean> = reportSent.asStateFlow()
    private val month = MutableStateFlow(HistoryState())
    val history: StateFlow<HistoryState> = month.asStateFlow()
    private var historyJob: Job? = null

    /** Asks for a month (by default, the one on screen or the current one). The last request wins. */
    fun loadHistory(wanted: String? = month.value.month) {
        historyJob?.cancel()
        month.update { it.copy(loading = true, error = null) }
        historyJob = viewModelScope.launchGuarded(R.string.nav_community, onFailure = { month.update { it.copy(loading = false) } }) {
            when (val result = repository.history(groupId, wanted)) {
                is ApiResult.Success -> month.value = HistoryState(result.value.month, result.value.firstMonth, result.value.items)
                is ApiResult.Failure ->
                    // A 404 that does not say the group is gone comes from a server without this route.
                    if (result.error.kind == ErrorKind.NotFound && result.error.code != "community_not_found") month.value = HistoryState(unavailable = true)
                    else month.update { it.copy(loading = false, error = result.error) }
            }
        }
    }

    fun refreshHistory(): Job { loadHistory(); return historyJob!! }

    fun loadMore() {
        val cursor = state.value.data?.nextCursor ?: return
        act({ repository.activity(groupId, cursor) }, reload = false) { page ->
            mutable.update { s -> s.copy(data = s.data?.let { it.copy(activity = it.activity + page.items, nextCursor = page.nextCursor) }) }
        }
    }

    fun kudos(item: Activity) = act({ repository.kudos(groupId, item.id, !item.myKudos) }, reload = false) { result ->
        mutable.update { s -> s.copy(data = s.data?.let { d -> d.copy(activity = d.activity.map { if (it.id == item.id) it.with(result) else it }) }) }
        month.update { m -> m.copy(items = m.items.map { if (it.id == item.id) it.with(result) else it }) }
    }

    fun setSharing(value: Boolean) = act({ repository.setSharing(groupId, value) })
    fun setDetail(value: Boolean) = act({ repository.setDetail(groupId, value) })
    fun setMuted(value: Boolean) = act({ repository.setMuted(groupId, value) })
    fun rename(alias: String) = act({ repository.setAlias(groupId, alias.trim()) })
    fun update(name: String, description: String) = act({ repository.updateGroup(groupId, name.trim(), description.trim()) })
    fun remove(member: Member) = act({ repository.removeMember(groupId, member.memberId) })
    fun makeAdmin(member: Member) = act({ repository.makeAdmin(groupId, member.memberId) })
    fun block(member: Member) = act({ repository.block(groupId, member.memberId) })
    fun report(member: Member?, reason: String) = act({ repository.report(groupId, member?.memberId, reason) }, reload = false) { reportSent.value = true }
    fun reportShown() { reportSent.value = false }
    fun leave(done: () -> Unit) = act({ repository.leave(groupId) }, reload = false) { done() }
    fun delete(done: () -> Unit) = act({ repository.deleteGroup(groupId) }, reload = false) { done() }
    fun createChallenge(kind: String, target: Int) = act({ repository.createChallenge(groupId, kind, target) })
}

class InvitesViewModel(private val repository: CommunityRepository, private val groupId: String) :
    CommunityScreenViewModel<List<Invite>>({ repository.invites(groupId) }) {
    private val latest = MutableStateFlow<CreatedInvite?>(null)
    /** The code exists only here, right after creating it: the server keeps no readable copy. */
    val created: StateFlow<CreatedInvite?> = latest.asStateFlow()

    init { load() }
    fun create() = act({ repository.createInvite(groupId) }) { latest.value = it }
    fun revoke(invite: Invite) = act({ repository.revokeInvite(groupId, invite.id) }) { if (latest.value?.id == invite.id) latest.value = null }
}

class ChallengeViewModel(private val repository: CommunityRepository, private val groupId: String, private val challengeId: String) :
    CommunityScreenViewModel<Challenge>({ repository.challenge(groupId, challengeId) }) {
    init { load() }
    fun delete(done: () -> Unit) = act({ repository.deleteChallenge(groupId, challengeId) }, reload = false) { done() }
}

class CommunitySettingsViewModel(private val repository: CommunityRepository) :
    CommunityScreenViewModel<CommunitySettings>({ repository.settings() }) {
    init { load() }
    fun notifications(kudos: Boolean, members: Boolean, challenges: Boolean) = act({ repository.saveNotifications(kudos, members, challenges) })
    fun setSharing(groupId: String, value: Boolean) = act({ repository.setSharing(groupId, value) })
    fun unblock(block: Block) = act({ repository.unblock(block.id) })
}
