package com.trazo.android.data.community

import android.content.Context
import com.trazo.android.data.net.ApiResult
import com.trazo.android.data.net.apiCall
import com.trazo.android.data.net.apiCallWithBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path
import retrofit2.http.Query

// Contracts of TRAZO Community (backend: /api/v1/community). The app only shows what the server decided: who may see what, progress and
// results are never computed here, and nothing of other people is stored on the phone.

data class CommunityOverview(
    val enabled: Boolean = false, val accepted: Boolean = false, val suspended: Boolean = false, val maxGroups: Int = 0,
    val groups: List<GroupSummary> = emptyList(), val challenges: List<Challenge> = emptyList(),
    val activity: List<Activity> = emptyList(), val contribution: Contribution = Contribution()
)

data class Contribution(val daysThisMonth: Int = 0, val activeChallenges: Int = 0)

data class GroupSummary(
    val id: String = "", val name: String = "", val description: String? = null, val role: String = "",
    val memberCount: Int = 0, val sharing: Boolean = false
)

data class GroupDetail(
    val id: String = "", val name: String = "", val description: String? = null, val maxMembers: Int = 0, val me: Me = Me(),
    val members: List<Member> = emptyList(), val challenges: List<Challenge> = emptyList(), val templates: List<ChallengeTemplate> = emptyList()
)

data class Me(val memberId: String = "", val alias: String = "", val role: String = "", val sharing: Boolean = false, val muted: Boolean = false,
    /** Whether the muscles and exercises are shown too. Null: the server does not offer it yet. */
    val detail: Boolean? = null
) {
    val isAdmin: Boolean get() = role == ROLE_ADMIN
}

data class Member(val memberId: String = "", val alias: String = "", val role: String = "", val isMe: Boolean = false, val blocked: Boolean = false)

data class ChallengeTemplate(val kind: String = "", val targets: List<Int> = emptyList())

data class Challenge(
    val id: String = "", val groupId: String = "", val groupName: String = "", val kind: String = "", val target: Int = 0,
    val progress: Int = 0, val goal: Int = 0, val status: String = "", val month: String = "", val endsOn: String = "",
    val memberCapDays: Int = 0, val participants: List<String> = emptyList(), val sharingMembers: Int = 0, val myDays: Int = 0,
    val sharing: Boolean = false
) {
    val fraction: Float get() = if (goal <= 0) 0f else (progress.toFloat() / goal).coerceIn(0f, 1f)
}

data class Activity(
    val id: String = "", val type: String = "", val groupId: String = "", val groupName: String = "", val memberId: String? = null,
    val alias: String? = null, val date: String = "", val value: Int? = null, val challengeKind: String? = null, val mine: Boolean = false,
    val kudos: Int = 0, val kudosBy: List<String> = emptyList(), val myKudos: Boolean = false, val canKudos: Boolean = false,
    /** Only for a member who chose to show what they trained. */
    val workout: WorkoutDetail? = null
)

/** Muscle codes and exercise names, already in the viewer's language. There is no weight, repetition or set here. */
data class WorkoutDetail(
    val primaryMuscles: List<String> = emptyList(), val secondaryMuscles: List<String> = emptyList(), val exercises: List<String> = emptyList()
)

data class ActivityPage(val items: List<Activity> = emptyList(), val nextCursor: String? = null)
/** A challenge for everyone, as this account sees it. [level] is how many of the targets it has reached. */
data class GlobalChallenge(val id: String = "", val title: String = "", val text: String = "", val icon: String = "", val color: String = "",
    val metric: String = "", val minPerWeek: Int = 1, val startsOn: String = "", val endsOn: String = "", val targets: List<Int> = emptyList(),
    val status: String = "", val joined: Boolean = false, val progress: Int = 0, val level: Int = 0) {
    /** The target being worked towards; the last one once all are reached. */
    val nextTarget: Int get() = targets.getOrNull(level) ?: targets.lastOrNull() ?: 0
}
data class Badge(val id: String = "", val title: String = "", val text: String = "", val icon: String = "", val color: String = "",
    val level: Int = 1, val levels: Int = 1, val achievedAt: String = "")
