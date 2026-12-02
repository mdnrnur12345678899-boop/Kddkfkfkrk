package com.example.ui.state

import com.example.core.BrowserDevicePool
import com.example.core.BrowserDeviceProfile
import com.example.data.local.UserPrefs
import com.example.data.model.ApiHealthInfo
import com.example.data.model.BalanceData
import com.example.data.model.LiveFeedItem
import com.example.data.model.LiveServiceInfo
import com.example.data.model.NoticeItem
import com.example.data.model.NumberRequestData
import com.example.data.model.OtpData
import com.example.data.model.OtpHistoryItem
import com.example.core.PpCategory
import com.example.data.model.RangeInfo

enum class AppDestination {
    HOME,
    HISTORY,
    WEB,
    RANGES,
    OTP_API,
    PROFILE
}

enum class RangesSubTab {
    LIVE_FB,
    ALL_RANGES,
    SERVICES,
    LIVE_FEED
}

enum class WebAccountOutcome {
    IN_PROGRESS,
    SUCCESS,
    FAILED
}

enum class LiveCheckStatus {
    UNCHECKED,
    CHECKING,
    LIVE,
    DIE
}

enum class CreateQuality(
    val label: String,
    val shortHint: String,
    val stepCooldownMs: Long,
    val clickDelayMs: Long,
    val inspectIntervalMs: Long,
    val errorPauseMs: Long,
    val staggerSlotDelayMs: Long,
    val maxAutoRecoveries: Int,
    val simulateHumanFocus: Boolean
) {
    LOW(
        label = "Low",
        shortHint = "Fast • minimal delay",
        stepCooldownMs = 200L,
        clickDelayMs = 70L,
        inspectIntervalMs = 450L,
        errorPauseMs = 800L,
        staggerSlotDelayMs = 380L,
        maxAutoRecoveries = 3,
        simulateHumanFocus = false
    ),
    MEDIUM(
        label = "Medium",
        shortHint = "Balanced • fast & smooth anti-error",
        stepCooldownMs = 360L,
        clickDelayMs = 140L,
        inspectIntervalMs = 620L,
        errorPauseMs = 1100L,
        staggerSlotDelayMs = 750L,
        maxAutoRecoveries = 5,
        simulateHumanFocus = true
    ),
    HIGH(
        label = "High",
        shortHint = "High Stability • human pacing & deep recovery",
        stepCooldownMs = 640L,
        clickDelayMs = 280L,
        inspectIntervalMs = 820L,
        errorPauseMs = 1500L,
        staggerSlotDelayMs = 1150L,
        maxAutoRecoveries = 7,
        simulateHumanFocus = true
    );

    companion object {
        fun fromString(raw: String?): CreateQuality {
            return entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) } ?: MEDIUM
        }
    }
}

enum class AccountActionToolMode {
    PP,
    TWO_FA
}

data class AccountActionTool(
    val mode: AccountActionToolMode,
    val record: CreatedAccountRecord,
    val initialCategory: PpCategory? = null
)

data class BackgroundPpTask(
    val record: CreatedAccountRecord,
    val category: PpCategory,
    val nonce: Long = System.currentTimeMillis()
)

data class BackgroundTwoFaTask(
    val record: CreatedAccountRecord,
    val nonce: Long = System.currentTimeMillis()
)

data class CreatedAccountRecord(
    val tabId: Int,
    val number: String,
    val cUser: String,
    val cookie: String,
    val password: String,
    val otp: String = "",
    val isWaitingOtp: Boolean = true,
    val liveStatus: LiveCheckStatus = LiveCheckStatus.UNCHECKED,
    val deviceName: String = "",
    val twoFactorKey: String = "",
    val hasProfilePicture: Boolean = false,
    val profilePicturePath: String = "",
    val statusMessage: String = ""
)

data class NumberCheckSession(
    val checkerId: Int,
    val parentTabId: Int,
    val parentBrowserSlot: Int,
    val checkerIndex: Int,
    val url: String = UserPrefs.TARGET_IDENTIFY_URL,
    val allocatedNumber: NumberRequestData? = null,
    val isRequestingNumber: Boolean = false,
    val isIdentifySearchSubmitted: Boolean = false,
    val retries: Int = 0,
    val statusMessage: String = "Waiting...",
    val isFailed: Boolean = false,
    val failureReason: String? = null,
    val deviceProfile: BrowserDeviceProfile = BrowserDevicePool.fallbackProfile(5 + parentBrowserSlot * 3 + checkerIndex),
    val isProxyConnecting: Boolean = false,
    val isProxyActive: Boolean = false,
    val activeProxyLabel: String? = null,
    val exitIp: String? = null,
    val exitCountry: String? = null
) {
    fun resolvedIpCountryBadge(): String? {
        val cleanIp = exitIp?.trim().orEmpty()
        val cleanCountry = exitCountry?.trim().orEmpty()
        return when {
            cleanIp.isNotBlank() && cleanCountry.isNotBlank() -> "$cleanIp • $cleanCountry"
            cleanIp.isNotBlank() -> cleanIp
            !activeProxyLabel.isNullOrBlank() -> activeProxyLabel
            else -> null
        }
    }
}

