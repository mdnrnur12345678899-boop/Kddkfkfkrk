package com.example.ui.screens

import android.annotation.SuppressLint
import android.view.ViewGroup
import android.webkit.WebView
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Autorenew
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RocketLaunch
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.R
import com.example.data.local.UserPrefs
import com.example.ui.components.createConfiguredWebView
import com.example.ui.components.destroyWebViewSafely
import com.example.ui.components.handleWebViewCommand
import com.example.ui.components.isWebViewDestroyed
import com.example.ui.state.CreateQuality
import com.example.ui.state.MainUiState
import com.example.ui.state.NumberCheckSession
import com.example.ui.state.WebAccountOutcome
import com.example.ui.state.WebTabSession
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.viewmodel.WebViewCommand
import kotlinx.coroutines.flow.SharedFlow

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun WebWorkspaceScreen(
    uiState: MainUiState,
    webViewPool: MutableMap<Int, WebView>,
    webCommands: SharedFlow<WebViewCommand>,
    getLiveTabSession: (Int) -> WebTabSession? = { id -> uiState.webTabs.firstOrNull { it.tabId == id } },
    getLivePassword: () -> String = { uiState.inputPassword },
    getCreateQuality: () -> CreateQuality = { uiState.createQuality },
    onSelectTab: (Int) -> Unit,
    onSelectViewingChecker: (Int?) -> Unit = {},
    onSelectAllCheckers: () -> Unit = {},
    getOrCreateCheckerWebView: (NumberCheckSession) -> WebView = { _ -> error("No checker webView provider") },
    onAddTab: () -> Unit,
    onCloseTab: (Int) -> Unit,
    onLaunchDefault: () -> Unit,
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
    onInvalidNumber: (tabId: Int, reason: String) -> Unit = onAccountFailed,
    onPhoneStepInvalidNumber: (tabId: Int, reason: String) -> Unit = onInvalidNumber,
    onPhoneFieldReached: (tabId: Int) -> Unit = {},
    onStepStatus: (tabId: Int, status: String) -> Unit = { _, _ -> },
    onIdentifySearchSubmitted: (tabId: Int) -> Unit = {},
    onIdentifyFreshNumber: (tabId: Int) -> Unit = {},
    onIdentifyAccountFound: (tabId: Int) -> Unit = {},
    onBeforeSignUpClick: (tabId: Int) -> Unit = {},
    onToggleTabProxy: (tabId: Int) -> Unit = {},
    onGoBack: (Int) -> Unit,
    onGoForward: (Int) -> Unit,
    onReload: (Int) -> Unit,
    onResetSession: (Int) -> Unit,
    onRequestNumber: (Int) -> Unit,
    onStopOtp: (Int) -> Unit,
    onFillPassword: (Int) -> Unit,
    onFillPhone: (Int) -> Unit,
    onRotateAllDevices: () -> Unit = {},
    onNavigateBackToHome: () -> Unit,
    onCopyMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var showRchubHud by remember { mutableStateOf(true) }

    val activeTab = uiState.activeTab

    // Handle system back inside active WebView first, then return to Home
    BackHandler {
        if (!uiState.showWebViews) {
            onNavigateBackToHome()
            return@BackHandler
        }
        val currentWebView = activeTab?.tabId?.let { webViewPool[it] }
        if (currentWebView != null && currentWebView.canGoBack()) {
            currentWebView.goBack()
        } else {
            onNavigateBackToHome()
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        if (uiState.webTabs.isEmpty()) {
            // Empty state when no tabs launched yet
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = CircleShape,
                        modifier = Modifier.size(72.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Filled.Language,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(36.dp)
                            )
                        }
                    }
                    Text(
                        text = "No Web Tabs Open",
                        style = MaterialTheme.typography.headlineSmall
                    )
                    Text(
                        text = "Press Create Account on Home to open 1–5 separate tabs for ${UserPrefs.TARGET_FACEBOOK_URL}.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(
                        onClick = onLaunchDefault,
                        modifier = Modifier.testTag("empty_launch_web_button"),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.RocketLaunch,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Open limited.facebook.com")
                    }
                }
            }
            return@Column
        }

        // 1. Multi-Web Tab Strip (up to 5 tabs) + Top Rotate All Device/IP Bar
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 2.dp
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                val totalBrowsers = uiState.webTabs.size + 1
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 12.dp, top = 8.dp)
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(onClick = onRotateAllDevices)
                        .testTag("web_rotate_all_devices_button")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Devices,
                                contentDescription = "All device profiles",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "All $totalBrowsers Devices • Device & IP #${uiState.deviceRotationEpoch}",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Surface(
                            color = MaterialTheme.colorScheme.primary,
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Autorenew,
                                    contentDescription = "Change all device IDs and IPs",
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = "Change All",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                            }
                        }
                    }
                }
                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    items(uiState.webTabs, key = { it.tabId }) { tab ->
                        val isSelected = tab.tabId == activeTab?.tabId
                        Surface(
                            color = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(
                                1.dp,
                                if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                            ),
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { onSelectTab(tab.tabId) }
                                .testTag("web_tab_${tab.tabId}")
                        ) {
                            Row(
                                modifier = Modifier.padding(start = 10.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                when {
                                    tab.receivedOtp != null -> {
                                        Icon(
                                            imageVector = Icons.Filled.CheckCircle,
                                            contentDescription = "OTP received",
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                    tab.isPollingOtp -> {
                                        Box(
                                            modifier = Modifier
                                                .size(8.dp)
                                                .clip(CircleShape)
                                                .background(MaterialTheme.colorScheme.secondary)
                                        )
                                    }
                                }
                                Text(
                                    text = tab.label,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
                                )
                                IconButton(
                                    onClick = { onCloseTab(tab.tabId) },
                                    modifier = Modifier.size(26.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Close,
                                        contentDescription = "Close ${tab.label}",
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }
                        }
                    }

                    if (uiState.webTabs.size < 5) {
                        item {
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable(onClick = onAddTab)
                                    .testTag("add_web_tab_button")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Filled.Add,
                                        contentDescription = "Add web tab",
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // 2. Browser Navigation Toolbar
                if (activeTab != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        IconButton(
                            onClick = { onGoBack(activeTab.tabId) },
                            enabled = activeTab.canGoBack,
                            modifier = Modifier.size(40.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Back",
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        IconButton(
                            onClick = { onGoForward(activeTab.tabId) },
                            enabled = activeTab.canGoForward,
                            modifier = Modifier.size(40.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                                contentDescription = "Forward",
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        IconButton(
                            onClick = { onReload(activeTab.tabId) },
                            modifier = Modifier.size(40.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Refresh,
                                contentDescription = "Reload",
                                modifier = Modifier.size(18.dp)
                            )
                        }

                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            val toolbarIpCountry = when {
                                !activeTab.exitIp.isNullOrBlank() && !activeTab.exitCountry.isNullOrBlank() ->
                                    "${activeTab.exitIp} • ${activeTab.exitCountry}"
                                !activeTab.exitIp.isNullOrBlank() -> activeTab.exitIp
                                else -> activeTab.activeProxyLabel ?: "Direct"
                            }
                            Text(
                                text = "${activeTab.deviceProfile.displayName} • $toolbarIpCountry",
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = JetBrainsMonoFontFamily,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                            )
                        }

                        Surface(
                            color = if (activeTab.isProxyActive) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant
                            },
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(
                                1.dp,
                                if (activeTab.isProxyActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                            ),
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onToggleTabProxy(activeTab.tabId) }
                        ) {
                            Text(
                                text = when {
                                    activeTab.isProxyConnecting -> "Proxy..."
                                    activeTab.isProxyActive -> "Proxy ON"
                                    else -> "Proxy OFF"
                                },
                                fontFamily = JetBrainsMonoFontFamily,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (activeTab.isProxyActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 7.dp)
                            )
                        }

                        IconButton(
                            onClick = { onResetSession(activeTab.tabId) },
                            modifier = Modifier
                                .size(40.dp)
                                .testTag("clear_cookies_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.DeleteSweep,
                                contentDescription = "Clear cookies and reload",
                                modifier = Modifier.size(18.dp)
                            )
                        }

                        IconButton(
                            onClick = { showRchubHud = !showRchubHud },
                            modifier = Modifier
                                .size(40.dp)
                                .testTag("toggle_rchub_hud_button")
                        ) {
                            Icon(
                                imageVector = if (showRchubHud) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                                contentDescription = "Toggle OTP assistant bar",
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    // 3. Collapsible RCHUB Number, Password & OTP Bar
                    AnimatedVisibility(visible = showRchubHud) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    // Get Number CTA
                                    Button(
                                        onClick = { onRequestNumber(activeTab.tabId) },
                                        enabled = !activeTab.isRequestingNumber && !activeTab.isCheckingTripleNumbers,
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.testTag("tab_request_number_button")
                                    ) {
                                        if (activeTab.isRequestingNumber || activeTab.isCheckingTripleNumbers) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(14.dp),
                                                strokeWidth = 2.dp,
                                                color = MaterialTheme.colorScheme.onPrimary
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                        } else {
                                            Icon(
                                                imageVector = Icons.Filled.PhoneAndroid,
                                                contentDescription = null,
                                                modifier = Modifier.size(15.dp)
                                            )
                                            Spacer(modifier = Modifier.width(5.dp))
                                        }
                                        Text(
                                            text = if (uiState.inputRange.isBlank()) {
                                                stringResource(R.string.request_number)
                                            } else {
                                                "Get (${uiState.inputRange})"
                                            },
                                            style = MaterialTheme.typography.labelMedium
                                        )
                                    }

                                    // Password quick copy/fill pill
                                    if (uiState.inputPassword.isNotBlank()) {
                                        OutlinedButton(
                                            onClick = { onFillPassword(activeTab.tabId) },
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                                            shape = RoundedCornerShape(10.dp),
                                            modifier = Modifier.testTag("tab_fill_password_button")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.Key,
                                                contentDescription = null,
                                                modifier = Modifier.size(14.dp)
                                            )
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text(
                                                text = "Fill Pass",
                                                style = MaterialTheme.typography.labelMedium
                                            )
                                        }
                                    }

                                    Spacer(modifier = Modifier.weight(1f))

                                    if (activeTab.isPollingOtp) {
                                        Surface(
                                            color = MaterialTheme.colorScheme.secondaryContainer,
                                            shape = RoundedCornerShape(10.dp),
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(10.dp))
                                                .clickable { onStopOtp(activeTab.tabId) }
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                CircularProgressIndicator(
                                                    modifier = Modifier.size(12.dp),
                                                    strokeWidth = 2.dp
                                                )
                                                Text(
                                                    text = "${activeTab.pollElapsedSeconds}s",
                                                    fontFamily = JetBrainsMonoFontFamily,
                                                    style = MaterialTheme.typography.labelSmall
                                                )
                                                Icon(
                                                    imageVector = Icons.Filled.Stop,
                                                    contentDescription = "Stop OTP polling",
                                                    modifier = Modifier.size(13.dp)
                                                )
                                            }
                                        }
                                    }
                                }

                                // Allocated number + OTP display row
                                if (activeTab.allocatedNumber != null || activeTab.receivedOtp != null) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        activeTab.allocatedNumber?.let { num ->
                                            val displayNum = num.fullNumber.ifBlank { "+${num.noPlusNumber}" }
                                            Surface(
                                                color = MaterialTheme.colorScheme.surface,
                                                shape = RoundedCornerShape(10.dp),
                                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .clickable { onFillPhone(activeTab.tabId) }
                                                    .testTag("tab_number_chip")
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.SpaceBetween
                                                ) {
                                                    Column(modifier = Modifier.weight(1f)) {
                                                        Text(
                                                            text = displayNum,
                                                            fontFamily = JetBrainsMonoFontFamily,
                                                            fontWeight = FontWeight.Bold,
                                                            style = MaterialTheme.typography.labelLarge,
                                                            maxLines = 1
                                                        )
                                                        if (num.country.isNotBlank()) {
                                                            Text(
                                                                text = num.country,
                                                                style = MaterialTheme.typography.labelSmall,
                                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                                            )
                                                        }
                                                    }
                                                    Icon(
                                                        imageVector = Icons.Filled.ContentCopy,
                                                        contentDescription = "Copy and fill number",
                                                        modifier = Modifier.size(15.dp),
                                                        tint = MaterialTheme.colorScheme.primary
                                                    )
                                                }
                                            }
                                        }

                                        activeTab.receivedOtp?.let { otp ->
                                            Surface(
                                                color = MaterialTheme.colorScheme.primaryContainer,
                                                shape = RoundedCornerShape(10.dp),
                                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .clickable {
                                                        clipboard.setText(AnnotatedString(otp.otp))
                                                        onCopyMessage("OTP ${otp.otp} copied")
                                                    }
                                                    .testTag("tab_otp_chip")
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                ) {
                                                    Text(
                                                        text = "OTP: ${otp.otp}",
                                                        fontFamily = JetBrainsMonoFontFamily,
                                                        fontWeight = FontWeight.Bold,
                                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                        style = MaterialTheme.typography.titleSmall
                                                    )
                                                    Icon(
                                                        imageVector = Icons.Filled.ContentCopy,
                                                        contentDescription = "Copy OTP",
                                                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                                        modifier = Modifier.size(15.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }

                                val msg = activeTab.errorMessage?.takeIf { it.isNotBlank() }
                                    ?: if (activeTab.isPollingOtp && !activeTab.isCheckingTripleNumbers) "Waiting for OTP..." else "Processing on ${activeTab.deviceProfile.displayName}..."
                                Text(
                                    text = msg,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (activeTab.errorMessage != null) {
                                        MaterialTheme.colorScheme.error
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    }
                                )
                            }
                        }
                    }

                    if (activeTab.accountOutcome == WebAccountOutcome.SUCCESS && activeTab.createdRecord != null) {
                        val rec = activeTab.createdRecord
                        val formattedText = buildString {
                            if (rec.deviceName.isNotBlank()) appendLine("Device : ${rec.deviceName}")
                            appendLine("Number : ${rec.number}")
                            appendLine("C_user: ${rec.cUser}")
                            appendLine("cookie: ${rec.cookie}")
                            append("pass: ${rec.password}")
                        }
                        Surface(
                            color = Color(0xFF10B981).copy(alpha = 0.14f),
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.2.dp, Color(0xFF10B981).copy(alpha = 0.75f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.CheckCircle,
                                            contentDescription = "Successfully Created",
                                            tint = Color(0xFF059669),
                                            modifier = Modifier.size(17.dp)
                                        )
                                        Text(
                                            text = "Successfully Created",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = Color(0xFF047857)
                                        )
                                    }
                                    IconButton(
                                        onClick = {
                                            clipboard.setText(AnnotatedString(formattedText))
                                            onCopyMessage("Account details copied")
                                        },
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.ContentCopy,
                                            contentDescription = "Copy account",
                                            tint = Color(0xFF047857),
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                                if (rec.deviceName.isNotBlank()) {
                                    Text(
                                        text = "Device: ${rec.deviceName}",
                                        fontFamily = JetBrainsMonoFontFamily,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = Color(0xFF047857)
                                    )
                                }
                                Text(
                                    text = formattedText,
                                    fontFamily = JetBrainsMonoFontFamily,
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                    } else if (activeTab.accountOutcome == WebAccountOutcome.FAILED) {
                        Surface(
                            color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.ErrorOutline,
                                    contentDescription = "Failed",
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "Failed — ${activeTab.failureReason ?: "Sorry, something went wrong"}",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    }
                }
            }
        }

        // 4. Persistent Multi-WebView Host Container (or Web Curtain when showWebViews == false)
        if (activeTab != null) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .background(if (uiState.showWebViews) Color.Black else MaterialTheme.colorScheme.background)
            ) {
                if (!uiState.showWebViews) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(16.dp)
                            .testTag("web_workspace_curtain_${activeTab.tabId}"),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Surface(
                            color = MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(18.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
                            tonalElevation = 3.dp,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(18.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Surface(
                                    color = MaterialTheme.colorScheme.primaryContainer,
                                    shape = CircleShape,
                                    modifier = Modifier.size(52.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(26.dp),
                                            strokeWidth = 2.6.dp,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                                Text(
                                    text = "${activeTab.label} • Processing...",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "Device: ${activeTab.deviceProfile.displayName} • Android ${activeTab.deviceProfile.androidVersion}",
                                    fontFamily = JetBrainsMonoFontFamily,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                if (activeTab.isPollingOtp && !activeTab.isCheckingTripleNumbers) {
                                    Text(
                                        text = "Waiting for OTP...",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (!activeTab.isCheckingTripleNumbers) {
                                    activeTab.allocatedNumber?.let { num ->
                                        val phoneText = num.fullNumber.ifBlank { "+${num.noPlusNumber}" }
                                        Text(
                                            text = "Number: $phoneText",
                                            fontFamily = JetBrainsMonoFontFamily,
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                            }
                        }
                    }
                } else {
                    val targetId = activeTab.tabId
                    val targetSlot = activeTab.browserSlot
                    val pooledPresent = webViewPool[targetId] != null
                    DisposableEffect(targetId) {
                        onDispose {
                            val v = webViewPool[targetId]
                            (v?.parent as? ViewGroup)?.removeView(v)
                        }
                    }
                    androidx.compose.runtime.key(targetId, pooledPresent) {
                        AndroidView(
                            modifier = Modifier.fillMaxSize(),
                            factory = { ctx ->
                                FrameLayout(ctx).apply {
                                    isSoundEffectsEnabled = false
                                    setBackgroundColor(android.graphics.Color.WHITE)
                                    layoutParams = ViewGroup.LayoutParams(
                                        ViewGroup.LayoutParams.MATCH_PARENT,
                                        ViewGroup.LayoutParams.MATCH_PARENT
                                    )
                                }
                            },
                            update = { container ->
                                val existing = webViewPool[targetId]
                                val webView = if (existing != null && !isWebViewDestroyed(existing)) {
                                    existing
                                } else {
                                    createConfiguredWebView(
                                        context = context,
                                        tabId = targetId,
                                        initialUrl = activeTab.url,
                                        browserSlot = targetSlot,
                                        isChecker = false,
                                        isCreateKeyboardBlocked = {
                                            getLiveTabSession(targetId)?.accountOutcome == WebAccountOutcome.IN_PROGRESS
                                        },
                                        initialDeviceProfile = activeTab.deviceProfile,
                                        getLiveDeviceProfile = {
                                            getLiveTabSession(targetId)?.deviceProfile ?: activeTab.deviceProfile
                                        },
                                        getCreateQuality = getCreateQuality,
                                        isInitialLoadDeferred = {
                                            getLiveTabSession(targetId)?.isProxyConnecting == true
                                        },
                                        getAllocatedPhone = {
                                            getLiveTabSession(targetId)
                                                ?.takeUnless { it.isWaitingPhoneDelay || it.isProxyConnecting }
                                                ?.allocatedNumber
                                                ?.let { it.fullNumber.ifBlank { "+${it.noPlusNumber}" } }
                                        },
                                        getPassword = getLivePassword,
                                        isIdentifyStage = { getLiveTabSession(targetId)?.isIdentifyStage == true },
                                        isIdentifySearchSubmitted = { getLiveTabSession(targetId)?.isIdentifySearchSubmitted == true },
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
                                        webViewPool[targetId] = created
                                    }
                                }
                                if (isWebViewDestroyed(webView)) return@AndroidView
                                val hasWeb = container.childCount == 1 && container.getChildAt(0) === webView
                                if (!hasWeb) {
                                    (webView.parent as? ViewGroup)?.removeView(webView)
                                    container.removeAllViews()
                                    container.addView(
                                        webView,
                                        FrameLayout.LayoutParams(
                                            ViewGroup.LayoutParams.MATCH_PARENT,
                                            ViewGroup.LayoutParams.MATCH_PARENT
                                        )
                                    )
                                    webView.onResume()
                                    webView.resumeTimers()
                                }
                            }
                        )
                    }
                }
            }
        }
    }
}
