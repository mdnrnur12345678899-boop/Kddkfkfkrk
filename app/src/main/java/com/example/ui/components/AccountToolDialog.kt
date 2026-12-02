package com.example.ui.components

import android.annotation.SuppressLint
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.view.MotionEvent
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
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import android.graphics.BitmapFactory
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.Face3
import androidx.compose.material.icons.filled.Landscape
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.example.core.PpCategory
import com.example.core.ProfilePicturePool
import com.example.core.TotpCodeSnapshot
import com.example.core.TotpGenerator
import com.example.ui.state.AccountActionTool
import com.example.ui.state.AccountActionToolMode
import com.example.ui.theme.JetBrainsMonoFontFamily
import kotlinx.coroutines.delay

private const val MOBILE_CHROME_UA =
    "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.6478.122 Mobile Safari/537.36"
private const val M_FB_PROFILE_URL = "https://m.facebook.com/profile.php"
private const val MBASIC_PP_URL = "https://mbasic.facebook.com/profile_picture"
private const val ACCOUNTS_CENTER_2FA_URL =
    "https://accountscenter.facebook.com/password_and_security/two_factor"
private const val M_FB_2FA_SETTINGS_URL = "https://m.facebook.com/security/2fac/settings/"

private class AccountToolJsBridge(
    private val webView: WebView,
    private val onTwoFaDetected: (String) -> Unit,
    private val onPpStage: (stage: String, detail: String) -> Unit,
    private val onNativeTapRequested: (stage: String, detail: String, normX: Float, normY: Float) -> Unit,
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
    fun reportPpStage(stage: String, detail: String) {
        webView.post { onPpStage(stage, detail) }
    }

    @JavascriptInterface
    fun requestNativeTap(stage: String, detail: String, normX: Float, normY: Float) {
        webView.post { onNativeTapRequested(stage, detail, normX, normY) }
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

internal fun dispatchWebViewTap(webView: WebView, normX: Float, normY: Float) {
    if (isWebViewDestroyed(webView) || webView.width <= 0 || webView.height <= 0) return
    val x = normX.coerceIn(0.02f, 0.98f) * webView.width.toFloat()
    val y = normY.coerceIn(0.02f, 0.98f) * webView.height.toFloat()
    val downTime = SystemClock.uptimeMillis()
    val down = MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, x, y, 0)
    webView.dispatchTouchEvent(down)
    down.recycle()
    webView.postDelayed({
        if (!isWebViewDestroyed(webView)) {
            val up = MotionEvent.obtain(downTime, downTime + 45L, MotionEvent.ACTION_UP, x, y, 0)
            webView.dispatchTouchEvent(up)
            up.recycle()
        }
    }, 45L)
}

internal fun injectAccountCookies(cookieManager: CookieManager, rawCookie: String) {
    cookieManager.setAcceptCookie(true)
    val domains = listOf(
        "https://m.facebook.com",
        "https://mbasic.facebook.com",
        "https://www.facebook.com",
        "https://upload.facebook.com",
        "https://accountscenter.facebook.com",
        "https://limited.facebook.com"
    )
    val pairs = rawCookie.split(';')
        .map { it.trim() }
        .filter { '=' in it }
        .filterNot {
            val k = it.substringBefore('=').trim().lowercase()
            k in setOf("path", "domain", "expires", "max-age", "secure", "httponly", "samesite")
        }
    domains.forEach { domain ->
        pairs.forEach { pair ->
            cookieManager.setCookie(domain, "$pair; Domain=.facebook.com; Path=/")
        }
    }
    runCatching { cookieManager.flush() }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun AccountToolDialog(
    tool: AccountActionTool,
    onDismiss: () -> Unit,
    onMarkPpDone: (cUser: String, photoPath: String?) -> Unit,
    onSaveTwoFaKey: (cUser: String, secret: String) -> Unit,
    onUpdateStatusMessage: (cUser: String, message: String) -> Unit = { _, _ -> },
    onMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val record = tool.record
    val isPpMode = tool.mode == AccountActionToolMode.PP
    val clipboard = LocalClipboardManager.current

    val initialUrl = if (isPpMode) M_FB_PROFILE_URL else ACCOUNTS_CENTER_2FA_URL

    var currentUrl by remember(record.cUser, tool.mode) { mutableStateOf(initialUrl) }
    var loadProgress by remember { mutableIntStateOf(0) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var pendingFileCallback by remember { mutableStateOf<ValueCallback<Array<Uri>>?>(null) }
    var isCurtainActive by remember(record.cUser, tool.mode) { mutableStateOf(true) }

    // PP Auto-Upload State
    var uploadRequestNonce by remember(record.cUser, tool.mode) {
        mutableIntStateOf(if (tool.initialCategory != null) 1 else 0)
    }
    var pendingRequestedCategory by remember(record.cUser, tool.mode) {
        mutableStateOf<PpCategory?>(tool.initialCategory)
    }
    var autoPpState by remember(record.cUser, tool.mode) { mutableStateOf<AutoPpUploadState?>(null) }
    val latestAutoPpState by rememberUpdatedState(autoPpState)
    var lastNativeTapAtMs by remember(record.cUser, tool.mode) { mutableLongStateOf(0L) }
    var lastTapStage by remember(record.cUser, tool.mode) { mutableStateOf("") }

    // 2FA State — always start empty so clicking 2FA resets any previous key until freshly captured
    var twoFaDraft by remember(record.cUser, tool.mode) {
        mutableStateOf("")
    }
    var lastAutoSavedSecret by remember(record.cUser, tool.mode) {
        mutableStateOf("")
    }
    var autoTwoFaState by remember(record.cUser, tool.mode) {
        mutableStateOf(AutoTwoFaState())
    }
    val latestAutoTwoFaState by rememberUpdatedState(autoTwoFaState)
    var lastTwoFaTapAtMs by remember(record.cUser, tool.mode) { mutableLongStateOf(0L) }
    var lastTwoFaTapStage by remember(record.cUser, tool.mode) { mutableStateOf("") }
    var tickMs by remember { mutableLongStateOf(System.currentTimeMillis()) }

    fun handlePpStage(stage: String, detail: String) {
        val st = latestAutoPpState ?: return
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
                        wv.loadUrl(M_FB_PROFILE_URL)
                    } else {
                        wv.reload()
                    }
                }
            }
            "pp_problem" -> {
                autoPpState = st.copy(
                    phase = AutoPpPhase.ERROR,
                    statusText = "please menual pp and 2fa this account has problem 🥲"
                )
                onUpdateStatusMessage(record.cUser, "please menual pp and 2fa this account has problem 🥲")
                onMessage("please menual pp and 2fa this account has problem 🥲")
            }
            "pp_not_available" -> {
                autoPpState = st.copy(
                    phase = AutoPpPhase.ERROR,
                    statusText = "this account 2fa not available"
                )
                onUpdateStatusMessage(record.cUser, "this account 2fa not available")
                onMessage("this account 2fa not available")
            }
            "checkpoint_error" -> {
                autoPpState = st.copy(
                    phase = AutoPpPhase.ERROR,
                    statusText = "please menual pp and 2fa this account has problem 🥲"
                )
                onUpdateStatusMessage(record.cUser, "please menual pp and 2fa this account has problem 🥲")
                onMessage("please menual pp and 2fa this account has problem 🥲")
            }
        }
    }

    fun handleNativeTap(stage: String, detail: String, normX: Float, normY: Float) {
        val st = latestAutoPpState ?: return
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

    fun handleTwoFaStage(stage: String, detail: String) {
        val st = latestAutoTwoFaState
        if (st.phase == AutoTwoFaPhase.DONE) return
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
                    currentUrl = M_FB_2FA_SETTINGS_URL
                    wv.loadUrl(M_FB_2FA_SETTINGS_URL)
                }
            }
            "twofa_step", "twofa_enter_code" -> {
                autoTwoFaState = st.copy(
                    statusText = detail,
                    stepIndex = if (twoFaDraft.isNotBlank()) 2 else 1
                )
            }
            "twofa_already_created" -> {
                autoTwoFaState = st.copy(
                    phase = AutoTwoFaPhase.DONE,
                    statusText = "2fa arlady created"
                )
                onUpdateStatusMessage(record.cUser, "2fa arlady created")
                onMessage("2fa arlady created")
            }
            "twofa_not_available" -> {
                autoTwoFaState = st.copy(
                    phase = AutoTwoFaPhase.ERROR,
                    statusText = "this account 2fa not available"
                )
                onUpdateStatusMessage(record.cUser, "this account 2fa not available")
                onMessage("this account 2fa not available")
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
            "checkpoint_error" -> {
                autoTwoFaState = st.copy(
                    phase = AutoTwoFaPhase.ERROR,
                    statusText = "this account 2fa not available"
                )
                onUpdateStatusMessage(record.cUser, "this account 2fa not available")
                onMessage("this account 2fa not available")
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

    // Acquire photo from 1,000-photo category pool when user taps Male / Female / Nature
    LaunchedEffect(uploadRequestNonce) {
        val category = pendingRequestedCategory ?: return@LaunchedEffect
        lastNativeTapAtMs = 0L
        lastTapStage = ""
        autoPpState = AutoPpUploadState(
            category = category,
            phase = AutoPpPhase.LOADING_PHOTO,
            statusText = "Picking ${category.label} photo from 1,000-photo pool..."
        )
        val prepared = runCatching {
            ProfilePicturePool.acquirePhoto(context, category)
        }.getOrNull()

        if (prepared == null) {
            autoPpState = AutoPpUploadState(
                category = category,
                phase = AutoPpPhase.ERROR,
                statusText = "Could not prepare ${category.label} photo"
            )
            return@LaunchedEffect
        }

        val nextState = AutoPpUploadState(
            category = category,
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
                wv.loadUrl(M_FB_PROFILE_URL)
            } else {
                wv.evaluateJavascript(
                    buildPpAutoUploadJs(prepared, nextState, System.currentTimeMillis()),
                    null
                )
            }
        }
    }

    // Step-by-step PP automation driver on m.facebook.com
    LaunchedEffect(isPpMode, autoPpState?.photo?.file?.absolutePath, autoPpState?.phase) {
        if (!isPpMode) return@LaunchedEffect
        while (true) {
            val st = autoPpState ?: break
            if (st.phase != AutoPpPhase.SELECTING_ON_PROFILE && st.phase != AutoPpPhase.UPLOADING_PHOTO) {
                break
            }
            val photo = st.photo ?: break
            val now = System.currentTimeMillis()
            val elapsedMs = now - st.startedAtMs
            val wv = webViewRef

            if (elapsedMs >= 65_000L) {
                autoPpState = st.copy(
                    phase = AutoPpPhase.ERROR,
                    statusText = "Timed out — tap category to retry or upload manually below"
                )
                break
            } else if (wv != null && !isWebViewDestroyed(wv)) {
                wv.evaluateJavascript(buildPpAutoUploadJs(photo, st, now), null)
            }
            delay(500L)
        }
    }

    val totpSnapshot = remember(twoFaDraft, tickMs) {
        TotpGenerator.generateNow(twoFaDraft, tickMs)
    }

    // Step-by-step 2FA TOTP clock + m.facebook.com automation loop (only runs when user interacts or triggers setup)
    LaunchedEffect(isPpMode, twoFaDraft, autoTwoFaState.enabled, autoTwoFaState.phase, autoTwoFaState.startedAtMs) {
        if (isPpMode) return@LaunchedEffect
        while (true) {
            val now = System.currentTimeMillis()
            tickMs = now
            val st = latestAutoTwoFaState
            if (st.enabled && st.phase == AutoTwoFaPhase.RUNNING && (st.startedAtMs > 0L || twoFaDraft.isNotBlank())) {
                if (now - st.startedAtMs >= 30_000L) {
                    autoTwoFaState = st.copy(
                        phase = AutoTwoFaPhase.ERROR,
                        statusText = "2fa failed: timed out after 30s"
                    )
                } else {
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
                }
            }
            delay(750L)
        }
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        val cb = pendingFileCallback
        pendingFileCallback = null
        if (uri != null) {
            cb?.onReceiveValue(arrayOf(uri))
        } else {
            cb?.onReceiveValue(null)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            pendingFileCallback?.onReceiveValue(null)
            pendingFileCallback = null
            destroyWebViewSafely(webViewRef)
            webViewRef = null
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.96f)
                .fillMaxHeight(0.92f),
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(
                                imageVector = if (isPpMode) Icons.Filled.AccountCircle else Icons.Filled.Security,
                                contentDescription = if (isPpMode) "Profile Picture" else "2FA Setup",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .padding(7.dp)
                                    .size(18.dp)
                            )
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                            Text(
                                text = if (isPpMode) "Profile Picture (PP)" else "2FA Setup & Authenticator",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "UID ${record.cUser}",
                                fontFamily = JetBrainsMonoFontFamily,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        IconButton(
                            onClick = { isCurtainActive = !isCurtainActive },
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                imageVector = if (isCurtainActive) Icons.Filled.Visibility else Icons.Filled.VisibilityOff,
                                contentDescription = if (isCurtainActive) "Show Web" else "Hide Web",
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        IconButton(
                            onClick = { webViewRef?.reload() },
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Refresh,
                                contentDescription = "Reload",
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier
                                .size(36.dp)
                                .testTag("close_account_tool_dialog")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = "Close",
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                // Quick URL Switchers + Action Controls
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (isPpMode) {
                        FilterChip(
                            selected = currentUrl.contains("m.facebook.com") && !currentUrl.contains("mbasic.facebook.com"),
                            onClick = {
                                currentUrl = M_FB_PROFILE_URL
                                webViewRef?.loadUrl(M_FB_PROFILE_URL)
                            },
                            label = { Text("m.fb Profile", style = MaterialTheme.typography.labelSmall) }
                        )
                        FilterChip(
                            selected = currentUrl.contains("mbasic.facebook.com"),
                            onClick = {
                                currentUrl = MBASIC_PP_URL
                                webViewRef?.loadUrl(MBASIC_PP_URL)
                            },
                            label = { Text("Upload Form", style = MaterialTheme.typography.labelSmall) }
                        )
                        Spacer(modifier = Modifier.weight(1f))
                        Button(
                            onClick = { onMarkPpDone(record.cUser, autoPpState?.photo?.file?.absolutePath) },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color(0xFF10B981),
                                contentColor = Color.White
                            ),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.testTag("mark_pp_done_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.CheckCircle,
                                contentDescription = "Mark PP Done",
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = if (record.hasProfilePicture || autoPpState?.phase == AutoPpPhase.DONE) {
                                    "Profile Uploaded"
                                } else {
                                    "Mark Done"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    } else {
                        FilterChip(
                            selected = currentUrl.contains("accountscenter.facebook.com"),
                            onClick = {
                                currentUrl = ACCOUNTS_CENTER_2FA_URL
                                webViewRef?.loadUrl(ACCOUNTS_CENTER_2FA_URL)
                            },
                            label = { Text("Accounts Center", style = MaterialTheme.typography.labelSmall) }
                        )
                        FilterChip(
                            selected = currentUrl.contains("2fac/settings") || currentUrl.contains("2fac/setup"),
                            onClick = {
                                currentUrl = M_FB_2FA_SETTINGS_URL
                                webViewRef?.loadUrl(M_FB_2FA_SETTINGS_URL)
                            },
                            label = { Text("m.fb 2FA", style = MaterialTheme.typography.labelSmall) }
                        )
                        if (record.password.isNotBlank()) {
                            Spacer(modifier = Modifier.weight(1f))
                            OutlinedButton(
                                onClick = {
                                    clipboard.setText(AnnotatedString(record.password))
                                    onMessage("Password copied")
                                },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Lock,
                                    contentDescription = "Copy Pass",
                                    modifier = Modifier.size(13.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Copy Pass", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }

                // PP Category Selector (Male / Female / Nature) or 2FA Auto Setup + Live TOTP Code Panel
                if (isPpMode) {
                    PpAutoCategoryBar(
                        uploadState = autoPpState,
                        onSelectCategory = { selectedCategory ->
                            pendingRequestedCategory = selectedCategory
                            uploadRequestNonce++
                        }
                    )
                } else {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            TwoFaAutoStatusStrip(
                                state = autoTwoFaState,
                                hasKey = twoFaDraft.isNotBlank(),
                                onRetryAuto = {
                                    lastTwoFaTapAtMs = 0L
                                    lastTwoFaTapStage = ""
                                    twoFaDraft = ""
                                    lastAutoSavedSecret = ""
                                    autoTwoFaState = AutoTwoFaState(
                                        enabled = true,
                                        phase = AutoTwoFaPhase.RUNNING,
                                        statusText = "Retrying Accounts Center 2FA...",
                                        startedAtMs = System.currentTimeMillis()
                                    )
                                    val wv = webViewRef
                                    if (wv != null && !isWebViewDestroyed(wv)) {
                                        wv.loadUrl(ACCOUNTS_CENTER_2FA_URL)
                                    }
                                },
                                onToggleEnabled = {
                                    val cur = autoTwoFaState
                                    autoTwoFaState = cur.copy(
                                        enabled = !cur.enabled,
                                        statusText = if (!cur.enabled) "Resumed auto 2FA setup..." else "Auto 2FA paused"
                                    )
                                }
                            )

                            if (totpSnapshot != null) {
                                Surface(
                                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable {
                                            clipboard.setText(AnnotatedString(totpSnapshot.code))
                                            onMessage("2FA Code copied: ${totpSnapshot.code}")
                                        }
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Text(
                                                text = "2FA Code:",
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                            Text(
                                                text = totpSnapshot.code,
                                                fontFamily = JetBrainsMonoFontFamily,
                                                style = MaterialTheme.typography.titleMedium,
                                                fontWeight = FontWeight.ExtraBold,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                            Text(
                                                text = "(${totpSnapshot.secondsRemaining}s)",
                                                fontFamily = JetBrainsMonoFontFamily,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.ContentCopy,
                                                contentDescription = "Copy 2FA Code",
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(14.dp)
                                            )
                                            Text(
                                                text = "Copy",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                if (loadProgress in 1..99) {
                    LinearProgressIndicator(
                        progress = { loadProgress / 100f },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                    )
                }

                // Isolated Account WebView
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    color = Color.White,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                ) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        AndroidView(
                            modifier = Modifier.fillMaxSize(),
                            factory = { ctx ->
                                FrameLayout(ctx).apply {
                                    layoutParams = ViewGroup.LayoutParams(
                                        ViewGroup.LayoutParams.MATCH_PARENT,
                                        ViewGroup.LayoutParams.MATCH_PARENT
                                    )
                                    val wv = AutomatedWebView(
                                        context = ctx,
                                        isKeyboardBlocked = {
                                            isPpMode || (latestAutoTwoFaState.enabled && latestAutoTwoFaState.phase == AutoTwoFaPhase.RUNNING)
                                        }
                                    ).apply {
                                        layoutParams = FrameLayout.LayoutParams(
                                            ViewGroup.LayoutParams.MATCH_PARENT,
                                            ViewGroup.LayoutParams.MATCH_PARENT
                                        )
                                        var cm = CookieManager.getInstance()
                                        if (runCatching { WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE) }.getOrDefault(false)) {
                                            runCatching {
                                                WebViewCompat.setProfile(this, "rc_account_tool")
                                                cm = WebViewCompat.getProfile(this).cookieManager
                                            }
                                        }
                                        cm.setAcceptCookie(true)
                                        cm.setAcceptThirdPartyCookies(this, true)
                                        cm.removeAllCookies {
                                            injectAccountCookies(cm, record.cookie)
                                            post { loadUrl(initialUrl) }
                                        }
                                        settings.apply {
                                            javaScriptEnabled = true
                                            domStorageEnabled = true
                                            databaseEnabled = true
                                            allowFileAccess = false
                                            allowContentAccess = true
                                            useWideViewPort = true
                                            loadWithOverviewMode = true
                                            userAgentString = MOBILE_CHROME_UA
                                            cacheMode = WebSettings.LOAD_DEFAULT
                                        }
                                        addJavascriptInterface(
                                            AccountToolJsBridge(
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
                                                        st.lastFilledCode.isBlank() &&
                                                        !st.statusText.contains("code entry", ignoreCase = true)
                                                    ) {
                                                        autoTwoFaState = st.copy(
                                                            stepIndex = maxOf(st.stepIndex, 2),
                                                            statusText = "Key captured (${activeSecret.length} chars) — moving to code entry..."
                                                        )
                                                    }
                                                },
                                                onPpStage = { stage, detail ->
                                                    handlePpStage(stage, detail)
                                                },
                                                onNativeTapRequested = { stage, detail, normX, normY ->
                                                    handleNativeTap(stage, detail, normX, normY)
                                                },
                                                onTwoFaStage = { stage, detail ->
                                                    handleTwoFaStage(stage, detail)
                                                },
                                                onNativeTwoFaTapRequested = { stage, detail, normX, normY ->
                                                    handleNativeTwoFaTap(stage, detail, normX, normY)
                                                }
                                            ),
                                            "RchubAccountToolBridge"
                                        )
                                        webChromeClient = object : WebChromeClient() {
                                            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                                loadProgress = newProgress
                                            }

                                            override fun onShowFileChooser(
                                                webView: WebView?,
                                                filePathCallback: ValueCallback<Array<Uri>>?,
                                                fileChooserParams: FileChooserParams?
                                            ): Boolean {
                                                val autoSt = latestAutoPpState
                                                val autoPhoto = autoSt?.photo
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
                                                pendingFileCallback?.onReceiveValue(null)
                                                pendingFileCallback = filePathCallback
                                                photoPickerLauncher.launch(
                                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                                )
                                                return true
                                            }
                                        }
                                        webViewClient = object : WebViewClient() {
                                            @SuppressLint("NewApi")
                                            override fun onRenderProcessGone(
                                                view: WebView?,
                                                detail: RenderProcessGoneDetail?
                                            ): Boolean {
                                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && detail?.didCrash() == true) {
                                                    onMessage("Tool WebView restarted")
                                                }
                                                destroyWebViewSafely(view)
                                                return true
                                            }

                                            override fun onPageFinished(view: WebView?, url: String?) {
                                                val safeUrl = url.orEmpty()
                                                currentUrl = safeUrl
                                                if (view == null || isWebViewDestroyed(view)) return

                                                if (isPpMode) {
                                                    val st = latestAutoPpState
                                                    val photo = st?.photo
                                                    if (
                                                        photo != null &&
                                                        (st.phase == AutoPpPhase.SELECTING_ON_PROFILE || st.phase == AutoPpPhase.UPLOADING_PHOTO)
                                                    ) {
                                                        view.evaluateJavascript(
                                                            buildPpAutoUploadJs(photo, st, System.currentTimeMillis()),
                                                            null
                                                        )
                                                    }
                                                } else {
                                                    val st = latestAutoTwoFaState
                                                    if (st.enabled && st.phase == AutoTwoFaPhase.RUNNING) {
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
                                    }
                                    webViewRef = wv
                                    addView(wv)
                                }
                            }
                        )

                        // Optional Web Curtain Mask Overlay (off by default so 2FA web stays visible)
                        if (isCurtainActive) {
                            WebCurtainOverlay(
                                isPpMode = isPpMode,
                                autoPpState = latestAutoPpState,
                                autoTwoFaState = latestAutoTwoFaState,
                                totpSnapshot = totpSnapshot,
                                twoFaKeyDraft = twoFaDraft,
                                onToggleCurtain = { isCurtainActive = false },
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WebCurtainOverlay(
    isPpMode: Boolean,
    autoPpState: AutoPpUploadState?,
    autoTwoFaState: AutoTwoFaState,
    totpSnapshot: TotpCodeSnapshot?,
    twoFaKeyDraft: String,
    onToggleCurtain: () -> Unit,
    modifier: Modifier = Modifier
) {
    val emeraldMain = Color(0xFF10B981)

    val previewBitmap = remember(autoPpState?.photo?.file?.absolutePath) {
        autoPpState?.photo?.file?.let { file ->
            runCatching { BitmapFactory.decodeFile(file.absolutePath)?.asImageBitmap() }.getOrNull()
        }
    }

    Box(
        modifier = modifier
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFF0B132B),
                        Color(0xFF1C2541),
                        Color(0xFF0B132B)
                    )
                )
            )
            .padding(16.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = Color.Black.copy(alpha = 0.55f),
            border = BorderStroke(
                1.2.dp,
                if (isPpMode) emeraldMain.copy(alpha = 0.5f) else MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
            ),
            tonalElevation = 6.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Curtain Badge
                Surface(
                    color = Color.White.copy(alpha = 0.12f),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.25f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Security,
                            contentDescription = "Hidden by Curtain",
                            tint = Color.White,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = "Automation Curtain Active (Web Hidden)",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                    }
                }

                if (isPpMode) {
                    // Profile Picture Avatar / Status Icon
                    if (previewBitmap != null) {
                        Surface(
                            shape = CircleShape,
                            border = BorderStroke(2.dp, emeraldMain),
                            color = Color.Transparent,
                            modifier = Modifier.size(76.dp)
                        ) {
                            Image(
                                bitmap = previewBitmap,
                                contentDescription = "PP Preview",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(76.dp)
                                    .clip(CircleShape)
                            )
                        }
                    } else {
                        Surface(
                            shape = CircleShape,
                            color = emeraldMain.copy(alpha = 0.2f),
                            border = BorderStroke(1.5.dp, emeraldMain),
                            modifier = Modifier.size(76.dp)
                        ) {
                            Icon(
                                imageVector = when (autoPpState?.category) {
                                    PpCategory.MALE -> Icons.Filled.Face
                                    PpCategory.FEMALE -> Icons.Filled.Face3
                                    PpCategory.NATURE -> Icons.Filled.Landscape
                                    else -> Icons.Filled.AccountCircle
                                },
                                contentDescription = "PP Icon",
                                tint = emeraldMain,
                                modifier = Modifier
                                    .padding(18.dp)
                                    .size(40.dp)
                            )
                        }
                    }

                    Text(
                        text = when (autoPpState?.phase) {
                            AutoPpPhase.DONE -> "Profile Uploaded"
                            AutoPpPhase.ERROR -> autoPpState.statusText.ifBlank { "Profile Upload Interrupted" }
                            else -> "Auto Uploading Profile Picture"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = when (autoPpState?.phase) {
                            AutoPpPhase.DONE -> emeraldMain
                            AutoPpPhase.ERROR -> MaterialTheme.colorScheme.error
                            else -> Color.White
                        }
                    )

                    autoPpState?.let { st ->
                        Text(
                            text = "Category: ${st.category.label} (1,000 Photo Pool)",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.8f)
                        )
                        Text(
                            text = st.statusText,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (st.phase == AutoPpPhase.ERROR) MaterialTheme.colorScheme.error else Color.White.copy(alpha = 0.85f),
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    if (autoPpState?.phase != AutoPpPhase.DONE && autoPpState?.phase != AutoPpPhase.ERROR) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(24.dp),
                            strokeWidth = 2.5.dp,
                            color = emeraldMain
                        )
                    }
                } else {
                    // 2FA Mode
                    val isDone = autoTwoFaState.phase == AutoTwoFaPhase.DONE ||
                        autoTwoFaState.statusText.equals("2fa arlady created", ignoreCase = true)
                    val isError = autoTwoFaState.phase == AutoTwoFaPhase.ERROR

                    Surface(
                        shape = CircleShape,
                        color = if (isDone) emeraldMain.copy(alpha = 0.2f) else MaterialTheme.colorScheme.primary.copy(alpha = 0.2f),
                        border = BorderStroke(1.5.dp, if (isDone) emeraldMain else MaterialTheme.colorScheme.primary),
                        modifier = Modifier.size(76.dp)
                    ) {
                        Icon(
                            imageVector = if (isDone) Icons.Filled.CheckCircle else Icons.Filled.Security,
                            contentDescription = "2FA Icon",
                            tint = if (isDone) emeraldMain else MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .padding(18.dp)
                                .size(40.dp)
                        )
                    }

                    Text(
                        text = when {
                            isDone -> "2fa arlady created"
                            isError -> autoTwoFaState.statusText.ifBlank { "this account 2fa not available" }
                            else -> "Automated 2FA Security Engine"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = when {
                            isDone -> emeraldMain
                            isError -> MaterialTheme.colorScheme.error
                            else -> Color.White
                        }
                    )

                    if (twoFaKeyDraft.isNotBlank()) {
                        val formatted8Parts = TotpGenerator.formatChunkedSecret(twoFaKeyDraft)
                        Surface(
                            color = Color.White.copy(alpha = 0.1f),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.2f)),
                            modifier = Modifier.padding(horizontal = 8.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Text(
                                    text = "2FA Key (8 Parts)",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White.copy(alpha = 0.7f)
                                )
                                Text(
                                    text = formatted8Parts,
                                    fontFamily = JetBrainsMonoFontFamily,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Bold,
                                    color = emeraldMain
                                )
                            }
                        }
                    }

                    if (totpSnapshot != null) {
                        Text(
                            text = "Live TOTP Code: ${totpSnapshot.code} (${totpSnapshot.secondsRemaining}s)",
                            fontFamily = JetBrainsMonoFontFamily,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White
                        )
                    }

                    Text(
                        text = autoTwoFaState.statusText,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (isError) MaterialTheme.colorScheme.error else Color.White.copy(alpha = 0.85f),
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )

                    if (!isDone && !isError) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(24.dp),
                            strokeWidth = 2.5.dp,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                // Peek web button at bottom of curtain
                Surface(
                    color = Color.White.copy(alpha = 0.15f),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.35f)),
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(onClick = onToggleCurtain)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Visibility,
                            contentDescription = "Peek Web",
                            tint = Color.White,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = "Peek Web Page (Temporarily Open Curtain)",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White
                        )
                    }
                }
            }
        }
    }
}
