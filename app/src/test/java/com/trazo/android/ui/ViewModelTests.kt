package com.trazo.android.ui

import android.app.Activity
import com.trazo.android.auth.AuthRepository
import com.trazo.android.data.local.*
import com.trazo.android.data.model.SubscriptionStatus
import com.trazo.android.data.net.SessionEvent
import com.trazo.android.data.net.SessionEvents
import com.trazo.android.data.repo.*
import com.trazo.android.testing.*
import com.trazo.android.ui.account.PaywallViewModel
import com.trazo.android.ui.nav.AppState
import com.trazo.android.ui.nav.AppViewModel
import com.trazo.android.ui.onboarding.OnboardingViewModel
import com.trazo.android.ui.onboarding.PreparationChoice
import com.trazo.android.ui.plan.LoadViewModel
import com.trazo.android.ui.plan.PlanViewModel
import com.trazo.android.ui.plan.niceTop
import com.trazo.android.ui.workout.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.test.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import retrofit2.Response
import java.io.File
import java.time.LocalDate

@OptIn(ExperimentalCoroutinesApi::class)
abstract class ViewModelTestBase {
    @get:Rule val tmp = TemporaryFolder()
    protected val dispatcher = StandardTestDispatcher()

    private val originalLocale = java.util.Locale.getDefault()

    // The language of the machine must not change what the screens write (weights use the decimal separator of the language).
    @Before fun setMain() { Dispatchers.setMain(dispatcher); java.util.Locale.setDefault(java.util.Locale.ENGLISH) }
    @After fun resetMain() { Dispatchers.resetMain(); java.util.Locale.setDefault(originalLocale) }

    protected fun plansRepo(api: FakePlansApi): PlanRepository = PlanRepository(
        api,
        PlanCache(JsonFileStore(File(tmp.root, "cache")), today = { LocalDate.of(2026, 11, 17) }),
        PendingLogQueue(JsonFileStore(File(tmp.root, "queue"))),
        io = dispatcher
    )
}

class WorkoutViewModelTest : ViewModelTestBase() {
    private lateinit var api: FakePlansApi
    private lateinit var repo: PlanRepository
    private lateinit var drafts: WorkoutDraftStore

    private suspend fun vm(): WorkoutViewModel {
        api = FakePlansApi()
        repo = plansRepo(api)
        repo.currentWeek()
        drafts = WorkoutDraftStore(JsonFileStore(File(tmp.root, "drafts")))
        return WorkoutViewModel(repo, drafts, "s1", dispatcher)
    }

    @Test fun `sets start with the target load and a set needs repetitions to be marked`() = runTest(dispatcher) {
        val vm = vm()
        val entry = vm.state.value.entries.single()
        assertEquals(3, entry.sets.size)
        assertEquals("22.5", entry.sets[0].weight)
        vm.toggleDone("db-bench-press", 0)
        assertFalse(vm.state.value.entries.single().sets[0].done) // no reps yet
        vm.updateSet("db-bench-press", 0) { it.copy(reps = "10") }
        vm.toggleDone("db-bench-press", 0)
        assertTrue(vm.state.value.entries.single().sets[0].done)
        assertEquals(1, vm.state.value.doneSets)
    }

    @Test fun `an exercise added to the session keeps what was typed and starts with its own sets`() = runTest(dispatcher) {
        val vm = vm()
        vm.updateSet("db-bench-press", 0) { it.copy(reps = "10", weight = "20") }
        vm.addExercise(
            com.trazo.android.data.model.ExerciseListItem("squat", "Sentadilla", "Squat", "", "", null, emptyList(), "Squat", emptyList(), emptyList(), "Beginner", false, false, 0)
        )
        advanceUntilIdle()
        val entries = vm.state.value.entries
        assertEquals(listOf("db-bench-press", "squat"), entries.map { it.exercise.exerciseId })
        assertEquals("10", entries[0].sets[0].reps) // kept
        assertEquals(3, entries[1].sets.size)
        assertTrue(entries[1].exercise.isExtra)
        assertNull(vm.state.value.adding)
    }

    @Test fun `finishing a set starts the rest timer of that exercise and it counts down`() = runTest(dispatcher) {
        val vm = vm()
        vm.updateSet("db-bench-press", 0) { it.copy(reps = "10") }
        vm.toggleDone("db-bench-press", 0)
        assertEquals(90, vm.state.value.rest!!.remainingSeconds)
        advanceTimeBy(3_100)
        assertEquals(87, vm.state.value.rest!!.remainingSeconds)
        vm.adjustRest(15)
        assertEquals(102, vm.state.value.rest!!.remainingSeconds)
        vm.skipRest()
        assertNull(vm.state.value.rest)
    }