data class WebTabSession(
    val tabId: Int,
    val label: String,
    val browserSlot: Int = 1,
    val url: String = UserPrefs.TARGET_IDENTIFY_URL,
    val pageTitle: String = "limited.facebook.com/login/identify/",
    val progress: Int = 0,
    val isLoadingPage: Boolean = false,
    val canGoBack: Boolean = false,
    val canGoForward: Boolean = false,
    val allocatedNumber: NumberRequestData? = null,
    val isRequestingNumber: Boolean = false,
    val isPollingOtp: Boolean = false,
    val pollElapsedSeconds: Int = 0,
    val receivedOtp: OtpData? = null,
    val statusMessage: String? = null,
    val errorMessage: String? = null,
    val accountOutcome: WebAccountOutcome = WebAccountOutcome.IN_PROGRESS,
    val createdRecord: CreatedAccountRecord? = null,
    val failureReason: String? = null,
    val invalidNumberRetries: Int = 0,
    val transientRetries: Int = 0,
    val phoneStepReached: Boolean = false,
    val isIdentifyStage: Boolean = true,
    val isIdentifySearchSubmitted: Boolean = false,
    val identifyRetries: Int = 0,
    val isCheckingTripleNumbers: Boolean = false,
    val numberCheckers: List<NumberCheckSession> = emptyList(),
    val deviceProfile: BrowserDeviceProfile = BrowserDevicePool.fallbackProfile(browserSlot),
    val isProxyConnecting: Boolean = false,
    val isProxyActive: Boolean = false,
    val isWaitingPhoneDelay: Boolean = false,
    val phoneDelaySecondsLeft: Int = 0,
    val activeProxyLabel: String? = null,
    val exitIp: String? = null,
    val exitCountry: String? = null
) {
    fun resolvedIpCountrySummary(hasProxyConfigured: Boolean): String {
        val cleanIp = exitIp?.trim().orEmpty()
        val cleanCountry = exitCountry?.trim().orEmpty()
        val modePrefix = if (isProxyActive || hasProxyConfigured && !activeProxyLabel.isNullOrBlank()) {
            "Proxy IP"
        } else {
            "IP"
        }
        return when {
            cleanIp.isNotBlank() && cleanCountry.isNotBlank() -> "$modePrefix: $cleanIp • $cleanCountry"
            cleanIp.isNotBlank() -> "$modePrefix: $cleanIp"
            isProxyConnecting -> "Proxy connecting • detecting IP & country..."
            !activeProxyLabel.isNullOrBlank() -> "Proxy: $activeProxyLabel • detecting IP..."
            else -> "Detecting IP & country..."
        }
    }
}

