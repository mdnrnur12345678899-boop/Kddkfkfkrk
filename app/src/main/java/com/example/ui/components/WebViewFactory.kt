package com.example.ui.components

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.ClipboardManager
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.webkit.ProfileStore
import androidx.webkit.ScriptHandler
import androidx.webkit.UserAgentMetadata
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.example.core.BrowserDevicePool
import com.example.core.BrowserDeviceProfile
import com.example.ui.state.CreateQuality
import com.example.ui.state.NumberCheckSession
import com.example.ui.state.WebAccountOutcome
import com.example.ui.state.WebTabSession
import com.example.ui.viewmodel.WebViewCommand
import kotlinx.coroutines.flow.SharedFlow
import org.json.JSONObject
import java.util.WeakHashMap
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.random.Random

private val randomFirstNames = listOf(
    "Rahim", "Karim", "Tanvir", "Sakib", "Mehedi", "Imran", "Hasan", "Rakibul", "Nayeem", "Arman",
    "Fahim", "Shahed", "Jubayer", "Fardin", "Abir", "Sohan", "Rifat", "Tariq", "Nabil", "Shafin",
    "Arif", "Kamrul", "Mahmud", "Sajid", "Reza", "Siam", "Rashed", "Zihad", "Tuhin", "Sohel",
    "Daniel", "Lucas", "Mateo", "Ethan", "Noah", "Liam", "Aiden", "Caleb", "Ryan", "Owen",
    "Aditya", "Rohan", "Aarav", "Vikram", "Kabir", "Farhan", "Zaid", "Yusuf", "Irfan", "Salman"
)
private val randomLastNames = listOf(
    "Ahmed", "Hossain", "Islam", "Khan", "Chowdhury", "Talukder", "Sarker", "Mia", "Rahman", "Uddin",
    "Ali", "Siddique", "Mondal", "Bhuiyan", "Patwary", "Majumder", "Hasan", "Mahmud", "Sikder", "Karim",
    "Miller", "Davis", "Garcia", "Wilson", "Taylor", "Anderson", "Thomas", "Moore", "Martin", "Clark",
    "Patel", "Sharma", "Verma", "Malik", "Sheikh", "Mirza", "Qureshi", "Kazi", "Biswas", "Barua"
)

private data class IsolatedWebContext(
    val profileName: String?,
    val cookieManager: CookieManager,
    val webStorage: WebStorage?
)

private val webViewIsolationMap = WeakHashMap<WebView, IsolatedWebContext>()
private val webViewScriptHandlerMap = WeakHashMap<WebView, ScriptHandler>()
private val webViewDeviceProfileMap = WeakHashMap<WebView, BrowserDeviceProfile>()
private val destroyedWebViews = java.util.Collections.newSetFromMap(WeakHashMap<WebView, Boolean>())
private val mainLooperHandler by lazy { Handler(Looper.getMainLooper()) }
private val pendingDeferredLoadUrls = ConcurrentHashMap<Int, String>()
private val tabsClearingCookies = ConcurrentHashMap<Int, Boolean>()

fun isWebViewDestroyed(webView: WebView?): Boolean {
    return webView == null || destroyedWebViews.contains(webView)
}

fun destroyWebViewSafely(webView: WebView?) {
    if (webView == null) return
    if (!destroyedWebViews.add(webView)) return
    webViewIsolationMap.remove(webView)
    runCatching { webViewScriptHandlerMap.remove(webView)?.remove() }
    webViewDeviceProfileMap.remove(webView)
    runCatching {
        webView.setOnTouchListener(null)
        webView.webChromeClient = null
        webView.webViewClient = object : WebViewClient() {
            @SuppressLint("NewApi")
            override fun onRenderProcessGone(
                view: WebView?,
                detail: RenderProcessGoneDetail?
            ): Boolean = true
        }
    }
    runCatching { webView.stopLoading() }
    runCatching { webView.onPause() }
    runCatching { webView.visibility = View.GONE }
    runCatching { (webView.parent as? ViewGroup)?.removeView(webView) }
    runCatching { webView.removeAllViews() }
    mainLooperHandler.postDelayed({
        runCatching { webView.destroy() }
    }, 150L)
}

fun applyDeviceProfileToWebView(webView: WebView, profile: BrowserDeviceProfile) {
    if (isWebViewDestroyed(webView)) return
    webViewDeviceProfileMap[webView] = profile
    runCatching {
        webView.settings.userAgentString = profile.userAgent
    }
    runCatching {
        if (WebViewFeature.isFeatureSupported(WebViewFeature.USER_AGENT_METADATA)) {
            val brands = listOf(
                UserAgentMetadata.BrandVersion.Builder()
                    .setBrand("Chromium")
                    .setMajorVersion(profile.chromeMajor)
                    .setFullVersion(profile.chromeFullVersion)
                    .build(),
                UserAgentMetadata.BrandVersion.Builder()
                    .setBrand("Android WebView")
                    .setMajorVersion(profile.chromeMajor)
                    .setFullVersion(profile.chromeFullVersion)
                    .build(),
                UserAgentMetadata.BrandVersion.Builder()
                    .setBrand("Not-A.Brand")
                    .setMajorVersion("99")
                    .setFullVersion("99.0.0.0")
                    .build()
            )
            val metadata = UserAgentMetadata.Builder()
                .setBrandVersionList(brands)
                .setFullVersion(profile.chromeFullVersion)
                .setPlatform("Android")
                .setPlatformVersion("${profile.androidVersion}.0.0")
                .setArchitecture("arm")
                .setModel(profile.model)
                .setMobile(true)
                .setBitness(64)
                .build()
            WebSettingsCompat.setUserAgentMetadata(webView.settings, metadata)
        }
    }
    runCatching {
        webViewScriptHandlerMap.remove(webView)?.remove()
        if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            val spoofJs = BrowserDevicePool.buildDeviceSpoofJavaScript(profile)
            val handler = WebViewCompat.addDocumentStartJavaScript(
                webView,
                spoofJs,
                setOf("*")
            )
            webViewScriptHandlerMap[webView] = handler
        }
    }
}

fun profileNameForSlot(browserSlot: Int): String = "rc_browser_${browserSlot.coerceIn(1, 5)}"

fun profileNameForChecker(parentSlot: Int, checkerIndex: Int): String =
    "rc_checker_${parentSlot.coerceIn(1, 5)}_${checkerIndex.coerceIn(1, 2)}"

fun isMultiProfileSupported(): Boolean {
    return runCatching { WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE) }.getOrDefault(false)
}

private fun clearProfileByName(profileName: String) {
    if (isMultiProfileSupported()) {
        runCatching {
            val store = ProfileStore.getInstance()
            val profile = store.getProfile(profileName) ?: return
            profile.cookieManager.removeAllCookies(null)
            profile.cookieManager.flush()
            profile.webStorage.deleteAllData()
        }
    }
}

fun clearBrowserProfileData(browserSlot: Int) {
    clearProfileByName(profileNameForSlot(browserSlot))
}

fun clearCheckerProfileData(parentSlot: Int, checkerIndex: Int) {
    clearProfileByName(profileNameForChecker(parentSlot, checkerIndex))
}

fun clearAllBrowserProfilesData() {
    if (isMultiProfileSupported()) {
        for (slot in 1..5) {
            clearBrowserProfileData(slot)
            for (checkerIndex in 1..3) {
                clearCheckerProfileData(slot, checkerIndex)
            }
        }
        clearProfileByName("rc_live_checker")
    } else {
        runCatching {
            val cm = CookieManager.getInstance()
            cm.removeAllCookies(null)
            cm.flush()
            WebStorage.getInstance().deleteAllData()
        }
    }
}

private fun setupIsolatedProfile(
    webView: WebView,
    browserSlot: Int,
    profileNameOverride: String? = null
): IsolatedWebContext {
    val profileName = profileNameOverride ?: profileNameForSlot(browserSlot)
    if (isMultiProfileSupported()) {
        runCatching {
            WebViewCompat.setProfile(webView, profileName)
            val profile = WebViewCompat.getProfile(webView)
            return IsolatedWebContext(
                profileName = profileName,
                cookieManager = profile.cookieManager,
                webStorage = profile.webStorage
            )
        }
    }
    return IsolatedWebContext(
        profileName = null,
        cookieManager = CookieManager.getInstance(),
        webStorage = WebStorage.getInstance()
    )
}

private fun clearCookiesAndRun(
    cookieManager: CookieManager,
    webStorage: WebStorage?,
    webView: WebView,
    action: () -> Unit
) {
    runCatching { webStorage?.deleteAllData() }
    val invoked = AtomicBoolean(false)
    val runOnce = {
        if (invoked.compareAndSet(false, true)) {
            runCatching { cookieManager.flush() }
            action()
        }
    }
    runCatching {
        cookieManager.removeAllCookies {
            webView.post { runOnce() }
        }
    }.onFailure {
        runOnce()
    }
    webView.postDelayed({ runOnce() }, 180L)
}

fun extractFacebookCookies(cookieManager: CookieManager = CookieManager.getInstance()): Pair<String, String?> {
    val urls = listOf(
        "https://limited.facebook.com",
        "https://m.facebook.com",
        "https://www.facebook.com",
        "https://facebook.com"
    )
    val cookieMap = linkedMapOf<String, String>()
    for (u in urls) {
        val raw = cookieManager.getCookie(u).orEmpty()
        raw.split(";").forEach { part ->
            val trimmed = part.trim()
            val eqIdx = trimmed.indexOf('=')
            if (eqIdx > 0) {
                val key = trimmed.substring(0, eqIdx).trim()
                val value = trimmed.substring(eqIdx + 1).trim()
                if (key.isNotEmpty() && value.isNotEmpty() && !value.equals("deleted", ignoreCase = true)) {
                    cookieMap[key] = value
                }
            }
        }
    }
    val fullCookie = cookieMap.entries.joinToString("; ") { "${it.key}=${it.value}" }
    val cUser = cookieMap["c_user"]?.takeIf { it.isNotBlank() && it != "0" }
    return fullCookie to cUser
}

private fun isIdentifyDisabledOrCheckpointText(text: String?): Boolean {
    val norm = text?.trim()?.replace('\u2018', '\'')?.replace('\u2019', '\'')?.lowercase().orEmpty()
    if (norm.isBlank()) return false
    val hasRateLimit = norm.contains("rate limit") ||
        norm.contains("account limit") ||
        norm.contains("daily limit") ||
        norm.contains("too many requests") ||
        norm.contains("too many attempts") ||
        norm.contains("temporarily blocked") ||
        norm.contains("action blocked") ||
        norm.contains("you can't use this feature") ||
        Regex("\\blimit\\b").containsMatchIn(norm) ||
        norm.contains("লিমিট") ||
        norm.contains("সীমা") ||
        norm.contains("সাময়িকভাবে ব্লক")
    if (hasRateLimit) return false
    return norm.contains("account disabled") ||
        norm.contains("account has been disabled") ||
        norm.contains("we disabled your account") ||
        norm.contains("disabled your account") ||
        norm.contains("account is disabled") ||
        norm.contains("permanently disabled") ||
        norm.contains("suspended") ||
        norm.contains("account locked") ||
        norm.contains("account has been locked") ||
        norm.contains("180 days") ||
        norm.contains("days left to appeal") ||
        norm.contains("disagree with decision") ||
        norm.contains("request a review") ||
        norm.contains("checkpoint") ||
        norm.contains("অ্যাকাউন্ট বন্ধ") ||
        norm.contains("অ্যাকাউন্টটি বন্ধ") ||
        norm.contains("অ্যাকাউন্ট নিষ্ক্রিয়") ||
        norm.contains("স্থগিত") ||
        norm.contains("অ্যাকাউন্ট লক") ||
        norm.contains("লক করা হয়েছে")
}

private class RchubWebBridge(
    private val webView: WebView,
    private val tabId: Int,
    private val cookieManager: CookieManager,
    private val isIdentifyStage: () -> Boolean,
    private val onAccountCreated: (tabId: Int, cUser: String, fullCookie: String) -> Unit,
    private val onAccountFailed: (tabId: Int, reason: String) -> Unit,
    private val onInvalidNumber: (tabId: Int, reason: String) -> Unit,
    private val onPhoneStepInvalidNumber: (tabId: Int, reason: String) -> Unit,
    private val onPhoneFieldReached: (tabId: Int) -> Unit,
    private val onStepStatus: (tabId: Int, status: String) -> Unit,
    private val onIdentifySearchSubmitted: (tabId: Int) -> Unit,
    private val onIdentifyFreshNumber: (tabId: Int) -> Unit,
    private val onIdentifyAccountFound: (tabId: Int) -> Unit,
    private val onBeforeSignUpClick: (tabId: Int) -> Unit
) {
    @JavascriptInterface
    fun checkCookies() {
        webView.post {
            if (isIdentifyStage()) return@post
            val (fullCookie, cUser) = extractFacebookCookies(cookieManager)
            if (!cUser.isNullOrBlank()) {
                cookieManager.flush()
                onAccountCreated(tabId, cUser, fullCookie)
            }
        }
    }

    @JavascriptInterface
    fun onFailureDetected(reason: String) {
        webView.post {
            val (fullCookie, cUser) = extractFacebookCookies(cookieManager)
            if (!isIdentifyStage() && !cUser.isNullOrBlank()) {
                cookieManager.flush()
                onAccountCreated(tabId, cUser, fullCookie)
            } else if (isIdentifyStage() && isIdentifyDisabledOrCheckpointText(reason)) {
                onIdentifyAccountFound(tabId)
            } else {
                onAccountFailed(tabId, reason)
            }
        }
    }

    @JavascriptInterface
    fun onInvalidNumberDetected(reason: String) {
        webView.post {
            val (fullCookie, cUser) = extractFacebookCookies(cookieManager)
            if (!isIdentifyStage() && !cUser.isNullOrBlank()) {
                cookieManager.flush()
                onAccountCreated(tabId, cUser, fullCookie)
            } else {
                onInvalidNumber(tabId, reason)
            }
        }
    }

    @JavascriptInterface
    fun onPhoneStepInvalidNumber(reason: String) {
        webView.post {
            val (fullCookie, cUser) = extractFacebookCookies(cookieManager)
            if (!isIdentifyStage() && !cUser.isNullOrBlank()) {
                cookieManager.flush()
                onAccountCreated(tabId, cUser, fullCookie)
            } else {
                onPhoneStepInvalidNumber(tabId, reason)
            }
        }
    }

    @JavascriptInterface
    fun onPhoneFieldReached() {
        webView.post {
            if (!isIdentifyStage()) {
                onPhoneFieldReached(tabId)
            }
        }
    }

    @JavascriptInterface
    fun reportStep(status: String) {
        webView.post {
            onStepStatus(tabId, status)
        }
    }

    @JavascriptInterface
    fun onIdentifySearchSubmitted() {
        webView.post {
            if (isIdentifyStage()) {
                onIdentifySearchSubmitted(tabId)
            }
        }
    }

    @JavascriptInterface
    fun onIdentifyFreshNumber() {
        webView.post {
            if (isIdentifyStage()) {
                onIdentifyFreshNumber(tabId)
            }
        }
    }

    @JavascriptInterface
    fun onIdentifyAccountFound() {
        webView.post {
            if (isIdentifyStage()) {
                onIdentifyAccountFound(tabId)
            }
        }
    }

    @JavascriptInterface
    fun onBeforeSignUpClick() {
        webView.post {
            onBeforeSignUpClick(tabId)
        }
    }

    @JavascriptInterface
    fun nativeTap(normX: Float, normY: Float) {
        webView.post {
            if (isWebViewDestroyed(webView)) return@post
            val w = webView.width
            val h = webView.height
            if (w < 8 || h < 8) return@post
            if (normX.isNaN() || normY.isNaN() || normX < 0f || normX > 1f || normY < 0f || normY > 1f) return@post
            val px = (normX * w).coerceIn(2f, (w - 2).toFloat())
            val py = (normY * h).coerceIn(2f, (h - 2).toFloat())
            val automatedWv = webView as? AutomatedWebView
            val downTime = android.os.SystemClock.uptimeMillis()
            val downEvent = MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, px, py, 0)
            if (automatedWv != null) automatedWv.isDispatchingAutomatedTap = true
            try {
                runCatching { webView.dispatchTouchEvent(downEvent) }
            } finally {
                if (automatedWv != null) automatedWv.isDispatchingAutomatedTap = false
            }
            downEvent.recycle()
            webView.postDelayed({
                if (isWebViewDestroyed(webView)) return@postDelayed
                val upTime = android.os.SystemClock.uptimeMillis()
                val upEvent = MotionEvent.obtain(downTime, upTime, MotionEvent.ACTION_UP, px, py, 0)
                if (automatedWv != null) automatedWv.isDispatchingAutomatedTap = true
                try {
                    runCatching { webView.dispatchTouchEvent(upEvent) }
                } finally {
                    if (automatedWv != null) automatedWv.isDispatchingAutomatedTap = false
                }
                upEvent.recycle()
            }, 35L)
        }
    }
}

internal class AutomatedWebView(
    context: Context,
    private val isKeyboardBlocked: () -> Boolean = { true }
) : WebView(context) {
    @Volatile
    var isDispatchingAutomatedTap: Boolean = false

    @Volatile
    var manualKeyboardAllowedUntilMs: Long = 0L

    fun hideSoftKeyboardNow() {
        runCatching {
            val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            imm?.hideSoftInputFromWindow(windowToken, 0)
        }
    }

    override fun requestFocus(direction: Int, previouslyFocusedRect: android.graphics.Rect?): Boolean {
        if (isKeyboardBlocked()) {
            hideSoftKeyboardNow()
            return false
        }
        return super.requestFocus(direction, previouslyFocusedRect)
    }

    override fun dispatchTouchEvent(ev: MotionEvent?): Boolean {
        if (isKeyboardBlocked() && ev != null && (ev.actionMasked == MotionEvent.ACTION_DOWN || ev.actionMasked == MotionEvent.ACTION_UP)) {
            post { hideSoftKeyboardNow() }
        }
        return super.dispatchTouchEvent(ev)
    }

    override fun onTouchEvent(event: MotionEvent?): Boolean {
        if (isKeyboardBlocked()) {
            manualKeyboardAllowedUntilMs = 0L
            if (event != null && event.actionMasked == MotionEvent.ACTION_UP) {
                post { hideSoftKeyboardNow() }
            }
            return super.onTouchEvent(event)
        }
        if (event != null && !isDispatchingAutomatedTap) {
            if (event.actionMasked == MotionEvent.ACTION_UP) {
                manualKeyboardAllowedUntilMs = android.os.SystemClock.uptimeMillis() + 5000L
            } else if (event.actionMasked == MotionEvent.ACTION_CANCEL) {
                manualKeyboardAllowedUntilMs = 0L
            }
        }
        return super.onTouchEvent(event)
    }

    override fun onFocusChanged(focused: Boolean, direction: Int, previouslyFocusedRect: android.graphics.Rect?) {
        super.onFocusChanged(focused, direction, previouslyFocusedRect)
        if (focused && isKeyboardBlocked()) {
            post { hideSoftKeyboardNow() }
        }
    }

    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        if (hasWindowFocus && isKeyboardBlocked()) {
            post { hideSoftKeyboardNow() }
        }
    }

    override fun onCheckIsTextEditor(): Boolean {
        if (isKeyboardBlocked()) {
            return false
        }
        return if (android.os.SystemClock.uptimeMillis() <= manualKeyboardAllowedUntilMs) {
            super.onCheckIsTextEditor()
        } else {
            false
        }
    }

    override fun onCreateInputConnection(outAttrs: EditorInfo): InputConnection? {
        if (isKeyboardBlocked()) {
            hideSoftKeyboardNow()
            return null
        }
        return if (android.os.SystemClock.uptimeMillis() <= manualKeyboardAllowedUntilMs) {
            super.onCreateInputConnection(outAttrs)
        } else {
            null
        }
    }
}

