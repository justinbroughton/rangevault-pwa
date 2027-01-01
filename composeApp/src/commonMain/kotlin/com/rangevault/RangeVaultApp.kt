package com.rangevault

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.rangevault.domain.LocalMeasurementSystem
import com.rangevault.domain.PaywallTrigger
import com.rangevault.ui.components.PartnerShopWelcomeDialog
import com.rangevault.i18n.LocalAppLocale
import com.rangevault.i18n.localizedDisplayText
import com.rangevault.i18n.localizedLabel
import com.rangevault.i18n.localizedShortTitle
import com.rangevault.i18n.localizedTitle
import com.rangevault.i18n.t
import com.rangevault.model.MaintenanceLog
import com.rangevault.model.ServiceType
import com.rangevault.platform.PlatformBridge
import com.rangevault.state.AppTab
import com.rangevault.state.RangeVaultViewModel
import com.rangevault.ui.PlatformBackHandler
import com.rangevault.ui.TestTags
import com.rangevault.ui.enableTestTagsAsResourceId
import com.rangevault.ui.components.CoachArrowDirection
import com.rangevault.ui.components.CoachmarkBubble
import com.rangevault.ui.components.DryFireTimerDialog
import com.rangevault.ui.components.PaywallDialog
import com.rangevault.ui.icons.RangeIcons
import com.rangevault.ui.screens.AnalyticsScreen
import com.rangevault.ui.screens.AuthScreen
import com.rangevault.ui.screens.DashboardScreen
import com.rangevault.ui.screens.DataImportExportScreen
import com.rangevault.ui.screens.FirearmsScreen
import com.rangevault.ui.screens.PendingRangeVisitsScreen
import com.rangevault.ui.screens.RangesScreen
import com.rangevault.ui.screens.SessionDetailDialog
import com.rangevault.ui.screens.SessionLoggerScreen
import com.rangevault.ui.screens.SessionsLogScreen
import com.rangevault.ui.theme.RangeColors
import com.rangevault.ui.theme.RangeVaultTheme

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun RangeVaultApp(
    viewModel: RangeVaultViewModel = remember { RangeVaultViewModel() }
) {
    val state by viewModel.uiState.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    var showSignOutConfirm by remember { mutableStateOf(false) }

    LaunchedEffect(state.bannerMessage, state.bannerSeq) {
        val msg = state.bannerMessage ?: return@LaunchedEffect
        val actionLabel = state.bannerActionLabel
        val customDurationMs = state.bannerDurationMs
        snackbarHostState.currentSnackbarData?.dismiss()
        val isErrorLike = msg.contains("failed", ignoreCase = true) ||
            msg.contains("could not", ignoreCase = true) ||
            msg.contains("error", ignoreCase = true)
        val autoDismissMs = customDurationMs ?: if (isErrorLike) 4_000L else 2_500L
        val timerJob = launch {
            delay(autoDismissMs)
            snackbarHostState.currentSnackbarData?.dismiss()
        }
        try {
            val result = snackbarHostState.showSnackbar(
                message = msg,
                actionLabel = actionLabel,
                duration = SnackbarDuration.Indefinite
            )
            if (result == SnackbarResult.ActionPerformed) {
                viewModel.triggerBannerAction()
            }
        } finally {
            timerJob.cancel()
            // Only clear if another banner wasn't already queued (e.g., by triggerBannerAction)
            if (viewModel.uiState.value.bannerSeq == state.bannerSeq) {
                viewModel.dismissBanner()
            }
        }
    }

    RangeVaultTheme(darkTheme = state.isDarkMode) {
      CompositionLocalProvider(
          LocalAppLocale provides state.activeLocale,
          LocalMeasurementSystem provides state.activeMeasurementSystem
      ) {
        Surface(
            modifier = Modifier.fillMaxSize().enableTestTagsAsResourceId(),
            color = MaterialTheme.colorScheme.background
        ) {
            if (state.user == null) {
                AuthScreen(
                    state = state,
                    onGoogleSignIn = viewModel::signInWithGoogle,
                    onAppleSignIn = viewModel::signInWithApple,
                    onEnterDemoMode = viewModel::enterDemoMode,
                    onOpenUrl = viewModel::openExternalUrl
                )
                return@Surface
            }

            if (state.isSessionLoggerOpen) {
                Box(modifier = Modifier.fillMaxSize()) {
                    SessionLoggerScreen(
                        state = state,
                        editingSession = state.editingSession,
                        onCancel = viewModel::closeSessionLogger,
                        onSave = viewModel::saveSession,
                        onDelete = viewModel::deleteSession,
                        onCapturePhoto = viewModel::captureTargetPhoto,
                        onPickGooglePhotos = viewModel::pickTargetPhotoFromGooglePhotos,
                        onPasteClipboardPhoto = viewModel::pasteTargetPhotoFromClipboard,
                        onDismissPhotoStatus = viewModel::dismissPhotoStatus,
                        onCancelGooglePhotos = viewModel::cancelGooglePhotosPicker,
                        onSetDefaultFirearm = viewModel::setDefaultFirearm,
                        onSaveFirearm = viewModel::saveFirearm,
                        onCreateFirearm = { firearm, onSaved -> viewModel.saveFirearm(firearm, onSaved) },
                        onFinishActiveVisit = viewModel::finishActiveVisit,
                        onSelectHandedness = viewModel::setShooterHandedness,
                        onLoadPhotoBlob = viewModel::loadPhotoBlob,
                        onRequestUpgrade = { viewModel.openPaywall(PaywallTrigger.TARGET_ANALYZER) },
                        onShowUndoToast = { msg, undoLabel, onUndo ->
                            viewModel.showBanner(
                                message = msg,
                                actionLabel = undoLabel,
                                durationMs = 4_000L,
                                onAction = onUndo
                            )
                        }
                    )
                    SwipeableSnackbarHost(
                        hostState = snackbarHostState,
                        modifier = Modifier.align(Alignment.BottomCenter)
                    )
                    if (state.isPaywallOpen) {
                        PaywallDialog(
                            proState = state.proState,
                            trigger = state.paywallTrigger,
                            onDismiss = viewModel::closePaywall,
                            onPurchase = viewModel::purchaseProPackage,
                            onRestore = viewModel::restoreProPurchases,
                            onOpenUrl = viewModel::openExternalUrl
                        )
                    }
                }
                return@Surface
            }

            if (state.unfilledPastVisits.isNotEmpty()) {
                Box(modifier = Modifier.fillMaxSize()) {
                    PendingRangeVisitsScreen(
                        unfilledVisits = state.unfilledPastVisits,
                        activeVisit = state.activeVisitSession,
                        onFillIn = viewModel::openEditSessionLogger,
                        onDiscard = viewModel::deleteSession
                    )
                    SwipeableSnackbarHost(
                        hostState = snackbarHostState,
                        modifier = Modifier.align(Alignment.BottomCenter)
                    )
                }
                return@Surface
            }

            if (state.isSettingsOpen) {
                PlatformBackHandler(enabled = true) { viewModel.closeSettings() }
                Box(modifier = Modifier.fillMaxSize()) {
                    DataImportExportScreen(
                        state = state,
                        onClose = viewModel::closeSettings,
                        focusCsvImport = state.settingsFocusCsvImport,
                        onConsumedFocusCsvImport = viewModel::clearSettingsCsvFocus,
                        onDownloadTemplate = viewModel::downloadCsvTemplate,
                        onPickCsvFile = viewModel::pickCsvFile,
                        onLoadCsvText = viewModel::loadCsvContent,
                        onUpdateColumnMapping = viewModel::updateCsvColumnMapping,
                        onToggleCreateMissingFirearms = viewModel::toggleCreateMissingFirearms,
                        onCommitImport = viewModel::commitCsvImport,
                        onExportSessionsCsv = viewModel::exportAllSessionsCsv,
                        onExportJsonBackup = viewModel::exportFullJsonBackup,
                        onSelectLanguage = viewModel::setAppLanguage,
                        onSelectMeasurementSystem = viewModel::setMeasurementSystem,
                        onSelectHandedness = viewModel::setShooterHandedness,
                        onToggleDarkMode = viewModel::toggleDarkMode,
                        onDeleteAccount = viewModel::deleteAccount,
                        onOpenUrl = viewModel::openExternalUrl,
                        onOpenPaywall = viewModel::openPaywall,
                        onRestorePurchases = viewModel::restoreProPurchases,
                        onManageSubscriptions = viewModel::openManageSubscriptions,
                        onToggleSimulateFreeTier = viewModel::setSimulateFreeTier,
                        onLaunchEmptySandbox = { viewModel.enterDeveloperSandbox(startEmpty = true) },
                        onLaunchSampleSandbox = { viewModel.enterDeveloperSandbox(startEmpty = false) },
                        onSeedMultiYearSessions = { viewModel.seedMultiYearDemoSessions(200) },
                        onResetSandbox = viewModel::resetDeveloperSandbox,
                        onExitSandbox = viewModel::exitDeveloperSandbox,
                        onResetOnboardingTips = viewModel::resetOnboardingTips,
                        onApplyPartnerCode = viewModel::lookupPartnerCode,
                        onClearPartnerCodeError = viewModel::clearPartnerCodeError,
                        onRemovePreferredShop = viewModel::removePreferredShop,
                        onDemoPartnerCard = viewModel::launchE2PartnerDemoInSandbox
                    )
                    SwipeableSnackbarHost(
                        hostState = snackbarHostState,
                        modifier = Modifier.align(Alignment.BottomCenter)
                    )
                    if (state.isPaywallOpen) {
                        PaywallDialog(
                            proState = state.proState,
                            trigger = state.paywallTrigger,
                            onDismiss = viewModel::closePaywall,
                            onPurchase = viewModel::purchaseProPackage,
                            onRestore = viewModel::restoreProPurchases,
                            onOpenUrl = viewModel::openExternalUrl
                        )
                    }
                    state.pendingPartnerWelcomeShop?.let { shop ->
                        PartnerShopWelcomeDialog(
                            shop = shop,
                            alreadyUsedTrial = state.partnerPreference.partnerTrialCode != null,
                            onDismiss = viewModel::dismissPartnerWelcome,
                            onConfirm = { optIn -> viewModel.confirmPartnerActivation(shop, optIn) }
                        )
                    }
                }
                return@Surface
            }

            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val isDesktop = maxWidth >= 840.dp
                val showFirearmsTabCoach = state.hasLoadedInitialData &&
                    state.firearms.isEmpty() &&
                    state.activeTab != AppTab.FIREARMS
                val showRangesTabCoach = state.hasLoadedInitialData &&
                    state.firearms.isNotEmpty() &&
                    state.shootingRanges.isEmpty() &&
                    !state.dismissedRangesTabPrompt &&
                    state.activeTab != AppTab.RANGES
                val rangesStepFinishedOnRangesTab = state.activeTab != AppTab.RANGES ||
                    state.shootingRanges.isNotEmpty() ||
                    state.nearbyRangesDismissed ||
                    state.dismissedLocationPromptThisSession ||
                    state.dontAskLocationPrompt ||
                    state.nearbyRangesError != null ||
                    (!state.nearbyRangesLoading && state.nearbyRangesVisible && state.nearbyRanges.isEmpty())
                val showImportSessionsCoach = state.hasLoadedInitialData &&
                    state.firearms.isNotEmpty() &&
                    (state.shootingRanges.isNotEmpty() || state.dismissedRangesTabPrompt) &&
                    rangesStepFinishedOnRangesTab &&
                    state.sessions.isEmpty() &&
                    !state.dismissedImportSessionsPrompt
                val hasBottomTabCoachOnMobile = !isDesktop && (showFirearmsTabCoach || showRangesTabCoach)

                Scaffold(
                    containerColor = MaterialTheme.colorScheme.background,
                    snackbarHost = { SwipeableSnackbarHost(snackbarHostState) },
                    topBar = {
                        Column {
                            TopAppBar(
                                colors = TopAppBarDefaults.topAppBarColors(
                                    containerColor = MaterialTheme.colorScheme.surface
                                ),
                                title = {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(
                                            imageVector = RangeIcons.Target,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(22.dp)
                                        )
                                        Column(modifier = Modifier.padding(end = 4.dp)) {
                                            Text(
                                                text = "RangeVault",
                                                style = MaterialTheme.typography.titleMedium,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1,
                                                softWrap = false,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            state.user?.maskedEmail?.let { masked ->
                                                Text(
                                                    text = masked,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    softWrap = false,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                    }
                                },
                                actions = {
                                    // Sync Status Pill (clicking in Demo Mode toggles offline simulation)
                                    val sync = state.syncStatus
                                    val pillColor = if (sync.isSynced) RangeColors.SyncEmerald else RangeColors.TacticalAmber
                                    Surface(
                                        shape = RoundedCornerShape(20.dp),
                                        color = pillColor.copy(alpha = 0.16f),
                                        border = BorderStroke(1.dp, pillColor.copy(alpha = 0.5f)),
                                        modifier = Modifier
                                            .padding(end = 6.dp)
                                            .clickable(enabled = sync.isDemoMode) { viewModel.toggleDemoOfflineMode() }
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Icon(
                                                imageVector = if (sync.isSynced) RangeIcons.CloudDone else RangeIcons.CloudOff,
                                                contentDescription = "Sync status",
                                                tint = pillColor,
                                                modifier = Modifier.size(14.dp)
                                            )
                                            Text(
                                                text = sync.localizedDisplayText(state.activeLocale),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = pillColor,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                softWrap = false,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }

                                    IconButton(
                                        onClick = { viewModel.openSettings(focusCsvImport = false) },
                                        modifier = Modifier.testTag(TestTags.NAV_DATA)
                                    ) {
                                        Icon(
                                            imageVector = RangeIcons.Settings,
                                            contentDescription = t("app.settings_data"),
                                            tint = MaterialTheme.colorScheme.onSurface
                                        )
                                    }

                                    IconButton(
                                        onClick = { showSignOutConfirm = true },
                                        modifier = Modifier.testTag(TestTags.TOP_SIGN_OUT_BTN)
                                    ) {
                                        Icon(
                                            imageVector = RangeIcons.SignOut,
                                            contentDescription = t("app.sign_out")
                                        )
                                    }
                                }
                            )

                            // Developer Sandbox Banner (only shown while testing inside temporary local sandbox)
                            if (state.isSandboxMode) {
                                Surface(
                                    color = RangeColors.TacticalAmber.copy(alpha = 0.16f),
                                    border = BorderStroke(1.dp, RangeColors.TacticalAmber.copy(alpha = 0.55f)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 10.dp, vertical = 4.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = t("app.sandbox"),
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.Bold,
                                                color = RangeColors.TacticalAmber,
                                                maxLines = 1,
                                                softWrap = false
                                            )
                                            Surface(
                                                shape = RoundedCornerShape(14.dp),
                                                color = MaterialTheme.colorScheme.surface,
                                                border = BorderStroke(1.dp, RangeColors.TacticalAmber.copy(alpha = 0.65f)),
                                                modifier = Modifier.clickable(onClick = viewModel::cycleSandboxLocationMode)
                                            ) {
                                                Text(
                                                    text = state.sandboxLocationMode.localizedLabel(state.activeLocale),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                    maxLines = 1,
                                                    softWrap = false,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                                )
                                            }
                                        }
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            TextButton(
                                                onClick = viewModel::resetDeveloperSandbox,
                                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                            ) {
                                                Text(
                                                    t("app.reset"),
                                                    style = MaterialTheme.typography.labelMedium,
                                                    maxLines = 1,
                                                    softWrap = false
                                                )
                                            }
                                            TextButton(
                                                onClick = viewModel::exitDeveloperSandbox,
                                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                            ) {
                                                Text(
                                                    t("app.exit"),
                                                    style = MaterialTheme.typography.labelMedium,
                                                    fontWeight = FontWeight.Bold,
                                                    color = RangeColors.TacticalAmber,
                                                    maxLines = 1,
                                                    softWrap = false
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            // Non-intrusive Service Worker Update Banner (only shown when idle & update ready)
                            if (state.swUpdateAvailable) {
                                Surface(
                                    color = MaterialTheme.colorScheme.primaryContainer,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = t("app.update_available_tap_to_reload"),
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer
                                        )
                                        TextButton(onClick = viewModel::applyServiceWorkerUpdate) {
                                            Text(t("app.reload"), fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                            }
                        }
                    },
                    floatingActionButton = {
                        if (state.activeTab != AppTab.DATA && !hasBottomTabCoachOnMobile) {
                            ExtendedFloatingActionButton(
                                onClick = viewModel::openNewSessionLogger,
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.testTag(TestTags.FAB_LOG_SESSION)
                            ) {
                                Icon(RangeIcons.Add, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text(t("app.log_session"), fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                            }
                        }
                    },
                    bottomBar = {
                        if (!isDesktop) {
                            NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                                AppTab.entries.filter { it.showInBottomNav }.forEach { tab ->
                                    NavigationBarItem(
                                        selected = state.activeTab == tab,
                                        onClick = { viewModel.selectTab(tab) },
                                        modifier = Modifier.testTag(tabTestTag(tab)),
                                        icon = { Icon(tabIcon(tab), contentDescription = tab.localizedTitle(state.activeLocale)) },
                                        label = {
                                            Text(
                                                text = tab.localizedShortTitle(state.activeLocale),
                                                fontSize = 10.sp,
                                                letterSpacing = (-0.2).sp,
                                                maxLines = 1,
                                                softWrap = false,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    )
                                }
                            }
                        }
                    }
                ) { innerPadding ->
                    Row(
                        modifier = Modifier.fillMaxSize().padding(innerPadding)
                    ) {
                        if (isDesktop) {
                            NavigationRail(containerColor = MaterialTheme.colorScheme.surface) {
                                AppTab.entries.filter { it.showInBottomNav }.forEach { tab ->
                                    NavigationRailItem(
                                        selected = state.activeTab == tab,
                                        onClick = { viewModel.selectTab(tab) },
                                        modifier = Modifier.testTag(tabTestTag(tab)),
                                        icon = { Icon(tabIcon(tab), contentDescription = tab.localizedTitle(state.activeLocale)) },
                                        label = { Text(tab.localizedTitle(state.activeLocale)) }
                                    )
                                }
                            }
                        }

                        Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                            when (state.activeTab) {
                                AppTab.DASHBOARD -> DashboardScreen(
                                    state = state,
                                    onSelectFirearmFilter = { id ->
                                        if (id != null) {
                                            viewModel.openFirearmSessions(id)
                                        } else {
                                            viewModel.setFirearmFilter(null)
                                        }
                                    },
                                    onSessionClick = viewModel::openSessionDetail,
                                    onEditSession = viewModel::openEditSessionLogger,
                                    onFinishActiveVisit = viewModel::finishActiveVisit,
                                    onQuickLogCleaning = { firearm ->
                                        viewModel.logMaintenance(
                                            MaintenanceLog(
                                                firearmId = firearm.id,
                                                firearmNameSnapshot = firearm.name,
                                                serviceDate = PlatformBridge.todayIsoDate(),
                                                serviceType = ServiceType.CLEANING,
                                                roundCountAtService = firearm.lifetimeRounds,
                                                notes = "Quick cleaning logged from Dashboard"
                                            )
                                        )
                                    },
                                    onOpenDryFireTimer = viewModel::openDryFireTimer,
                                    onOpenSessionsLog = { viewModel.selectTab(AppTab.LOG) },
                                    onOpenCsvImport = { viewModel.openSettings(focusCsvImport = true) },
                                    onOpenFirearmMaintenance = viewModel::openFirearmMaintenance,
                                    onOpenAmmoRestock = viewModel::openAmmoRestock,
                                    onDismissAmmoAlert = viewModel::dismissAmmoLowStockAlert,
                                    onDismissAmmoRotationAlert = viewModel::dismissAmmoRotationAlert,
                                    onOpenExternalUrl = viewModel::openExternalUrl,
                                    onDismissMilestones = viewModel::dismissGunsmithMilestones
                                )

                                AppTab.LOG -> SessionsLogScreen(
                                    state = state,
                                    onSelectFirearmFilter = viewModel::setFirearmFilter,
                                    onSelectSessionTypeFilter = viewModel::setSessionTypeFilter,
                                    onSessionClick = viewModel::openSessionDetail,
                                    onEditSession = viewModel::openEditSessionLogger,
                                    onFinishActiveVisit = viewModel::finishActiveVisit,
                                    onLoadFullHistory = viewModel::loadFullSessionHistory,
                                    onOpenCsvImport = { viewModel.openSettings(focusCsvImport = true) }
                                )

                                AppTab.ANALYTICS -> AnalyticsScreen(
                                    state = state,
                                    onOpenNewSession = viewModel::openNewSessionLogger,
                                    onOpenDryFireTimer = viewModel::openDryFireTimer,
                                    onSelectHandedness = viewModel::setShooterHandedness,
                                    onLoadFullHistory = viewModel::loadFullSessionHistory,
                                    onLoadPhotoBlob = viewModel::loadPhotoBlob,
                                    onRequestUpgrade = { viewModel.openPaywall(PaywallTrigger.ANALYTICS) }
                                )

                                AppTab.RANGES -> RangesScreen(
                                    state = state,
                                    onSaveRange = viewModel::saveRange,
                                    onSaveMultipleRanges = viewModel::saveMultipleRanges,
                                    onDeleteRange = viewModel::deleteRange,
                                    onRequestGeofencePermissions = viewModel::requestGeofencePermissions,
                                    onDismissLocationPrompt = viewModel::dismissLocationPrompt,
                                    onDiscoverNearbyRanges = { viewModel.discoverNearbyRanges(50) },
                                    onDismissNearbyRanges = viewModel::dismissNearbyRanges,
                                    onSearchAddress = viewModel::searchRangeAddress,
                                    onGetCurrentGps = viewModel::getCurrentGpsLocation,
                                    onOpenMaps = viewModel::openExternalUrl,
                                    onRequestUpgrade = { viewModel.openPaywall(PaywallTrigger.AUTO_GEOFENCING) }
                                )

                                AppTab.FIREARMS -> FirearmsScreen(
                                    state = state,
                                    onSaveFirearm = viewModel::saveFirearm,
                                    onSetDefaultFirearm = viewModel::setDefaultFirearm,
                                    onLogMaintenance = viewModel::saveMaintenance,
                                    onDeleteMaintenance = viewModel::deleteMaintenance,
                                    onRestockAmmo = viewModel::restockAmmo,
                                    onApplyRetroactiveDeductions = viewModel::applyRetroactiveAmmoDeductions,
                                    onAdjustAmmo = viewModel::adjustAmmoBucket,
                                    onUpdateAmmoAlerts = viewModel::updateAmmoBucketAlerts,
                                    onDeleteAmmoPurchase = viewModel::deleteAmmoPurchase,
                                    onDeleteAmmoBucket = viewModel::deleteAmmoBucket,
                                    onAiScansUsed = viewModel::recordAiAmmoScansUsed,
                                    onRequestAiUpgrade = { viewModel.openPaywall(PaywallTrigger.AI_AMMO_SCAN) },
                                    onOpenExternalUrl = viewModel::openExternalUrl,
                                    onConsumedPendingMaintenance = viewModel::clearPendingFirearmMaintenance,
                                    onConsumedPendingAmmo = viewModel::clearPendingAmmoNavigation
                                )

                                AppTab.DATA -> Unit
                            }

                            if (showFirearmsTabCoach) {
                                CoachmarkBubble(
                                    title = t("app.step_1_add_your_first_firearm"),
                                    body = t("app.open_the_firearms_tab_to_add_a_firearm"),
                                    arrowDirection = if (isDesktop) CoachArrowDirection.LEFT else CoachArrowDirection.DOWN,
                                    arrowBias = if (isDesktop) 0.5f else 0.90f,
                                    primaryActionLabel = t("app.open_firearms"),
                                    onPrimaryAction = { viewModel.selectTab(AppTab.FIREARMS) },
                                    dismissLabel = null,
                                    modifier = if (isDesktop) {
                                        Modifier
                                            .align(Alignment.TopStart)
                                            .padding(start = 6.dp, top = 168.dp)
                                            .widthIn(max = 340.dp)
                                    } else {
                                        Modifier
                                            .align(Alignment.BottomCenter)
                                            .padding(horizontal = 12.dp, vertical = 4.dp)
                                    }
                                )
                            } else if (showRangesTabCoach) {
                                CoachmarkBubble(
                                    title = t("app.step_2_add_your_shooting_ranges"),
                                    body = t("app.open_the_ranges_tab_to_discover_nearby"),
                                    arrowDirection = if (isDesktop) CoachArrowDirection.LEFT else CoachArrowDirection.DOWN,
                                    arrowBias = if (isDesktop) 0.5f else 0.70f,
                                    primaryActionLabel = t("app.open_ranges"),
                                    onPrimaryAction = {
                                        viewModel.dismissRangesTabPrompt()
                                        viewModel.selectTab(AppTab.RANGES)
                                    },
                                    dismissLabel = t("app.later"),
                                    onDismiss = viewModel::dismissRangesTabPrompt,
                                    modifier = if (isDesktop) {
                                        Modifier
                                            .align(Alignment.TopStart)
                                            .padding(start = 6.dp, top = 112.dp)
                                            .widthIn(max = 340.dp)
                                    } else {
                                        Modifier
                                            .align(Alignment.BottomCenter)
                                            .padding(horizontal = 12.dp, vertical = 4.dp)
                                    }
                                )
                            } else if (showImportSessionsCoach) {
                                CoachmarkBubble(
                                    title = t("app.step_3_log_or_import_sessions"),
                                    body = t("app.already_track_your_range_visits_in_a_s"),
                                    arrowDirection = CoachArrowDirection.UP,
                                    arrowBias = 0.80f,
                                    primaryActionLabel = t("app.import_csv"),
                                    onPrimaryAction = {
                                        viewModel.dismissImportSessionsPrompt()
                                        viewModel.openSettings(focusCsvImport = true)
                                    },
                                    dismissLabel = t("app.got_it"),
                                    onDismiss = viewModel::dismissImportSessionsPrompt,
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(horizontal = 12.dp, vertical = 4.dp)
                                        .widthIn(max = 360.dp)
                                )
                            }
                        }
                    }
                }

                state.viewingSession?.let { session ->
                    SessionDetailDialog(
                        session = session,
                        firearms = state.firearms,
                        ammoBuckets = state.ammoBuckets,
                        ranges = state.ranges,
                        handedness = state.shooterHandedness,
                        onSelectHandedness = viewModel::setShooterHandedness,
                        onLoadPhotoBlob = viewModel::loadPhotoBlob,
                        onDismiss = viewModel::closeSessionDetail,
                        onEdit = { viewModel.openEditSessionLogger(session) },
                        onDelete = { viewModel.deleteSession(session.id) }
                    )
                }

                if (state.isDryFireTimerOpen) {
                    DryFireTimerDialog(
                        firearms = state.firearms,
                        dryFireModelBetaEnabled = state.user?.dryFireModelBeta == true,
                        isSignedInForCloudReport = state.user?.let { !it.isDemoMode } == true,
                        onDismiss = { elapsedMinutes, selectedGun ->
                            viewModel.closeDryFireTimer(
                                elapsedMinutes = elapsedMinutes,
                                firearm = selectedGun
                            )
                        },
                        onSaveResult = { res ->
                            viewModel.saveDryFireTimerStrings(
                                strings = res.strings,
                                durationMinutes = res.durationMinutes
                            )
                        },
                        onSaveFirearm = viewModel::saveFirearm
                    )
                }

                if (showSignOutConfirm) {
                AlertDialog(
                    modifier = Modifier.enableTestTagsAsResourceId(),
                    onDismissRequest = { showSignOutConfirm = false },
                    title = { Text(t("app.sign_out_confirm_title"), fontWeight = FontWeight.Bold) },
                    text = { Text(t("app.sign_out_confirm_body"), style = MaterialTheme.typography.bodyMedium) },
                    confirmButton = {
                        Button(
                            onClick = {
                                showSignOutConfirm = false
                                viewModel.signOut()
                            },
                            modifier = Modifier.testTag(TestTags.SIGN_OUT_CONFIRM_BTN)
                        ) {
                            Text(t("app.sign_out_confirm_btn"), fontWeight = FontWeight.Bold)
                        }
                    },
                    dismissButton = {
                        TextButton(
                            onClick = { showSignOutConfirm = false },
                            modifier = Modifier.testTag(TestTags.SIGN_OUT_CANCEL_BTN)
                        ) {
                            Text(t("dfreport.cancel"))
                        }
                    }
                )
            }

            if (state.isPaywallOpen) {
                    PaywallDialog(
                        proState = state.proState,
                        trigger = state.paywallTrigger,
                        onDismiss = viewModel::closePaywall,
                        onPurchase = viewModel::purchaseProPackage,
                        onRestore = viewModel::restoreProPurchases,
                        onOpenUrl = viewModel::openExternalUrl
                    )
                }

                state.pendingPartnerWelcomeShop?.let { shop ->
                    PartnerShopWelcomeDialog(
                        shop = shop,
                        alreadyUsedTrial = state.partnerPreference.partnerTrialCode != null,
                        onDismiss = viewModel::dismissPartnerWelcome,
                        onConfirm = { optIn -> viewModel.confirmPartnerActivation(shop, optIn) }
                    )
                }
            }
        }
      }
    }
}

@Composable
private fun SwipeableSnackbarHost(
    hostState: SnackbarHostState,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val dismissThresholdPx = with(density) { 84.dp.toPx() }
    val fadeDistancePx = with(density) { 200.dp.toPx() }

    SnackbarHost(
        hostState = hostState,
        modifier = modifier
    ) { data ->
        var offsetX by remember(data) { mutableFloatStateOf(0f) }
        val alpha = (1f - (abs(offsetX) / fadeDistancePx)).coerceIn(0.25f, 1f)

        Box(
            modifier = Modifier
                .offset { IntOffset(offsetX.roundToInt(), 0) }
                .alpha(alpha)
                .draggable(
                    orientation = Orientation.Horizontal,
                    state = rememberDraggableState { delta ->
                        offsetX += delta
                    },
                    onDragStopped = { velocity ->
                        if (abs(offsetX) >= dismissThresholdPx || abs(velocity) > 900f) {
                            data.dismiss()
                        } else {
                            offsetX = 0f
                        }
                    }
                )
                .clickable { data.dismiss() }
        ) {
            Snackbar(
                action = data.visuals.actionLabel?.let { actionLabel ->
                    {
                        TextButton(
                            onClick = { data.performAction() },
                            modifier = Modifier.testTag(TestTags.SNACKBAR_ACTION_BTN)
                        ) {
                            Text(actionLabel, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            ) {
                Text(
                    text = data.visuals.message,
                    modifier = Modifier.testTag(TestTags.SNACKBAR_MESSAGE)
                )
            }
        }
    }
}

private fun tabIcon(tab: AppTab) = when (tab) {
    AppTab.DASHBOARD -> RangeIcons.Dashboard
    AppTab.LOG -> RangeIcons.SessionLog
    AppTab.ANALYTICS -> RangeIcons.Analytics
    AppTab.RANGES -> RangeIcons.MapPin
    AppTab.FIREARMS -> RangeIcons.Shield
    AppTab.DATA -> RangeIcons.Settings
}

private fun tabTestTag(tab: AppTab) = when (tab) {
    AppTab.DASHBOARD -> TestTags.NAV_DASHBOARD
    AppTab.LOG -> TestTags.NAV_LOG
    AppTab.ANALYTICS -> TestTags.NAV_ANALYTICS
    AppTab.RANGES -> TestTags.NAV_RANGES
    AppTab.FIREARMS -> TestTags.NAV_FIREARMS
    AppTab.DATA -> TestTags.NAV_DATA
}
