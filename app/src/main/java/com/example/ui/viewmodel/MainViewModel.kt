package com.example.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.UserPreferencesRepository
import com.example.data.local.UserPrefs
import com.example.data.model.RcHubResult
import com.example.data.remote.RcHubRepository
import com.example.ui.components.OtpNotificationHelper
import com.example.ui.components.clearAllBrowserProfilesData
import com.example.core.PpCategory
import com.example.ui.state.AccountActionTool
import com.example.ui.state.AccountActionToolMode
import com.example.ui.state.BackgroundPpTask
import com.example.ui.state.BackgroundTwoFaTask
import com.example.ui.state.AppDestination
import com.example.ui.state.CreateQuality
import com.example.ui.state.CreatedAccountRecord
import com.example.ui.state.LiveCheckStatus
import com.example.ui.state.MainUiState
import com.example.ui.state.NumberCheckSession
import com.example.ui.state.RangesSubTab
import com.example.ui.state.WebAccountOutcome
import com.example.ui.state.WebTabSession
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.security.SecureRandom
import java.util.Locale

sealed class WebViewCommand {
    data class GoBack(val tabId: Int) : WebViewCommand()
    data class GoForward(val tabId: Int) : WebViewCommand()
    data class Reload(val tabId: Int) : WebViewCommand()
    data class LoadUrl(val tabId: Int, val url: String) : WebViewCommand()
    data class ClearCookiesAndReload(val tabId: Int, val url: String) : WebViewCommand()
    data class ClearTabAndLoadUrl(
        val tabId: Int,
        val url: String,
        val clearGlobalCookies: Boolean,
        val deviceProfile: com.example.core.BrowserDeviceProfile? = null,
        val deferLoad: Boolean = false
    ) : WebViewCommand()
    data class DestroyTab(val tabId: Int) : WebViewCommand()
    data class FillPassword(val tabId: Int, val password: String, val copyToClipboard: Boolean = true) : WebViewCommand()
    data class FillPhone(
        val tabId: Int,
        val phone: String,
        val copyToClipboard: Boolean = true,
        val waitForProxy: Boolean = false
    ) : WebViewCommand()
    data class ProceedPhoneSubmit(
        val tabId: Int,
        val timezone: String? = null,
        val tzOffsetMinutes: Int? = null
    ) : WebViewCommand()
    data class FillOtp(val tabId: Int, val otp: String) : WebViewCommand()
    data class ProceedSignUpClick(val tabId: Int) : WebViewCommand()
}

internal data class InvalidNumberRetryPlan(
    val reachedRetryLimit: Boolean,
    val cleanReason: String,
    val nextUrl: String,
    val nextTitle: String,
    val nextStatus: String,
    val nextRetries: Int,
    val nextIdentifyStage: Boolean,
    val updatedTab: WebTabSession
)

internal fun computeInvalidNumberRetryPlan(
    tab: WebTabSession,
    reason: String,
    checkNumberBeforeCreate: Boolean,
    maxRetries: Int = 25
): InvalidNumberRetryPlan {
    val cleanReason = reason.trim().ifBlank { "Invalid phone number" }
    val reachedLimit = tab.invalidNumberRetries >= maxRetries
    val nextUrl = UserPrefs.TARGET_FACEBOOK_URL
    val nextTitle = "limited.facebook.com/reg/"
    val nextStatus = "Processing..."
    val nextRetries = if (reachedLimit) tab.invalidNumberRetries else tab.invalidNumberRetries + 1
    val updatedTab = tab.copy(
        invalidNumberRetries = nextRetries,
        phoneStepReached = false,
        isIdentifyStage = false,
        isIdentifySearchSubmitted = false,
        allocatedNumber = null,
        isPollingOtp = false,
        pollElapsedSeconds = 0,
        receivedOtp = null,
        url = nextUrl,
        pageTitle = nextTitle,
        errorMessage = null,
        statusMessage = nextStatus
    )
    return InvalidNumberRetryPlan(
        reachedRetryLimit = reachedLimit,
        cleanReason = cleanReason,
        nextUrl = nextUrl,
        nextTitle = nextTitle,
        nextStatus = nextStatus,
        nextRetries = nextRetries,
        nextIdentifyStage = false,
        updatedTab = updatedTab
    )
}

internal fun isRecoverableCreateError(reason: String): Boolean {
    val lower = reason.trim().lowercase()
    if (lower.isBlank()) return true
    val terminalKeywords = listOf(
        "missing api key",
        "range is empty",
        "out of stock",
        "4004",
        "account disabled",
        "account suspended",
        "weak password",
        "too many attempts"
    )
    if (terminalKeywords.any { lower.contains(it) }) return false
    val recoverableKeywords = listOf(
        "something went wrong",
        "there was a problem",
        "ran into a problem",
        "try again",
        "session expired",
        "unable to process",
        "having trouble",
        "page load error",
        "net::",
        "timed out",
        "timeout",
        "connection",
        "http 429",
        "http 5",
        "proxy error",
        "unknown error",
        "unexpected error",
        "temporary error",
        "couldn't process",
        "could not process",
        "সমস্যা হয়েছে",
        "আবার চেষ্টা করুন",
        "ত্রুটি",
        "limit",
        "rate limit",
        "daily limit",
        "account limit",
        "creation limit",
        "too many attempts",
        "retry limit",
        "blocked",
        "checkpoint"
    )
    return recoverableKeywords.any { lower.contains(it) }
}

internal fun isLimitOrBlockReason(reason: String?): Boolean {
    val lower = reason?.trim()?.lowercase().orEmpty()
    return lower.contains("limit") ||
        lower.contains("block") ||
        lower.contains("too many") ||
        lower.contains("checkpoint") ||
        lower.contains("temporarily") ||
        lower.contains("429") ||
        lower.contains("try again") ||
        lower.contains("please try again") ||
        lower.contains("restricted") ||
        lower.contains("something went wrong") ||
        lower.contains("there was a problem") ||
        lower.contains("ran into a problem") ||
        lower.contains("having trouble") ||
        lower.contains("unable to process") ||
        lower.contains("couldn't create") ||
        lower.contains("could not create") ||
        lower.contains("unable to create") ||
        lower.contains("error creating") ||
        lower.contains("disabled") ||
        lower.contains("suspended") ||
        lower.contains("সমস্যা হয়েছে") ||
        lower.contains("কিছু ভুল হয়েছে") ||
        lower.contains("আবার চেষ্টা") ||
        lower.contains("পরে চেষ্টা") ||
        lower.contains("লিমিট") ||
        lower.contains("সীমা")
}

internal fun shouldDeferTripleCheckSpawn(
    tabs: List<WebTabSession>,
    requestingTabId: Int,
    maxGlobalActiveCheckers: Int = 4
): Boolean {
    val activeOtherCheckers = tabs
        .asSequence()
        .filter { it.tabId != requestingTabId && it.accountOutcome == WebAccountOutcome.IN_PROGRESS }
        .sumOf { tab -> tab.numberCheckers.count { !it.isFailed } }
    return activeOtherCheckers >= maxGlobalActiveCheckers
}

internal data class TripleCheckerWinResult(
    val updatedParentTab: WebTabSession,
    val winningNumber: com.example.data.model.NumberRequestData,
    val checkerIdsToDestroy: List<Int>,
    val winningCheckerIndex: Int
)

internal fun applyWinningCheckerToTab(
    parentTab: WebTabSession,
    winningCheckerId: Int
): TripleCheckerWinResult? {
    if (!parentTab.isCheckingTripleNumbers) return null
    if (parentTab.accountOutcome != WebAccountOutcome.IN_PROGRESS) return null
    if (parentTab.allocatedNumber != null) return null
    val winner = parentTab.numberCheckers.firstOrNull { it.checkerId == winningCheckerId } ?: return null
    val winningNumber = winner.allocatedNumber ?: return null
    val phoneValue = winningNumber.fullNumber.ifBlank { "+${winningNumber.noPlusNumber}" }
    val allCheckerIds = parentTab.numberCheckers.map { it.checkerId }
    val updatedParent = parentTab.copy(
        isCheckingTripleNumbers = false,
        numberCheckers = emptyList(),
        allocatedNumber = winningNumber,
        isRequestingNumber = false,
        isIdentifyStage = false,
        isIdentifySearchSubmitted = false,
        errorMessage = null,
        statusMessage = "Processing..."
    )
    return TripleCheckerWinResult(
        updatedParentTab = updatedParent,
        winningNumber = winningNumber,
        checkerIdsToDestroy = allCheckerIds,
        winningCheckerIndex = winner.checkerIndex
    )
}

internal fun assignUniqueDeviceBatch(
    mainCount: Int,
    includeTripleCheckers: Boolean,
    seedBase: Int = 1
): Pair<List<com.example.core.BrowserDeviceProfile>, List<List<com.example.core.BrowserDeviceProfile>>> {
    val excluded = mutableSetOf<String>()
    val mainDevices = mutableListOf<com.example.core.BrowserDeviceProfile>()
    val checkerDevices = mutableListOf<List<com.example.core.BrowserDeviceProfile>>()
    for (slot in 1..mainCount) {
        val mainDev = com.example.core.BrowserDevicePool.pickUniqueDevice(
            excludedProfileIds = excluded,
            seedHint = seedBase * 97 + slot
        )
        excluded += mainDev.id
        mainDevices.add(mainDev)
        if (includeTripleCheckers) {
            val triples = listOf(1, 2).map { cIdx ->
                val cDev = com.example.core.BrowserDevicePool.pickUniqueDevice(
                    excludedProfileIds = excluded,
                    seedHint = seedBase * 193 + slot * 17 + cIdx
                )
                excluded += cDev.id
                cDev
            }
            checkerDevices.add(triples)
        } else {
            checkerDevices.add(emptyList())
        }
    }
    return mainDevices to checkerDevices
}

internal data class BrowserRotationBatch(
    val nextEpoch: Int,
    val updatedTabs: List<WebTabSession>,
    val updatedLiveCheckDevice: com.example.core.BrowserDeviceProfile
)