@SuppressLint("SetJavaScriptEnabled", "ClickableViewAccessibility")
fun createConfiguredWebView(
    context: Context,
    tabId: Int,
    initialUrl: String,
    browserSlot: Int = 1,
    profileNameOverride: String? = null,
    isChecker: Boolean = tabId < 0,
    isCreateKeyboardBlocked: () -> Boolean = { isChecker },
    initialDeviceProfile: BrowserDeviceProfile = BrowserDevicePool.fallbackProfile(browserSlot),
    getLiveDeviceProfile: () -> BrowserDeviceProfile = { initialDeviceProfile },
    getCreateQuality: () -> CreateQuality = { CreateQuality.MEDIUM },
    isInitialLoadDeferred: () -> Boolean = { false },
    clearProfileOnCreate: Boolean = true,
    getAllocatedPhone: () -> String? = { null },
    getPassword: () -> String? = { null },
    isIdentifyStage: () -> Boolean = { false },
    isIdentifySearchSubmitted: () -> Boolean = { false },
    onAccountCreated: (tabId: Int, cUser: String, fullCookie: String) -> Unit = { _, _, _ -> },
    onAccountFailed: (tabId: Int, reason: String) -> Unit = { _, _ -> },
    onInvalidNumber: (tabId: Int, reason: String) -> Unit = { _, _ -> },
    onPhoneStepInvalidNumber: (tabId: Int, reason: String) -> Unit = onInvalidNumber,
    onPhoneFieldReached: (tabId: Int) -> Unit = {},
    onStepStatus: (tabId: Int, status: String) -> Unit = { _, _ -> },
    onIdentifySearchSubmitted: (tabId: Int) -> Unit = {},
    onIdentifyFreshNumber: (tabId: Int) -> Unit = {},
    onIdentifyAccountFound: (tabId: Int) -> Unit = {},
    onBeforeSignUpClick: (tabId: Int) -> Unit = {},
    onRenderProcessGone: (tabId: Int, deadView: WebView?, didCrash: Boolean) -> Unit = { _, deadView, _ ->
        destroyWebViewSafely(deadView)
    },
    onUpdateState: (
        tabId: Int,
        url: String?,
        title: String?,
        progress: Int?,
        isLoading: Boolean?,
        canGoBack: Boolean?,
        canGoForward: Boolean?
    ) -> Unit
): WebView {
    return AutomatedWebView(context, isCreateKeyboardBlocked).apply {
        val isolatedCtx = setupIsolatedProfile(this, browserSlot, profileNameOverride)
        webViewIsolationMap[this] = isolatedCtx
        val tabCookieManager = isolatedCtx.cookieManager

        setBackgroundColor(android.graphics.Color.WHITE)
        isSoundEffectsEnabled = false
        if (isChecker) {
            isFocusable = false
            isFocusableInTouchMode = false
            descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
        }
        setLayerType(if (isChecker) View.LAYER_TYPE_SOFTWARE else View.LAYER_TYPE_NONE, null)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching {
                setRendererPriorityPolicy(
                    if (isChecker) WebView.RENDERER_PRIORITY_BOUND else WebView.RENDERER_PRIORITY_IMPORTANT,
                    true
                )
            }
        }
        isVerticalScrollBarEnabled = !isChecker
        isHorizontalScrollBarEnabled = false
        layoutParams = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
        // Only hold touch intercept when WebView can actually scroll so parent LazyColumn remains smooth
        setOnTouchListener { view, event ->
            val canScroll = view.canScrollVertically(-1) || view.canScrollVertically(1)
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                    if (canScroll) {
                        view.parent?.requestDisallowInterceptTouchEvent(true)
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    view.parent?.requestDisallowInterceptTouchEvent(false)
                }
            }
            false
        }
        settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = !isChecker
            useWideViewPort = true
            loadWithOverviewMode = true
            setSupportZoom(!isChecker)
            builtInZoomControls = !isChecker
            displayZoomControls = false
            cacheMode = if (isChecker) WebSettings.LOAD_NO_CACHE else WebSettings.LOAD_DEFAULT
            loadsImagesAutomatically = !isChecker
            blockNetworkImage = isChecker
            javaScriptCanOpenWindowsAutomatically = false
            mediaPlaybackRequiresUserGesture = true
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            runCatching {
                if (WebViewFeature.isFeatureSupported(WebViewFeature.REQUESTED_WITH_HEADER_ALLOW_LIST)) {
                    WebSettingsCompat.setRequestedWithHeaderOriginAllowList(this, emptySet())
                }
            }
        }
        applyDeviceProfileToWebView(this, initialDeviceProfile)
        tabCookieManager.setAcceptCookie(true)
        tabCookieManager.setAcceptThirdPartyCookies(this, true)
        addJavascriptInterface(
            RchubWebBridge(
                webView = this,
                tabId = tabId,
                cookieManager = tabCookieManager,
                isIdentifyStage = isIdentifyStage,
                onAccountCreated = onAccountCreated,
                onAccountFailed = onAccountFailed,
                onInvalidNumber = onInvalidNumber,
                onPhoneStepInvalidNumber = onPhoneStepInvalidNumber,
                onPhoneFieldReached = onPhoneFieldReached,
                onStepStatus = onStepStatus,
                onIdentifySearchSubmitted = onIdentifySearchSubmitted,
                onIdentifyFreshNumber = onIdentifyFreshNumber,
                onIdentifyAccountFound = onIdentifyAccountFound,
                onBeforeSignUpClick = onBeforeSignUpClick
            ),
            "RchubBridge"
        )

        fun injectRunner(view: WebView?, url: String?) {
            if (view == null || url == null || isWebViewDestroyed(view)) return
            if (!(url.contains("facebook.com") || url.contains("reg"))) return

            val fName = randomFirstNames.random(Random(System.currentTimeMillis() + tabId))
            val lName = randomLastNames.random(Random(System.currentTimeMillis() + tabId * 3))
            val escapedF = JSONObject.quote(fName)
            val escapedL = JSONObject.quote(lName)

            val randomYear = Random(System.currentTimeMillis() + tabId * 7).nextInt(1993, 2004) // 18+ age guaranteed
            val randomMonth = Random(System.currentTimeMillis() + tabId * 11).nextInt(1, 13)
            val randomDay = Random(System.currentTimeMillis() + tabId * 13).nextInt(1, 29)
            val randomAge = 2026 - randomYear

            val currentPhone = getAllocatedPhone()
            val currentPass = getPassword()
            val isIdentifyFlag = isIdentifyStage()
            val isIdentifySubmittedFlag = isIdentifySearchSubmitted()
            val escapedPhone = if (!currentPhone.isNullOrBlank()) JSONObject.quote(currentPhone) else "null"
            val escapedPass = if (!currentPass.isNullOrBlank()) JSONObject.quote(currentPass) else "null"
            val deviceSpoofJs = BrowserDevicePool.buildDeviceSpoofJavaScript(getLiveDeviceProfile())
            val quality = getCreateQuality()

            val js = """
                        $deviceSpoofJs
                        (function() {
                            var passedPhone = $escapedPhone;
                            var passedPass = $escapedPass;
                            var isIdentifyMode = $isIdentifyFlag;
                            var isIdentifySubmitted = $isIdentifySubmittedFlag;
                            var qStepCooldownMs = ${quality.stepCooldownMs};
                            var qClickDelayMs = ${quality.clickDelayMs};
                            var qPauseErrorMs = ${quality.errorPauseMs};
                            var qInspectIntervalMs = ${quality.inspectIntervalMs};
                            var qHumanFocus = ${quality.simulateHumanFocus};
                            window._rchubQualityConfig = {
                                stepCooldownMs: qStepCooldownMs,
                                clickDelayMs: qClickDelayMs,
                                pauseErrorMs: qPauseErrorMs,
                                inspectIntervalMs: qInspectIntervalMs,
                                humanFocus: qHumanFocus
                            };
                            if (passedPhone) window._rchubAllocatedPhone = passedPhone;
                            if (passedPass) window._rchubPassword = passedPass;
                            window._rchubIsIdentifyMode = isIdentifyMode;
                            window._rchubIdentifySearchSubmitted = window._rchubIdentifySearchSubmitted || isIdentifySubmitted;

                            if (typeof window._rchubInspectNow === 'function') {
                                window._rchubInspectNow();
                            }
                            if (window._rchubAutoRunning) return;
                            window._rchubAutoRunning = true;
                            if (!window._rchubPageMountedAt) {
                                window._rchubPageMountedAt = Date.now();
                            }

                            var fName = $escapedF;
                            var lName = $escapedL;
                            var bDay = '$randomDay';
                            var bMonth = '$randomMonth';
                            var bYear = '$randomYear';
                            var bAge = '$randomAge';

                            var lastActionTime = 0;

                            function getReadableText(doc) {
                                if (!doc) return '';
                                var out = '';
                                try {
                                    if (doc.body) {
                                        var tc = doc.body.textContent || '';
                                        if (doc === document && tc === window._rchubCachedTextContent && window._rchubCachedReadableText !== undefined) {
                                            return window._rchubCachedReadableText;
                                        }
                                        var it = doc.body.innerText || '';
                                        out = it.trim().length >= 4 ? it : tc;
                                        if (doc === document) {
                                            window._rchubCachedTextContent = tc;
                                        }
                                    } else if (doc.documentElement) {
                                        out = doc.documentElement.textContent || '';
                                    }
                                    var frames = doc.querySelectorAll('iframe');
                                    for (var fi = 0; fi < frames.length; fi++) {
                                        try {
                                            var fd = frames[fi].contentDocument || (frames[fi].contentWindow && frames[fi].contentWindow.document);
                                            if (fd && fd.body) {
                                                var ft = (fd.body.innerText || fd.body.textContent || '').trim();
                                                if (ft) out += '\n' + ft;
                                            }
                                        } catch (fe) {}
                                    }
                                    if (doc === document) {
                                        window._rchubCachedReadableText = out || '';
                                    }
                                } catch (e) {}
                                return out || '';
                            }

                            function hasVisibleFormInput() {
                                var list = document.querySelectorAll('input, select');
                                for (var i = 0; i < list.length; i++) {
                                    if (isVisible(list[i])) return true;
                                }
                                return false;
                            }

                            function isVisible(el) {
                                if (!el) return false;
                                if (!(el.offsetParent !== null || el.getClientRects().length > 0)) return false;
                                try {
                                    var r = el.getBoundingClientRect();
                                    if (r.width < 2 || r.height < 2) return false;
                                } catch (e) {}
                                return true;
                            }

                            function findVisibleInput(selector) {
                                var list = document.querySelectorAll(selector);
                                for (var i = 0; i < list.length; i++) {
                                    if (isVisible(list[i])) return list[i];
                                }
                                return null;
                            }

                            function lockPhoneInputManual(el) {
                                if (!el) return;
                                try {
                                    el.setAttribute('inputmode', 'none');
                                    el.setAttribute('autocomplete', 'off');
                                    if (!window._rchubProgrammaticPhoneFill) {
                                        el.readOnly = true;
                                        if (document.activeElement === el) {
                                            try { el.blur(); } catch (e) {}
                                        }
                                    }
                                    if (!el._rcPhoneManualLocked) {
                                        el._rcPhoneManualLocked = true;
                                        var blockManual = function(ev) {
                                            if (!window._rchubProgrammaticPhoneFill) {
                                                try { ev.preventDefault(); } catch (e) {}
                                                try { ev.stopPropagation(); } catch (e) {}
                                                return false;
                                            }
                                        };
                                        el.addEventListener('beforeinput', blockManual, true);
                                        el.addEventListener('keydown', blockManual, true);
                                        el.addEventListener('keypress', blockManual, true);
                                        el.addEventListener('paste', blockManual, true);
                                        el.addEventListener('drop', blockManual, true);
                                        el.addEventListener('focus', function() {
                                            if (!window._rchubProgrammaticPhoneFill) {
                                                try { el.readOnly = true; el.setAttribute('inputmode', 'none'); el.blur(); } catch (e) {}
                                            }
                                        }, true);
                                    }
                                } catch (e) {}
                            }

                            function setPhoneInputVal(el, val) {
                                if (!el) return;
                                window._rchubProgrammaticPhoneFill = true;
                                try {
                                    lockPhoneInputManual(el);
                                    el.readOnly = false;
                                    try { el.dispatchEvent(new FocusEvent('focus', { bubbles: true })); } catch (e) {}
                                    var prev = el.value;
                                    var proto = el.tagName === 'TEXTAREA' ? window.HTMLTextAreaElement.prototype : window.HTMLInputElement.prototype;
                                    var setter = Object.getOwnPropertyDescriptor(proto, 'value').set;
                                    if (setter) {
                                        setter.call(el, val);
                                    } else {
                                        el.value = val;
                                    }
                                    try {
                                        if (el._valueTracker && typeof el._valueTracker.setValue === 'function') {
                                            el._valueTracker.setValue(prev === val ? '' : prev);
                                        }
                                    } catch (e) {}
                                    try {
                                        el.dispatchEvent(new InputEvent('input', { bubbles: true, cancelable: true, inputType: 'insertText', data: String(val || '') }));
                                    } catch (e) {
                                        el.dispatchEvent(new Event('input', { bubbles: true }));
                                    }
                                    el.dispatchEvent(new Event('change', { bubbles: true }));
                                    try { el.dispatchEvent(new Event('blur', { bubbles: true })); } catch (e) {}
                                } finally {
                                    try {
                                        el.readOnly = true;
                                        el.setAttribute('inputmode', 'none');
                                        el.blur();
                                    } catch (e) {}
                                    window._rchubProgrammaticPhoneFill = false;
                                }
                            }

                            function setInputVal(el, val) {
                                if (!el) return;
                                try { el.setAttribute('inputmode', 'none'); } catch (e) {}
                                var qCfg = window._rchubQualityConfig || {};
                                var rect = null;
                                try { rect = el.getBoundingClientRect(); } catch (e) {}
                                var cx = rect ? (rect.left + rect.width / 2) : 0;
                                var cy = rect ? (rect.top + rect.height / 2) : 0;
                                var ptrOpts = { bubbles: true, cancelable: true, view: window, clientX: cx, clientY: cy };
                                try { el.dispatchEvent(new PointerEvent('pointerdown', ptrOpts)); } catch (e) {}
                                try { el.dispatchEvent(new MouseEvent('mousedown', ptrOpts)); } catch (e) {}
                                try { el.dispatchEvent(new PointerEvent('pointerup', ptrOpts)); } catch (e) {}
                                try { el.dispatchEvent(new MouseEvent('mouseup', ptrOpts)); } catch (e) {}
                                try { el.dispatchEvent(new MouseEvent('click', ptrOpts)); } catch (e) {}
                                try { el.dispatchEvent(new FocusEvent('focus', { bubbles: true })); } catch (e) {}
                                var prev = el.value;
                                var proto = el.tagName === 'TEXTAREA' ? window.HTMLTextAreaElement.prototype : window.HTMLInputElement.prototype;
                                var setter = Object.getOwnPropertyDescriptor(proto, 'value').set;
                                if (setter) {
                                    setter.call(el, val);
                                } else {
                                    el.value = val;
                                }
                                try {
                                    if (el._valueTracker && typeof el._valueTracker.setValue === 'function') {
                                        el._valueTracker.setValue(prev === val ? '' : prev);
                                    }
                                } catch (e) {}
                                try {
                                    el.dispatchEvent(new InputEvent('input', { bubbles: true, cancelable: true, inputType: 'insertText', data: String(val || '') }));
                                } catch (e) {
                                    el.dispatchEvent(new Event('input', { bubbles: true }));
                                }
                                el.dispatchEvent(new Event('change', { bubbles: true }));
                                if (qCfg.humanFocus) {
                                    try { el.dispatchEvent(new Event('blur', { bubbles: true })); } catch (e) {}
                                }
                            }

                            function dispatchDomClickSequence(target, cx, cy) {
                                if (!target) return;
                                window._rchubSkipNextManualHook = true;
                                var opts = { bubbles: true, cancelable: true, view: window, clientX: cx || 0, clientY: cy || 0 };
                                try { target.dispatchEvent(new PointerEvent('pointerover', opts)); } catch(e){}
                                try { target.dispatchEvent(new PointerEvent('pointerdown', opts)); } catch(e){}
                                try { target.dispatchEvent(new MouseEvent('mousedown', opts)); } catch(e){}
                                try { target.dispatchEvent(new PointerEvent('pointerup', opts)); } catch(e){}
                                try { target.dispatchEvent(new MouseEvent('mouseup', opts)); } catch(e){}
                                try { target.click(); } catch(e){}
                            }

                            function triggerClick(el, skipDomFallbackIfNative) {
                                if (!el) return;
                                var target = el.closest('button, [role="button"], [tabindex="0"], a, input[type="submit"], input[type="button"], [data-sigil*="submit"]') || el;
                                if (!target || isDisabledBtn(target)) return;
                                try {
                                    target.scrollIntoView({ behavior: 'instant', block: 'center', inline: 'nearest' });
                                } catch (e) {
                                    try { target.scrollIntoView(true); } catch (e2) {}
                                }
                                try { target.focus({ preventScroll: true }); } catch (e) {
                                    try { target.dispatchEvent(new FocusEvent('focus', { bubbles: true })); } catch (e2) {}
                                }
                                var rect = null;
                                try { rect = target.getBoundingClientRect(); } catch (e) {}
                                var vw = window.innerWidth || document.documentElement.clientWidth || 0;
                                var vh = window.innerHeight || document.documentElement.clientHeight || 0;
                                var cx = rect ? (rect.left + rect.width / 2) : 0;
                                var cy = rect ? (rect.top + rect.height / 2) : 0;
                                var canNativeTap = false;
                                if (rect && rect.width >= 2 && rect.height >= 2 && vw > 8 && vh > 8 && cx > 1 && cx < vw - 1 && cy > 1 && cy < vh - 1) {
                                    try {
                                        var topEl = document.elementFromPoint(cx, cy);
                                        if (topEl && (target === topEl || target.contains(topEl) || topEl.contains(target))) {
                                            canNativeTap = true;
                                        }
                                    } catch (e) {}
                                }
                                window._rchubSkipNextManualHook = true;
                                if (canNativeTap && window.RchubBridge && typeof window.RchubBridge.nativeTap === 'function') {
                                    window.RchubBridge.nativeTap(cx / vw, cy / vh);
                                    if (!skipDomFallbackIfNative) {
                                        setTimeout(function() {
                                            if (window._rchubResultLocked || window._rchubWaitingProxyForPhone || window._rchubWaitingProxyForSignUp) return;
                                            if (document.contains(target) && isVisible(target) && !isDisabledBtn(target)) {
                                                var r2 = null;
                                                try { r2 = target.getBoundingClientRect(); } catch (e) {}
                                                dispatchDomClickSequence(target, r2 ? (r2.left + r2.width / 2) : cx, r2 ? (r2.top + r2.height / 2) : cy);
                                            }
                                        }, 240);
                                    }
                                    return;
                                }
                                dispatchDomClickSequence(target, cx, cy);
                            }

                            function digitsOnly(s) {
                                return String(s || '').replace(/\D/g, '');
                            }

                            function isDisabledBtn(el) {
                                if (!el) return true;
                                if (el.disabled) return true;
                                if (el.getAttribute && el.getAttribute('aria-disabled') === 'true') return true;
                                try {
                                    var cs = window.getComputedStyle(el);
                                    if (cs && cs.pointerEvents === 'none') return true;
                                } catch (e) {}
                                return false;
                            }

                            function findNextButton() {
                                // Direct submit / websubmit buttons
                                var submitBtns = document.querySelectorAll('button[name="websubmit"], button[type="submit"], input[type="submit"]');
                                for (var s = 0; s < submitBtns.length; s++) {
                                    if (isVisible(submitBtns[s]) && !isDisabledBtn(submitBtns[s])) return submitBtns[s];
                                }

                                // Common action button candidates
                                var candidates = document.querySelectorAll('button, div[role="button"], a[role="button"], div[tabindex="0"], input[type="button"], [aria-label], span');
                                for (var i = 0; i < candidates.length; i++) {
                                    var el = candidates[i];
                                    if (!isVisible(el)) continue;
                                    var host = el.closest('button, [role="button"], [tabindex="0"], a, input, [data-sigil*="submit"]') || el;
                                    if (isDisabledBtn(host)) continue;
                                    var txt = (el.innerText || el.textContent || el.value || el.getAttribute('aria-label') || '').trim().toLowerCase();
                                    if (!txt || txt.length > 48) continue;
                                    if (
                                        txt === 'cancel' || txt === 'back' || txt === 'বাতিল' ||
                                        txt.indexOf('create new account') !== -1 || txt.indexOf('log in') !== -1 ||
                                        txt.indexOf('লগইন') !== -1 || txt.indexOf('email') !== -1 ||
                                        txt.indexOf('ইমেইল') !== -1 || txt.indexOf('already have') !== -1
                                    ) continue;
                                    if (
                                        txt === 'next' || txt === 'continue' || txt === 'submit' ||
                                        txt === 'sign up' || txt === 'signup' || txt === 'register' ||
                                        txt === 'create account' || txt === 'agree & sign up' ||
                                        txt === 'পরবর্তী' || txt === 'সামনে' || txt === 'চালিয়ে যান' || txt === 'এগিয়ে যান' ||
                                        txt === 'সাইন আপ' || txt === 'সাইন-আপ' || txt === 'সাইনআপ' || txt === 'নিবন্ধন' ||
                                        txt.indexOf('next') === 0 || txt.indexOf('continue') === 0 ||
                                        txt.indexOf('sign up') !== -1 || txt.indexOf('signup') !== -1 ||
                                        txt.indexOf('create account') !== -1 ||
                                        txt.indexOf('সাইন আপ') !== -1 || txt.indexOf('সাইনআপ') !== -1 ||
                                        txt.indexOf('নিবন্ধন') !== -1
                                    ) {
                                        return host;
                                    }
                                }

                                // Facebook mobile touchable submit buttons
                                var touchables = document.querySelectorAll('[data-sigil*="submit"]');
                                for (var t = 0; t < touchables.length; t++) {
                                    if (isVisible(touchables[t]) && !isDisabledBtn(touchables[t])) return touchables[t];
                                }

                                return null;
                            }

                            function isSignUpActionButton(el, isFinalStep) {
                                if (isFinalStep) return true;
                                if (!el) return false;
                                var nameAttr = (el.getAttribute && el.getAttribute('name') || '').toLowerCase();
                                if (nameAttr === 'websubmit') return true;
                                var txt = (el.innerText || el.textContent || el.value || el.getAttribute('aria-label') || '').trim().toLowerCase();
                                return (
                                    txt === 'sign up' || txt === 'signup' || txt === 'register' ||
                                    txt === 'create account' || txt === 'agree & sign up' ||
                                    txt === 'সাইন আপ' || txt === 'সাইন-আপ' || txt === 'সাইনআপ' || txt === 'নিবন্ধন' ||
                                    txt.indexOf('sign up') !== -1 || txt.indexOf('signup') !== -1 ||
                                    txt.indexOf('create account') !== -1 ||
                                    txt.indexOf('সাইন আপ') !== -1 || txt.indexOf('সাইনআপ') !== -1 ||
                                    txt.indexOf('নিবন্ধন') !== -1 || txt.indexOf('অ্যাকাউন্ট তৈরি') !== -1
                                );
                            }

                            function findSignUpButton() {
                                var submitBtns = document.querySelectorAll('button[name="websubmit"], button[type="submit"], input[type="submit"]');
                                for (var s = 0; s < submitBtns.length; s++) {
                                    if (isVisible(submitBtns[s]) && !isDisabledBtn(submitBtns[s])) return submitBtns[s];
                                }

                                var candidates = document.querySelectorAll('button, div[role="button"], a[role="button"], div[tabindex="0"], input[type="button"], [aria-label], span');
                                for (var i = 0; i < candidates.length; i++) {
                                    var el = candidates[i];
                                    if (!isVisible(el)) continue;
                                    var host = el.closest('button, [role="button"], [tabindex="0"], a, input, [data-sigil*="submit"]') || el;
                                    if (isDisabledBtn(host)) continue;
                                    var txt = (el.innerText || el.textContent || el.value || el.getAttribute('aria-label') || '').trim().toLowerCase();
                                    if (!txt || txt.length > 48) continue;
                                    if (
                                        txt === 'cancel' || txt === 'back' || txt === 'বাতিল' ||
                                        txt.indexOf('create new account') !== -1 || txt.indexOf('log in') !== -1 ||
                                        txt.indexOf('লগইন') !== -1 || txt.indexOf('email') !== -1 ||
                                        txt.indexOf('ইমেইল') !== -1 || txt.indexOf('already have') !== -1
                                    ) continue;
                                    if (
                                        txt === 'sign up' || txt === 'signup' || txt === 'register' ||
                                        txt === 'create account' || txt === 'agree & sign up' ||
                                        txt === 'সাইন আপ' || txt === 'সাইন-আপ' || txt === 'সাইনআপ' || txt === 'নিবন্ধন' ||
                                        txt.indexOf('sign up') !== -1 || txt.indexOf('signup') !== -1 ||
                                        txt.indexOf('create account') !== -1 ||
                                        txt.indexOf('সাইন আপ') !== -1 || txt.indexOf('সাইনআপ') !== -1 ||
                                        txt.indexOf('নিবন্ধন') !== -1 || txt.indexOf('অ্যাকাউন্ট তৈরি') !== -1
                                    ) {
                                        return host;
                                    }
                                }
                                return null;
                            }

                            function setSelectValue(selectElem, targetVal) {
                                if (!selectElem) return false;
                                var prev = selectElem.value;
                                var valStr = String(targetVal).trim();
                                var valInt = parseInt(valStr, 10);
                                var matched = false;

                                for (var i = 0; i < selectElem.options.length; i++) {
                                    var opt = selectElem.options[i];
                                    var optVal = (opt.value || '').trim();
                                    var optTxt = (opt.text || '').trim();
                                    if (optVal === valStr || optTxt === valStr || (valInt && parseInt(optVal, 10) === valInt)) {
                                        selectElem.selectedIndex = i;
                                        matched = true;
                                        break;
                                    }
                                }

                                if (!matched && selectElem.options.length > 1) {
                                    if (valInt && valInt > 1900 && selectElem.options.length > 20) {
                                        selectElem.selectedIndex = Math.min(selectElem.options.length - 1, 24);
                                    } else if (valInt >= 1 && valInt <= 12 && selectElem.options.length <= 13) {
                                        selectElem.selectedIndex = Math.min(selectElem.options.length - 1, valInt);
                                    } else {
                                        selectElem.selectedIndex = 1;
                                    }
                                    matched = true;
                                }

                                try {
                                    if (selectElem._valueTracker && typeof selectElem._valueTracker.setValue === 'function') {
                                        selectElem._valueTracker.setValue(prev);
                                    }
                                } catch (e) {}
                                selectElem.dispatchEvent(new Event('input', { bubbles: true }));
                                selectElem.dispatchEvent(new Event('change', { bubbles: true }));
                                return matched;
                            }

                            function findIdentifySearchButton() {
                                var direct = document.querySelectorAll('button[name="did_submit"], button[id="did_submit"], input[name="did_submit"], button[type="submit"], input[type="submit"]');
                                for (var d = 0; d < direct.length; d++) {
                                    if (!isVisible(direct[d])) continue;
                                    var dt = (direct[d].innerText || direct[d].textContent || direct[d].value || '').trim().toLowerCase();
                                    if (dt.indexOf('cancel') !== -1 || dt.indexOf('বাতিল') !== -1) continue;
                                    return direct[d];
                                }
                                var candidates = document.querySelectorAll('button, div[role="button"], a[role="button"], input[type="button"], span');
                                for (var i = 0; i < candidates.length; i++) {
                                    var el = candidates[i];
                                    if (!isVisible(el)) continue;
                                    var txt = (el.innerText || el.textContent || el.value || el.getAttribute('aria-label') || '').trim().toLowerCase();
                                    if (!txt) continue;
                                    if (
                                        txt.indexOf('cancel') !== -1 || txt.indexOf('বাতিল') !== -1 ||
                                        txt.indexOf('not you') !== -1 || txt.indexOf('create') !== -1
                                    ) continue;
                                    if (
                                        txt === 'search' || txt === 'খুঁজুন' || txt === 'অনুসন্ধান' || txt === 'সার্চ' ||
                                        txt === 'continue' || txt === 'চালিয়ে যান' || txt.indexOf('search') === 0
                                    ) {
                                        return el.closest('button, [role="button"], a, input') || el;
                                    }
                                }
                                return null;
                            }

                            function findCookieConsentAcceptButton() {
                                var btns = document.querySelectorAll('button, div[role="button"]');
                                for (var i = 0; i < btns.length; i++) {
                                    var b = btns[i];
                                    if (!isVisible(b)) continue;
                                    var txt = (b.innerText || b.textContent || b.getAttribute('aria-label') || '').trim().toLowerCase();
                                    if (
                                        txt === 'allow all cookies' ||
                                        txt === 'accept all cookies' ||
                                        txt === 'only allow essential cookies' ||
                                        txt === 'decline optional cookies' ||
                                        txt === 'accept all'
                                    ) {
                                        return b;
                                    }
                                }
                                return null;
                            }

                            function findGetStartedButton() {
                                var candidates = document.querySelectorAll('button, div[role="button"], a[role="button"], input[type="button"], a, span');
                                for (var i = 0; i < candidates.length; i++) {
                                    var el = candidates[i];
                                    if (!isVisible(el)) continue;
                                    var txt = (el.innerText || el.textContent || el.value || el.getAttribute('aria-label') || '').trim().toLowerCase();
                                    if (!txt || txt.length > 48) continue;
                                    if (
                                        txt.indexOf('log in') !== -1 || txt.indexOf('লগইন') !== -1 ||
                                        txt.indexOf('already have') !== -1 || txt.indexOf('cancel') !== -1 ||
                                        txt.indexOf('back') !== -1 || txt.indexOf('email') !== -1
                                    ) continue;
                                    if (
                                        txt === 'get started' || txt === 'শুরু করুন' ||
                                        txt === 'create new account' || txt === 'create account' ||
                                        txt === 'নতুন অ্যাকাউন্ট তৈরি করুন' || txt === 'নতুন অ্যাকাউন্ট তৈরি' ||
                                        txt === 'next' || txt === 'continue' ||
                                        txt === 'পরবর্তী' || txt === 'সামনে' || txt === 'এগিয়ে যান'
                                    ) {
                                        return el.closest('button, [role="button"], a, input') || el;
                                    }
                                }
                                return null;
                            }

                            function findSwitchToMobileButton() {
                                var candidates = document.querySelectorAll('button, div[role="button"], a[role="button"], a, span');
                                for (var i = 0; i < candidates.length; i++) {
                                    var el = candidates[i];
                                    if (!isVisible(el)) continue;
                                    var txt = (el.innerText || el.textContent || el.getAttribute('aria-label') || '').trim().toLowerCase();
                                    if (!txt || txt.length > 64) continue;
                                    if (
                                        txt.indexOf('sign up with mobile') !== -1 ||
                                        txt.indexOf('sign up with phone') !== -1 ||
                                        txt.indexOf('with mobile number') !== -1 ||
                                        txt.indexOf('mobile number instead') !== -1 ||
                                        txt.indexOf('use mobile number') !== -1 ||
                                        txt.indexOf('use phone number') !== -1 ||
                                        txt.indexOf('use mobile instead') !== -1 ||
                                        txt.indexOf('use phone instead') !== -1 ||
                                        txt.indexOf('use mobile') !== -1 ||
                                        txt.indexOf('মোবাইল নম্বর') !== -1 ||
                                        txt.indexOf('মোবাইল দিয়ে') !== -1 ||
                                        txt.indexOf('মোবাইল দিয়ে') !== -1 ||
                                        txt.indexOf('ফোন নম্বর') !== -1 ||
                                        txt.indexOf('ফোন দিয়ে') !== -1 ||
                                        txt.indexOf('ফোন দিয়ে') !== -1
                                    ) {
                                        return el.closest('button, [role="button"], a') || el;
                                    }
                                }
                                return null;
                            }

                            function runAutoSteps() {
                                if (window._rchubWaitingProxyForSignUp || window._rchubWaitingProxyForPhone) return;
                                var qCfg = window._rchubQualityConfig || {};
                                var baseStepCooldown = qCfg.stepCooldownMs || 360;
                                var baseClickDelay = qCfg.clickDelayMs || 140;
                                var stepCooldown = baseStepCooldown >= 300 ? (baseStepCooldown + Math.floor(Math.random() * 220)) : baseStepCooldown;
                                var clickDelay = baseClickDelay >= 120 ? (baseClickDelay + Math.floor(Math.random() * 180)) : baseClickDelay;
                                var pauseErr = qCfg.pauseErrorMs || 1100;
                                var now = Date.now();
                                if (window._rchubPageMountedAt && (now - window._rchubPageMountedAt) < 550) return;
                                if (now - lastActionTime < stepCooldown) return;

                                var cookieBtn = findCookieConsentAcceptButton();
                                if (cookieBtn && !window._rchubCookieClicked) {
                                    window._rchubCookieClicked = true;
                                    lastActionTime = now;
                                    triggerClick(cookieBtn);
                                    return;
                                }

                                var curUrl = (window.location && window.location.href ? window.location.href : '').toLowerCase();
                                var inIdentifyStage = !!(window._rchubIsIdentifyMode || curUrl.indexOf('/login/identify') !== -1 || curUrl.indexOf('/recover') !== -1);
                                if (inIdentifyStage) {
                                    if (window._rchubAllocatedPhone && !window._rchubWaitingNewNumber) {
                                        var idInput = findVisibleInput('input[name="email"], input[id="identify_email"], input[type="tel"], input[type="text"], input[placeholder*="mobile" i], input[placeholder*="phone" i], input[placeholder*="email" i], input[placeholder*="নম্বর" i], input[aria-label*="mobile" i], input[aria-label*="phone" i], input[aria-label*="নম্বর" i]');
                                        if (idInput) {
                                            var idTargetDigits = digitsOnly(window._rchubAllocatedPhone);
                                            var idCurDigits = digitsOnly(idInput.value);
                                            if (idTargetDigits ? (idCurDigits !== idTargetDigits) : (idInput.value !== window._rchubAllocatedPhone)) {
                                                setInputVal(idInput, window._rchubAllocatedPhone);
                                            }
                                            var idFilledDigits = digitsOnly(idInput.value);
                                            var idIsFilled = idTargetDigits ? (idFilledDigits === idTargetDigits) : (idInput.value === window._rchubAllocatedPhone);
                                            if (idIsFilled && window._rchubIdentifySubmittedFor !== window._rchubAllocatedPhone && !window._rchubIdentifySearchSubmitted) {
                                                var searchBtn = findIdentifySearchButton();
                                                if (searchBtn) {
                                                    var blankTxt = ((document.body && document.body.innerText) ? document.body.innerText : '').replace(/\s+/g, ' ').toLowerCase();
                                                    window._rchubBlankCreateCount = (blankTxt.match(/create\s+(?:a\s+|new\s+)?account|অ্যাকাউন্ট\s*তৈরি|নতুন\s*অ্যাকাউন্ট/g) || []).length;
                                                    window._rchubHadCreateOnBlank = window._rchubBlankCreateCount > 0;
                                                    window._rchubIdentifySubmittedFor = window._rchubAllocatedPhone;
                                                    window._rchubIdentifySearchSubmitted = true;
                                                    window._rchubIdentifyClickedAt = now;
                                                    window._rchubPauseErrorUntil = Date.now() + pauseErr;
                                                    lastActionTime = now;
                                                    if (window.RchubBridge) {
                                                        window.RchubBridge.onIdentifySearchSubmitted();
                                                    }
                                                    setTimeout(function() { triggerClick(searchBtn); }, clickDelay);
                                                }
                                            } else if (
                                                idIsFilled &&
                                                window._rchubIdentifySearchSubmitted &&
                                                !window._rchubResultLocked &&
                                                (now - (window._rchubIdentifyClickedAt || 0)) >= 3200
                                            ) {
                                                var retrySearchBtn = findIdentifySearchButton();
                                                if (retrySearchBtn && !isDisabledBtn(retrySearchBtn)) {
                                                    window._rchubIdentifyClickedAt = now;
                                                    lastActionTime = now;
                                                    dispatchDomClickSequence(retrySearchBtn, 0, 0);
                                                }
                                            }
                                        }
                                    }
                                    return;
                                }

                                // Registration page auto-fill (/reg/?)
                                if (!hasVisibleFormInput() && (curUrl.indexOf('/reg') !== -1 || curUrl.indexOf('/r.php') !== -1) && !findSignUpButton()) {
                                    if (!window._rchubLastIntroClickAt || (now - window._rchubLastIntroClickAt) > 1500) {
                                        var startBtn = findGetStartedButton();
                                        if (startBtn) {
                                            window._rchubLastIntroClickAt = now;
                                            window._rchubPauseErrorUntil = Date.now() + pauseErr;
                                            lastActionTime = now;
                                            setTimeout(function() { triggerClick(startBtn); }, clickDelay);
                                            return;
                                        }
                                    }
                                }

                                var hasPhoneOnScreen = false;
                                var phoneFilledDone = false;
                                var phoneNeedsFill = false;
                                var phoneInput = findVisibleRegPhoneInput();
                                if (!phoneInput) {
                                    var emailOnlyInput = findVisibleInput('input[type="email"], input[placeholder*="email" i], input[aria-label*="email" i], input[placeholder*="ইমেইল"], input[aria-label*="ইমেইল"]');
                                    var canRetryMobileSwitch = !window._rchubMobileSwitchClicked || (now - (window._rchubMobileSwitchClickedAt || 0)) > 2600;
                                    if (emailOnlyInput && canRetryMobileSwitch) {
                                        var switchMobileBtn = findSwitchToMobileButton();
                                        if (switchMobileBtn) {
                                            window._rchubMobileSwitchClicked = true;
                                            window._rchubMobileSwitchClickedAt = now;
                                            window._rchubPauseErrorUntil = Date.now() + pauseErr;
                                            lastActionTime = now;
                                            triggerClick(switchMobileBtn);
                                            return;
                                        }
                                    }
                                }
                                if (phoneInput) {
                                    hasPhoneOnScreen = true;
                                    lockPhoneInputManual(phoneInput);
                                    if (!window._rchubAllocatedPhone && !window._rchubWaitingNewNumber && !window._rchubPhoneRequestSent) {
                                        window._rchubPhoneRequestSent = true;
                                        if (window.RchubBridge && typeof window.RchubBridge.onPhoneFieldReached === 'function') {
                                            window.RchubBridge.onPhoneFieldReached();
                                        }
                                    }
                                    if (window._rchubAllocatedPhone && !window._rchubWaitingNewNumber) {
                                        var targetDigits = digitsOnly(window._rchubAllocatedPhone);
                                        var currentDigits = digitsOnly(phoneInput.value);
                                        if (targetDigits ? (currentDigits !== targetDigits) : (phoneInput.value !== window._rchubAllocatedPhone)) {
                                            setPhoneInputVal(phoneInput, window._rchubAllocatedPhone);
                                        }
                                        var filledDigits = digitsOnly(phoneInput.value);
                                        var isFilled = targetDigits ? (filledDigits === targetDigits) : (phoneInput.value === window._rchubAllocatedPhone);
                                        if (isFilled) {
                                            phoneFilledDone = true;
                                            if (window._rchubPhoneSubmittedFor !== window._rchubAllocatedPhone) {
                                                phoneNeedsFill = true;
                                            }
                                        }
                                    }
                                }

                                // 1. Name Step (supports both First+Last and single Full Name input)
                                var fnameInput = findVisibleInput('input[name="firstname"], input[id="firstname"], input[name*="first" i]');
                                var lnameInput = findVisibleInput('input[name="lastname"], input[id="lastname"], input[name*="last" i]');
                                var fullNameInput = (!fnameInput && !lnameInput) ? findVisibleInput('input[name*="fullname" i], input[name*="full_name" i], input[placeholder*="full name" i], input[aria-label*="full name" i], input[placeholder*="আপনার নাম"], input[aria-label*="আপনার নাম"]') : null;
                                var nameReadyToAdvance = false;
                                var hasNameOnScreen = !!((fnameInput && lnameInput) || fullNameInput);
                                var nameFilled = !hasNameOnScreen;
                                if (fnameInput && lnameInput) {
                                    if (!fnameInput.value) setInputVal(fnameInput, fName);
                                    if (!lnameInput.value) setInputVal(lnameInput, lName);
                                    nameFilled = !!(fnameInput.value && lnameInput.value);
                                    if (nameFilled && !hasPhoneOnScreen) {
                                        nameReadyToAdvance = true;
                                    }
                                } else if (fullNameInput) {
                                    if (!fullNameInput.value) setInputVal(fullNameInput, fName + ' ' + lName);
                                    nameFilled = !!fullNameInput.value;
                                    if (nameFilled && !hasPhoneOnScreen) {
                                        nameReadyToAdvance = true;
                                    }
                                }

                                function pickNewAdultDob() {
                                    var yr = 1991 + Math.floor(Math.random() * 11);
                                    var mo = 1 + Math.floor(Math.random() * 12);
                                    var dy = 1 + Math.floor(Math.random() * 28);
                                    bYear = String(yr);
                                    bMonth = String(mo);
                                    bDay = String(dy);
                                    bAge = String(2026 - yr);
                                }

                                function findBirthdaySelects() {
                                    var daySel = document.querySelector('select[name="birthday_day"], select[id="day"], select[name="day"], select[aria-label*="day" i], select[aria-label*="দিন"]');
                                    var monthSel = document.querySelector('select[name="birthday_month"], select[id="month"], select[name="month"], select[aria-label*="month" i], select[aria-label*="মাস"]');
                                    var yearSel = document.querySelector('select[name="birthday_year"], select[id="year"], select[name="year"], select[aria-label*="year" i], select[aria-label*="বছর"]');
                                    if (!(daySel && monthSel && yearSel)) {
                                        var allSels = [];
                                        var rawSels = document.querySelectorAll('select');
                                        for (var si = 0; si < rawSels.length; si++) {
                                            if (isVisible(rawSels[si])) allSels.push(rawSels[si]);
                                        }
                                        if (allSels.length >= 3) {
                                            for (var sj = 0; sj < allSels.length; sj++) {
                                                var candSel = allSels[sj];
                                                if (!yearSel && candSel.options.length > 35) yearSel = candSel;
                                                else if (!monthSel && candSel.options.length >= 12 && candSel.options.length <= 14) monthSel = candSel;
                                                else if (!daySel && candSel.options.length >= 28 && candSel.options.length <= 35) daySel = candSel;
                                            }
                                        }
                                    }
                                    if (daySel && monthSel && yearSel && (isVisible(yearSel) || isVisible(daySel) || isVisible(monthSel))) {
                                        return { day: daySel, month: monthSel, year: yearSel };
                                    }
                                    return null;
                                }

                                function findBirthdayInputs() {
                                    var dateEl = findVisibleInput('input[type="date"], input[name="birthday"], input[name*="birth" i], input[id*="birthday" i], input[aria-label*="birthday" i], input[aria-label*="date of birth" i], input[placeholder*="birthday" i], input[placeholder*="জন্ম"]');
                                    var dayEl = findVisibleInput('input[name="birthday_day"], input[name="day"], input[id="day"], input[aria-label*="day" i], input[placeholder*="day" i], input[aria-label*="দিন"], input[placeholder*="দিন"]');
                                    var monthEl = findVisibleInput('input[name="birthday_month"], input[name="month"], input[id="month"], input[aria-label*="month" i], input[placeholder*="month" i], input[aria-label*="মাস"], input[placeholder*="মাস"]');
                                    var yearEl = findVisibleInput('input[name="birthday_year"], input[name="year"], input[id="year"], input[aria-label*="year" i], input[placeholder*="year" i], input[aria-label*="বছর"], input[placeholder*="বছর"]');
                                    var ageEl = findVisibleInput('input[name="age"], input[name*="age" i], input[type="tel"][placeholder*="age" i], input[type="number"][placeholder*="age" i], input[placeholder*="বয়স"], input[placeholder*="বয়স"]');
                                    return {
                                        dateEl: dateEl,
                                        dayEl: dayEl,
                                        monthEl: monthEl,
                                        yearEl: yearEl,
                                        ageEl: ageEl
                                    };
                                }

                                function hasBirthdayControlsVisible() {
                                    if (findBirthdaySelects()) return true;
                                    var inp = findBirthdayInputs();
                                    return !!(inp.dateEl || (inp.dayEl && inp.monthEl && inp.yearEl) || inp.ageEl);
                                }

                                function applyBirthdayValues(forceUpdate) {
                                    var applied = false;
                                    var dobKey = bYear + '-' + bMonth + '-' + bDay;
                                    var sels = findBirthdaySelects();
                                    if (sels) {
                                        var currentYearNum = parseInt(sels.year.value || '0', 10);
                                        if (forceUpdate || !currentYearNum || currentYearNum > 2006 || window._rchubDobAppliedKey !== dobKey) {
                                            setSelectValue(sels.day, bDay);
                                            setSelectValue(sels.month, bMonth);
                                            setSelectValue(sels.year, bYear);
                                            window._rchubDobAppliedKey = dobKey;
                                        }
                                        applied = true;
                                    }

                                    var inp = findBirthdayInputs();
                                    var mPadded = bMonth.length === 1 ? '0' + bMonth : bMonth;
                                    var dPadded = bDay.length === 1 ? '0' + bDay : bDay;
                                    if (inp.dateEl) {
                                        if (forceUpdate || !inp.dateEl.value || window._rchubDobAppliedKey !== dobKey) {
                                            var ph = (inp.dateEl.getAttribute('placeholder') || '').toLowerCase();
                                            var fmtVal = (inp.dateEl.type !== 'date' && ph.indexOf('dd/mm') !== -1)
                                                ? (dPadded + '/' + mPadded + '/' + bYear)
                                                : (inp.dateEl.type !== 'date' && ph.indexOf('mm/dd') !== -1)
                                                    ? (mPadded + '/' + dPadded + '/' + bYear)
                                                    : (bYear + '-' + mPadded + '-' + dPadded);
                                            setInputVal(inp.dateEl, fmtVal);
                                            window._rchubDobAppliedKey = dobKey;
                                        }
                                        applied = true;
                                    }

                                    if (inp.dayEl && inp.monthEl && inp.yearEl) {
                                        if (forceUpdate || !inp.dayEl.value || !inp.monthEl.value || !inp.yearEl.value || window._rchubDobAppliedKey !== dobKey) {
                                            setInputVal(inp.dayEl, dPadded);
                                            setInputVal(inp.monthEl, mPadded);
                                            setInputVal(inp.yearEl, bYear);
                                            window._rchubDobAppliedKey = dobKey;
                                        }
                                        applied = true;
                                    }

                                    if (inp.ageEl) {
                                        if (forceUpdate || !inp.ageEl.value || parseInt(inp.ageEl.value, 10) < 18 || window._rchubDobAppliedKey !== dobKey) {
                                            setInputVal(inp.ageEl, bAge);
                                            window._rchubDobAppliedKey = dobKey;
                                        }
                                        applied = true;
                                    }

                                    return applied;
                                }

                                // 2 & 3. Birthday / Date of Birth / Age Step (18+)
                                var bdayReadyToAdvance = false;
                                var hasBirthdayOnScreen = applyBirthdayValues(false);
                                if (hasBirthdayOnScreen) {
                                    if (!hasPhoneOnScreen) {
                                        bdayReadyToAdvance = true;
                                    }
                                } else {
                                    window._rchubBirthdaySubmitted = false;
                                }

                                // 4. Gender Step (randomly pick Female/Male and advance)
                                var genderReadyToAdvance = false;
                                var genderSelected = false;
                                var genderRadios = document.querySelectorAll('input[type="radio"][name="sex"], input[type="radio"][name*="sex" i], input[type="radio"][name*="gender" i]');
                                var visibleRadios = [];
                                for (var g = 0; g < genderRadios.length; g++) {
                                    var r = genderRadios[g];
                                    var rHost = r.closest('label, div, li') || r;
                                    if (isVisible(r) || isVisible(rHost)) {
                                        visibleRadios.push(r);
                                    }
                                }
                                if (visibleRadios.length > 0) {
                                    var anyChecked = false;
                                    for (var g2 = 0; g2 < visibleRadios.length; g2++) {
                                        if (visibleRadios[g2].checked) { anyChecked = true; break; }
                                    }
                                    if (!anyChecked) {
                                        var stdRadios = [];
                                        for (var g3 = 0; g3 < visibleRadios.length; g3++) {
                                            var cand = visibleRadios[g3];
                                            var candVal = String(cand.value || '').trim();
                                            var candLbl = ((cand.closest('label') || cand.parentElement || cand).innerText || '').toLowerCase();
                                            if (candVal !== '-1' && candLbl.indexOf('custom') === -1 && candLbl.indexOf('কাস্টম') === -1) {
                                                stdRadios.push(cand);
                                            }
                                        }
                                        var pool = stdRadios.length > 0 ? stdRadios : visibleRadios;
                                        var pick = pool[Math.floor(Math.random() * pool.length)];
                                        var clickTarget = pick.closest('label') || pick;
                                        pick.checked = true;
                                        pick.dispatchEvent(new Event('input', { bubbles: true }));
                                        pick.dispatchEvent(new Event('change', { bubbles: true }));
                                        try { triggerClick(clickTarget); } catch(e){}
                                    }
                                    genderSelected = true;
                                } else {
                                    var genderSelect = document.querySelector('select[name="sex"], select[name*="gender" i]');
                                    if (isVisible(genderSelect) && genderSelect.options.length > 1) {
                                        var curVal = String(genderSelect.value || '').trim();
                                        if (!curVal || curVal === '0' || curVal === '-1') {
                                            var validIdx = [];
                                            for (var si = 0; si < genderSelect.options.length; si++) {
                                                var ov = String(genderSelect.options[si].value || '').trim();
                                                var ot = (genderSelect.options[si].text || '').toLowerCase();
                                                if (ov && ov !== '0' && ov !== '-1' && ot.indexOf('custom') === -1 && ot.indexOf('select') === -1) {
                                                    validIdx.push(si);
                                                }
                                            }
                                            if (validIdx.length > 0) {
                                                genderSelect.selectedIndex = validIdx[Math.floor(Math.random() * validIdx.length)];
                                                genderSelect.dispatchEvent(new Event('input', { bubbles: true }));
                                                genderSelect.dispatchEvent(new Event('change', { bubbles: true }));
                                            }
                                        }
                                        genderSelected = !!(genderSelect.value && genderSelect.value !== '0');
                                    } else {
                                        var roleRadios = document.querySelectorAll('[role="radio"]');
                                        var validRoleRadios = [];
                                        var roleChecked = false;
                                        for (var rr = 0; rr < roleRadios.length; rr++) {
                                            var rel = roleRadios[rr];
                                            if (!isVisible(rel)) continue;
                                            var rtxt = (rel.innerText || rel.textContent || rel.getAttribute('aria-label') || '').trim().toLowerCase();
                                            if (rtxt.indexOf('female') !== -1 || rtxt.indexOf('male') !== -1 || rtxt.indexOf('মহিলা') !== -1 || rtxt.indexOf('নারী') !== -1 || rtxt.indexOf('পুরুষ') !== -1) {
                                                validRoleRadios.push(rel);
                                                if (rel.getAttribute('aria-checked') === 'true') {
                                                    roleChecked = true;
                                                }
                                            }
                                        }
                                        if (validRoleRadios.length > 0) {
                                            if (!roleChecked) {
                                                var rolePick = validRoleRadios[Math.floor(Math.random() * validRoleRadios.length)];
                                                triggerClick(rolePick);
                                            }
                                            genderSelected = true;
                                        }
                                    }
                                }

                                if (genderSelected) {
                                    genderReadyToAdvance = true;
                                } else {
                                    window._rchubGenderSubmitted = false;
                                }

                                // 5. Password Step (auto-fill configured password when visible & advance/Sign Up)
                                var hasPassOnScreen = false;
                                var passFilledDone = false;
                                var passInput = findVisibleInput('input[type="password"], input[name="reg_passwd__"], input[autocomplete="new-password"], input[name*="passwd" i], input[name*="pass" i], input[id*="pass" i], input[placeholder*="password" i], input[placeholder*="পাসওয়ার্ড"], input[placeholder*="পাসওয়ার্ড"], input[aria-label*="password" i], input[aria-label*="পাসওয়ার্ড"], input[aria-label*="পাসওয়ার্ড"]');
                                if (passInput) {
                                    hasPassOnScreen = true;
                                    if (window._rchubPassword) {
                                        if (passInput.value !== window._rchubPassword) {
                                            setInputVal(passInput, window._rchubPassword);
                                        }
                                        if (passInput.value === window._rchubPassword) {
                                            passFilledDone = true;
                                        }
                                    }
                                }

                                // 6. OTP Confirmation Step (checked BEFORE final Sign Up so code screen never triggers Sign Up)
                                var hasOtpOnScreen = false;
                                var otpFilledDone = false;
                                if (!hasPhoneOnScreen && !hasPassOnScreen) {
                                    var otpInput = findVisibleInput('input[name="code"], input[name="n"], input[autocomplete="one-time-code"], input[name*="code" i], input[id*="code" i], input[placeholder*="code" i], input[placeholder*="কোড"], input[aria-label*="code" i], input[aria-label*="কোড"]');
                                    if (otpInput) {
                                        hasOtpOnScreen = true;
                                        if (window._rchubOtp) {
                                            if (otpInput.value !== window._rchubOtp) {
                                                setInputVal(otpInput, window._rchubOtp);
                                            }
                                            if (otpInput.value === window._rchubOtp) {
                                                otpFilledDone = true;
                                            }
                                        }
                                    }
                                }

                                // 7. Final Sign Up confirmation screen after Password step (works even if page reloaded)
                                var hasGenderOnScreen = (visibleRadios.length > 0 || (isVisible(genderSelect) && genderSelect.options.length > 1) || validRoleRadios.length > 0);
                                var finalSignUpReady = false;
                                if (!hasPhoneOnScreen && !hasPassOnScreen && !hasOtpOnScreen && !hasNameOnScreen && !hasBirthdayOnScreen && !hasGenderOnScreen) {
                                    if (findSignUpButton()) {
                                        finalSignUpReady = true;
                                    }
                                }

                                var stepKey = '';
                                if (otpFilledDone) stepKey = 'otp:' + (window._rchubOtp || '');
                                else if (finalSignUpReady) stepKey = 'signup';
                                else if (passFilledDone) stepKey = 'pass:' + (window._rchubPassword || '');
                                else if (phoneFilledDone) stepKey = 'phone:' + (window._rchubAllocatedPhone || '');
                                else if (genderReadyToAdvance) stepKey = 'gender';
                                else if (bdayReadyToAdvance) stepKey = 'bday';
                                else if (nameReadyToAdvance) stepKey = 'name';

                                var retryWaitMs = Math.max(2600, pauseErr + 1200);
                                var canClickThisStep = !!stepKey && (
                                    window._rchubLastStepKey !== stepKey ||
                                    (now - (window._rchubLastStepClickAt || 0)) >= retryWaitMs
                                );
                                if (finalSignUpReady && window._rchubSignUpClicked) {
                                    canClickThisStep = false;
                                }
                                if (phoneNeedsFill && phoneFilledDone && window._rchubLastStepKey !== ('phone:' + (window._rchubAllocatedPhone || ''))) {
                                    canClickThisStep = true;
                                }

                                var allVisibleInputsReady = nameFilled &&
                                    (!hasGenderOnScreen || genderSelected) &&
                                    (!hasPhoneOnScreen || phoneFilledDone) &&
                                    (!hasPassOnScreen || passFilledDone) &&
                                    (!hasOtpOnScreen || otpFilledDone);

                                if (canClickThisStep && allVisibleInputsReady) {
                                    var btn = finalSignUpReady ? findSignUpButton() : findNextButton();
                                    if (btn) {
                                        var triggersSignUpProxy = finalSignUpReady || (passFilledDone && isSignUpActionButton(btn, false));
                                        window._rchubLastStepKey = stepKey;
                                        window._rchubLastStepClickAt = now;
                                        if (hasBirthdayOnScreen) {
                                            window._rchubBirthdaySubmitted = true;
                                            window._rchubPauseErrorUntil = Date.now() + pauseErr;
                                        }
                                        if (phoneFilledDone) {
                                            window._rchubPhoneSubmittedFor = window._rchubAllocatedPhone;
                                            window._rchubPauseErrorUntil = Date.now() + pauseErr;
                                        }
                                        if (genderReadyToAdvance) {
                                            window._rchubGenderSubmitted = true;
                                        }
                                        if (passFilledDone) {
                                            window._rchubPassSubmittedFor = window._rchubPassword;
                                            window._rchubPauseErrorUntil = Date.now() + pauseErr;
                                        }
                                        if (finalSignUpReady) {
                                            window._rchubSignUpClicked = true;
                                            window._rchubPauseErrorUntil = Date.now() + pauseErr + 300;
                                        }
                                        if (otpFilledDone) {
                                            window._rchubOtpSubmittedFor = window._rchubOtp;
                                            window._rchubPauseErrorUntil = Date.now() + pauseErr;
                                        }
                                        lastActionTime = now;
                                        if (triggersSignUpProxy) {
                                            window._rchubSignUpClicked = true;
                                            window._rchubWaitingProxyForSignUp = true;
                                            window._rchubPendingSignUpBtn = btn;
                                            window._rchubConfirmSignUpClick = function() {
                                                if (!window._rchubWaitingProxyForSignUp) return;
                                                window._rchubWaitingProxyForSignUp = false;
                                                window._rchubManualSignUpDone = true;
                                                var savedBtn = window._rchubPendingSignUpBtn;
                                                window._rchubPendingSignUpBtn = null;
                                                var targetBtn = (savedBtn && document.contains(savedBtn) && isVisible(savedBtn) && !isDisabledBtn(savedBtn))
                                                    ? savedBtn
                                                    : (findSignUpButton() || findNextButton());
                                                window._rchubLastStepClickAt = Date.now();
                                                window._rchubPauseErrorUntil = Date.now() + pauseErr + 500;
                                                if (targetBtn) {
                                                    triggerClick(targetBtn, true);
                                                }
                                            };
                                            if (window.RchubBridge && typeof window.RchubBridge.onBeforeSignUpClick === 'function') {
                                                window.RchubBridge.onBeforeSignUpClick();
                                                setTimeout(function() {
                                                    if (window._rchubWaitingProxyForSignUp && window._rchubConfirmSignUpClick) {
                                                        window._rchubConfirmSignUpClick();
                                                    }
                                                }, 6000);
                                            } else {
                                                window._rchubConfirmSignUpClick();
                                            }
                                            return;
                                        }
                                        setTimeout(function() { triggerClick(btn, false); }, clickDelay);
                                        return;
                                    }
                                }
                            }

                            if (!window._rchubManualSignUpHooked) {
                                window._rchubManualSignUpHooked = true;
                                document.addEventListener('click', function(ev) {
                                    if (window._rchubSkipNextManualHook) {
                                        window._rchubSkipNextManualHook = false;
                                        return;
                                    }
                                    if (window._rchubIsIdentifyStage) return;
                                    if (window._rchubSignUpClicked || window._rchubWaitingProxyForSignUp || window._rchubManualSignUpDone) return;
                                    var btnTarget = ev.target && ev.target.closest ? ev.target.closest('button, [role="button"], input[type="submit"], a[role="button"]') : null;
                                    if (!btnTarget || !isVisible(btnTarget)) return;
                                    if (isSignUpActionButton(btnTarget, false)) {
                                        ev.preventDefault();
                                        ev.stopPropagation();
                                        if (typeof ev.stopImmediatePropagation === 'function') ev.stopImmediatePropagation();
                                        window._rchubSignUpClicked = true;
                                        window._rchubWaitingProxyForSignUp = true;
                                        window._rchubPendingSignUpBtn = btnTarget;
                                        window._rchubConfirmSignUpClick = function() {
                                            if (!window._rchubWaitingProxyForSignUp) return;
                                            window._rchubWaitingProxyForSignUp = false;
                                            window._rchubManualSignUpDone = true;
                                            var savedBtn = window._rchubPendingSignUpBtn;
                                            window._rchubPendingSignUpBtn = null;
                                            var b = (savedBtn && document.contains(savedBtn) && isVisible(savedBtn)) ? savedBtn : findSignUpButton();
                                            if (b) triggerClick(b);
                                        };
                                        if (window.RchubBridge && typeof window.RchubBridge.onBeforeSignUpClick === 'function') {
                                            window.RchubBridge.onBeforeSignUpClick();
                                            setTimeout(function() {
                                                if (window._rchubWaitingProxyForSignUp && window._rchubConfirmSignUpClick) {
                                                    window._rchubConfirmSignUpClick();
                                                }
                                            }, 6000);
                                        } else {
                                            window._rchubConfirmSignUpClick();
                                        }
                                    }
                                }, true);
                            }

                            var tickCount = 0;
                            var invalidNumberPatterns = [
                                'invalid phone',
                                'invalid mobile',
                                'invalid number',
                                'number is invalid',
                                'phone is invalid',
                                'mobile is invalid',
                                'phone number is invalid',
                                'mobile number is invalid',
                                'number isn\'t valid',
                                'number is not valid',
                                'phone number isn\'t valid',
                                'mobile number isn\'t valid',
                                'looks invalid',
                                'not a valid phone',
                                'not a valid mobile',
                                'not a valid number',
                                'isn\'t a valid phone',
                                'isn\'t a valid mobile',
                                'isn\'t a valid number',
                                'enter a valid phone',
                                'enter a valid mobile',
                                'enter a valid number',
                                'please enter a valid',
                                'incorrect phone',
                                'incorrect mobile',
                                'incorrect number',
                                'wrong number',
                                'wrong phone',
                                'check your mobile',
                                'check your phone',
                                'check your number',
                                'check the number',
                                'unable to verify phone',
                                'unable to verify your phone',
                                'couldn\'t verify this number',
                                'could not verify this number',
                                'cannot use this number',
                                'can\'t use this number',
                                'number cannot be used',
                                'already associated',
                                'already in use',
                                'another account is using',
                                'সঠিক নম্বর',
                                'সঠিক নাম্বার',
                                'সঠিক মোবাইল',
                                'বৈধ নয়',
                                'বৈধ নয়',
                                'অবৈধ নম্বর',
                                'অবৈধ নাম্বার',
                                'অবৈধ মোবাইল',
                                'ভুল নম্বর',
                                'ভুল নাম্বার',
                                'ভুল মোবাইল'
                            ];

                            function findVisibleRegPhoneInput() {
                                return findVisibleInput('input[type="tel"], input[name="reg_email__"], input[name="reg_email"], input[name*="contact" i], input[name*="phone" i], input[name*="mobile" i], input[id="contact_point"], input[id*="contact" i], input[id*="phone" i], input[id*="mobile" i], input[autocomplete="tel"], input[inputmode="tel"], input[placeholder*="mobile" i], input[placeholder*="phone" i], input[placeholder*="মোবাইল" i], input[placeholder*="নম্বর" i], input[placeholder*="নাম্বার" i], input[aria-label*="mobile" i], input[aria-label*="phone" i], input[aria-label*="মোবাইল" i], input[aria-label*="নম্বর" i], input[aria-label*="নাম্বার" i]');
                            }

                            function isIdentifyFreshPhrase(norm) {
                                return (
                                    norm.indexOf('please try again or create an account') !== -1 ||
                                    norm.indexOf('try again with other information') !== -1 ||
                                    norm.indexOf('try again with another') !== -1
                                );
                            }

                            function hasIdentifyRateLimitOrBlock(norm) {
                                if (!norm) return false;
                                return (
                                    norm.indexOf('rate limit') !== -1 ||
                                    norm.indexOf('account limit') !== -1 ||
                                    norm.indexOf('daily limit') !== -1 ||
                                    norm.indexOf('limit reached') !== -1 ||
                                    norm.indexOf('limit exceeded') !== -1 ||
                                    norm.indexOf('reached the limit') !== -1 ||
                                    norm.indexOf('reached a limit') !== -1 ||
                                    norm.indexOf('we limit') !== -1 ||
                                    norm.indexOf('limit how often') !== -1 ||
                                    norm.indexOf('too many requests') !== -1 ||
                                    norm.indexOf('too many attempts') !== -1 ||
                                    norm.indexOf("you've tried too many") !== -1 ||
                                    norm.indexOf('slow down') !== -1 ||
                                    norm.indexOf('temporarily blocked') !== -1 ||
                                    norm.indexOf('temporarily restricted') !== -1 ||
                                    norm.indexOf('action blocked') !== -1 ||
                                    norm.indexOf('blocked from') !== -1 ||
                                    norm.indexOf("you can't use this feature") !== -1 ||
                                    /\blimit\b/.test(norm) ||
                                    norm.indexOf('লিমিট') !== -1 ||
                                    norm.indexOf('সীমা') !== -1 ||
                                    norm.indexOf('সাময়িকভাবে ব্লক') !== -1
                                );
                            }

                            function isIdentifyDisabledOrCheckpoint(norm, curHref) {
                                var h = (curHref || '').toLowerCase();
                                if (hasIdentifyRateLimitOrBlock(norm)) return false;
                                if (
                                    h.indexOf('/checkpoint/') !== -1 ||
                                    h.indexOf('/disabled') !== -1 ||
                                    h.indexOf('account_disabled') !== -1 ||
                                    h.indexOf('/locked') !== -1
                                ) {
                                    return true;
                                }
                                if (!norm) return false;
                                var disabledPats = [
                                    'your account has been disabled',
                                    'account has been disabled',
                                    'we disabled your account',
                                    'disabled your account',
                                    'account disabled',
                                    'account is disabled',
                                    'permanently disabled',
                                    'your account has been suspended',
                                    'account has been suspended',
                                    'we suspended your account',
                                    'suspended your account',
                                    'account is suspended',
                                    'account suspended',
                                    'your account has been locked',
                                    'account has been locked',
                                    'account locked',
                                    '180 days',
                                    'days left to appeal',
                                    'disagree with decision',
                                    'request a review',
                                    'confirm your identity',
                                    'অ্যাকাউন্ট বন্ধ',
                                    'অ্যাকাউন্টটি বন্ধ',
                                    'অ্যাকাউন্ট নিষ্ক্রিয়',
                                    'স্থগিত',
                                    'অ্যাকাউন্ট লক',
                                    'লক করা হয়েছে'
                                ];
                                for (var di = 0; di < disabledPats.length; di++) {
                                    if (norm.indexOf(disabledPats[di]) !== -1) return true;
                                }
                                return false;
                            }

                            function skipIdentifyDisabledAccount() {
                                window._rchubResultLocked = true;
                                window._rchubWaitingNewNumber = true;
                                if (window.RchubBridge) {
                                    window.RchubBridge.onIdentifyAccountFound();
                                }
                            }

                            function isHardFailReason(lowerTxt, inIdentify) {
                                if (!lowerTxt) return false;
                                var normHard = String(lowerTxt).replace(/[\u2018\u2019\u02BC]/g, "'").toLowerCase();
                                if (inIdentify && isIdentifyFreshPhrase(normHard)) return false;
                                if (inIdentify && isIdentifyDisabledOrCheckpoint(normHard, '')) return false;
                                var hardKeys = [
                                    'rate limit',
                                    'account limit',
                                    'daily limit',
                                    'creation limit',
                                    'sign up limit',
                                    'signup limit',
                                    'limit reached',
                                    'limit exceeded',
                                    'reached the limit',
                                    'reached a limit',
                                    'we limit',
                                    'limit how often',
                                    'too many requests',
                                    'too many attempts',
                                    "you've tried too many",
                                    'slow down',
                                    'temporarily blocked',
                                    'temporarily restricted',
                                    'action blocked',
                                    'blocked from',
                                    'temporarily unavailable',
                                    "you can't use this feature",
                                    "feature isn't available",
                                    "this page isn't available",
                                    "page isn't available",
                                    'account has been disabled',
                                    'account disabled',
                                    'we disabled your account',
                                    'account has been suspended',
                                    'suspended your account',
                                    '180 days',
                                    'sorry, something went wrong',
                                    'sorry something went wrong',
                                    'something went wrong',
                                    'there was a problem',
                                    'we ran into a problem',
                                    'having trouble',
                                    'unable to process',
                                    "couldn't process",
                                    'could not process',
                                    "couldn't create",
                                    'could not create',
                                    "can't create",
                                    'cannot create',
                                    'unable to create',
                                    'error creating',
                                    'try again later',
                                    'please try again',
                                    'try again',
                                    'session expired',
                                    "confirm you're human",
                                    'captcha',
                                    'suspicious activity',
                                    'automated behavior',
                                    'security check',
                                    'confirm your identity',
                                    'weak password',
                                    'password must be',
                                    'choose a more secure password',
                                    'choose a different name',
                                    'name is not allowed',
                                    'follow our name policy',
                                    'age requirement',
                                    'not eligible',
                                    'incorrect code',
                                    'invalid code',
                                    'wrong code',
                                    'code expired',
                                    'দুঃখিত',
                                    'কিছু ভুল হয়েছে',
                                    'কিছু একটা সমস্যা হয়েছে',
                                    'সমস্যা হয়েছে',
                                    'আবার চেষ্টা করুন',
                                    'পরে চেষ্টা করুন',
                                    'অ্যাকাউন্ট তৈরি করা যায়নি',
                                    'অ্যাকাউন্ট বন্ধ',
                                    'স্থগিত',
                                    'সীমা অতিক্রম',
                                    'লিমিট',
                                    'সীমা',
                                    'অনেকবার চেষ্টা',
                                    'সাময়িকভাবে ব্লক',
                                    'নিরাপত্তা যাচাই',
                                    'পরিচয় নিশ্চিত করুন',
                                    'সেশন মেয়াদোত্তীর্ণ',
                                    'কোডটি সঠিক নয়',
                                    'ভুল কোড'
                                ];
                                for (var i = 0; i < hardKeys.length; i++) {
                                    if (normHard.indexOf(hardKeys[i]) !== -1) return true;
                                }
                                return /\blimit\b/.test(normHard);
                            }

                            function isInvalidNumberReason(lowerTxt, phoneVisible) {
                                if (!lowerTxt) return false;
                                var norm = String(lowerTxt).replace(/[\u2018\u2019\u02BC]/g, "'").toLowerCase();
                                if (isHardFailReason(norm, false)) return false;
                                var mentionsOtherField = (
                                    norm.indexOf('password') !== -1 ||
                                    norm.indexOf('পাসওয়ার্ড') !== -1 ||
                                    norm.indexOf('পাসওয়ার্ড') !== -1 ||
                                    norm.indexOf('birthday') !== -1 ||
                                    norm.indexOf('date of birth') !== -1 ||
                                    norm.indexOf('birth date') !== -1 ||
                                    norm.indexOf('জন্ম') !== -1 ||
                                    norm.indexOf('first name') !== -1 ||
                                    norm.indexOf('last name') !== -1 ||
                                    norm.indexOf('surname') !== -1 ||
                                    norm.indexOf('full name') !== -1 ||
                                    norm.indexOf('confirmation code') !== -1 ||
                                    norm.indexOf('login code') !== -1
                                );
                                for (var i = 0; i < invalidNumberPatterns.length; i++) {
                                    if (norm.indexOf(invalidNumberPatterns[i]) !== -1) {
                                        return !mentionsOtherField;
                                    }
                                }
                                if (mentionsOtherField) return false;
                                if (norm.indexOf('try again') !== -1 &&
                                    norm.indexOf('number') === -1 &&
                                    norm.indexOf('phone') === -1 &&
                                    norm.indexOf('mobile') === -1 &&
                                    norm.indexOf('invalid') === -1 &&
                                    norm.indexOf('নম্বর') === -1 &&
                                    norm.indexOf('নাম্বার') === -1) {
                                    return false;
                                }
                                if (phoneVisible) {
                                    if (
                                        norm.indexOf('invalid') !== -1 ||
                                        norm.indexOf('valid') !== -1 ||
                                        norm.indexOf('wrong') !== -1 ||
                                        norm.indexOf('incorrect') !== -1 ||
                                        norm.indexOf('অবৈধ') !== -1 ||
                                        norm.indexOf('বৈধ') !== -1 ||
                                        norm.indexOf('সঠিক') !== -1 ||
                                        norm.indexOf('ভুল') !== -1
                                    ) {
                                        return true;
                                    }
                                }
                                return false;
                            }

                            var failPatterns = [
                                'sorry, something went wrong',
                                'sorry something went wrong',
                                'something went wrong',
                                'sorry, this feature',
                                "we're sorry",
                                'there was a problem',
                                'we ran into a problem',
                                'having trouble',
                                'please try again',
                                'try again later',
                                'try again',
                                'rate limit',
                                'account limit',
                                'reached the limit',
                                'reached a limit',
                                'we limit',
                                'limit how often',
                                'daily limit',
                                'creation limit',
                                'sign up limit',
                                'signup limit',
                                'limit reached',
                                'limit exceeded',
                                'slow down',
                                'too many attempts',
                                'too many requests',
                                "you've tried too many",
                                'temporarily blocked',
                                'temporarily restricted',
                                'action blocked',
                                'blocked from',
                                'temporarily unavailable',
                                "you can't use this feature",
                                "feature isn't available",
                                "this page isn't available",
                                "page isn't available",
                                "content isn't available",
                                "couldn't create",
                                'could not create',
                                "can't create",
                                'cannot create',
                                'unable to create',
                                'unable to process',
                                "couldn't process",
                                'could not process',
                                "couldn't register",
                                'your account has been disabled',
                                'account has been disabled',
                                'we disabled your account',
                                'account disabled',
                                'your account has been suspended',
                                'account has been suspended',
                                'we suspended your account',
                                'suspended your account',
                                '180 days',
                                'confirm your identity',
                                'we need more information',
                                'upload a photo',
                                'upload your id',
                                'take a selfie',
                                'video selfie',
                                'request a review',
                                'suspicious activity',
                                'automated behavior',
                                'security check',
                                "confirm you're human",
                                'enter the characters',
                                'captcha',
                                'there was an error',
                                'an error occurred',
                                'an error has occurred',
                                'unknown error',
                                'unexpected error',
                                'internal server error',
                                'error creating',
                                'registration error',
                                'registration failed',
                                'session expired',
                                'incorrect code',
                                'invalid code',
                                'wrong code',
                                'code expired',
                                'weak password',
                                'password must be',
                                'choose a more secure password',
                                'choose a different name',
                                'name is not allowed',
                                'follow our name policy',
                                'age requirement',
                                'not eligible',
                                'কিছু ভুল হয়েছে',
                                'কিছু একটা সমস্যা হয়েছে',
                                'অ্যাকাউন্ট তৈরি করা যায়নি',
                                'আবার চেষ্টা করুন',
                                'পরে চেষ্টা করুন',
                                'সমস্যা হয়েছে',
                                'দুঃখিত',
                                'অ্যাকাউন্ট বন্ধ',
                                'স্থগিত',
                                'সীমা অতিক্রম',
                                'লিমিট',
                                'সীমা',
                                'অনেকবার চেষ্টা',
                                'সাময়িকভাবে ব্লক',
                                'নিরাপত্তা যাচাই',
                                'পরিচয় নিশ্চিত করুন',
                                'সেশন মেয়াদোত্তীর্ণ',
                                'কোডটি সঠিক নয়',
                                'ভুল কোড',
                                'ত্রুটি'
                            ];

                            function failNow(reason) {
                                var cleanReason = (reason || 'Something went wrong').replace(/\s+/g, ' ').trim();
                                if (!cleanReason) cleanReason = 'Something went wrong';
                                window._rchubResultLocked = true;
                                window._rchubWaitingNewNumber = false;
                                if (window.RchubBridge) {
                                    window.RchubBridge.onFailureDetected(cleanReason.slice(0, 140));
                                }
                            }

                            function notifyInvalidNumber(reason) {
                                var cleanReason = (reason || 'Invalid phone number').replace(/\s+/g, ' ').trim();
                                if (!cleanReason) cleanReason = 'Invalid phone number';
                                var curHrefPre = (window.location && window.location.href ? window.location.href : '').toLowerCase();
                                var inIdPre = !!(window._rchubIsIdentifyMode || curHrefPre.indexOf('/login/identify') !== -1 || curHrefPre.indexOf('/recover') !== -1);
                                if (isHardFailReason(cleanReason, inIdPre)) {
                                    failNow(cleanReason);
                                    return;
                                }
                                var curHref = (window.location && window.location.href ? window.location.href : '').toLowerCase();
                                var inIdMode = !!(window._rchubIsIdentifyMode || curHref.indexOf('/login/identify') !== -1 || curHref.indexOf('/recover') !== -1);
                                var phoneStillVisible = !inIdMode && !!findVisibleRegPhoneInput();
                                window._rchubWaitingNewNumber = true;
                                window._rchubAllocatedPhone = null;
                                window._rchubPhoneSubmittedFor = null;
                                window._rchubPauseErrorUntil = Date.now() + 2400;
                                if (phoneStillVisible && window.RchubBridge && typeof window.RchubBridge.onPhoneStepInvalidNumber === 'function') {
                                    window._rchubResultLocked = false;
                                    window.RchubBridge.onPhoneStepInvalidNumber(cleanReason.slice(0, 140));
                                } else if (window.RchubBridge && typeof window.RchubBridge.onInvalidNumberDetected === 'function') {
                                    window._rchubResultLocked = true;
                                    window.RchubBridge.onInvalidNumberDetected(cleanReason.slice(0, 140));
                                } else {
                                    failNow(cleanReason);
                                }
                            }

                            function isRedCssColor(cssVal) {
                                if (!cssVal) return false;
                                var m = /rgba?\(\s*(\d+)\s*,\s*(\d+)\s*,\s*(\d+)(?:\s*,\s*([0-9.]+))?\s*\)/i.exec(cssVal);
                                if (!m) return false;
                                var r = parseInt(m[1], 10);
                                var g = parseInt(m[2], 10);
                                var b = parseInt(m[3], 10);
                                var a = m[4] !== undefined ? parseFloat(m[4]) : 1.0;
                                if (isNaN(a) || a < 0.25) return false;
                                return r >= 145 && g <= 115 && b <= 115 && (r - Math.max(g, b)) >= 55;
                            }

                            function extractContainerMessage(el) {
                                var cur = el;
                                for (var step = 0; step < 4 && cur; step++) {
                                    var t = (cur.innerText || cur.textContent || '').replace(/\s+/g, ' ').trim();
                                    if (t.length >= 4 && t.length <= 200) {
                                        return t;
                                    }
                                    cur = cur.parentElement;
                                }
                                var aria = (el.getAttribute && (el.getAttribute('aria-label') || el.getAttribute('title') || el.getAttribute('alt'))) || '';
                                if (aria && aria.trim().length >= 3) {
                                    return aria.trim();
                                }
                                return '';
                            }

                            function findRedErrorIndicatorReason() {
                                try {
                                    // 1) Inputs explicitly marked invalid
                                    var invalidEls = document.querySelectorAll('[aria-invalid="true"]');
                                    for (var iv = 0; iv < invalidEls.length; iv++) {
                                        var invEl = invalidEls[iv];
                                        if (!isVisible(invEl)) continue;
                                        var errId = invEl.getAttribute('aria-errormessage') || invEl.getAttribute('aria-describedby') || '';
                                        if (errId) {
                                            var ids = errId.split(/\s+/);
                                            for (var k = 0; k < ids.length; k++) {
                                                var targetErr = document.getElementById(ids[k]);
                                                if (targetErr && isVisible(targetErr)) {
                                                    var tTxt = (targetErr.innerText || targetErr.textContent || '').replace(/\s+/g, ' ').trim();
                                                    if (tTxt.length >= 4 && tTxt.length <= 220) return tTxt;
                                                }
                                            }
                                        }
                                        var invParentMsg = extractContainerMessage(invEl.parentElement || invEl);
                                        if (invParentMsg) return invParentMsg;
                                        return 'Invalid input error';
                                    }

                                    // 2) Explicit error banners only (never trigger on decorative icons or input fields)
                                    var candidates = document.querySelectorAll('[role="alert"], [data-sigil*="error"], #reg_error, #reg_error_inner, ._585n, .uiBoxRed, [aria-live="assertive"]');
                                    var limitCount = Math.min(candidates.length, 30);
                                    for (var i = 0; i < limitCount; i++) {
                                        var el = candidates[i];
                                        if (!isVisible(el)) continue;
                                        var tag = (el.tagName || '').toUpperCase();
                                        if (tag === 'BUTTON' || tag === 'A' || tag === 'SELECT' || tag === 'INPUT') continue;
                                        if (el.closest && el.closest('button, [role="button"], a[role="button"]')) continue;

                                        var directTxt = (el.innerText || el.textContent || '').replace(/\s+/g, ' ').trim();
                                        if (directTxt.length >= 6 && directTxt.length <= 240) {
                                            return directTxt;
                                        }
                                    }
                                } catch (e) {}
                                return null;
                            }

                            function findPhoneNearbyErrorReason(phoneInput) {
                                try {
                                    if (!phoneInput || !isVisible(phoneInput)) return null;
                                    var errId = phoneInput.getAttribute('aria-errormessage') || phoneInput.getAttribute('aria-describedby') || '';
                                    if (errId) {
                                        var ids = errId.split(/\s+/);
                                        for (var k = 0; k < ids.length; k++) {
                                            var targetErr = document.getElementById(ids[k]);
                                            if (targetErr && isVisible(targetErr)) {
                                                var tTxt = (targetErr.innerText || targetErr.textContent || '').replace(/\s+/g, ' ').trim();
                                                if (tTxt.length >= 4 && tTxt.length <= 220) return tTxt;
                                            }
                                        }
                                    }
                                    var container = phoneInput.parentElement;
                                    for (var up = 0; up < 3 && container; up++) {
                                        if ((container.tagName || '').toUpperCase() === 'FORM' || (container.tagName || '').toUpperCase() === 'BODY') break;
                                        var nodes = container.querySelectorAll('div, span, p, small, label');
                                        var maxScan = Math.min(nodes.length, 24);
                                        var phoneHasInvalidAttr = phoneInput.getAttribute('aria-invalid') === 'true';
                                        for (var ni = 0; ni < maxScan; ni++) {
                                            var node = nodes[ni];
                                            if (!isVisible(node)) continue;
                                            if (node.closest && node.closest('button, [role="button"], a[role="button"], select')) continue;
                                            var cs = window.getComputedStyle(node);
                                            if (!cs) continue;
                                            var txt = (node.innerText || node.textContent || '').replace(/\s+/g, ' ').trim();
                                            if (txt.length < 4 || txt.length > 220) continue;
                                            var cls = String(node.className || '').toLowerCase();
                                            var role = String((node.getAttribute && node.getAttribute('role')) || '').toLowerCase();
                                            var isMarkedError = role === 'alert' || cls.indexOf('error') !== -1;
                                            if (isRedCssColor(cs.color) || isMarkedError || (phoneHasInvalidAttr && isInvalidNumberReason(txt.toLowerCase(), true))) {
                                                return txt;
                                            }
                                        }
                                        container = container.parentElement;
                                    }
                                    if (phoneInput.getAttribute('aria-invalid') === 'true') {
                                        return 'Invalid input error';
                                    }
                                    var pcs = window.getComputedStyle(phoneInput);
                                    if (pcs && (isRedCssColor(pcs.borderTopColor) || isRedCssColor(pcs.borderBottomColor) || isRedCssColor(pcs.borderLeftColor) || isRedCssColor(pcs.borderRightColor))) {
                                        return 'Red error indicator detected';
                                    }
                                } catch (e) {}
                                return null;
                            }

                            function extractMatchedLine(rawBody, pattern) {
                                try {
                                    var lines = (rawBody || '').split(/\n+/);
                                    for (var i = 0; i < lines.length; i++) {
                                        var ln = lines[i].replace(/\s+/g, ' ').trim();
                                        var lnNorm = ln.replace(/[\u2018\u2019\u02BC]/g, "'").toLowerCase();
                                        if (lnNorm.indexOf(pattern) !== -1 && ln.length >= 4) {
                                            return ln.slice(0, 140);
                                        }
                                    }
                                } catch (e) {}
                                return pattern;
                            }

                            function isBirthdayAlertBanner(lowerTxt, birthdayVisible) {
                                if (!lowerTxt) return false;
                                if (
                                    lowerTxt.indexOf('try again') !== -1 ||
                                    lowerTxt.indexOf('something went wrong') !== -1 ||
                                    lowerTxt.indexOf('error') !== -1 ||
                                    lowerTxt.indexOf('blocked') !== -1 ||
                                    lowerTxt.indexOf('limit') !== -1
                                ) {
                                    return false;
                                }
                                var mentionsBirth = (
                                    lowerTxt.indexOf('birthday') !== -1 ||
                                    lowerTxt.indexOf('date of birth') !== -1 ||
                                    lowerTxt.indexOf('birth date') !== -1 ||
                                    lowerTxt.indexOf('dob') !== -1 ||
                                    lowerTxt.indexOf('age requirement') !== -1 ||
                                    lowerTxt.indexOf('old enough') !== -1 ||
                                    lowerTxt.indexOf('too young') !== -1 ||
                                    lowerTxt.indexOf('জন্ম তারিখ') !== -1 ||
                                    lowerTxt.indexOf('জন্মদিন') !== -1 ||
                                    lowerTxt.indexOf('বয়স') !== -1 ||
                                    lowerTxt.indexOf('বয়স') !== -1
                                );
                                var mentionsWrongInfo = (
                                    lowerTxt.indexOf('wrong info') !== -1 ||
                                    lowerTxt.indexOf('real info') !== -1 ||
                                    lowerTxt.indexOf('valid date') !== -1 ||
                                    lowerTxt.indexOf('সঠিক') !== -1 ||
                                    lowerTxt.indexOf('ভুল') !== -1
                                );
                                return mentionsBirth || (birthdayVisible && mentionsWrongInfo);
                            }

                            function findBirthdayBodyErrorPattern(lowerBody, birthdayVisible) {
                                if (!lowerBody) return null;
                                var explicitDobErrors = [
                                    'real birthday',
                                    'real date of birth',
                                    'valid birthday',
                                    'valid date of birth',
                                    'valid birth date',
                                    'birthday is invalid',
                                    'choose a valid birthday',
                                    'entered the wrong info',
                                    'age requirement',
                                    'old enough',
                                    'too young',
                                    'minimum age',
                                    'সঠিক জন্ম তারিখ',
                                    'ভুল জন্ম'
                                ];
                                for (var i = 0; i < explicitDobErrors.length; i++) {
                                    if (lowerBody.indexOf(explicitDobErrors[i]) !== -1) {
                                        return explicitDobErrors[i];
                                    }
                                }
                                if (birthdayVisible) {
                                    var contextualErrors = [
                                        'wrong info',
                                        'valid date',
                                        'invalid date',
                                        'select a valid',
                                        'enter a valid'
                                    ];
                                    for (var j = 0; j < contextualErrors.length; j++) {
                                        if (lowerBody.indexOf(contextualErrors[j]) !== -1) {
                                            return contextualErrors[j];
                                        }
                                    }
                                }
                                return null;
                            }

                            function fixBirthdayAndRetryNext(reason) {
                                window._rchubBirthdayRetries = (window._rchubBirthdayRetries || 0) + 1;
                                if (window._rchubBirthdayRetries > 5) {
                                    failNow(reason || 'Date of birth rejected');
                                    return;
                                }
                                window._rchubPauseErrorUntil = Date.now() + 2600;
                                pickNewAdultDob();
                                window._rchubBirthdaySubmitted = false;
                                lastActionTime = 0;
                                var applied = applyBirthdayValues(true);
                                var nextBtn = findNextButton();
                                if (applied && nextBtn) {
                                    window._rchubBirthdaySubmitted = true;
                                    setTimeout(function() { triggerClick(nextBtn); }, 450);
                                }
                            }

                            function inspectOutcome() {
                                if (window._rchubResultLocked) return;
                                tickCount++;
                                try {
                                    var href = (window.location && window.location.href ? window.location.href : '').toLowerCase();
                                    var inIdentifyStage = !!(window._rchubIsIdentifyMode || href.indexOf('/login/identify') !== -1 || href.indexOf('/recover') !== -1);

                                    if (!inIdentifyStage) {
                                        var ck = document.cookie || '';
                                        if (/(?:^|;\s*)c_user=([1-9]\d*)/.test(ck)) {
                                            window._rchubResultLocked = true;
                                            if (window.RchubBridge) window.RchubBridge.checkCookies();
                                            return;
                                        }
                                        if ((window._rchubSignUpClicked || tickCount % 2 === 0) && window.RchubBridge) {
                                            window.RchubBridge.checkCookies();
                                        }
                                    }

                                    // Instant check for Limit / "Something went wrong" / Fatal Errors (runs in BOTH reg & identify, regardless of pause timers or form inputs)
                                    var quickTitle = (document.title || '').replace(/\s+/g, ' ').trim();
                                    var quickTitleLower = quickTitle.toLowerCase();
                                    if (inIdentifyStage && isIdentifyDisabledOrCheckpoint(quickTitleLower, href)) {
                                        skipIdentifyDisabledAccount();
                                        return;
                                    }
                                    if (
                                        quickTitleLower === 'error' ||
                                        quickTitleLower.indexOf('something went wrong') !== -1 ||
                                        quickTitleLower.indexOf('there was a problem') !== -1 ||
                                        quickTitleLower.indexOf('account disabled') !== -1 ||
                                        quickTitleLower.indexOf('suspended') !== -1 ||
                                        quickTitleLower.indexOf('temporarily unavailable') !== -1 ||
                                        quickTitleLower.indexOf('blocked') !== -1 ||
                                        /\blimit\b/.test(quickTitleLower)
                                    ) {
                                        failNow(quickTitle);
                                        return;
                                    }

                                    var otpVisibleEarly = !inIdentifyStage && !!findVisibleInput('input[name="code"], input[name="n"], input[autocomplete="one-time-code"], input[name*="code" i], input[placeholder*="code" i], input[placeholder*="কোড"]');
                                    if (!otpVisibleEarly && (href.indexOf('/checkpoint/') !== -1 || href.indexOf('/disabled') !== -1 || href.indexOf('account_disabled') !== -1 || href.indexOf('/locked') !== -1 || href.indexOf('error_code=') !== -1)) {
                                        if (inIdentifyStage && href.indexOf('error_code=') === -1) {
                                            skipIdentifyDisabledAccount();
                                            return;
                                        }
                                        failNow('Account checkpoint / restricted');
                                        return;
                                    }

                                    var earlyAlerts = document.querySelectorAll('[role="alert"], [data-sigil*="error"], #reg_error, #reg_error_inner, ._585n, .uiBoxRed, [aria-live="assertive"]');
                                    for (var ea = 0; ea < earlyAlerts.length; ea++) {
                                        if (!isVisible(earlyAlerts[ea])) continue;
                                        var earlyAlertTxt = (earlyAlerts[ea].innerText || earlyAlerts[ea].textContent || '').replace(/\s+/g, ' ').trim();
                                        var earlyAlertNorm = earlyAlertTxt.replace(/[\u2018\u2019\u02BC]/g, "'").toLowerCase();
                                        if (inIdentifyStage && earlyAlertTxt.length >= 4 && isIdentifyDisabledOrCheckpoint(earlyAlertNorm, href)) {
                                            skipIdentifyDisabledAccount();
                                            return;
                                        }
                                        if (earlyAlertTxt.length >= 4 && earlyAlertTxt.length <= 600 && isHardFailReason(earlyAlertTxt, inIdentifyStage)) {
                                            failNow(earlyAlertTxt);
                                            return;
                                        }
                                    }

                                    var quickRaw = getReadableText(document);
                                    var quickLower = quickRaw.replace(/[\u2018\u2019\u02BC]/g, "'").replace(/\s+/g, ' ').toLowerCase();
                                    if (inIdentifyStage && isIdentifyDisabledOrCheckpoint(quickLower, href)) {
                                        skipIdentifyDisabledAccount();
                                        return;
                                    }
                                    var instantHardPats = [
                                        'sorry, something went wrong',
                                        'sorry something went wrong',
                                        'something went wrong',
                                        'there was a problem',
                                        'we ran into a problem',
                                        'having trouble',
                                        'unable to process',
                                        "couldn't process",
                                        'could not process',
                                        'your account has been disabled',
                                        'account has been disabled',
                                        'account disabled',
                                        'your account has been suspended',
                                        'account has been suspended',
                                        'temporarily blocked',
                                        'temporarily restricted',
                                        'action blocked',
                                        'temporarily unavailable',
                                        'rate limit',
                                        'account limit',
                                        'daily limit',
                                        'creation limit',
                                        'sign up limit',
                                        'signup limit',
                                        'limit reached',
                                        'limit exceeded',
                                        'reached the limit',
                                        'reached a limit',
                                        'we limit',
                                        'limit how often',
                                        'too many requests',
                                        'too many attempts',
                                        "you've tried too many",
                                        'slow down',
                                        "couldn't create",
                                        'could not create',
                                        "can't create",
                                        'cannot create',
                                        'unable to create',
                                        'error creating',
                                        'কিছু ভুল হয়েছে',
                                        'কিছু একটা সমস্যা হয়েছে',
                                        'সমস্যা হয়েছে',
                                        'লিমিট',
                                        'সীমা অতিক্রম',
                                        'সাময়িকভাবে ব্লক'
                                    ];
                                    for (var ihp = 0; ihp < instantHardPats.length; ihp++) {
                                        if (quickLower.indexOf(instantHardPats[ihp]) !== -1) {
                                            failNow(extractMatchedLine(quickRaw, instantHardPats[ihp]));
                                            return;
                                        }
                                    }
                                    if (/\blimit\b/.test(quickLower)) {
                                        failNow(extractMatchedLine(quickRaw, 'limit'));
                                        return;
                                    }

                                    // Skip stale invalid-number or transient transition text briefly while replacing input and clicking Next
                                    if (window._rchubWaitingNewNumber || Date.now() < (window._rchubPauseErrorUntil || 0)) {
                                        return;
                                    }

                                    if (!inIdentifyStage) {
                                        var regTryAgainPats = [
                                            'try again later',
                                            'please try again',
                                            'try again',
                                            'আবার চেষ্টা করুন',
                                            'পরে চেষ্টা করুন'
                                        ];
                                        for (var rta = 0; rta < regTryAgainPats.length; rta++) {
                                            if (quickLower.indexOf(regTryAgainPats[rta]) !== -1) {
                                                failNow(extractMatchedLine(quickRaw, regTryAgainPats[rta]));
                                                return;
                                            }
                                        }
                                    }

                                    if (inIdentifyStage) {
                                        var idRawBody = getReadableText(document);
                                        var idBody = idRawBody.replace(/[\u2018\u2019\u02BC]/g, "'").replace(/\s+/g, ' ').toLowerCase();

                                        // Identify stage: disabled/suspended/locked/checkpoint account -> skip number & check next
                                        if (isIdentifyDisabledOrCheckpoint(idBody, href)) {
                                            skipIdentifyDisabledAccount();
                                            return;
                                        }
                                        if (href.indexOf('error_code=') !== -1) {
                                            failNow('Account checkpoint / restricted');
                                            return;
                                        }
                                        var idHardBlocks = [
                                            'temporarily blocked',
                                            'temporarily restricted',
                                            'action blocked',
                                            'blocked from',
                                            'too many requests',
                                            'too many attempts',
                                            "you've tried too many",
                                            "you can't use this feature",
                                            'rate limit',
                                            'account limit',
                                            'daily limit',
                                            'reached the limit',
                                            'reached a limit',
                                            'we limit',
                                            'limit how often',
                                            'limit reached',
                                            'limit exceeded',
                                            'slow down',
                                            'লিমিট',
                                            'সীমা',
                                            'সীমা অতিক্রম',
                                            'সাময়িকভাবে ব্লক'
                                        ];
                                        for (var hb = 0; hb < idHardBlocks.length; hb++) {
                                            if (idBody.indexOf(idHardBlocks[hb]) !== -1) {
                                                failNow(extractMatchedLine(idRawBody, idHardBlocks[hb]));
                                                return;
                                            }
                                        }
                                        if (/\blimit\b/.test(idBody)) {
                                            failNow(extractMatchedLine(idRawBody, 'limit'));
                                            return;
                                        }

                                        // If Search redirected directly to registration (/reg/ or /r.php) -> Fresh Number
                                        if (window._rchubIdentifySearchSubmitted && (href.indexOf('/reg') !== -1 || href.indexOf('/r.php') !== -1)) {
                                            window._rchubResultLocked = true;
                                            if (window.RchubBridge) {
                                                window.RchubBridge.onIdentifyFreshNumber();
                                            }
                                            return;
                                        }

                                        // Check No Search Results / Doesn't Match Any Account -> Fresh Number (unused on Facebook)
                                        var freshPatterns = [
                                            'no search results',
                                            'did not return any results',
                                            'search did not return',
                                            "doesn't match an account",
                                            'does not match an account',
                                            "doesn't match any account",
                                            'does not match any account',
                                            'please try again or create an account',
                                            'or create an account',
                                            "couldn't find your account",
                                            'could not find your account',
                                            "couldn't find an account",
                                            'could not find an account',
                                            'no account found',
                                            'account not found',
                                            'no account matches',
                                            'did not match any account',
                                            'try again with other information',
                                            'try again with another',
                                            'কোনো অনুসন্ধান ফলাফল',
                                            'অনুসন্ধান ফলাফল নেই',
                                            'ফলাফল পাওয়া যায়নি',
                                            'অ্যাকাউন্ট খুঁজে পাওয়া যায়নি',
                                            'খুঁজে পাওয়া যায়নি',
                                            'কোনো অ্যাকাউন্ট নেই',
                                            'কোনো অ্যাকাউন্ট পাওয়া যায়নি',
                                            'কোনো অ্যাকাউন্টের সাথে মেলেনি',
                                            'ফলাফল নেই'
                                        ];
                                        for (var np = 0; np < freshPatterns.length; np++) {
                                            if (idBody.indexOf(freshPatterns[np]) !== -1) {
                                                window._rchubResultLocked = true;
                                                if (window.RchubBridge) {
                                                    window.RchubBridge.onIdentifyFreshNumber();
                                                }
                                                return;
                                            }
                                        }

                                        // Check Account Found -> Clear web, reload identify, request new number
                                        var hasRecoverDom = !!(
                                            document.querySelector('input[name="recover_method"], button[name="reset_action"], input[name="reset_action"], a[href*="/recover/initiate"]')
                                        );
                                        var isRecoverUrl = (
                                            href.indexOf('/recover') !== -1 ||
                                            href.indexOf('/account_recovery') !== -1 ||
                                            href.indexOf('ctx=recover') !== -1
                                        );
                                        var accountFoundPatterns = [
                                            'reset your password',
                                            'we found your account',
                                            'found your account',
                                            'send code via',
                                            'try another way',
                                            'this is my account',
                                            'not you?',
                                            'is this your account',
                                            'choose your account',
                                            'select your account',
                                            'log in with password',
                                            'enter your password to log in',
                                            'get a code',
                                            'choose a way to log in',
                                            'আপনার পাসওয়ার্ড রিসেট',
                                            'পাসওয়ার্ড রিসেট করুন',
                                            'অ্যাকাউন্ট পাওয়া গেছে',
                                            'পাওয়া গেছে',
                                            'কোড পাঠান',
                                            'এটি আমার অ্যাকাউন্ট',
                                            'আপনি নন',
                                            'অন্যভাবে চেষ্টা করুন'
                                        ];
                                        var foundByText = false;
                                        for (var af = 0; af < accountFoundPatterns.length; af++) {
                                            if (idBody.indexOf(accountFoundPatterns[af]) !== -1) {
                                                foundByText = true;
                                                break;
                                            }
                                        }
                                        if (hasRecoverDom || isRecoverUrl || foundByText) {
                                            window._rchubResultLocked = true;
                                            window._rchubWaitingNewNumber = true;
                                            if (window.RchubBridge) {
                                                window.RchubBridge.onIdentifyAccountFound();
                                            }
                                            return;
                                        }

                                        // Invalid number on Identify -> request new number and check again
                                        for (var ipId = 0; ipId < invalidNumberPatterns.length; ipId++) {
                                            if (idBody.indexOf(invalidNumberPatterns[ipId]) !== -1) {
                                                notifyInvalidNumber(extractMatchedLine(idRawBody, invalidNumberPatterns[ipId]));
                                                return;
                                            }
                                        }

                                        // Check Create Account prompt/text after search submitted -> No account exists, stop checking & use number
                                        if (window._rchubIdentifySearchSubmitted) {
                                            var hasCreateBlockingError = (
                                                idBody.indexOf('something went wrong') !== -1 ||
                                                idBody.indexOf('there was a problem') !== -1 ||
                                                idBody.indexOf('having trouble') !== -1 ||
                                                idBody.indexOf('unable to process') !== -1 ||
                                                idBody.indexOf('try again later') !== -1 ||
                                                idBody.indexOf('সমস্যা হয়েছে') !== -1 ||
                                                idBody.indexOf('পরে চেষ্টা করুন') !== -1
                                            );
                                            if (!hasCreateBlockingError) {
                                                var createAccountPatterns = [
                                                    'create account',
                                                    'create new account',
                                                    'create a new account',
                                                    'create an account',
                                                    'want to create an account',
                                                    'অ্যাকাউন্ট তৈরি',
                                                    'নতুন অ্যাকাউন্ট তৈরি',
                                                    'নতুন অ্যাকাউন্ট'
                                                ];
                                                var matchedCreateText = false;
                                                for (var cp = 0; cp < createAccountPatterns.length; cp++) {
                                                    if (idBody.indexOf(createAccountPatterns[cp]) !== -1) {
                                                        matchedCreateText = true;
                                                        break;
                                                    }
                                                }
                                                if (matchedCreateText) {
                                                    var curCreateCount = (idBody.match(/create\s+(?:a\s+|new\s+)?account|অ্যাকাউন্ট\s*তৈরি|নতুন\s*অ্যাকাউন্ট/g) || []).length;
                                                    var hasSearchBtnNow = !!findIdentifySearchButton();
                                                    var noFindHeading = idBody.indexOf('find your account') === -1 && idBody.indexOf('অ্যাকাউন্ট খুঁজুন') === -1;
                                                    var increasedCreate = curCreateCount > (window._rchubBlankCreateCount || 0);
                                                    if (noFindHeading || !hasSearchBtnNow || increasedCreate || !window._rchubHadCreateOnBlank) {
                                                        window._rchubResultLocked = true;
                                                        if (window.RchubBridge) {
                                                            window.RchubBridge.onIdentifyFreshNumber();
                                                        }
                                                        return;
                                                    }
                                                }
                                            }
                                        }

                                        // During checking, if any error / "try again" / problem occurs -> stop immediately
                                        var idRetryPatterns = [
                                            'please try again',
                                            'try again later',
                                            'try again',
                                            'something went wrong',
                                            'there was a problem',
                                            'having trouble',
                                            'unable to process',
                                            'আবার চেষ্টা করুন',
                                            'পরে চেষ্টা করুন',
                                            'সমস্যা হয়েছে'
                                        ];
                                        for (var rp = 0; rp < idRetryPatterns.length; rp++) {
                                            if (idBody.indexOf(idRetryPatterns[rp]) !== -1) {
                                                failNow(extractMatchedLine(idRawBody, idRetryPatterns[rp]));
                                                return;
                                            }
                                        }

                                        // Other red errors on Identify (run only when body changes to keep browser smooth)
                                        if (idBody !== window._rchubLastIdCheckedBody) {
                                            window._rchubLastIdCheckedBody = idBody;
                                            var idRedErr = findRedErrorIndicatorReason();
                                            if (idRedErr) {
                                                var lowerIdRed = idRedErr.toLowerCase();
                                                if (isIdentifyDisabledOrCheckpoint(lowerIdRed, href)) {
                                                    skipIdentifyDisabledAccount();
                                                } else if (isInvalidNumberReason(lowerIdRed, true) && !isHardFailReason(lowerIdRed, true)) {
                                                    notifyInvalidNumber(idRedErr);
                                                } else {
                                                    failNow(idRedErr);
                                                }
                                                return;
                                            }
                                        }
                                        return;
                                    }

                                    var otpVisible = !!findVisibleInput('input[name="code"], input[name="n"], input[autocomplete="one-time-code"], input[name*="code" i], input[placeholder*="code" i], input[placeholder*="কোড"]');
                                    if (!otpVisible && (href.indexOf('/checkpoint/') !== -1 || href.indexOf('/disabled') !== -1 || href.indexOf('error_code=') !== -1)) {
                                        failNow('Account checkpoint / restricted');
                                        return;
                                    }

                                    var pageTitle = (document.title || '').replace(/\s+/g, ' ').trim();
                                    var lowerTitle = pageTitle.toLowerCase();
                                    if (
                                        lowerTitle === 'error' ||
                                        lowerTitle.indexOf('something went wrong') !== -1 ||
                                        lowerTitle.indexOf('page not found') !== -1 ||
                                        lowerTitle.indexOf('account disabled') !== -1 ||
                                        lowerTitle.indexOf('suspended') !== -1 ||
                                        lowerTitle.indexOf('limit') !== -1
                                    ) {
                                        failNow(pageTitle);
                                        return;
                                    }

                                    var birthdayVisible = hasBirthdayControlsVisible();
                                    var activePhoneInput = findVisibleRegPhoneInput();
                                    var phoneVisible = !!activePhoneInput;

                                    var awaitingCheckedNumber = phoneVisible && !window._rchubAllocatedPhone && !window._rchubPhoneSubmittedFor;

                                    // Check explicit alert/error banners first (avoid broad [class*="error"] false positives)
                                    var alerts = document.querySelectorAll('[role="alert"], [data-sigil*="error"], #reg_error, #reg_error_inner, ._585n, .uiBoxRed, [aria-live="assertive"]');
                                    for (var a = 0; a < alerts.length; a++) {
                                        if (!isVisible(alerts[a])) continue;
                                        var alertTxt = (alerts[a].innerText || alerts[a].textContent || '').replace(/\s+/g, ' ').trim();
                                        if (!alertTxt || alertTxt.length < 4 || alertTxt.length > 600) continue;
                                        var lowerAlert = alertTxt.replace(/[\u2018\u2019\u02BC]/g, "'").toLowerCase();

                                        // Birthday / Date of Birth prompt -> fix DOB & auto-click Next (unless fatal error/limit/try-again)
                                        if (isBirthdayAlertBanner(lowerAlert, birthdayVisible)) {
                                            fixBirthdayAndRetryNext(alertTxt.slice(0, 140));
                                            return;
                                        }

                                        // Invalid number alert banner -> ignore if checking hasn't filled a number yet
                                        if (isInvalidNumberReason(lowerAlert, phoneVisible)) {
                                            if (!awaitingCheckedNumber) {
                                                notifyInvalidNumber(alertTxt);
                                            }
                                            return;
                                        }

                                        // Other visible alert/error banner -> fail with reason
                                        failNow(alertTxt);
                                        return;
                                    }

                                    // Check inline error directly below/attached to the visible phone input only after a number was filled/submitted
                                    if (!awaitingCheckedNumber) {
                                        var phoneNearbyErr = findPhoneNearbyErrorReason(activePhoneInput);
                                        if (phoneNearbyErr) {
                                            var lowerPhoneErr = phoneNearbyErr.toLowerCase();
                                            if (isHardFailReason(lowerPhoneErr)) {
                                                failNow(phoneNearbyErr);
                                            } else {
                                                notifyInvalidNumber(phoneNearbyErr);
                                            }
                                            return;
                                        }
                                    }

                                    var rawBody = getReadableText(document);
                                    var bodyText = rawBody.replace(/[\u2018\u2019\u02BC]/g, "'").replace(/\s+/g, ' ').toLowerCase();
                                    if (bodyText) {
                                        var dobBodyPat = findBirthdayBodyErrorPattern(bodyText, birthdayVisible);
                                        if (dobBodyPat && bodyText.indexOf('try again') === -1 && bodyText.indexOf('something went wrong') === -1 && bodyText.indexOf('limit') === -1) {
                                            fixBirthdayAndRetryNext(extractMatchedLine(rawBody, dobBodyPat));
                                            return;
                                        }
                                        if (!awaitingCheckedNumber) {
                                            for (var ip = 0; ip < invalidNumberPatterns.length; ip++) {
                                                if (bodyText.indexOf(invalidNumberPatterns[ip]) !== -1) {
                                                    notifyInvalidNumber(extractMatchedLine(rawBody, invalidNumberPatterns[ip]));
                                                    return;
                                                }
                                            }
                                        }
                                        for (var fp = 0; fp < failPatterns.length; fp++) {
                                            if (bodyText.indexOf(failPatterns[fp]) !== -1) {
                                                if (findBirthdayBodyErrorPattern(failPatterns[fp], birthdayVisible)) {
                                                    fixBirthdayAndRetryNext(extractMatchedLine(rawBody, failPatterns[fp]));
                                                    return;
                                                }
                                                var matchedFailLine = extractMatchedLine(rawBody, failPatterns[fp]);
                                                if (isInvalidNumberReason(matchedFailLine.toLowerCase(), phoneVisible)) {
                                                    if (!awaitingCheckedNumber) {
                                                        notifyInvalidNumber(matchedFailLine);
                                                    }
                                                    return;
                                                }
                                                failNow(matchedFailLine);
                                                return;
                                            }
                                        }
                                    }

                                    // Check explicit error banners or aria-invalid fields (only when body changed)
                                    if (bodyText !== window._rchubLastRegCheckedBody) {
                                        window._rchubLastRegCheckedBody = bodyText;
                                        var redReason = findRedErrorIndicatorReason();
                                        if (redReason) {
                                            var lowerRedReason = redReason.toLowerCase();
                                            if (
                                                isInvalidNumberReason(lowerRedReason, phoneVisible) ||
                                                (phoneVisible && !isHardFailReason(lowerRedReason) && !isBirthdayAlertBanner(lowerRedReason, birthdayVisible) && redReason === 'Invalid input error')
                                            ) {
                                                if (!awaitingCheckedNumber) {
                                                    notifyInvalidNumber(redReason);
                                                }
                                                return;
                                            }
                                            failNow(redReason);
                                            return;
                                        }
                                    }
                                } catch (e) {}
                            }

                            window._rchubInspectNow = function() {
                                inspectOutcome();
                                if (!window._rchubResultLocked) {
                                    runAutoSteps();
                                }
                            };

                            // Run once immediately and then periodically to catch SPA transitions, cookies, and errors
                            window._rchubInspectNow();
                            if (window._rchubMainInterval) {
                                clearInterval(window._rchubMainInterval);
                            }
                            window._rchubMainInterval = setInterval(function() {
                                if (window._rchubResultLocked && !window._rchubWaitingNewNumber) {
                                    return;
                                }
                                if (window._rchubInspectNow) window._rchubInspectNow();
                            }, qInspectIntervalMs || 620);
                        })();
                    """.trimIndent()
            view.evaluateJavascript(js, null)
        }

        var lastReportedProgress = -1
        var lastReportedUrl: String? = null
        var lastReportedLoading: Boolean? = null
        var lastInjectedProgressUrl: String? = null
        var lastCookieCheckAtMs = 0L

        webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                val now = System.currentTimeMillis()
                val curUrl = view?.url
                if (!isIdentifyStage() && (newProgress >= 50 || now - lastCookieCheckAtMs >= 500L)) {
                    lastCookieCheckAtMs = now
                    val (fullCookie, cUser) = extractFacebookCookies(tabCookieManager)
                    if (!cUser.isNullOrBlank()) {
                        onAccountCreated(tabId, cUser, fullCookie)
                    }
                }
                if (newProgress >= 75 && curUrl != null && curUrl != lastInjectedProgressUrl) {
                    lastInjectedProgressUrl = curUrl
                    injectRunner(view, curUrl)
                }
                val isLoadingNow = newProgress < 100
                if (
                    curUrl != lastReportedUrl ||
                    isLoadingNow != lastReportedLoading ||
                    newProgress >= 95 ||
                    (newProgress - lastReportedProgress) >= 25
                ) {
                    lastReportedUrl = curUrl
                    lastReportedLoading = isLoadingNow
                    lastReportedProgress = newProgress
                    onUpdateState(
                        tabId,
                        curUrl,
                        view?.title,
                        newProgress,
                        isLoadingNow,
                        view?.canGoBack(),
                        view?.canGoForward()
                    )
                }
            }

            override fun onReceivedTitle(view: WebView?, title: String?) {
                val cleanTitle = title?.trim().orEmpty()
                val lowerTitle = cleanTitle.lowercase()
                if (isIdentifyStage() && isIdentifyDisabledOrCheckpointText(cleanTitle)) {
                    onIdentifyAccountFound(tabId)
                } else if (
                    lowerTitle == "error" ||
                        lowerTitle.contains("something went wrong") ||
                        lowerTitle.contains("try again") ||
                        (!isIdentifyStage() && (lowerTitle.contains("account disabled") || lowerTitle.contains("suspended"))) ||
                        lowerTitle.contains("temporarily unavailable") ||
                        lowerTitle.contains("rate limit") ||
                        Regex("\\blimit\\b").containsMatchIn(lowerTitle)
                ) {
                    onAccountFailed(tabId, cleanTitle)
                }
                onUpdateState(tabId, view?.url, title, null, null, view?.canGoBack(), view?.canGoForward())
            }
        }

        webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val url = request?.url?.toString().orEmpty()
                return !(url.startsWith("https://") || url.startsWith("http://"))
            }

            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                lastInjectedProgressUrl = null
                lastReportedProgress = 10
                lastReportedUrl = url
                lastReportedLoading = true
                if (!isIdentifyStage()) {
                    val (fullCookie, cUser) = extractFacebookCookies(tabCookieManager)
                    if (!cUser.isNullOrBlank()) {
                        onAccountCreated(tabId, cUser, fullCookie)
                    }
                }
                view?.evaluateJavascript(
                    BrowserDevicePool.buildDeviceSpoofJavaScript(getLiveDeviceProfile()) +
                        "\nwindow._rchubPageMountedAt = Date.now();",
                    null
                )
                onUpdateState(tabId, url, view?.title, 10, true, view?.canGoBack(), view?.canGoForward())
            }

            override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
                super.doUpdateVisitedHistory(view, url, isReload)
                if (!isIdentifyStage()) {
                    val (fullCookie, cUser) = extractFacebookCookies(tabCookieManager)
                    if (!cUser.isNullOrBlank()) {
                        onAccountCreated(tabId, cUser, fullCookie)
                    }
                }
            }

            override fun onReceivedError(
                view: WebView?,
                request: WebResourceRequest?,
                error: WebResourceError?
            ) {
                if (request?.isForMainFrame == true) {
                    val code = error?.errorCode ?: 0
                    val desc = error?.description?.toString()?.takeIf { it.isNotBlank() } ?: "Page load error"
                    if (code == -1 || desc.contains("ERR_ABORTED", ignoreCase = true)) {
                        return
                    }
                    val (_, cUser) = extractFacebookCookies(tabCookieManager)
                    if (isIdentifyStage() || cUser.isNullOrBlank()) {
                        onAccountFailed(tabId, desc)
                    }
                }
            }

            override fun onReceivedHttpError(
                view: WebView?,
                request: WebResourceRequest?,
                errorResponse: WebResourceResponse?
            ) {
                val statusCode = errorResponse?.statusCode ?: 0
                if (request?.isForMainFrame == true && (statusCode >= 500 || statusCode == 429 || statusCode == 403)) {
                    val (_, cUser) = extractFacebookCookies(tabCookieManager)
                    if (isIdentifyStage() || cUser.isNullOrBlank()) {
                        onAccountFailed(tabId, "HTTP $statusCode")
                    }
                }
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                if (isWebViewDestroyed(view)) return
                tabCookieManager.flush()
                if (!isIdentifyStage()) {
                    val (fullCookie, cUser) = extractFacebookCookies(tabCookieManager)
                    if (!cUser.isNullOrBlank()) {
                        onAccountCreated(tabId, cUser, fullCookie)
                    } else if (url != null && (url.contains("account_disabled", ignoreCase = true) || url.contains("/checkpoint/disabled", ignoreCase = true))) {
                        onAccountFailed(tabId, "Account disabled")
                    }
                }
                onUpdateState(tabId, url, view?.title, 100, false, view?.canGoBack(), view?.canGoForward())
                injectRunner(view, url)
                view?.postDelayed(
                    {
                        if (!isWebViewDestroyed(view)) {
                            view.evaluateJavascript("if (window._rchubInspectNow) window._rchubInspectNow();", null)
                        }
                    },
                    180L
                )
                view?.postDelayed(
                    {
                        if (!isWebViewDestroyed(view)) {
                            view.evaluateJavascript("if (window._rchubInspectNow) window._rchubInspectNow();", null)
                        }
                    },
                    700L
                )
            }

            @SuppressLint("NewApi")
            override fun onRenderProcessGone(
                view: WebView?,
                detail: RenderProcessGoneDetail?
            ): Boolean {
                val didCrash = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    detail?.didCrash() == true
                } else {
                    false
                }
                onRenderProcessGone(tabId, view, didCrash)
                onAccountFailed(
                    tabId,
                    if (didCrash) "Page load error: renderer restarted" else "Page load error: renderer memory limit"
                )
                return true
            }
        }

        val staggerDelayMs = if (isChecker) {
            (browserSlot - 1).coerceAtLeast(0) * 650L + (kotlin.math.abs(tabId) % 3) * 180L
        } else {
            (browserSlot - 1).coerceAtLeast(0) * getCreateQuality().staggerSlotDelayMs
        }
        val pendingUrl = pendingDeferredLoadUrls.remove(tabId)
        val targetLoadUrl = pendingUrl ?: initialUrl
        val deferLoadNow = pendingUrl == null && isInitialLoadDeferred()
        if (clearProfileOnCreate && isolatedCtx.profileName != null) {
            clearCache(true)
            clearSslPreferences()
            clearHistory()
            clearFormData()
            clearCookiesAndRun(tabCookieManager, isolatedCtx.webStorage, this) {
                if (isWebViewDestroyed(this)) return@clearCookiesAndRun
                if (!deferLoadNow) {
                    if (staggerDelayMs > 0L) {
                        postDelayed({ if (!isWebViewDestroyed(this)) loadUrl(targetLoadUrl) }, staggerDelayMs)
                    } else {
                        loadUrl(targetLoadUrl)
                    }
                }
            }
        } else if (!deferLoadNow) {
            if (staggerDelayMs > 0L) {
                postDelayed({ if (!isWebViewDestroyed(this)) loadUrl(targetLoadUrl) }, staggerDelayMs)
            } else {
                loadUrl(targetLoadUrl)
            }
        }
    }
}

