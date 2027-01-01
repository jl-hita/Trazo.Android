package com.trazo.android

import android.app.Application
import android.content.Context
import com.trazo.android.auth.AuthApi
import com.trazo.android.auth.AuthRepository
import com.trazo.android.auth.SecureTokenStore
import com.trazo.android.data.api.ExercisesApi
import com.trazo.android.data.api.PlansApi
import com.trazo.android.data.api.SubscriptionApi
import com.trazo.android.data.repo.AnalyticsRepository
import com.trazo.android.data.local.JsonFileStore
import com.trazo.android.data.local.KeystoreKey
import com.trazo.android.data.sync.WorkManagerSyncScheduler
import com.trazo.android.push.PushApi
import com.trazo.android.push.PushConfigStore
import com.trazo.android.push.PushRegistrar
import com.trazo.android.push.SharedPreferencesPushConfigStore
import com.trazo.android.data.local.PendingLogQueue
import com.trazo.android.data.local.PlanCache
import com.trazo.android.data.local.WorkoutDraftStore
import com.trazo.android.data.net.NetworkModule
import com.trazo.android.diagnostics.CrashUploader
import com.trazo.android.diagnostics.Diagnostics
import com.trazo.android.diagnostics.launchGuarded
import kotlinx.coroutines.CancellationException
import com.trazo.android.diagnostics.DiagnosticsApi
import com.trazo.android.diagnostics.ErrorReporter
import com.trazo.android.diagnostics.PendingErrorStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import com.trazo.android.data.net.SessionEvents
import com.trazo.android.data.repo.BillingRepository
import com.trazo.android.data.repo.ExerciseRepository
import com.trazo.android.data.repo.PlanRepository
import com.trazo.android.data.repo.PlayBillingRepository
import com.trazo.android.data.repo.SubscriptionRepository
import java.io.File

/**
 * Manual dependency injection. The graph is small (one network module, four repositories) and Hilt would add an annotation
 * processor and build time for no gain; every class takes its dependencies in the constructor, so tests build them by hand.
 */
class AppContainer(context: Context) {
    private val appContext = context.applicationContext
    private val owner = com.trazo.android.data.local.SharedPreferencesOwnerStore(appContext)
    val tokens: com.trazo.android.auth.TokenStore =
        com.trazo.android.data.local.OwnedTokenStore(SecureTokenStore(appContext), owner) { clearAccountData() }
    val sessionEvents = SessionEvents()

    init {
        val baseUrl = BuildConfig.API_BASE_URL
        require(if (BuildConfig.DEBUG) baseUrl.startsWith("https://") || baseUrl.startsWith("http://") else baseUrl.startsWith("https://")) {
            "Las compilaciones release requieren HTTPS; HTTP solo está permitido en debug."
        }
    }

    private val localCipher = KeystoreKey.cipher()
    val offlineCache = java.io.File(appContext.filesDir, "offline").let { dir ->
        com.trazo.android.data.net.OfflineCache(dir, JsonFileStore(dir, cipher = localCipher))
    }
    private val network = NetworkModule(BuildConfig.API_BASE_URL, tokens, sessionEvents, offline = offlineCache)

    // The week cache, queued logs and drafts all live in filesDir: the system drops cacheDir when space is short, and the cache is
    // what lets a workout happen without a connection.
    // All three are encrypted with a Keystore key: they hold the user's training data.
    private val cacheStore = JsonFileStore(File(appContext.filesDir, "plan"), network.gson, localCipher)
    private val queueStore = JsonFileStore(File(appContext.filesDir, "pending"), network.gson, localCipher, keepUnreadable = true)
    private val draftStore = JsonFileStore(File(appContext.filesDir, "drafts"), network.gson, localCipher)
    val drafts = WorkoutDraftStore(draftStore)
    val manualDraft: com.trazo.android.ui.manual.ManualDraftStore = com.trazo.android.ui.manual.FileManualDraftStore(draftStore)
    val restAlarms: com.trazo.android.rest.RestAlarmScheduler = com.trazo.android.rest.AndroidRestAlarmScheduler(appContext)
    val exactAlarmChoice by lazy { com.trazo.android.rest.ExactAlarmChoice(appContext) }