internal fun computeRotatedBrowserBatch(
    tabs: List<WebTabSession>,
    currentEpoch: Int,
    previousLiveCheckDeviceId: String? = null
): BrowserRotationBatch {
    val nextEpoch = currentEpoch + 1
    val assignedNewIds = mutableSetOf<String>()
    val updatedTabs = tabs.map { tab ->
        val mainExcluded = (assignedNewIds + tab.deviceProfile.id).toSet()
        val newMainDevice = com.example.core.BrowserDevicePool.pickUniqueDevice(
            excludedProfileIds = mainExcluded,
            seedHint = nextEpoch * 313 + tab.tabId * 53 + tab.browserSlot * 17
        )
        assignedNewIds += newMainDevice.id

        val updatedCheckers = tab.numberCheckers.map { checker ->
            val checkerExcluded = (assignedNewIds + checker.deviceProfile.id).toSet()
            val newCheckerDevice = com.example.core.BrowserDevicePool.pickUniqueDevice(
                excludedProfileIds = checkerExcluded,
                seedHint = nextEpoch * 419 + (-checker.checkerId) * 37 + checker.checkerIndex * 19
            )
            assignedNewIds += newCheckerDevice.id
            checker.copy(deviceProfile = newCheckerDevice)
        }

        tab.copy(
            deviceProfile = newMainDevice,
            numberCheckers = updatedCheckers
        )
    }

    val liveExcluded = buildSet {
        addAll(assignedNewIds)
        if (!previousLiveCheckDeviceId.isNullOrBlank()) {
            add(previousLiveCheckDeviceId)
        }
    }
    val updatedLiveCheckDevice = com.example.core.BrowserDevicePool.pickUniqueDevice(
        excludedProfileIds = liveExcluded,
        seedHint = nextEpoch * 607 + 29
    )

    return BrowserRotationBatch(
        nextEpoch = nextEpoch,
        updatedTabs = updatedTabs,
        updatedLiveCheckDevice = updatedLiveCheckDevice
    )
}

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val chainReady = com.example.core.AppConfigSync.stageViewModel(application.applicationContext)
    private val prefsRepo = UserPreferencesRepository(application.applicationContext)
    private val apiRepo = RcHubRepository()

    private val _uiState = MutableStateFlow(MainUiState())
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    private val _webCommands = MutableSharedFlow<WebViewCommand>(extraBufferCapacity = 96)
    val webCommands: SharedFlow<WebViewCommand> = _webCommands.asSharedFlow()

    private val pollingJobs = mutableMapOf<Int, Job>()
    private val timerJobs = mutableMapOf<Int, Job>()
    private val checkerLaunchJobs = mutableMapOf<Int, Job>()
    private var autoRefreshJob: Job? = null
    private var otpWatcherJob: Job? = null
    private var noticeWatcherJob: Job? = null
    private val isFetchingOtpHistory = java.util.concurrent.atomic.AtomicBoolean(false)
    private var nextTabId = 1
    private var nextCheckerId = -100
    private val recentlyUsedDeviceIds = ArrayDeque<String>()

    init {
        com.example.core.OtpRealtimeCoordinator.setViewModelActive(true)
        OtpNotificationHelper.ensureChannel(application.applicationContext)
        viewModelScope.launch {
            val initial = prefsRepo.userPrefsFlow.first()
            val restoredCreated = decodeCreatedAccounts(initial.createdAccountsJson)
            val restoredHistory = decodeCreatedAccounts(initial.savedHistoryJson).distinctBy { it.cUser }
            val maxRestoredTabId = (restoredCreated + restoredHistory).maxOfOrNull { it.tabId } ?: 0
            if (maxRestoredTabId >= nextTabId) {
                nextTabId = maxRestoredTabId + 1
            }
            val parsedProto = com.example.network.ProxyProtocol.fromString(initial.proxyProtocol)
            val restoredRaw = when {
                initial.proxyRawInput.isNotBlank() -> initial.proxyRawInput
                initial.proxyPoolText.isNotBlank() -> initial.proxyPoolText
                initial.proxyHost.isNotBlank() && initial.proxyPort in 1..65535 -> {
                    com.example.network.ProxyEndpoint(
                        type = parsedProto,
                        host = initial.proxyHost,
                        port = initial.proxyPort,
                        username = initial.proxyUsername,
                        password = initial.proxyPassword
                    ).toSingleLineInput()
                }
                else -> ""
            }
            _uiState.update {
                it.copy(
                    apiKey = initial.apiKey,
                    baseUrl = initial.baseUrl,
                    webCountText = initial.webCount.toString(),
                    inputRange = initial.inputRange,
                    inputPassword = initial.inputPassword,
                    autoRequestNumber = initial.autoRequestNumber,
                    checkNumberBeforeCreate = initial.checkNumberBeforeCreate,
                    proxyEnabled = initial.proxyEnabled,
                    proxyProtocol = parsedProto,
                    proxyHost = initial.proxyHost,
                    proxyPort = initial.proxyPort,
                    proxyUsername = initial.proxyUsername,
                    proxyPassword = initial.proxyPassword,
                    proxyPoolText = initial.proxyPoolText,
                    proxyRawInput = restoredRaw,
                    numberCheckProxyEnabled = initial.numberCheckProxyEnabled,
                    autoCopyOtp = initial.autoCopyOtp,
                    autoRefreshEnabled = initial.autoRefreshEnabled,
                    createQuality = CreateQuality.fromString(initial.createQuality),
                    createdAccounts = restoredCreated,
                    savedHistory = restoredHistory,
                    showTelegramJoinDialog = !initial.hideTelegramDialog,
                    activeNotices = com.example.core.NoticeSyncManager.mergeUnseenNotices(
                        existingActive = com.example.core.NoticeSyncManager.decodeNotices(initial.activeNoticesJson),
                        incoming = emptyList(),
                        dismissedNoticeId = initial.dismissedNoticeId
                    ),
                    notificationsEnabled = initial.notificationsEnabled,
                    noticeHistory = com.example.core.NoticeSyncManager.mergeNoticeHistory(
                        existingHistory = com.example.core.NoticeSyncManager.decodeNotices(initial.noticeHistoryJson),
                        incoming = emptyList()
                    )
                )
            }
            checkApiHealth()
            if (initial.proxyEnabled) {
                val ep = _uiState.value.configuredProxyPool.firstOrNull() ?: _uiState.value.configuredProxyEndpoint
                if (ep != null && ep.isValid) {
                    com.example.network.InAppProxyManager.preWarm(ep)
                }
            }
            if (initial.apiKey.isNotBlank()) {
                refreshBalance()
                loadLiveRanges()
                loadOtpHistory(silent = true)
                pollNoticesNow()
                restoredCreated.forEach { rec ->
                    if (rec.otp.isBlank() && rec.isWaitingOtp && rec.number.isNotBlank()) {
                        val queryNum = rec.number.removePrefix("+")
                        startOtpPollingForTab(rec.tabId, queryNum)
                    }
                }
            }
            startNoticePrefsObserver()
            startAutoRefreshLoop()
            startOtpWatcherLoop()
            startNoticeWatcherLoop()
        }
    }

    private fun startAutoRefreshLoop() {
        autoRefreshJob?.cancel()
        autoRefreshJob = viewModelScope.launch {
            var tick = 0
            while (isActive) {
                delay(10_000L)
                val state = _uiState.value
                if (!state.autoRefreshEnabled || state.apiKey.isBlank()) continue
                tick++
                when (state.currentDestination) {
                    AppDestination.HOME -> {
                        if (tick % 2 == 1) refreshBalance(silent = true)
                        if (tick % 3 == 0) loadLiveRanges(silent = true)
                    }
                    AppDestination.RANGES -> {
                        loadRangesForCurrentSubTab(silent = true)
                    }
                    AppDestination.OTP_API -> {
                        // Handled continuously by startOtpWatcherLoop()
                    }
                    AppDestination.PROFILE -> {
                        if (tick % 2 == 1) refreshBalance(silent = true)
                    }
                    AppDestination.HISTORY, AppDestination.WEB -> {
                        if (tick % 3 == 0) refreshBalance(silent = true)
                    }
                }
            }
        }
    }

    private fun startOtpWatcherLoop() {
        otpWatcherJob?.cancel()
        otpWatcherJob = viewModelScope.launch {
            while (isActive) {
                val state = _uiState.value
                val hasPendingOtp = state.createdAccounts.any { it.otp.isBlank() && it.number.isNotBlank() } ||
                    state.savedHistory.any { it.otp.isBlank() && it.number.isNotBlank() } ||
                    state.webTabs.any { it.isPollingOtp }
                val intervalMs = if (hasPendingOtp) 3_000L else 4_500L
                delay(intervalMs)
                val latest = _uiState.value
                if (latest.apiKey.isNotBlank() && (latest.autoRefreshEnabled || hasPendingOtp)) {
                    loadOtpHistory(silent = true)
                }
            }
        }
    }

    private fun startNoticePrefsObserver() {
        viewModelScope.launch {
            prefsRepo.userPrefsFlow.collect { prefs ->
                val unseen = com.example.core.NoticeSyncManager.mergeUnseenNotices(
                    existingActive = com.example.core.NoticeSyncManager.decodeNotices(prefs.activeNoticesJson),
                    incoming = emptyList(),
                    dismissedNoticeId = prefs.dismissedNoticeId
                )
                val history = com.example.core.NoticeSyncManager.mergeNoticeHistory(
                    existingHistory = com.example.core.NoticeSyncManager.decodeNotices(prefs.noticeHistoryJson),
                    incoming = emptyList()
                )
                _uiState.update { state ->
                    if (state.activeNotices != unseen ||
                        state.noticeHistory != history ||
                        state.notificationsEnabled != prefs.notificationsEnabled
                    ) {
                        state.copy(
                            activeNotices = unseen,
                            noticeHistory = history,
                            notificationsEnabled = prefs.notificationsEnabled
                        )
                    } else {
                        state
                    }
                }
            }
        }
    }

    private fun startNoticeWatcherLoop() {
        noticeWatcherJob?.cancel()
        noticeWatcherJob = viewModelScope.launch {
            while (isActive) {
                delay(8_000L)
                if (_uiState.value.apiKey.isNotBlank()) {
                    pollNoticesNow()
                }
            }
        }
    }

    fun pollNoticesNow() {
        if (_uiState.value.apiKey.isBlank()) return
        viewModelScope.launch {
            val (active, history) = runCatching {
                com.example.core.NoticeSyncManager.pollAndNotify(
                    context = getApplication(),
                    apiRepo = apiRepo,
                    prefsRepo = prefsRepo
                )
            }.getOrNull() ?: return@launch
            _uiState.update { state ->
                if (state.activeNotices != active || state.noticeHistory != history) {
                    state.copy(activeNotices = active, noticeHistory = history)
                } else {
                    state
                }
            }
        }
    }

    fun dismissActiveNotices() {
        val currentActive = _uiState.value.activeNotices
        _uiState.update { it.copy(activeNotices = emptyList()) }
        viewModelScope.launch {
            com.example.core.NoticeSyncManager.dismissAllNotices(prefsRepo, currentActive)
        }
    }

    fun openNotificationCenter() {
        _uiState.update { it.copy(notificationCenterOpen = true) }
        refreshNoticeHistory(silent = _uiState.value.noticeHistory.isNotEmpty())
    }

    fun closeNotificationCenter() {
        _uiState.update { it.copy(notificationCenterOpen = false) }
    }

    fun refreshNoticeHistory(silent: Boolean = false) {
        if (_uiState.value.apiKey.isBlank()) return
        viewModelScope.launch {
            if (!silent) {
                _uiState.update { it.copy(isLoadingNotices = true) }
            }
            val result = runCatching {
                com.example.core.NoticeSyncManager.refreshNoticeHistory(
                    context = getApplication(),
                    apiRepo = apiRepo,
                    prefsRepo = prefsRepo
                )
            }.getOrNull()
            _uiState.update { state ->
                if (result != null) {
                    val (active, history) = result
                    state.copy(
                        isLoadingNotices = false,
                        activeNotices = active,
                        noticeHistory = history
                    )
                } else {
                    state.copy(isLoadingNotices = false)
                }
            }
        }
    }

    fun toggleNotificationsEnabled(enabled: Boolean) {
        _uiState.update {
            it.copy(
                notificationsEnabled = enabled,
                snackbarMessage = if (enabled) "Notifications: ON" else "Notifications: OFF"
            )
        }
        viewModelScope.launch {
            prefsRepo.saveNotificationsEnabled(enabled)
        }
    }

    fun flushPendingOtpCopyOnFocus() {
        if (!_uiState.value.autoCopyOtp) return
        val flushed = com.example.core.OtpRealtimeCoordinator.flushPendingOtpCopy(getApplication())
        if (flushed != null) {
            _uiState.update {
                it.copy(snackbarMessage = "OTP Auto-Copied: ${flushed.otp} (${flushed.number})")
            }
        }
    }

    fun handleNotificationCopyIntent(otp: String, number: String) {
        val cleanOtp = otp.trim()
        if (cleanOtp.isBlank()) return
        val copied = com.example.core.OtpRealtimeCoordinator.tryCopyOtp(getApplication(), cleanOtp, number)
        val label = number.ifBlank { "Account" }
        _uiState.update {
            it.copy(
                snackbarMessage = if (copied) {
                    "OTP Copied: $cleanOtp ($label)"
                } else {
                    "OTP: $cleanOtp ($label)"
                }
            )
        }
    }

    fun onAppResumed() {
        flushPendingOtpCopyOnFocus()
        val state = _uiState.value
        if (state.apiKey.isBlank()) return
        pollNoticesNow()
        if (!state.autoRefreshEnabled) return
        refreshBalance(silent = true)
        when (state.currentDestination) {
            AppDestination.RANGES -> loadRangesForCurrentSubTab(silent = true)
            AppDestination.OTP_API -> loadOtpHistory(silent = true)
            else -> loadOtpHistory(silent = true)
        }
    }

    fun navigateTo(destination: AppDestination) {
        _uiState.update { it.copy(currentDestination = destination) }
        val state = _uiState.value
        if (state.apiKey.isNotBlank()) {
            when (destination) {
                AppDestination.HOME -> refreshBalance(silent = true)
                AppDestination.RANGES -> loadRangesForCurrentSubTab(silent = state.liveRanges.isNotEmpty())
                AppDestination.OTP_API -> loadOtpHistory(silent = state.otpHistory.isNotEmpty())
                AppDestination.PROFILE -> refreshBalance(silent = true)
                AppDestination.HISTORY, AppDestination.WEB -> Unit
            }
        }
    }

    fun clearSnackbar() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }

    fun showSnackbar(message: String) {
        _uiState.update { it.copy(snackbarMessage = message) }
    }

    fun dismissTelegramDialog() {
        _uiState.update { it.copy(showTelegramJoinDialog = false) }
    }

    fun dontShowTelegramDialogAgain() {
        _uiState.update { it.copy(showTelegramJoinDialog = false) }
        viewModelScope.launch {
            prefsRepo.saveHideTelegramDialog(true)
        }
    }

    fun updateApiKey(rawKey: String) {
        val cleaned = rawKey.trim()
        _uiState.update {
            it.copy(
                apiKey = cleaned,
                setupErrorMessage = null,
                balanceError = null,
                balance = if (cleaned.isBlank()) null else it.balance,
                snackbarMessage = if (cleaned.isBlank()) "API Key cleared" else "API Key saved"
            )
        }
        viewModelScope.launch {
            prefsRepo.saveApiKey(cleaned)
        }
        checkApiHealth()
        if (cleaned.isNotBlank()) {
            refreshBalance()
            loadLiveRanges()
            loadOtpHistory()
            pollNoticesNow()
        }
    }

    fun updateWebCountText(raw: String) {
        val digitsOnly = raw.filter { it.isDigit() }.take(1)
        val normalized = if (digitsOnly.isEmpty()) {
            ""
        } else {
            digitsOnly.toInt().coerceIn(1, 5).toString()
        }
        _uiState.update { it.copy(webCountText = normalized) }
        normalized.toIntOrNull()?.let { count ->
            viewModelScope.launch { prefsRepo.saveWebCount(count) }
        }
    }

    fun setWebCount(count: Int) {
        val clamped = count.coerceIn(1, 5)
        _uiState.update { it.copy(webCountText = clamped.toString()) }
        viewModelScope.launch { prefsRepo.saveWebCount(clamped) }
    }

    fun updateInputRange(range: String) {
        _uiState.update { it.copy(inputRange = range, setupErrorMessage = null) }
        viewModelScope.launch { prefsRepo.saveInputRange(range) }
        val trimmed = range.trim()
        if (trimmed.isNotBlank() && _uiState.value.apiKey.isNotBlank()) {
            _uiState.value.webTabs.forEach { tab ->
                if (tab.phoneStepReached &&
                    tab.allocatedNumber == null &&
                    !tab.isRequestingNumber &&
                    !tab.isCheckingTripleNumbers
                ) {
                    requestNumberForTab(tab.tabId)
                }
            }
        }
    }

    fun updateInputPassword(password: String) {
        _uiState.update { it.copy(inputPassword = password, setupErrorMessage = null) }
        viewModelScope.launch { prefsRepo.saveInputPassword(password) }
        _uiState.value.webTabs.forEach { tab ->
            _webCommands.tryEmit(WebViewCommand.FillPassword(tab.tabId, password, copyToClipboard = false))
        }
    }

    fun generateStrongPassword() {
        val upper = "ABCDEFGHJKLMNPQRSTUVWXYZ"
        val lower = "abcdefghijkmnopqrstuvwxyz"
        val digits = "23456789"
        val symbols = "@#$%&*!"
        val all = upper + lower + digits + symbols
        val rng = SecureRandom()
        val chars = mutableListOf(
            upper[rng.nextInt(upper.length)],
            lower[rng.nextInt(lower.length)],
            digits[rng.nextInt(digits.length)],
            symbols[rng.nextInt(symbols.length)]
        )
        repeat(8) {
            chars += all[rng.nextInt(all.length)]
        }
        chars.shuffle(rng)
        updateInputPassword(chars.joinToString(""))
    }

    fun toggleAutoRequestNumber(enabled: Boolean) {
        _uiState.update { it.copy(autoRequestNumber = enabled) }
        viewModelScope.launch { prefsRepo.saveAutoRequestNumber(enabled) }
    }

    fun toggleCheckNumberBeforeCreate(enabled: Boolean) {
        _uiState.update { it.copy(checkNumberBeforeCreate = enabled) }
        viewModelScope.launch { prefsRepo.saveCheckNumberBeforeCreate(enabled) }
        if (!enabled) {
            val checkingTabs = _uiState.value.webTabs.filter {
                it.accountOutcome == WebAccountOutcome.IN_PROGRESS &&
                    it.isCheckingTripleNumbers &&
                    it.allocatedNumber == null
            }
            checkingTabs.forEach { tab ->
                checkerLaunchJobs.remove(tab.tabId)?.cancel()
                val firstAllocatedChecker = tab.numberCheckers.firstOrNull { it.allocatedNumber != null }
                val checkerIds = tab.numberCheckers.map { it.checkerId }
                checkerIds.forEach { cid ->
                    _webCommands.tryEmit(WebViewCommand.DestroyTab(cid))
                }
                if (firstAllocatedChecker != null && firstAllocatedChecker.allocatedNumber != null) {
                    val directNum = firstAllocatedChecker.allocatedNumber
                    val phoneValue = directNum.fullNumber.ifBlank { "+${directNum.noPlusNumber}" }
                    val queryNum = directNum.noPlusNumber.ifBlank { directNum.fullNumber }
                    updateTab(tab.tabId) {
                        it.copy(
                            isCheckingTripleNumbers = false,
                            numberCheckers = emptyList(),
                            allocatedNumber = directNum,
                            isRequestingNumber = false,
                            isIdentifyStage = false,
                            isIdentifySearchSubmitted = false,
                            errorMessage = null,
                            statusMessage = "Processing..."
                        )
                    }
                    connectCountryProxyAndSubmitPhone(
                        tabId = tab.tabId,
                        phoneValue = phoneValue,
                        queryNum = queryNum,
                        startOtpPolling = true,
                        checkerIdsToCleanup = checkerIds
                    )
                } else {
                    checkerIds.forEach { cid -> deactivateProxyOnly(cid) }
                    updateTab(tab.tabId) {
                        it.copy(
                            isCheckingTripleNumbers = false,
                            numberCheckers = emptyList(),
                            errorMessage = null,
                            statusMessage = "Processing..."
                        )
                    }
                    if (tab.phoneStepReached && !tab.isRequestingNumber) {
                        requestNumberForTab(tab.tabId, bypassTripleCheck = true)
                    }
                }
            }
        }
    }

    fun setCreateQuality(quality: CreateQuality) {
        _uiState.update {
            it.copy(
                createQuality = quality,
                snackbarMessage = "Create Quality: ${quality.label}"
            )
        }
        viewModelScope.launch {
            prefsRepo.saveCreateQuality(quality.name)
        }
    }



    private fun collectActiveDeviceIds(extraExcluded: Set<String> = emptySet()): MutableSet<String> {
        val used = extraExcluded.toMutableSet()
        val state = _uiState.value
        used += state.liveCheckDeviceProfile.id
        state.webTabs.forEach { tab ->
            used += tab.deviceProfile.id
            tab.numberCheckers.forEach { checker ->
                used += checker.deviceProfile.id
            }
        }
        return used
    }

    private fun collectUsedDeviceIds(extraExcluded: Set<String> = emptySet()): MutableSet<String> {
        val used = collectActiveDeviceIds(extraExcluded)
        used.addAll(recentlyUsedDeviceIds)
        return used
    }

    private fun allocateUniqueDevice(
        excludedIds: MutableSet<String>,
        seedHint: Int
    ): com.example.core.BrowserDeviceProfile {
        val poolSize = com.example.core.BrowserDevicePool.poolSize
        if (excludedIds.size >= poolSize) {
            val activeIds = collectActiveDeviceIds()
            while (recentlyUsedDeviceIds.isNotEmpty() && excludedIds.size >= poolSize) {
                val oldest = recentlyUsedDeviceIds.removeFirst()
                if (oldest !in activeIds) {
                    excludedIds.remove(oldest)
                }
            }
        }
        val picked = com.example.core.BrowserDevicePool.pickUniqueDevice(
            excludedProfileIds = excludedIds,
            seedHint = seedHint
        )
        excludedIds += picked.id
        recentlyUsedDeviceIds.remove(picked.id)
        recentlyUsedDeviceIds.addLast(picked.id)
        while (recentlyUsedDeviceIds.size > (poolSize - 1).coerceAtLeast(1)) {
            recentlyUsedDeviceIds.removeFirst()
        }
        return picked
    }

    private fun resolveBrowserProxyEndpoint(
        ipSlotIndex: Int,
        browserKey: String,
        sessionSeed: Int,
        rotationEpoch: Int = _uiState.value.deviceRotationEpoch,
        isChecker: Boolean = false,
        targetCountry: String? = null
    ): com.example.network.ProxyEndpoint? {
        val state = _uiState.value
        if (!state.proxyEnabled) return null
        if (isChecker && !state.numberCheckProxyEnabled) return null
        val primary = state.configuredProxyEndpoint ?: com.example.network.ProxyEndpoint()
        return com.example.network.InAppProxyManager.pickEndpointForBrowser(
            ipSlotIndex = ipSlotIndex,
            browserKey = browserKey,
            sessionSeed = sessionSeed,
            primary = primary,
            pool = state.configuredProxyPool,
            rotationEpoch = rotationEpoch,
            targetCountry = targetCountry
        )
    }

    private fun isBrowserSessionStillActive(id: Int, isChecker: Boolean): Boolean {
        val state = _uiState.value
        return if (isChecker) {
            state.allNumberCheckers.any { it.checkerId == id && !it.isFailed }
        } else {
            state.webTabs.any { it.tabId == id && it.accountOutcome == WebAccountOutcome.IN_PROGRESS }
        }
    }

    private fun launchExitIpCountryLookup(
        id: Int,
        endpoint: com.example.network.ProxyEndpoint?,
        isChecker: Boolean,
        forceRefresh: Boolean = false
    ) {
        viewModelScope.launch {
            val info = com.example.network.InAppProxyManager.lookupExitGeoInfo(endpoint, forceRefresh = forceRefresh)
                ?: return@launch
            val cleanIp = info.ip.trim().takeIf { it.isNotBlank() } ?: return@launch
            val cleanCountry = info.displayCountry().trim().takeIf { it.isNotBlank() }
            if (isChecker) {
                updateChecker(id) { checker ->
                    if (!checker.isFailed) {
                        checker.copy(exitIp = cleanIp, exitCountry = cleanCountry)
                    } else {
                        checker
                    }
                }
            } else {
                updateTab(id) { tab ->
                    if (tab.accountOutcome == WebAccountOutcome.IN_PROGRESS) {
                        tab.copy(exitIp = cleanIp, exitCountry = cleanCountry)
                    } else {
                        tab
                    }
                }
            }
        }
    }

    private suspend fun activateBrowserProxyAndLoadNow(
        id: Int,
        endpoint: com.example.network.ProxyEndpoint,
        userAgent: String,
        targetUrl: String,
        isChecker: Boolean
    ) {
        if (!isBrowserSessionStillActive(id, isChecker)) return
        val res = com.example.network.InAppProxyManager.activateAndVerifyForTab(id, endpoint, userAgent)
        if (!isBrowserSessionStillActive(id, isChecker)) {
            com.example.network.InAppProxyManager.deactivateForTab(id)
            return
        }
        if (res.success) {
            if (isChecker) {
                updateChecker(id) {
                    it.copy(
                        isProxyConnecting = false,
                        isProxyActive = true,
                        activeProxyLabel = endpoint.shortLabel()
                    )
                }
            } else {
                updateTab(id) {
                    it.copy(
                        isProxyConnecting = false,
                        isProxyActive = true,
                        activeProxyLabel = endpoint.shortLabel()
                    )
                }
            }
            launchExitIpCountryLookup(id = id, endpoint = endpoint, isChecker = isChecker)
            _webCommands.tryEmit(WebViewCommand.LoadUrl(id, targetUrl))
        } else {
            val errMsg = "Proxy error: ${res.errorMessage ?: "Connection failed"}"
            if (isChecker) {
                updateChecker(id) {
                    it.copy(
                        isProxyConnecting = false,
                        isProxyActive = false,
                        activeProxyLabel = null
                    )
                }
                onCheckerFailed(id, errMsg)
            } else {
                updateTab(id) {
                    it.copy(
                        isProxyConnecting = false,
                        isProxyActive = false,
                        activeProxyLabel = null
                    )
                }
                onWebAccountFailed(id, errMsg)
            }
        }
    }

    private fun launchBrowserProxyActivation(
        id: Int,
        endpoint: com.example.network.ProxyEndpoint,
        userAgent: String,
        targetUrl: String,
        isChecker: Boolean
    ) {
        viewModelScope.launch {
            activateBrowserProxyAndLoadNow(id, endpoint, userAgent, targetUrl, isChecker)
        }
    }

    fun rotateAllBrowserDevicesAndIps() {
        com.example.network.InAppProxyManager.bumpIpRotationGeneration()
        clearAllBrowserProfilesData()

        val state = _uiState.value
        val rotated = computeRotatedBrowserBatch(
            tabs = state.webTabs,
            currentEpoch = state.deviceRotationEpoch,
            previousLiveCheckDeviceId = state.liveCheckDeviceProfile.id
        )

        val proxyActivations = mutableListOf<Triple<Int, com.example.network.ProxyEndpoint, Pair<String, Boolean>>>()
        val directLookups = mutableListOf<Pair<Int, Boolean>>()
        val commandsToEmit = mutableListOf<WebViewCommand>()

        val finalTabs = rotated.updatedTabs.map { tab ->
            if (tab.accountOutcome != WebAccountOutcome.IN_PROGRESS) {
                commandsToEmit += WebViewCommand.ClearTabAndLoadUrl(
                    tabId = tab.tabId,
                    url = tab.url,
                    clearGlobalCookies = false,
                    deviceProfile = tab.deviceProfile,
                    deferLoad = true
                )
                tab
            } else {
                directLookups += tab.tabId to false
                com.example.network.InAppProxyManager.registerDirectBrowserUserAgent(
                    tabId = tab.tabId,
                    userAgent = tab.deviceProfile.userAgent
                )
                commandsToEmit += WebViewCommand.ClearTabAndLoadUrl(
                    tabId = tab.tabId,
                    url = tab.url,
                    clearGlobalCookies = rotated.updatedTabs.size <= 1,
                    deviceProfile = tab.deviceProfile,
                    deferLoad = false
                )

                val finalCheckers = tab.numberCheckers.map { checker ->
                    if (checker.isFailed) {
                        checker
                    } else {
                        val checkerEp = resolveBrowserProxyEndpoint(
                            ipSlotIndex = com.example.network.InAppProxyManager.globalIpSlotForChecker(tab.browserSlot, checker.checkerIndex),
                            browserKey = "c${tab.browserSlot}_${checker.checkerIndex}_t${-checker.checkerId}_e${rotated.nextEpoch}",
                            sessionSeed = checker.deviceProfile.fingerprintSeed,
                            rotationEpoch = rotated.nextEpoch,
                            isChecker = true
                        )
                        if (checkerEp != null) {
                            proxyActivations += Triple(
                                checker.checkerId,
                                checkerEp,
                                "${checker.deviceProfile.userAgent}||${checker.url}" to true
                            )
                        } else {
                            directLookups += checker.checkerId to true
                        }
                        commandsToEmit += WebViewCommand.ClearTabAndLoadUrl(
                            tabId = checker.checkerId,
                            url = checker.url,
                            clearGlobalCookies = false,
                            deviceProfile = checker.deviceProfile,
                            deferLoad = checkerEp != null
                        )
                        checker.copy(
                            isIdentifySearchSubmitted = false,
                            isProxyConnecting = checkerEp != null,
                            isProxyActive = false,
                            activeProxyLabel = checkerEp?.shortLabel(),
                            exitIp = null,
                            exitCountry = null,
                            statusMessage = "Processing..."
                        )
                    }
                }

                tab.copy(
                    isIdentifySearchSubmitted = false,
                    numberCheckers = finalCheckers,
                    isProxyConnecting = false,
                    isProxyActive = false,
                    activeProxyLabel = null,
                    exitIp = null,
                    exitCountry = null,
                    statusMessage = "Processing..."
                )
            }
        }

        val rotatedBrowserCount = finalTabs.size + finalTabs.sumOf { it.numberCheckers.size } + 1
        _uiState.update { current ->
            current.copy(
                deviceRotationEpoch = rotated.nextEpoch,
                liveCheckDeviceProfile = rotated.updatedLiveCheckDevice,
                webTabs = finalTabs,
                snackbarMessage = if (finalTabs.isEmpty()) {
                    "All devices ID & Auto IP rotated (#${rotated.nextEpoch})"
                } else {
                    "All $rotatedBrowserCount devices changed to new Device ID & IP (#${rotated.nextEpoch})"
                }
            )
        }

        viewModelScope.launch {
            com.example.network.InAppProxyManager.deactivateAll()
            commandsToEmit.forEach { cmd -> _webCommands.tryEmit(cmd) }
            proxyActivations.forEach { (targetId, ep, meta) ->
                val (uaAndUrl, isChecker) = meta
                val parts = uaAndUrl.split("||", limit = 2)
                val ua = parts[0]
                val targetUrl = parts.getOrElse(1) { UserPrefs.TARGET_FACEBOOK_URL }
                launch {
                    activateBrowserProxyAndLoadNow(
                        id = targetId,
                        endpoint = ep,
                        userAgent = ua,
                        targetUrl = targetUrl,
                        isChecker = isChecker
                    )
                }
            }
            directLookups.forEach { (targetId, isChecker) ->
                launchExitIpCountryLookup(id = targetId, endpoint = null, isChecker = isChecker)
            }
        }
    }

    fun launchCreateAccount() {
        val currentState = _uiState.value
        val missing = currentState.missingSetupItems
        if (missing.isNotEmpty()) {
            val detail = "আগে setup ঠিক করে করুন (${missing.joinToString(", ")})"
            _uiState.update {
                it.copy(
                    setupErrorMessage = detail,
                    snackbarMessage = "আগে setup ঠিক করে করুন"
                )
            }
            if (!currentState.isApiReady && currentState.apiKey.isNotBlank()) {
                checkApiHealth()
                refreshBalance()
            }
            return
        }

        val count = currentState.parsedWebCount
        if (currentState.webCountText.isBlank()) {
            _uiState.update { it.copy(webCountText = count.toString()) }
        }

        // Clean up existing tabs, checkers, polling jobs, and active tab proxies before launching fresh batch
        val oldIds = _uiState.value.webTabs.map { it.tabId }
        val oldCheckerIds = _uiState.value.allNumberCheckers.map { it.checkerId }
        oldCheckerIds.forEach { cid ->
            _webCommands.tryEmit(WebViewCommand.DestroyTab(cid))
        }
        oldIds.forEach { id ->
            cancelPollingJobs(id)
            _webCommands.tryEmit(WebViewCommand.DestroyTab(id))
        }
        pollingJobs.keys.toList().forEach { cancelPollingJobs(it) }
        checkerLaunchJobs.values.forEach { it.cancel() }
        checkerLaunchJobs.clear()
        clearAllBrowserProfilesData()

        com.example.core.AppConfigSync.verifyActiveChain(getApplication())
        com.example.network.InAppProxyManager.bumpIpRotationGeneration()
        val nextEpoch = currentState.deviceRotationEpoch + 1
        val quality = currentState.createQuality
        val regUrl = com.example.core.AppConfigSync.resolveRegEndpoint().let {
            if (it.endsWith("?")) it else "$it?"
        }

        val excludedDevices = collectUsedDeviceIds()
        val directGeoLookups = mutableListOf<Pair<Int, String>>()

        val newTabs = (1..count).map { index ->
            val id = nextTabId++
            val mainDevice = allocateUniqueDevice(excludedDevices, seedHint = nextEpoch * 313 + id * 53 + index)
            directGeoLookups += id to mainDevice.userAgent

            WebTabSession(
                tabId = id,
                label = "#$index",
                browserSlot = index,
                url = regUrl,
                pageTitle = "limited.facebook.com/reg/",
                isIdentifyStage = false,
                phoneStepReached = false,
                transientRetries = 0,
                isCheckingTripleNumbers = false,
                numberCheckers = emptyList(),
                deviceProfile = mainDevice,
                isProxyConnecting = false,
                isProxyActive = false,
                activeProxyLabel = null,
                statusMessage = "Processing..."
            )
        }

        val nextLiveDevice = allocateUniqueDevice(
            excludedIds = excludedDevices,
            seedHint = nextEpoch * 607 + 29
        )

        _uiState.update {
            it.copy(
                deviceRotationEpoch = nextEpoch,
                liveCheckDeviceProfile = nextLiveDevice,
                webTabs = newTabs,
                activeTabId = newTabs.firstOrNull()?.tabId,
                createdAccounts = emptyList(),
                currentDestination = if (currentState.currentDestination == AppDestination.WEB) AppDestination.WEB else AppDestination.HOME,
                snackbarMessage = null,
                setupErrorMessage = null
            )
        }
        viewModelScope.launch {
            prefsRepo.saveCreatedAccountsJson("")
            com.example.network.InAppProxyManager.deactivateAll()
            directGeoLookups.forEach { (targetId, ua) ->
                com.example.network.InAppProxyManager.registerDirectBrowserUserAgent(targetId, ua)
                launchExitIpCountryLookup(id = targetId, endpoint = null, isChecker = false)
            }
        }
    }

    private fun allocateTripleCheckers(
        parentTabId: Int,
        parentSlot: Int,
        identifyUrl: String = UserPrefs.TARGET_IDENTIFY_URL,
        excludedDevices: MutableSet<String> = collectUsedDeviceIds()
    ): List<NumberCheckSession> {
        return listOf(1, 2).map { checkerIndex ->
            val cid = nextCheckerId--
            val dev = allocateUniqueDevice(
                excludedIds = excludedDevices,
                seedHint = (-cid * 31) + parentSlot * 17 + checkerIndex
            )
            NumberCheckSession(
                checkerId = cid,
                parentTabId = parentTabId,
                parentBrowserSlot = parentSlot,
                checkerIndex = checkerIndex,
                url = identifyUrl,
                statusMessage = "Starting...",
                deviceProfile = dev
            )
        }
    }

    fun addExtraWebTab() {
        val currentState = _uiState.value
        val current = currentState.webTabs
        if (current.size >= 5) {
            showSnackbar("Maximum 5 separate Web tabs allowed")
            return
        }
        val usedSlots = current.map { it.browserSlot }.toSet()
        val freeSlot = (1..5).firstOrNull { it !in usedSlots } ?: ((current.size % 5) + 1)
        val id = nextTabId++
        val excluded = collectUsedDeviceIds()
        val device = allocateUniqueDevice(excluded, seedHint = id * 59 + freeSlot)
        com.example.network.InAppProxyManager.registerDirectBrowserUserAgent(id, device.userAgent)
        val newTab = WebTabSession(
            tabId = id,
            label = "#$freeSlot",
            browserSlot = freeSlot,
            url = UserPrefs.TARGET_FACEBOOK_URL,
            pageTitle = "limited.facebook.com/reg/",
            isIdentifyStage = false,
            deviceProfile = device,
            isProxyConnecting = false,
            isProxyActive = false,
            activeProxyLabel = null,
            statusMessage = "Processing..."
        )
        _uiState.update {
            it.copy(
                webTabs = current + newTab,
                activeTabId = id
            )
        }
        launchExitIpCountryLookup(id = id, endpoint = null, isChecker = false)
    }

    fun selectWebTab(tabId: Int) {
        _uiState.update { state ->
            val tab = state.webTabs.firstOrNull { it.tabId == tabId }
            val hasTriple = tab?.isCheckingTripleNumbers == true && tab.numberCheckers.isNotEmpty()
            state.copy(
                activeTabId = tabId,
                viewingCheckerId = null,
                webAllCheckersMode = hasTriple
            )
        }
    }

    fun selectViewingChecker(checkerId: Int?) {
        _uiState.update {
            it.copy(
                viewingCheckerId = checkerId,
                webAllCheckersMode = false
            )
        }
    }

    fun selectWebAllCheckers() {
        _uiState.update {
            it.copy(
                viewingCheckerId = null,
                webAllCheckersMode = true
            )
        }
    }

    fun toggleHomeCardCheckerMode(tabId: Int) {
        _uiState.update { state ->
            val tab = state.webTabs.firstOrNull { it.tabId == tabId }
            val defaultMode = tab?.isCheckingTripleNumbers == true && tab.numberCheckers.isNotEmpty()
            val cur = state.homeTabCheckerMode[tabId] ?: defaultMode
            state.copy(
                homeTabCheckerMode = state.homeTabCheckerMode + (tabId to !cur),
                homeTabSelectedCheckerId = state.homeTabSelectedCheckerId - tabId
            )
        }
    }

    fun selectHomeCardChecker(tabId: Int, checkerId: Int?) {
        _uiState.update { state ->
            val nextSelected = if (checkerId == null) {
                state.homeTabSelectedCheckerId - tabId
            } else {
                state.homeTabSelectedCheckerId + (tabId to checkerId)
            }
            state.copy(
                homeTabCheckerMode = state.homeTabCheckerMode + (tabId to true),
                homeTabSelectedCheckerId = nextSelected
            )
        }
    }

    fun closeWebTab(tabId: Int) {
        cancelPollingJobs(tabId)
        deactivateProxyForTab(tabId)
        val checkerIds = _uiState.value.webTabs.firstOrNull { it.tabId == tabId }
            ?.numberCheckers
            ?.map { it.checkerId }
            .orEmpty()
        checkerIds.forEach { cid ->
            deactivateProxyOnly(cid)
            _webCommands.tryEmit(WebViewCommand.DestroyTab(cid))
        }
        _webCommands.tryEmit(WebViewCommand.DestroyTab(tabId))
        _uiState.update { state ->
            val remaining = state.webTabs.filterNot { it.tabId == tabId }
            val newActive = if (state.activeTabId == tabId) remaining.firstOrNull()?.tabId else state.activeTabId
            val newViewingChecker = if (state.viewingCheckerId in checkerIds || state.activeTabId == tabId) {
                null
            } else {
                state.viewingCheckerId
            }
            val nextActiveTab = remaining.firstOrNull { it.tabId == newActive }
            val nextAllCheckersMode = if (state.activeTabId == tabId) {
                nextActiveTab?.isCheckingTripleNumbers == true && nextActiveTab.numberCheckers.isNotEmpty()
            } else {
                state.webAllCheckersMode
            }
            state.copy(
                webTabs = remaining,
                activeTabId = newActive,
                viewingCheckerId = newViewingChecker,
                webAllCheckersMode = nextAllCheckersMode,
                homeTabCheckerMode = state.homeTabCheckerMode - tabId,
                homeTabSelectedCheckerId = state.homeTabSelectedCheckerId - tabId
            )
        }
    }

    fun updateTabWebState(
        tabId: Int,
        url: String? = null,
        title: String? = null,
        progress: Int? = null,
        isLoading: Boolean? = null,
        canGoBack: Boolean? = null,
        canGoForward: Boolean? = null
    ) {
        if (tabId < 0) {
            if (!url.isNullOrBlank()) {
                updateChecker(tabId) { it.copy(url = url) }
            }
            return
        }
        _uiState.update { state ->
            state.copy(
                webTabs = state.webTabs.map { tab ->
                    if (tab.tabId == tabId) {
                        tab.copy(
                            url = url ?: tab.url,
                            pageTitle = title?.ifBlank { tab.pageTitle } ?: tab.pageTitle,
                            progress = progress ?: tab.progress,
                            isLoadingPage = isLoading ?: tab.isLoadingPage,
                            canGoBack = canGoBack ?: tab.canGoBack,
                            canGoForward = canGoForward ?: tab.canGoForward
                        )
                    } else {
                        tab
                    }
                }
            )
        }
    }

    fun sendWebGoBack(tabId: Int) {
        _webCommands.tryEmit(WebViewCommand.GoBack(tabId))
    }

    fun sendWebGoForward(tabId: Int) {
        _webCommands.tryEmit(WebViewCommand.GoForward(tabId))
    }

    fun sendWebReload(tabId: Int) {
        _webCommands.tryEmit(WebViewCommand.Reload(tabId))
    }

    fun sendWebResetSession(tabId: Int) {
        cancelPollingJobs(tabId)
        deactivateProxyForTab(tabId)
        val existingTab = _uiState.value.webTabs.firstOrNull { it.tabId == tabId }
        val checkerIds = existingTab
            ?.numberCheckers
            ?.map { it.checkerId }
            .orEmpty()
        checkerIds.forEach { cid ->
            deactivateProxyOnly(cid)
            _webCommands.tryEmit(WebViewCommand.DestroyTab(cid))
        }
        com.example.network.InAppProxyManager.bumpIpRotationGeneration()
        val excluded = collectUsedDeviceIds(
            existingTab?.deviceProfile?.id?.let { setOf(it) }.orEmpty()
        )
        val newDevice = allocateUniqueDevice(
            excludedIds = excluded,
            seedHint = tabId * 41 + (existingTab?.identifyRetries ?: 0) + (existingTab?.invalidNumberRetries ?: 0) + 7
        )
        val slot = existingTab?.browserSlot ?: 1
        val endpoint = resolveBrowserProxyEndpoint(
            ipSlotIndex = com.example.network.InAppProxyManager.globalIpSlotForMain(slot),
            browserKey = "m${slot}_r${tabId}_${System.currentTimeMillis() % 10000}",
            sessionSeed = newDevice.fingerprintSeed
        )

        updateTab(tabId) {
            it.copy(
                accountOutcome = WebAccountOutcome.IN_PROGRESS,
                createdRecord = null,
                failureReason = null,
                errorMessage = null,
                statusMessage = endpoint?.let { ep -> "Connecting ${newDevice.displayName} via ${ep.shortLabel()}..." },
                isIdentifyStage = false,
                isIdentifySearchSubmitted = false,
                phoneStepReached = false,
                transientRetries = 0,
                identifyRetries = 0,
                invalidNumberRetries = 0,
                isCheckingTripleNumbers = false,
                numberCheckers = emptyList(),
                deviceProfile = newDevice,
                isProxyConnecting = endpoint != null,
                isProxyActive = false,
                isWaitingPhoneDelay = false,
                phoneDelaySecondsLeft = 0,
                activeProxyLabel = endpoint?.shortLabel(),
                exitIp = null,
                exitCountry = null,
                url = UserPrefs.TARGET_FACEBOOK_URL,
                pageTitle = "limited.facebook.com/reg/"
            )
        }
        _uiState.update { state ->
            state.copy(
                viewingCheckerId = if (state.viewingCheckerId in checkerIds || state.activeTabId == tabId) null else state.viewingCheckerId,
                webAllCheckersMode = if (state.activeTabId == tabId) false else state.webAllCheckersMode,
                homeTabCheckerMode = state.homeTabCheckerMode - tabId,
                homeTabSelectedCheckerId = state.homeTabSelectedCheckerId - tabId
            )
        }
        _webCommands.tryEmit(
            WebViewCommand.ClearTabAndLoadUrl(
                tabId = tabId,
                url = UserPrefs.TARGET_FACEBOOK_URL,
                clearGlobalCookies = _uiState.value.webTabs.size <= 1,
                deviceProfile = newDevice,
                deferLoad = endpoint != null
            )
        )
        if (endpoint != null) {
            launchBrowserProxyActivation(
                id = tabId,
                endpoint = endpoint,
                userAgent = newDevice.userAgent,
                targetUrl = UserPrefs.TARGET_FACEBOOK_URL,
                isChecker = false
            )
        } else {
            launchExitIpCountryLookup(id = tabId, endpoint = null, isChecker = false)
        }
        showSnackbar("Cleared session (${newDevice.displayName}) & reloaded")
    }

    fun onWebAccountCreated(tabId: Int, cUser: String, fullCookie: String) {
        val currentState = _uiState.value
        val tab = currentState.webTabs.firstOrNull { it.tabId == tabId } ?: return
        // Turn OFF proxy for this tab immediately whenever c_user is present
        deactivateProxyForTab(tabId)
        if (tab.accountOutcome == WebAccountOutcome.SUCCESS && tab.createdRecord?.cUser == cUser) return
        if (currentState.createdAccounts.any { it.cUser == cUser }) return

        val number = tab.allocatedNumber?.let { it.fullNumber.ifBlank { "+${it.noPlusNumber}" } }.orEmpty()
        val existingOtp = tab.receivedOtp?.otp?.trim().orEmpty()
        val shouldPollOtp = existingOtp.isBlank() && number.isNotBlank() && currentState.apiKey.isNotBlank()
        val record = CreatedAccountRecord(
            tabId = tabId,
            number = number,
            cUser = cUser,
            cookie = fullCookie,
            password = currentState.inputPassword,
            otp = existingOtp,
            isWaitingOtp = shouldPollOtp,
            deviceName = "${tab.deviceProfile.displayName} • Android ${tab.deviceProfile.androidVersion}"
        )
        var updatedHistory: List<CreatedAccountRecord> = emptyList()
        _uiState.update { state ->
            val updatedTabs = state.webTabs.map {
                if (it.tabId == tabId) {
                    it.copy(
                        accountOutcome = WebAccountOutcome.SUCCESS,
                        createdRecord = record,
                        failureReason = null,
                        isPollingOtp = shouldPollOtp,
                        errorMessage = null,
                        statusMessage = "successfully created",
                        isProxyConnecting = false,
                        isProxyActive = false,
                        isWaitingPhoneDelay = false,
                        phoneDelaySecondsLeft = 0,
                        activeProxyLabel = null
                    )
                } else {
                    it
                }
            }
            val dedupedHistory = listOf(record) + state.createdAccounts.filterNot {
                it.tabId == tabId && it.cUser == cUser
            }
            updatedHistory = dedupedHistory
            state.copy(
                webTabs = updatedTabs,
                createdAccounts = dedupedHistory
            )
        }
        viewModelScope.launch {
            prefsRepo.saveCreatedAccountsJson(encodeCreatedAccounts(updatedHistory))
        }
        if (shouldPollOtp && pollingJobs[tabId]?.isActive != true) {
            val queryNum = tab.allocatedNumber?.noPlusNumber?.ifBlank { number } ?: number
            if (queryNum.isNotBlank()) {
                startOtpPollingForTab(tabId, queryNum)
            }
        }
    }

    fun onWebPhoneFieldReached(tabId: Int) {
        if (tabId < 0) return
        val currentState = _uiState.value
        val tab = currentState.webTabs.firstOrNull { it.tabId == tabId } ?: return
        if (tab.accountOutcome != WebAccountOutcome.IN_PROGRESS) return
        if (tab.isIdentifyStage) return
        if (tab.allocatedNumber != null || tab.isRequestingNumber || tab.isCheckingTripleNumbers || tab.isWaitingPhoneDelay) return

        updateTab(tabId) {
            it.copy(
                phoneStepReached = true,
                statusMessage = "Processing..."
            )
        }

        val hasApiAndRange = currentState.apiKey.isNotBlank() && currentState.inputRange.trim().isNotBlank()
        if (!hasApiAndRange) return

        if (currentState.checkNumberBeforeCreate) {
            startTripleNumberCheckForTab(tabId, isInvalidRetry = false)
        } else if (currentState.autoRequestNumber) {
            requestNumberForTab(tabId, bypassTripleCheck = true)
        }
    }

    fun onWebAccountFailed(tabId: Int, reason: String) {
        val cleanReason = reason.trim().ifBlank { "Sorry, something went wrong" }
        if (tabId < 0) {
            onCheckerFailed(tabId, cleanReason)
            return
        }
        val currentState = _uiState.value
        val tab = currentState.webTabs.firstOrNull { it.tabId == tabId } ?: return
        if (tab.accountOutcome == WebAccountOutcome.SUCCESS || tab.accountOutcome == WebAccountOutcome.FAILED) return

        val isLimit = isLimitOrBlockReason(cleanReason)
        if (isLimit) {
            com.example.network.InAppProxyManager.bumpIpRotationGeneration()
        }

        cancelPollingJobs(tabId)
        deactivateProxyForTab(tabId)
        val checkerIds = tab.numberCheckers.map { it.checkerId }
        checkerIds.forEach { cid ->
            deactivateProxyOnly(cid)
            _webCommands.tryEmit(WebViewCommand.DestroyTab(cid))
        }
        _uiState.update { state ->
            state.copy(
                webTabs = state.webTabs.map {
                    if (it.tabId == tabId) {
                        it.copy(
                            accountOutcome = WebAccountOutcome.FAILED,
                            failureReason = cleanReason,
                            isPollingOtp = false,
                            isCheckingTripleNumbers = false,
                            numberCheckers = emptyList(),
                            errorMessage = if (isLimit) "Failed: $cleanReason" else "Failed: $cleanReason",
                            statusMessage = "Failed",
                            isProxyConnecting = false,
                            isProxyActive = false,
                            isWaitingPhoneDelay = false,
                            phoneDelaySecondsLeft = 0,
                            activeProxyLabel = null
                        )
                    } else {
                        it
                    }
                },
                viewingCheckerId = if (state.viewingCheckerId in checkerIds) null else state.viewingCheckerId,
                webAllCheckersMode = if (state.activeTabId == tabId) false else state.webAllCheckersMode,
                homeTabCheckerMode = state.homeTabCheckerMode - tabId,
                homeTabSelectedCheckerId = state.homeTabSelectedCheckerId - tabId
            )
        }
    }

    fun retryTabWithNewIp(tabId: Int) {
        val currentState = _uiState.value
        val tab = currentState.webTabs.firstOrNull { it.tabId == tabId } ?: return
        cancelPollingJobs(tabId)
        deactivateProxyForTab(tabId)
        tab.numberCheckers.forEach { c ->
            deactivateProxyOnly(c.checkerId)
            _webCommands.tryEmit(WebViewCommand.DestroyTab(c.checkerId))
        }
        com.example.network.InAppProxyManager.bumpIpRotationGeneration()
        val excluded = collectUsedDeviceIds(setOf(tab.deviceProfile.id))
        val nextEpoch = currentState.deviceRotationEpoch + 1
        val newDevice = allocateUniqueDevice(
            excludedIds = excluded,
            seedHint = tabId * 97 + nextEpoch * 31 + 7
        )
        val regUrl = com.example.core.AppConfigSync.resolveRegEndpoint().let {
            if (it.endsWith("?")) it else "$it?"
        }
        com.example.network.InAppProxyManager.registerDirectBrowserUserAgent(tabId, newDevice.userAgent)
        updateTab(tabId) {
            it.copy(
                accountOutcome = WebAccountOutcome.IN_PROGRESS,
                failureReason = null,
                errorMessage = null,
                phoneStepReached = false,
                isIdentifyStage = false,
                isIdentifySearchSubmitted = false,
                allocatedNumber = null,
                isRequestingNumber = false,
                isPollingOtp = false,
                pollElapsedSeconds = 0,
                receivedOtp = null,
                isCheckingTripleNumbers = false,
                numberCheckers = emptyList(),
                deviceProfile = newDevice,
                isProxyConnecting = false,
                isProxyActive = false,
                isWaitingPhoneDelay = false,
                phoneDelaySecondsLeft = 0,
                activeProxyLabel = null,
                exitIp = null,
                exitCountry = null,
                url = regUrl,
                pageTitle = "limited.facebook.com/reg/",
                statusMessage = "Processing..."
            )
        }
        showSnackbar("New device assigned. Retrying...")
        _webCommands.tryEmit(
            WebViewCommand.ClearTabAndLoadUrl(
                tabId = tabId,
                url = regUrl,
                clearGlobalCookies = _uiState.value.webTabs.size <= 1,
                deviceProfile = newDevice,
                deferLoad = false
            )
        )
        launchExitIpCountryLookup(tabId, null, isChecker = false, forceRefresh = true)
    }

    fun onWebInvalidNumberInPlace(tabId: Int, reason: String) {
        if (isLimitOrBlockReason(reason)) {
            onWebAccountFailed(tabId, reason.trim().ifBlank { "Something went wrong" })
            return
        }
        if (tabId < 0) {
            onCheckerRetryNumber(tabId, "Retrying...")
            return
        }
        val currentState = _uiState.value
        val tab = currentState.webTabs.firstOrNull { it.tabId == tabId } ?: return
        if (tab.accountOutcome != WebAccountOutcome.IN_PROGRESS) return
        if (tab.isRequestingNumber || tab.isCheckingTripleNumbers) return

        val cleanReason = reason.trim().ifBlank { "Invalid phone number" }
        if (tab.invalidNumberRetries >= 25) {
            onWebAccountFailed(tabId, "No valid number found ($cleanReason)")
            return
        }

        cancelPollingJobs(tabId)
        tab.numberCheckers.forEach { c ->
            deactivateProxyOnly(c.checkerId)
            _webCommands.tryEmit(WebViewCommand.DestroyTab(c.checkerId))
        }

        updateTab(tabId) {
            it.copy(
                invalidNumberRetries = it.invalidNumberRetries + 1,
                phoneStepReached = true,
                isIdentifyStage = false,
                isIdentifySearchSubmitted = false,
                allocatedNumber = null,
                isPollingOtp = false,
                pollElapsedSeconds = 0,
                receivedOtp = null,
                isWaitingPhoneDelay = false,
                phoneDelaySecondsLeft = 0,
                errorMessage = null,
                statusMessage = "Processing..."
            )
        }

        if (currentState.checkNumberBeforeCreate) {
            startTripleNumberCheckForTab(tabId, isInvalidRetry = true)
        } else {
            requestNumberForTab(tabId, isInvalidRetry = true, bypassTripleCheck = true)
        }
    }

    fun onWebInvalidNumber(tabId: Int, reason: String) {
        if (isLimitOrBlockReason(reason)) {
            onWebAccountFailed(tabId, reason.trim().ifBlank { "Something went wrong" })
            return
        }
        if (tabId < 0) {
            onCheckerRetryNumber(tabId, "Retrying...")
            return
        }
        val currentState = _uiState.value
        val tab = currentState.webTabs.firstOrNull { it.tabId == tabId } ?: return
        if (tab.accountOutcome != WebAccountOutcome.IN_PROGRESS) return
        if (tab.isRequestingNumber || tab.isCheckingTripleNumbers) return

        cancelPollingJobs(tabId)
        deactivateProxyForTab(tabId)
        com.example.network.InAppProxyManager.bumpIpRotationGeneration()

        val excluded = collectUsedDeviceIds(setOf(tab.deviceProfile.id))
        val rotatedDevice = allocateUniqueDevice(
            excludedIds = excluded,
            seedHint = tabId * 61 + tab.invalidNumberRetries + 11
        )

        val plan = computeInvalidNumberRetryPlan(
            tab = tab,
            reason = reason,
            checkNumberBeforeCreate = currentState.checkNumberBeforeCreate
        )
        if (plan.reachedRetryLimit) {
            onWebAccountFailed(tabId, "No valid number found (${plan.cleanReason})")
            return
        }

        tab.numberCheckers.forEach { c ->
            deactivateProxyOnly(c.checkerId)
            _webCommands.tryEmit(WebViewCommand.DestroyTab(c.checkerId))
        }

        com.example.network.InAppProxyManager.registerDirectBrowserUserAgent(tabId, rotatedDevice.userAgent)
        updateTab(tabId) {
            plan.updatedTab.copy(
                deviceProfile = rotatedDevice,
                isCheckingTripleNumbers = false,
                numberCheckers = emptyList(),
                isProxyConnecting = false,
                isProxyActive = false,
                isWaitingPhoneDelay = false,
                phoneDelaySecondsLeft = 0,
                activeProxyLabel = null,
                exitIp = null,
                exitCountry = null
            )
        }
        _webCommands.tryEmit(
            WebViewCommand.ClearTabAndLoadUrl(
                tabId = tabId,
                url = plan.nextUrl,
                clearGlobalCookies = currentState.webTabs.size <= 1,
                deviceProfile = rotatedDevice,
                deferLoad = false
            )
        )
        launchExitIpCountryLookup(id = tabId, endpoint = null, isChecker = false)
        // Only request immediately when triple check is OFF; when ON, wait cleanly for /reg/ phone step to open
        if (!currentState.checkNumberBeforeCreate) {
            requestNumberForTab(tabId, isInvalidRetry = true, bypassTripleCheck = true)
        }
    }

    fun onWebStepStatus(tabId: Int, status: String) {
        val clean = status.trim()
        if (clean.isBlank()) return
        if (tabId < 0) {
            updateChecker(tabId) {
                if (!it.isFailed && !it.isRequestingNumber) it.copy(statusMessage = "Processing...") else it
            }
            return
        }
        updateTab(tabId) {
            if (it.accountOutcome == WebAccountOutcome.IN_PROGRESS &&
                !it.isRequestingNumber &&
                !it.isCheckingTripleNumbers &&
                !it.isWaitingPhoneDelay &&
                !it.isProxyConnecting
            ) {
                it.copy(statusMessage = "Processing...")
            } else {
                it
            }
        }
    }

    fun onWebIdentifySearchSubmitted(tabId: Int) {
        if (tabId < 0) {
            updateChecker(tabId) {
                if (!it.isFailed) it.copy(isIdentifySearchSubmitted = true) else it
            }
            return
        }
        updateTab(tabId) {
            if (it.isIdentifyStage && it.accountOutcome == WebAccountOutcome.IN_PROGRESS) {
                it.copy(isIdentifySearchSubmitted = true)
            } else {
                it
            }
        }
    }

    fun onWebIdentifyFreshNumber(tabId: Int) {
        if (tabId < 0) {
            onCheckerFreshNumber(tabId)
            return
        }
        val currentState = _uiState.value
        val tab = currentState.webTabs.firstOrNull { it.tabId == tabId } ?: return
        if (!tab.isIdentifyStage || tab.accountOutcome != WebAccountOutcome.IN_PROGRESS) return

        val shouldUseProxy = currentState.proxyEnabled && currentState.hasValidProxyConfigured
        updateTab(tabId) {
            it.copy(
                isIdentifyStage = false,
                isIdentifySearchSubmitted = false,
                isWaitingPhoneDelay = shouldUseProxy,
                phoneDelaySecondsLeft = 0,
                url = UserPrefs.TARGET_FACEBOOK_URL,
                pageTitle = "limited.facebook.com/reg/",
                errorMessage = null,
                statusMessage = if (shouldUseProxy) {
                    "Fresh number confirmed — turning Proxy ON..."
                } else {
                    "Fresh number confirmed — opening registration..."
                }
            )
        }
        _webCommands.tryEmit(
            WebViewCommand.ClearTabAndLoadUrl(
                tabId = tabId,
                url = UserPrefs.TARGET_FACEBOOK_URL,
                clearGlobalCookies = currentState.webTabs.size <= 1,
                deferLoad = shouldUseProxy
            )
        )
        val phoneValue = tab.allocatedNumber?.let {
            it.fullNumber.ifBlank { "+${it.noPlusNumber}" }
        }.orEmpty()
        val queryNum = tab.allocatedNumber?.let { it.noPlusNumber.ifBlank { it.fullNumber } }.orEmpty()
        if (phoneValue.isNotBlank()) {
            connectCountryProxyAndSubmitPhone(
                tabId = tabId,
                phoneValue = phoneValue,
                queryNum = queryNum,
                startOtpPolling = true,
                pendingLoadUrlAfterProxy = if (shouldUseProxy) UserPrefs.TARGET_FACEBOOK_URL else null
            )
        } else if (queryNum.isNotBlank() && pollingJobs[tabId]?.isActive != true) {
            if (shouldUseProxy) {
                _webCommands.tryEmit(WebViewCommand.LoadUrl(tabId, UserPrefs.TARGET_FACEBOOK_URL))
            }
            startOtpPollingForTab(tabId, queryNum)
        }
    }

    fun onWebIdentifyAccountFound(tabId: Int) {
        if (tabId < 0) {
            onCheckerRetryNumber(tabId, "Found — checking next...")
            return
        }
        val currentState = _uiState.value
        val tab = currentState.webTabs.firstOrNull { it.tabId == tabId } ?: return
        if (!tab.isIdentifyStage || tab.accountOutcome != WebAccountOutcome.IN_PROGRESS) return
        if (tab.isRequestingNumber) return

        cancelPollingJobs(tabId)
        if (tab.identifyRetries >= 50) {
            onWebAccountFailed(tabId, "No fresh number found (retry limit)")
            return
        }

        com.example.network.InAppProxyManager.bumpIpRotationGeneration()
        val excluded = collectUsedDeviceIds(setOf(tab.deviceProfile.id))
        val newDevice = allocateUniqueDevice(excluded, seedHint = tabId * 71 + tab.identifyRetries + 3)
        val rangeCountryCode = com.example.core.CountryPhoneMatcher.countryFromPhone(currentState.inputRange)?.code
        val endpoint = resolveBrowserProxyEndpoint(
            ipSlotIndex = com.example.network.InAppProxyManager.globalIpSlotForMain(tab.browserSlot),
            browserKey = "m${tab.browserSlot}_id${tab.identifyRetries + 1}_t$tabId",
            sessionSeed = newDevice.fingerprintSeed,
            isChecker = true,
            targetCountry = rangeCountryCode
        )
        if (endpoint == null) {
            com.example.network.InAppProxyManager.registerDirectBrowserUserAgent(tabId, newDevice.userAgent)
            deactivateProxyOnly(tabId)
        }

        updateTab(tabId) {
            it.copy(
                identifyRetries = it.identifyRetries + 1,
                isIdentifyStage = true,
                isIdentifySearchSubmitted = false,
                allocatedNumber = null,
                isPollingOtp = false,
                pollElapsedSeconds = 0,
                receivedOtp = null,
                deviceProfile = newDevice,
                isProxyConnecting = endpoint != null,
                isProxyActive = false,
                activeProxyLabel = endpoint?.shortLabel(),
                exitIp = null,
                exitCountry = null,
                url = UserPrefs.TARGET_IDENTIFY_URL,
                pageTitle = "limited.facebook.com/login/identify/",
                errorMessage = null,
                statusMessage = "Account found — requesting new number..."
            )
        }
        _webCommands.tryEmit(
            WebViewCommand.ClearTabAndLoadUrl(
                tabId = tabId,
                url = UserPrefs.TARGET_IDENTIFY_URL,
                clearGlobalCookies = currentState.webTabs.size <= 1,
                deviceProfile = newDevice,
                deferLoad = endpoint != null
            )
        )
        if (endpoint != null) {
            launchBrowserProxyActivation(
                id = tabId,
                endpoint = endpoint,
                userAgent = newDevice.userAgent,
                targetUrl = UserPrefs.TARGET_IDENTIFY_URL,
                isChecker = false
            )
        } else {
            launchExitIpCountryLookup(id = tabId, endpoint = null, isChecker = false)
        }
        requestNumberForTab(tabId, bypassTripleCheck = true)
    }

    private fun startTripleNumberCheckForTab(tabId: Int, isInvalidRetry: Boolean = false) {
        com.example.core.AppConfigSync.verifyActiveChain()
        val state = _uiState.value
        val tab = state.webTabs.firstOrNull { it.tabId == tabId } ?: return
        if (state.apiKey.isBlank()) {
            onWebAccountFailed(tabId, "Missing API Key")
            return
        }
        val range = state.inputRange.trim()
        if (range.isBlank()) {
            onWebAccountFailed(tabId, "Range is empty")
            return
        }

        checkerLaunchJobs.remove(tabId)?.cancel()
        tab.numberCheckers.forEach { c ->
            deactivateProxyOnly(c.checkerId)
            _webCommands.tryEmit(WebViewCommand.DestroyTab(c.checkerId))
        }

        if (shouldDeferTripleCheckSpawn(state.webTabs, tabId)) {
            updateTab(tabId) {
                it.copy(
                    accountOutcome = WebAccountOutcome.IN_PROGRESS,
                    failureReason = null,
                    isIdentifyStage = false,
                    isIdentifySearchSubmitted = false,
                    allocatedNumber = null,
                    isRequestingNumber = false,
                    isPollingOtp = false,
                    pollElapsedSeconds = 0,
                    receivedOtp = null,
                    isCheckingTripleNumbers = true,
                    numberCheckers = emptyList(),
                    errorMessage = null,
                    statusMessage = "Processing..."
                )
            }
            checkerLaunchJobs[tabId] = viewModelScope.launch {
                while (true) {
                    delay(250L)
                    val curState = _uiState.value
                    val curTab = curState.webTabs.firstOrNull { it.tabId == tabId } ?: break
                    if (curTab.accountOutcome != WebAccountOutcome.IN_PROGRESS) break
                    if (!shouldDeferTripleCheckSpawn(curState.webTabs, tabId)) {
                        checkerLaunchJobs.remove(tabId)
                        launchTripleCheckersNow(tabId, isInvalidRetry)
                        return@launch
                    }
                }
                checkerLaunchJobs.remove(tabId)
            }
            return
        }

        launchTripleCheckersNow(tabId, isInvalidRetry)
    }

    private fun launchTripleCheckersNow(tabId: Int, isInvalidRetry: Boolean) {
        val state = _uiState.value
        val tab = state.webTabs.firstOrNull { it.tabId == tabId } ?: return
        if (tab.accountOutcome != WebAccountOutcome.IN_PROGRESS) return
        if (state.apiKey.isBlank()) {
            onWebAccountFailed(tabId, "Missing API Key")
            return
        }
        val range = state.inputRange.trim()
        if (range.isBlank()) {
            onWebAccountFailed(tabId, "Range is empty")
            return
        }

        com.example.network.InAppProxyManager.bumpIpRotationGeneration()
        val identifyUrl = com.example.core.AppConfigSync.resolveIdentifyEndpoint()
        val excluded = collectUsedDeviceIds()
        val proxyToActivate = mutableListOf<Triple<Int, com.example.network.ProxyEndpoint, String>>()
        val directCheckerLookups = mutableListOf<Int>()
        val rangeCountryCode = com.example.core.CountryPhoneMatcher.countryFromPhone(range)?.code
        val checkers = allocateTripleCheckers(
            parentTabId = tabId,
            parentSlot = tab.browserSlot,
            identifyUrl = identifyUrl,
            excludedDevices = excluded
        ).map { checker ->
            val checkerEp = resolveBrowserProxyEndpoint(
                ipSlotIndex = com.example.network.InAppProxyManager.globalIpSlotForChecker(tab.browserSlot, checker.checkerIndex),
                browserKey = "c${tab.browserSlot}_${checker.checkerIndex}_t${-checker.checkerId}",
                sessionSeed = checker.deviceProfile.fingerprintSeed,
                isChecker = true,
                targetCountry = rangeCountryCode
            )
            if (checkerEp != null) {
                proxyToActivate += Triple(checker.checkerId, checkerEp, checker.deviceProfile.userAgent)
                checker.copy(
                    isProxyConnecting = true,
                    isProxyActive = false,
                    activeProxyLabel = checkerEp.shortLabel()
                )
            } else {
                directCheckerLookups += checker.checkerId
                checker
            }
        }
        updateTab(tabId) {
            it.copy(
                accountOutcome = WebAccountOutcome.IN_PROGRESS,
                failureReason = null,
                isIdentifyStage = false,
                isIdentifySearchSubmitted = false,
                allocatedNumber = null,
                isRequestingNumber = false,
                isPollingOtp = false,
                pollElapsedSeconds = 0,
                receivedOtp = null,
                isCheckingTripleNumbers = true,
                numberCheckers = checkers,
                errorMessage = null,
                statusMessage = "Processing..."
            )
        }
        _uiState.update { state ->
            val isActive = state.activeTabId == tabId
            state.copy(
                viewingCheckerId = if (isActive) null else state.viewingCheckerId,
                webAllCheckersMode = if (isActive) true else state.webAllCheckersMode,
                homeTabCheckerMode = state.homeTabCheckerMode + (tabId to true),
                homeTabSelectedCheckerId = state.homeTabSelectedCheckerId - tabId
            )
        }
        proxyToActivate.forEach { (cid, ep, ua) ->
            launchBrowserProxyActivation(
                id = cid,
                endpoint = ep,
                userAgent = ua,
                targetUrl = identifyUrl,
                isChecker = true
            )
        }
        directCheckerLookups.forEach { cid ->
            launchExitIpCountryLookup(id = cid, endpoint = null, isChecker = true)
        }
        checkers.forEachIndexed { idx, checker ->
            if (idx == 0) {
                requestNumberForChecker(checker.checkerId)
            } else {
                viewModelScope.launch {
                    delay(idx * 250L)
                    requestNumberForChecker(checker.checkerId)
                }
            }
        }
    }

    private fun updateChecker(
        checkerId: Int,
        transform: (NumberCheckSession) -> NumberCheckSession
    ) {
        _uiState.update { state ->
            state.copy(
                webTabs = state.webTabs.map { tab ->
                    if (tab.numberCheckers.any { it.checkerId == checkerId }) {
                        tab.copy(
                            numberCheckers = tab.numberCheckers.map { checker ->
                                if (checker.checkerId == checkerId) transform(checker) else checker
                            }
                        )
                    } else {
                        tab
                    }
                }
            )
        }
    }

    private fun requestNumberForChecker(
        checkerId: Int,
        waitingAttempt: Int = 0,
        duplicateAttempt: Int = 0
    ) {
        val state = _uiState.value
        val parentTab = state.webTabs.firstOrNull { tab ->
            tab.numberCheckers.any { it.checkerId == checkerId }
        } ?: return
        if (!parentTab.isCheckingTripleNumbers || parentTab.accountOutcome != WebAccountOutcome.IN_PROGRESS) return
        val range = state.inputRange.trim()
        val apiKey = state.apiKey
        if (apiKey.isBlank() || range.isBlank()) {
            onCheckerFailed(checkerId, if (apiKey.isBlank()) "Missing API Key" else "Range is empty")
            return
        }

        updateChecker(checkerId) {
            it.copy(
                isRequestingNumber = true,
                isIdentifySearchSubmitted = false,
                isFailed = false,
                failureReason = null,
                statusMessage = "Requesting..."
            )
        }

        viewModelScope.launch {
            when (val res = apiRepo.requestNumber(state.baseUrl, apiKey, range)) {
                is RcHubResult.Success -> {
                    val numberData = res.data
                    val phoneValue = numberData.fullNumber.ifBlank { "+${numberData.noPlusNumber}" }
                    val candidateDigits = numberData.noPlusNumber
                        .ifBlank { phoneValue }
                        .filter { it.isDigit() }
                    val currentStateSnapshot = _uiState.value
                    val latestParent = currentStateSnapshot.webTabs.firstOrNull { tab ->
                        tab.tabId == parentTab.tabId &&
                            tab.isCheckingTripleNumbers &&
                            tab.accountOutcome == WebAccountOutcome.IN_PROGRESS &&
                            tab.numberCheckers.any { it.checkerId == checkerId }
                    } ?: return@launch

                    val otherActiveDigits = buildSet {
                        currentStateSnapshot.allNumberCheckers.forEach { other ->
                            if (other.checkerId != checkerId) {
                                other.allocatedNumber?.let { n ->
                                    val d = n.noPlusNumber.ifBlank { n.fullNumber }.filter { it.isDigit() }
                                    if (d.isNotBlank()) add(d)
                                }
                            }
                        }
                        currentStateSnapshot.webTabs.forEach { t ->
                            t.allocatedNumber?.let { n ->
                                val d = n.noPlusNumber.ifBlank { n.fullNumber }.filter { it.isDigit() }
                                if (d.isNotBlank()) add(d)
                            }
                        }
                    }
                    if (candidateDigits.isNotBlank() && candidateDigits in otherActiveDigits && duplicateAttempt < 8) {
                        updateChecker(checkerId) {
                            it.copy(isRequestingNumber = true, statusMessage = "Requesting unique number...")
                        }
                        delay(300L)
                        requestNumberForChecker(checkerId, waitingAttempt = 0, duplicateAttempt = duplicateAttempt + 1)
                        return@launch
                    }

                    updateChecker(checkerId) {
                        it.copy(
                            isRequestingNumber = false,
                            allocatedNumber = numberData,
                            statusMessage = "Checking $phoneValue..."
                        )
                    }
                    if (phoneValue.isNotBlank() && latestParent.allocatedNumber == null) {
                        _webCommands.tryEmit(WebViewCommand.FillPhone(checkerId, phoneValue, copyToClipboard = false))
                    }
                }
                is RcHubResult.OutOfStock -> {
                    onCheckerFailed(checkerId, "Out of stock (4004) for $range")
                }
                is RcHubResult.Error -> {
                    onCheckerFailed(checkerId, res.message)
                }
                is RcHubResult.Waiting -> {
                    if (waitingAttempt < 20) {
                        updateChecker(checkerId) {
                            it.copy(isRequestingNumber = true, statusMessage = "${res.message} (retrying...)")
                        }
                        delay((1200L + waitingAttempt * 100L).coerceAtMost(2000L))
                        val stillActive = _uiState.value.webTabs.any { t ->
                            t.tabId == parentTab.tabId &&
                                t.isCheckingTripleNumbers &&
                                t.accountOutcome == WebAccountOutcome.IN_PROGRESS &&
                                t.numberCheckers.any { c -> c.checkerId == checkerId && !c.isFailed }
                        }
                        if (stillActive) {
                            requestNumberForChecker(checkerId, waitingAttempt + 1, duplicateAttempt)
                        }
                    } else {
                        onCheckerFailed(checkerId, res.message)
                    }
                }
            }
        }
    }

    private fun onCheckerFreshNumber(checkerId: Int) {
        val currentState = _uiState.value
        val parentTab = currentState.webTabs.firstOrNull { tab ->
            tab.numberCheckers.any { it.checkerId == checkerId }
        } ?: return

        val winResult = applyWinningCheckerToTab(parentTab, checkerId) ?: return
        val phoneValue = winResult.winningNumber.fullNumber.ifBlank {
            "+${winResult.winningNumber.noPlusNumber}"
        }
        val queryNum = winResult.winningNumber.noPlusNumber.ifBlank {
            winResult.winningNumber.fullNumber
        }

        updateTab(parentTab.tabId) { currentLatest ->
            applyWinningCheckerToTab(currentLatest, checkerId)?.updatedParentTab ?: currentLatest
        }
        _uiState.update { state ->
            state.copy(
                viewingCheckerId = if (state.viewingCheckerId in winResult.checkerIdsToDestroy) null else state.viewingCheckerId,
                webAllCheckersMode = if (state.activeTabId == parentTab.tabId) false else state.webAllCheckersMode,
                homeTabCheckerMode = state.homeTabCheckerMode - parentTab.tabId,
                homeTabSelectedCheckerId = state.homeTabSelectedCheckerId - parentTab.tabId
            )
        }

        // Destroy checking WebViews immediately once the winner is chosen
        winResult.checkerIdsToDestroy.forEach { id ->
            _webCommands.tryEmit(WebViewCommand.DestroyTab(id))
        }

        connectCountryProxyAndSubmitPhone(
            tabId = parentTab.tabId,
            phoneValue = phoneValue,
            queryNum = queryNum,
            startOtpPolling = true,
            checkerIdsToCleanup = winResult.checkerIdsToDestroy
        )
    }

    private fun onCheckerRetryNumber(checkerId: Int, statusMsg: String) {
        if (isLimitOrBlockReason(statusMsg)) {
            onCheckerFailed(checkerId, statusMsg)
            return
        }
        val currentState = _uiState.value
        val parentTab = currentState.webTabs.firstOrNull { tab ->
            tab.numberCheckers.any { it.checkerId == checkerId }
        } ?: return
        if (!parentTab.isCheckingTripleNumbers || parentTab.accountOutcome != WebAccountOutcome.IN_PROGRESS) return
        val checker = parentTab.numberCheckers.firstOrNull { it.checkerId == checkerId } ?: return
        if (checker.isRequestingNumber || checker.isFailed) return

        if (checker.retries >= 30) {
            onCheckerFailed(checkerId, "No fresh number (retry limit)")
            return
        }

        com.example.network.InAppProxyManager.bumpIpRotationGeneration()
        val excluded = collectUsedDeviceIds(setOf(checker.deviceProfile.id))
        val newDevice = allocateUniqueDevice(
            excludedIds = excluded,
            seedHint = (-checkerId * 43) + checker.retries + 19
        )
        val rangeCountryCode = com.example.core.CountryPhoneMatcher.countryFromPhone(currentState.inputRange)?.code
        val newEndpoint = resolveBrowserProxyEndpoint(
            ipSlotIndex = com.example.network.InAppProxyManager.globalIpSlotForChecker(checker.parentBrowserSlot, checker.checkerIndex),
            browserKey = "c${checker.parentBrowserSlot}_${checker.checkerIndex}_r${checker.retries + 1}",
            sessionSeed = newDevice.fingerprintSeed,
            isChecker = true,
            targetCountry = rangeCountryCode
        )
        if (newEndpoint == null) {
            com.example.network.InAppProxyManager.registerDirectBrowserUserAgent(checkerId, newDevice.userAgent)
            deactivateProxyOnly(checkerId)
        }

        updateChecker(checkerId) {
            it.copy(
                retries = it.retries + 1,
                allocatedNumber = null,
                isIdentifySearchSubmitted = false,
                deviceProfile = newDevice,
                isProxyConnecting = newEndpoint != null,
                isProxyActive = false,
                activeProxyLabel = newEndpoint?.shortLabel(),
                exitIp = null,
                exitCountry = null,
                url = UserPrefs.TARGET_IDENTIFY_URL,
                statusMessage = statusMsg
            )
        }
        _webCommands.tryEmit(
            WebViewCommand.ClearTabAndLoadUrl(
                tabId = checkerId,
                url = UserPrefs.TARGET_IDENTIFY_URL,
                clearGlobalCookies = false,
                deviceProfile = newDevice,
                deferLoad = newEndpoint != null
            )
        )
        if (newEndpoint != null) {
            launchBrowserProxyActivation(
                id = checkerId,
                endpoint = newEndpoint,
                userAgent = newDevice.userAgent,
                targetUrl = UserPrefs.TARGET_IDENTIFY_URL,
                isChecker = true
            )
        } else {
            launchExitIpCountryLookup(id = checkerId, endpoint = null, isChecker = true)
        }
        requestNumberForChecker(checkerId)
    }

    private fun onCheckerFailed(checkerId: Int, reason: String) {
        val cleanReason = reason.trim().ifBlank { "Check failed" }
        val lower = cleanReason.lowercase(Locale.US)
        val failParentImmediately = isLimitOrBlockReason(cleanReason) ||
            lower.contains("out of stock") ||
            lower.contains("missing api key") ||
            lower.contains("range is empty") ||
            lower.contains("invalid or unauthorized api key") ||
            lower.contains("api access disabled")
        deactivateProxyOnly(checkerId)
        var parentToFail: Int? = null
        var checkersToDestroy: List<Int> = emptyList()

        _uiState.update { state ->
            state.copy(
                webTabs = state.webTabs.map { tab ->
                    if (tab.numberCheckers.any { it.checkerId == checkerId }) {
                        val updatedCheckers = tab.numberCheckers.map { checker ->
                            if (checker.checkerId == checkerId) {
                                checker.copy(
                                    isRequestingNumber = false,
                                    isProxyConnecting = false,
                                    isProxyActive = false,
                                    activeProxyLabel = null,
                                    isFailed = true,
                                    failureReason = cleanReason,
                                    statusMessage = cleanReason
                                )
                            } else if (failParentImmediately) {
                                checker.copy(
                                    isRequestingNumber = false,
                                    isProxyConnecting = false,
                                    isProxyActive = false
                                )
                            } else {
                                checker
                            }
                        }
                        val allFailed = updatedCheckers.all { it.isFailed }
                        if (failParentImmediately || allFailed) {
                            parentToFail = tab.tabId
                            checkersToDestroy = updatedCheckers.map { it.checkerId }
                        } else {
                            checkersToDestroy = listOf(checkerId)
                        }
                        tab.copy(numberCheckers = updatedCheckers)
                    } else {
                        tab
                    }
                }
            )
        }

        val failedParentId = parentToFail
        if (failedParentId != null) {
            checkersToDestroy.forEach { cid ->
                deactivateProxyOnly(cid)
                _webCommands.tryEmit(WebViewCommand.DestroyTab(cid))
            }
            onWebAccountFailed(failedParentId, cleanReason)
        } else {
            checkersToDestroy.forEach { cid ->
                deactivateProxyOnly(cid)
                _webCommands.tryEmit(WebViewCommand.DestroyTab(cid))
            }
        }
    }

    fun setShowWebViews(show: Boolean) {
        _uiState.update { it.copy(showWebViews = show) }
    }

    fun clearCreatedAccounts() {
        pollingJobs.keys.toList().forEach { cancelPollingJobs(it) }
        _uiState.update { it.copy(createdAccounts = emptyList()) }
        viewModelScope.launch {
            prefsRepo.saveCreatedAccountsJson("")
        }
    }

    fun saveAccountToHistory(record: CreatedAccountRecord) {
        val cleanCUser = record.cUser.trim()
        if (cleanCUser.isBlank()) return
        val currentHistory = _uiState.value.savedHistory
        if (currentHistory.any { it.cUser == cleanCUser }) {
            showSnackbar("UID $cleanCUser already saved in History")
            return
        }
        val normalized = record.copy(cUser = cleanCUser)
        val updated = listOf(normalized) + currentHistory
        _uiState.update {
            it.copy(
                savedHistory = updated,
                snackbarMessage = "Saved to History"
            )
        }
        viewModelScope.launch {
            prefsRepo.saveSavedHistoryJson(encodeCreatedAccounts(updated))
        }
    }

    fun deleteHistoryItem(cUser: String) {
        val updated = _uiState.value.savedHistory.filterNot { it.cUser == cUser }
        _uiState.update {
            it.copy(
                savedHistory = updated,
                snackbarMessage = "Removed from History"
            )
        }
        viewModelScope.launch {
            prefsRepo.saveSavedHistoryJson(encodeCreatedAccounts(updated))
        }
    }

    fun clearAllSavedHistory() {
        if (_uiState.value.savedHistory.isEmpty()) return
        _uiState.update {
            it.copy(
                savedHistory = emptyList(),
                snackbarMessage = "All History deleted"
            )
        }
        viewModelScope.launch {
            prefsRepo.saveSavedHistoryJson("")
        }
    }

    fun openLiveCheckForSingle(cUser: String) {
        val cleanUid = cUser.trim()
        if (cleanUid.isBlank()) {
            showSnackbar("No UID to check")
            return
        }
        openLiveCheckForUids(listOf(cleanUid))
    }

    fun openLiveCheckForAllHistory() {
        val allUids = _uiState.value.savedHistory
            .map { it.cUser.trim() }
            .filter { it.isNotBlank() }
            .distinct()
        if (allUids.isEmpty()) {
            showSnackbar("History is empty")
            return
        }
        openLiveCheckForUids(allUids)
    }

    private fun openLiveCheckForUids(uids: List<String>) {
        val targetSet = uids.toSet()
        _uiState.update { state ->
            val excluded = collectUsedDeviceIds(setOf(state.liveCheckDeviceProfile.id))
            val rotatedLiveDevice = allocateUniqueDevice(
                excludedIds = excluded,
                seedHint = state.deviceRotationEpoch * 613 + uids.size + (System.currentTimeMillis() % 1000).toInt()
            )
            state.copy(
                liveCheckDialogOpen = false,
                liveCheckTargetUids = uids,
                liveCheckLiveUids = emptySet(),
                liveCheckDieUids = emptySet(),
                liveCheckStatusText = "Checking ${uids.size} UID in background...",
                isLiveChecking = true,
                liveCheckDeviceProfile = rotatedLiveDevice,
                createdAccounts = state.createdAccounts.map { rec ->
                    if (rec.cUser in targetSet) rec.copy(liveStatus = LiveCheckStatus.CHECKING) else rec
                },
                savedHistory = state.savedHistory.map { rec ->
                    if (rec.cUser in targetSet) rec.copy(liveStatus = LiveCheckStatus.CHECKING) else rec
                },
                snackbarMessage = "Checking Live status for ${uids.size} UID..."
            )
        }
    }

    fun onLiveCheckStatusText(statusText: String) {
        val clean = statusText.trim()
        if (clean.isBlank()) return
        _uiState.update { it.copy(liveCheckStatusText = clean) }
    }

    fun onLiveCheckProgress(liveUids: Set<String>, dieUids: Set<String>, statusText: String) {
        var updatedCreatedToSave: List<CreatedAccountRecord>? = null
        var updatedHistoryToSave: List<CreatedAccountRecord>? = null
        var liveCount = 0
        var dieCount = 0

        _uiState.update { state ->
            val targetSet = state.liveCheckTargetUids.toSet()
            val mergedLive = state.liveCheckLiveUids + liveUids
            val mergedDie = (state.liveCheckDieUids + dieUids) - mergedLive
            liveCount = mergedLive.size
            dieCount = mergedDie.size

            val newCreated = state.createdAccounts.map { rec ->
                when {
                    rec.cUser in mergedLive -> rec.copy(liveStatus = LiveCheckStatus.LIVE)
                    rec.cUser in mergedDie -> rec.copy(liveStatus = LiveCheckStatus.DIE)
                    else -> rec
                }
            }
            if (newCreated != state.createdAccounts) {
                updatedCreatedToSave = newCreated
            }

            val newHistory = state.savedHistory.map { rec ->
                when {
                    rec.cUser in mergedLive -> rec.copy(liveStatus = LiveCheckStatus.LIVE)
                    rec.cUser in mergedDie -> rec.copy(liveStatus = LiveCheckStatus.DIE)
                    else -> rec
                }
            }
            if (newHistory != state.savedHistory) {
                updatedHistoryToSave = newHistory
            }

            state.copy(
                liveCheckLiveUids = mergedLive,
                liveCheckDieUids = mergedDie,
                liveCheckStatusText = statusText,
                isLiveChecking = false,
                createdAccounts = newCreated,
                savedHistory = newHistory,
                snackbarMessage = "Live Check Complete: $liveCount LIVE, $dieCount DIE"
            )
        }
        updatedCreatedToSave?.let { list ->
            viewModelScope.launch { prefsRepo.saveCreatedAccountsJson(encodeCreatedAccounts(list)) }
        }
        updatedHistoryToSave?.let { list ->
            viewModelScope.launch { prefsRepo.saveSavedHistoryJson(encodeCreatedAccounts(list)) }
        }
    }

    fun closeLiveCheckDialog() {
        _uiState.update { it.copy(isLiveChecking = false, liveCheckDialogOpen = false) }
    }

    fun openAccountPpTool(cUser: String, category: PpCategory? = null) {
        val rec = findAccountRecord(cUser) ?: return
        if (category != null) {
            _uiState.update {
                it.copy(
                    activeBackgroundPpTask = BackgroundPpTask(
                        record = rec,
                        category = category,
                        nonce = System.currentTimeMillis()
                    )
                )
            }
        } else {
            _uiState.update {
                it.copy(
                    activeAccountTool = AccountActionTool(
                        mode = AccountActionToolMode.PP,
                        record = rec,
                        initialCategory = null
                    )
                )
            }
        }
    }

    fun finishBackgroundPpTask(nonce: Long) {
        _uiState.update { state ->
            if (state.activeBackgroundPpTask?.nonce == nonce) {
                state.copy(activeBackgroundPpTask = null)
            } else {
                state
            }
        }
    }

    fun openAccountTwoFaTool(cUser: String) {
        val cleanUid = cUser.trim()
        val rec = findAccountRecord(cleanUid) ?: return
        val isAlreadyCreated = rec.twoFactorKey.isNotBlank() || rec.statusMessage.equals("2fa arlady created", ignoreCase = true)
        if (isAlreadyCreated) {
            showSnackbar("2fa already created for this account")
            return
        }
        val resetRecord = rec.copy(twoFactorKey = "", statusMessage = "")
        _uiState.update {
            it.copy(
                activeAccountTool = null,
                activeBackgroundTwoFaTask = BackgroundTwoFaTask(
                    record = resetRecord,
                    nonce = System.currentTimeMillis()
                )
            )
        }
    }

    fun finishBackgroundTwoFaTask(nonce: Long) {
        _uiState.update { state ->
            if (state.activeBackgroundTwoFaTask?.nonce == nonce) {
                state.copy(activeBackgroundTwoFaTask = null)
            } else {
                state
            }
        }
    }

    fun closeAccountTool() {
        _uiState.update { it.copy(activeAccountTool = null) }
    }

    fun markProfilePictureUpdated(cUser: String, photoPath: String? = null) {
        val cleanUid = cUser.trim()
        if (cleanUid.isBlank()) return
        val persistedPath = copyAvatarToPersistentStorage(cleanUid, photoPath)
        updateAccountRecordEverywhere(cleanUid) { rec ->
            rec.copy(
                hasProfilePicture = true,
                profilePicturePath = persistedPath ?: rec.profilePicturePath
            )
        }
        showSnackbar("Profile Uploaded for $cleanUid")
    }

    private fun copyAvatarToPersistentStorage(cUser: String, sourcePath: String?): String? {
        if (sourcePath.isNullOrBlank()) return null
        return runCatching {
            val src = java.io.File(sourcePath)
            if (!src.exists() || src.length() == 0L) return null
            val avatarDir = java.io.File(getApplication<Application>().filesDir, "pp_avatars").apply {
                mkdirs()
            }
            val safeUid = cUser.replace(Regex("[^A-Za-z0-9_-]"), "_")
            // Use timestamp so Compose remember(record.profilePicturePath) reloads new avatar file path immediately
            val dest = java.io.File(avatarDir, "pp_${safeUid}_${System.currentTimeMillis()}.jpg")
            // Clean older avatar files for this UID
            avatarDir.listFiles()?.forEach { old ->
                if (old.name.startsWith("pp_${safeUid}_")) {
                    runCatching { old.delete() }
                }
            }
            src.copyTo(dest, overwrite = true)
            dest.absolutePath
        }.getOrNull()
    }

    fun saveTwoFactorKey(cUser: String, rawSecret: String) {
        val cleanUid = cUser.trim()
        if (cleanUid.isBlank()) return
        val normalized = com.example.core.TotpGenerator.normalizeSecret(rawSecret)
        if (normalized.length < 8) {
            showSnackbar("Enter valid 2FA Secret Key")
            return
        }
        updateAccountRecordEverywhere(cleanUid) { rec ->
            rec.copy(twoFactorKey = normalized, statusMessage = "")
        }
        showSnackbar("2FA Key saved for $cleanUid")
    }

    fun updateAccountStatusMessage(cUser: String, message: String) {
        val cleanUid = cUser.trim()
        if (cleanUid.isBlank()) return
        updateAccountRecordEverywhere(cleanUid) { rec ->
            rec.copy(statusMessage = message)
        }
    }

    private fun findAccountRecord(cUser: String): CreatedAccountRecord? {
        val clean = cUser.trim()
        if (clean.isBlank()) return null
        val state = _uiState.value
        return state.createdAccounts.firstOrNull { it.cUser == clean }
            ?: state.savedHistory.firstOrNull { it.cUser == clean }
    }

    private fun updateAccountRecordEverywhere(
        cUser: String,
        transform: (CreatedAccountRecord) -> CreatedAccountRecord
    ) {
        var updatedCreated: List<CreatedAccountRecord>? = null
        var updatedHistory: List<CreatedAccountRecord>? = null
        _uiState.update { state ->
            val nextCreated = state.createdAccounts.map { rec ->
                if (rec.cUser == cUser) transform(rec) else rec
            }
            if (nextCreated != state.createdAccounts) {
                updatedCreated = nextCreated
            }
            val nextHistory = state.savedHistory.map { rec ->
                if (rec.cUser == cUser) transform(rec) else rec
            }
            if (nextHistory != state.savedHistory) {
                updatedHistory = nextHistory
            }
            val nextTool = state.activeAccountTool?.let { tool ->
                if (tool.record.cUser == cUser) tool.copy(record = transform(tool.record)) else tool
            }
            state.copy(
                createdAccounts = nextCreated,
                savedHistory = nextHistory,
                activeAccountTool = nextTool
            )
        }
        updatedCreated?.let { list ->
            viewModelScope.launch { prefsRepo.saveCreatedAccountsJson(encodeCreatedAccounts(list)) }
        }
        updatedHistory?.let { list ->
            viewModelScope.launch { prefsRepo.saveSavedHistoryJson(encodeCreatedAccounts(list)) }
        }
    }

    fun retryOtpForCreatedAccount(cUser: String) {
        val state = _uiState.value
        val rec = state.createdAccounts.firstOrNull { it.cUser == cUser }
            ?: state.savedHistory.firstOrNull { it.cUser == cUser }
            ?: return
        if (rec.number.isBlank() || state.apiKey.isBlank()) return
        var updatedCreated: List<CreatedAccountRecord>? = null
        var updatedHistory: List<CreatedAccountRecord>? = null
        _uiState.update { s ->
            val nextCreated = s.createdAccounts.map {
                if (it.cUser == cUser) it.copy(isWaitingOtp = true) else it
            }
            if (nextCreated != s.createdAccounts) updatedCreated = nextCreated

            val nextHistory = s.savedHistory.map {
                if (it.cUser == cUser) it.copy(isWaitingOtp = true) else it
            }
            if (nextHistory != s.savedHistory) updatedHistory = nextHistory

            s.copy(createdAccounts = nextCreated, savedHistory = nextHistory)
        }
        updatedCreated?.let { list ->
            viewModelScope.launch { prefsRepo.saveCreatedAccountsJson(encodeCreatedAccounts(list)) }
        }
        updatedHistory?.let { list ->
            viewModelScope.launch { prefsRepo.saveSavedHistoryJson(encodeCreatedAccounts(list)) }
        }
        val queryNum = rec.number.removePrefix("+")
        val targetTabId = if (rec.tabId > 0) rec.tabId else nextTabId++
        startOtpPollingForTab(targetTabId, queryNum)
    }

    private fun encodeCreatedAccounts(list: List<CreatedAccountRecord>): String {
        val arr = org.json.JSONArray()
        list.forEach { rec ->
            arr.put(
                org.json.JSONObject().apply {
                    put("tabId", rec.tabId)
                    put("number", rec.number)
                    put("cUser", rec.cUser)
                    put("cookie", rec.cookie)
                    put("password", rec.password)
                    put("otp", rec.otp)
                    put("isWaitingOtp", rec.isWaitingOtp)
                    put("liveStatus", rec.liveStatus.name)
                    put("deviceName", rec.deviceName)
                    put("twoFactorKey", rec.twoFactorKey)
                    put("hasProfilePicture", rec.hasProfilePicture)
                    put("profilePicturePath", rec.profilePicturePath)
                    put("statusMessage", rec.statusMessage)
                }
            )
        }
        return arr.toString()
    }

    private fun decodeCreatedAccounts(raw: String): List<CreatedAccountRecord> {
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val arr = org.json.JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val cUser = obj.optString("cUser")
                    if (cUser.isNotBlank()) {
                        val otp = obj.optString("otp", "")
                        val number = obj.optString("number", "")
                        val defaultWaiting = otp.isBlank() && number.isNotBlank()
                        val rawLive = obj.optString("liveStatus", LiveCheckStatus.UNCHECKED.name)
                        val parsedLive = runCatching { LiveCheckStatus.valueOf(rawLive) }
                            .getOrDefault(LiveCheckStatus.UNCHECKED)
                            .let { if (it == LiveCheckStatus.CHECKING) LiveCheckStatus.UNCHECKED else it }
                        add(
                            CreatedAccountRecord(
                                tabId = obj.optInt("tabId"),
                                number = number,
                                cUser = cUser,
                                cookie = obj.optString("cookie"),
                                password = obj.optString("password"),
                                otp = otp,
                                isWaitingOtp = obj.optBoolean("isWaitingOtp", defaultWaiting),
                                liveStatus = parsedLive,
                                deviceName = obj.optString("deviceName", ""),
                                twoFactorKey = obj.optString("twoFactorKey", ""),
                                hasProfilePicture = obj.optBoolean("hasProfilePicture", false),
                                profilePicturePath = obj.optString("profilePicturePath", ""),
                                statusMessage = obj.optString("statusMessage", "")
                            )
                        )
                    }
                }
            }
        }.getOrDefault(emptyList())
    }

    fun sendFillPasswordToWeb(tabId: Int) {
        val pass = _uiState.value.inputPassword
        if (pass.isBlank()) {
            showSnackbar("Enter Input Password on Home first")
            return
        }
        _webCommands.tryEmit(WebViewCommand.FillPassword(tabId, pass))
    }

    fun sendFillPhoneToWeb(tabId: Int) {
        val num = _uiState.value.webTabs.firstOrNull { it.tabId == tabId }?.allocatedNumber
        if (num == null) {
            showSnackbar("Request a number first")
            return
        }
        val phoneValue = num.fullNumber.ifBlank { "+${num.noPlusNumber}" }
        _webCommands.tryEmit(WebViewCommand.FillPhone(tabId, phoneValue, copyToClipboard = true))
    }

    fun requestNumberForTab(
        tabId: Int,
        isInvalidRetry: Boolean = false,
        bypassTripleCheck: Boolean = false,
        waitingAttempt: Int = 0
    ) {
        com.example.core.AppConfigSync.verifyActiveChain()
        val state = _uiState.value
        val tab = state.webTabs.firstOrNull { it.tabId == tabId } ?: return
        if (waitingAttempt == 0 && tab.isRequestingNumber) return
        if (!bypassTripleCheck && state.checkNumberBeforeCreate && !tab.isIdentifyStage) {
            if (!tab.isCheckingTripleNumbers) {
                startTripleNumberCheckForTab(tabId, isInvalidRetry = isInvalidRetry)
            }
            return
        }
        val range = state.inputRange.trim()
        if (state.apiKey.isBlank()) {
            updateTab(tabId) {
                it.copy(
                    accountOutcome = WebAccountOutcome.FAILED,
                    failureReason = "Missing API Key",
                    errorMessage = "Set your RCHUB API Key in OTP & API first"
                )
            }
            return
        }
        if (range.isBlank()) {
            updateTab(tabId) {
                it.copy(
                    accountOutcome = WebAccountOutcome.FAILED,
                    failureReason = "Range is empty",
                    errorMessage = "Enter a Range on Home or pick from Live Ranges"
                )
            }
            return
        }

        cancelPollingJobs(tabId)
        updateTab(tabId) {
            it.copy(
                accountOutcome = WebAccountOutcome.IN_PROGRESS,
                failureReason = null,
                isRequestingNumber = true,
                isIdentifySearchSubmitted = false,
                isPollingOtp = false,
                pollElapsedSeconds = 0,
                receivedOtp = null,
                errorMessage = null,
                statusMessage = "Requesting number..."
            )
        }

        viewModelScope.launch {
            when (val res = apiRepo.requestNumber(state.baseUrl, state.apiKey, range)) {
                is RcHubResult.Success -> {
                    val numberData = res.data
                    val phoneValue = numberData.fullNumber.ifBlank { "+${numberData.noPlusNumber}" }
                    val currentTab = _uiState.value.webTabs.firstOrNull { it.tabId == tabId } ?: return@launch
                    if (currentTab.accountOutcome != WebAccountOutcome.IN_PROGRESS) return@launch
                    val isStillIdentify = currentTab.isIdentifyStage

                    updateTab(tabId) {
                        it.copy(
                            isRequestingNumber = false,
                            allocatedNumber = numberData,
                            errorMessage = null,
                            statusMessage = "Processing..."
                        )
                    }
                    val queryNum = numberData.noPlusNumber.ifBlank { numberData.fullNumber }
                    if (!isStillIdentify) {
                        connectCountryProxyAndSubmitPhone(
                            tabId = tabId,
                            phoneValue = phoneValue,
                            queryNum = queryNum,
                            startOtpPolling = true
                        )
                    } else if (phoneValue.isNotBlank()) {
                        _webCommands.tryEmit(WebViewCommand.FillPhone(tabId, phoneValue, copyToClipboard = false))
                    }
                }
                is RcHubResult.OutOfStock -> {
                    updateTab(tabId) {
                        it.copy(
                            isRequestingNumber = false,
                            accountOutcome = WebAccountOutcome.FAILED,
                            failureReason = "Out of stock (4004) for $range",
                            errorMessage = "Out of stock (4004) for range $range.",
                            statusMessage = "Failed"
                        )
                    }
                }
                is RcHubResult.Error -> {
                    updateTab(tabId) {
                        it.copy(
                            isRequestingNumber = false,
                            accountOutcome = WebAccountOutcome.FAILED,
                            failureReason = res.message,
                            errorMessage = res.message,
                            statusMessage = "Failed"
                        )
                    }
                }
                is RcHubResult.Waiting -> {
                    if (waitingAttempt < 24) {
                        updateTab(tabId) {
                            it.copy(isRequestingNumber = true, statusMessage = "${res.message} (retrying...)")
                        }
                        delay((1200L + waitingAttempt * 100L).coerceAtMost(2000L))
                        val stillValid = _uiState.value.webTabs.any {
                            it.tabId == tabId && it.accountOutcome == WebAccountOutcome.IN_PROGRESS && it.allocatedNumber == null
                        }
                        if (stillValid) {
                            requestNumberForTab(tabId, isInvalidRetry, bypassTripleCheck, waitingAttempt + 1)
                        }
                    } else {
                        onWebAccountFailed(tabId, res.message)
                    }
                }
            }
        }
    }

    fun startOtpPollingForTab(tabId: Int, number: String) {
        cancelPollingJobs(tabId)
        val baseUrl = _uiState.value.baseUrl
        val apiKey = _uiState.value.apiKey

        updateTab(tabId) {
            it.copy(
                isPollingOtp = true,
                pollElapsedSeconds = 0,
                errorMessage = null,
                statusMessage = if (it.accountOutcome == WebAccountOutcome.SUCCESS) it.statusMessage else "Waiting for OTP ($number)..."
            )
        }

        timerJobs[tabId] = viewModelScope.launch {
            var sec = 0
            while (isActive && sec < 300) {
                delay(1000L)
                sec++
                updateTab(tabId) { it.copy(pollElapsedSeconds = sec) }
            }
        }

        pollingJobs[tabId] = viewModelScope.launch {
            val deadline = System.currentTimeMillis() + 300_000L
            while (isActive && System.currentTimeMillis() < deadline) {
                when (val res = apiRepo.pollOtp(baseUrl, apiKey, number, waitSeconds = 25)) {
                    is RcHubResult.Success -> {
                        cancelPollingJobs(tabId)
                        val cleanOtp = res.data.otp.trim()
                        val displayNum = res.data.number.ifBlank { "+${number.removePrefix("+")}" }
                        var updatedCreatedList: List<CreatedAccountRecord>? = null
                        var updatedSavedHistoryList: List<CreatedAccountRecord>? = null
                        _uiState.update { state ->
                            val updatedTabs = state.webTabs.map {
                                if (it.tabId == tabId) {
                                    it.copy(
                                        isPollingOtp = false,
                                        receivedOtp = res.data,
                                        statusMessage = if (it.accountOutcome == WebAccountOutcome.SUCCESS) {
                                            it.statusMessage
                                        } else {
                                            "OTP received! Submitting..."
                                        },
                                        errorMessage = null
                                    )
                                } else {
                                    it
                                }
                            }
                            val targetDigits = displayNum.filter { it.isDigit() }
                            val updatedCreated = state.createdAccounts.map { rec ->
                                val recDigits = rec.number.filter { it.isDigit() }
                                val matches = rec.tabId == tabId || (targetDigits.isNotBlank() && recDigits == targetDigits)
                                if (matches) {
                                    rec.copy(otp = cleanOtp, isWaitingOtp = false)
                                } else {
                                    rec
                                }
                            }
                            if (updatedCreated != state.createdAccounts) {
                                updatedCreatedList = updatedCreated
                            }
                            val updatedSaved = state.savedHistory.map { rec ->
                                val recDigits = rec.number.filter { it.isDigit() }
                                val matches = rec.tabId == tabId || (targetDigits.isNotBlank() && recDigits == targetDigits)
                                if (matches) {
                                    rec.copy(otp = cleanOtp, isWaitingOtp = false)
                                } else {
                                    rec
                                }
                            }
                            if (updatedSaved != state.savedHistory) {
                                updatedSavedHistoryList = updatedSaved
                            }
                            state.copy(
                                webTabs = updatedTabs,
                                createdAccounts = updatedCreated,
                                savedHistory = updatedSaved
                            )
                        }
                        updatedCreatedList?.let { list ->
                            viewModelScope.launch {
                                prefsRepo.saveCreatedAccountsJson(encodeCreatedAccounts(list))
                            }
                        }
                        updatedSavedHistoryList?.let { list ->
                            viewModelScope.launch {
                                prefsRepo.saveSavedHistoryJson(encodeCreatedAccounts(list))
                            }
                        }
                        if (cleanOtp.isNotBlank()) {
                            val delivery = com.example.core.OtpRealtimeCoordinator.deliverOtpAlert(
                                context = getApplication(),
                                number = displayNum,
                                otp = cleanOtp,
                                service = res.data.service,
                                autoCopyEnabled = _uiState.value.autoCopyOtp,
                                forceNotifyEvenIfDuplicate = false,
                                showSystemNotification = false
                            )
                            if (delivery.copiedNow) {
                                _uiState.update {
                                    it.copy(snackbarMessage = "OTP Auto-Copied: $cleanOtp ($displayNum)")
                                }
                            }
                            _webCommands.tryEmit(WebViewCommand.FillOtp(tabId, cleanOtp))
                        }
                        refreshBalance(silent = true)
                        loadOtpHistory(silent = true)
                        return@launch
                    }
                    is RcHubResult.Waiting -> {
                        // Continue polling until deadline
                        delay(800L)
                    }
                    is RcHubResult.Error -> {
                        cancelPollingJobs(tabId)
                        finishOtpPollingWithoutCode(tabId, number, res.message)
                        return@launch
                    }
                    is RcHubResult.OutOfStock -> {
                        cancelPollingJobs(tabId)
                        finishOtpPollingWithoutCode(tabId, number, res.message)
                        return@launch
                    }
                }
            }
            cancelPollingJobs(tabId)
            finishOtpPollingWithoutCode(tabId, number, "OTP timed out (5 min)")
        }
    }

    private fun finishOtpPollingWithoutCode(tabId: Int, number: String, failMsg: String) {
        var updatedCreatedList: List<CreatedAccountRecord>? = null
        var updatedSavedHistoryList: List<CreatedAccountRecord>? = null
        _uiState.update { state ->
            val updatedTabs = state.webTabs.map {
                if (it.tabId == tabId) {
                    if (it.receivedOtp == null && it.accountOutcome == WebAccountOutcome.IN_PROGRESS) {
                        it.copy(
                            isPollingOtp = false,
                            accountOutcome = WebAccountOutcome.FAILED,
                            failureReason = failMsg,
                            errorMessage = failMsg,
                            statusMessage = "Failed"
                        )
                    } else {
                        it.copy(isPollingOtp = false)
                    }
                } else {
                    it
                }
            }
            val targetDigits = number.filter { it.isDigit() }
            val updatedCreated = state.createdAccounts.map { rec ->
                val recDigits = rec.number.filter { it.isDigit() }
                val matches = rec.tabId == tabId || (targetDigits.isNotBlank() && recDigits == targetDigits)
                if (matches && rec.otp.isBlank()) {
                    rec.copy(isWaitingOtp = false)
                } else {
                    rec
                }
            }
            if (updatedCreated != state.createdAccounts) {
                updatedCreatedList = updatedCreated
            }
            val updatedSaved = state.savedHistory.map { rec ->
                val recDigits = rec.number.filter { it.isDigit() }
                val matches = rec.tabId == tabId || (targetDigits.isNotBlank() && recDigits == targetDigits)
                if (matches && rec.otp.isBlank()) {
                    rec.copy(isWaitingOtp = false)
                } else {
                    rec
                }
            }
            if (updatedSaved != state.savedHistory) {
                updatedSavedHistoryList = updatedSaved
            }
            state.copy(webTabs = updatedTabs, createdAccounts = updatedCreated, savedHistory = updatedSaved)
        }
        updatedCreatedList?.let { list ->
            viewModelScope.launch {
                prefsRepo.saveCreatedAccountsJson(encodeCreatedAccounts(list))
            }
        }
        updatedSavedHistoryList?.let { list ->
            viewModelScope.launch {
                prefsRepo.saveSavedHistoryJson(encodeCreatedAccounts(list))
            }
        }
    }

    fun stopOtpPollingForTab(tabId: Int) {
        cancelPollingJobs(tabId)
        updateTab(tabId) {
            it.copy(isPollingOtp = false, statusMessage = "OTP polling paused")
        }
    }

    private fun cancelPollingJobs(tabId: Int) {
        pollingJobs.remove(tabId)?.cancel()
        timerJobs.remove(tabId)?.cancel()
        checkerLaunchJobs.remove(tabId)?.cancel()
    }

    private fun updateTab(tabId: Int, transform: (WebTabSession) -> WebTabSession) {
        _uiState.update { state ->
            state.copy(
                webTabs = state.webTabs.map { if (it.tabId == tabId) transform(it) else it }
            )
        }
    }

    fun checkApiHealth() {
        val baseUrl = _uiState.value.baseUrl
        _uiState.update { it.copy(isCheckingHealth = true, healthError = null) }
        viewModelScope.launch {
            when (val res = apiRepo.checkHealth(baseUrl)) {
                is RcHubResult.Success -> {
                    _uiState.update {
                        it.copy(
                            isCheckingHealth = false,
                            apiHealth = res.data,
                            healthError = null,
                            setupErrorMessage = null
                        )
                    }
                }
                is RcHubResult.Error -> {
                    _uiState.update {
                        it.copy(isCheckingHealth = false, apiHealth = null, healthError = res.message)
                    }
                }
                else -> _uiState.update { it.copy(isCheckingHealth = false) }
            }
        }
    }

    fun refreshBalance(silent: Boolean = false) {
        val state = _uiState.value
        if (state.apiKey.isBlank()) return
        if (!silent) {
            _uiState.update { it.copy(isLoadingBalance = true, balanceError = null) }
        }
        viewModelScope.launch {
            when (val res = apiRepo.fetchBalance(state.baseUrl, state.apiKey)) {
                is RcHubResult.Success -> {
                    _uiState.update {
                        it.copy(
                            isLoadingBalance = false,
                            balance = res.data,
                            balanceError = null,
                            setupErrorMessage = null
                        )
                    }
                }
                is RcHubResult.Error -> {
                    _uiState.update {
                        it.copy(
                            isLoadingBalance = false,
                            balanceError = if (silent && it.balance != null) it.balanceError else res.message
                        )
                    }
                }
                else -> if (!silent) _uiState.update { it.copy(isLoadingBalance = false) }
            }
        }
    }

    fun selectRangesSubTab(tab: RangesSubTab) {
        _uiState.update { it.copy(selectedRangesTab = tab) }
        loadRangesForCurrentSubTab()
    }

    fun loadRangesForCurrentSubTab(silent: Boolean = false) {
        when (_uiState.value.selectedRangesTab) {
            RangesSubTab.LIVE_FB -> loadLiveRanges(silent)
            RangesSubTab.ALL_RANGES -> loadAllRanges(silent)
            RangesSubTab.SERVICES -> loadLiveServices(silent)
            RangesSubTab.LIVE_FEED -> loadLiveFeed(silent)
        }
    }

    fun loadLiveRanges(silent: Boolean = false) {
        val state = _uiState.value
        if (state.apiKey.isBlank()) return
        if (!silent) {
            _uiState.update { it.copy(isLoadingRanges = true, rangesError = null) }
        }
        viewModelScope.launch {
            when (val res = apiRepo.fetchLiveRanges(state.baseUrl, state.apiKey)) {
                is RcHubResult.Success -> {
                    _uiState.update { current ->
                        val top = res.data.firstOrNull()?.range.orEmpty()
                        val newRange = if (current.inputRange.isBlank() && top.isNotBlank()) {
                            top
                        } else current.inputRange
                        if (current.inputRange.isBlank() && top.isNotBlank()) {
                            viewModelScope.launch { prefsRepo.saveInputRange(top) }
                        }
                        current.copy(
                            isLoadingRanges = false,
                            liveRanges = res.data,
                            rangesError = null,
                            inputRange = newRange
                        )
                    }
                }
                is RcHubResult.Error -> {
                    _uiState.update {
                        it.copy(
                            isLoadingRanges = false,
                            rangesError = if (silent && it.liveRanges.isNotEmpty()) it.rangesError else res.message
                        )
                    }
                }
                else -> if (!silent) _uiState.update { it.copy(isLoadingRanges = false) }
            }
        }
    }

    fun loadAllRanges(silent: Boolean = false) {
        val state = _uiState.value
        if (state.apiKey.isBlank()) return
        if (!silent) {
            _uiState.update { it.copy(isLoadingRanges = true, rangesError = null) }
        }
        viewModelScope.launch {
            when (val res = apiRepo.fetchRangeList(state.baseUrl, state.apiKey)) {
                is RcHubResult.Success -> {
                    _uiState.update {
                        it.copy(isLoadingRanges = false, allRanges = res.data, rangesError = null)
                    }
                }
                is RcHubResult.Error -> {
                    _uiState.update {
                        it.copy(
                            isLoadingRanges = false,
                            rangesError = if (silent && it.allRanges.isNotEmpty()) it.rangesError else res.message
                        )
                    }
                }
                else -> if (!silent) _uiState.update { it.copy(isLoadingRanges = false) }
            }
        }
    }

    fun loadLiveServices(silent: Boolean = false) {
        val state = _uiState.value
        if (state.apiKey.isBlank()) return
        if (!silent) {
            _uiState.update { it.copy(isLoadingRanges = true, rangesError = null) }
        }
        viewModelScope.launch {
            when (val res = apiRepo.fetchLiveServices(state.baseUrl, state.apiKey)) {
                is RcHubResult.Success -> {
                    _uiState.update {
                        it.copy(isLoadingRanges = false, liveServices = res.data, rangesError = null)
                    }
                }
                is RcHubResult.Error -> {
                    _uiState.update {
                        it.copy(
                            isLoadingRanges = false,
                            rangesError = if (silent && it.liveServices.isNotEmpty()) it.rangesError else res.message
                        )
                    }
                }
                else -> if (!silent) _uiState.update { it.copy(isLoadingRanges = false) }
            }
        }
    }

    fun loadLiveFeed(silent: Boolean = false) {
        val state = _uiState.value
        if (state.apiKey.isBlank()) return
        if (!silent) {
            _uiState.update { it.copy(isLoadingRanges = true, rangesError = null) }
        }
        viewModelScope.launch {
            when (val res = apiRepo.fetchLiveFeed(state.baseUrl, state.apiKey)) {
                is RcHubResult.Success -> {
                    _uiState.update {
                        it.copy(isLoadingRanges = false, liveFeed = res.data, rangesError = null)
                    }
                }
                is RcHubResult.Error -> {
                    _uiState.update {
                        it.copy(
                            isLoadingRanges = false,
                            rangesError = if (silent && it.liveFeed.isNotEmpty()) it.rangesError else res.message
                        )
                    }
                }
                else -> if (!silent) _uiState.update { it.copy(isLoadingRanges = false) }
            }
        }
    }

    fun loadOtpHistory(silent: Boolean = false) {
        val state = _uiState.value
        if (state.apiKey.isBlank()) return
        if (!isFetchingOtpHistory.compareAndSet(false, true)) {
            return
        }
        if (!silent) {
            _uiState.update { it.copy(isLoadingHistory = true, historyError = null) }
        }
        viewModelScope.launch {
            try {
                when (val res = apiRepo.fetchOtpHistory(state.baseUrl, state.apiKey)) {
                    is RcHubResult.Success -> {
                        val validItems = res.data.filter { it.otp.isNotBlank() && it.number.isNotBlank() }
                        val itemByDigits = validItems
                            .asReversed()
                            .associateBy { it.number.filter { ch -> ch.isDigit() } }

                        val newlyMatchedItems = mutableListOf<com.example.data.model.OtpHistoryItem>()
                        val tabsToFillOtp = mutableListOf<Pair<Int, String>>()
                        var updatedCreatedToSave: List<CreatedAccountRecord>? = null
                        var updatedHistoryToSave: List<CreatedAccountRecord>? = null

                        _uiState.update { current ->
                            val updatedTabs = current.webTabs.map { tab ->
                                val tabDigits = if (!tab.isCheckingTripleNumbers) {
                                    tab.allocatedNumber
                                        ?.let { it.noPlusNumber.ifBlank { it.fullNumber } }
                                        ?.filter { it.isDigit() }
                                        .orEmpty()
                                } else ""
                                val hitItem = if (tabDigits.isNotBlank()) itemByDigits[tabDigits] else null
                                if (tab.receivedOtp == null && hitItem != null) {
                                    newlyMatchedItems.add(hitItem)
                                    tabsToFillOtp.add(tab.tabId to hitItem.otp.trim())
                                    tab.copy(
                                        isPollingOtp = false,
                                        receivedOtp = com.example.data.model.OtpData(
                                            number = hitItem.number,
                                            otp = hitItem.otp.trim(),
                                            message = hitItem.message,
                                            service = hitItem.service,
                                            time = hitItem.time
                                        ),
                                        statusMessage = if (tab.accountOutcome == WebAccountOutcome.SUCCESS) {
                                            tab.statusMessage
                                        } else {
                                            "OTP received! Submitting..."
                                        },
                                        errorMessage = null
                                    )
                                } else {
                                    tab
                                }
                            }

                            val updatedCreated = current.createdAccounts.map { rec ->
                                val digits = rec.number.filter { it.isDigit() }
                                val hitItem = itemByDigits[digits]
                                if (rec.otp.isBlank() && hitItem != null) {
                                    newlyMatchedItems.add(hitItem)
                                    rec.copy(otp = hitItem.otp.trim(), isWaitingOtp = false)
                                } else {
                                    rec
                                }
                            }
                            if (updatedCreated != current.createdAccounts) {
                                updatedCreatedToSave = updatedCreated
                            }

                            val updatedSaved = current.savedHistory.map { rec ->
                                val digits = rec.number.filter { it.isDigit() }
                                val hitItem = itemByDigits[digits]
                                if (rec.otp.isBlank() && hitItem != null) {
                                    newlyMatchedItems.add(hitItem)
                                    rec.copy(otp = hitItem.otp.trim(), isWaitingOtp = false)
                                } else {
                                    rec
                                }
                            }
                            if (updatedSaved != current.savedHistory) {
                                updatedHistoryToSave = updatedSaved
                            }

                            current.copy(
                                isLoadingHistory = false,
                                otpHistory = res.data,
                                historyError = null,
                                webTabs = updatedTabs,
                                createdAccounts = updatedCreated,
                                savedHistory = updatedSaved
                            )
                        }

                        tabsToFillOtp.forEach { (tabId, otp) ->
                            cancelPollingJobs(tabId)
                            _webCommands.tryEmit(WebViewCommand.FillOtp(tabId, otp))
                        }

                        updatedCreatedToSave?.let { list ->
                            prefsRepo.saveCreatedAccountsJson(encodeCreatedAccounts(list))
                        }
                        updatedHistoryToSave?.let { list ->
                            prefsRepo.saveSavedHistoryJson(encodeCreatedAccounts(list))
                        }

                        val allHistoryKeys = validItems.map {
                            com.example.core.OtpRealtimeCoordinator.buildHistoryItemKey(it)
                        }
                        if (!com.example.core.OtpRealtimeCoordinator.hasHistoryBaseline) {
                            com.example.core.OtpRealtimeCoordinator.hasHistoryBaseline = true
                        }
                        com.example.core.OtpRealtimeCoordinator.markHistorySeen(allHistoryKeys)

                        // Auto-copy ONLY for OTPs matching finalized/chosen numbers (no random OTP copy or notifications)
                        val itemsToAlert = newlyMatchedItems
                            .distinctBy { "${it.number.filter { ch -> ch.isDigit() }}_${it.otp.trim()}" }

                        var latestSnackbar: String? = null
                        val autoCopyOn = _uiState.value.autoCopyOtp
                        itemsToAlert.forEach { item ->
                            val cleanOtp = item.otp.trim()
                            val displayNum = "+${item.number.removePrefix("+")}"
                            val delivery = com.example.core.OtpRealtimeCoordinator.deliverOtpAlert(
                                context = getApplication(),
                                number = displayNum,
                                otp = cleanOtp,
                                service = item.service,
                                autoCopyEnabled = autoCopyOn,
                                forceNotifyEvenIfDuplicate = false,
                                showSystemNotification = false
                            )
                            if (delivery.copiedNow) {
                                latestSnackbar = "OTP Auto-Copied: $cleanOtp ($displayNum)"
                            }
                        }
                        latestSnackbar?.let { msg ->
                            _uiState.update { it.copy(snackbarMessage = msg) }
                        }
                    }
                    is RcHubResult.Error -> {
                        _uiState.update {
                            it.copy(
                                isLoadingHistory = false,
                                historyError = if (silent && it.otpHistory.isNotEmpty()) it.historyError else res.message
                            )
                        }
                    }
                    else -> if (!silent) _uiState.update { it.copy(isLoadingHistory = false) }
                }
            } finally {
                isFetchingOtpHistory.set(false)
            }
        }
    }

    fun toggleProxyEnabled(enabled: Boolean) {
        if (enabled && !_uiState.value.hasValidProxyConfigured) {
            navigateTo(AppDestination.PROFILE)
            showSnackbar("Set proxy in Profile first")
            return
        }
        _uiState.update { it.copy(proxyEnabled = enabled) }
        viewModelScope.launch {
            prefsRepo.saveProxyEnabled(enabled)
            if (enabled) {
                val ep = _uiState.value.configuredProxyPool.firstOrNull() ?: _uiState.value.configuredProxyEndpoint
                if (ep != null && ep.isValid) {
                    com.example.network.InAppProxyManager.preWarm(ep)
                }
            } else {
                com.example.network.InAppProxyManager.deactivateAll()
                _uiState.update { state ->
                    state.copy(
                        webTabs = state.webTabs.map {
                            it.copy(isProxyConnecting = false, isProxyActive = false, activeProxyLabel = null)
                        }
                    )
                }
            }
        }
    }

    fun saveSingleLineProxy(
        enabled: Boolean,
        protocol: com.example.network.ProxyProtocol,
        rawInput: String
    ) {
        val cleanedRaw = rawInput.trim()
        val parsedPool = com.example.network.ProxyParser.parsePool(cleanedRaw, protocol)
        val first = parsedPool.firstOrNull()
        if (cleanedRaw.isNotBlank() && first == null) {
            _uiState.update {
                it.copy(
                    proxyTestResult = "Format invalid. Use ip:port:user:pass or socks5://...",
                    proxyTestSuccess = false
                )
            }
            return
        }

        val finalProtocol = first?.type ?: protocol
        val finalHost = first?.host.orEmpty()
        val finalPort = first?.port ?: 0
        val finalUser = first?.username.orEmpty()
        val finalPass = first?.password.orEmpty()
        val finalPoolText = if (parsedPool.size > 1) cleanedRaw else ""
        val finalEnabled = enabled && parsedPool.isNotEmpty()

        _uiState.update {
            it.copy(
                proxyEnabled = finalEnabled,
                proxyProtocol = finalProtocol,
                proxyHost = finalHost,
                proxyPort = finalPort,
                proxyUsername = finalUser,
                proxyPassword = finalPass,
                proxyPoolText = finalPoolText,
                proxyRawInput = cleanedRaw,
                proxyTestResult = null,
                proxyTestSuccess = null,
                snackbarMessage = if (parsedPool.isNotEmpty()) {
                    if (finalEnabled) "Proxy saved & Auto ON" else "Proxy saved (Auto OFF)"
                } else {
                    "Proxy cleared"
                }
            )
        }
        viewModelScope.launch {
            prefsRepo.saveProxyConfig(
                enabled = finalEnabled,
                protocol = finalProtocol.name,
                host = finalHost,
                port = finalPort,
                username = finalUser,
                password = finalPass,
                poolText = finalPoolText,
                rawInput = cleanedRaw
            )
            if (finalEnabled && first != null) {
                com.example.network.InAppProxyManager.preWarm(first)
            } else if (!finalEnabled) {
                com.example.network.InAppProxyManager.deactivateAll()
                _uiState.update { state ->
                    state.copy(
                        webTabs = state.webTabs.map {
                            it.copy(isProxyConnecting = false, isProxyActive = false, activeProxyLabel = null)
                        }
                    )
                }
            }
        }
    }

    fun clearProxySettings() {
        saveSingleLineProxy(
            enabled = false,
            protocol = com.example.network.ProxyProtocol.HTTP,
            rawInput = ""
        )
    }

    fun testSingleLineProxy(
        protocol: com.example.network.ProxyProtocol,
        rawInput: String
    ) {
        val parsed = com.example.network.ProxyParser.parsePool(rawInput.trim(), protocol)
        val target = parsed.firstOrNull()
        if (target == null) {
            _uiState.update {
                it.copy(
                    isTestingProxy = false,
                    proxyTestResult = "Paste a valid proxy line (e.g. ip:port:user:pass)",
                    proxyTestSuccess = false
                )
            }
            return
        }
        _uiState.update {
            it.copy(
                isTestingProxy = true,
                proxyTestResult = "Testing ${target.shortLabel()}...",
                proxyTestSuccess = null
            )
        }
        viewModelScope.launch {
            val res = com.example.network.InAppProxyManager.testProxyConnection(target)
            _uiState.update {
                it.copy(
                    isTestingProxy = false,
                    proxyTestResult = res.getOrElse { err -> err.message ?: "Connection failed" },
                    proxyTestSuccess = res.isSuccess
                )
            }
        }
    }

    fun toggleNumberCheckProxy(enabled: Boolean) {
        _uiState.update { state ->
            val updatedTabs = if (!enabled) {
                state.webTabs.map { tab ->
                    tab.copy(
                        numberCheckers = tab.numberCheckers.map { checker ->
                            checker.copy(
                                isProxyConnecting = false,
                                isProxyActive = false,
                                activeProxyLabel = null
                            )
                        }
                    )
                }
            } else {
                state.webTabs
            }
            state.copy(
                numberCheckProxyEnabled = enabled,
                webTabs = updatedTabs,
                snackbarMessage = if (enabled) {
                    "Number Check Proxy: ON"
                } else {
                    "Number Check Proxy: OFF"
                }
            )
        }
        viewModelScope.launch {
            prefsRepo.saveNumberCheckProxyEnabled(enabled)
            if (!enabled) {
                _uiState.value.allNumberCheckers.forEach { checker ->
                    com.example.network.InAppProxyManager.deactivateForTab(checker.checkerId)
                }
            }
        }
    }

    fun toggleAutoCopyOtp(enabled: Boolean) {
        _uiState.update {
            it.copy(
                autoCopyOtp = enabled,
                snackbarMessage = if (enabled) "Auto-Copy OTP: ON" else "Auto-Copy OTP: OFF"
            )
        }
        viewModelScope.launch {
            prefsRepo.saveAutoCopyOtp(enabled)
        }
    }

    fun toggleAutoRefresh(enabled: Boolean) {
        _uiState.update {
            it.copy(
                autoRefreshEnabled = enabled,
                snackbarMessage = if (enabled) "Auto-Refresh: ON" else "Auto-Refresh: OFF"
            )
        }
        viewModelScope.launch {
            prefsRepo.saveAutoRefreshEnabled(enabled)
        }
    }

    fun clearAllBrowserCaches() {
        clearAllBrowserProfilesData()
        showSnackbar("All 5 session profiles cleared")
    }

    private fun connectCountryProxyAndSubmitPhone(
        tabId: Int,
        phoneValue: String,
        queryNum: String,
        startOtpPolling: Boolean,
        checkerIdsToCleanup: List<Int> = emptyList(),
        pendingLoadUrlAfterProxy: String? = null
    ) {
        val state = _uiState.value
        val tab = state.webTabs.firstOrNull { it.tabId == tabId } ?: return
        val numberCountry = com.example.core.CountryPhoneMatcher.resolveCountry(
            allocatedNumber = tab.allocatedNumber,
            phoneFallback = phoneValue
        ) ?: com.example.core.CountryPhoneMatcher.countryFromPhone(state.inputRange)
        val shouldUseProxy = state.proxyEnabled && state.hasValidProxyConfigured

        if (!shouldUseProxy) {
            checkerIdsToCleanup.forEach { cid -> deactivateProxyOnly(cid) }
            updateTab(tabId) {
                it.copy(isWaitingPhoneDelay = false, phoneDelaySecondsLeft = 0)
            }
            if (!pendingLoadUrlAfterProxy.isNullOrBlank()) {
                _webCommands.tryEmit(WebViewCommand.LoadUrl(tabId, pendingLoadUrlAfterProxy))
            }
            if (phoneValue.isNotBlank()) {
                _webCommands.tryEmit(
                    WebViewCommand.FillPhone(
                        tabId = tabId,
                        phone = phoneValue,
                        copyToClipboard = false,
                        waitForProxy = false
                    )
                )
            }
            if (startOtpPolling && queryNum.isNotBlank() && pollingJobs[tabId]?.isActive != true) {
                startOtpPollingForTab(tabId, queryNum)
            }
            return
        }

        val initialCountryTag = numberCountry?.code?.trim()?.uppercase(Locale.US).orEmpty()
        val countryLabel = numberCountry?.let { "${it.name} (${it.code})" }
        // Hold final number until country-matched Proxy turns ON + 5 seconds have elapsed
        updateTab(tabId) {
            it.copy(
                isProxyConnecting = true,
                isProxyActive = false,
                isWaitingPhoneDelay = true,
                phoneDelaySecondsLeft = 0,
                exitCountry = countryLabel ?: it.exitCountry,
                statusMessage = if (initialCountryTag.isNotBlank()) {
                    "Fresh number ($initialCountryTag) • Connecting $initialCountryTag proxy..."
                } else {
                    "Fresh number ready • Turning proxy ON..."
                }
            )
        }

        viewModelScope.launch {
            checkerIdsToCleanup.forEach { cid ->
                com.example.network.InAppProxyManager.deactivateForTab(cid)
            }
            val latestState = _uiState.value
            val latestTab = latestState.webTabs.firstOrNull { it.tabId == tabId } ?: return@launch
            if (latestTab.accountOutcome != WebAccountOutcome.IN_PROGRESS) {
                com.example.network.InAppProxyManager.deactivateForTab(tabId)
                return@launch
            }

            val resolvedCountry = com.example.core.CountryPhoneMatcher.resolveCountry(
                allocatedNumber = latestTab.allocatedNumber,
                phoneFallback = phoneValue
            ) ?: numberCountry
            val resolvedCode = resolvedCountry?.code?.trim()?.uppercase(Locale.US).orEmpty()
            val resolvedLabel = resolvedCountry?.let { "${it.name} (${it.code})" } ?: countryLabel

            // 1. Connect the country-matched Proxy ON immediately (reuse sticky IP only if already verified for the same country)
            val existingSticky = if (com.example.network.InAppProxyManager.isTabProxyActiveForCountry(tabId, resolvedCode.ifBlank { null })) {
                com.example.network.InAppProxyManager.pinExistingTabIfActive(tabId, durationMs = 30_000L)
            } else {
                null
            }

            val activatedEndpoint: com.example.network.ProxyEndpoint? = if (existingSticky != null) {
                existingSticky
            } else {
                val countryTag = resolvedCode.lowercase(Locale.US).ifBlank { "xx" }
                val primary = latestState.configuredProxyEndpoint ?: com.example.network.ProxyEndpoint()
                val resolved = com.example.network.InAppProxyManager.resolveEndpointForCountry(
                    ipSlotIndex = com.example.network.InAppProxyManager.globalIpSlotForMain(latestTab.browserSlot) + latestTab.invalidNumberRetries,
                    browserKey = "m${latestTab.browserSlot}_${countryTag}_t${tabId}_r${latestTab.invalidNumberRetries}",
                    sessionSeed = latestTab.deviceProfile.fingerprintSeed,
                    primary = primary,
                    pool = latestState.configuredProxyPool,
                    rotationEpoch = latestState.deviceRotationEpoch,
                    targetCountry = resolvedCode.ifBlank { null }
                )
                if (resolved == null || !resolved.isValid) {
                    com.example.network.InAppProxyManager.deactivateForTab(tabId)
                    updateTab(tabId) {
                        it.copy(
                            isProxyConnecting = false,
                            isProxyActive = false,
                            isWaitingPhoneDelay = false,
                            phoneDelaySecondsLeft = 0,
                            statusMessage = "Processing..."
                        )
                    }
                    if (!pendingLoadUrlAfterProxy.isNullOrBlank()) {
                        _webCommands.tryEmit(WebViewCommand.LoadUrl(tabId, pendingLoadUrlAfterProxy))
                    }
                    if (phoneValue.isNotBlank()) {
                        _webCommands.tryEmit(
                            WebViewCommand.FillPhone(
                                tabId = tabId,
                                phone = phoneValue,
                                copyToClipboard = false,
                                waitForProxy = false
                            )
                        )
                    }
                    _webCommands.tryEmit(
                        WebViewCommand.ProceedPhoneSubmit(
                            tabId = tabId,
                            timezone = resolvedCountry?.timezone,
                            tzOffsetMinutes = resolvedCountry?.tzOffsetMinutes
                        )
                    )
                    if (startOtpPolling && queryNum.isNotBlank() && pollingJobs[tabId]?.isActive != true) {
                        startOtpPollingForTab(tabId, queryNum)
                    }
                    return@launch
                }

                val res = com.example.network.InAppProxyManager.pinTabForSignUp(
                    tabId = tabId,
                    endpoint = resolved,
                    userAgent = latestTab.deviceProfile.userAgent,
                    countryCode = resolvedCode.ifBlank { null },
                    durationMs = 30_000L
                )
                if (!isBrowserSessionStillActive(tabId, isChecker = false)) {
                    com.example.network.InAppProxyManager.deactivateForTab(tabId)
                    return@launch
                }
                if (!res.success) {
                    updateTab(tabId) {
                        it.copy(
                            isProxyConnecting = false,
                            isProxyActive = false,
                            isWaitingPhoneDelay = false,
                            phoneDelaySecondsLeft = 0,
                            activeProxyLabel = null
                        )
                    }
                    onWebAccountFailed(tabId, "Proxy error: ${res.errorMessage ?: "Connection failed"}")
                    return@launch
                }
                resolved
            }

            if (activatedEndpoint == null) {
                com.example.network.InAppProxyManager.deactivateForTab(tabId)
                return@launch
            }

            val activeProxyCc = com.example.network.InAppProxyManager.getActiveTabCountry(tabId)
                ?.trim()
                ?.uppercase(Locale.US)
                .orEmpty()
                .ifBlank { resolvedCode }
            val proxyOnPrefix = if (activeProxyCc.isNotBlank()) "Proxy ON ($activeProxyCc)" else "Proxy ON"

            // Country Proxy is now ON -> start exit IP lookup & load deferred reg URL if needed, then wait 5s before entering number
            updateTab(tabId) {
                it.copy(
                    isProxyConnecting = false,
                    isProxyActive = true,
                    isWaitingPhoneDelay = true,
                    phoneDelaySecondsLeft = 5,
                    activeProxyLabel = activatedEndpoint.shortLabel(),
                    exitCountry = resolvedLabel ?: it.exitCountry,
                    statusMessage = "$proxyOnPrefix • Entering final number in 5s..."
                )
            }
            if (!pendingLoadUrlAfterProxy.isNullOrBlank()) {
                _webCommands.tryEmit(WebViewCommand.LoadUrl(tabId, pendingLoadUrlAfterProxy))
            }
            if (existingSticky == null || latestTab.exitIp.isNullOrBlank()) {
                launchExitIpCountryLookup(
                    id = tabId,
                    endpoint = activatedEndpoint,
                    isChecker = false,
                    forceRefresh = existingSticky == null
                )
            }

            for (sec in 5 downTo 1) {
                if (!isBrowserSessionStillActive(tabId, isChecker = false)) {
                    com.example.network.InAppProxyManager.deactivateForTab(tabId)
                    return@launch
                }
                updateTab(tabId) {
                    it.copy(
                        phoneDelaySecondsLeft = sec,
                        statusMessage = "$proxyOnPrefix • Entering final number in ${sec}s..."
                    )
                }
                delay(1000L)
            }

            if (!isBrowserSessionStillActive(tabId, isChecker = false)) {
                com.example.network.InAppProxyManager.deactivateForTab(tabId)
                return@launch
            }

            com.example.network.InAppProxyManager.pinExistingTabIfActive(tabId, durationMs = 25_000L)
            updateTab(tabId) {
                it.copy(
                    isWaitingPhoneDelay = false,
                    phoneDelaySecondsLeft = 0,
                    statusMessage = "Entering final number..."
                )
            }
            if (phoneValue.isNotBlank()) {
                _webCommands.tryEmit(
                    WebViewCommand.FillPhone(
                        tabId = tabId,
                        phone = phoneValue,
                        copyToClipboard = false,
                        waitForProxy = false
                    )
                )
            }
            _webCommands.tryEmit(
                WebViewCommand.ProceedPhoneSubmit(
                    tabId = tabId,
                    timezone = resolvedCountry?.timezone,
                    tzOffsetMinutes = resolvedCountry?.tzOffsetMinutes
                )
            )
            if (startOtpPolling && queryNum.isNotBlank() && pollingJobs[tabId]?.isActive != true) {
                startOtpPollingForTab(tabId, queryNum)
            }
        }
    }

    fun onBeforeTabSignUpClick(tabId: Int) {
        val state = _uiState.value
        val tab = state.webTabs.firstOrNull { it.tabId == tabId }
        if (tab != null && tab.accountOutcome != WebAccountOutcome.IN_PROGRESS) {
            deactivateProxyForTab(tabId)
            return
        }
        if (tab == null || !state.proxyEnabled) {
            _webCommands.tryEmit(WebViewCommand.ProceedSignUpClick(tabId))
            return
        }
        val phoneValue = tab.allocatedNumber?.let {
            it.fullNumber.ifBlank { "+${it.noPlusNumber}" }
        }.orEmpty()
        val numberCountry = com.example.core.CountryPhoneMatcher.resolveCountry(
            allocatedNumber = tab.allocatedNumber,
            phoneFallback = phoneValue
        ) ?: com.example.core.CountryPhoneMatcher.countryFromPhone(state.inputRange)

        // Preserve the EXACT same country proxy IP already connected when phone was filled (no mid-signup IP switch!)
        if (com.example.network.InAppProxyManager.isTabProxyActiveForCountry(tabId, numberCountry?.code)) {
            viewModelScope.launch {
                val sticky = com.example.network.InAppProxyManager.pinExistingTabIfActive(tabId, durationMs = 15_000L)
                if (sticky != null) {
                    updateTab(tabId) {
                        it.copy(
                            isProxyConnecting = false,
                            isProxyActive = true,
                            activeProxyLabel = sticky.shortLabel(),
                            exitCountry = numberCountry?.let { c -> "${c.name} (${c.code})" } ?: it.exitCountry
                        )
                    }
                }
                _webCommands.tryEmit(WebViewCommand.ProceedSignUpClick(tabId))
            }
            return
        }

        val countryTag = numberCountry?.code?.lowercase(Locale.US) ?: "xx"
        val primary = state.configuredProxyEndpoint ?: com.example.network.ProxyEndpoint()
        updateTab(tabId) {
            it.copy(
                isProxyConnecting = true,
                exitCountry = numberCountry?.let { c -> "${c.name} (${c.code})" } ?: it.exitCountry,
                statusMessage = "Connecting ${numberCountry?.code ?: ""} proxy...".trim()
            )
        }
        viewModelScope.launch {
            val endpoint = com.example.network.InAppProxyManager.resolveEndpointForCountry(
                ipSlotIndex = com.example.network.InAppProxyManager.globalIpSlotForMain(tab.browserSlot) + tab.invalidNumberRetries,
                browserKey = "m${tab.browserSlot}_${countryTag}_t${tabId}_r${tab.invalidNumberRetries}",
                sessionSeed = tab.deviceProfile.fingerprintSeed,
                primary = primary,
                pool = state.configuredProxyPool,
                rotationEpoch = state.deviceRotationEpoch,
                targetCountry = numberCountry?.code
            )
            if (endpoint == null || !endpoint.isValid) {
                updateTab(tabId) { it.copy(isProxyConnecting = false, statusMessage = "Processing...") }
                _webCommands.tryEmit(WebViewCommand.ProceedSignUpClick(tabId))
                return@launch
            }
            val res = com.example.network.InAppProxyManager.pinTabForSignUp(
                tabId = tabId,
                endpoint = endpoint,
                userAgent = tab.deviceProfile.userAgent,
                countryCode = numberCountry?.code,
                durationMs = 15_000L
            )
            if (res.success) {
                updateTab(tabId) {
                    it.copy(
                        isProxyConnecting = false,
                        isProxyActive = true,
                        activeProxyLabel = endpoint.shortLabel(),
                        exitCountry = numberCountry?.let { c -> "${c.name} (${c.code})" } ?: it.exitCountry,
                        statusMessage = "Processing..."
                    )
                }
                launchExitIpCountryLookup(id = tabId, endpoint = endpoint, isChecker = false, forceRefresh = true)
                _webCommands.tryEmit(WebViewCommand.ProceedSignUpClick(tabId))
            } else {
                updateTab(tabId) {
                    it.copy(
                        isProxyConnecting = false,
                        isProxyActive = false,
                        activeProxyLabel = null
                    )
                }
                onWebAccountFailed(tabId, "Proxy error: ${res.errorMessage ?: "Connection failed"}")
            }
        }
    }

    fun toggleProxyForSingleTab(tabId: Int) {
        val state = _uiState.value
        val tab = state.webTabs.firstOrNull { it.tabId == tabId } ?: return
        if (tab.isProxyActive) {
            deactivateProxyForTab(tabId)
            launchExitIpCountryLookup(id = tabId, endpoint = null, isChecker = false)
            showSnackbar("Tab ${tab.label} Proxy OFF")
            return
        }
        val primary = state.configuredProxyEndpoint ?: com.example.network.ProxyEndpoint()
        val endpoint = com.example.network.InAppProxyManager.pickEndpointForBrowser(
            ipSlotIndex = com.example.network.InAppProxyManager.globalIpSlotForMain(tab.browserSlot),
            browserKey = "m${tab.browserSlot}_t$tabId",
            sessionSeed = tab.deviceProfile.fingerprintSeed,
            primary = primary,
            pool = state.configuredProxyPool,
            rotationEpoch = state.deviceRotationEpoch
        )
        if (endpoint == null || !endpoint.isValid) {
            navigateTo(AppDestination.PROFILE)
            showSnackbar("Set proxy in Profile first")
            return
        }
        updateTab(tabId) {
            it.copy(
                isProxyConnecting = true,
                activeProxyLabel = endpoint.shortLabel(),
                exitIp = null,
                exitCountry = null
            )
        }
        viewModelScope.launch {
            val ok = com.example.network.InAppProxyManager.activateForTab(
                tabId = tabId,
                endpoint = endpoint,
                userAgent = tab.deviceProfile.userAgent
            )
            updateTab(tabId) {
                it.copy(
                    isProxyConnecting = false,
                    isProxyActive = ok,
                    activeProxyLabel = if (ok) endpoint.shortLabel() else null
                )
            }
            if (ok) {
                launchExitIpCountryLookup(id = tabId, endpoint = endpoint, isChecker = false)
            }
            showSnackbar(if (ok) "Tab ${tab.label} Proxy ON" else "Proxy unavailable on this WebView")
        }
    }

    private fun deactivateProxyOnly(id: Int) {
        viewModelScope.launch {
            com.example.network.InAppProxyManager.deactivateForTab(id)
        }
    }

    private fun deactivateProxyForTab(tabId: Int) {
        val tab = _uiState.value.webTabs.firstOrNull { it.tabId == tabId }
        if (tab != null) {
            com.example.network.InAppProxyManager.registerDirectBrowserUserAgent(
                tabId = tabId,
                userAgent = tab.deviceProfile.userAgent
            )
        }
        updateTab(tabId) {
            if (
                it.isProxyActive ||
                it.isProxyConnecting ||
                it.isWaitingPhoneDelay ||
                it.phoneDelaySecondsLeft != 0 ||
                it.activeProxyLabel != null ||
                it.exitIp != null ||
                it.exitCountry != null
            ) {
                it.copy(
                    isProxyConnecting = false,
                    isProxyActive = false,
                    isWaitingPhoneDelay = false,
                    phoneDelaySecondsLeft = 0,
                    activeProxyLabel = null,
                    exitIp = null,
                    exitCountry = null
                )
            } else {
                it
            }
        }
        viewModelScope.launch {
            com.example.network.InAppProxyManager.deactivateForTab(tabId)
        }
    }

    override fun onCleared() {
        super.onCleared()
        com.example.core.OtpRealtimeCoordinator.setViewModelActive(false)
        autoRefreshJob?.cancel()
        otpWatcherJob?.cancel()
        noticeWatcherJob?.cancel()
        pollingJobs.values.forEach { it.cancel() }
        timerJobs.values.forEach { it.cancel() }
        checkerLaunchJobs.values.forEach { it.cancel() }
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
            com.example.network.InAppProxyManager.deactivateAll()
        }
    }
}