    @Test fun `typed sets are kept as a draft and restored`() = runTest(dispatcher) {
        val vm = vm()
        vm.updateSet("db-bench-press", 1) { it.copy(reps = "9", weight = "24") }
        advanceUntilIdle()
        val restored = WorkoutViewModel(repo, drafts, "s1", dispatcher)
        assertEquals("9", restored.state.value.entries.single().sets[1].reps)
        assertEquals("24", restored.state.value.entries.single().sets[1].weight)
    }

    @Test fun `a completed workout builds a Completed log and clears the draft`() = runTest(dispatcher) {
        val vm = vm()
        repeat(3) { i ->
            vm.updateSet("db-bench-press", i) { it.copy(reps = "10", rir = "2") }
            vm.toggleDone("db-bench-press", i)
        }
        vm.finish(FinishForm(sessionRpe = 7.0))
        advanceUntilIdle()
        val request = api.logCalls.single().second
        assertEquals("Completed", request.outcome)
        assertEquals("None", request.nonCompletionReason)
        assertEquals("Unknown", request.recovery)
        assertEquals(3, request.sets.count { it.completed })
        assertEquals(22.5, request.sets[0].weightKg!!, 0.0)
        assertEquals(2.0, request.sets[0].rir!!, 0.0)
        assertTrue((vm.state.value.finish as FinishState.Done).queued.not())
        assertNull(drafts.load("s1"))
    }

    @Test fun `weights start from the engine target, then the proposal from last time, then the last load`() {
        val last = com.trazo.android.data.model.LastPerformanceView(
            "2026-11-10", listOf(com.trazo.android.data.model.LastSetView(1, 60.0, 8, 2.0)), 62.5, "increase"
        )
        val withTarget = sampleExercise(load = 22.5).copy(lastPerformance = last)
        assertEquals("22.5", WorkoutViewModel.freshEntry(withTarget).sets[0].weight)
        val noTarget = sampleExercise(load = null).copy(lastPerformance = last)
        assertEquals("62.5", WorkoutViewModel.freshEntry(noTarget).sets[0].weight)
        val noProposal = sampleExercise(load = null).copy(lastPerformance = last.copy(suggestedLoadKg = null))
        assertEquals("60", WorkoutViewModel.freshEntry(noProposal).sets[2].weight)
        assertEquals("", WorkoutViewModel.freshEntry(sampleExercise(load = null)).sets[0].weight)
    }

    @Test fun `linked exercises get one group letter per run and a superset has at most four`() {
        fun ex(id: String, link: Boolean) = com.trazo.android.ui.manual.ManualExercise(id, id, linkedToNext = link)
        val list = listOf(ex("a", true), ex("b", false), ex("c", false), ex("d", true), ex("e", true), ex("f", false))
        val groups = com.trazo.android.ui.manual.ManualPlanViewModel.supersetGroups(list)
        assertEquals(listOf("A", "A", null, "B", "B", "B"), groups)
        assertEquals(3, com.trazo.android.ui.manual.ManualPlanViewModel.runLength(list, 4))
        assertFalse(com.trazo.android.ui.manual.ManualPlanViewModel.normalizeLinks(listOf(ex("x", true))).last().linkedToNext)
    }

    @Test fun `rest starts only after the last exercise of a superset`() {
        val a = sampleExercise("a").copy(supersetGroup = "A")
        val b = sampleExercise("b").copy(supersetGroup = "A")
        val c = sampleExercise("c")
        val entries = listOf(a, b, c).map { WorkoutViewModel.freshEntry(it) }
        assertFalse(WorkoutViewModel.isLastOfRound(entries, "a", 0))
        assertTrue(WorkoutViewModel.isLastOfRound(entries, "b", 0))
        assertTrue(WorkoutViewModel.isLastOfRound(entries, "c", 0))
        // An exercise with fewer sets drops out of the last rounds: the one before it closes them.
        val uneven = listOf(a, b.copy(sets = 2)).map { WorkoutViewModel.freshEntry(it) }
        assertFalse(WorkoutViewModel.isLastOfRound(uneven, "a", 1))
        assertTrue(WorkoutViewModel.isLastOfRound(uneven, "a", 2))
    }