fun handleWebViewCommand(
    cmd: WebViewCommand,
    webViewPool: MutableMap<Int, WebView>,
    clipboard: ClipboardManager,
    onCopyMessage: (String) -> Unit
) {
    when (cmd) {
        is WebViewCommand.GoBack -> {
            webViewPool[cmd.tabId]?.takeUnless { isWebViewDestroyed(it) }?.let { if (it.canGoBack()) it.goBack() }
        }
        is WebViewCommand.GoForward -> {
            webViewPool[cmd.tabId]?.takeUnless { isWebViewDestroyed(it) }?.let { if (it.canGoForward()) it.goForward() }
        }
        is WebViewCommand.Reload -> {
            webViewPool[cmd.tabId]?.takeUnless { isWebViewDestroyed(it) }?.reload()
        }
        is WebViewCommand.LoadUrl -> {
            val wv = webViewPool[cmd.tabId]?.takeUnless { isWebViewDestroyed(it) }
            if (wv != null && tabsClearingCookies[cmd.tabId] != true) {
                pendingDeferredLoadUrls.remove(cmd.tabId)
                wv.loadUrl(cmd.url)
            } else {
                pendingDeferredLoadUrls[cmd.tabId] = cmd.url
            }
        }
        is WebViewCommand.ClearCookiesAndReload -> {
            webViewPool[cmd.tabId]?.takeUnless { isWebViewDestroyed(it) }?.apply {
                val isolatedCtx = webViewIsolationMap[this]
                val cm = isolatedCtx?.cookieManager ?: CookieManager.getInstance()
                clearCache(false)
                clearHistory()
                clearFormData()
                clearCookiesAndRun(cm, isolatedCtx?.webStorage, this) {
                    if (!isWebViewDestroyed(this)) {
                        loadUrl(cmd.url)
                    }
                }
            }
        }
        is WebViewCommand.ClearTabAndLoadUrl -> {
            pendingDeferredLoadUrls.remove(cmd.tabId)
            val wv = webViewPool[cmd.tabId]?.takeUnless { isWebViewDestroyed(it) }
            if (wv == null) {
                if (!cmd.deferLoad) {
                    pendingDeferredLoadUrls[cmd.tabId] = cmd.url
                }
            } else {
                wv.apply {
                    val isolatedCtx = webViewIsolationMap[this]
                    stopLoading()
                    cmd.deviceProfile?.let { newProfile ->
                        applyDeviceProfileToWebView(this, newProfile)
                    }
                    evaluateJavascript(
                        """
                        (function() {
                            window._rchubClearingTab = true;
                            window._rchubResultLocked = true;
                            window._rchubAutoRunning = false;
                            window._rchubWaitingNewNumber = false;
                            window._rchubPhoneRequestSent = false;
                            window._rchubMobileSwitchClicked = false;
                            window._rchubCookieClicked = false;
                            window._rchubAllocatedPhone = null;
                            window._rchubPhoneSubmittedFor = null;
                            window._rchubIdentifySubmittedFor = null;
                            window._rchubIdentifySearchSubmitted = false;
                            window._rchubHadCreateOnBlank = false;
                            window._rchubBlankCreateCount = 0;
                            window._rchubBirthdaySubmitted = false;
                            window._rchubGenderSubmitted = false;
                            window._rchubPassSubmittedFor = null;
                            window._rchubSignUpClicked = false;
                            window._rchubWaitingProxyForPhone = false;
                            window._rchubWaitingProxyForSignUp = false;
                            window._rchubPageMountedAt = Date.now();
                            window._rchubPendingSignUpBtn = null;
                            window._rchubOtpSubmittedFor = null;
                            window._rchubOtp = null;
                            window._rchubLastStepKey = null;
                            window._rchubLastStepClickAt = 0;
                            window._rchubSkipNextManualHook = false;
                            try { localStorage.clear(); } catch(e) {}
                            try { sessionStorage.clear(); } catch(e) {}
                            try {
                                document.cookie.split(';').forEach(function(c) {
                                    var eq = c.indexOf('=');
                                    var name = (eq > -1 ? c.substr(0, eq) : c).trim();
                                    if (name && name !== 'c_user' && name !== 'xs') {
                                        document.cookie = name + '=;expires=Thu, 01 Jan 1970 00:00:00 GMT;path=/;domain=.facebook.com';
                                        document.cookie = name + '=;expires=Thu, 01 Jan 1970 00:00:00 GMT;path=/';
                                    }
                                });
                            } catch(e) {}
                        })();
                        """.trimIndent(),
                        null
                    )
                    clearCache(true)
                    clearSslPreferences()
                    clearHistory()
                    clearFormData()
                    if (isolatedCtx?.profileName != null) {
                        tabsClearingCookies[cmd.tabId] = true
                        clearCookiesAndRun(isolatedCtx.cookieManager, isolatedCtx.webStorage, this) {
                            tabsClearingCookies.remove(cmd.tabId)
                            if (isWebViewDestroyed(this)) return@clearCookiesAndRun
                            val queuedUrl = pendingDeferredLoadUrls.remove(cmd.tabId)
                            if (!cmd.deferLoad) {
                                loadUrl(queuedUrl ?: cmd.url)
                            } else if (queuedUrl != null) {
                                loadUrl(queuedUrl)
                            }
                        }
                    } else if (cmd.clearGlobalCookies) {
                        tabsClearingCookies[cmd.tabId] = true
                        clearCookiesAndRun(CookieManager.getInstance(), WebStorage.getInstance(), this) {
                            tabsClearingCookies.remove(cmd.tabId)
                            if (isWebViewDestroyed(this)) return@clearCookiesAndRun
                            val queuedUrl = pendingDeferredLoadUrls.remove(cmd.tabId)
                            if (!cmd.deferLoad) {
                                loadUrl(queuedUrl ?: cmd.url)
                            } else if (queuedUrl != null) {
                                loadUrl(queuedUrl)
                            }
                        }
                    } else if (!cmd.deferLoad) {
                        loadUrl(cmd.url)
                    }
                }
            }
        }
        is WebViewCommand.DestroyTab -> {
            tabsClearingCookies.remove(cmd.tabId)
            pendingDeferredLoadUrls.remove(cmd.tabId)
            destroyWebViewSafely(webViewPool.remove(cmd.tabId))
        }
        is WebViewCommand.FillPassword -> {
            val escaped = JSONObject.quote(cmd.password)
            val js = """
                (function() {
                    var val = $escaped;
                    window._rchubPassword = val;
                    window._rchubPassSubmittedFor = null;
                    window._rchubSignUpClicked = false;
                    var candidates = document.querySelectorAll('input[type="password"], input[name="reg_passwd__"], input[autocomplete="new-password"], input[name*="passwd" i], input[name*="pass" i], input[id*="pass" i], input[placeholder*="password" i], input[placeholder*="পাসওয়ার্ড"], input[placeholder*="পাসওয়ার্ড"], input[aria-label*="password" i], input[aria-label*="পাসওয়ার্ড"], input[aria-label*="পাসওয়ার্ড"]');
                    var target = null;
                    for (var i = 0; i < candidates.length; i++) {
                        var el = candidates[i];
                        if (el.offsetParent !== null || el.getClientRects().length > 0) {
                            target = el;
                            break;
                        }
                    }
                    if (!target && document.activeElement && (document.activeElement.tagName === 'INPUT' || document.activeElement.tagName === 'TEXTAREA')) {
                        target = document.activeElement;
                    }
                    if (target && (target.tagName === 'INPUT' || target.tagName === 'TEXTAREA') && val) {
                        var setter = Object.getOwnPropertyDescriptor(window.HTMLInputElement.prototype, 'value').set;
                        setter.call(target, val);
                        target.dispatchEvent(new Event('input', { bubbles: true }));
                        target.dispatchEvent(new Event('change', { bubbles: true }));
                        return true;
                    }
                    return false;
                })();
            """.trimIndent()
            webViewPool[cmd.tabId]?.takeUnless { isWebViewDestroyed(it) }?.evaluateJavascript(js, null)
            if (cmd.copyToClipboard) {
                clipboard.setText(AnnotatedString(cmd.password))
                onCopyMessage("Password copied & filled")
            }
        }
        is WebViewCommand.FillPhone -> {
            val escaped = JSONObject.quote(cmd.phone)
            val js = """
                (function() {
                    if (window._rchubClearingTab) return false;
                    var val = $escaped;
                    window._rchubAllocatedPhone = val;
                    window._rchubPhoneSubmittedFor = null;
                    window._rchubIdentifySubmittedFor = null;
                    window._rchubIdentifySearchSubmitted = false;
                    window._rchubHadCreateOnBlank = false;
                    window._rchubBlankCreateCount = 0;
                    window._rchubPhoneRequestSent = true;
                    window._rchubWaitingNewNumber = false;
                    window._rchubWaitingProxyForPhone = ${cmd.waitForProxy};
                    window._rchubResultLocked = false;
                    window._rchubPauseErrorUntil = Date.now() + 2600;
                    var candidates = document.querySelectorAll('input[type="tel"], input[name="reg_email__"], input[name="reg_email"], input[name*="contact" i], input[name*="phone" i], input[name*="mobile" i], input[id="contact_point"], input[id*="contact" i], input[id*="phone" i], input[id*="mobile" i], input[autocomplete="tel"], input[inputmode="tel"], input[name="email"], input[id="identify_email"], input[placeholder*="mobile" i], input[placeholder*="phone" i], input[placeholder*="মোবাইল" i], input[placeholder*="নম্বর" i], input[placeholder*="নাম্বার" i], input[aria-label*="mobile" i], input[aria-label*="phone" i], input[aria-label*="মোবাইল" i], input[aria-label*="নম্বর" i], input[aria-label*="নাম্বার" i]');
                    var target = null;
                    for (var i = 0; i < candidates.length; i++) {
                        if (candidates[i].offsetParent !== null || candidates[i].getClientRects().length > 0) {
                            target = candidates[i];
                            break;
                        }
                    }
                    if (target && (target.tagName === 'INPUT' || target.tagName === 'TEXTAREA')) {
                        window._rchubProgrammaticPhoneFill = true;
                        try {
                            target.setAttribute('inputmode', 'none');
                            target.setAttribute('autocomplete', 'off');
                            target.readOnly = false;
                            try { target.dispatchEvent(new FocusEvent('focus', { bubbles: true })); } catch (e) {}
                            var prev = target.value;
                            var proto = target.tagName === 'TEXTAREA' ? window.HTMLTextAreaElement.prototype : window.HTMLInputElement.prototype;
                            var setter = Object.getOwnPropertyDescriptor(proto, 'value').set;
                            if (setter) setter.call(target, val); else target.value = val;
                            try {
                                if (target._valueTracker && typeof target._valueTracker.setValue === 'function') {
                                    target._valueTracker.setValue(prev === val ? '' : prev);
                                }
                            } catch (e) {}
                            try {
                                target.dispatchEvent(new InputEvent('input', { bubbles: true, cancelable: true, inputType: 'insertText', data: String(val || '') }));
                            } catch (e) {
                                target.dispatchEvent(new Event('input', { bubbles: true }));
                            }
                            target.dispatchEvent(new Event('change', { bubbles: true }));
                            try { target.dispatchEvent(new Event('blur', { bubbles: true })); } catch (e) {}
                        } finally {
                            try {
                                target.readOnly = true;
                                target.setAttribute('inputmode', 'none');
                                target.blur();
                            } catch (e) {}
                            window._rchubProgrammaticPhoneFill = false;
                        }
                        if (!window._rchubWaitingProxyForPhone && window._rchubInspectNow) {
                            setTimeout(function() { if (window._rchubInspectNow) window._rchubInspectNow(); }, 50);
                        }
                        return true;
                    }
                    return false;
                })();
            """.trimIndent()
            webViewPool[cmd.tabId]?.takeUnless { isWebViewDestroyed(it) }?.evaluateJavascript(js, null)
            if (cmd.copyToClipboard) {
                clipboard.setText(AnnotatedString(cmd.phone))
                onCopyMessage("Number copied & filled")
            }
        }
        is WebViewCommand.ProceedPhoneSubmit -> {
            val tzJs = if (!cmd.timezone.isNullOrBlank() && cmd.tzOffsetMinutes != null) {
                "if (typeof window.__rcSetTargetTimezone === 'function') { window.__rcSetTargetTimezone(${JSONObject.quote(cmd.timezone)}, ${cmd.tzOffsetMinutes}); }"
            } else {
                ""
            }
            webViewPool[cmd.tabId]?.takeUnless { isWebViewDestroyed(it) }?.evaluateJavascript(
                """
                (function() {
                    $tzJs
                    window._rchubWaitingProxyForPhone = false;
                    window._rchubPauseErrorUntil = Date.now() + 2600;
                    if (window._rchubInspectNow) { window._rchubInspectNow(); }
                })();
                """.trimIndent(),
                null
            )
        }
        is WebViewCommand.FillOtp -> {
            val escaped = JSONObject.quote(cmd.otp)
            val js = """
                (function() {
                    var val = $escaped;
                    window._rchubOtp = val;
                    window._rchubOtpSubmittedFor = null;
                    var candidates = document.querySelectorAll('input[name="code"], input[name="n"], input[autocomplete="one-time-code"], input[name*="code" i], input[id*="code" i], input[placeholder*="code" i], input[placeholder*="কোড"]');
                    for (var i = 0; i < candidates.length; i++) {
                        var el = candidates[i];
                        if (el.offsetParent !== null || el.getClientRects().length > 0) {
                            var setter = Object.getOwnPropertyDescriptor(window.HTMLInputElement.prototype, 'value').set;
                            setter.call(el, val);
                            el.dispatchEvent(new Event('input', { bubbles: true }));
                            el.dispatchEvent(new Event('change', { bubbles: true }));
                            return true;
                        }
                    }
                    return false;
                })();
            """.trimIndent()
            webViewPool[cmd.tabId]?.takeUnless { isWebViewDestroyed(it) }?.evaluateJavascript(js, null)
        }
        is WebViewCommand.ProceedSignUpClick -> {
            webViewPool[cmd.tabId]?.takeUnless { isWebViewDestroyed(it) }?.evaluateJavascript(
                "if (window._rchubConfirmSignUpClick) { window._rchubConfirmSignUpClick(); }",
                null
            )
        }
    }
}

