package com.trazo.android.ui.nav

import com.trazo.android.ui.common.LocalOfflineCopy
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.Alignment
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import android.Manifest
import android.widget.Toast
import com.trazo.android.diagnostics.guarded
import com.trazo.android.diagnostics.Notices
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import com.trazo.android.push.PushKinds
import com.trazo.android.push.PushNotifier
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import kotlinx.coroutines.launch
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.trazo.android.AppContainer
import com.trazo.android.BuildConfig
import com.trazo.android.R
import com.trazo.android.TrazoApp
import com.trazo.android.auth.UserSummary
import com.trazo.android.data.model.SubscriptionStatus
import com.trazo.android.ui.billing.PremiumRequiredDialog
import com.trazo.android.ui.LoginScreen
import com.trazo.android.ui.account.AccountScreen
import com.trazo.android.ui.account.AccountViewModel
import com.trazo.android.ui.account.PaywallViewModel
import com.trazo.android.ui.billing.PaywallScreen
import com.trazo.android.ui.catalog.CatalogScreen
import com.trazo.android.ui.community.*
import com.trazo.android.ui.catalog.CatalogViewModel
import com.trazo.android.ui.catalog.ExerciseDetailScreen
import com.trazo.android.ui.catalog.ExerciseDetailViewModel
import com.trazo.android.ui.catalog.LocalExerciseHistory
import com.trazo.android.ui.common.LoadingBox
import com.trazo.android.ui.onboarding.OnboardingScreen
import com.trazo.android.ui.onboarding.OnboardingViewModel
import com.trazo.android.ui.plan.*
import com.trazo.android.ui.manual.ManualPlanScreen
import com.trazo.android.ui.manual.ManualPlanViewModel
import com.trazo.android.ui.theme.TrazoPalette
import com.trazo.android.ui.plan.LoadAdviceViewModel
import com.trazo.android.ui.workout.WorkoutScreen
import com.trazo.android.ui.workout.WorkoutViewModel

object Routes {
    const val PLAN = "plan"
    const val CATALOG = "catalog"
    const val COMMUNITY = "community"
    const val COMMUNITY_CREATE = "community/create"
    const val COMMUNITY_JOIN = "community/join"
    const val COMMUNITY_SETTINGS = "community/settings"
    const val GROUP = "community/group/{id}"
    fun group(id: String) = "community/group/$id"
    const val GROUP_INVITES = "community/group/{id}/invites"
    fun groupInvites(id: String) = "community/group/$id/invites"
    const val CHALLENGE = "community/group/{id}/challenge/{challenge}"
    fun challenge(group: String, id: String) = "community/group/$group/challenge/$id"
    const val ACCOUNT = "account"
    const val ONBOARDING = "onboarding"
    const val MANUAL_PLAN = "manual-plan"
    const val ENERGY = "energy"
    const val ACTIVITIES = "activities"
    const val MANUAL_EDIT = "manual-plan/edit"
    const val PREMIUM = "premium?source={source}"
    const val OVERVIEW = "overview"
    const val TRAINING_DAYS = "overview/days"
    const val HISTORY = "history"
    const val ADJUSTMENTS = "adjustments"
    const val BLOCK = "block"
    const val PROGRESS = "progress"
    const val JOURNAL_WORKOUT = "journal/{id}"
    fun journalWorkout(id: String) = "journal/$id"
    const val REFERRALS = "referrals"
    const val FEEDBACK = "feedback"
    const val DELETE_ACCOUNT = "account/delete"
    const val HISTORY_IMPORT = "account/import"
    const val PROGRAMS = "programs"
    const val PROGRAM = "program/{id}"
    fun program(id: String) = "program/$id"
    const val SESSION = "session/{id}"
    const val SESSION_EDIT = "session/{id}/edit"
    fun sessionEdit(id: String) = "session/$id/edit"
    const val WORKOUT = "workout/{id}"
    const val EXERCISE = "exercise/{id}"
    /** [source] says where the offer was opened from (account, plan, session, onboarding); it only feeds an anonymous counter. */
    fun premium(source: String) = "premium?source=$source"
    fun session(id: String) = "session/$id"
    fun workout(id: String) = "workout/$id"
    fun exercise(id: String) = "exercise/$id"
}

@Composable
private fun container(): AppContainer = (LocalContext.current.applicationContext as TrazoApp).container

@Composable
private inline fun <reified VM : ViewModel> containerViewModel(key: String? = null, crossinline create: (AppContainer) -> VM): VM {
    val c = container()
    return viewModel(key = key, factory = viewModelFactory { initializer { create(c) } })
}