data class GlobalView(val challenges: List<GlobalChallenge> = emptyList(), val badges: List<Badge> = emptyList())
/** A whole month of a group's activity ("yyyy-MM"), and the first month there is anything to see. */
data class ActivityMonth(val month: String = "", val firstMonth: String = "", val items: List<Activity> = emptyList())
data class Kudos(val kudos: Int = 0, val kudosBy: List<String> = emptyList(), val myKudos: Boolean = false)

fun Activity.with(state: Kudos) = copy(kudos = state.kudos, kudosBy = state.kudosBy, myKudos = state.myKudos)

data class CreatedInvite(val id: String = "", val code: String = "", val expiresAt: String = "")
data class Invite(val id: String = "", val createdAt: String = "", val expiresAt: String = "", val status: String = "")
data class InvitePreview(val groupName: String = "", val memberCount: Int = 0, val maxMembers: Int = 0)
data class Block(val id: String = "", val label: String = "")

data class CommunitySettings(
    val accepted: Boolean = false, val notifyKudos: Boolean = true, val notifyMembers: Boolean = true, val notifyChallenges: Boolean = true,
    val groups: List<GroupSummary> = emptyList(), val blocks: List<Block> = emptyList()
)

data class Created(val id: String = "")

data class AcceptRulesRequest(val ageConfirmed: Boolean, val rulesAccepted: Boolean)
data class NotificationsRequest(val kudos: Boolean, val members: Boolean, val challenges: Boolean)
data class GroupRequest(val name: String, val description: String?, val alias: String? = null, val share: Boolean = false)
data class MeRequest(val alias: String? = null, val sharing: Boolean? = null, val muted: Boolean? = null, val detail: Boolean? = null)
data class CodeRequest(val code: String)
data class JoinRequest(val code: String, val alias: String, val share: Boolean)
data class ReportRequest(val memberId: String?, val reason: String)
data class ChallengeRequest(val kind: String, val target: Int)

const val ROLE_ADMIN = "admin"
val REPORT_REASONS = listOf("offensive_name", "harassment", "spam", "impersonation", "other")

private const val ROOT = "api/v1/community"