@Immutable
data class WebHostTabEntry(
    val tabId: Int,
    val browserSlot: Int,
    val initialUrl: String,
    val profileNameOverride: String? = null,
    val isChecker: Boolean = false,
    val deviceProfile: BrowserDeviceProfile = BrowserDevicePool.fallbackProfile(browserSlot),
    val deferInitialLoad: Boolean = false
)

@Composable
fun HiddenWebViewHost(
    hostEntries: List<WebHostTabEntry>,
    getLiveTabSession: (Int) -> WebTabSession?,
    getLiveCheckerSession: (Int) -> NumberCheckSession? = { null },
    getLivePassword: () -> String,
    getCreateQuality: () -> CreateQuality = { CreateQuality.MEDIUM },
    webViewPool: MutableMap<Int, WebView>,
    onUpdateTabWebState: (
        tabId: Int,
        url: String?,
        title: String?,
        progress: Int?,
        isLoading: Boolean?,
        canGoBack: Boolean?,
        canGoForward: Boolean?
    ) -> Unit,
    onAccountCreated: (tabId: Int, cUser: String, fullCookie: String) -> Unit,
    onAccountFailed: (tabId: Int, reason: String) -> Unit,
    onInvalidNumber: (tabId: Int, reason: String) -> Unit,
    onPhoneStepInvalidNumber: (tabId: Int, reason: String) -> Unit = onInvalidNumber,
    onPhoneFieldReached: (tabId: Int) -> Unit = {},
    onStepStatus: (tabId: Int, status: String) -> Unit,
    onIdentifySearchSubmitted: (tabId: Int) -> Unit,
    onIdentifyFreshNumber: (tabId: Int) -> Unit,
    onIdentifyAccountFound: (tabId: Int) -> Unit,
    onBeforeSignUpClick: (tabId: Int) -> Unit
) {
    val context = LocalContext.current

    // Compact fixed-size offscreen host avoids multi-megabyte full-screen GPU Skia mailboxes per WebView
    Box(
        modifier = Modifier
            .fillMaxSize()
            .alpha(0.01f)
    ) {
        val rows = remember(hostEntries) { hostEntries.chunked(2) }
        Column(modifier = Modifier.fillMaxSize()) {
            rows.forEach { rowEntries ->
                Row(
                    modifier = Modifier.fillMaxWidth()
                ) {
                    rowEntries.forEach { entry ->
                        val pooledPresent = webViewPool[entry.tabId] != null
                        Box(
                            modifier = Modifier.requiredSize(240.dp, 360.dp)
                        ) {
                            androidx.compose.runtime.key(entry.tabId, pooledPresent) {
                                AndroidView(
                                    modifier = Modifier.fillMaxSize(),
                                    factory = { ctx ->
                                        FrameLayout(ctx).apply {
                                            isSoundEffectsEnabled = false
                                            layoutParams = ViewGroup.LayoutParams(
                                                ViewGroup.LayoutParams.MATCH_PARENT,
                                                ViewGroup.LayoutParams.MATCH_PARENT
                                            )
                                        }
                                    },
                                    update = { container ->
                                        val existing = webViewPool[entry.tabId]
                                        val webView = if (existing != null && !isWebViewDestroyed(existing)) {
                                            existing
                                        } else {
                                            createConfiguredWebView(
                                                context = context,
                                                tabId = entry.tabId,
                                                initialUrl = entry.initialUrl,
                                                browserSlot = entry.browserSlot,
                                                profileNameOverride = entry.profileNameOverride,
                                                isChecker = entry.isChecker,
                                                isCreateKeyboardBlocked = {
                                                    entry.isChecker ||
                                                        getLiveTabSession(entry.tabId)?.accountOutcome == WebAccountOutcome.IN_PROGRESS
                                                },
                                                initialDeviceProfile = entry.deviceProfile,
                                                getLiveDeviceProfile = {
                                                    if (entry.isChecker) {
                                                        getLiveCheckerSession(entry.tabId)?.deviceProfile ?: entry.deviceProfile
                                                    } else {
                                                        getLiveTabSession(entry.tabId)?.deviceProfile ?: entry.deviceProfile
                                                    }
                                                },
                                                getCreateQuality = getCreateQuality,
                                                isInitialLoadDeferred = {
                                                    if (entry.isChecker) {
                                                        getLiveCheckerSession(entry.tabId)?.isProxyConnecting ?: entry.deferInitialLoad
                                                    } else {
                                                        getLiveTabSession(entry.tabId)?.isProxyConnecting ?: entry.deferInitialLoad
                                                    }
                                                },
                                                getAllocatedPhone = {
                                                    if (entry.isChecker) {
                                                        getLiveCheckerSession(entry.tabId)?.allocatedNumber?.let {
                                                            it.fullNumber.ifBlank { "+${it.noPlusNumber}" }
                                                        }
                                                    } else {
                                                        getLiveTabSession(entry.tabId)
                                                            ?.takeUnless { it.isWaitingPhoneDelay || it.isProxyConnecting }
                                                            ?.allocatedNumber
                                                            ?.let { it.fullNumber.ifBlank { "+${it.noPlusNumber}" } }
                                                    }
                                                },
                                                getPassword = getLivePassword,
                                                isIdentifyStage = {
                                                    if (entry.isChecker) {
                                                        true
                                                    } else {
                                                        getLiveTabSession(entry.tabId)?.isIdentifyStage == true
                                                    }
                                                },
                                                isIdentifySearchSubmitted = {
                                                    if (entry.isChecker) {
                                                        getLiveCheckerSession(entry.tabId)?.isIdentifySearchSubmitted == true
                                                    } else {
                                                        getLiveTabSession(entry.tabId)?.isIdentifySearchSubmitted == true
                                                    }
                                                },
                                                onAccountCreated = onAccountCreated,
                                                onAccountFailed = onAccountFailed,
                                                onInvalidNumber = onInvalidNumber,
                                                onPhoneStepInvalidNumber = onPhoneStepInvalidNumber,
                                                onPhoneFieldReached = onPhoneFieldReached,
                                                onStepStatus = onStepStatus,
                                                onIdentifySearchSubmitted = onIdentifySearchSubmitted,
                                                onIdentifyFreshNumber = onIdentifyFreshNumber,
                                                onIdentifyAccountFound = onIdentifyAccountFound,
                                                onBeforeSignUpClick = onBeforeSignUpClick,
                                                onRenderProcessGone = { deadTabId, deadView, _ ->
                                                    if (deadView != null && webViewPool[deadTabId] === deadView) {
                                                        webViewPool.remove(deadTabId)
                                                    }
                                                    destroyWebViewSafely(deadView)
                                                },
                                                onUpdateState = onUpdateTabWebState
                                            ).also { created ->
                                                webViewPool[entry.tabId] = created
                                            }
                                        }
                                        if (container.childCount != 1 || container.getChildAt(0) !== webView) {
                                            (webView.parent as? ViewGroup)?.removeView(webView)
                                            container.removeAllViews()
                                            container.addView(
                                                webView,
                                                FrameLayout.LayoutParams(
                                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                                    ViewGroup.LayoutParams.MATCH_PARENT
                                                )
                                            )
                                        }
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