/**
 * Where the screens of the signed-in account keep what they loaded. It survives a rotation like the activity's own store, and is
 * emptied on signing out: the next account on the same phone never sees the previous one's screens.
 */
internal class AccountScreens : ViewModel(), ViewModelStoreOwner {
    override val viewModelStore = ViewModelStore()
    override fun onCleared() = viewModelStore.clear()
}

/** Top of the UI: chooses between loading, sign-in and the app. Premium is an optional screen inside the app. */
@Composable
fun AppRoot(actionType: String?, actionToken: String?, pushKind: String? = null, onPushHandled: () -> Unit = {}) {
    val c = container()
    val app: AppViewModel = containerViewModel { AppViewModel(it.auth, it.subscription, it.sessionEvents, it::signOut, it.plans::forgetCachedPlan, forgetAccount = it::forgetDeletedAccount) }
    val state by app.state.collectAsStateWithLifecycle()
    val screens: AccountScreens = viewModel()
    LaunchedEffect(state is AppState.SignedOut) { if (state is AppState.SignedOut) screens.viewModelStore.clear() }
    // A failure the app survived says which function is not available (and has already been reported as a ticket).
    val context = LocalContext.current
    LaunchedEffect(Unit) {
        Notices.events.collect { feature ->
            val text = if (feature == Notices.GENERIC) context.getString(R.string.notice_unavailable_generic)
            else context.getString(R.string.notice_unavailable, context.getString(feature))
            Toast.makeText(context, text, Toast.LENGTH_LONG).show()
        }
    }
    Surface(Modifier.fillMaxSize(), color = TrazoPalette.Background, contentColor = TrazoPalette.Text) {
        com.trazo.android.ui.common.UpdateGate(c.appVersions) {
            when (val s = state) {
                AppState.Loading -> LoadingBox(Modifier.safeDrawingPadding())
                AppState.SignedOut -> LoginScreen(c.auth, BuildConfig.GOOGLE_WEB_CLIENT_ID, actionType, actionToken, onSignedIn = app::onSignedIn)
                is AppState.Ready -> CompositionLocalProvider(LocalViewModelStoreOwner provides screens) {
                    com.trazo.android.ui.common.HealthGate(c.healthConsent) {
                        MainNavigation(s.user, s.status, onLogout = app::signOut, onAccountDeleted = app::onAccountDeleted, pushKind = pushKind, onPushHandled = onPushHandled)
                    }
                }
            }
        }
    }
}

/** One line whatever the text size: it shrinks to fit its tab. */
@Composable
internal fun TabLabel(text: String) {
    val style = MaterialTheme.typography.labelMedium
    androidx.compose.foundation.text.BasicText(
        text, maxLines = 1, style = style.copy(color = androidx.compose.material3.LocalContentColor.current, textAlign = androidx.compose.ui.text.style.TextAlign.Center),
        autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(minFontSize = 8.sp, maxFontSize = style.fontSize, stepSize = 0.5.sp)
    )
}

internal data class Tab(val route: String, val labelRes: Int, val iconRes: Int)

internal val TABS = listOf(
    Tab(Routes.PLAN, R.string.nav_plan, R.drawable.ic_tab_plan),
    Tab(Routes.PROGRESS, R.string.nav_progress, R.drawable.ic_tab_progress),
    Tab(Routes.COMMUNITY, R.string.nav_community, R.drawable.ic_tab_community),
    Tab(Routes.ACCOUNT, R.string.nav_account, R.drawable.ic_tab_account)
)