    @Test fun `the routines of a week become the editor days with supersets as links`() {
        fun ex(id: String, order: Int, group: String?) = sampleExercise(id).copy(order = order, supersetGroup = group)
        val session = sampleSession("s1", ex("a", 1, "A"), ex("b", 2, "A"), ex("c", 3, null)).copy(day = "Monday", title = "Empuje")
        val days = com.trazo.android.ui.manual.ManualPlanViewModel.routinesOf(listOf(session))
        val monday = days.getValue("Monday")
        assertEquals("Empuje", monday.title)
        assertEquals(listOf(true, false, false), monday.exercises.map { it.linkedToNext })
        assertEquals(90, monday.exercises[0].restSeconds)
    }

    @Test fun `unfinished sets make a partial log with the skip reason`() {
        val entries = listOf(WorkoutViewModel.freshEntry(sampleExercise()).let { e ->
            e.copy(sets = e.sets.mapIndexed { i, s -> if (i == 0) s.copy(reps = "10", done = true) else s })
        })
        val request = WorkoutViewModel.buildLogRequest(entries, FinishForm(reason = "Fatigue"))
        assertEquals("Partial", request.outcome)
        assertEquals("Fatigue", request.nonCompletionReason)
        assertEquals("fatigue", request.sets[1].skippedReason)
        assertFalse(request.sets[1].completed)
        assertTrue(request.sets.all { it.setNumber in 1..12 })
    }

    @Test fun `nothing done is NotCompleted, notes are trimmed and capped`() {
        val entries = listOf(WorkoutViewModel.freshEntry(sampleExercise()))
        val request = WorkoutViewModel.buildLogRequest(entries, FinishForm(notes = "  " + "x".repeat(1200) + " ", reason = "Time"))
        assertEquals("NotCompleted", request.outcome)
        assertEquals(1000, request.notes!!.length)
        assertEquals("time", request.sets[0].skippedReason)
    }

    @Test fun `numbers accept commas and reject out of range values`() {
        assertEquals(22.5, WorkoutViewModel.parseWeight("22,5")!!, 0.0)
        assertNull(WorkoutViewModel.parseWeight("1001"))
        assertNull(WorkoutViewModel.parseReps("101"))
        assertNull(WorkoutViewModel.parseReps(""))
        assertEquals(2.0, WorkoutViewModel.parseRir("2")!!, 0.0)
        assertNull(WorkoutViewModel.parseRir("11"))
    }

    @Test fun `without connection the finished workout is queued, not lost`() = runTest(dispatcher) {
        val vm = vm()
        api.logResponse = { _, _ -> networkFailure() }
        vm.updateSet("db-bench-press", 0) { it.copy(reps = "10") }
        vm.toggleDone("db-bench-press", 0)
        vm.finish(FinishForm())
        advanceUntilIdle()
        assertTrue((vm.state.value.finish as FinishState.Done).queued)
        assertEquals(1, repo.pendingCount.value)
    }

    @Test fun `a rejected log shows the error and can be retried`() = runTest(dispatcher) {
        val vm = vm()
        api.logResponse = { _, _ -> httpError(409, problem(409, "session_out_of_window")) }
        vm.finish(FinishForm())
        advanceUntilIdle()
        assertTrue(vm.state.value.finish is FinishState.Failed)
        vm.dismissFinishError()
        assertEquals(FinishState.Idle, vm.state.value.finish)
    }
}

class OnboardingViewModelTest : ViewModelTestBase() {
    @Test fun `days must be inside the limits the server allows and the request is built from the options`() = runTest(dispatcher) {
        val api = FakePlansApi()
        val vm = OnboardingViewModel(plansRepo(api))
        advanceUntilIdle()
        assertFalse(vm.state.value.canSubmit)
        vm.toggleDay("Friday"); vm.toggleDay("Monday")
        vm.setGoal("Strength"); vm.toggleLimitation("Knee"); vm.toggleEquipment("dumbbell")
        assertTrue(vm.state.value.canSubmit)
        vm.submit()
        advanceUntilIdle()
        assertTrue(vm.state.value.created)
        val sent = api.createdWith!!
        assertEquals(listOf("Monday", "Friday"), sent.trainingDays) // week order, not tap order
        assertEquals("Strength", sent.goal)
        assertEquals(listOf("Knee"), sent.limitations)
        assertEquals(listOf("dumbbell"), sent.availableEquipment)
        assertEquals("Automatic", sent.split)
    }

