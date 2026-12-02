package com.example.ui.components

import android.annotation.SuppressLint
import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.viewinterop.AndroidView
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.example.core.TotpGenerator
import com.example.ui.state.BackgroundTwoFaTask
import kotlinx.coroutines.delay

private const val HIDDEN_2FA_MOBILE_UA =
    "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.6478.122 Mobile Safari/537.36"
private const val HIDDEN_ACCOUNTS_CENTER_2FA_URL =
    "https://accountscenter.facebook.com/password_and_security/two_factor"
private const val HIDDEN_M_FB_2FA_SETTINGS_URL =
    "https://m.facebook.com/security/2fac/settings/"

private class HiddenTwoFaJsBridge(
    private val webView: WebView,
    private val onTwoFaDetected: (String) -> Unit,
    private val onTwoFaStage: (stage: String, detail: String) -> Unit,
    private val onNativeTwoFaTapRequested: (stage: String, detail: String, normX: Float, normY: Float) -> Unit
) {
    @JavascriptInterface
    fun reportTwoFactorSecret(rawSecret: String) {
        val normalized = TotpGenerator.normalizeSecret(rawSecret)
        if (normalized.length >= 16 && TotpGenerator.generateNow(normalized) != null) {
            webView.post { onTwoFaDetected(normalized) }
        }
    }

    @JavascriptInterface
    fun reportTwoFaStage(stage: String, detail: String) {
        webView.post { onTwoFaStage(stage, detail) }
    }

    @JavascriptInterface
    fun requestNativeTwoFaTap(stage: String, detail: String, normX: Float, normY: Float) {
        webView.post { onNativeTwoFaTapRequested(stage, detail, normX, normY) }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun HiddenTwoFaSetupHost(
    task: BackgroundTwoFaTask,
    onSaveTwoFaKey: (cUser: String, secret: String) -> Unit,
    onUpdateStatusMessage: (cUser: String, message: String) -> Unit,
    onMessage: (String) -> Unit,
    onFinished: (nonce: Long) -> Unit
) {
    key(task.nonce, task.record.cUser) {
        val record = task.record
        var webViewRef by remember { mutableStateOf<WebView?>(null) }
        var twoFaDraft by remember { mutableStateOf("") }
        var lastAutoSavedSecret by remember { mutableStateOf("") }
        var autoTwoFaState by remember {
            mutableStateOf(
                AutoTwoFaState(
                    enabled = true,
                    phase = AutoTwoFaPhase.RUNNING,
                    stepIndex = 1,
                    statusText = "Opening Accounts Center 2FA...",
                    startedAtMs = System.currentTimeMillis()
                )
            )
        }
        val latestAutoTwoFaState by rememberUpdatedState(autoTwoFaState)
        var lastTwoFaTapAtMs by remember { mutableLongStateOf(0L) }
        var lastTwoFaTapStage by remember { mutableStateOf("") }
        var completionNotified by remember { mutableStateOf(false) }

        fun finishWithMessage(statusMsg: String, snackMsg: String) {
            if (completionNotified) return
            completionNotified = true
            onUpdateStatusMessage(record.cUser, statusMsg)
            onMessage(snackMsg)
            onFinished(task.nonce)
        }

        fun handleTwoFaStage(stage: String, detail: String) {
            val st = latestAutoTwoFaState
            if (st.phase == AutoTwoFaPhase.DONE || st.phase == AutoTwoFaPhase.ERROR) return
            val wv = webViewRef
            val now = System.currentTimeMillis()

            when (stage) {
                "fallback_settings" -> {
                    if (!st.fallbackSettingsTried && wv != null && !isWebViewDestroyed(wv)) {
                        autoTwoFaState = st.copy(
                            statusText = detail,
                            fallbackSettingsTried = true,
                            stepIndex = 1
                        )
                        wv.loadUrl(HIDDEN_M_FB_2FA_SETTINGS_URL)
                    }
                }
                "twofa_step", "twofa_enter_code" -> {
                    autoTwoFaState = st.copy(
                        statusText = detail,
                        stepIndex = if (twoFaDraft.isNotBlank()) 2 else 1
                    )
                }
                "code_filled" -> {
                    val snap = TotpGenerator.generateNow(twoFaDraft)
                    autoTwoFaState = st.copy(
                        statusText = detail,
                        stepIndex = 3,
                        lastFilledCode = snap?.code.orEmpty(),
                        codeFilledAtMs = now
                    )
                }
                "code_submitted" -> {
                    autoTwoFaState = st.copy(
                        statusText = detail,
                        stepIndex = 3,
                        codeSubmittedAtMs = now
                    )
                }
                "twofa_done" -> {
                    if (completionNotified) return
                    completionNotified = true
                    if (twoFaDraft.isNotBlank() && twoFaDraft != lastAutoSavedSecret) {
                        lastAutoSavedSecret = twoFaDraft
                        onSaveTwoFaKey(record.cUser, twoFaDraft)
                    }
                    autoTwoFaState = st.copy(
                        phase = AutoTwoFaPhase.DONE,
                        stepIndex = 4,
                        statusText = "2fa arlady created"
                    )
                    onUpdateStatusMessage(record.cUser, "2fa arlady created")
                    onMessage("2fa arlady created")
                }
                "twofa_already_created" -> {
                    autoTwoFaState = st.copy(
                        phase = AutoTwoFaPhase.DONE,
                        stepIndex = 4,
                        statusText = "2fa arlady created"
                    )
                    finishWithMessage("2fa arlady created", "2fa arlady created")
                }
                "twofa_not_available", "checkpoint_error" -> {
                    autoTwoFaState = st.copy(
                        phase = AutoTwoFaPhase.ERROR,
                        statusText = "this account 2fa not available"
                    )
                    finishWithMessage("this account 2fa not available", "this account 2fa not available")
                }
            }
        }

        fun handleNativeTwoFaTap(stage: String, detail: String, normX: Float, normY: Float) {
            val st = latestAutoTwoFaState
            if (!st.enabled || st.phase != AutoTwoFaPhase.RUNNING) return
            val wv = webViewRef ?: return
            if (isWebViewDestroyed(wv)) return

            val now = System.currentTimeMillis()
            val cooldown = if (stage == lastTwoFaTapStage) 1600L else 650L
            if (now - lastTwoFaTapAtMs < cooldown) return

            lastTwoFaTapAtMs = now
            lastTwoFaTapStage = stage
            dispatchWebViewTap(wv, normX, normY)
            handleTwoFaStage(stage, detail)
        }

        // Background 2FA automation driver + 30s max timeout + graceful teardown after Done tap
        LaunchedEffect(task.nonce, twoFaDraft, autoTwoFaState.phase) {
            if (autoTwoFaState.phase == AutoTwoFaPhase.DONE) {
                delay(1500L)
                onFinished(task.nonce)
                return@LaunchedEffect
            }
            if (autoTwoFaState.phase != AutoTwoFaPhase.RUNNING) {
                return@LaunchedEffect
            }
            while (true) {
                val st = latestAutoTwoFaState
                if (st.phase != AutoTwoFaPhase.RUNNING) break
                val now = System.currentTimeMillis()
                if (now - st.startedAtMs >= 30_000L) {
                    val timeoutMsg = "2fa failed: timed out after 30s"
                    autoTwoFaState = st.copy(phase = AutoTwoFaPhase.ERROR, statusText = timeoutMsg)
                    finishWithMessage(timeoutMsg, timeoutMsg)
                    break
                }
                val wv = webViewRef
                if (wv != null && !isWebViewDestroyed(wv)) {
                    val liveSnap = TotpGenerator.generateNow(twoFaDraft, now)
                    wv.evaluateJavascript(
                        buildTwoFaAutoSetupJs(
                            accountPassword = record.password,
                            detectedSecret = twoFaDraft,
                            totpCode = liveSnap?.code,
                            secondsRemaining = liveSnap?.secondsRemaining ?: 30,
                            state = st
                        ),
                        null
                    )
                }
                delay(500L)
            }
        }

        DisposableEffect(task.nonce) {
            onDispose {
                destroyWebViewSafely(webViewRef)
                webViewRef = null
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .alpha(0.01f)
        ) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    FrameLayout(ctx).apply {
                        isSoundEffectsEnabled = false
                        isFocusable = false
                        isFocusableInTouchMode = false
                        descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                        val wv = AutomatedWebView(ctx) { true }.apply {
                            isSoundEffectsEnabled = false
                            isFocusable = false
                            isFocusableInTouchMode = false
                            descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_BOUND, false)
                            }
                            layoutParams = FrameLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT
                            )
                            visibility = View.VISIBLE
                            var cm = CookieManager.getInstance()
                            if (runCatching { WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE) }.getOrDefault(false)) {
                                runCatching {
                                    WebViewCompat.setProfile(this, "rc_account_tool_2fa")
                                    cm = WebViewCompat.getProfile(this).cookieManager
                                }
                            }
                            cm.setAcceptCookie(true)
                            cm.setAcceptThirdPartyCookies(this, true)
                            cm.removeAllCookies {
                                injectAccountCookies(cm, record.cookie)
                                post { loadUrl(HIDDEN_ACCOUNTS_CENTER_2FA_URL) }
                            }
                            settings.apply {
                                javaScriptEnabled = true
                                domStorageEnabled = true
                                databaseEnabled = true
                                allowFileAccess = false
                                allowContentAccess = true
                                useWideViewPort = true
                                loadWithOverviewMode = true
                                userAgentString = HIDDEN_2FA_MOBILE_UA
                                cacheMode = WebSettings.LOAD_DEFAULT
                            }
                            addJavascriptInterface(
                                HiddenTwoFaJsBridge(
                                    webView = this,
                                    onTwoFaDetected = { detected ->
                                        val currentClean = TotpGenerator.normalizeSecret(twoFaDraft)
                                        val shouldAccept = currentClean.isBlank() ||
                                            detected.length > currentClean.length ||
                                            (detected != currentClean && detected.length >= currentClean.length)
                                        if (shouldAccept && twoFaDraft != detected) {
                                            twoFaDraft = detected
                                        }
                                        val activeSecret = if (shouldAccept) detected else currentClean
                                        val st = latestAutoTwoFaState
                                        if (
                                            st.phase == AutoTwoFaPhase.RUNNING &&
                                            shouldAccept &&
                                            st.lastFilledCode.isBlank()
                                        ) {
                                            autoTwoFaState = st.copy(
                                                stepIndex = maxOf(st.stepIndex, 2),
                                                statusText = "Key captured (${activeSecret.length} chars) — moving to code entry..."
                                            )
                                        }
                                    },
                                    onTwoFaStage = { stage, detail -> handleTwoFaStage(stage, detail) },
                                    onNativeTwoFaTapRequested = { stage, detail, normX, normY ->
                                        handleNativeTwoFaTap(stage, detail, normX, normY)
                                    }
                                ),
                                "RchubAccountToolBridge"
                            )
                            webViewClient = object : WebViewClient() {
                                @SuppressLint("NewApi")
                                override fun onRenderProcessGone(
                                    view: WebView?,
                                    detail: RenderProcessGoneDetail?
                                ): Boolean {
                                    destroyWebViewSafely(view)
                                    if (webViewRef === view) {
                                        webViewRef = null
                                    }
                                    finishWithMessage("2FA renderer restarted — tap 2FA to retry", "2FA setup interrupted")
                                    return true
                                }

                                override fun onPageFinished(view: WebView?, url: String?) {
                                    if (view == null || isWebViewDestroyed(view)) return
                                    val st = latestAutoTwoFaState
                                    if (st.phase == AutoTwoFaPhase.RUNNING) {
                                        val liveSnap = TotpGenerator.generateNow(twoFaDraft)
                                        view.evaluateJavascript(
                                            buildTwoFaAutoSetupJs(
                                                accountPassword = record.password,
                                                detectedSecret = twoFaDraft,
                                                totpCode = liveSnap?.code,
                                                secondsRemaining = liveSnap?.secondsRemaining ?: 30,
                                                state = st
                                            ),
                                            null
                                        )
                                    }
                                }
                            }
                        }
                        webViewRef = wv
                        addView(wv)
                    }
                }
            )
        }
    }
}
