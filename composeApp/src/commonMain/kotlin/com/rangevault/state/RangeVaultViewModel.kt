package com.rangevault.state

import com.rangevault.csv.CsvEngine
import com.rangevault.csv.CsvTargetField
import com.rangevault.csv.ImportPreviewResult
import com.rangevault.csv.ParsedCsvTable
import com.rangevault.data.DemoRangeRepository
import com.rangevault.data.FirebaseRangeRepository
import com.rangevault.data.RangeRepository
import com.rangevault.domain.ActivityRollup
import com.rangevault.domain.AmmoInventoryEngine
import com.rangevault.domain.AutocompleteMemory
import com.rangevault.domain.PartnerShop
import com.rangevault.domain.PartnerShopCatalog
import com.rangevault.domain.PartnerShopPreference
import com.rangevault.domain.PaywallTrigger
import com.rangevault.domain.ActiveUnitSystem
import com.rangevault.domain.MeasurementSystem
import com.rangevault.domain.PREF_MEASUREMENT_SYSTEM
import com.rangevault.domain.PREF_SHOOTER_HANDEDNESS
import com.rangevault.domain.UnitFormatter
import com.rangevault.domain.ProEntitlementState
import com.rangevault.domain.ProFeatureGate
import com.rangevault.domain.RoundCountCalculator
import com.rangevault.domain.ShooterHandedness
import com.rangevault.domain.TargetAnalyzer
import com.rangevault.i18n.AppLanguage
import com.rangevault.i18n.PREF_APP_LANGUAGE
import com.rangevault.i18n.localizedLabel
import com.rangevault.i18n.L10n
import com.rangevault.i18n.AppLocale
import com.rangevault.model.AmmoBucket
import com.rangevault.model.AmmoCategory
import com.rangevault.model.BackupArchive
import com.rangevault.model.DrillEntry
import com.rangevault.model.Firearm
import com.rangevault.model.FirearmEntry
import com.rangevault.model.MaintenanceLog
import com.rangevault.model.PhotoUploadStatus
import com.rangevault.model.RangeLocation
import com.rangevault.model.Session
import com.rangevault.model.SessionPhoto
import com.rangevault.model.SessionType
import com.rangevault.model.SyncStatus
import com.rangevault.model.TargetPreset
import com.rangevault.model.UserProfile
import com.rangevault.platform.GeofenceStatus
import com.rangevault.platform.PlatformBridge
import com.rangevault.platform.RangeSearchResult
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

enum class AppTab(
    val title: String,
    val shortTitle: String = title,
    val showInBottomNav: Boolean = true
) {
    DASHBOARD("Home", "Home"),
    LOG("Log", "Log"),
    ANALYTICS("Analytics", "Analytics"),
    RANGES("Ranges", "Ranges"),
    FIREARMS("Firearms", "Firearms"),
    DATA("Settings & Data", "Settings", showInBottomNav = false)
}

enum class SandboxLocationMode(val label: String) {
    OFF("Loc: Off"),
    FOREGROUND("Loc: Foreground"),
    REAL("Loc: Real");

    fun next(): SandboxLocationMode = when (this) {
        OFF -> FOREGROUND
        FOREGROUND -> REAL
        REAL -> OFF
    }
}

data class CsvImportUiState(
    val filename: String? = null,
    val rawText: String = "",
    val parsedTable: ParsedCsvTable? = null,
    val columnMapping: Map<Int, CsvTargetField> = emptyMap(),
    val createMissingFirearms: Boolean = true,
    val preview: ImportPreviewResult? = null,
    val isCommitting: Boolean = false,
    val lastImportSummary: String? = null
)

data class RangeVaultUiState(
    val isFirebaseConfigured: Boolean = false,
    val user: UserProfile? = null,
    val activeTab: AppTab = AppTab.DASHBOARD,
    val isDarkMode: Boolean = true, // OLED Dark Mode default (#121212)
    val appLanguage: AppLanguage = AppLanguage.fromStorageKey(
        PlatformBridge.getLocalStringPref(PREF_APP_LANGUAGE, AppLanguage.AUTO.storageKey)
    ),
    val deviceLanguageCode: String = PlatformBridge.getDeviceLanguageCode(),
    val measurementSystem: MeasurementSystem = MeasurementSystem.fromStorageKey(
        PlatformBridge.getLocalStringPref(PREF_MEASUREMENT_SYSTEM, MeasurementSystem.AUTO.storageKey)
    ),
    val deviceRegionCode: String = PlatformBridge.getDeviceRegionCode(),
    val deviceMeasurementSystem: String = PlatformBridge.getDeviceMeasurementSystem(),
    val shooterHandedness: ShooterHandedness = ShooterHandedness.fromStorageKey(
        PlatformBridge.getLocalStringPref(PREF_SHOOTER_HANDEDNESS, ShooterHandedness.RIGHT.storageKey)
    ),
    val isDeletingAccount: Boolean = false,
    val isDryFireTimerOpen: Boolean = false,
    val isStoragePersisted: Boolean? = null,
    val swUpdateAvailable: Boolean = false,
    val firearms: List<Firearm> = emptyList(),
    val ranges: List<RangeLocation> = emptyList(),
    val sessions: List<Session> = emptyList(),
    val maintenanceLogs: List<MaintenanceLog> = emptyList(),
    val ammoBuckets: List<AmmoBucket> = emptyList(),
    val syncStatus: SyncStatus = SyncStatus(),
    val geofenceStatus: GeofenceStatus = PlatformBridge.getGeofenceStatus(),
    val hasLoadedInitialData: Boolean = false,
    val hasMoreHistory: Boolean = false,
    val isLoadingFullHistory: Boolean = false,
    val proState: ProEntitlementState = ProEntitlementState(
        isBillingConfigured = PlatformBridge.isBillingConfigured()
    ),
    val isPaywallOpen: Boolean = false,
    val paywallTrigger: PaywallTrigger = PaywallTrigger.UPGRADE_BUTTON,
    val dontAskLocationPrompt: Boolean = PlatformBridge.getLocalBoolPref(PREF_DONT_ASK_LOCATION, false),
    val dismissedLocationPromptThisSession: Boolean = false,
    val dismissedRangesTabPrompt: Boolean = PlatformBridge.getLocalBoolPref(PREF_DISMISSED_RANGES_TAB, false),
    val dismissedImportSessionsPrompt: Boolean = PlatformBridge.getLocalBoolPref(PREF_DISMISSED_IMPORT_PROMPT, false),
    val nearbyRanges: List<RangeSearchResult> = emptyList(),
    val nearbyRangesLoading: Boolean = false,
    val nearbyRangesError: String? = null,
    val nearbyRangesVisible: Boolean = false,
    val nearbyRangesDismissed: Boolean = false,
    val isSandboxMode: Boolean = false,
    val sandboxLocationMode: SandboxLocationMode = SandboxLocationMode.OFF,
    val partnerPreference: PartnerShopPreference = PartnerShopPreference(),
    val pendingPartnerWelcomeShop: PartnerShop? = null,
    val partnerCodeError: String? = null,
    val isLookingUpPartnerCode: Boolean = false,
    val dismissedMilestoneThisSession: Boolean = false,
    val partnerCodeAppliedCount: Int = 0,
    val pendingMaintenanceFirearmId: String? = null,
    val pendingOpenAmmoTab: Boolean = false,
    val pendingRestockBucketId: String? = null,
    val rollups: ActivityRollup = RoundCountCalculator.calculateRollups(emptyList(), PlatformBridge.todayIsoDate()),
    val autocomplete: AutocompleteMemory = RoundCountCalculator.buildAutocompleteMemory(emptyList()),
    val selectedFirearmFilterId: String? = null,
    val selectedSessionTypeFilter: SessionType? = null,
    val editingSession: Session? = null,
    val isSessionLoggerOpen: Boolean = false,
    val isSettingsOpen: Boolean = false,
    val settingsFocusCsvImport: Boolean = false,
    val viewingSession: Session? = null,
    val csvImport: CsvImportUiState = CsvImportUiState(),
    val authBusy: Boolean = false,
    val authError: String? = null,
    val authInfo: String? = null,
    val photoPickerBusy: Boolean = false,
    val photoStatusMessage: String? = null,
    val photoStatusIsError: Boolean = false,
    val bannerMessage: String? = null,
    val bannerActionLabel: String? = null,
    val bannerDurationMs: Long? = null,
    val bannerSeq: Long = 0L
) {
    val activeLocale: AppLocale
        get() = appLanguage.resolve(deviceLanguageCode)

    val activeMeasurementSystem: ActiveUnitSystem
        get() = measurementSystem.resolve(deviceRegionCode, deviceLanguageCode, deviceMeasurementSystem)

    val activeVisitSession: Session?
        get() = sessions.firstOrNull { it.isActiveVisit }

    val shootingRanges: List<RangeLocation>
        get() = ranges.filterNot { it.isHome || it.id == RangeLocation.HOME_RANGE_ID }

    /**
     * Completed auto-logged range visits that have not yet been reviewed/filled in by the user,
     * ordered oldest first so the user catches up chronologically before using the app.
     */
    val unfilledPastVisits: List<Session>
        get() = sessions
            .filter { it.needsReview && !it.isActiveVisit }
            .sortedBy { it.startedAt ?: it.sessionDate }
}

private const val PREF_DONT_ASK_LOCATION = "onboarding_dont_ask_location"
private const val PREF_DISMISSED_RANGES_TAB = "onboarding_dismissed_ranges_tab"
private const val PREF_DISMISSED_IMPORT_PROMPT = "onboarding_dismissed_import_prompt"
private const val PREF_PARTNER_PREF_JSON = "partner_shop_preference_json"

internal fun resolveBillingUidToSync(previousSyncedUid: String?, user: UserProfile?): Pair<Boolean, String?> {
    val nextUid = if (user != null && !user.isDemoMode) user.uid else null
    return (nextUid != previousSyncedUid) to nextUid
}