    @Test fun `five days ask for the hybrid week and six for push pull legs because automatic only covers 2 to 4`() = runTest(dispatcher) {
        val vm = OnboardingViewModel(plansRepo(FakePlansApi()))
        advanceUntilIdle()
        listOf("Monday", "Tuesday", "Wednesday", "Thursday", "Friday").forEach(vm::toggleDay)
        assertEquals("Hybrid", OnboardingViewModel.buildRequest(vm.state.value, vm.state.value.options!!).split)
        vm.toggleDay("Saturday")
        assertEquals("PushPullLegs", OnboardingViewModel.buildRequest(vm.state.value, vm.state.value.options!!).split)
    }

    @Test fun `an explicit split is sent as chosen even with five days`() = runTest(dispatcher) {
        val vm = OnboardingViewModel(plansRepo(FakePlansApi()))
        advanceUntilIdle()
        listOf("Monday", "Tuesday", "Wednesday", "Thursday", "Friday").forEach(vm::toggleDay)
        vm.setSplit("UpperLower")
        assertEquals("UpperLower", OnboardingViewModel.buildRequest(vm.state.value, vm.state.value.options!!).split)
    }

    @Test fun `deloads are automatic by default, can be fixed or turned off`() = runTest(dispatcher) {
        val vm = OnboardingViewModel(plansRepo(FakePlansApi()))
        advanceUntilIdle()
        fun request() = OnboardingViewModel.buildRequest(vm.state.value, vm.state.value.options!!)
        assertTrue(request().includeDeloadPhases); assertNull(request().deloadEveryTrainingWeeks)
        vm.setDeloadEvery(5)
        assertEquals(5, request().deloadEveryTrainingWeeks)
        vm.setIncludeDeload(false)
        assertFalse(request().includeDeloadPhases); assertNull(request().deloadEveryTrainingWeeks)
    }

    private fun withPreparation() = FakePlansApi().apply {
        optionsResponse = { retrofit2.Response.success(sampleOptions().copy(preparation = com.trazo.android.data.model.PreparationOptions(
            listOf("Regular", "New", "Returning"), 1, 4, 2, 2, 3, 3, 4))) }
    }

    @Test fun `a regular plan sends no preparation and a server without it never shows the choice`() = runTest(dispatcher) {
        val vm = OnboardingViewModel(plansRepo(withPreparation()))
        advanceUntilIdle()
        val request = OnboardingViewModel.buildRequest(vm.state.value, vm.state.value.options!!)
        assertNull(request.readiness); assertNull(request.preparationWeeks)
        // An older server has no preparation options: choosing changes nothing and nothing is sent.
        val old = OnboardingViewModel(plansRepo(FakePlansApi()))
        advanceUntilIdle()
        old.setReadiness("New")
        assertEquals("Regular", old.state.value.readiness)
        assertNull(OnboardingViewModel.buildRequest(old.state.value, old.state.value.options!!).readiness)
    }

    @Test fun `new suggests two weeks and returning two or three according to the break, and the user may change them`() = runTest(dispatcher) {
        val vm = OnboardingViewModel(plansRepo(withPreparation()))
        advanceUntilIdle()
        vm.setReadiness("New")
        assertEquals(2, vm.state.value.preparationWeeks)
        vm.setReadiness("Returning")
        assertEquals(2, vm.state.value.preparationWeeks)
        vm.setLongBreak(true)
        assertEquals(3, vm.state.value.preparationWeeks)
        vm.setPreparationWeeks(9)
        assertEquals(4, vm.state.value.preparationWeeks) // limited to what the server allows
        vm.setPreparationWeeks(1)
        val request = OnboardingViewModel.buildRequest(vm.state.value, vm.state.value.options!!)
        assertEquals("Returning", request.readiness); assertEquals(1, request.preparationWeeks)
        vm.setReadiness("Regular")
        assertEquals(0, vm.state.value.preparationWeeks)
        assertFalse(vm.state.value.longBreak)
        assertNull(OnboardingViewModel.buildRequest(vm.state.value, vm.state.value.options!!).readiness)
    }