    /** Sends crashes and unexpected errors to the backend as anonymous tickets (see [ErrorReporter]). */
    val errorReporter = ErrorReporter(
        PendingErrorStore(File(appContext.filesDir, "error-reports")),
        network.createAnonymous(DiagnosticsApi::class.java),
        "${BuildConfig.VERSION_NAME}+${BuildConfig.VERSION_CODE}",
        CoroutineScope(SupervisorJob() + Dispatchers.IO)
    )

    /** The oldest version the server still supports and the newer one Play offers (see [com.trazo.android.ui.common.UpdateGate]). */
    val appVersions = com.trazo.android.data.repo.AppVersionRepository(
        network.createAnonymous(com.trazo.android.data.api.AppVersionApi::class.java),
        com.trazo.android.data.repo.SharedPreferencesAppVersionStore(appContext),
        com.trazo.android.data.repo.PlayStoreUpdates(appContext), BuildConfig.VERSION_CODE
    )

    val journal = com.trazo.android.data.repo.JournalRepository(network.create(com.trazo.android.data.api.JournalApi::class.java))

    val feedback: com.trazo.android.data.api.FeedbackApi = network.create(com.trazo.android.data.api.FeedbackApi::class.java)

    val exerciseNotes = com.trazo.android.data.repo.ExerciseNotesRepository(
        network.create(com.trazo.android.data.api.ExerciseNotesApi::class.java),
        // Written by the person and maybe not sent yet: encrypted, and never dropped because it cannot be read.
        JsonFileStore(File(appContext.filesDir, "exercise-notes"), network.gson, localCipher, keepUnreadable = true)
    )
    private val noteScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val notes = com.trazo.android.ui.catalog.ExerciseNotes(exerciseNotes, noteScope) { id, text ->
        noteScope.launchGuarded(R.string.feature_catalog) { exerciseNotes.save(id, text) }
    }
    val historyImport: com.trazo.android.data.api.HistoryImportApi = network.create(com.trazo.android.data.api.HistoryImportApi::class.java)

    val dataExport: com.trazo.android.data.api.ExportApi = network.create(com.trazo.android.data.api.ExportApi::class.java)

    /** Private groups: nothing of them is stored on the phone. */
    val community = com.trazo.android.data.community.CommunityRepository(network.create(com.trazo.android.data.community.CommunityApi::class.java))
    val pendingGroupInvite = com.trazo.android.data.community.SharedPreferencesPendingGroupInviteStore(appContext)