data class MainUiState(
    val currentDestination: AppDestination = AppDestination.HOME,
    // Config & Inputs
    val apiKey: String = UserPrefs.DEFAULT_API_KEY,
    val baseUrl: String = UserPrefs.DEFAULT_BASE_URL,
    val webCountText: String = "1",
    val inputRange: String = "",
    val inputPassword: String = "",
    val autoRequestNumber: Boolean = true,
    val checkNumberBeforeCreate: Boolean = true,
    // In-App Proxy Config (Single-line unified setup in Profile)
    val proxyEnabled: Boolean = false,
    val proxyProtocol: com.example.network.ProxyProtocol = com.example.network.ProxyProtocol.HTTP,
    val proxyHost: String = "",
    val proxyPort: Int = 0,
    val proxyUsername: String = "",
    val proxyPassword: String = "",
    val proxyPoolText: String = "",
    val proxyRawInput: String = "",
    val numberCheckProxyEnabled: Boolean = false,
    val isTestingProxy: Boolean = false,
    val proxyTestResult: String? = null,
    val proxyTestSuccess: Boolean? = null,
    // Automation Preferences
    val autoCopyOtp: Boolean = true,
    val autoRefreshEnabled: Boolean = true,
    val createQuality: CreateQuality = CreateQuality.MEDIUM,
    // API Health & Balance
    val apiHealth: ApiHealthInfo? = null,
    val isCheckingHealth: Boolean = false,
    val healthError: String? = null,
    val balance: BalanceData? = null,
    val isLoadingBalance: Boolean = false,
    val balanceError: String? = null,
    // Web Workspace (1..5 tabs)
    val webTabs: List<WebTabSession> = emptyList(),
    val activeTabId: Int? = null,
    val viewingCheckerId: Int? = null,
    val webAllCheckersMode: Boolean = false,
    val homeTabCheckerMode: Map<Int, Boolean> = emptyMap(),
    val homeTabSelectedCheckerId: Map<Int, Int> = emptyMap(),
    val createdAccounts: List<CreatedAccountRecord> = emptyList(),
    val savedHistory: List<CreatedAccountRecord> = emptyList(),
    val showWebViews: Boolean = false,
    val deviceRotationEpoch: Int = 0,
    val liveCheckDeviceProfile: BrowserDeviceProfile = BrowserDevicePool.fallbackProfile(26),
    // Live UID Check WebView Dialog (dongvanfb.net/check_live_uid/)
    val liveCheckDialogOpen: Boolean = false,
    val liveCheckTargetUids: List<String> = emptyList(),
    val liveCheckLiveUids: Set<String> = emptySet(),
    val liveCheckDieUids: Set<String> = emptySet(),
    val liveCheckStatusText: String = "",
    val isLiveChecking: Boolean = false,
    val activeAccountTool: AccountActionTool? = null,
    val activeBackgroundPpTask: BackgroundPpTask? = null,
    val activeBackgroundTwoFaTask: BackgroundTwoFaTask? = null,
    // Ranges & Feed
    val selectedRangesTab: RangesSubTab = RangesSubTab.LIVE_FB,
    val liveRanges: List<RangeInfo> = emptyList(),
    val allRanges: List<RangeInfo> = emptyList(),
    val liveServices: List<LiveServiceInfo> = emptyList(),
    val liveFeed: List<LiveFeedItem> = emptyList(),
    val isLoadingRanges: Boolean = false,
    val rangesError: String? = null,
    // OTP History
    val otpHistory: List<OtpHistoryItem> = emptyList(),
    val isLoadingHistory: Boolean = false,
    val historyError: String? = null,
    // Global transient snackbar message & setup warning
    val snackbarMessage: String? = null,
    val setupErrorMessage: String? = null,
    val showTelegramJoinDialog: Boolean = false,
    val activeNotices: List<NoticeItem> = emptyList(),
    val notificationsEnabled: Boolean = true,
    val noticeHistory: List<NoticeItem> = emptyList(),
    val notificationCenterOpen: Boolean = false,
    val isLoadingNotices: Boolean = false
) {
    val parsedWebCount: Int
        get() = webCountText.toIntOrNull()?.coerceIn(1, 5) ?: 1

    val configuredProxyEndpoint: com.example.network.ProxyEndpoint?
        get() = com.example.network.ProxyEndpoint(
            type = proxyProtocol,
            host = proxyHost.trim(),
            port = proxyPort,
            username = proxyUsername.trim(),
            password = proxyPassword
        ).takeIf { it.isValid }

    val configuredProxyPool: List<com.example.network.ProxyEndpoint>
        get() = com.example.network.ProxyParser.parsePool(
            proxyPoolText.ifBlank { proxyRawInput },
            proxyProtocol
        )

    val effectiveProxyRawInput: String
        get() = when {
            proxyRawInput.isNotBlank() -> proxyRawInput
            proxyPoolText.isNotBlank() -> proxyPoolText
            configuredProxyEndpoint != null -> configuredProxyEndpoint!!.toSingleLineInput()
            else -> ""
        }

    val hasValidProxyConfigured: Boolean
        get() = configuredProxyEndpoint != null || configuredProxyPool.isNotEmpty()

    val proxySummaryLabel: String
        get() = when {
            configuredProxyPool.size > 1 -> "Pool (${configuredProxyPool.size})"
            configuredProxyPool.size == 1 -> configuredProxyPool.first().shortLabel()
            configuredProxyEndpoint != null -> configuredProxyEndpoint!!.shortLabel()
            else -> "Not set"
        }

    val isApiReady: Boolean
        get() = apiKey.isNotBlank() &&
            baseUrl.isNotBlank() &&
            healthError == null &&
            apiHealth?.online != false &&
            balanceError == null

    val missingSetupItems: List<String>
        get() = buildList {
            if (!isApiReady) add("API")
            if (inputRange.isBlank()) add("Range")
            if (inputPassword.isBlank()) add("Password")
        }

    val activeTab: WebTabSession?
        get() = webTabs.firstOrNull { it.tabId == activeTabId } ?: webTabs.firstOrNull()

    val allNumberCheckers: List<NumberCheckSession>
        get() = webTabs.flatMap { it.numberCheckers }

    val receivedOtpCountInTabs: Int
        get() = webTabs.count { it.receivedOtp != null }
}