    @Test fun `the length of the break is sent only for somebody coming back after a long one`() = runTest(dispatcher) {
        val vm = OnboardingViewModel(plansRepo(withPreparation()))
        advanceUntilIdle()
        fun request() = OnboardingViewModel.buildRequest(vm.state.value, vm.state.value.options!!)
        vm.setReadiness("Returning")
        assertNull(request().longBreak)                       // a short break sends nothing, exactly as before
        vm.setLongBreak(true)
        assertEquals(true, request().longBreak)
        vm.setReadiness("New")
        assertNull(request().longBreak)                       // the break of a newcomer means nothing
        vm.setReadiness("Regular")
        assertNull(request().longBreak)
        assertNull(request().readiness)
    }

    @Test fun `somebody new to the gym is set to beginner and somebody coming back keeps their level`() = runTest(dispatcher) {
        val vm = OnboardingViewModel(plansRepo(withPreparation()))
        advanceUntilIdle()
        vm.setExperience("Intermediate")
        vm.setReadiness("Returning")
        assertEquals("Intermediate", vm.state.value.experience)
        vm.setReadiness("New")
        assertEquals("Beginner", vm.state.value.experience)
    }

    @Test fun `the plan keeps its own weeks after the preparation`() = runTest(dispatcher) {
        val vm = OnboardingViewModel(plansRepo(withPreparation()))
        advanceUntilIdle()
        vm.setTotalWeeks(4)
        vm.setReadiness("New")
        assertEquals(6, vm.state.value.totalWeeks) // 2 weeks of preparation + the 4 the server asks for after it
        vm.setTotalWeeks(5)
        assertEquals(6, vm.state.value.totalWeeks)
        vm.setPreparationWeeks(4)
        assertEquals(8, vm.state.value.totalWeeks)
        assertEquals(4, PreparationChoice.weeksAfter(vm.state.value.totalWeeks, vm.state.value.preparationWeeks))
    }

    @Test fun `server rejection is shown and does not mark the plan as created`() = runTest(dispatcher) {
        val api = FakePlansApi().apply { createResponse = { httpError(409, problem(409, "active_plan_exists")) } }
        val vm = OnboardingViewModel(plansRepo(api))
        advanceUntilIdle()
        vm.toggleDay("Monday"); vm.toggleDay("Thursday")
        vm.submit()
        advanceUntilIdle()
        assertFalse(vm.state.value.created)
        assertEquals("active_plan_exists", vm.state.value.error!!.code)
    }
}

class PlanViewModelTest : ViewModelTestBase() {
    @Test fun `loads the current week and the plan summary`() = runTest(dispatcher) {
        val vm = PlanViewModel(plansRepo(FakePlansApi()))
        advanceUntilIdle()
        assertEquals(1, vm.state.value.week!!.sessions.size)
        assertEquals(12, vm.state.value.plan!!.totalWeeks)
        assertFalse(vm.state.value.needsOnboarding)
    }

    @Test fun `no plan sends the user to onboarding`() = runTest(dispatcher) {
        val api = FakePlansApi().apply { weekResponse = { httpError(404, problem(404, "no_active_plan")) } }
        val vm = PlanViewModel(plansRepo(api))
        advanceUntilIdle()
        assertTrue(vm.state.value.needsOnboarding)
        assertNull(vm.state.value.error)
    }

    @Test fun `offline without a copy shows an error and offers retry`() = runTest(dispatcher) {
        val api = FakePlansApi().apply { weekResponse = { networkFailure() } }
        val vm = PlanViewModel(plansRepo(api))
        advanceUntilIdle()
        assertNotNull(vm.state.value.error)
        api.weekResponse = { Response.success(sampleWeek()) }
        vm.load(); advanceUntilIdle()
        assertNull(vm.state.value.error)
        assertNotNull(vm.state.value.week)
    }
}

class AppViewModelTest : ViewModelTestBase() {
    private fun app(
        store: MemoryTokenStore, subs: FakeSubscriptionApi, events: SessionEvents = SessionEvents(), authApi: FakeAuthApi = FakeAuthApi(),
        cleared: () -> Unit = {}
    ) = AppViewModel(AuthRepository(authApi, store), SubscriptionRepository(subs), events, { store.clear() }, cleared, dispatcher)

    @Test fun `no stored session shows sign in`() = runTest(dispatcher) {
        val vm = app(MemoryTokenStore(), FakeSubscriptionApi())
        advanceUntilIdle()
        assertEquals(AppState.SignedOut, vm.state.value)
    }