    /** The invitation code waiting for a registration (from a link or the Play install referrer). */
    val pendingReferral = com.trazo.android.data.referral.SharedPreferencesPendingReferralStore(appContext)
    val auth = AuthRepository(network.create(AuthApi::class.java), tokens, pendingReferral, network.renewer)
    val referrals = com.trazo.android.data.referral.ReferralRepository(network.create(com.trazo.android.data.referral.ReferralApi::class.java))
    private val referralAnonymous = network.createAnonymous(com.trazo.android.data.referral.ReferralAnonymousApi::class.java)
    val theme = com.trazo.android.data.local.ThemeSettings(com.trazo.android.data.local.SharedPreferencesThemeStore(appContext))
    val language = com.trazo.android.data.repo.LanguageRepository(network.create(com.trazo.android.data.api.AccountApi::class.java), com.trazo.android.data.local.SharedPreferencesLanguageStore(appContext))
    val account = com.trazo.android.data.repo.AccountRepository(network.create(com.trazo.android.data.api.AccountApi::class.java))
    val plans: PlanRepository = PlanRepository(network.create(PlansApi::class.java), PlanCache(cacheStore), PendingLogQueue(queueStore), clearDrafts = drafts::clear, sync = WorkManagerSyncScheduler(appContext),
        // Never over what the user typed since: the draft is only rebuilt when there is none.
        restoreDraft = { log ->
            if (drafts.load(log.sessionId) == null) drafts.save(
                log.sessionId, com.trazo.android.ui.workout.WorkoutViewModel.draftOf(log.request),
                log.request.muscleFeedback.orEmpty(), com.trazo.android.ui.workout.WorkoutViewModel.discomfortOf(log.request),
                form = com.trazo.android.ui.workout.WorkoutViewModel.formOf(log.request), loadAnswers = log.request.loadAnswers.orEmpty()
            )
        },
        restoreSets = { session, log ->
            drafts.save(
                session.id, com.trazo.android.ui.workout.WorkoutViewModel.draftOf(log), session = session,
                discomfort = com.trazo.android.ui.workout.WorkoutViewModel.marksOf(log),
                form = com.trazo.android.ui.workout.WorkoutViewModel.formOf(log)
            )
        },
        forgetDraftHealthData = drafts::forgetHealthData,
        startedDrafts = { drafts.unfinished().map { it.id } },
        deleteDraft = drafts::delete, beforeHealthData = { healthConsent.sync() },
        pendingPlanStore = com.trazo.android.data.local.PendingPlanStore(
            JsonFileStore(File(appContext.filesDir, "pending-plan"), network.gson, localCipher, keepUnreadable = true)
        ))
    val researchConsent = com.trazo.android.data.repo.ResearchConsentRepository(
        network.create(com.trazo.android.data.api.AccountApi::class.java)
    )
    private val researchPromptStore = com.trazo.android.data.repo.SharedPreferencesResearchPromptStore(appContext)
    val researchPrompt by lazy {
        com.trazo.android.data.repo.ResearchPrompt(
            // Free for everyone, or Premium given away: nobody who pays is asked here.
            freePremium = {
                val status = (subscription.status() as? com.trazo.android.data.net.ApiResult.Success)?.value
                status != null && (!status.enforced || status.source == "promo")
            },
            consent = researchConsent::read, save = researchConsent::set, store = researchPromptStore,
            retry = com.trazo.android.data.sync.WorkManagerResearchScheduler(appContext)
        )
    }
    val healthConsent: com.trazo.android.data.repo.HealthConsentRepository = com.trazo.android.data.repo.HealthConsentRepository(
        network.create(com.trazo.android.data.api.AccountApi::class.java), com.trazo.android.data.repo.SharedPreferencesHealthConsentStore(appContext),
        beforeWithdraw = { plans.flushPending() }, afterWithdraw = { plans.forgetHealthData(); offlineCache.clear() }
    )

    /** Everything stored on this phone for the signed-in account, except the session token. */
    fun clearAccountData() {
        plans.clearLocal()
        // Nothing of the account stays on the home screen.
        CoroutineScope(Dispatchers.IO).launchGuarded { com.trazo.android.widget.TodayWidget.refresh(appContext) }
        offlineCache.clear()
        exerciseNotes.clear()
        exerciseCache.clear()
        healthConsent.clear()
        researchPromptStore.clear()
        // A card drawn to be shared holds training figures.
        File(appContext.cacheDir, "share").deleteRecursively()
        owner.set(null)
    }

    private val exerciseCache = com.trazo.android.data.local.ExerciseCache(
        com.trazo.android.data.local.JsonFileStore(java.io.File(appContext.filesDir, "exercise-cache"))
    )
    val exercises = ExerciseRepository(
        network.create(ExercisesApi::class.java), BuildConfig.API_BASE_URL, exerciseCache,
        catalog = com.trazo.android.data.local.CatalogStore(
            com.trazo.android.data.local.JsonFileStore(java.io.File(appContext.filesDir, "exercise-catalog"))
        )
    )
    val energy: com.trazo.android.data.api.EnergyApi = network.create(com.trazo.android.data.api.EnergyApi::class.java)
    val subscription = SubscriptionRepository(network.create(SubscriptionApi::class.java))
    val analytics = AnalyticsRepository(network.create(com.trazo.android.data.api.AnalyticsApi::class.java))

    /** Created on first use: nothing talks to Google Play while the backend does not require a subscription. */
    val billing: BillingRepository by lazy { PlayBillingRepository(appContext, subscription, BuildConfig.BILLING_PRODUCT_ID) }

    /** Push notifications: Firebase is started with options the API serves (set by the superadmin), not built into the app. */
    val pushConfig: PushConfigStore = SharedPreferencesPushConfigStore(appContext)
    val push = PushRegistrar(appContext, network.create(PushApi::class.java), pushConfig)
    private val pushScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Used by the messaging service when Firebase issues a new token while the app is not in the foreground. */
    fun registerPushIfSignedIn() {
        pushScope.launchGuarded(R.string.feature_push) { if (auth.hasStoredSession()) push.register() }
    }

