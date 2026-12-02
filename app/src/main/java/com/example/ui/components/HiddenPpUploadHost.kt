package com.example.ui.components

import android.annotation.SuppressLint
import android.net.Uri
import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.FileProvider
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.example.core.ProfilePicturePool
import com.example.ui.state.BackgroundPpTask
import kotlinx.coroutines.delay

private const val HIDDEN_PP_MOBILE_UA =
    "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.6478.122 Mobile Safari/537.36"
private const val HIDDEN_PP_PROFILE_URL = "https://m.facebook.com/profile.php"

private class HiddenPpJsBridge(
    private val webView: WebView,
    private val onPpStage: (stage: String, detail: String) -> Unit,
    private val onNativeTapRequested: (stage: String, detail: String, normX: Float, normY: Float) -> Unit
) {
    @JavascriptInterface
    fun reportPpStage(stage: String, detail: String) {
        webView.post { onPpStage(stage, detail) }
    }

    @JavascriptInterface
    fun requestNativeTap(stage: String, detail: String, normX: Float, normY: Float) {
        webView.post { onNativeTapRequested(stage, detail, normX, normY) }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun HiddenPpUploadHost(
    task: BackgroundPpTask,
    onMarkPpDone: (cUser: String, photoPath: String?) -> Unit,
    onUpdateStatusMessage: (cUser: String, message: String) -> Unit,
    onMessage: (String) -> Unit,
    onFinished: (nonce: Long) -> Unit
) {
    key(task.nonce, task.record.cUser) {
        val context = LocalContext.current
        val record = task.record
        var webViewRef by remember { mutableStateOf<WebView?>(null) }
        var autoPpState by remember {
            mutableStateOf(
                AutoPpUploadState(
                    category = task.category,
                    phase = AutoPpPhase.LOADING_PHOTO,
                    statusText = "Picking ${task.category.label} photo..."
                )
            )
        }
        val latestAutoPpState by rememberUpdatedState(autoPpState)
        var lastNativeTapAtMs by remember { mutableLongStateOf(0L) }
        var lastTapStage by remember { mutableStateOf("") }
        var completionNotified by remember { mutableStateOf(false) }

        fun finishWithMessage(statusMsg: String, snackMsg: String) {
            if (completionNotified) return
            completionNotified = true
            onUpdateStatusMessage(record.cUser, statusMsg)
            onMessage(snackMsg)
            onFinished(task.nonce)
        }

        fun handlePpStage(stage: String, detail: String) {
            val st = latestAutoPpState
            if (st.phase == AutoPpPhase.DONE || st.phase == AutoPpPhase.ERROR) return
            val wv = webViewRef
            val now = System.currentTimeMillis()

            when (stage) {
                "profile_trigger_clicked" -> {
                    autoPpState = st.copy(
                        statusText = detail,
                        profileTriggerAttempts = st.profileTriggerAttempts + 1
                    )
                }
                "wizard_step_clicked" -> {
                    autoPpState = st.copy(statusText = detail)
                }
                "menu_option_clicked" -> {
                    autoPpState = st.copy(
                        statusText = detail,
                        menuOptionClicked = true
                    )
                }
                "file_injected" -> {
                    autoPpState = st.copy(
                        phase = AutoPpPhase.UPLOADING_PHOTO,
                        statusText = detail,
                        fileInjectedAtMs = if (st.fileInjectedAtMs > 0L) st.fileInjectedAtMs else now,
                        submissionCount = maxOf(st.submissionCount, 1)
                    )
                }
                "save_clicked" -> {
                    autoPpState = st.copy(
                        phase = AutoPpPhase.UPLOADING_PHOTO,
                        statusText = detail,
                        saveClickedAtMs = now,
                        submissionCount = st.submissionCount + 1
                    )
                }
                "upload_done" -> {
                    if (completionNotified) return
                    completionNotified = true
                    autoPpState = st.copy(
                        phase = AutoPpPhase.DONE,
                        statusText = "Profile Uploaded"
                    )
                    onMarkPpDone(record.cUser, st.photo?.file?.absolutePath)
                    onUpdateStatusMessage(record.cUser, "Profile Uploaded")
                    onMessage("Profile Uploaded (${st.category.label})")
                    if (wv != null && !isWebViewDestroyed(wv)) {
                        val cur = wv.url.orEmpty()
                        if (!cur.contains("m.facebook.com") || cur.contains("profile_picture")) {
                            wv.loadUrl(HIDDEN_PP_PROFILE_URL)
                        } else {
                            wv.reload()
                        }
                    }
                }
                "pp_problem", "checkpoint_error" -> {
                    val msg = "please menual pp and 2fa this account has problem \uD83E\uDD72"
                    autoPpState = st.copy(phase = AutoPpPhase.ERROR, statusText = msg)
                    finishWithMessage(msg, msg)
                }
                "pp_not_available" -> {
                    val msg = "this account 2fa not available"
                    autoPpState = st.copy(phase = AutoPpPhase.ERROR, statusText = msg)
                    finishWithMessage(msg, msg)
                }
            }
        }

        fun handleNativeTap(stage: String, detail: String, normX: Float, normY: Float) {
            val st = latestAutoPpState
            if (st.phase == AutoPpPhase.DONE || st.phase == AutoPpPhase.ERROR) return
            val wv = webViewRef ?: return
            if (isWebViewDestroyed(wv)) return

            val now = System.currentTimeMillis()
            val cooldown = if (stage == lastTapStage) 1800L else 650L
            if (now - lastNativeTapAtMs < cooldown) return

            lastNativeTapAtMs = now
            lastTapStage = stage
            dispatchWebViewTap(wv, normX, normY)
            handlePpStage(stage, detail)
        }

        // Prepare photo from category pool and start driving hidden WebView
        LaunchedEffect(task.nonce) {
            val prepared = runCatching {
                ProfilePicturePool.acquirePhoto(context, task.category)
            }.getOrNull()

            if (prepared == null) {
                val msg = "Could not prepare ${task.category.label} photo"
                autoPpState = autoPpState.copy(phase = AutoPpPhase.ERROR, statusText = msg)
                finishWithMessage(msg, msg)
                return@LaunchedEffect
            }

            val nextState = autoPpState.copy(
                photo = prepared,
                phase = AutoPpPhase.SELECTING_ON_PROFILE,
                statusText = "Clicking profile picture on m.facebook.com...",
                startedAtMs = System.currentTimeMillis()
            )
            autoPpState = nextState

            val wv = webViewRef
            if (wv != null && !isWebViewDestroyed(wv)) {
                val cur = wv.url.orEmpty()
                if (!cur.contains("m.facebook.com") || cur.contains("checkpoint")) {
                    wv.loadUrl(HIDDEN_PP_PROFILE_URL)
                } else {
                    wv.evaluateJavascript(
                        buildPpAutoUploadJs(prepared, nextState, System.currentTimeMillis()),
                        null
                    )
                }
            }
        }

        // Automation loop + graceful teardown delay after upload_done
        LaunchedEffect(autoPpState.photo?.file?.absolutePath, autoPpState.phase) {
            val st = autoPpState
            if (st.phase == AutoPpPhase.DONE) {
                delay(1500L)
                onFinished(task.nonce)
                return@LaunchedEffect
            }
            if (st.phase != AutoPpPhase.SELECTING_ON_PROFILE && st.phase != AutoPpPhase.UPLOADING_PHOTO) {
                return@LaunchedEffect
            }
            while (true) {
                val current = latestAutoPpState
                if (current.phase != AutoPpPhase.SELECTING_ON_PROFILE && current.phase != AutoPpPhase.UPLOADING_PHOTO) {
                    break
                }
                val photo = current.photo ?: break
                val now = System.currentTimeMillis()
                val elapsedMs = now - current.startedAtMs
                val wv = webViewRef

                if (elapsedMs >= 65_000L) {
                    val timeoutMsg = "pp failed: timed out"
                    autoPpState = current.copy(phase = AutoPpPhase.ERROR, statusText = timeoutMsg)
                    finishWithMessage(timeoutMsg, timeoutMsg)
                    break
                } else if (wv != null && !isWebViewDestroyed(wv)) {
                    wv.evaluateJavascript(buildPpAutoUploadJs(photo, current, now), null)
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
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                        val wv = AutomatedWebView(ctx) { true }.apply {
                            isSoundEffectsEnabled = false
                            isFocusable = false
                            isFocusableInTouchMode = false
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
                                    WebViewCompat.setProfile(this, "rc_account_tool_pp")
                                    cm = WebViewCompat.getProfile(this).cookieManager
                                }
                            }
                            cm.setAcceptCookie(true)
                            cm.setAcceptThirdPartyCookies(this, true)
                            cm.removeAllCookies {
                                injectAccountCookies(cm, record.cookie)
                                post { loadUrl(HIDDEN_PP_PROFILE_URL) }
                            }
                            settings.apply {
                                javaScriptEnabled = true
                                domStorageEnabled = true
                                databaseEnabled = true
                                allowFileAccess = false
                                allowContentAccess = true
                                useWideViewPort = true
                                loadWithOverviewMode = true
                                userAgentString = HIDDEN_PP_MOBILE_UA
                                cacheMode = WebSettings.LOAD_DEFAULT
                            }
                            addJavascriptInterface(
                                HiddenPpJsBridge(
                                    webView = this,
                                    onPpStage = { stage, detail -> handlePpStage(stage, detail) },
                                    onNativeTapRequested = { stage, detail, normX, normY ->
                                        handleNativeTap(stage, detail, normX, normY)
                                    }
                                ),
                                "RchubAccountToolBridge"
                            )
                            webChromeClient = object : WebChromeClient() {
                                override fun onShowFileChooser(
                                    webView: WebView?,
                                    filePathCallback: ValueCallback<Array<Uri>>?,
                                    fileChooserParams: FileChooserParams?
                                ): Boolean {
                                    val autoSt = latestAutoPpState
                                    val autoPhoto = autoSt.photo
                                    if (
                                        autoPhoto != null &&
                                        (autoSt.phase == AutoPpPhase.SELECTING_ON_PROFILE || autoSt.phase == AutoPpPhase.UPLOADING_PHOTO)
                                    ) {
                                        val contentUri = runCatching {
                                            FileProvider.getUriForFile(
                                                context,
                                                "${context.packageName}.fileprovider",
                                                autoPhoto.file
                                            )
                                        }.getOrElse { Uri.fromFile(autoPhoto.file) }
                                        filePathCallback?.onReceiveValue(arrayOf(contentUri))
                                        handlePpStage("file_injected", "Photo attached — waiting for Save step...")
                                        return true
                                    }
                                    filePathCallback?.onReceiveValue(null)
                                    return true
                                }
                            }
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
                                    finishWithMessage("PP renderer restarted — tap PP to retry", "PP upload interrupted")
                                    return true
                                }

                                override fun onPageFinished(view: WebView?, url: String?) {
                                    if (view == null || isWebViewDestroyed(view)) return
                                    val st = latestAutoPpState
                                    val photo = st.photo
                                    if (
                                        photo != null &&
                                        (st.phase == AutoPpPhase.SELECTING_ON_PROFILE || st.phase == AutoPpPhase.UPLOADING_PHOTO)
                                    ) {
                                        view.evaluateJavascript(
                                            buildPpAutoUploadJs(photo, st, System.currentTimeMillis()),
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