    @Test fun `while the backend says the app is free the plans screen never shows`() = runTest(dispatcher) {
        val vm = app(MemoryTokenStore("a", "r"), FakeSubscriptionApi())
        advanceUntilIdle()
        assertTrue(vm.state.value is AppState.Ready)
    }

    @Test fun `a user without Premium still enters the app and can be offered an upgrade`() = runTest(dispatcher) {
        val subs = FakeSubscriptionApi({ Response.success(SubscriptionStatus(hasAccess = false, enforced = true, status = "expired")) })
        val vm = app(MemoryTokenStore("a", "r"), subs)
        advanceUntilIdle()
        val ready = vm.state.value as AppState.Ready
        assertTrue(ready.status!!.canUpgrade)
    }

    @Test fun `an expired session clears local data and goes back to sign in`() = runTest(dispatcher) {
        val events = SessionEvents()
        var cleared = false
        val vm = app(MemoryTokenStore("a", "r"), FakeSubscriptionApi(), events, cleared = { cleared = true })
        advanceUntilIdle()
        events.emit(SessionEvent.SessionExpired); advanceUntilIdle()
        assertEquals(AppState.SignedOut, vm.state.value)
        assertTrue(cleared)
    }

    @Test fun `refresh refused at start goes to sign in, offline keeps the session`() = runTest(dispatcher) {
        val refused = MemoryTokenStore("a", "r")
        val vm1 = app(refused, FakeSubscriptionApi(), authApi = FakeAuthApi { httpError(401) })
        advanceUntilIdle()
        assertEquals(AppState.SignedOut, vm1.state.value)

        val kept = MemoryTokenStore("a", "r")
        val vm2 = app(kept, FakeSubscriptionApi(), authApi = FakeAuthApi { networkFailure() })
        advanceUntilIdle()
        assertTrue(vm2.state.value is AppState.Ready)
        assertEquals("r", kept.refresh)
    }

    @Test fun `signing out ends in sign in`() = runTest(dispatcher) {
        val store = MemoryTokenStore("a", "r")
        val vm = app(store, FakeSubscriptionApi())
        advanceUntilIdle()
        vm.signOut(); advanceUntilIdle()
        assertEquals(AppState.SignedOut, vm.state.value)
        assertNull(store.refresh)
    }
}

class PaywallViewModelTest : ViewModelTestBase() {
    private class FakeBilling(var offer: BillingOffer? = BillingOffer("trazo_premium", "TRAZO", "4,99 €", "P1M", true)) : BillingRepository {
        val flow = MutableSharedFlow<PurchaseResult>(extraBufferCapacity = 4)
        override val results: SharedFlow<PurchaseResult> = flow
        var launched: String? = null
        var restoreResult: PurchaseResult? = null
        override suspend fun loadOffer() = offer
        override suspend fun launch(activity: Activity, userId: String): Boolean { launched = userId; return true }
        override suspend fun restore() = restoreResult
        override fun close() {}
    }

    @Test fun `shows the offer and reports access once the backend accepts the purchase`() = runTest(dispatcher) {
        val billing = FakeBilling()
        var granted: SubscriptionStatus? = null
        val vm = PaywallViewModel(billing, "user-1", { granted = it })
        advanceUntilIdle()
        assertEquals("4,99 €", vm.state.value.offer!!.formattedPrice)
        billing.flow.emit(PurchaseResult.Verified(SubscriptionStatus(true, true, "active")))
        advanceUntilIdle()
        assertEquals("active", granted!!.status)
    }

    @Test fun `a product Google does not offer is reported, a pending purchase waits`() = runTest(dispatcher) {
        val billing = FakeBilling(offer = null)
        val vm = PaywallViewModel(billing, "user-1", {})
        advanceUntilIdle()
        assertTrue(vm.state.value.unavailable)
        billing.flow.emit(PurchaseResult.Pending); advanceUntilIdle()
        assertTrue(vm.state.value.pending)
    }

    @Test fun `an earlier purchase found on start is verified without asking again`() = runTest(dispatcher) {
        val billing = FakeBilling().apply { restoreResult = PurchaseResult.Verified(SubscriptionStatus(true, true, "active")) }
        var granted = false
        PaywallViewModel(billing, "user-1", { granted = true })
        advanceUntilIdle()
        assertTrue(granted)
    }
}