    /**
     * First launch only: reads the Google Play install referrer and keeps the invitation code it carries until the person registers.
     * Best effort; a missing referrer (not installed from a link, another store) is normal.
     */
    suspend fun readInstallReferrer() {
        if (pendingReferral.installReferrerChecked()) return
        val raw = com.trazo.android.data.referral.InstallReferrerReader.read(appContext)
        val code = com.trazo.android.data.referral.ReferralCodes.fromInstallReferrer(raw)
        val campaign = com.trazo.android.data.referral.CampaignCodes.fromInstallReferrer(raw)
        pendingReferral.markInstallReferrerChecked()
        if (campaign != null) {
            pendingReferral.saveCampaign(campaign)
            referralAnonymous.campaignInstallReferrer(com.trazo.android.data.referral.InstallCampaignRequest(campaign)) // counts an attributable install; ignored if it fails
        }
        if (code != null) {
            pendingReferral.save(code, com.trazo.android.data.referral.ReferralSource.INSTALL_REFERRER)
            referralAnonymous.installReferrer(com.trazo.android.data.referral.InstallReferrerRequest(code)) // counts an attributable install; ignored if it fails
        }
    }

    /** The account no longer exists: there is nothing to tell the server, only this phone to clean. */
    fun forgetDeletedAccount() {
        pushScope.launchGuarded(R.string.feature_push) { push.forget() }
        tokens.clear()
        clearAccountData()
        pendingGroupInvite.clear()
    }

    /** Ends the session and removes everything stored for the account: token, cached week, queued logs and drafts. */
    suspend fun signOut() {
        // Before the logout, while the session still authorizes the call: this phone stops receiving this user's notices.
        // Best effort: signing out must always finish, but what failed is reported.
        try { push.unregister() } catch (e: CancellationException) { throw e } catch (e: Exception) { Diagnostics.report(e) }
        try { auth.logout() } catch (e: CancellationException) { throw e } catch (e: Exception) { Diagnostics.report(e) }
        tokens.clear()
        clearAccountData()
        pendingGroupInvite.clear()
    }
}

class TrazoApp : Application() {
    lateinit var container: AppContainer
        private set

    /** A change of the device configuration resets the default locale too; the background work reads it without any activity. */
    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        com.trazo.android.data.local.AppLocale.apply(com.trazo.android.data.local.SharedPreferencesLanguageStore(this).choice())
    }

    override fun onCreate() {
        super.onCreate()
        // Before anything reads the locale (labels, API headers): the language the user chose, if any.
        com.trazo.android.data.local.AppLocale.apply(com.trazo.android.data.local.SharedPreferencesLanguageStore(this).choice())
        // First of all, before the container is built: a crash while building it (Keystore, network...) must be stored too.
        // Crashes are stored on the spot and sent on the next start; handled-but-unexpected errors come in through Diagnostics.
        ErrorReporter.installCrashHandler(PendingErrorStore(File(filesDir, "error-reports")), CrashUploader(BuildConfig.API_BASE_URL, "${BuildConfig.VERSION_NAME}+${BuildConfig.VERSION_CODE}"))
        com.trazo.android.rest.AppForeground.install(this)
        container = AppContainer(this)
        Diagnostics.install(container.errorReporter)
        // Each start-up task on its own: one failing must not stop the others (nor the app).
        val startup = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        startup.launchGuarded { container.errorReporter.flush() }
        startup.launchGuarded { container.plans.resumePendingSync() }
        // The home screen widget follows the week the app holds.
        startup.launchGuarded { container.plans.week.collect { com.trazo.android.widget.TodayWidget.refresh(this@TrazoApp) } }
        startup.launchGuarded(R.string.feature_account) { container.researchPrompt.resume() }
        startup.launchGuarded { container.readInstallReferrer() }
        // Firebase has to be running before a message or a token refresh wakes the app's service.
        startup.launchGuarded(R.string.feature_push) { container.push.startFromCache() }
    }
}
