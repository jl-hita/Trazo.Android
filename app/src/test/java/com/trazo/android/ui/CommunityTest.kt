package com.trazo.android.ui

import com.google.gson.Gson
import com.google.gson.JsonObject
import com.trazo.android.R
import com.trazo.android.data.community.*
import com.trazo.android.data.net.ApiError
import com.trazo.android.data.net.ErrorKind
import com.trazo.android.data.net.parseError
import com.trazo.android.data.referral.ReferralCodes
import com.trazo.android.push.PushKinds
import com.trazo.android.ui.community.CommunityHomeViewModel
import com.trazo.android.ui.community.JoinGroupViewModel
import com.trazo.android.ui.community.GroupViewModel
import com.trazo.android.ui.community.meansNoCommunity
import com.trazo.android.ui.nav.Routes
import com.trazo.android.ui.nav.TABS
import com.trazo.android.testing.httpError
import com.trazo.android.testing.problem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import retrofit2.Response
import java.lang.reflect.Proxy

@OptIn(ExperimentalCoroutinesApi::class)
class CommunityTest {
    @Before fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())
    @After fun tearDown() = Dispatchers.resetMain()

    /** Real answers of the backend (captured from its story test). */
    private val fixture: JsonObject = Gson().fromJson(javaClass.getResource("/contract/community.json")!!.readText(), JsonObject::class.java)
    private val overview = Gson().fromJson(fixture["overview"], CommunityOverview::class.java)

    private class Invites(var code: String? = null) : PendingGroupInviteStore {
        override fun peek() = code
        override fun save(code: String) { this.code = code }
        override fun clear() { code = null }
    }

    /** Only the calls a test uses answer; any other fails it. */
    private fun api(vararg answers: Pair<String, () -> Any>): CommunityApi {
        val byName = answers.toMap()
        return Proxy.newProxyInstance(javaClass.classLoader, arrayOf(CommunityApi::class.java)) { _, method, _ ->
            (byName[method.name] ?: error("unexpected ${method.name}")).invoke()
        } as CommunityApi
    }

    @Test fun `Community takes the place of the catalog in the bottom bar`() {
        assertEquals(listOf(Routes.PLAN, Routes.PROGRESS, Routes.COMMUNITY, Routes.ACCOUNT), TABS.map { it.route })
        assertEquals(R.string.nav_community, TABS[2].labelRes)
    }

    @Test fun `the answers of the server are read`() {
        assertTrue(overview.enabled && overview.accepted)
        assertEquals("admin", overview.groups.single().role)
        assertEquals(1, overview.challenges.single().progress)
        val workout = overview.activity.single { it.type == "workout" }
        assertEquals(listOf("Owner"), workout.kudosBy)
        assertTrue(workout.myKudos && workout.canKudos)
        val group = Gson().fromJson(fixture["group"], GroupDetail::class.java)
        assertTrue(group.me.isAdmin)
        assertEquals(2, group.members.size)
        assertTrue(group.templates.isNotEmpty())
        assertEquals(3, Gson().fromJson(fixture["activity"], ActivityPage::class.java).items.size)
    }

    @Test fun `what was trained is read when the server sends it, and absent otherwise`() {
        assertNull(overview.activity.first().workout)
        val item = Gson().fromJson(
            """{"id":"w","type":"workout","workout":{"primaryMuscles":["Chest"],"secondaryMuscles":["Triceps"],"exercises":["Bench press"]}}""", Activity::class.java
        )
        assertEquals(listOf("Chest"), item.workout?.primaryMuscles)
        assertEquals(listOf("Bench press"), item.workout?.exercises)
        // A server that does not offer it yet says nothing about the permission: the switch is not shown.
        assertNull(Gson().fromJson("""{"sharing":true}""", Me::class.java).detail)
    }

    @Test fun `group invitation links and referral links do not clash`() {
        assertEquals("ABCD234567", GroupInviteCodes.fromPath(listOf("invite", "group", "abcd234567")))
        assertNull(GroupInviteCodes.fromPath(listOf("invite", "ABCD234567")))
        assertNull(GroupInviteCodes.fromPath(listOf("invite", "group", "short")))
        assertNull(GroupInviteCodes.fromPath(listOf("other", "group", "ABCD234567")))
        assertNull(ReferralCodes.fromPath(listOf("invite", "group", "ABCD234567")))
        assertEquals("https://trazo.example/invite/group/ABCD234567", GroupInviteCodes.link("trazo.example", "ABCD234567"))
    }

    @Test fun `community notices have their own text and open Community`() {
        for (kind in listOf("community-joined", "community-goal", "community-kudos", "community-ending")) {
            assertNotNull(kind, PushKinds.bodyRes(kind))
            assertTrue(PushKinds.opensCommunity(kind))
            assertFalse(PushKinds.opensAccount(kind))
        }
        assertFalse(PushKinds.opensCommunity("review-reply"))
    }

    @Test fun `a server without Community, or with it off, is not an error to retry`() {
        assertTrue(parseError(404, null).meansNoCommunity)
        assertTrue(parseError(404, problem(404, "community_disabled")).meansNoCommunity)
        assertFalse(parseError(404, problem(404, "community_not_found")).meansNoCommunity)
        assertFalse(ApiError(ErrorKind.Network).meansNoCommunity)
    }

    @Test fun `kudos change only the card they were given on`() {
        val home = CommunityHomeViewModel(
            CommunityRepository(api("overview" to { Response.success(overview) }, "takeKudos" to { Response.success(Kudos(0, emptyList(), false)) })),
            Invites()
        )
        home.reload()
        val before = home.state.value.data!!.activity
        home.kudos(before.single { it.type == "workout" })
        val after = home.state.value.data!!.activity
        assertEquals(0, after.single { it.type == "workout" }.kudos)
        assertFalse(after.single { it.type == "workout" }.myKudos)
        assertEquals(before.filter { it.type != "workout" }, after.filter { it.type != "workout" })
    }

    @Test fun `an invitation that is no longer valid is forgotten`() {
        val invites = Invites("ABCD234567")
        val join = JoinGroupViewModel(CommunityRepository(api("preview" to { httpError<InvitePreview>(404, problem(404, "community_invite_invalid")) })), invites)
        assertEquals("community_invite_invalid", join.state.value.error?.code)
        assertNull(join.state.value.preview)
        assertNull(invites.code)
    }

    @Test fun `an invitation to a group already joined is forgotten`() {
        val invites = Invites("ABCD234567")
        val join = JoinGroupViewModel(CommunityRepository(api("preview" to { httpError<InvitePreview>(409, problem(409, "community_already_member")) })), invites)
        assertEquals("community_already_member", join.state.value.error?.code)
        assertNull(invites.code)
    }

    @Test fun `the global challenges are read and a server without them hides the section`() {
        fun home(answer: () -> Response<GlobalView>) = CommunityHomeViewModel(
            CommunityRepository(api("global" to { answer() })), Invites()
        ).also { it.loadGlobal() }
        val shown = home { Response.success(GlobalView(listOf(GlobalChallenge(id = "c", targets = listOf(2, 5), level = 1)))) }
        assertEquals(5, shown.global.value!!.challenges.single().nextTarget)
        assertNull(home { httpError(404) }.global.value)
    }

    @Test fun `the history of a month is read`() {
        val group = GroupViewModel(CommunityRepository(api("history" to { Response.success(ActivityMonth("2026-11", "2026-10", listOf(Activity(id = "w1", type = "workout")))) })), "g")
        group.loadHistory("2026-11")
        assertEquals("2026-11", group.history.value.month)
        assertEquals("2026-10", group.history.value.firstMonth)
        assertEquals(1, group.history.value.items.size)
        assertFalse(group.history.value.unavailable)
    }

    @Test fun `a server without history leaves the recent activity`() {
        val group = GroupViewModel(CommunityRepository(api("history" to { httpError<ActivityMonth>(404) })), "g")
        group.loadHistory()
        assertTrue(group.history.value.unavailable)
    }

    @Test fun `someone who has not accepted the rules is asked for them and then sees the invitation`() {
        val invites = Invites("ABCD234567")
        var accepted = false
        val join = JoinGroupViewModel(CommunityRepository(api(
            "preview" to {
                if (accepted) Response.success(InvitePreview("Morning", 1, 10))
                else httpError<InvitePreview>(403, problem(403, "community_rules_required"))
            },
            "accept" to { accepted = true; Response.success(Unit) }
        )), invites)
        assertTrue(join.state.value.needsRules)
        assertNull(join.state.value.error)
        assertEquals("ABCD234567", invites.code)
        join.acceptRules()
        assertFalse(join.state.value.needsRules)
        assertEquals("Morning", join.state.value.preview?.groupName)
    }

    @Test fun `leaving the rules for later keeps the invitation and asks again`() {
        val invites = Invites("ABCD234567")
        val join = JoinGroupViewModel(CommunityRepository(api("preview" to { httpError<InvitePreview>(403, problem(403, "community_rules_required")) })), invites)
        join.dismissRules()
        assertFalse(join.state.value.needsRules)
        assertEquals("ABCD234567", invites.code)
        join.check()
        assertTrue(join.state.value.needsRules)
    }

    @Test fun `a failed connection keeps the invitation for later`() {
        val invites = Invites("ABCD234567")
        JoinGroupViewModel(CommunityRepository(api("preview" to { httpError<InvitePreview>(503) })), invites)
        assertEquals("ABCD234567", invites.code)
    }
}