class AccountReviewViewModelTest : ViewModelTestBase() {
    @Test fun `sending a message refreshes the conversation when the reply carries none`() = runTest(dispatcher) {
        val api = FakePlansApi()
        val vm = com.trazo.android.ui.account.AccountViewModel(SubscriptionRepository(FakeSubscriptionApi()), plansRepo(api))
        advanceUntilIdle()
        api.sendWithoutMessages = true
        vm.setDraft("hola")
        api.messagesResponse = { Response.success(com.trazo.android.data.model.ReviewRequestView("r1", "in_progress", "2026-11-14T10:00:00Z", messages = listOf(com.trazo.android.data.model.ReviewMessage("m1", "user", "hola", "2026-11-14T10:01:00Z")))) }
        vm.sendMessage()
        advanceUntilIdle()
        assertEquals("", vm.state.value.draft)
        assertEquals(listOf("hola"), vm.state.value.thread.map { it.body })
    }
}

class ManualPlanViewModelTest : ViewModelTestBase() {
    private val week = listOf("Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday")

    private fun vm(api: FakePlansApi) = com.trazo.android.ui.manual.ManualPlanViewModel(plansRepo(api), ExerciseRepository(FakeExercisesApi()))

    @Test fun `a plan needs a name and exercises in every routine`() = runTest(dispatcher) {
        val vm = vm(FakePlansApi())
        assertFalse(vm.state.value.canSubmit)
        vm.setName("Mi plan")
        vm.toggleDay("Monday", "Empuje")
        assertFalse(vm.state.value.canSubmit)
        vm.openPicker("Monday")
        advanceUntilIdle()
        vm.pick(vm.state.value.results.first(), "Press banca")
        assertTrue(vm.state.value.canSubmit)
    }

    @Test fun `the request keeps the week order and what the user chose`() = runTest(dispatcher) {
        val api = FakePlansApi()
        val vm = vm(api)
        vm.setName("  Fuerza  "); vm.setTotalWeeks(6)
        vm.toggleDay("Thursday", "Pierna"); vm.toggleDay("Monday", "Empuje")
        listOf("Thursday", "Monday").forEach { day ->
            vm.openPicker(day); advanceUntilIdle()
            vm.pick(vm.state.value.results.first(), "Ejercicio")
        }
        vm.changeSets("Monday", vm.state.value.days.getValue("Monday").exercises.first().id, 1)
        vm.submit(week)
        advanceUntilIdle()
        assertTrue(vm.state.value.created)
        val sent = api.manualCreatedWith!!
        assertEquals("Fuerza", sent.name)
        assertEquals(6, sent.totalWeeks)
        assertEquals(listOf("Monday", "Thursday"), sent.days.map { it.day })
        assertEquals(4, sent.days.first().exercises.first().sets)
    }

    @Test fun `an exercise is not added twice and a server rejection is shown`() = runTest(dispatcher) {
        val api = FakePlansApi().apply { manualResponse = { httpError(409, problem(409, "active_plan_exists")) } }
        val vm = vm(api)
        vm.setName("Plan"); vm.toggleDay("Monday", "A")
        repeat(2) { vm.openPicker("Monday"); advanceUntilIdle(); vm.pick(vm.state.value.results.first(), "X") }
        assertEquals(1, vm.state.value.days.getValue("Monday").exercises.size)
        vm.submit(week)
        advanceUntilIdle()
        assertFalse(vm.state.value.created)
        assertEquals("active_plan_exists", vm.state.value.error!!.code)
    }
}

class LoadViewModelTest : ViewModelTestBase() {
    @Test fun `loads the weekly volume of the whole plan, with gaps for weeks that have no data`() = runTest(dispatcher) {
        val vm = LoadViewModel(plansRepo(FakePlansApi()))
        advanceUntilIdle()
        val load = vm.state.value.load!!
        assertEquals(4, load.weeks.size)
        assertEquals(18, load.weeks[0].completedSets)
        assertNull(load.weeks[2].completedSets)
        assertNull(load.weeks[3].plannedSets)
        assertEquals(10, niceTop(7)); assertEquals(30, niceTop(22)); assertEquals(60, niceTop(45))
    }

    @Test fun `a failure leaves the chart unavailable instead of crashing`() = runTest(dispatcher) {
        val vm = LoadViewModel(plansRepo(FakePlansApi().apply { loadResponse = { httpError(404, problem(404, "no_active_plan")) } }))
        advanceUntilIdle()
        assertNull(vm.state.value.load)
        assertNotNull(vm.state.value.error)
    }
}