@Composable
private fun MainNavigation(user: UserSummary?, status: SubscriptionStatus?, onLogout: () -> Unit, onAccountDeleted: () -> Unit, pushKind: String? = null, onPushHandled: () -> Unit = {}) {
    val c = container()
    val nav = rememberNavController()
    val planVm: PlanViewModel = containerViewModel { container ->
        PlanViewModel(
            container.plans, container.researchConsent::archiveQuestion, unfinished = { withContext(Dispatchers.IO) { container.drafts.unfinished() } },
            keepOffline = container.exercises::keepForOffline
        )
    }
    // Bumped when a purchase is confirmed, so the account tab asks the backend again instead of showing the state it loaded earlier.
    var subscriptionVersion by rememberSaveable { mutableIntStateOf(0) }
    // What the backend said about the account when the app opened, refreshed when a purchase is confirmed. Null (unknown, e.g.
    // offline start) never blocks anything: the server has the last word and the onboarding handles its answer.
    var access by remember(status) { mutableStateOf(status) }
    // A free account that taps "automatic plan" is told what it can do instead of filling in the form to get a refusal.
    var premiumPrompt by rememberSaveable { mutableStateOf(false) }
    val route =nav.currentBackStackEntryAsState().value?.destination?.route
    // Where the person was before opening Account: it travels with a comment (the route pattern, never an id).
    var cameFrom by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(route) { if (route != null && route != Routes.ACCOUNT && route != Routes.FEEDBACK) cameFrom = route }
    val context = LocalContext.current
    // Signing in on another device: the language the user chose there is adopted here, and the screen is rebuilt in it.
    LaunchedEffect(user?.language) {
        if (c.language.adopt(user?.language)) {
            planVm.load()
            (context as? android.app.Activity)?.recreate()
        }
    }
    // Each start: is the phone's copy of the exercise catalog still the server's? It is what a plan is built from without a connection.
    LaunchedEffect(Unit) { guarded(R.string.feature_catalog) { c.exercises.syncCatalog() } }
    // The consent for health data may have been given or withdrawn on another phone, or still be waiting to be told to the server.
    LaunchedEffect(Unit) { guarded(R.string.feature_account) { c.healthConsent.refresh() } }
    val askNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    // The rest alert needs the same permission: asked (once) the first time a rest starts, when its use is obvious.
    val askRestNotifications: () -> Unit = {
        if (Build.VERSION.SDK_INT >= 33 && !c.pushConfig.permissionAsked && !PushNotifier.canPost(context)) {
            c.pushConfig.permissionAsked = true
            askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    // Push is an extra: register this phone once the user is in, and ask for the notification permission (once) only if the server has push on.
    LaunchedEffect(Unit) {
        guarded(R.string.feature_push) {
            val enabled = c.push.register()
            if (enabled && Build.VERSION.SDK_INT >= 33 && !c.pushConfig.permissionAsked && !PushNotifier.canPost(context)) {
                c.pushConfig.permissionAsked = true
                askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }
    // Tapping a notification opens where what it is about can be seen.
    LaunchedEffect(pushKind) {
        if (pushKind == null) return@LaunchedEffect
        guarded(R.string.feature_push) {
            if (PushKinds.opensAccount(pushKind)) nav.navigateTab(Routes.ACCOUNT)
            if (PushKinds.opensCommunity(pushKind)) nav.navigateTab(Routes.COMMUNITY)
            // An invitation link also opens the invitation itself.
            if (pushKind == PushKinds.GROUP_INVITE) nav.navigate(Routes.COMMUNITY_JOIN) { launchSingleTop = true }
        }
        onPushHandled()
    }
    if (premiumPrompt) PremiumRequiredDialog(
        onPremium = { premiumPrompt = false; nav.navigate(Routes.premium("onboarding")) },
        onManualPlan = { premiumPrompt = false; nav.navigate(Routes.MANUAL_PLAN) },
        onDismiss = { premiumPrompt = false }
    )
    // A tablet or a phone on its side: the tabs go to the side and the content keeps the width it was drawn for.
    val wide = LocalConfiguration.current.screenWidthDp >= WIDE_SCREEN_DP
    Scaffold(
        containerColor = TrazoPalette.Background,
        bottomBar = {
            if (!wide && route in TABS.map { it.route }) NavigationBar(containerColor = TrazoPalette.Sidebar) {
                TABS.forEach { tab ->
                    NavigationBarItem(
                        selected = route == tab.route,
                        onClick = { nav.navigateTab(tab.route) },
                        icon = { Icon(painterResource(tab.iconRes), contentDescription = null) },
                        label = { TabLabel(stringResource(tab.labelRes)) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = TrazoPalette.Text, selectedTextColor = TrazoPalette.Text,
                            unselectedIconColor = TrazoPalette.TextSecondary, unselectedTextColor = TrazoPalette.TextSecondary,
                            indicatorColor = TrazoPalette.SecondaryButton
                        )
                    )
                }
            }
        }
    ) { padding ->
        // The insets applied here are consumed, so the top bars and screens inside do not leave the status bar's space again.
        Row(Modifier.padding(padding).consumeWindowInsets(padding)) {
            if (wide && route in TABS.map { it.route }) NavigationRail(containerColor = TrazoPalette.Sidebar) {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    TABS.forEach { tab ->
                        NavigationRailItem(
                            selected = route == tab.route,
                            onClick = { nav.navigateTab(tab.route) },
                            icon = { Icon(painterResource(tab.iconRes), contentDescription = null) },
                            label = { TabLabel(stringResource(tab.labelRes)) },
                            colors = NavigationRailItemDefaults.colors(
                                selectedIconColor = TrazoPalette.Text, selectedTextColor = TrazoPalette.Text,
                                unselectedIconColor = TrazoPalette.TextSecondary, unselectedTextColor = TrazoPalette.TextSecondary,
                                indicatorColor = TrazoPalette.SecondaryButton
                            )
                        )
                    }
                }
            }
            Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.TopCenter) {
            Box(Modifier.widthIn(max = CONTENT_MAX_WIDTH).fillMaxSize()) {
            CompositionLocalProvider(LocalOfflineCopy provides c.offlineCache.serving, LocalExerciseHistory provides c.plans::progress, com.trazo.android.ui.catalog.LocalExerciseNotes provides c.notes) {
            NavHost(nav, startDestination = Routes.PLAN) {
                composable(Routes.PLAN) {
                    val state by planVm.state.collectAsStateWithLifecycle()
                    // The week may have changed (a workout was logged, a plan was created): refresh when coming back.
                    LaunchedEffect(Unit) { if (!state.loading && state.week != null) planVm.load() }
                    // Read here and not only by the card: the recovery line depends on it even when the card is scrolled away.
                    val holds: PainHoldsViewModel = containerViewModel(key = "pain-holds") { PainHoldsViewModel(it.plans) }
                    val holdsState by holds.state.collectAsStateWithLifecycle()
                    val delivered by c.plans.delivered.collectAsStateWithLifecycle()
                    LaunchedEffect(delivered) { holds.load() }
                    PlanScreen(
                        planVm,
                        onOpenSession = { nav.navigate(Routes.session(it)) },
                        onOverview = { nav.navigate(Routes.OVERVIEW) },
                        onHistory = { nav.navigate(Routes.HISTORY) },
                        onAdjustments = { nav.navigate(Routes.ADJUSTMENTS) },
                        onBlock = { nav.navigate(Routes.BLOCK) },
                        onEditPlan = { nav.navigate(Routes.MANUAL_EDIT) },
                        onCreatePlan = { if (access?.canUpgrade == true) premiumPrompt = true else nav.navigate(Routes.ONBOARDING) },
                        onCreateManualPlan = { nav.navigate(Routes.MANUAL_PLAN) },
                        onPrograms = { nav.navigate(Routes.PROGRAMS) },
                        onCatalog = { nav.navigate(Routes.CATALOG) },
                        onResumeWorkout = { nav.navigate(Routes.workout(it)) },
                        onPremium = { nav.navigate(Routes.premium("plan")) },
                        onSendPending = { planVm.sendPending() },
                        autoNeedsPremium = access?.canUpgrade == true,
                        painHolds = { PainHoldsCard(holds, version = delivered, onLifted = { planVm.load() }) },
                        nothingHeld = holdsState.nothingHeld,
                        recap = {
                            val recapVm: com.trazo.android.ui.journal.RecapViewModel = containerViewModel { com.trazo.android.ui.journal.RecapViewModel(it.journal) }
                            com.trazo.android.ui.journal.WeekRecap(recapVm, version = delivered, onOpen = { nav.navigateTab(Routes.PROGRESS) })
                        },
                        weekExtra = { week ->
                            com.trazo.android.ui.energy.WeekActivities(c.energy, week.weekStart, week.weekEnd, onActivities = { nav.navigate(Routes.ACTIVITIES) })
                            com.trazo.android.ui.account.ResearchCard(c.researchPrompt)
                        }
                    )
                }
                composable(Routes.CATALOG) {
                    val vm: CatalogViewModel = containerViewModel { CatalogViewModel(it.exercises) }
                    CatalogScreen(vm, onOpen = { nav.navigate(Routes.exercise(it)) }, onBack = { nav.popBackStack() })
                }
                composable(Routes.COMMUNITY) {
                    val vm: CommunityHomeViewModel = containerViewModel { CommunityHomeViewModel(it.community, it.pendingGroupInvite) }
                    CommunityHomeScreen(
                        vm,
                        onGroup = { nav.navigate(Routes.group(it)) },
                        onChallenge = { group, id -> nav.navigate(Routes.challenge(group, id)) },
                        onCreate = { nav.navigate(Routes.COMMUNITY_CREATE) },
                        onJoin = { nav.navigate(Routes.COMMUNITY_JOIN) },
                        onSettings = { nav.navigate(Routes.COMMUNITY_SETTINGS) }
                    )
                }
                composable(Routes.COMMUNITY_CREATE) {
                    val vm: CreateGroupViewModel = containerViewModel { CreateGroupViewModel(it.community) }
                    LaunchedEffect(Unit) { vm.load() }
                    CreateGroupScreen(vm, onBack = { nav.popBackStack() }, onCreated = { nav.popBackStack(); nav.navigate(Routes.group(it)) })
                }
                composable(Routes.COMMUNITY_JOIN) {
                    val vm: JoinGroupViewModel = containerViewModel { JoinGroupViewModel(it.community, it.pendingGroupInvite) }
                    JoinGroupScreen(vm, onBack = { nav.popBackStack() }, onJoined = { nav.popBackStack(); nav.navigate(Routes.group(it)) })
                }
                composable(Routes.COMMUNITY_SETTINGS) {
                    val vm: CommunitySettingsViewModel = containerViewModel { CommunitySettingsViewModel(it.community) }
                    CommunitySettingsScreen(vm, onBack = { nav.popBackStack() })
                }
                composable(Routes.GROUP, listOf(navArgument("id") { type = NavType.StringType })) { entry ->
                    val id = entry.arguments?.getString("id").orEmpty()
                    val vm: GroupViewModel = containerViewModel(key = "group-$id") { GroupViewModel(it.community, id) }
                    GroupScreen(vm, onBack = { nav.popBackStack() }, onInvites = { nav.navigate(Routes.groupInvites(id)) }, onChallenge = { nav.navigate(Routes.challenge(id, it)) })
                }
                composable(Routes.GROUP_INVITES, listOf(navArgument("id") { type = NavType.StringType })) { entry ->
                    val id = entry.arguments?.getString("id").orEmpty()
                    val vm: InvitesViewModel = containerViewModel(key = "invites-$id") { InvitesViewModel(it.community, id) }
                    InvitesScreen(vm, onBack = { nav.popBackStack() })
                }
                composable(Routes.CHALLENGE, listOf(navArgument("id") { type = NavType.StringType }, navArgument("challenge") { type = NavType.StringType })) { entry ->
                    val group = entry.arguments?.getString("id").orEmpty()
                    val id = entry.arguments?.getString("challenge").orEmpty()
                    val vm: ChallengeViewModel = containerViewModel(key = "challenge-$id") { ChallengeViewModel(it.community, group, id) }
                    // Whether this person administers the group, as the group screen under this one was told.
                    val groupVm: GroupViewModel = containerViewModel(key = "group-$group") { GroupViewModel(it.community, group) }
                    val groupState by groupVm.state.collectAsStateWithLifecycle()
                    LaunchedEffect(Unit) { if (groupState.data == null) groupVm.load() }
                    ChallengeScreen(vm, isAdmin = groupState.data?.group?.me?.isAdmin == true, onBack = { nav.popBackStack() })
                }
                composable(Routes.ACCOUNT) {
                    val vm: AccountViewModel = containerViewModel { AccountViewModel(it.subscription, it.plans, it.researchConsent::archiveQuestion) }
                    val planState by planVm.state.collectAsStateWithLifecycle()
                    LaunchedEffect(subscriptionVersion) { if (subscriptionVersion > 0) vm.load() }
                    // The app can reach a phone before the server it needs: the import is offered only once the server answers for it.
                    val importOffered by androidx.compose.runtime.produceState(false) { value = com.trazo.android.data.net.apiCall { c.historyImport.summary() } is com.trazo.android.data.net.ApiResult.Success }
                    val openImport: (() -> Unit)? = if (importOffered) ({ nav.navigate(Routes.HISTORY_IMPORT) }) else null
                    AccountScreen(vm, c.auth, c.language, c.theme, user, hasPlan = planState.week != null || planState.plan != null, generatedPlan = planState.plan?.origin == "Generated", planId = planState.week?.planId ?: planState.plan?.id, onLogout = onLogout, onPremium = { nav.navigate(Routes.premium("account")) }, onPlanArchived = { planVm.load(); nav.navigateTab(Routes.PLAN) }, onLanguageChanged = { planVm.load() }, onReferrals = { nav.navigate(Routes.REFERRALS) }, onFeedback = { nav.navigate(Routes.FEEDBACK) }, onEnergy = { nav.navigate(Routes.ENERGY) }, onImport = openImport, onDeleteAccount = { nav.navigate(Routes.DELETE_ACCOUNT) }, onCatalog = { nav.navigate(Routes.CATALOG) }, health = { com.trazo.android.ui.account.HealthSection(c.healthConsent, onWithdrawn = { planVm.load() }) }, research = { com.trazo.android.ui.account.ResearchSection(c.researchPrompt) }, dataExport = {
                        val export: com.trazo.android.ui.account.DataExportViewModel = containerViewModel { com.trazo.android.ui.account.DataExportViewModel(it.dataExport) }
                        com.trazo.android.ui.account.DataExportSection(export)
                    })
                }
                composable(Routes.HISTORY_IMPORT) {
                    val vm: com.trazo.android.ui.account.HistoryImportViewModel = containerViewModel { com.trazo.android.ui.account.HistoryImportViewModel(it.historyImport, it.exercises) }
                    com.trazo.android.ui.account.HistoryImportScreen(vm, onBack = { nav.popBackStack() })
                }
                composable(Routes.DELETE_ACCOUNT) {
                    val vm: com.trazo.android.ui.account.DeleteAccountViewModel = containerViewModel { com.trazo.android.ui.account.DeleteAccountViewModel(it.account) }
                    com.trazo.android.ui.account.DeleteAccountScreen(vm, c.auth, onBack = { nav.popBackStack() }, onDeleted = onAccountDeleted)
                }
                composable(Routes.FEEDBACK) {
                    val vm: com.trazo.android.ui.account.FeedbackViewModel = containerViewModel {
                        com.trazo.android.ui.account.FeedbackViewModel(it.feedback, cameFrom, "${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE}")
                    }
                    com.trazo.android.ui.account.FeedbackScreen(vm, onBack = { nav.popBackStack() })
                }
                composable(Routes.REFERRALS) {
                    val vm: com.trazo.android.ui.referral.ReferralViewModel = containerViewModel { com.trazo.android.ui.referral.ReferralViewModel(it.referrals) }
                    com.trazo.android.ui.referral.ReferralScreen(vm, onBack = { nav.popBackStack() })
                }
                composable(Routes.ONBOARDING) {
                    val milestone = rememberCoroutineScope()
                    val vm: OnboardingViewModel = containerViewModel { OnboardingViewModel(it.plans) }
                    OnboardingScreen(vm, onBack = { nav.popBackStack() }, onPremium = { nav.navigate(Routes.premium("onboarding")) }, onManualPlan = { nav.popBackStack(); nav.navigate(Routes.MANUAL_PLAN) }, onCreated = { milestone.launch { c.referrals.onboardingCompleted() }; planVm.load(); nav.popBackStack() })
                }
                composable(Routes.PROGRAMS) {
                    val vm: com.trazo.android.ui.onboarding.ProgramsViewModel = containerViewModel { com.trazo.android.ui.onboarding.ProgramsViewModel(it.plans) }
                    com.trazo.android.ui.onboarding.ProgramsScreen(vm, onBack = { nav.popBackStack() }, onOpen = { nav.navigate(Routes.program(it)) })
                }
                composable(Routes.PROGRAM) { entry ->
                    val id = entry.arguments?.getString("id").orEmpty()
                    val vm: OnboardingViewModel = containerViewModel(key = "program-$id") { OnboardingViewModel(it.plans, id) }
                    OnboardingScreen(vm, onBack = { nav.popBackStack() }, onPremium = { nav.navigate(Routes.premium("onboarding")) }, onManualPlan = { nav.navigate(Routes.MANUAL_PLAN) }, onCreated = { planVm.load(); nav.popBackStack(Routes.PLAN, false) })
                }
                composable(Routes.MANUAL_PLAN) {
                    val vm: ManualPlanViewModel = containerViewModel { ManualPlanViewModel(it.plans, it.exercises, drafts = it.manualDraft) }
                    ManualPlanScreen(vm, onBack = { nav.popBackStack() }, onCreated = { planVm.load(); nav.popBackStack() })
                }
                composable(Routes.MANUAL_EDIT) {
                    val vm: ManualPlanViewModel = containerViewModel(key = "manual-edit") { ManualPlanViewModel(it.plans, it.exercises, editing = true) }
                    ManualPlanScreen(vm, onBack = { nav.popBackStack() }, onCreated = { planVm.load(); nav.popBackStack() })
                }
                composable(Routes.PREMIUM, listOf(navArgument("source") { type = NavType.StringType; defaultValue = "other" })) { entry ->
                    val source = entry.arguments?.getString("source").orEmpty()
                    var counted by rememberSaveable { mutableStateOf(false) }
                    LaunchedEffect(Unit) { if (!counted) { counted = true; guarded(R.string.feature_analytics) { c.analytics.paywallViewed(source) } } }
                    val vm: PaywallViewModel = containerViewModel { PaywallViewModel(it.billing, user?.id, onAccess = { access = it; subscriptionVersion++; planVm.load(); nav.popBackStack() }) }
                    PaywallScreen(vm, onClose = { nav.popBackStack() })
                }
                composable(Routes.OVERVIEW) {
                    val loadVm: LoadViewModel = containerViewModel { LoadViewModel(it.plans) }
                    PlanOverviewScreen(planVm, loadVm, onBack = { nav.popBackStack() }, onChangeDays = { nav.navigate(Routes.TRAINING_DAYS) })
                }
                composable(Routes.TRAINING_DAYS) {
                    val vm: com.trazo.android.ui.plan.TrainingDaysViewModel = containerViewModel { com.trazo.android.ui.plan.TrainingDaysViewModel(it.plans) }
                    com.trazo.android.ui.plan.TrainingDaysScreen(vm, onBack = { nav.popBackStack() }, onSaved = { planVm.load(); nav.popBackStack() })
                }
                composable(Routes.BLOCK) {
                    val vm: BlockViewModel = containerViewModel { BlockViewModel(it.plans) }
                    BlockScreen(vm, onBack = { nav.popBackStack() })
                }
                composable(Routes.PROGRESS) {
                    val vm: com.trazo.android.ui.progress.ProgressViewModel = containerViewModel { com.trazo.android.ui.progress.ProgressViewModel(it.plans) }
                    com.trazo.android.ui.journal.ProgressHub(
                        overview = {
                            com.trazo.android.ui.progress.ProgressScreen(vm, onOpenSession = { nav.navigate(Routes.session(it)) }, energy = {
                                com.trazo.android.ui.energy.EnergyProgressCard(c.energy, onBodyData = { nav.navigate(Routes.ENERGY) }, onActivities = { nav.navigate(Routes.ACTIVITIES) })
                            })
                        },
                        journal = {
                            val journalVm: com.trazo.android.ui.journal.JournalViewModel = containerViewModel { com.trazo.android.ui.journal.JournalViewModel(it.journal) }
                            com.trazo.android.ui.journal.JournalContent(journalVm, onOpen = { nav.navigate(Routes.journalWorkout(it)) })
                        },
                        analysis = {
                            val analysisVm: com.trazo.android.ui.journal.AnalysisViewModel = containerViewModel { com.trazo.android.ui.journal.AnalysisViewModel(it.journal) }
                            com.trazo.android.ui.journal.AnalysisContent(analysisVm)
                        },
                        profile = {
                            val profileVm: com.trazo.android.ui.journal.ProfileViewModel = containerViewModel { com.trazo.android.ui.journal.ProfileViewModel(it.journal) }
                            com.trazo.android.ui.journal.ProfileContent(profileVm, user?.displayName)
                        }
                    )
                }
                composable(Routes.JOURNAL_WORKOUT, listOf(navArgument("id") { type = NavType.StringType })) { entry ->
                    val id = entry.arguments?.getString("id").orEmpty()
                    val vm: com.trazo.android.ui.journal.WorkoutDetailViewModel = containerViewModel(key = "journal-$id") { com.trazo.android.ui.journal.WorkoutDetailViewModel(it.journal, id) }
                    com.trazo.android.ui.journal.WorkoutDetailScreen(vm, onBack = { nav.popBackStack() })
                }
                composable(Routes.ENERGY) {
                    val vm: com.trazo.android.ui.energy.BodyDataViewModel = containerViewModel { com.trazo.android.ui.energy.BodyDataViewModel(it.energy, it.healthConsent) }
                    com.trazo.android.ui.energy.BodyDataScreen(vm, onBack = { nav.popBackStack() }, onActivities = { nav.navigate(Routes.ACTIVITIES) })
                }
                composable(Routes.ACTIVITIES) {
                    val vm: com.trazo.android.ui.energy.ActivitiesViewModel = containerViewModel { com.trazo.android.ui.energy.ActivitiesViewModel(it.energy) }
                    com.trazo.android.ui.energy.ActivitiesScreen(vm, onBack = { nav.popBackStack() }, onBodyData = { nav.navigate(Routes.ENERGY) })
                }
                composable(Routes.ADJUSTMENTS) {
                    val vm: AdaptationsViewModel = containerViewModel { AdaptationsViewModel(it.plans) }
                    AdaptationsScreen(vm, onBack = { nav.popBackStack() })
                }
                composable(Routes.HISTORY) {
                    val vm: HistoryViewModel = containerViewModel { HistoryViewModel(it.plans) }
                    HistoryScreen(vm, onBack = { nav.popBackStack() }, onOpen = { nav.navigate(Routes.session(it)) })
                }
                composable(Routes.SESSION_EDIT) { entry ->
                    val id = entry.arguments?.getString("id").orEmpty()
                    val vm: ManualPlanViewModel = containerViewModel(key = "session-edit-$id") { ManualPlanViewModel(it.plans, it.exercises, sessionId = id) }
                    ManualPlanScreen(vm, onBack = { nav.popBackStack() }, onCreated = { planVm.load(); nav.popBackStack() })
                }
                composable(Routes.SESSION, listOf(navArgument("id") { type = NavType.StringType })) { entry ->
                    val id = entry.arguments?.getString("id").orEmpty()
                    val vm: SessionViewModel = containerViewModel(key = "session-$id") { SessionViewModel(it.plans, it.exercises, id, it.drafts) }
                    val loadAdvice: LoadAdviceViewModel = containerViewModel(key = "load-advice-$id") { LoadAdviceViewModel(it.plans) }
                    SessionScreen(vm, c.plans.week, id, lookup = c.plans::session, onBack = { nav.popBackStack() }, onPremium = { nav.navigate(Routes.premium("session")) }, onStart = { nav.navigate(Routes.workout(id)) }, onExercise = { nav.navigate(Routes.exercise(it)) }, onEdit = { nav.navigate(Routes.sessionEdit(id)) }, energy = { com.trazo.android.ui.energy.SessionEnergyLine(c.energy, id, it.log) }, painHolds = {
                        val holds: PainHoldsViewModel = containerViewModel(key = "pain-holds") { PainHoldsViewModel(it.plans) }
                        PainHoldsCard(holds)
                    }, loadAdvice = loadAdvice)
                }
                composable(Routes.WORKOUT, listOf(navArgument("id") { type = NavType.StringType })) { entry ->
                    val id = entry.arguments?.getString("id").orEmpty()
                    val vm: WorkoutViewModel = containerViewModel(key = "workout-$id") { WorkoutViewModel(it.plans, it.drafts, id, exercises = it.exercises, alarms = it.restAlarms) }
                    val loadAdvice: LoadAdviceViewModel = containerViewModel(key = "load-advice-done-$id") { LoadAdviceViewModel(it.plans) }
                    // Without notifications there is no alert to be late, so the offer waits for them.
                    val exactAlarm = remember {
                        com.trazo.android.rest.ExactAlarmOffer(
                            isDue = { !c.exactAlarmChoice.declined && !c.restAlarms.canBeExact() && PushNotifier.canPost(context) },
                            allow = { com.trazo.android.rest.openExactAlarmSettings(context) },
                            decline = { c.exactAlarmChoice.declined = true }
                        )
                    }
                    WorkoutScreen(needsPremium = access?.canUpgrade == true, viewModel = vm, energy = { com.trazo.android.ui.energy.SessionEnergyLine(c.energy, id, Unit) }, onRestStarted = askRestNotifications, exactAlarm = exactAlarm, loadAdvice = loadAdvice, onExit = { planVm.load(); nav.popBackStack(Routes.PLAN, inclusive = false) }, onExercise = { nav.navigate(Routes.exercise(it)) })
                }
                composable(Routes.EXERCISE, listOf(navArgument("id") { type = NavType.StringType })) { entry ->
                    val id = entry.arguments?.getString("id").orEmpty()
                    val vm: ExerciseDetailViewModel = containerViewModel(key = "exercise-$id") { ExerciseDetailViewModel(it.exercises, id) }
                    ExerciseDetailScreen(vm, onBack = { nav.popBackStack() })
                }
            }
            }
            }
            }
        }
    }
}

/** From this width on, the window is treated as a tablet's (or a phone on its side). */
private const val WIDE_SCREEN_DP = 600
private val CONTENT_MAX_WIDTH = 640.dp

private fun NavHostController.navigateTab(route: String) = navigate(route) {
    popUpTo(Routes.PLAN) { saveState = true }
    launchSingleTop = true
    restoreState = true
}