class RangeVaultViewModel(
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
) {
    private val prettyJson = Json { prettyPrint = true; encodeDefaults = true }

    private val _uiState = MutableStateFlow(
        RangeVaultUiState(isFirebaseConfigured = PlatformBridge.isFirebaseConfigured())
    )
    val uiState: StateFlow<RangeVaultUiState> = _uiState.asStateFlow()

    private var repository: RangeRepository? = null
    private var suspendedLiveRepository: RangeRepository? = null
    private var collectorJob: Job? = null
    private var lastSyncedGeofenceKey: String? = null
    private var pendingDeepLinkSessionId: String? = null
    private var lastSyncedUnfilledNotifJson: String? = null
    private var lastSyncedBillingUid: String? = null
    private var lastSyncedPrefsUid: String? = null
    private var unsubUserPrefs: (() -> Unit)? = null
    private var unsubPartnerPrefs: (() -> Unit)? = null
    private var pendingBannerAction: (() -> Unit)? = null
    private val partnerJson = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    init {
        PlatformBridge.requestPersistentStorage { granted ->
            _uiState.update { it.copy(isStoragePersisted = granted) }
        }
        PlatformBridge.observeServiceWorkerUpdate {
            _uiState.update { it.copy(swUpdateAvailable = true) }
        }
        PlatformBridge.observePendingOpenSession { sessionId ->
            handleIncomingDeepLink(sessionId)
        }

        if (PlatformBridge.isFirebaseConfigured()) {
            attachRepository(FirebaseRangeRepository())
        }
    }

    private fun handleIncomingDeepLink(sessionId: String) {
        if (sessionId.isBlank()) return
        if (sessionId == "__UNFILLED_QUEUE__") {
            // Tapping the multi-visit summary notification closes any open dialog so PendingRangeVisitsScreen is front and center
            PlatformBridge.consumePendingOpenSessionId()
            pendingDeepLinkSessionId = null
            _uiState.update { it.copy(isSessionLoggerOpen = false, editingSession = null, viewingSession = null) }
            return
        }
        pendingDeepLinkSessionId = sessionId
        tryResolvePendingDeepLink(_uiState.value.sessions)
    }

    private fun tryResolvePendingDeepLink(sessions: List<Session>): Session? {
        val targetId = pendingDeepLinkSessionId ?: return null
        if (sessions.isEmpty()) return null // Wait until Firestore delivers cached/live sessions!

        val unfilledQueue = sessions
            .filter { it.needsReview && !it.isActiveVisit }
            .sortedBy { it.startedAt ?: it.sessionDate }
        val target = sessions.firstOrNull { it.id == targetId } ?: return null

        // Consume deep-link once target is found
        pendingDeepLinkSessionId = null
        PlatformBridge.consumePendingOpenSessionId()

        // Respect mandatory unfilled-visits gate: do NOT bypass older unfilled trips to open a new active range visit
        val allowed = unfilledQueue.isEmpty() || unfilledQueue.any { it.id == target.id }
        if (!allowed) {
            _uiState.update { it.copy(isSessionLoggerOpen = false, editingSession = null, viewingSession = null) }
            return null
        }

        _uiState.update {
            it.copy(
                editingSession = target,
                isSessionLoggerOpen = true,
                viewingSession = null
            )
        }
        return target
    }

    fun enterDemoMode() {
        syncUserPreferencesSubscription(null)
        suspendedLiveRepository?.stop()
        suspendedLiveRepository = null
        attachRepository(DemoRangeRepository())
        _uiState.update {
            it.copy(
                isSandboxMode = false,
                authError = null,
                authInfo = null,
                bannerMessage = L10n.str(_uiState.value.activeLocale, "vm.demo_mode_active")
            )
        }
    }

    // --- Developer-Only Sandbox & Onboarding Testing Actions ---

    fun enterDeveloperSandbox(startEmpty: Boolean = true) {
        val current = _uiState.value
        if (current.user?.isDeveloper != true && !current.isSandboxMode) return

        // Keep the live Firebase repository warm so exiting Sandbox returns without re-authenticating
        syncUserPreferencesSubscription(null)
        if (!current.isSandboxMode && repository != null) {
            suspendedLiveRepository = repository
        }

        val initialLocMode = if (startEmpty) SandboxLocationMode.OFF else SandboxLocationMode.REAL
        val sandboxRepo = DemoRangeRepository(startEmpty = startEmpty, isDeveloper = true)
        attachRepository(sandboxRepo, stopPrevious = false, startRepo = true)
        _uiState.update {
            it.copy(
                isSandboxMode = true,
                sandboxLocationMode = initialLocMode,
                geofenceStatus = effectiveGeofenceStatus(isSandbox = true, mode = initialLocMode),
                activeTab = AppTab.DASHBOARD,
                dontAskLocationPrompt = false,
                dismissedLocationPromptThisSession = false,
                dismissedRangesTabPrompt = false,
                dismissedImportSessionsPrompt = false,
                nearbyRanges = emptyList(),
                nearbyRangesLoading = false,
                nearbyRangesError = null,
                nearbyRangesVisible = false,
                nearbyRangesDismissed = false,
                selectedFirearmFilterId = null,
                selectedSessionTypeFilter = null,
                editingSession = null,
                isSessionLoggerOpen = false,
                isSettingsOpen = false,
                settingsFocusCsvImport = false,
                viewingSession = null,
                partnerPreference = PartnerShopPreference(),
                pendingPartnerWelcomeShop = null,
                partnerCodeError = null,
                isLookingUpPartnerCode = false,
                dismissedMilestoneThisSession = false,
                pendingMaintenanceFirearmId = null,
                proState = it.proState.copy(
                    partnerTrialEndsAt = null,
                    partnerShopName = null,
                    partnerTrialDaysRemaining = 0
                ),
                bannerMessage = if (startEmpty) {
                    "New-User Sandbox active (local only — everything is deleted when you tap Exit)."
                } else {
                    "Sample-Data Sandbox active (local only — everything is deleted when you tap Exit)."
                }
            )
        }
    }

    fun resetDeveloperSandbox() {
        if (!_uiState.value.isSandboxMode) return
        enterDeveloperSandbox(startEmpty = true)
    }

    fun seedMultiYearDemoSessions(count: Int = 200) {
        val current = _uiState.value
        val demoRepo = repository as? DemoRangeRepository
        if (demoRepo != null) {
            demoRepo.seedMultiYearBenchmark(count)
            _uiState.update {
                it.copy(
                    bannerMessage = "Seeded $count multi-year sessions across 4 years (local memory only).",
                    bannerSeq = it.bannerSeq + 1,
                    bannerActionLabel = null,
                    bannerDurationMs = null
                )
            }
            return
        }
        // If a developer triggers this from a live account, isolate it in local Sandbox so live Firestore is never touched
        if (current.user?.isDeveloper == true) {
            enterDeveloperSandbox(startEmpty = false)
            (repository as? DemoRangeRepository)?.seedMultiYearBenchmark(count)
            _uiState.update {
                it.copy(
                    bannerMessage = "Sandbox active with $count multi-year sessions (local only — live data untouched).",
                    bannerSeq = it.bannerSeq + 1,
                    bannerActionLabel = null,
                    bannerDurationMs = null
                )
            }
        }
    }

    fun exitDeveloperSandbox() {
        val liveRepo = suspendedLiveRepository
        suspendedLiveRepository = null
        if (liveRepo != null) {
            attachRepository(liveRepo, stopPrevious = true, startRepo = false)
            _uiState.update {
                it.copy(
                    isSandboxMode = false,
                    sandboxLocationMode = SandboxLocationMode.OFF,
                    geofenceStatus = PlatformBridge.getGeofenceStatus(),
                    partnerPreference = loadCachedPartnerPref(),
                    pendingPartnerWelcomeShop = null,
                    partnerCodeError = null,
                    isLookingUpPartnerCode = false,
                    dismissedMilestoneThisSession = false,
                    pendingMaintenanceFirearmId = null,
                    proState = applyPartnerTrialToProState(it.proState, loadCachedPartnerPref()),
                    dontAskLocationPrompt = PlatformBridge.getLocalBoolPref(PREF_DONT_ASK_LOCATION, false),
                    dismissedLocationPromptThisSession = false,
                    dismissedRangesTabPrompt = PlatformBridge.getLocalBoolPref(PREF_DISMISSED_RANGES_TAB, false),
                    dismissedImportSessionsPrompt = PlatformBridge.getLocalBoolPref(PREF_DISMISSED_IMPORT_PROMPT, false),
                    nearbyRanges = emptyList(),
                    nearbyRangesLoading = false,
                    nearbyRangesError = null,
                    nearbyRangesVisible = false,
                    nearbyRangesDismissed = false,
                    selectedFirearmFilterId = null,
                    selectedSessionTypeFilter = null,
                    editingSession = null,
                    isSessionLoggerOpen = false,
                    isSettingsOpen = false,
                    settingsFocusCsvImport = false,
                    viewingSession = null,
                    bannerMessage = "Exited Sandbox — all temporary test data discarded."
                )
            }
        } else {
            signOut()
        }
    }

    fun cycleSandboxLocationMode() {
        if (!_uiState.value.isSandboxMode) return
        val nextMode = _uiState.value.sandboxLocationMode.next()
        setSandboxLocationMode(nextMode)
    }

    fun setSandboxLocationMode(mode: SandboxLocationMode) {
        if (!_uiState.value.isSandboxMode) return
        val effective = effectiveGeofenceStatus(isSandbox = true, mode = mode)
        _uiState.update {
            it.copy(
                sandboxLocationMode = mode,
                geofenceStatus = effective,
                nearbyRangesDismissed = if (mode == SandboxLocationMode.REAL) false else it.nearbyRangesDismissed,
                bannerMessage = when (mode) {
                    SandboxLocationMode.OFF -> "Sandbox location simulated: Off (no permission)."
                    SandboxLocationMode.FOREGROUND -> "Sandbox location simulated: Foreground ('While Using') only."
                    SandboxLocationMode.REAL -> "Sandbox location: Full Background ('Always') ready."
                }
            )
        }
    }

    fun resetOnboardingTips() {
        if (!_uiState.value.isSandboxMode) {
            PlatformBridge.setLocalBoolPref(PREF_DONT_ASK_LOCATION, false)
            PlatformBridge.setLocalBoolPref(PREF_DISMISSED_RANGES_TAB, false)
            PlatformBridge.setLocalBoolPref(PREF_DISMISSED_IMPORT_PROMPT, false)
        }
        val curPartnerPref = _uiState.value.partnerPreference
        if (curPartnerPref.dismissedMilestones.isNotEmpty()) {
            persistPartnerPreference(curPartnerPref.copy(dismissedMilestones = emptyList()))
        }
        _uiState.update {
            it.copy(
                dontAskLocationPrompt = false,
                dismissedLocationPromptThisSession = false,
                dismissedRangesTabPrompt = false,
                dismissedImportSessionsPrompt = false,
                dismissedMilestoneThisSession = false,
                nearbyRangesDismissed = false,
                bannerMessage = "Onboarding tips, milestone reminders & 'Don't ask me again' flags reset."
            )
        }
    }

    private fun effectiveGeofenceStatus(isSandbox: Boolean, mode: SandboxLocationMode): GeofenceStatus {
        val real = PlatformBridge.getGeofenceStatus()
        if (!isSandbox) return real
        return when (mode) {
            SandboxLocationMode.OFF -> GeofenceStatus(
                supported = true,
                hasForegroundPermission = false,
                hasBackgroundPermission = false,
                hasNotificationPermission = false,
                activeGeofenceCount = 0
            )
            SandboxLocationMode.FOREGROUND -> GeofenceStatus(
                supported = true,
                hasForegroundPermission = true,
                hasBackgroundPermission = false,
                hasNotificationPermission = true,
                activeGeofenceCount = 0
            )
            SandboxLocationMode.REAL -> {
                if (real.supported) real
                else GeofenceStatus(
                    supported = true,
                    hasForegroundPermission = true,
                    hasBackgroundPermission = true,
                    hasNotificationPermission = true,
                    activeGeofenceCount = 0
                )
            }
        }
    }

    private fun attachRepository(
        repo: RangeRepository,
        stopPrevious: Boolean = true,
        startRepo: Boolean = true
    ) {
        collectorJob?.cancel()
        if (stopPrevious) {
            repository?.stop()
        }
        repository = repo
        if (startRepo) {
            repo.start()
        }

        collectorJob = scope.launch {
            combine(
                combine(repo.user, repo.firearms, repo.ranges) { u, f, r -> Triple(u, f, r) },
                combine(repo.sessions, repo.maintenanceLogs, repo.syncStatus, repo.hasLoadedInitialData) { s, m, sync, loaded ->
                    Tuple4(s, m, sync, loaded)
                },
                combine(repo.hasMoreHistory, repo.isLoadingFullHistory, repo.ammoBuckets) { more, loading, buckets ->
                    Triple(more, loading, buckets)
                }
            ) { (user, firearms, ranges), (sessions, logs, sync, loaded), (hasMore, loadingMore, ammoBuckets) ->
                Triple(
                    Tuple7(user, firearms, ranges, sessions, logs, sync, loaded),
                    hasMore to loadingMore,
                    ammoBuckets
                )
            }.collect { (core, historyFlags, ammoBuckets) ->
                val (hasMoreHistory, isLoadingFullHistory) = historyFlags
                val (user, firearms, ranges, sessions, logs, sync, loaded) = core
                val today = PlatformBridge.todayIsoDate()
                val rollups = RoundCountCalculator.calculateRollups(sessions, today, ammoBuckets = ammoBuckets, ranges = ranges)
                val memory = RoundCountCalculator.buildAutocompleteMemory(sessions)
                val analyzedTargetCount = ProFeatureGate.countAnalyzedTargets(sessions)

                // Sync RevenueCat billing identity when live Firebase user changes
                val (shouldSyncBilling, billingUid) = resolveBillingUidToSync(lastSyncedBillingUid, user)
                if (shouldSyncBilling) {
                    lastSyncedBillingUid = billingUid
                    PlatformBridge.syncBillingUser(billingUid) { snap ->
                        _uiState.update { st ->
                            st.copy(
                                proState = st.proState.copy(
                                    hasActiveSubscription = snap.isActive,
                                    activePlanLabel = snap.activePlanLabel,
                                    expirationIso = snap.expirationIso,
                                    managementUrl = snap.managementUrl
                                )
                            )
                        }
                    }
                }

                // Keep user preferences (e.g. shooterHandedness) synced with Firestore
                syncUserPreferencesSubscription(user)

                // Keep Android/iOS background 500-ft geofences synchronized when Pro auto-tracking is enabled
                val canAutoGeofence = ProFeatureGate.canUseAutoGeofencing(
                    _uiState.value.proState.copy(
                        isDemoOrSandbox = user?.isDemoMode == true || _uiState.value.isSandboxMode,
                        isDeveloper = user?.isDeveloper == true
                    )
                )
                if (user != null && !user.isDemoMode && canAutoGeofence) {
                    val defaultGun = firearms.firstOrNull { it.isActive && it.isDefault }
                        ?: firearms.firstOrNull { it.isActive }
                    val rangesJson = prettyJson.encodeToString(ranges)
                    val syncKey = "${user.uid}|${defaultGun?.id}|$rangesJson"
                    if (syncKey != lastSyncedGeofenceKey) {
                        lastSyncedGeofenceKey = syncKey
                        PlatformBridge.syncGeofences(
                            userId = user.uid,
                            rangesJson = rangesJson,
                            defaultFirearmId = defaultGun?.id,
                            defaultFirearmName = defaultGun?.name
                        ) { status ->
                            _uiState.update { it.copy(geofenceStatus = status) }
                        }
                    }
                }

                // Keep Android Unfilled Visits summary notification in sync with Firestore state
                val unfilledQueue = sessions
                    .filter { it.needsReview && !it.isActiveVisit }
                    .sortedBy { it.startedAt ?: it.sessionDate }
                if (user != null && !user.isDemoMode) {
                    val unfilledPayload = unfilledQueue.joinToString(prefix = "[", postfix = "]") { s ->
                        val escapedName = (s.location ?: "Shooting Range").replace("\\", "\\\\").replace("\"", "\\\"")
                        """{"sessionId":"${s.id}","rangeName":"$escapedName","durationMinutes":${s.durationMinutes ?: 1}}"""
                    }
                    if (unfilledPayload != lastSyncedUnfilledNotifJson) {
                        lastSyncedUnfilledNotifJson = unfilledPayload
                        PlatformBridge.syncUnfilledVisitNotifications(unfilledPayload)
                    }
                }

                // Resolve any pending Android notification tap now that sessions have arrived
                val deepLinkSession = tryResolvePendingDeepLink(sessions)

                _uiState.update { current ->
                    val refreshedImport = current.csvImport.parsedTable?.let { tbl ->
                        val existingHashes = sessions.mapNotNull { it.importHash }.toSet()
                        current.csvImport.copy(
                            preview = CsvEngine.buildImportPreview(
                                table = tbl,
                                columnMapping = current.csvImport.columnMapping,
                                existingFirearms = firearms,
                                existingImportHashes = existingHashes,
                                createMissingFirearms = current.csvImport.createMissingFirearms
                            )
                        )
                    } ?: current.csvImport

                    val refreshedEditing = current.editingSession?.let { ed ->
                        sessions.firstOrNull { it.id == ed.id } ?: ed
                    }
                    val effectiveFirearms = firearms.map { f ->
                        if (f.isBorrowedOrRented) f
                        else f.copy(
                            roundsSinceCleaning = RoundCountCalculator.calculateRoundsSinceCleaning(
                                firearm = f,
                                sessions = sessions,
                                maintenanceLogs = logs,
                                hasMoreHistory = hasMoreHistory
                            )
                        )
                    }

                    current.copy(
                        user = user,
                        firearms = effectiveFirearms,
                        ranges = ranges,
                        sessions = sessions,
                        maintenanceLogs = logs,
                        ammoBuckets = ammoBuckets,
                        syncStatus = sync,
                        geofenceStatus = effectiveGeofenceStatus(current.isSandboxMode, current.sandboxLocationMode),
                        hasLoadedInitialData = loaded,
                        hasMoreHistory = hasMoreHistory,
                        isLoadingFullHistory = isLoadingFullHistory,
                        proState = current.proState.copy(
                            isBillingConfigured = PlatformBridge.isBillingConfigured(),
                            isDemoOrSandbox = user?.isDemoMode == true || current.isSandboxMode,
                            isDeveloper = user?.isDeveloper == true,
                            analyzedTargetCount = analyzedTargetCount
                        ),
                        rollups = rollups,
                        autocomplete = memory,
                        csvImport = refreshedImport,
                        editingSession = deepLinkSession ?: refreshedEditing,
                        isSessionLoggerOpen = if (deepLinkSession != null) true else current.isSessionLoggerOpen,
                        viewingSession = if (deepLinkSession != null) null else current.viewingSession
                    )
                }
            }
        }
    }

    // --- Authentication Actions ---

    fun signInWithGoogle() {
        _uiState.update { it.copy(authBusy = true, authError = null, authInfo = null) }
        PlatformBridge.signInWithGoogle(
            onSuccess = { _uiState.update { it.copy(authBusy = false) } },
            onError = { err -> _uiState.update { it.copy(authBusy = false, authError = err) } }
        )
    }

    fun signInWithApple() {
        _uiState.update { it.copy(authBusy = true, authError = null, authInfo = null) }
        PlatformBridge.signInWithApple(
            onSuccess = { _uiState.update { it.copy(authBusy = false) } },
            onError = { err -> _uiState.update { it.copy(authBusy = false, authError = err) } }
        )
    }

    fun deleteAccount() {
        val currentUser = _uiState.value.user ?: return
        if (currentUser.isDemoMode || _uiState.value.isSandboxMode) {
            _uiState.update {
                it.copy(
                    bannerMessage = L10n.str(it.activeLocale, "vm.demo_sandbox_mode_has_no_cloud_account")
                )
            }
            return
        }
        _uiState.update { it.copy(isDeletingAccount = true) }
        PlatformBridge.deleteUserAccount(
            userId = currentUser.uid,
            onSuccess = {
                syncUserPreferencesSubscription(null)
                collectorJob?.cancel()
                repository?.stop()
                repository = null
                suspendedLiveRepository?.stop()
                suspendedLiveRepository = null
                _uiState.update {
                    RangeVaultUiState(
                        isFirebaseConfigured = PlatformBridge.isFirebaseConfigured(),
                        isDarkMode = it.isDarkMode,
                        isStoragePersisted = it.isStoragePersisted,
                        swUpdateAvailable = it.swUpdateAvailable,
                        authInfo = L10n.str(it.activeLocale, "vm.your_account_and_all_cloud_records_hav")
                    )
                }
                if (PlatformBridge.isFirebaseConfigured()) {
                    attachRepository(FirebaseRangeRepository())
                }
            },
            onError = { err ->
                _uiState.update {
                    it.copy(
                        isDeletingAccount = false,
                        bannerMessage = err
                    )
                }
            }
        )
    }

    fun signInWithEmail(email: String, password: String) {
        if (email.isBlank() || password.length < 8) {
            _uiState.update { it.copy(authError = "Enter a valid email and a password of at least 8 characters.") }
            return
        }
        _uiState.update { it.copy(authBusy = true, authError = null, authInfo = null) }
        PlatformBridge.signInWithEmail(
            email = email.trim(),
            password = password,
            onSuccess = { _uiState.update { it.copy(authBusy = false) } },
            onError = { err -> _uiState.update { it.copy(authBusy = false, authError = err) } }
        )
    }

    fun signUpWithEmail(email: String, password: String) {
        if (email.isBlank() || password.length < 12) {
            _uiState.update { it.copy(authError = "Use a valid email and a strong password (12+ characters recommended).") }
            return
        }
        _uiState.update { it.copy(authBusy = true, authError = null, authInfo = null) }
        PlatformBridge.signUpWithEmail(
            email = email.trim(),
            password = password,
            onSuccess = { _uiState.update { it.copy(authBusy = false) } },
            onError = { err -> _uiState.update { it.copy(authBusy = false, authError = err) } }
        )
    }

    fun sendMagicLink(email: String) {
        if (email.isBlank() || !email.contains("@")) {
            _uiState.update { it.copy(authError = "Enter a valid email address for the sign-in link.") }
            return
        }
        _uiState.update { it.copy(authBusy = true, authError = null, authInfo = null) }
        PlatformBridge.sendEmailMagicLink(
            email = email.trim(),
            onSuccess = {
                _uiState.update {
                    it.copy(
                        authBusy = false,
                        authInfo = "Magic sign-in link sent. Check your inbox and open it on this device."
                    )
                }
            },
            onError = { err -> _uiState.update { it.copy(authBusy = false, authError = err) } }
        )
    }

    fun signOut() {
        if (_uiState.value.isSandboxMode && suspendedLiveRepository != null) {
            exitDeveloperSandbox()
            return
        }
        val currentDemo = _uiState.value.user?.isDemoMode == true
        syncUserPreferencesSubscription(null)
        collectorJob?.cancel()
        repository?.stop()
        repository = null
        suspendedLiveRepository?.stop()
        suspendedLiveRepository = null
        _uiState.update {
            RangeVaultUiState(
                isFirebaseConfigured = PlatformBridge.isFirebaseConfigured(),
                isDarkMode = it.isDarkMode,
                isStoragePersisted = it.isStoragePersisted,
                swUpdateAvailable = it.swUpdateAvailable
            )
        }
        if (!currentDemo && PlatformBridge.isFirebaseConfigured()) {
            PlatformBridge.signOut {
                // Re-attach Firebase listener for clean re-login
                attachRepository(FirebaseRangeRepository())
            }
        }
    }

    // --- Navigation & Shell Actions ---

    fun openSettings(focusCsvImport: Boolean = false) {
        _uiState.update { it.copy(isSettingsOpen = true, settingsFocusCsvImport = focusCsvImport) }
    }

    fun clearSettingsCsvFocus() {
        _uiState.update { it.copy(settingsFocusCsvImport = false) }
    }

    fun closeSettings() {
        _uiState.update { it.copy(isSettingsOpen = false, settingsFocusCsvImport = false) }
    }

    fun selectTab(tab: AppTab) {
        if (tab == AppTab.DATA) {
            _uiState.update { it.copy(isSettingsOpen = true) }
        } else {
            val markRangesVisited = tab == AppTab.RANGES &&
                _uiState.value.firearms.isNotEmpty() &&
                !_uiState.value.dismissedRangesTabPrompt
            if (markRangesVisited && !_uiState.value.isSandboxMode) {
                PlatformBridge.setLocalBoolPref(PREF_DISMISSED_RANGES_TAB, true)
            }
            _uiState.update {
                it.copy(
                    activeTab = tab,
                    isSettingsOpen = false,
                    dismissedRangesTabPrompt = it.dismissedRangesTabPrompt || markRangesVisited
                )
            }
        }
    }

    fun openFirearmSessions(firearmId: String) {
        _uiState.update {
            it.copy(
                selectedFirearmFilterId = firearmId,
                activeTab = AppTab.LOG,
                isSettingsOpen = false
            )
        }
    }

    fun loadFullSessionHistory() {
        repository?.loadFullSessionHistory()
    }

    fun loadPhotoBlob(photoId: String, onLoaded: (String?) -> Unit) {
        val repo = repository ?: run {
            onLoaded(null)
            return
        }
        repo.loadPhotoBlob(photoId, onLoaded)
    }

    // --- RangeVault Pro Subscriptions & Paywall Actions ---

    fun openPaywall(trigger: PaywallTrigger = PaywallTrigger.UPGRADE_BUTTON) {
        val locale = _uiState.value.activeLocale
        _uiState.update {
            it.copy(
                isPaywallOpen = true,
                paywallTrigger = trigger,
                proState = it.proState.copy(
                    isLoadingOfferings = PlatformBridge.isBillingConfigured(),
                    errorMessage = null,
                    packages = if (it.proState.packages.isEmpty()) ProFeatureGate.defaultFallbackPackages(locale) else it.proState.packages
                )
            )
        }
        if (PlatformBridge.isBillingConfigured()) {
            PlatformBridge.fetchPaywallPackages(
                onLoaded = { livePkgs ->
                    _uiState.update { st ->
                        st.copy(
                            proState = st.proState.copy(
                                isLoadingOfferings = false,
                                packages = livePkgs.ifEmpty { ProFeatureGate.defaultFallbackPackages(st.activeLocale) }
                            )
                        )
                    }
                },
                onError = { err ->
                    _uiState.update { st ->
                        st.copy(
                            proState = st.proState.copy(
                                isLoadingOfferings = false,
                                errorMessage = err
                            )
                        )
                    }
                }
            )
        }
    }

    fun closePaywall() {
        _uiState.update {
            it.copy(
                isPaywallOpen = false,
                proState = it.proState.copy(isPurchasing = false, errorMessage = null)
            )
        }
    }

    fun purchaseProPackage(packageId: String) {
        val locale = _uiState.value.activeLocale
        _uiState.update { it.copy(proState = it.proState.copy(isPurchasing = true, errorMessage = null)) }
        PlatformBridge.purchasePackage(
            packageId = packageId,
            onSuccess = { snap ->
                _uiState.update { st ->
                    st.copy(
                        isPaywallOpen = !snap.isActive,
                        proState = st.proState.copy(
                            hasActiveSubscription = snap.isActive,
                            activePlanLabel = snap.activePlanLabel,
                            expirationIso = snap.expirationIso,
                            managementUrl = snap.managementUrl,
                            simulateFreeTier = if (snap.isActive) false else st.proState.simulateFreeTier,
                            isPurchasing = false,
                            errorMessage = null
                        ),
                        bannerMessage = if (snap.isActive) {
                            L10n.str(locale, "vm.welcome_to_rangevault_pro_all_features")
                        } else null,
                        bannerSeq = st.bannerSeq + 1
                    )
                }
            },
            onError = { err ->
                _uiState.update { st ->
                    st.copy(
                        proState = st.proState.copy(
                            isPurchasing = false,
                            errorMessage = err
                        )
                    )
                }
            }
        )
    }

    fun restoreProPurchases() {
        val locale = _uiState.value.activeLocale
        _uiState.update { it.copy(proState = it.proState.copy(isPurchasing = true, errorMessage = null)) }
        PlatformBridge.restorePurchases(
            onSuccess = { snap ->
                _uiState.update { st ->
                    st.copy(
                        isPaywallOpen = if (snap.isActive) false else st.isPaywallOpen,
                        proState = st.proState.copy(
                            hasActiveSubscription = snap.isActive,
                            activePlanLabel = snap.activePlanLabel,
                            expirationIso = snap.expirationIso,
                            managementUrl = snap.managementUrl,
                            simulateFreeTier = if (snap.isActive) false else st.proState.simulateFreeTier,
                            isPurchasing = false,
                            errorMessage = if (snap.isActive) null else L10n.str(locale, "vm.no_active_rangevault_pro_subscription")
                        ),
                        bannerMessage = if (snap.isActive) {
                            L10n.str(locale, "vm.rangevault_pro_restored")
                        } else st.bannerMessage,
                        bannerSeq = if (snap.isActive) st.bannerSeq + 1 else st.bannerSeq
                    )
                }
            },
            onError = { err ->
                _uiState.update { st ->
                    st.copy(
                        proState = st.proState.copy(
                            isPurchasing = false,
                            errorMessage = err
                        )
                    )
                }
            }
        )
    }

    fun openManageSubscriptions() {
        PlatformBridge.openManageSubscriptions()
    }

    fun recordAiAmmoScansUsed(used: Int) {
        _uiState.update { st ->
            st.copy(
                proState = st.proState.copy(
                    aiAmmoScansUsed = used.coerceAtLeast(0)
                )
            )
        }
    }

    fun setSimulateFreeTier(enabled: Boolean) {
        _uiState.update { st ->
            st.copy(
                proState = st.proState.copy(simulateFreeTier = enabled),
                bannerMessage = if (enabled) {
                    L10n.str(st.activeLocale, "vm.previewing_free_tier_pro_gates_active")
                } else {
                    L10n.str(st.activeLocale, "vm.pro_access_restored")
                },
                bannerSeq = st.bannerSeq + 1
            )
        }
    }

    fun toggleDarkMode() {
        _uiState.update { it.copy(isDarkMode = !it.isDarkMode) }
    }

    fun setAppLanguage(language: AppLanguage) {
        PlatformBridge.setLocalStringPref(PREF_APP_LANGUAGE, language.storageKey)
        val deviceCode = PlatformBridge.getDeviceLanguageCode()
        val resolved = language.resolve(deviceCode)
        val msg = if (language == AppLanguage.AUTO) {
            L10n.str(resolved, "vm.lang_set_auto", resolved.nativeName)
        } else {
            L10n.str(resolved, "vm.lang_set", resolved.nativeName)
        }
        _uiState.update {
            it.copy(
                appLanguage = language,
                deviceLanguageCode = deviceCode,
                bannerMessage = msg
            )
        }
    }

    fun setMeasurementSystem(system: MeasurementSystem) {
        PlatformBridge.setLocalStringPref(PREF_MEASUREMENT_SYSTEM, system.storageKey)
        val liveUid = _uiState.value.user?.takeIf { !it.isDemoMode && !_uiState.value.isSandboxMode }?.uid
        if (liveUid != null) {
            PlatformBridge.saveMeasurementSystemPref(
                userId = liveUid,
                systemKey = system.storageKey,
                updatedAt = PlatformBridge.nowIsoTimestamp()
            )
        }
        _uiState.update {
            it.copy(
                measurementSystem = system,
                bannerMessage = L10n.str(it.activeLocale, "units.updated", system.localizedLabel(it.activeLocale))
            )
        }
    }

    private fun syncUserPreferencesSubscription(user: UserProfile?) {
        val nextUid = user?.takeIf { !it.isDemoMode && !_uiState.value.isSandboxMode }?.uid
        if (nextUid == lastSyncedPrefsUid) return
        unsubUserPrefs?.invoke()
        unsubUserPrefs = null
        unsubPartnerPrefs?.invoke()
        unsubPartnerPrefs = null
        lastSyncedPrefsUid = nextUid
        if (nextUid == null) return

        val cachedPartner = loadCachedPartnerPref()
        _uiState.update {
            it.copy(
                partnerPreference = cachedPartner,
                proState = applyPartnerTrialToProState(it.proState, cachedPartner)
            )
        }

        unsubPartnerPrefs = PlatformBridge.subscribePartnerPreference(nextUid) { remoteJson ->
            if (lastSyncedPrefsUid != nextUid) return@subscribePartnerPreference
            val trimmed = remoteJson.trim()
            if (trimmed.isNotEmpty()) {
                val decoded = runCatching {
                    partnerJson.decodeFromString<PartnerShopPreference>(trimmed)
                }.getOrNull() ?: return@subscribePartnerPreference
                PlatformBridge.setLocalStringPref(PREF_PARTNER_PREF_JSON, trimmed)
                _uiState.update {
                    it.copy(
                        partnerPreference = decoded,
                        proState = applyPartnerTrialToProState(it.proState, decoded)
                    )
                }
            }
        }

        unsubUserPrefs = PlatformBridge.subscribeUserPreferences(nextUid) { remoteKey, remoteUnitsKey ->
            if (lastSyncedPrefsUid != nextUid) return@subscribeUserPreferences
            val trimmed = remoteKey.trim()
            if (trimmed.isNotEmpty()) {
                val remoteHand = ShooterHandedness.fromStorageKey(trimmed)
                PlatformBridge.setLocalStringPref(PREF_SHOOTER_HANDEDNESS, remoteHand.storageKey)
                _uiState.update { it.copy(shooterHandedness = remoteHand) }
            } else {
                val localRaw = PlatformBridge.getLocalStringPref(PREF_SHOOTER_HANDEDNESS, "").trim()
                if (localRaw.isNotEmpty()) {
                    val localHand = ShooterHandedness.fromStorageKey(localRaw)
                    PlatformBridge.saveShooterHandednessPref(
                        userId = nextUid,
                        handednessKey = localHand.storageKey,
                        updatedAt = PlatformBridge.nowIsoTimestamp()
                    )
                }
            }
            val trimmedUnits = remoteUnitsKey.trim()
            if (trimmedUnits.isNotEmpty()) {
                val remoteUnits = MeasurementSystem.fromStorageKey(trimmedUnits)
                PlatformBridge.setLocalStringPref(PREF_MEASUREMENT_SYSTEM, remoteUnits.storageKey)
                _uiState.update { it.copy(measurementSystem = remoteUnits) }
            } else {
                val localUnitsRaw = PlatformBridge.getLocalStringPref(PREF_MEASUREMENT_SYSTEM, "").trim()
                if (localUnitsRaw.isNotEmpty()) {
                    val localUnits = MeasurementSystem.fromStorageKey(localUnitsRaw)
                    PlatformBridge.saveMeasurementSystemPref(
                        userId = nextUid,
                        systemKey = localUnits.storageKey,
                        updatedAt = PlatformBridge.nowIsoTimestamp()
                    )
                }
            }
        }
    }

    fun setShooterHandedness(handedness: ShooterHandedness) {
        PlatformBridge.setLocalStringPref(PREF_SHOOTER_HANDEDNESS, handedness.storageKey)
        val liveUid = _uiState.value.user?.takeIf { !it.isDemoMode && !_uiState.value.isSandboxMode }?.uid
        if (liveUid != null) {
            PlatformBridge.saveShooterHandednessPref(
                userId = liveUid,
                handednessKey = handedness.storageKey,
                updatedAt = PlatformBridge.nowIsoTimestamp()
            )
        }
        _uiState.update {
            it.copy(
                shooterHandedness = handedness,
                bannerMessage = L10n.str(
                    it.activeLocale,
                    "vm.handedness_set",
                    handedness.localizedLabel(it.activeLocale)
                )
            )
        }
    }

    // --- Partner Shop & Preferred Gunsmith Actions ---

    private fun loadCachedPartnerPref(): PartnerShopPreference {
        val raw = PlatformBridge.getLocalStringPref(PREF_PARTNER_PREF_JSON, "").trim()
        if (raw.isEmpty()) return PartnerShopPreference()
        return runCatching { partnerJson.decodeFromString<PartnerShopPreference>(raw) }
            .getOrDefault(PartnerShopPreference())
    }

    private fun applyPartnerTrialToProState(
        pro: ProEntitlementState,
        pref: PartnerShopPreference
    ): ProEntitlementState {
        val daysLeft = PartnerShopCatalog.daysRemaining(
            todayIso = PlatformBridge.todayIsoDate(),
            endsAtIso = pref.partnerTrialEndsAt
        )
        return pro.copy(
            partnerTrialEndsAt = pref.partnerTrialEndsAt,
            partnerShopName = pref.preferredShop?.name
                ?: pref.partnerTrialCode?.let { PartnerShopCatalog.findBundled(it)?.name },
            partnerTrialDaysRemaining = daysLeft
        )
    }

    private fun persistPartnerPreference(next: PartnerShopPreference) {
        val isLocalOnly = _uiState.value.isSandboxMode || _uiState.value.user?.isDemoMode == true
        val encoded = partnerJson.encodeToString(PartnerShopPreference.serializer(), next)
        _uiState.update {
            it.copy(
                partnerPreference = next,
                proState = applyPartnerTrialToProState(it.proState, next)
            )
        }
        if (isLocalOnly) return
        PlatformBridge.setLocalStringPref(PREF_PARTNER_PREF_JSON, encoded)
        val liveUid = _uiState.value.user?.uid ?: return
        PlatformBridge.savePartnerPreference(
            userId = liveUid,
            partnerJson = encoded,
            trialCode = next.partnerTrialCode,
            trialEndsAt = next.partnerTrialEndsAt,
            updatedAt = PlatformBridge.nowIsoTimestamp(),
            onSuccess = {},
            onError = { err ->
                _uiState.update { it.copy(bannerMessage = L10n.str(it.activeLocale, "vm.partner_sync_error", err)) }
            }
        )
    }

    fun clearPartnerCodeError() {
        _uiState.update { it.copy(partnerCodeError = null) }
    }

    fun lookupPartnerCode(rawCode: String) {
        val code = PartnerShopCatalog.normalizeCode(rawCode)
        val locale = _uiState.value.activeLocale
        if (code.isEmpty()) {
            _uiState.update {
                it.copy(partnerCodeError = L10n.str(locale, "vm.enter_a_partner_shop_code_e_g_e2vault"))
            }
            return
        }
        val isLocalOnly = _uiState.value.isSandboxMode || _uiState.value.user?.isDemoMode == true
        val bundled = PartnerShopCatalog.findBundled(code)
        if (isLocalOnly || !PlatformBridge.isFirebaseConfigured()) {
            if (bundled != null) {
                _uiState.update { it.copy(pendingPartnerWelcomeShop = bundled, partnerCodeError = null) }
            } else {
                _uiState.update {
                    it.copy(partnerCodeError = L10n.str(locale, "vm.partner_code_not_found", code))
                }
            }
            return
        }
        _uiState.update { it.copy(isLookingUpPartnerCode = true, partnerCodeError = null) }
        PlatformBridge.fetchPartnerShop(code) { shopJson ->
            val resolved = shopJson?.let {
                runCatching { partnerJson.decodeFromString<PartnerShop>(it) }.getOrNull()
            } ?: bundled
            _uiState.update { st ->
                if (resolved != null) {
                    st.copy(
                        isLookingUpPartnerCode = false,
                        pendingPartnerWelcomeShop = resolved,
                        partnerCodeError = null
                    )
                } else {
                    st.copy(
                        isLookingUpPartnerCode = false,
                        partnerCodeError = L10n.str(st.activeLocale, "vm.partner_code_not_found", code)
                    )
                }
            }
        }
    }

    fun dismissPartnerWelcome() {
        _uiState.update { it.copy(pendingPartnerWelcomeShop = null) }
    }

    fun confirmPartnerActivation(shop: PartnerShop, optInPreferredShop: Boolean) {
        val cur = _uiState.value.partnerPreference
        val today = PlatformBridge.todayIsoDate()
        val grantingTrial = cur.partnerTrialCode == null
        val trialEnds = if (grantingTrial) PartnerShopCatalog.addDaysIso(today, shop.trialDays.coerceAtLeast(1)) else cur.partnerTrialEndsAt
        val next = cur.copy(
            preferredShop = if (optInPreferredShop) shop else cur.preferredShop,
            partnerTrialCode = if (grantingTrial) shop.code else cur.partnerTrialCode,
            partnerTrialActivatedAt = if (grantingTrial) today else cur.partnerTrialActivatedAt,
            partnerTrialEndsAt = trialEnds
        )
        persistPartnerPreference(next)
        val isLocalOnly = _uiState.value.isSandboxMode || _uiState.value.user?.isDemoMode == true
        if (grantingTrial && !isLocalOnly && PlatformBridge.isFirebaseConfigured()) {
            PlatformBridge.recordPartnerRedemption(
                shopCode = shop.code,
                redeemedDate = today,
                platform = PlatformBridge.getPlatformName()
            )
        }
        val locale = _uiState.value.activeLocale
        val msg = when {
            grantingTrial && optInPreferredShop -> L10n.str(locale, "vm.day_rangevault_pro_unlocked_saved_as_p", shop.trialDays, shop.name)
            grantingTrial -> L10n.str(locale, "vm.day_rangevault_pro_unlocked_compliment", shop.trialDays, shop.name)
            optInPreferredShop -> L10n.str(locale, "vm.saved_as_your_preferred_gunsmith_maint", shop.name)
            else -> L10n.str(locale, "vm.partner_preferences_updated")
        }
        _uiState.update {
            it.copy(
                pendingPartnerWelcomeShop = null,
                partnerCodeError = null,
                partnerCodeAppliedCount = it.partnerCodeAppliedCount + 1,
                bannerMessage = msg
            )
        }
    }

    fun removePreferredShop() {
        val cur = _uiState.value.partnerPreference
        if (cur.preferredShop == null) return
        persistPartnerPreference(cur.copy(preferredShop = null))
        val locale = _uiState.value.activeLocale
        _uiState.update {
            it.copy(bannerMessage = L10n.str(locale, "vm.preferred_shop_removed"))
        }
    }

    fun dismissGunsmithMilestones(milestoneKeys: List<String>) {
        val cur = _uiState.value.partnerPreference
        _uiState.update { it.copy(dismissedMilestoneThisSession = true) }
        val newKeys = milestoneKeys.filter { it.isNotBlank() && it !in cur.dismissedMilestones }
        if (newKeys.isEmpty()) return
        persistPartnerPreference(cur.copy(dismissedMilestones = cur.dismissedMilestones + newKeys))
    }

    fun dismissGunsmithMilestone(milestoneKey: String) =
        dismissGunsmithMilestones(listOf(milestoneKey))

    fun openFirearmMaintenance(firearmId: String) {
        _uiState.update {
            it.copy(
                activeTab = AppTab.FIREARMS,
                isSettingsOpen = false,
                pendingMaintenanceFirearmId = firearmId
            )
        }
    }

    fun clearPendingFirearmMaintenance() {
        _uiState.update { it.copy(pendingMaintenanceFirearmId = null) }
    }

    fun launchE2PartnerDemoInSandbox() {
        val current = _uiState.value
        if (current.user?.isDeveloper != true && current.user?.isDemoMode != true && !current.isSandboxMode) return
        if (!current.isSandboxMode && current.user?.isDeveloper == true) {
            enterDeveloperSandbox(startEmpty = false)
        }
        val repo = repository
        scope.launch {
            val gun = repo?.firearms?.value?.firstOrNull { it.isActive && !it.isBorrowedOrRented }
                ?: _uiState.value.firearms.firstOrNull { it.isActive && !it.isBorrowedOrRented }
            if (repo != null && gun != null && gun.lifetimeRounds < 2550) {
                repo.saveFirearm(
                    gun.copy(
                        lifetimeRounds = 2550,
                        roundsSinceCleaning = 550,
                        cleaningIntervalRounds = 500
                    )
                )
            }
        }
        _uiState.update {
            it.copy(
                isSettingsOpen = false,
                activeTab = AppTab.DASHBOARD,
                partnerPreference = PartnerShopPreference(),
                pendingPartnerWelcomeShop = PartnerShopCatalog.E2_GUN_VAULT,
                partnerCodeError = null,
                dismissedMilestoneThisSession = false,
                proState = it.proState.copy(
                    partnerTrialEndsAt = null,
                    partnerShopName = null,
                    partnerTrialDaysRemaining = 0
                )
            )
        }
    }

    fun openDryFireTimer() {
        _uiState.update { it.copy(isDryFireTimerOpen = true, isSettingsOpen = false) }
    }

    fun closeDryFireTimer(elapsedMinutes: Int = 0, firearm: Firearm? = null) {
        PlatformBridge.stopDryFireMicListener()
        PlatformBridge.stopTimerAudio()
        _uiState.update { it.copy(isDryFireTimerOpen = false) }
        if (elapsedMinutes > 0) {
            addDryFireDurationToTodaySession(elapsedMinutes, firearm)
        }
    }

    private fun addDryFireDurationToTodaySession(addedMinutes: Int, firearm: Firearm?) {
        val repo = repository ?: return
        val safeMinutes = addedMinutes.coerceIn(1, com.rangevault.domain.DryFireTimerEngine.MAX_SESSION_DURATION_MINUTES)
        val today = PlatformBridge.todayIsoDate()
        val existingToday = _uiState.value.sessions
            .filter { it.sessionDate == today && it.sessionType == SessionType.DRY_FIRE }
            .maxByOrNull { it.updatedAt ?: it.createdAt ?: it.id }

        val activeGun = firearm
            ?: _uiState.value.firearms.firstOrNull { it.isActive && it.isDefault }
            ?: _uiState.value.firearms.firstOrNull { it.isActive }

        val targetSession: Session
        val undoSessionToRestore: Session?
        val createdSessionIdToDelete: String?

        if (existingToday != null) {
            targetSession = existingToday.copy(
                durationMinutes = (existingToday.durationMinutes ?: 0) + safeMinutes
            )
            undoSessionToRestore = existingToday
            createdSessionIdToDelete = null
        } else {
            val newId = "sess-${PlatformBridge.generateUuid().take(12)}"
            val entries = if (activeGun != null) {
                listOf(
                    FirearmEntry(
                        firearmId = activeGun.id,
                        firearmNameSnapshot = activeGun.name,
                        roundsFired = 0
                    )
                )
            } else {
                emptyList()
            }
            targetSession = Session(
                id = newId,
                sessionDate = today,
                sessionType = SessionType.DRY_FIRE,
                rangeId = RangeLocation.HOME_RANGE_ID,
                location = RangeLocation.HOME_RANGE_NAME,
                durationMinutes = safeMinutes,
                totalRounds = 0,
                firearmIds = activeGun?.let { listOf(it.id) } ?: emptyList(),
                firearmEntries = entries
            )
            undoSessionToRestore = null
            createdSessionIdToDelete = newId
        }

        scope.launch {
            repo.saveSession(targetSession)
                .onSuccess {
                    val locale = _uiState.value.activeLocale
                    val msg = if (safeMinutes == 1) {
                        L10n.str(locale, "vm.dry_fire_added_one", safeMinutes)
                    } else {
                        L10n.str(locale, "vm.dry_fire_added_many", safeMinutes)
                    }
                    showBanner(
                        message = msg,
                        actionLabel = L10n.str(locale, "vm.undo"),
                        durationMs = 4_000L,
                        onAction = {
                            scope.launch {
                                if (undoSessionToRestore != null) {
                                    repo.saveSession(undoSessionToRestore)
                                } else if (createdSessionIdToDelete != null) {
                                    repo.deleteSession(createdSessionIdToDelete)
                                }
                                showBanner(
                                    message = L10n.str(_uiState.value.activeLocale, "vm.undid_dry_fire_time_addition")
                                )
                            }
                        }
                    )
                }
                .onFailure { err ->
                    showBanner(err.message ?: L10n.str(_uiState.value.activeLocale, "vm.dry_fire_add_error"))
                }
        }
    }

    fun saveDryFireTimerStrings(
        strings: List<com.rangevault.ui.components.DryFireSavedString>,
        durationMinutes: Int
    ) {
        val repo = repository ?: return
        if (strings.isEmpty()) {
            closeDryFireTimer(elapsedMinutes = durationMinutes)
            return
        }
        val safeMinutes = durationMinutes.coerceIn(0, com.rangevault.domain.DryFireTimerEngine.MAX_SESSION_DURATION_MINUTES)
        val today = PlatformBridge.todayIsoDate()
        val existingToday = _uiState.value.sessions
            .filter { it.sessionDate == today && it.sessionType == SessionType.DRY_FIRE }
            .maxByOrNull { it.updatedAt ?: it.createdAt ?: it.id }

        val fallbackGun = _uiState.value.firearms.firstOrNull { it.isActive && it.isDefault }
            ?: _uiState.value.firearms.firstOrNull { it.isActive }

        val noteLines = mutableListOf<String>()
        val updatedEntries = existingToday?.firearmEntries?.toMutableList() ?: mutableListOf()

        for (str in strings) {
            val gun = str.firearm ?: fallbackGun
            val drillEntry = com.rangevault.domain.DryFireAnalyticsHelper.buildDrillEntry(
                drillName = str.drillName,
                repTimesSec = str.repTimesSec,
                parTimeSec = str.parTimeSec,
                notes = str.notes
            )
            if (gun != null) {
                val idx = updatedEntries.indexOfFirst { it.firearmId == gun.id }
                if (idx >= 0) {
                    updatedEntries[idx] = updatedEntries[idx].copy(drills = updatedEntries[idx].drills + drillEntry)
                } else {
                    updatedEntries.add(
                        FirearmEntry(
                            firearmId = gun.id,
                            firearmNameSnapshot = gun.name,
                            roundsFired = 0,
                            drills = listOf(drillEntry)
                        )
                    )
                }
            }
            noteLines += buildString {
                append(drillEntry.name)
                if (drillEntry.repTimesSec.isNotEmpty()) {
                    append(": ")
                    append(drillEntry.repTimesSec.joinToString(", ") { "${TargetAnalyzer.formatDecimal(it, 2)}s" })
                }
                if (!str.notes.isNullOrBlank()) {
                    append(" (")
                    append(str.notes.trim())
                    append(")")
                }
            }
        }

        val sessionNotesBlock = noteLines.joinToString("\n")
        val session: Session
        val undoRestore: Session?
        val undoDeleteId: String?

        if (existingToday != null) {
            val mergedNotes = listOfNotNull(existingToday.notes?.takeIf { it.isNotBlank() }, sessionNotesBlock)
                .joinToString("\n")
            session = existingToday.copy(
                durationMinutes = (existingToday.durationMinutes ?: 0) + safeMinutes,
                firearmIds = updatedEntries.map { it.firearmId }.distinct(),
                firearmEntries = updatedEntries,
                notes = mergedNotes
            )
            undoRestore = existingToday
            undoDeleteId = null
        } else {
            val newId = "sess-${PlatformBridge.generateUuid().take(12)}"
            session = Session(
                id = newId,
                sessionDate = today,
                sessionType = SessionType.DRY_FIRE,
                rangeId = RangeLocation.HOME_RANGE_ID,
                location = RangeLocation.HOME_RANGE_NAME,
                durationMinutes = safeMinutes.coerceAtLeast(1),
                totalRounds = 0,
                firearmIds = updatedEntries.map { it.firearmId }.distinct(),
                firearmEntries = updatedEntries,
                notes = sessionNotesBlock
            )
            undoRestore = null
            undoDeleteId = newId
        }

        val addedForToast = if (existingToday != null) safeMinutes else safeMinutes.coerceAtLeast(1)

        PlatformBridge.stopDryFireMicListener()
        PlatformBridge.stopTimerAudio()
        _uiState.update { it.copy(isDryFireTimerOpen = false) }
        scope.launch {
            repo.saveSession(session)
                .onSuccess {
                    val locale = _uiState.value.activeLocale
                    val msg = if (addedForToast > 0) {
                        if (addedForToast == 1) L10n.str(locale, "vm.dry_fire_added_one", addedForToast)
                        else L10n.str(locale, "vm.dry_fire_added_many", addedForToast)
                    } else {
                        L10n.str(locale, "vm.logged_dry_fire_drill_to_home_session")
                    }
                    showBanner(
                        message = msg,
                        actionLabel = L10n.str(locale, "vm.undo"),
                        durationMs = 4_000L,
                        onAction = {
                            scope.launch {
                                if (undoRestore != null) {
                                    repo.saveSession(undoRestore)
                                } else if (undoDeleteId != null) {
                                    repo.deleteSession(undoDeleteId)
                                }
                                showBanner(
                                    message = L10n.str(_uiState.value.activeLocale, "vm.undid_dry_fire_session_update")
                                )
                            }
                        }
                    )
                }
                .onFailure { err ->
                    showBanner(err.message ?: L10n.str(_uiState.value.activeLocale, "vm.dry_fire_save_error"))
                }
        }
    }

    fun showBanner(
        message: String,
        actionLabel: String? = null,
        durationMs: Long? = null,
        onAction: (() -> Unit)? = null
    ) {
        pendingBannerAction = onAction
        _uiState.update {
            it.copy(
                bannerMessage = message,
                bannerActionLabel = actionLabel,
                bannerDurationMs = durationMs,
                bannerSeq = it.bannerSeq + 1L
            )
        }
    }

    fun triggerBannerAction() {
        val action = pendingBannerAction
        pendingBannerAction = null
        action?.invoke()
    }

    fun dismissBanner() {
        pendingBannerAction = null
        _uiState.update {
            it.copy(
                bannerMessage = null,
                bannerActionLabel = null,
                bannerDurationMs = null
            )
        }
    }

    fun dismissPhotoStatus() {
        _uiState.update { it.copy(photoStatusMessage = null, photoStatusIsError = false) }
    }

    fun cancelGooglePhotosPicker() {
        PlatformBridge.cancelGooglePhotosPicker()
        _uiState.update {
            it.copy(
                photoPickerBusy = false,
                photoStatusMessage = null,
                photoStatusIsError = false
            )
        }
    }

    fun applyServiceWorkerUpdate() {
        PlatformBridge.applyServiceWorkerUpdate()
    }

    fun toggleDemoOfflineMode() {
        repository?.toggleSimulatedOffline()
    }

    fun setFirearmFilter(firearmId: String?) {
        _uiState.update { it.copy(selectedFirearmFilterId = firearmId) }
    }

    fun setSessionTypeFilter(type: SessionType?) {
        _uiState.update { it.copy(selectedSessionTypeFilter = type) }
    }

    // --- Session Logger & Detail Actions ---

    fun openNewSessionLogger() {
        _uiState.update {
            it.copy(
                editingSession = null,
                isSessionLoggerOpen = true,
                isSettingsOpen = false,
                viewingSession = null,
                photoPickerBusy = false,
                photoStatusMessage = null,
                photoStatusIsError = false
            )
        }
    }

    fun openEditSessionLogger(session: Session) {
        _uiState.update {
            it.copy(
                editingSession = session,
                isSessionLoggerOpen = true,
                isSettingsOpen = false,
                viewingSession = null,
                photoPickerBusy = false,
                photoStatusMessage = null,
                photoStatusIsError = false
            )
        }
    }

    fun closeSessionLogger() {
        PlatformBridge.cancelGooglePhotosPicker()
        _uiState.update {
            it.copy(
                editingSession = null,
                isSessionLoggerOpen = false,
                photoPickerBusy = false,
                photoStatusMessage = null,
                photoStatusIsError = false
            )
        }
    }

    fun openSessionDetail(session: Session) {
        _uiState.update { it.copy(viewingSession = session) }
    }

    fun closeSessionDetail() {
        _uiState.update { it.copy(viewingSession = null) }
    }

    fun saveSession(session: Session) {
        val repo = repository ?: return
        val reviewedSession = session.copy(needsReview = false)
        scope.launch {
            repo.saveSession(reviewedSession)
                .onSuccess { saved ->
                    val locale = _uiState.value.activeLocale
                    val statusHint = if (_uiState.value.syncStatus.isOnline) {
                        L10n.str(locale, "vm.saved")
                    } else {
                        L10n.str(locale, "vm.saved_offline_queued_for_sync")
                    }
                    _uiState.update {
                        it.copy(
                            isSessionLoggerOpen = false,
                            editingSession = null,
                            bannerMessage = "$statusHint: ${saved.sessionType.localizedLabel(locale)} (${saved.totalRounds} ${L10n.str(locale, "common.rds_short")})"
                        )
                    }
                }
                .onFailure { err ->
                    val locale = _uiState.value.activeLocale
                    _uiState.update { it.copy(bannerMessage = L10n.str(locale, "vm.failed_to_save_session", err.message)) }
                }
        }
    }

    fun deleteSession(sessionId: String) {
        val repo = repository ?: return
        scope.launch {
            repo.deleteSession(sessionId)
                .onSuccess {
                    val locale = _uiState.value.activeLocale
                    _uiState.update {
                        it.copy(
                            viewingSession = null,
                            isSessionLoggerOpen = false,
                            editingSession = null,
                            bannerMessage = L10n.str(locale, "vm.session_deleted_and_firearm_round_coun")
                        )
                    }
                }
                .onFailure { err ->
                    val locale = _uiState.value.activeLocale
                    _uiState.update { it.copy(bannerMessage = L10n.str(locale, "vm.delete_failed", err.message)) }
                }
        }
    }

    private fun handleCapturedTargetPhoto(
        sessionId: String,
        firearmId: String?,
        distanceYds: Int?,
        caption: String?,
        result: com.rangevault.platform.CapturedPhotoResult,
        onPhotoAdded: (SessionPhoto, Boolean, Boolean) -> Unit
    ) {
        val uid = _uiState.value.user?.uid ?: "demo-shooter"
        val resolvedSessionId = sessionId.ifBlank { "sess-${PlatformBridge.generateUuid().take(12)}" }
        val resolvedDistance = (distanceYds ?: 15).coerceIn(1, 1000)
        val isOnlineDemo = _uiState.value.user?.isDemoMode == true && _uiState.value.syncStatus.isOnline
        val initialAnalysis = TargetAnalyzer.analyze(
            preset = TargetPreset.SPLATTERBURST_12,
            targetDiameterIn = TargetPreset.SPLATTERBURST_12.defaultDiameterIn,
            distanceYds = resolvedDistance,
            calibration = result.calibration,
            rawShots = result.candidateShots
        )
        val photo = SessionPhoto(
            photoId = result.photoId,
            storagePath = "users/$uid/sessions/$resolvedSessionId/${result.photoId}.webp",
            downloadUrl = if (isOnlineDemo) result.previewDataUrl else null,
            firearmId = firearmId,
            distanceYds = resolvedDistance,
            caption = caption?.trim()?.takeIf { it.isNotEmpty() },
            uploadStatus = if (isOnlineDemo || !result.thumbnailDataUrl.isNullOrBlank()) {
                PhotoUploadStatus.UPLOADED
            } else {
                PhotoUploadStatus.PENDING_OFFLINE
            },
            thumbnailDataUrl = result.thumbnailDataUrl,
            analysis = initialAnalysis,
            localPreviewUrl = result.previewDataUrl
        )
        onPhotoAdded(photo, result.autoCalibrated, result.hasRaggedCluster)
    }

    fun captureTargetPhoto(
        sessionId: String,
        firearmId: String?,
        distanceYds: Int?,
        caption: String?,
        onPhotoAdded: (SessionPhoto, Boolean, Boolean) -> Unit
    ) {
        val uid = _uiState.value.user?.uid ?: "demo-shooter"
        val resolvedSessionId = sessionId.ifBlank { "sess-${PlatformBridge.generateUuid().take(12)}" }
        _uiState.update { it.copy(photoStatusMessage = null, photoStatusIsError = false) }
        PlatformBridge.captureAndQueuePhoto(
            userId = uid,
            sessionId = resolvedSessionId,
            onCaptured = { result ->
                _uiState.update { it.copy(photoStatusMessage = null, photoStatusIsError = false) }
                handleCapturedTargetPhoto(resolvedSessionId, firearmId, distanceYds, caption, result, onPhotoAdded)
            },
            onError = { err ->
                val msg = "Photo capture error: $err"
                _uiState.update { it.copy(photoStatusMessage = msg, photoStatusIsError = true, bannerMessage = msg) }
            }
        )
    }

    fun pickTargetPhotoFromGooglePhotos(
        sessionId: String,
        firearmId: String?,
        distanceYds: Int?,
        caption: String?,
        onPhotoAdded: (SessionPhoto, Boolean, Boolean) -> Unit
    ) {
        val uid = _uiState.value.user?.uid ?: "demo-shooter"
        val resolvedSessionId = sessionId.ifBlank { "sess-${PlatformBridge.generateUuid().take(12)}" }
        _uiState.update {
            it.copy(
                photoPickerBusy = true,
                photoStatusMessage = "Waiting for Google Photos selection — pick your target photo in the popup and click Done.",
                photoStatusIsError = false
            )
        }
        PlatformBridge.pickTargetPhotoFromGooglePhotos(
            userId = uid,
            sessionId = resolvedSessionId,
            onCaptured = { result ->
                _uiState.update {
                    it.copy(
                        photoPickerBusy = false,
                        photoStatusMessage = null,
                        photoStatusIsError = false
                    )
                }
                handleCapturedTargetPhoto(resolvedSessionId, firearmId, distanceYds, caption, result, onPhotoAdded)
            },
            onError = { err ->
                val isInfoPrompt = err.startsWith("Google Photos authorized!") ||
                    err.startsWith("Google Photos picker")
                _uiState.update {
                    it.copy(
                        photoPickerBusy = false,
                        photoStatusMessage = err,
                        photoStatusIsError = !isInfoPrompt,
                        bannerMessage = err
                    )
                }
            }
        )
    }

    fun pasteTargetPhotoFromClipboard(
        sessionId: String,
        firearmId: String?,
        distanceYds: Int?,
        caption: String?,
        onPhotoAdded: (SessionPhoto, Boolean, Boolean) -> Unit
    ) {
        val uid = _uiState.value.user?.uid ?: "demo-shooter"
        val resolvedSessionId = sessionId.ifBlank { "sess-${PlatformBridge.generateUuid().take(12)}" }
        _uiState.update { it.copy(photoStatusMessage = null, photoStatusIsError = false) }
        PlatformBridge.pasteTargetPhotoFromClipboard(
            userId = uid,
            sessionId = resolvedSessionId,
            onCaptured = { result ->
                _uiState.update { it.copy(photoStatusMessage = null, photoStatusIsError = false) }
                handleCapturedTargetPhoto(resolvedSessionId, firearmId, distanceYds, caption, result, onPhotoAdded)
            },
            onError = { err ->
                _uiState.update { it.copy(photoStatusMessage = err, photoStatusIsError = true, bannerMessage = err) }
            }
        )
    }

    // --- Firearm & Maintenance Actions ---

    fun saveFirearm(firearm: Firearm, onSaved: (Firearm) -> Unit = {}) {
        val repo = repository ?: return
        scope.launch {
            repo.saveFirearm(firearm)
                .onSuccess { saved ->
                    onSaved(saved)
                    val locale = _uiState.value.activeLocale
                    val suffix = if (saved.isDefault) L10n.str(locale, "vm.default_firearm") else ""
                    _uiState.update {
                        it.copy(
                            bannerMessage = L10n.str(locale, "vm.saved_firearm_profile", saved.name, suffix)
                        )
                    }
                }
                .onFailure { err ->
                    val locale = _uiState.value.activeLocale
                    _uiState.update { it.copy(bannerMessage = L10n.str(locale, "vm.could_not_save_firearm", err.message)) }
                }
        }
    }

    fun setDefaultFirearm(firearmId: String) {
        val repo = repository ?: return
        val locale = _uiState.value.activeLocale
        val name = _uiState.value.firearms.find { it.id == firearmId }?.name ?: L10n.str(locale, "vm.selected_firearm")
        scope.launch {
            repo.setDefaultFirearm(firearmId)
                .onSuccess {
                    _uiState.update {
                        it.copy(bannerMessage = L10n.str(locale, "vm.default_firearm_set_to", name))
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(bannerMessage = L10n.str(locale, "vm.could_not_set_default_firearm", err.message))
                    }
                }
        }
    }

    // --- Ranges & Geofence Actions ---

    fun saveRange(range: RangeLocation) {
        val repo = repository ?: return
        scope.launch {
            repo.saveRange(range)
                .onSuccess { saved ->
                    val locale = _uiState.value.activeLocale
                    val hint = if (!saved.isHome && saved.autoTrackEnabled && saved.hasCoordinates) {
                        val radiusLabel = UnitFormatter.formatGeofenceRadius(saved.radiusFeet, _uiState.value.activeMeasurementSystem)
                        " ($radiusLabel • ${L10n.str(locale, "ranges.auto_track_visits")})"
                    } else ""
                    _uiState.update {
                        it.copy(bannerMessage = L10n.str(locale, "vm.saved_location", saved.name, hint))
                    }
                }
                .onFailure { err ->
                    val locale = _uiState.value.activeLocale
                    _uiState.update { it.copy(bannerMessage = L10n.str(locale, "vm.could_not_save_range", err.message)) }
                }
        }
    }

    fun saveMultipleRanges(rangesToAdd: List<RangeLocation>) {
        val repo = repository ?: return
        if (rangesToAdd.isEmpty()) return
        scope.launch {
            var addedCount = 0
            var lastError: String? = null
            rangesToAdd.forEach { range ->
                repo.saveRange(range)
                    .onSuccess { addedCount++ }
                    .onFailure { err -> lastError = err.message }
            }
            val addedSlugs = rangesToAdd.map { RoundCountCalculator.slugify(it.name) }.toSet()
            _uiState.update { current ->
                val locale = current.activeLocale
                current.copy(
                    nearbyRanges = current.nearbyRanges.filterNot {
                        RoundCountCalculator.slugify(it.displayName) in addedSlugs
                    },
                    nearbyRangesVisible = false,
                    nearbyRangesDismissed = true,
                    bannerMessage = when {
                        addedCount > 0 -> {
                            val defaultRadius = UnitFormatter.formatGeofenceRadius(500, current.activeMeasurementSystem)
                            if (addedCount == 1) L10n.str(locale, "vm.ranges_added_one", addedCount, defaultRadius)
                            else L10n.str(locale, "vm.ranges_added_many", addedCount, defaultRadius)
                        }
                        lastError != null -> L10n.str(locale, "vm.could_not_add_ranges", lastError)
                        else -> current.bannerMessage
                    }
                )
            }
        }
    }

    // --- Onboarding & Nearby Range Discovery Actions ---

    fun dismissLocationPrompt(dontAskAgain: Boolean) {
        if (dontAskAgain && !_uiState.value.isSandboxMode) {
            PlatformBridge.setLocalBoolPref(PREF_DONT_ASK_LOCATION, true)
        }
        _uiState.update {
            it.copy(
                dontAskLocationPrompt = it.dontAskLocationPrompt || dontAskAgain,
                dismissedLocationPromptThisSession = true
            )
        }
    }

    fun dismissRangesTabPrompt() {
        if (!_uiState.value.isSandboxMode) {
            PlatformBridge.setLocalBoolPref(PREF_DISMISSED_RANGES_TAB, true)
        }
        _uiState.update { it.copy(dismissedRangesTabPrompt = true) }
    }

    fun dismissImportSessionsPrompt() {
        if (!_uiState.value.isSandboxMode) {
            PlatformBridge.setLocalBoolPref(PREF_DISMISSED_IMPORT_PROMPT, true)
        }
        _uiState.update { it.copy(dismissedImportSessionsPrompt = true) }
    }

    fun discoverNearbyRanges(radiusMiles: Int = 50) {
        _uiState.update {
            it.copy(
                nearbyRangesVisible = true,
                nearbyRangesLoading = true,
                nearbyRangesError = null,
                nearbyRangesDismissed = false
            )
        }
        PlatformBridge.getCurrentLocation(
            onLocation = { lat, lng ->
                PlatformBridge.findNearbyRanges(
                    latitude = lat,
                    longitude = lng,
                    radiusMiles = radiusMiles,
                    onResults = { results ->
                        val savedRanges = _uiState.value.shootingRanges
                        val savedSlugs = savedRanges.map { RoundCountCalculator.slugify(it.name) }.toSet()
                        val filtered = results.filter { candidate ->
                            val slug = RoundCountCalculator.slugify(candidate.displayName)
                            if (slug in savedSlugs) return@filter false
                            val dupCoords = savedRanges.any { existing ->
                                val eLat = existing.latitude
                                val eLng = existing.longitude
                                eLat != null && eLng != null &&
                                    abs(eLat - candidate.latitude) < 0.002 &&
                                    abs(eLng - candidate.longitude) < 0.002
                            }
                            !dupCoords
                        }
                        _uiState.update {
                            it.copy(
                                nearbyRanges = filtered,
                                nearbyRangesLoading = false,
                                nearbyRangesError = null,
                                nearbyRangesVisible = true
                            )
                        }
                    },
                    onError = { err ->
                        _uiState.update {
                            it.copy(
                                nearbyRangesLoading = false,
                                nearbyRangesError = err,
                                nearbyRangesVisible = true
                            )
                        }
                    }
                )
            },
            onError = { locErr ->
                _uiState.update {
                    it.copy(
                        nearbyRangesLoading = false,
                        nearbyRangesError = locErr,
                        nearbyRangesVisible = true
                    )
                }
            }
        )
    }

    fun dismissNearbyRanges() {
        _uiState.update {
            it.copy(
                nearbyRangesVisible = false,
                nearbyRangesLoading = false,
                nearbyRangesError = null,
                nearbyRangesDismissed = true
            )
        }
    }

    fun deleteRange(rangeId: String) {
        val repo = repository ?: return
        scope.launch {
            repo.deleteRange(rangeId)
                .onSuccess {
                    val locale = _uiState.value.activeLocale
                    _uiState.update { it.copy(bannerMessage = L10n.str(locale, "vm.range_removed")) }
                }
                .onFailure { err ->
                    val locale = _uiState.value.activeLocale
                    _uiState.update { it.copy(bannerMessage = L10n.str(locale, "vm.could_not_delete_range", err.message)) }
                }
        }
    }

    fun finishActiveVisit(sessionId: String) {
        val repo = repository ?: return
        scope.launch {
            repo.finishActiveVisit(sessionId)
                .onSuccess { finished ->
                    val locale = _uiState.value.activeLocale
                    _uiState.update {
                        it.copy(
                            bannerMessage = L10n.str(
                                locale,
                                "vm.visit_finished",
                                finished.location ?: L10n.str(locale, "common.range"),
                                finished.durationMinutes ?: 1
                            )
                        )
                    }
                }
                .onFailure { err ->
                    val locale = _uiState.value.activeLocale
                    _uiState.update { it.copy(bannerMessage = L10n.str(locale, "vm.could_not_stop_visit_clock", err.message)) }
                }
        }
    }

    fun requestGeofencePermissions() {
        val current = _uiState.value
        if (current.isSandboxMode && current.sandboxLocationMode != SandboxLocationMode.REAL) {
            when (current.sandboxLocationMode) {
                SandboxLocationMode.OFF -> setSandboxLocationMode(SandboxLocationMode.FOREGROUND)
                SandboxLocationMode.FOREGROUND -> setSandboxLocationMode(SandboxLocationMode.REAL)
                SandboxLocationMode.REAL -> Unit
            }
            return
        }
        PlatformBridge.requestGeofencePermissions { status ->
            _uiState.update {
                val locale = it.activeLocale
                it.copy(
                    geofenceStatus = status,
                    bannerMessage = when {
                        status.isFullyReady -> L10n.str(locale, "vm.automatic_range_tracking_enabled_range", status.activeGeofenceCount)
                        status.hasForegroundPermission && !status.hasBackgroundPermission -> L10n.str(locale, "vm.select_allow_all_the_time_for_location")
                        else -> L10n.str(locale, "vm.location_permission_is_required_for_au")
                    }
                )
            }
            // Force a fresh geofence sync right after permissions change
            lastSyncedGeofenceKey = null
            val state = _uiState.value
            val uid = state.user?.takeIf { !it.isDemoMode }?.uid
            if (uid != null && status.isFullyReady) {
                val defaultGun = state.firearms.firstOrNull { it.isActive && it.isDefault }
                    ?: state.firearms.firstOrNull { it.isActive }
                PlatformBridge.syncGeofences(
                    userId = uid,
                    rangesJson = prettyJson.encodeToString(state.ranges),
                    defaultFirearmId = defaultGun?.id,
                    defaultFirearmName = defaultGun?.name
                ) { updated ->
                    _uiState.update { it.copy(geofenceStatus = updated) }
                }
            }
        }
    }

    fun searchRangeAddress(
        query: String,
        onResults: (List<RangeSearchResult>) -> Unit,
        onError: (String) -> Unit
    ) {
        PlatformBridge.searchAddress(query, onResults, onError)
    }

    fun getCurrentGpsLocation(
        onLocation: (Double, Double) -> Unit,
        onError: (String) -> Unit
    ) {
        PlatformBridge.getCurrentLocation(onLocation, onError)
    }

    fun openExternalUrl(url: String) {
        PlatformBridge.openExternalUrl(url)
    }

    fun logMaintenance(log: MaintenanceLog) = saveMaintenance(log)

    fun saveMaintenance(log: MaintenanceLog) {
        val repo = repository ?: return
        val isEdit = log.id.isNotBlank() && _uiState.value.maintenanceLogs.any { it.id == log.id }
        scope.launch {
            repo.saveMaintenance(log)
                .onSuccess { saved ->
                    val locale = _uiState.value.activeLocale
                    val msg = if (isEdit) {
                        L10n.str(locale, "vm.maint_updated", saved.serviceType.localizedLabel(locale), saved.firearmNameSnapshot)
                    } else {
                        L10n.str(locale, "vm.maint_logged", saved.serviceType.localizedLabel(locale), saved.firearmNameSnapshot)
                    }
                    _uiState.update { it.copy(bannerMessage = msg) }
                    if (!isEdit) {
                        val firearm = _uiState.value.firearms.firstOrNull { it.id == saved.firearmId }
                        val curPref = _uiState.value.partnerPreference
                        val active = firearm?.let {
                            PartnerShopCatalog.highestActiveMilestone(listOf(it), curPref.dismissedMilestones)
                        }
                        if (active != null) {
                            persistPartnerPreference(
                                curPref.copy(dismissedMilestones = curPref.dismissedMilestones + active.key)
                            )
                        }
                    }
                }
                .onFailure { err ->
                    val locale = _uiState.value.activeLocale
                    _uiState.update { it.copy(bannerMessage = L10n.str(locale, "vm.failed_to_save_maintenance", err.message)) }
                }
        }
    }

    fun deleteMaintenance(logId: String) {
        val repo = repository ?: return
        scope.launch {
            repo.deleteMaintenance(logId)
                .onSuccess {
                    val locale = _uiState.value.activeLocale
                    _uiState.update {
                        it.copy(
                            bannerMessage = L10n.str(locale, "vm.maintenance_entry_deleted_cleaning_cou")
                        )
                    }
                }
                .onFailure { err ->
                    val locale = _uiState.value.activeLocale
                    _uiState.update { it.copy(bannerMessage = L10n.str(locale, "vm.failed_to_delete_maintenance", err.message)) }
                }
        }
    }

    // --- Ammo Inventory Actions ---

    fun restockAmmo(
        caliber: String,
        category: AmmoCategory,
        qty: Int,
        totalPaid: Double?,
        note: String?,
        lowStockThresholdOverride: Int? = null,
        purchaseDate: String = PlatformBridge.todayIsoDate()
    ) {
        val repo = repository ?: return
        val id = AmmoInventoryEngine.bucketId(caliber, category)
        val existing = _uiState.value.ammoBuckets.firstOrNull { it.id == id }
        val safeDate = purchaseDate.trim().takeIf { Regex("""^\d{4}-\d{2}-\d{2}$""").matches(it) }
            ?: PlatformBridge.todayIsoDate()
        val updated = AmmoInventoryEngine.applyRestock(
            existing = existing,
            caliber = caliber,
            category = category,
            qty = qty,
            totalPaid = totalPaid,
            note = note,
            purchaseDate = safeDate,
            purchaseId = "ap-${PlatformBridge.generateUuid().take(10)}",
            nowIso = PlatformBridge.nowIsoTimestamp(),
            lowStockThresholdOverride = lowStockThresholdOverride
        )
        scope.launch {
            repo.saveAmmoBucket(updated)
        }
    }

    fun applyRetroactiveAmmoDeductions(deductions: List<com.rangevault.domain.RetroactiveDeduction>) {
        val repo = repository ?: return
        if (deductions.isEmpty()) return
        val bySession = deductions.groupBy { it.sessionId }
        val currentSessions = _uiState.value.sessions.associateBy { it.id }
        val bucketsById = _uiState.value.ammoBuckets.associateBy { it.id }
        val liveBucketIds = bucketsById.keys
        scope.launch {
            bySession.forEach { (sessionId, items) ->
                val session = currentSessions[sessionId] ?: return@forEach
                val idxToBucket = items.associate { it.entryIndex to it.bucketId }
                val updatedEntries = session.firearmEntries.mapIndexed { idx, entry ->
                    val targetBucket = idxToBucket[idx]
                    val currentId = entry.ammoBucketId?.trim().orEmpty()
                    val canLink = currentId.isEmpty() || entry.ammoDeductedRounds <= 0 || currentId !in liveBucketIds
                    if (targetBucket != null && entry.roundsFired > 0 && canLink) {
                        entry.copy(
                            ammoBucketId = targetBucket,
                            ammoDeductedRounds = entry.roundsFired,
                            ammoCprSnapshot = bucketsById[targetBucket]?.weightedAvgCpr
                        )
                    } else {
                        entry
                    }
                }
                if (updatedEntries != session.firearmEntries) {
                    repo.saveSession(session.copy(firearmEntries = updatedEntries))
                }
            }
        }
    }

    fun adjustAmmoBucket(bucketId: String, delta: Int) {
        val repo = repository ?: return
        val current = _uiState.value.ammoBuckets.firstOrNull { it.id == bucketId } ?: return
        val nextRounds = (current.roundsRemaining + delta).coerceIn(0, 10_000_000)
        val updated = current.copy(
            roundsRemaining = nextRounds,
            dismissedLowStockAt = if (nextRounds > current.lowStockThreshold) null else current.dismissedLowStockAt,
            updatedAt = PlatformBridge.nowIsoTimestamp()
        )
        scope.launch {
            repo.saveAmmoBucket(updated)
        }
    }

    fun deleteAmmoPurchase(bucketId: String, purchaseId: String) {
        val repo = repository ?: return
        val current = _uiState.value.ammoBuckets.firstOrNull { it.id == bucketId } ?: return
        val updated = AmmoInventoryEngine.removePurchase(
            bucket = current,
            purchaseId = purchaseId,
            nowIso = PlatformBridge.nowIsoTimestamp()
        )
        if (updated == current) return
        scope.launch {
            repo.saveAmmoBucket(updated)
        }
    }

    fun deleteAmmoBucket(bucketId: String) {
        val repo = repository ?: return
        val affectedSessions = _uiState.value.sessions.filter { session ->
            session.firearmEntries.any { it.ammoBucketId == bucketId }
        }
        scope.launch {
            // Delete the bucket first so applyAmmoBucketDeltas won't write back to it while unlinking.
            repo.deleteAmmoBucket(bucketId)
            affectedSessions.forEach { session ->
                val clearedEntries = session.firearmEntries.map { entry ->
                    if (entry.ammoBucketId == bucketId) {
                        entry.copy(ammoBucketId = null, ammoDeductedRounds = 0)
                    } else {
                        entry
                    }
                }
                if (clearedEntries != session.firearmEntries) {
                    repo.saveSession(session.copy(firearmEntries = clearedEntries))
                }
            }
        }
    }

    fun dismissAmmoLowStockAlert(bucketId: String) {
        val repo = repository ?: return
        val current = _uiState.value.ammoBuckets.firstOrNull { it.id == bucketId } ?: return
        scope.launch {
            repo.saveAmmoBucket(current.copy(dismissedLowStockAt = current.roundsRemaining))
        }
    }

    fun dismissAmmoRotationAlert(bucketId: String, purchaseId: String) {
        val repo = repository ?: return
        val current = _uiState.value.ammoBuckets.firstOrNull { it.id == bucketId } ?: return
        scope.launch {
            repo.saveAmmoBucket(current.copy(dismissedRotationPurchaseId = purchaseId))
        }
    }

    fun updateAmmoBucketAlerts(bucketId: String, lowStockThreshold: Int, rotationMonths: Int) {
        val repo = repository ?: return
        val current = _uiState.value.ammoBuckets.firstOrNull { it.id == bucketId } ?: return
        val safeLow = lowStockThreshold.coerceIn(0, 1_000_000)
        val safeRot = rotationMonths.coerceIn(0, 120)
        val updated = current.copy(
            lowStockThreshold = safeLow,
            customLowStockThreshold = true,
            rotationMonths = safeRot,
            dismissedLowStockAt = if (safeLow != current.lowStockThreshold) null else current.dismissedLowStockAt,
            dismissedRotationPurchaseId = if (safeRot != current.effectiveRotationMonths) null else current.dismissedRotationPurchaseId,
            updatedAt = PlatformBridge.nowIsoTimestamp()
        )
        scope.launch {
            repo.saveAmmoBucket(updated)
        }
    }

    fun openAmmoRestock(bucketId: String) {
        _uiState.update {
            it.copy(
                activeTab = AppTab.FIREARMS,
                pendingOpenAmmoTab = true,
                pendingRestockBucketId = bucketId
            )
        }
    }

    fun clearPendingAmmoNavigation() {
        _uiState.update {
            it.copy(
                pendingOpenAmmoTab = false,
                pendingRestockBucketId = null
            )
        }
    }

    // --- CSV Import & Export Actions ---

    fun downloadCsvTemplate() {
        PlatformBridge.triggerTextDownload(
            filename = "rangevault-import-template.csv",
            mimeType = "text/csv;charset=utf-8",
            content = CsvEngine.generateTemplateCsv()
        )
        _uiState.update { it.copy(bannerMessage = L10n.str(it.activeLocale, "vm.csv_template_downloaded", "rangevault-import-template.csv")) }
    }

    fun pickCsvFile() {
        PlatformBridge.pickCsvFile(
            onLoaded = { filename, content ->
                loadCsvContent(filename, content)
            },
            onError = { err ->
                _uiState.update { it.copy(bannerMessage = L10n.str(it.activeLocale, "vm.csv_load_error", err)) }
            }
        )
    }

    fun loadCsvContent(filename: String?, content: String) {
        val parsed = CsvEngine.parseCsv(content)
        val mapping = CsvEngine.autoMapHeaders(parsed.headers)
        val state = _uiState.value
        val existingHashes = state.sessions.mapNotNull { it.importHash }.toSet()
        val preview = if (parsed.headers.isNotEmpty()) {
            CsvEngine.buildImportPreview(
                table = parsed,
                columnMapping = mapping,
                existingFirearms = state.firearms,
                existingImportHashes = existingHashes,
                createMissingFirearms = state.csvImport.createMissingFirearms
            )
        } else null

        _uiState.update {
            it.copy(
                csvImport = CsvImportUiState(
                    filename = filename,
                    rawText = content,
                    parsedTable = parsed.takeIf { t -> t.headers.isNotEmpty() },
                    columnMapping = mapping,
                    createMissingFirearms = state.csvImport.createMissingFirearms,
                    preview = preview,
                    lastImportSummary = null
                )
            )
        }
    }

    fun updateCsvColumnMapping(colIndex: Int, target: CsvTargetField) {
        _uiState.update { state ->
            val tbl = state.csvImport.parsedTable ?: return@update state
            val newMap = state.csvImport.columnMapping.toMutableMap().apply { put(colIndex, target) }
            val existingHashes = state.sessions.mapNotNull { it.importHash }.toSet()
            val preview = CsvEngine.buildImportPreview(
                table = tbl,
                columnMapping = newMap,
                existingFirearms = state.firearms,
                existingImportHashes = existingHashes,
                createMissingFirearms = state.csvImport.createMissingFirearms
            )
            state.copy(csvImport = state.csvImport.copy(columnMapping = newMap, preview = preview))
        }
    }

    fun toggleCreateMissingFirearms(enabled: Boolean) {
        _uiState.update { state ->
            val tbl = state.csvImport.parsedTable
            val existingHashes = state.sessions.mapNotNull { it.importHash }.toSet()
            val preview = tbl?.let {
                CsvEngine.buildImportPreview(
                    table = it,
                    columnMapping = state.csvImport.columnMapping,
                    existingFirearms = state.firearms,
                    existingImportHashes = existingHashes,
                    createMissingFirearms = enabled
                )
            }
            state.copy(csvImport = state.csvImport.copy(createMissingFirearms = enabled, preview = preview))
        }
    }

    fun commitCsvImport() {
        val repo = repository ?: return
        val state = _uiState.value
        val preview = state.csvImport.preview ?: return
        val chunks = CsvEngine.buildWriteBatchChunks(preview, state.csvImport.createMissingFirearms)
        if (chunks.isEmpty()) {
            _uiState.update { it.copy(bannerMessage = L10n.str(it.activeLocale, "vm.csv_no_eligible")) }
            return
        }

        _uiState.update { it.copy(csvImport = it.csvImport.copy(isCommitting = true)) }
        scope.launch {
            repo.commitImportChunks(chunks)
                .onSuccess { importedCount ->
                    val createdGuns = if (state.csvImport.createMissingFirearms) preview.missingFirearms.size else 0
                    val summary = L10n.str(_uiState.value.activeLocale, "vm.csv_imported_summary", importedCount, preview.duplicateCount)
                    _uiState.update {
                        it.copy(
                            csvImport = it.csvImport.copy(isCommitting = false, lastImportSummary = summary),
                            bannerMessage = summary
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            csvImport = it.csvImport.copy(isCommitting = false),
                            bannerMessage = L10n.str(it.activeLocale, "vm.csv_import_failed", err.message ?: "")
                        )
                    }
                }
        }
    }

    fun exportAllSessionsCsv() {
        val csv = CsvEngine.exportSessionsToCsv(_uiState.value.sessions)
        val today = PlatformBridge.todayIsoDate()
        PlatformBridge.triggerTextDownload(
            filename = "rangevault-sessions-$today.csv",
            mimeType = "text/csv;charset=utf-8",
            content = csv
        )
        _uiState.update { it.copy(bannerMessage = L10n.str(it.activeLocale, "vm.csv_exported", _uiState.value.sessions.size)) }
    }

    fun exportFullJsonBackup() {
        val state = _uiState.value
        val archive = BackupArchive(
            exportedAt = PlatformBridge.nowIsoTimestamp(),
            firearms = state.firearms,
            ranges = state.ranges,
            sessions = state.sessions,
            maintenanceLogs = state.maintenanceLogs
        )
        val today = PlatformBridge.todayIsoDate()
        PlatformBridge.triggerTextDownload(
            filename = "rangevault-backup-$today.json",
            mimeType = "application/json;charset=utf-8",
            content = prettyJson.encodeToString(archive)
        )
        _uiState.update { it.copy(bannerMessage = L10n.str(it.activeLocale, "vm.json_backup_exported")) }
    }

    private data class Tuple4<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)
    private data class Tuple7<A, B, C, D, E, F, G>(val a: A, val b: B, val c: C, val d: D, val e: E, val f: F, val g: G)
}