interface CommunityApi {
    @GET(ROOT) suspend fun overview(): Response<CommunityOverview>
    @POST("$ROOT/accept") suspend fun accept(@Body request: AcceptRulesRequest): Response<Unit>
    @GET("$ROOT/settings") suspend fun settings(): Response<CommunitySettings>
    @PUT("$ROOT/settings") suspend fun saveNotifications(@Body request: NotificationsRequest): Response<Unit>
    @POST("$ROOT/groups") suspend fun createGroup(@Body request: GroupRequest): Response<Created>
    @GET("$ROOT/groups/{group}") suspend fun group(@Path("group") group: String): Response<GroupDetail>
    @PUT("$ROOT/groups/{group}") suspend fun updateGroup(@Path("group") group: String, @Body request: GroupRequest): Response<Unit>
    @DELETE("$ROOT/groups/{group}") suspend fun deleteGroup(@Path("group") group: String): Response<Unit>
    @PUT("$ROOT/groups/{group}/me") suspend fun updateMe(@Path("group") group: String, @Body request: MeRequest): Response<Unit>
    @DELETE("$ROOT/groups/{group}/me") suspend fun leave(@Path("group") group: String): Response<Unit>
    @DELETE("$ROOT/groups/{group}/members/{member}") suspend fun removeMember(@Path("group") group: String, @Path("member") member: String): Response<Unit>
    @POST("$ROOT/groups/{group}/members/{member}/admin") suspend fun makeAdmin(@Path("group") group: String, @Path("member") member: String): Response<Unit>
    @POST("$ROOT/groups/{group}/members/{member}/block") suspend fun block(@Path("group") group: String, @Path("member") member: String): Response<Unit>
    @DELETE("$ROOT/blocks/{block}") suspend fun unblock(@Path("block") block: String): Response<Unit>
    @POST("$ROOT/groups/{group}/reports") suspend fun report(@Path("group") group: String, @Body request: ReportRequest): Response<Unit>
    @GET("$ROOT/groups/{group}/activity") suspend fun activity(@Path("group") group: String, @Query("cursor") cursor: String?): Response<ActivityPage>
    @GET("$ROOT/global") suspend fun global(): Response<GlobalView>
    @POST("$ROOT/global/{challenge}/me") suspend fun joinGlobal(@Path("challenge") challenge: String): Response<Unit>
    @DELETE("$ROOT/global/{challenge}/me") suspend fun leaveGlobal(@Path("challenge") challenge: String): Response<Unit>
    @GET("$ROOT/groups/{group}/history") suspend fun history(@Path("group") group: String, @Query("month") month: String?): Response<ActivityMonth>
    @PUT("$ROOT/groups/{group}/activity/{activity}/kudos") suspend fun giveKudos(@Path("group") group: String, @Path("activity") activity: String): Response<Kudos>
    @DELETE("$ROOT/groups/{group}/activity/{activity}/kudos") suspend fun takeKudos(@Path("group") group: String, @Path("activity") activity: String): Response<Kudos>
    @GET("$ROOT/groups/{group}/invites") suspend fun invites(@Path("group") group: String): Response<List<Invite>>
    @POST("$ROOT/groups/{group}/invites") suspend fun createInvite(@Path("group") group: String): Response<CreatedInvite>
    @DELETE("$ROOT/groups/{group}/invites/{invite}") suspend fun revokeInvite(@Path("group") group: String, @Path("invite") invite: String): Response<Unit>
    @POST("$ROOT/invites/preview") suspend fun preview(@Body request: CodeRequest): Response<InvitePreview>
    @POST("$ROOT/invites/accept") suspend fun acceptInvite(@Body request: JoinRequest): Response<Created>
    @POST("$ROOT/invites/decline") suspend fun declineInvite(@Body request: CodeRequest): Response<Unit>
    @GET("$ROOT/groups/{group}/challenges/{challenge}") suspend fun challenge(@Path("group") group: String, @Path("challenge") challenge: String): Response<Challenge>
    @POST("$ROOT/groups/{group}/challenges") suspend fun createChallenge(@Path("group") group: String, @Body request: ChallengeRequest): Response<Created>
    @DELETE("$ROOT/groups/{group}/challenges/{challenge}") suspend fun deleteChallenge(@Path("group") group: String, @Path("challenge") challenge: String): Response<Unit>
}

