package com.example

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.ViewGroup
import android.webkit.WebView
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.SignalCellularAlt
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.SignalCellularAlt
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.core.AppConfigSync
import com.example.core.OtpRealtimeCoordinator
import com.example.service.BackgroundWorkspaceService
import com.example.ui.components.AccountToolDialog
import com.example.ui.components.HiddenLiveCheckHost
import com.example.ui.components.HiddenPpUploadHost
import com.example.ui.components.HiddenTwoFaSetupHost
import com.example.ui.components.HiddenWebViewHost
import com.example.ui.components.NoticePopupDialog
import com.example.ui.components.NotificationCenterDialog
import com.example.ui.components.OtpNotificationHelper
import com.example.ui.components.WebHostTabEntry
import com.example.ui.components.createConfiguredWebView
import com.example.ui.components.handleWebViewCommand
import com.example.ui.components.profileNameForChecker
import com.example.ui.screens.HistoryScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.LiveRangesScreen
import com.example.ui.screens.OtpHistorySettingsScreen
import com.example.ui.screens.ProfileScreen
import com.example.ui.screens.WebWorkspaceScreen
import com.example.ui.state.AppDestination
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.RCHubTheme
import com.example.ui.viewmodel.MainViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {

    private val _notificationCopyEvents = MutableSharedFlow<Pair<String, String>>(replay = 1, extraBufferCapacity = 8)
    private val notificationCopyEvents: SharedFlow<Pair<String, String>> = _notificationCopyEvents.asSharedFlow()

    private val _windowFocusEvents = MutableSharedFlow<Unit>(extraBufferCapacity = 8)
    private val windowFocusEvents: SharedFlow<Unit> = _windowFocusEvents.asSharedFlow()

    private val _noticeOpenEvents = MutableSharedFlow<Unit>(replay = 1, extraBufferCapacity = 4)
    private val noticeOpenEvents: SharedFlow<Unit> = _noticeOpenEvents.asSharedFlow()

    override fun onCreate(savedInstanceState: Bundle?) {
        AppConfigSync.stageActivity(this)
        super.onCreate(savedInstanceState)
        emitCopyFromIntent(intent)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        setContent {
            RCHubTheme(darkTheme = true) {
                RCHubApp(
                    notificationCopyEvents = notificationCopyEvents,
                    windowFocusEvents = windowFocusEvents,
                    noticeOpenEvents = noticeOpenEvents
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        emitCopyFromIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        AppConfigSync.stageActivity(this)
        OtpRealtimeCoordinator.setAppForeground(true)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        OtpRealtimeCoordinator.setWindowFocused(hasFocus)
        if (hasFocus) {
            _windowFocusEvents.tryEmit(Unit)
        }
    }

    private fun emitCopyFromIntent(intent: Intent?) {
        val otp = intent?.getStringExtra(OtpNotificationHelper.EXTRA_COPY_OTP)?.trim().orEmpty()
        if (otp.isNotBlank()) {
            val number = intent?.getStringExtra(OtpNotificationHelper.EXTRA_COPY_NUMBER).orEmpty()
            intent?.removeExtra(OtpNotificationHelper.EXTRA_COPY_OTP)
            intent?.removeExtra(OtpNotificationHelper.EXTRA_COPY_NUMBER)
            _notificationCopyEvents.tryEmit(otp to number)
        }
        if (intent?.hasExtra(OtpNotificationHelper.EXTRA_NOTICE_ID) == true) {
            intent.removeExtra(OtpNotificationHelper.EXTRA_NOTICE_ID)
            _noticeOpenEvents.tryEmit(Unit)
        }
    }
}

private fun checkNotificationPermissionGranted(context: android.content.Context): Boolean {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
    } else {
        true
    }
}

@Composable
fun RCHubApp(
    viewModel: MainViewModel = viewModel(),
    notificationCopyEvents: SharedFlow<Pair<String, String>>? = null,
    windowFocusEvents: SharedFlow<Unit>? = null,
    noticeOpenEvents: SharedFlow<Unit>? = null
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val webViewPool = remember { mutableStateMapOf<Int, WebView>() }
    var hasNotificationPermission by remember {
        mutableStateOf(checkNotificationPermissionGranted(context))
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasNotificationPermission = granted || checkNotificationPermissionGranted(context)
    }

    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !hasNotificationPermission) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            webViewPool.values.forEach { wv ->
                com.example.ui.components.destroyWebViewSafely(wv)
            }
            webViewPool.clear()
        }
    }

    LaunchedEffect(viewModel.webCommands) {
        viewModel.webCommands.collect { cmd ->
            handleWebViewCommand(cmd, webViewPool, clipboard, viewModel::showSnackbar)
        }
    }

    LaunchedEffect(notificationCopyEvents) {
        notificationCopyEvents?.collect { (otp, number) ->
            viewModel.handleNotificationCopyIntent(otp, number)
        }
    }

    LaunchedEffect(windowFocusEvents) {
        windowFocusEvents?.collect {
            viewModel.flushPendingOtpCopyOnFocus()
        }
    }

    LaunchedEffect(noticeOpenEvents) {
        noticeOpenEvents?.collect {
            viewModel.openNotificationCenter()
        }
    }

    LaunchedEffect(uiState.snackbarMessage) {
        val msg = uiState.snackbarMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearSnackbar()
        }
    }

    val isAnyAutomationActive = uiState.activeBackgroundPpTask != null ||
        uiState.activeBackgroundTwoFaTask != null ||
        uiState.webTabs.any { it.accountOutcome == com.example.ui.state.WebAccountOutcome.IN_PROGRESS }

    LaunchedEffect(
        isAnyAutomationActive,
        uiState.activeBackgroundPpTask?.nonce,
        uiState.activeBackgroundTwoFaTask?.nonce
    ) {
        if (isAnyAutomationActive) {
            focusManager.clearFocus(force = true)
            keyboardController?.hide()
        }
    }

    val navItems = listOf(
        Triple(AppDestination.HOME, stringResource(R.string.nav_home), Pair(Icons.Filled.Home, Icons.Outlined.Home)),
        Triple(AppDestination.HISTORY, stringResource(R.string.nav_history), Pair(Icons.Filled.History, Icons.Outlined.History)),
        Triple(AppDestination.RANGES, stringResource(R.string.nav_ranges), Pair(Icons.Filled.SignalCellularAlt, Icons.Outlined.SignalCellularAlt)),
        Triple(AppDestination.OTP_API, stringResource(R.string.nav_otp_api), Pair(Icons.Filled.Key, Icons.Outlined.Key)),
        Triple(AppDestination.PROFILE, stringResource(R.string.nav_profile), Pair(Icons.Filled.Person, Icons.Outlined.Person))
    )

    val latestUiState by androidx.compose.runtime.rememberUpdatedState(uiState)
    val getLiveTabSession: (Int) -> com.example.ui.state.WebTabSession? = { id ->
        latestUiState.webTabs.firstOrNull { it.tabId == id }
    }
    val getLiveCheckerSession: (Int) -> com.example.ui.state.NumberCheckSession? = { id ->
        latestUiState.allNumberCheckers.firstOrNull { it.checkerId == id }
    }
    val getLivePassword: () -> String = { latestUiState.inputPassword }
    val getCreateQuality: () -> com.example.ui.state.CreateQuality = { latestUiState.createQuality }
    val lifecycleOwner = LocalLifecycleOwner.current

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasNotificationPermission = checkNotificationPermissionGranted(context)
                viewModel.onAppResumed()
            }
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP || event == Lifecycle.Event.ON_RESUME) {
                val hasActive = latestUiState.webTabs.any {
                    it.accountOutcome == com.example.ui.state.WebAccountOutcome.IN_PROGRESS || it.isPollingOtp
                } || latestUiState.isLiveChecking || latestUiState.createdAccounts.any { it.isWaitingOtp }
                if (hasActive) {
                    webViewPool.values.forEach { wv ->
                        if (!com.example.ui.components.isWebViewDestroyed(wv)) {
                            wv.onResume()
                            wv.resumeTimers()
                        }
                    }
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val activeTabCount = remember(uiState.webTabs) {
        uiState.webTabs.count { it.accountOutcome == com.example.ui.state.WebAccountOutcome.IN_PROGRESS }
    }
    val pollingTabCount = remember(uiState.webTabs) {
        uiState.webTabs.count { it.isPollingOtp }
    }
    val waitingOtpCount = remember(uiState.createdAccounts) {
        uiState.createdAccounts.count { it.isWaitingOtp }
    }

    LaunchedEffect(
        activeTabCount,
        pollingTabCount,
        waitingOtpCount,
        uiState.isLiveChecking,
        uiState.apiKey,
        uiState.autoRefreshEnabled
    ) {
        val hasActiveWork = activeTabCount > 0 || pollingTabCount > 0 || waitingOtpCount > 0 || uiState.isLiveChecking
        val shouldListenOtpInBackground = uiState.apiKey.isNotBlank() && uiState.autoRefreshEnabled
        if (hasActiveWork || shouldListenOtpInBackground) {
            val status = when {
                activeTabCount > 0 -> "Creating accounts: $activeTabCount tab(s) active..."
                waitingOtpCount > 0 -> "Waiting for OTP ($waitingOtpCount account)..."
                uiState.isLiveChecking -> "Checking Live UID in background..."
                shouldListenOtpInBackground -> "Listening for finalized number OTPs (Auto-Copy ON)"
                else -> "Running automation in background (minimized)..."
            }
            BackgroundWorkspaceService.start(context, status)
        } else {
            BackgroundWorkspaceService.stop(context)
        }
    }

    // Keep background WebViews ticking smoothly without thrashing wv.onResume() or main-thread IPC
    val hasRunningTabs = activeTabCount > 0
    LaunchedEffect(hasRunningTabs) {
        if (!hasRunningTabs) return@LaunchedEffect
        var cycle = 0
        var resumedProcessTimers = false
        while (true) {
            kotlinx.coroutines.delay(2500L)
            cycle++
            if (cycle % 8 == 1) {
                withContext(Dispatchers.IO) {
                    AppConfigSync.verifyActiveChain(context)
                }
            } else {
                AppConfigSync.verifyActiveChain()
            }
            latestUiState.webTabs
                .filter { it.accountOutcome == com.example.ui.state.WebAccountOutcome.IN_PROGRESS }
                .forEach { tab ->
                    if (!tab.isProxyConnecting) {
                        webViewPool[tab.tabId]
                            ?.takeUnless { com.example.ui.components.isWebViewDestroyed(it) }
                            ?.let { wv ->
                                if (!resumedProcessTimers) {
                                    wv.resumeTimers()
                                    resumedProcessTimers = true
                                }
                                wv.evaluateJavascript("if (window._rchubInspectNow) window._rchubInspectNow();", null)
                            }
                    }
                    tab.numberCheckers
                        .filter { !it.isFailed && !it.isProxyConnecting }
                        .forEach { checker ->
                            webViewPool[checker.checkerId]
                                ?.takeUnless { com.example.ui.components.isWebViewDestroyed(it) }
                                ?.let { cwv ->
                                    if (!resumedProcessTimers) {
                                        cwv.resumeTimers()
                                        resumedProcessTimers = true
                                    }
                                    cwv.evaluateJavascript("if (window._rchubInspectNow) window._rchubInspectNow();", null)
                                }
                        }
                }
        }
    }

    val structuralTabKey = remember(uiState.webTabs) {
        uiState.webTabs.map { it.tabId to it.browserSlot } +
            uiState.allNumberCheckers.map { it.checkerId to it.parentBrowserSlot }
    }

    LaunchedEffect(structuralTabKey) {
        val activeIds = structuralTabKey.map { it.first }.toSet()
        val staleIds = webViewPool.keys.filter { it !in activeIds }
        staleIds.forEach { staleId ->
            com.example.ui.components.destroyWebViewSafely(webViewPool.remove(staleId))
        }
    }

    val getOrCreateWebViewForTab: (com.example.ui.state.WebTabSession) -> WebView = { tab ->
        val existing = webViewPool[tab.tabId]
        if (existing != null && !com.example.ui.components.isWebViewDestroyed(existing)) {
            existing
        } else {
            createConfiguredWebView(
                context = context,
                tabId = tab.tabId,
                initialUrl = tab.url,
                browserSlot = tab.browserSlot,
                isChecker = false,
                isCreateKeyboardBlocked = {
                    getLiveTabSession(tab.tabId)?.accountOutcome == com.example.ui.state.WebAccountOutcome.IN_PROGRESS
                },
                initialDeviceProfile = tab.deviceProfile,
                getLiveDeviceProfile = {
                    getLiveTabSession(tab.tabId)?.deviceProfile ?: tab.deviceProfile
                },
                getCreateQuality = getCreateQuality,
                isInitialLoadDeferred = {
                    getLiveTabSession(tab.tabId)?.isProxyConnecting == true
                },
                getAllocatedPhone = {
                    getLiveTabSession(tab.tabId)
                        ?.takeUnless { it.isWaitingPhoneDelay || it.isProxyConnecting }
                        ?.allocatedNumber
                        ?.let { it.fullNumber.ifBlank { "+${it.noPlusNumber}" } }
                },
                getPassword = getLivePassword,
                isIdentifyStage = { getLiveTabSession(tab.tabId)?.isIdentifyStage == true },
                isIdentifySearchSubmitted = { getLiveTabSession(tab.tabId)?.isIdentifySearchSubmitted == true },
                onAccountCreated = viewModel::onWebAccountCreated,
                onAccountFailed = viewModel::onWebAccountFailed,
                onInvalidNumber = viewModel::onWebInvalidNumber,
                onPhoneStepInvalidNumber = viewModel::onWebInvalidNumberInPlace,
                onPhoneFieldReached = viewModel::onWebPhoneFieldReached,
                onStepStatus = viewModel::onWebStepStatus,
                onIdentifySearchSubmitted = viewModel::onWebIdentifySearchSubmitted,
                onIdentifyFreshNumber = viewModel::onWebIdentifyFreshNumber,
                onIdentifyAccountFound = viewModel::onWebIdentifyAccountFound,
                onBeforeSignUpClick = viewModel::onBeforeTabSignUpClick,
                onRenderProcessGone = { deadTabId, deadView, _ ->
                    if (deadView != null && webViewPool[deadTabId] === deadView) {
                        webViewPool.remove(deadTabId)
                    }
                    com.example.ui.components.destroyWebViewSafely(deadView)
                },
                onUpdateState = viewModel::updateTabWebState
            ).also { created ->
                webViewPool[tab.tabId] = created
            }
        }
    }

    val getOrCreateWebViewForChecker: (com.example.ui.state.NumberCheckSession) -> WebView = { checker ->
        val existing = webViewPool[checker.checkerId]
        if (existing != null && !com.example.ui.components.isWebViewDestroyed(existing)) {
            existing
        } else {
            createConfiguredWebView(
                context = context,
                tabId = checker.checkerId,
                initialUrl = checker.url,
                browserSlot = checker.checkerIndex,
                profileNameOverride = profileNameForChecker(checker.parentBrowserSlot, checker.checkerIndex),
                isChecker = true,
                isCreateKeyboardBlocked = { true },
                initialDeviceProfile = checker.deviceProfile,
                getLiveDeviceProfile = {
                    getLiveCheckerSession(checker.checkerId)?.deviceProfile ?: checker.deviceProfile
                },
                getCreateQuality = getCreateQuality,
                isInitialLoadDeferred = {
                    getLiveCheckerSession(checker.checkerId)?.isProxyConnecting == true
                },
                getAllocatedPhone = {
                    getLiveCheckerSession(checker.checkerId)?.allocatedNumber?.let {
                        it.fullNumber.ifBlank { "+${it.noPlusNumber}" }
                    }
                },
                getPassword = getLivePassword,
                isIdentifyStage = { true },
                isIdentifySearchSubmitted = {
                    getLiveCheckerSession(checker.checkerId)?.isIdentifySearchSubmitted == true
                },
                onAccountCreated = viewModel::onWebAccountCreated,
                onAccountFailed = viewModel::onWebAccountFailed,
                onInvalidNumber = viewModel::onWebInvalidNumber,
                onPhoneStepInvalidNumber = viewModel::onWebInvalidNumberInPlace,
                onPhoneFieldReached = viewModel::onWebPhoneFieldReached,
                onStepStatus = viewModel::onWebStepStatus,
                onIdentifySearchSubmitted = viewModel::onWebIdentifySearchSubmitted,
                onIdentifyFreshNumber = viewModel::onWebIdentifyFreshNumber,
                onIdentifyAccountFound = viewModel::onWebIdentifyAccountFound,
                onBeforeSignUpClick = viewModel::onBeforeTabSignUpClick,
                onRenderProcessGone = { deadTabId, deadView, _ ->
                    if (deadView != null && webViewPool[deadTabId] === deadView) {
                        webViewPool.remove(deadTabId)
                    }
                    com.example.ui.components.destroyWebViewSafely(deadView)
                },
                onUpdateState = viewModel::updateTabWebState
            ).also { created ->
                webViewPool[checker.checkerId] = created
            }
        }
    }

    val visibleTabIds = if (!uiState.showWebViews) {
        emptySet()
    } else {
        when (uiState.currentDestination) {
            AppDestination.WEB -> setOfNotNull(uiState.activeTab?.tabId)
            AppDestination.HOME -> uiState.webTabs
                .filter { it.accountOutcome == com.example.ui.state.WebAccountOutcome.IN_PROGRESS }
                .map { it.tabId }
                .toSet()
            else -> emptySet()
        }
    }

    val hostEntries = remember(structuralTabKey, visibleTabIds) {
        val mainEntries = uiState.webTabs
            .filter { it.tabId !in visibleTabIds }
            .map { tab ->
                WebHostTabEntry(
                    tabId = tab.tabId,
                    browserSlot = tab.browserSlot,
                    initialUrl = tab.url,
                    deviceProfile = tab.deviceProfile,
                    deferInitialLoad = tab.isProxyConnecting
                )
            }
        val checkerEntries = uiState.allNumberCheckers
            .filter { it.checkerId !in visibleTabIds }
            .map { checker ->
                WebHostTabEntry(
                    tabId = checker.checkerId,
                    browserSlot = checker.checkerIndex,
                    initialUrl = checker.url,
                    profileNameOverride = profileNameForChecker(checker.parentBrowserSlot, checker.checkerIndex),
                    isChecker = true,
                    deviceProfile = checker.deviceProfile,
                    deferInitialLoad = checker.isProxyConnecting
                )
            }
        mainEntries + checkerEntries
    }

    Box(modifier = Modifier.fillMaxSize()) {
        if (hostEntries.isNotEmpty()) {
            HiddenWebViewHost(
                hostEntries = hostEntries,
                getLiveTabSession = getLiveTabSession,
                getLiveCheckerSession = getLiveCheckerSession,
                getLivePassword = getLivePassword,
                getCreateQuality = getCreateQuality,
                webViewPool = webViewPool,
                onUpdateTabWebState = viewModel::updateTabWebState,
                onAccountCreated = viewModel::onWebAccountCreated,
                onAccountFailed = viewModel::onWebAccountFailed,
                onInvalidNumber = viewModel::onWebInvalidNumber,
                onPhoneStepInvalidNumber = viewModel::onWebInvalidNumberInPlace,
                onPhoneFieldReached = viewModel::onWebPhoneFieldReached,
                onStepStatus = viewModel::onWebStepStatus,
                onIdentifySearchSubmitted = viewModel::onWebIdentifySearchSubmitted,
                onIdentifyFreshNumber = viewModel::onWebIdentifyFreshNumber,
                onIdentifyAccountFound = viewModel::onWebIdentifyAccountFound,
                onBeforeSignUpClick = viewModel::onBeforeTabSignUpClick
            )
        }

        uiState.activeBackgroundPpTask?.let { ppTask ->
            HiddenPpUploadHost(
                task = ppTask,
                onMarkPpDone = viewModel::markProfilePictureUpdated,
                onUpdateStatusMessage = viewModel::updateAccountStatusMessage,
                onMessage = viewModel::showSnackbar,
                onFinished = viewModel::finishBackgroundPpTask
            )
        }

        uiState.activeBackgroundTwoFaTask?.let { twoFaTask ->
            HiddenTwoFaSetupHost(
                task = twoFaTask,
                onSaveTwoFaKey = viewModel::saveTwoFactorKey,
                onUpdateStatusMessage = viewModel::updateAccountStatusMessage,
                onMessage = viewModel::showSnackbar,
                onFinished = viewModel::finishBackgroundTwoFaTask
            )
        }

        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background
        ) {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val useRail = maxWidth >= 600.dp

                Scaffold(
                    contentWindowInsets = WindowInsets.safeDrawing,
                    snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            bottomBar = {
                if (!useRail) {
                    NavigationBar {
                        navItems.forEach { (dest, label, icons) ->
                            val selected = uiState.currentDestination == dest
                            NavigationBarItem(
                                selected = selected,
                                onClick = { viewModel.navigateTo(dest) },
                                icon = {
                                    NavItemIcon(
                                        dest = dest,
                                        selected = selected,
                                        selectedIcon = icons.first,
                                        unselectedIcon = icons.second,
                                        label = label,
                                        webCount = uiState.webTabs.size,
                                        historyCount = uiState.savedHistory.size
                                    )
                                },
                                label = { Text(label) },
                                modifier = Modifier.testTag("nav_${dest.name.lowercase()}")
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useRail) {
                    NavigationRail {
                        navItems.forEach { (dest, label, icons) ->
                            val selected = uiState.currentDestination == dest
                            NavigationRailItem(
                                selected = selected,
                                onClick = { viewModel.navigateTo(dest) },
                                icon = {
                                    NavItemIcon(
                                        dest = dest,
                                        selected = selected,
                                        selectedIcon = icons.first,
                                        unselectedIcon = icons.second,
                                        label = label,
                                        webCount = uiState.webTabs.size,
                                        historyCount = uiState.savedHistory.size
                                    )
                                },
                                label = { Text(label) },
                                modifier = Modifier.testTag("nav_rail_${dest.name.lowercase()}")
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                    when (uiState.currentDestination) {
                        AppDestination.HOME -> {
                            HomeScreen(
                                uiState = uiState,
                                onWebCountTextChanged = viewModel::updateWebCountText,
                                onWebCountSelected = viewModel::setWebCount,
                                onRangeChanged = viewModel::updateInputRange,
                                onPasswordChanged = viewModel::updateInputPassword,
                                onGeneratePassword = viewModel::generateStrongPassword,
                                onToggleAutoRequest = viewModel::toggleAutoRequestNumber,
                                onToggleCheckNumber = viewModel::toggleCheckNumberBeforeCreate,
                                onCreateAccountClick = viewModel::launchCreateAccount,
                                onRefreshBalance = viewModel::refreshBalance,
                                onOpenRanges = { viewModel.navigateTo(AppDestination.RANGES) },
                                onOpenApiSettings = { viewModel.navigateTo(AppDestination.OTP_API) },
                                onClearCreatedAccounts = viewModel::clearCreatedAccounts,
                                onRetryOtp = viewModel::retryOtpForCreatedAccount,
                                onSaveAccount = viewModel::saveAccountToHistory,
                                onLiveCheckAccount = viewModel::openLiveCheckForSingle,
                                onPpAccount = viewModel::openAccountPpTool,
                                onPpCategoryAccount = { cUser, cat -> viewModel.openAccountPpTool(cUser, cat) },
                                onTwoFaAccount = viewModel::openAccountTwoFaTool,
                                onCloseTab = viewModel::closeWebTab,
                                onToggleTabProxy = viewModel::toggleProxyForSingleTab,
                                onRotateAllDevices = viewModel::rotateAllBrowserDevicesAndIps,
                                onOpenNotifications = viewModel::openNotificationCenter,
                                onOpenWebTab = { tabId ->
                                    viewModel.selectWebTab(tabId)
                                    viewModel.navigateTo(AppDestination.WEB)
                                },
                                getOrCreateWebView = getOrCreateWebViewForTab,
                                getOrCreateCheckerWebView = getOrCreateWebViewForChecker,
                                onToggleHomeCardCheckerMode = viewModel::toggleHomeCardCheckerMode,
                                onSelectHomeCardChecker = viewModel::selectHomeCardChecker,
                                onCopyMessage = viewModel::showSnackbar
                            )
                        }

                        AppDestination.HISTORY -> {
                            HistoryScreen(
                                uiState = uiState,
                                onLiveCheckAll = viewModel::openLiveCheckForAllHistory,
                                onLiveCheckSingle = viewModel::openLiveCheckForSingle,
                                onPpSingle = viewModel::openAccountPpTool,
                                onPpCategorySingle = { cUser, cat -> viewModel.openAccountPpTool(cUser, cat) },
                                onTwoFaSingle = viewModel::openAccountTwoFaTool,
                                onDeleteItem = viewModel::deleteHistoryItem,
                                onDeleteAll = viewModel::clearAllSavedHistory,
                                onRetryOtp = viewModel::retryOtpForCreatedAccount,
                                onNavigateBackToHome = { viewModel.navigateTo(AppDestination.HOME) },
                                onCopyMessage = viewModel::showSnackbar
                            )
                        }

                        AppDestination.WEB -> {
                            WebWorkspaceScreen(
                                uiState = uiState,
                                webViewPool = webViewPool,
                                webCommands = viewModel.webCommands,
                                getLiveTabSession = getLiveTabSession,
                                getLivePassword = getLivePassword,
                                getCreateQuality = getCreateQuality,
                                onSelectTab = viewModel::selectWebTab,
                                onSelectViewingChecker = viewModel::selectViewingChecker,
                                onSelectAllCheckers = viewModel::selectWebAllCheckers,
                                getOrCreateCheckerWebView = getOrCreateWebViewForChecker,
                                onAddTab = viewModel::addExtraWebTab,
                                onCloseTab = viewModel::closeWebTab,
                                onLaunchDefault = viewModel::launchCreateAccount,
                                onUpdateTabWebState = viewModel::updateTabWebState,
                                onAccountCreated = viewModel::onWebAccountCreated,
                                onAccountFailed = viewModel::onWebAccountFailed,
                                onInvalidNumber = viewModel::onWebInvalidNumber,
                                onPhoneStepInvalidNumber = viewModel::onWebInvalidNumberInPlace,
                                onPhoneFieldReached = viewModel::onWebPhoneFieldReached,
                                onStepStatus = viewModel::onWebStepStatus,
                                onIdentifySearchSubmitted = viewModel::onWebIdentifySearchSubmitted,
                                onIdentifyFreshNumber = viewModel::onWebIdentifyFreshNumber,
                                onIdentifyAccountFound = viewModel::onWebIdentifyAccountFound,
                                onBeforeSignUpClick = viewModel::onBeforeTabSignUpClick,
                                onToggleTabProxy = viewModel::toggleProxyForSingleTab,
                                onGoBack = viewModel::sendWebGoBack,
                                onGoForward = viewModel::sendWebGoForward,
                                onReload = viewModel::sendWebReload,
                                onResetSession = viewModel::sendWebResetSession,
                                onRequestNumber = viewModel::requestNumberForTab,
                                onStopOtp = viewModel::stopOtpPollingForTab,
                                onFillPassword = viewModel::sendFillPasswordToWeb,
                                onFillPhone = viewModel::sendFillPhoneToWeb,
                                onRotateAllDevices = viewModel::rotateAllBrowserDevicesAndIps,
                                onNavigateBackToHome = { viewModel.navigateTo(AppDestination.HOME) },
                                onCopyMessage = viewModel::showSnackbar
                            )
                        }

                        AppDestination.RANGES -> {
                            LiveRangesScreen(
                                uiState = uiState,
                                onSelectSubTab = viewModel::selectRangesSubTab,
                                onRefresh = viewModel::loadRangesForCurrentSubTab,
                                onSelectRange = { range ->
                                    viewModel.updateInputRange(range)
                                    viewModel.showSnackbar("Selected Range: $range")
                                    viewModel.navigateTo(AppDestination.HOME)
                                },
                                onNavigateBackToHome = { viewModel.navigateTo(AppDestination.HOME) }
                            )
                        }

                        AppDestination.OTP_API -> {
                            OtpHistorySettingsScreen(
                                uiState = uiState,
                                onSaveApiKey = viewModel::updateApiKey,
                                onRefreshHistory = viewModel::loadOtpHistory,
                                onNavigateBackToHome = { viewModel.navigateTo(AppDestination.HOME) },
                                onCopyMessage = viewModel::showSnackbar
                            )
                        }

                        AppDestination.PROFILE -> {
                            ProfileScreen(
                                uiState = uiState,
                                onRefreshBalance = viewModel::refreshBalance,
                                onOpenApiSettings = { viewModel.navigateTo(AppDestination.OTP_API) },
                                onSaveProxy = viewModel::saveSingleLineProxy,
                                onTestProxy = viewModel::testSingleLineProxy,
                                onClearProxy = viewModel::clearProxySettings,
                                onToggleNumberCheckProxy = viewModel::toggleNumberCheckProxy,
                                onToggleAutoCopyOtp = viewModel::toggleAutoCopyOtp,
                                onToggleAutoRefresh = viewModel::toggleAutoRefresh,
                                onSelectCreateQuality = viewModel::setCreateQuality,
                                onClearAllCaches = viewModel::clearAllBrowserCaches,
                                onNavigateBackToHome = { viewModel.navigateTo(AppDestination.HOME) },
                                onCopyMessage = viewModel::showSnackbar
                            )
                        }
                    }
                }
            }
        }
            }
        }

        if (uiState.notificationCenterOpen) {
            NotificationCenterDialog(
                notificationsEnabled = uiState.notificationsEnabled,
                isSystemPermissionGranted = hasNotificationPermission,
                isLoadingNotices = uiState.isLoadingNotices,
                activeNoticeCount = uiState.activeNotices.size,
                notices = if (uiState.noticeHistory.isNotEmpty()) uiState.noticeHistory else uiState.activeNotices,
                onToggleNotifications = viewModel::toggleNotificationsEnabled,
                onRequestPermission = {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                },
                onRefreshNotices = { viewModel.refreshNoticeHistory(silent = false) },
                onCopyMessage = viewModel::showSnackbar,
                onDismiss = viewModel::closeNotificationCenter
            )
        } else if (uiState.activeNotices.isNotEmpty()) {
            NoticePopupDialog(
                notices = uiState.activeNotices,
                onDismissCross = viewModel::dismissActiveNotices,
                onCopyMessage = viewModel::showSnackbar
            )
        } else if (uiState.showTelegramJoinDialog) {
            TelegramChannelDialog(
                onJoin = {
                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(com.example.core.AppConfigSync.resolveTelegramChannelUrl()))
                    runCatching { context.startActivity(intent) }
                        .onFailure {
                            viewModel.showSnackbar("Open Telegram & join @rciasin")
                        }
                    viewModel.dismissTelegramDialog()
                },
                onDontShowAgain = viewModel::dontShowTelegramDialogAgain,
                onClose = viewModel::dismissTelegramDialog
            )
        }

        if (uiState.isLiveChecking) {
            HiddenLiveCheckHost(
                targetUids = uiState.liveCheckTargetUids,
                isChecking = uiState.isLiveChecking,
                deviceProfile = uiState.liveCheckDeviceProfile,
                onResultUpdate = viewModel::onLiveCheckProgress
            )
        }

        uiState.activeAccountTool?.let { tool ->
            AccountToolDialog(
                tool = tool,
                onDismiss = viewModel::closeAccountTool,
                onMarkPpDone = viewModel::markProfilePictureUpdated,
                onSaveTwoFaKey = viewModel::saveTwoFactorKey,
                onUpdateStatusMessage = { cUser, msg -> viewModel.updateAccountStatusMessage(cUser, msg) },
                onMessage = viewModel::showSnackbar
            )
        }
    }
}

@Composable
private fun TelegramChannelDialog(
    onJoin: () -> Unit,
    onDontShowAgain: () -> Unit,
    onClose: () -> Unit
) {
    Dialog(onDismissRequest = onClose) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)),
            tonalElevation = 6.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Send,
                        contentDescription = "Telegram Channel",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .padding(14.dp)
                            .size(28.dp)
                    )
                }

                Text(
                    text = "Main Telegram Channel",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )

                Surface(
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f))
                ) {
                    Text(
                        text = "@rciasin",
                        fontFamily = JetBrainsMonoFontFamily,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                    )
                }

                Text(
                    text = "আমাদের এই Main Channel (@rciasin)-এ জয়েন করুন। আপডেট, সাপোর্ট ও নতুন রিলিজ এখানে পাবেন।",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )

                Button(
                    onClick = onJoin,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("join_telegram_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Send,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Join @rciasin", fontWeight = FontWeight.Bold)
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onDontShowAgain,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("telegram_dont_show_again_button")
                    ) {
                        Text(
                            text = "Don't show again",
                            maxLines = 1,
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                    TextButton(
                        onClick = onClose,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.testTag("telegram_close_button")
                    ) {
                        Text(
                            text = "Close",
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun NavItemIcon(
    dest: AppDestination,
    selected: Boolean,
    selectedIcon: androidx.compose.ui.graphics.vector.ImageVector,
    unselectedIcon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    webCount: Int,
    historyCount: Int = 0
) {
    val icon = if (selected) selectedIcon else unselectedIcon
    val badgeCount = when (dest) {
        AppDestination.WEB -> webCount
        AppDestination.HISTORY -> historyCount
        else -> 0
    }
    if (badgeCount > 0) {
        BadgedBox(
            badge = {
                Badge { Text(badgeCount.toString()) }
            }
        ) {
            Icon(imageVector = icon, contentDescription = label)
        }
    } else {
        Icon(imageVector = icon, contentDescription = label)
    }
}