class CommunityRepository(private val api: CommunityApi) {
    suspend fun overview() = apiCallWithBody("GET /api/v1/community") { api.overview() }
    suspend fun accept(): ApiResult<Unit> = apiCall { api.accept(AcceptRulesRequest(ageConfirmed = true, rulesAccepted = true)) }
    suspend fun settings() = apiCallWithBody("GET /api/v1/community/settings") { api.settings() }
    suspend fun saveNotifications(kudos: Boolean, members: Boolean, challenges: Boolean) = apiCall { api.saveNotifications(NotificationsRequest(kudos, members, challenges)) }
    suspend fun createGroup(name: String, description: String, alias: String, share: Boolean) =
        apiCallWithBody("POST /api/v1/community/groups") { api.createGroup(GroupRequest(name, description.ifBlank { null }, alias, share)) }
    suspend fun group(group: String) = apiCallWithBody("GET /api/v1/community/group") { api.group(group) }
    suspend fun updateGroup(group: String, name: String, description: String) = apiCall { api.updateGroup(group, GroupRequest(name, description.ifBlank { null })) }
    suspend fun deleteGroup(group: String) = apiCall { api.deleteGroup(group) }
    suspend fun setSharing(group: String, sharing: Boolean) = apiCall { api.updateMe(group, MeRequest(sharing = sharing)) }
    suspend fun setDetail(group: String, detail: Boolean) = apiCall { api.updateMe(group, MeRequest(detail = detail)) }
    suspend fun setMuted(group: String, muted: Boolean) = apiCall { api.updateMe(group, MeRequest(muted = muted)) }
    suspend fun setAlias(group: String, alias: String) = apiCall { api.updateMe(group, MeRequest(alias = alias)) }
    suspend fun leave(group: String) = apiCall { api.leave(group) }
    suspend fun removeMember(group: String, member: String) = apiCall { api.removeMember(group, member) }
    suspend fun makeAdmin(group: String, member: String) = apiCall { api.makeAdmin(group, member) }
    suspend fun block(group: String, member: String) = apiCall { api.block(group, member) }
    suspend fun unblock(block: String) = apiCall { api.unblock(block) }
    suspend fun report(group: String, member: String?, reason: String) = apiCall { api.report(group, ReportRequest(member, reason)) }
    suspend fun activity(group: String, cursor: String?) = apiCallWithBody("GET /api/v1/community/activity") { api.activity(group, cursor) }
    suspend fun global() = apiCallWithBody("GET /api/v1/community/global") { api.global() }
    suspend fun joinGlobal(challenge: String) = apiCall { api.joinGlobal(challenge) }
    suspend fun leaveGlobal(challenge: String) = apiCall { api.leaveGlobal(challenge) }
    suspend fun history(group: String, month: String?) = apiCallWithBody("GET /api/v1/community/history") { api.history(group, month) }
    suspend fun kudos(group: String, activity: String, give: Boolean) =
        apiCallWithBody("kudos /api/v1/community") { if (give) api.giveKudos(group, activity) else api.takeKudos(group, activity) }
    suspend fun invites(group: String) = apiCallWithBody("GET /api/v1/community/invites") { api.invites(group) }
    suspend fun createInvite(group: String) = apiCallWithBody("POST /api/v1/community/invites") { api.createInvite(group) }
    suspend fun revokeInvite(group: String, invite: String) = apiCall { api.revokeInvite(group, invite) }
    suspend fun preview(code: String) = apiCallWithBody("POST /api/v1/community/invites/preview") { api.preview(CodeRequest(code)) }
    suspend fun join(code: String, alias: String, share: Boolean) =
        apiCallWithBody("POST /api/v1/community/invites/accept") { api.acceptInvite(JoinRequest(code, alias, share)) }
    suspend fun decline(code: String) = apiCall { api.declineInvite(CodeRequest(code)) }
    suspend fun challenge(group: String, challenge: String) = apiCallWithBody("GET /api/v1/community/challenge") { api.challenge(group, challenge) }
    suspend fun createChallenge(group: String, kind: String, target: Int) = apiCall { api.createChallenge(group, ChallengeRequest(kind, target)) }
    suspend fun deleteChallenge(group: String, challenge: String) = apiCall { api.deleteChallenge(group, challenge) }
}

/** The group invitation code of a link: `https://host/invite/group/CODE`. The server decides whether it is valid. */
object GroupInviteCodes {
    const val LENGTH = 10
    private const val ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZ23456789"

    fun normalize(raw: String?): String? {
        if (raw.isNullOrBlank() || raw.length > 30) return null
        val code = raw.filter { it != ' ' && it != '-' }.uppercase()
        return code.takeIf { it.length == LENGTH && it.all { c -> c in ALPHABET } }
    }

    /** Exactly `invite/group/CODE`, so it never clashes with the two-segment referral links. */
    fun fromPath(segments: List<String>?): String? =
        if (segments != null && segments.size == 3 && segments[0] == "invite" && segments[1] == "group") normalize(segments[2]) else null

    fun link(host: String, code: String) = "https://$host/invite/group/$code"
}

/** An invitation opened from a link and not yet answered (the person may still have to sign in). The latest link wins. */
interface PendingGroupInviteStore {
    fun peek(): String?
    fun save(code: String)
    fun clear()
}

class SharedPreferencesPendingGroupInviteStore(context: Context) : PendingGroupInviteStore {
    private val prefs = context.applicationContext.getSharedPreferences("community", Context.MODE_PRIVATE)
    override fun peek(): String? = GroupInviteCodes.normalize(prefs.getString("invite", null))
    override fun save(code: String) { GroupInviteCodes.normalize(code)?.let { prefs.edit().putString("invite", it).apply() } }
    override fun clear() { prefs.edit().remove("invite").apply() }
}
