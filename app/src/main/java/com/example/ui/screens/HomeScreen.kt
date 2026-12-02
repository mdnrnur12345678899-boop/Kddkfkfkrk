package com.example.ui.screens

import android.view.ViewGroup
import android.webkit.WebView
import android.widget.FrameLayout
import com.example.core.PpCategory
import com.example.ui.components.isWebViewDestroyed
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Autorenew
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RocketLaunch
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.SignalCellularAlt
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.components.CreatedAccountCard
import com.example.ui.state.CreatedAccountRecord
import com.example.ui.state.MainUiState
import com.example.ui.state.NumberCheckSession
import com.example.ui.state.WebAccountOutcome
import com.example.ui.state.WebTabSession
import com.example.ui.theme.JetBrainsMonoFontFamily
import java.util.Locale

@Composable
fun HomeScreen(
    uiState: MainUiState,
    onWebCountTextChanged: (String) -> Unit,
    onWebCountSelected: (Int) -> Unit,
    onRangeChanged: (String) -> Unit,
    onPasswordChanged: (String) -> Unit,
    onGeneratePassword: () -> Unit,
    onToggleAutoRequest: (Boolean) -> Unit,
    onToggleCheckNumber: (Boolean) -> Unit,
    onCreateAccountClick: () -> Unit,
    onRefreshBalance: () -> Unit,
    onOpenRanges: () -> Unit,
    onOpenApiSettings: () -> Unit,
    onClearCreatedAccounts: () -> Unit,
    onRetryOtp: (String) -> Unit,
    onSaveAccount: (CreatedAccountRecord) -> Unit,
    onLiveCheckAccount: (String) -> Unit,
    onPpAccount: (String) -> Unit = {},
    onPpCategoryAccount: (String, PpCategory) -> Unit = { _, _ -> },
    onTwoFaAccount: (String) -> Unit = {},
    onCloseTab: (Int) -> Unit,
    onToggleTabProxy: (Int) -> Unit,
    onRotateAllDevices: () -> Unit = {},
    onOpenNotifications: () -> Unit = {},
    onOpenWebTab: (Int) -> Unit = {},
    getOrCreateWebView: (WebTabSession) -> WebView = { _ -> error("No webView provider") },
    getOrCreateCheckerWebView: (NumberCheckSession) -> WebView = { _ -> error("No checker webView provider") },
    onToggleHomeCardCheckerMode: (Int) -> Unit = {},
    onSelectHomeCardChecker: (Int, Int?) -> Unit = { _, _ -> },
    onCopyMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val clipboard = LocalClipboardManager.current
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val listState = rememberLazyListState()
    var passwordVisible by remember { mutableStateOf(false) }

    val serialActiveAndFailedTabs = uiState.webTabs.filter {
        it.accountOutcome != WebAccountOutcome.SUCCESS
    }
    val savedCUsers = remember(uiState.savedHistory) {
        uiState.savedHistory.map { it.cUser }.toSet()
    }

    Box(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 10.dp, bottom = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {

        // 1. Compact Hero Balance & Connection Header
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 720.dp)
                    .clip(RoundedCornerShape(20.dp))
            ) {
                Image(
                    painter = painterResource(id = R.drawable.img_hero_banner),
                    contentDescription = "RCHub network banner",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.matchParentSize()
                )
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(Color(0xD9070D1A), Color(0xEE0B132B))
                            )
                        )
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Image(
                                painter = painterResource(id = R.drawable.app_icon_art),
                                contentDescription = stringResource(R.string.app_name),
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(RoundedCornerShape(10.dp))
                            )
                            Text(
                                text = stringResource(R.string.app_name),
                                style = MaterialTheme.typography.titleLarge,
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            val online = uiState.apiHealth?.online == true
                            Surface(
                                color = if (online) Color(0x3310B981) else Color(0x33F59E0B),
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(6.dp)
                                            .clip(CircleShape)
                                            .background(if (online) Color(0xFF34D399) else Color(0xFFF59E0B))
                                    )
                                    Text(
                                        text = if (online) "Online" else "Check API",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.White,
                                        maxLines = 1
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.width(8.dp))

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            val activeNoticeCount = uiState.activeNotices.size
                            Surface(
                                color = if (uiState.notificationsEnabled) {
                                    Color(0x28FFFFFF)
                                } else {
                                    Color(0x22EF4444)
                                },
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(
                                    1.dp,
                                    if (activeNoticeCount > 0) {
                                        Color(0x9938BDF8)
                                    } else if (uiState.notificationsEnabled) {
                                        Color(0x33FFFFFF)
                                    } else {
                                        Color(0x55EF4444)
                                    }
                                ),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable(onClick = onOpenNotifications)
                                    .testTag("top_notification_button")
                            ) {
                                Box(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = if (uiState.notificationsEnabled) {
                                            Icons.Filled.Notifications
                                        } else {
                                            Icons.Filled.NotificationsOff
                                        },
                                        contentDescription = "Notifications and notices",
                                        tint = if (uiState.notificationsEnabled) {
                                            Color(0xFF38BDF8)
                                        } else {
                                            Color(0xFFF87171)
                                        },
                                        modifier = Modifier.size(18.dp)
                                    )
                                    if (activeNoticeCount > 0) {
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.TopEnd)
                                                .size(8.dp)
                                                .clip(CircleShape)
                                                .background(Color(0xFFEF4444))
                                        )
                                    }
                                }
                            }

                            Surface(
                                color = Color(0x28FFFFFF),
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, Color(0x33FFFFFF)),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable(onClick = onOpenApiSettings)
                                    .testTag("open_api_settings_button")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Settings,
                                        contentDescription = "API settings",
                                        tint = Color(0xFF34D399),
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Text(
                                        text = if (uiState.apiKey.isBlank()) "Set Key" else "API",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = Color.White,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }

                    // Top Global Device ID & IP Rotation Control
                    val totalBrowsers = uiState.webTabs.size + uiState.allNumberCheckers.size + 1
                    Surface(
                        color = Color(0x380F172A),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, Color(0x4D38BDF8)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .clickable(onClick = onRotateAllDevices)
                            .testTag("rotate_all_devices_button")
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
                                horizontalArrangement = Arrangement.spacedBy(9.dp)
                            ) {
                                Surface(
                                    color = Color(0x2E38BDF8),
                                    shape = RoundedCornerShape(9.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Devices,
                                        contentDescription = "All active devices and IPs",
                                        tint = Color(0xFF38BDF8),
                                        modifier = Modifier
                                            .padding(6.dp)
                                            .size(16.dp)
                                    )
                                }
                                Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                    Text(
                                        text = "All Devices & Auto IP (#${uiState.deviceRotationEpoch})",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = if (uiState.webTabs.isEmpty()) {
                                            "Tap to rotate Device IDs & use fresh IP every run"
                                        } else {
                                            "$totalBrowsers active devices • Tap to change all ID & IP"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color(0xFFBAE6FD),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.width(8.dp))

                            Surface(
                                color = Color(0xFF0284C7),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Autorenew,
                                        contentDescription = "Change all device IDs and IPs",
                                        tint = Color.White,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Text(
                                        text = "Change All",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White
                                    )
                                }
                            }
                        }
                    }

                    // Compact balance strip
                    Surface(
                        color = Color(0x550F172A),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, Color(0x2934D399))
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
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.AccountBalanceWallet,
                                    contentDescription = null,
                                    tint = Color(0xFF34D399),
                                    modifier = Modifier.size(20.dp)
                                )
                                Column {
                                    val balanceText = uiState.balance?.let {
                                        String.format(Locale.US, "%.2f %s", it.balance, it.currency)
                                    } ?: if (uiState.apiKey.isBlank()) "No Key Set" else "--.-- TK"
                                    Text(
                                        text = balanceText,
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontSize = 18.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White
                                    )
                                    val subInfo = when {
                                        uiState.balance != null -> "OTPs: ${uiState.balance.totalOtps} • ID ${uiState.balance.userId}"
                                        uiState.balanceError != null -> uiState.balanceError
                                        else -> "Tap Set Key to connect RCHUB"
                                    }
                                    Text(
                                        text = subInfo,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (uiState.balanceError != null) Color(0xFFFCA5A5) else Color(0xFF94A3B8),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            IconButton(
                                onClick = onRefreshBalance,
                                enabled = !uiState.isLoadingBalance,
                                modifier = Modifier
                                    .size(36.dp)
                                    .testTag("refresh_balance_button")
                            ) {
                                if (uiState.isLoadingBalance) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp,
                                        color = Color(0xFF34D399)
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Filled.Refresh,
                                        contentDescription = "Refresh balance",
                                        tint = Color.White,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // 2. Compact Account Launcher Card
        item {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 720.dp),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // Web Count Input + 1..5 Selector
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = uiState.webCountText,
                            onValueChange = onWebCountTextChanged,
                            label = { Text("Count") },
                            modifier = Modifier
                                .width(78.dp)
                                .testTag("web_count_input"),
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            placeholder = { Text("1") },
                            textStyle = MaterialTheme.typography.titleMedium.copy(
                                fontFamily = JetBrainsMonoFontFamily,
                                fontWeight = FontWeight.Bold
                            ),
                            shape = RoundedCornerShape(12.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = MaterialTheme.colorScheme.primary,
                                unfocusedBorderColor = MaterialTheme.colorScheme.outline
                            )
                        )

                        Row(
                            modifier = Modifier.weight(1f),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            (1..5).forEach { count ->
                                val selected = uiState.parsedWebCount == count
                                Surface(
                                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                                    shape = RoundedCornerShape(12.dp),
                                    border = if (selected) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable { onWebCountSelected(count) }
                                        .testTag("web_count_chip_$count")
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(
                                            text = "$count",
                                            fontFamily = JetBrainsMonoFontFamily,
                                            fontWeight = FontWeight.Bold,
                                            color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Input Range + Input Password
                    val rangeMissingError = uiState.setupErrorMessage != null && uiState.inputRange.isBlank()
                    OutlinedTextField(
                        value = uiState.inputRange,
                        onValueChange = onRangeChanged,
                        label = { Text(stringResource(R.string.input_range_label)) },
                        placeholder = { Text("26134") },
                        isError = rangeMissingError,
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Outlined.SignalCellularAlt,
                                contentDescription = "Range icon",
                                tint = if (rangeMissingError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                            )
                        },
                        trailingIcon = {
                            TextButton(
                                onClick = onOpenRanges,
                                modifier = Modifier.testTag("browse_live_ranges_button")
                            ) {
                                Text("Live", fontWeight = FontWeight.Bold)
                            }
                        },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("range_input"),
                        shape = RoundedCornerShape(12.dp)
                    )

                    AnimatedVisibility(visible = uiState.liveRanges.isNotEmpty()) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(uiState.liveRanges.take(8)) { r ->
                                val isChosen = uiState.inputRange.equals(r.range, ignoreCase = true)
                                Surface(
                                    color = if (isChosen) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                                    shape = RoundedCornerShape(9.dp),
                                    border = BorderStroke(
                                        1.dp,
                                        if (isChosen) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                                    ),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(9.dp))
                                        .clickable { onRangeChanged(r.range) }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        if (r.highTraffic) {
                                            Icon(
                                                imageVector = Icons.Filled.Bolt,
                                                contentDescription = "High traffic",
                                                tint = MaterialTheme.colorScheme.tertiary,
                                                modifier = Modifier.size(13.dp)
                                            )
                                        }
                                        Text(
                                            text = r.range,
                                            fontFamily = JetBrainsMonoFontFamily,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (isChosen) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            }
                        }
                    }

                    val passwordMissingError = uiState.setupErrorMessage != null && uiState.inputPassword.isBlank()
                    OutlinedTextField(
                        value = uiState.inputPassword,
                        onValueChange = onPasswordChanged,
                        label = { Text(stringResource(R.string.input_password_label)) },
                        placeholder = { Text("Enter account password") },
                        isError = passwordMissingError,
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Filled.Lock,
                                contentDescription = "Password icon",
                                tint = if (passwordMissingError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondary
                            )
                        },
                        trailingIcon = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(
                                    onClick = onGeneratePassword,
                                    modifier = Modifier.testTag("generate_password_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.AutoAwesome,
                                        contentDescription = "Generate password",
                                        tint = MaterialTheme.colorScheme.tertiary
                                    )
                                }
                                if (uiState.inputPassword.isNotEmpty()) {
                                    IconButton(
                                        onClick = {
                                            clipboard.setText(AnnotatedString(uiState.inputPassword))
                                            onCopyMessage("Password copied")
                                        },
                                        modifier = Modifier.testTag("copy_password_home_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.ContentCopy,
                                            contentDescription = "Copy password"
                                        )
                                    }
                                }
                                IconButton(
                                    onClick = { passwordVisible = !passwordVisible },
                                    modifier = Modifier.testTag("toggle_password_visibility_button")
                                ) {
                                    Icon(
                                        imageVector = if (passwordVisible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                        contentDescription = if (passwordVisible) "Hide password" else "Show password"
                                    )
                                }
                            }
                        },
                        visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("password_input"),
                        shape = RoundedCornerShape(12.dp)
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Tune,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "Auto-request number",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = uiState.autoRequestNumber,
                            onCheckedChange = onToggleAutoRequest,
                            modifier = Modifier.testTag("auto_request_switch")
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.CheckCircle,
                                    contentDescription = null,
                                    tint = if (uiState.checkNumberBeforeCreate) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = if (uiState.checkNumberBeforeCreate) "Check: ON" else "Check: OFF",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            Text(
                                text = if (uiState.checkNumberBeforeCreate) {
                                    "Checks fresh number in 2 parallel views before create"
                                } else {
                                    "Uses requested number directly without checking"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = uiState.checkNumberBeforeCreate,
                            onCheckedChange = onToggleCheckNumber,
                            modifier = Modifier.testTag("check_number_switch")
                        )
                    }

                    AnimatedVisibility(visible = uiState.setupErrorMessage != null) {
                        Surface(
                            color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.75f),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("setup_error_banner")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.ErrorOutline,
                                    contentDescription = stringResource(R.string.setup_incomplete_warning),
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = uiState.setupErrorMessage ?: stringResource(R.string.setup_incomplete_warning),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                            }
                        }
                    }

                    // Create Account Button
                    Button(
                        onClick = {
                            focusManager.clearFocus(force = true)
                            keyboardController?.hide()
                            onCreateAccountClick()
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("create_account_button"),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Filled.RocketLaunch,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "${stringResource(R.string.create_account)} (${uiState.parsedWebCount})",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

            // 3. Serial Processing / Failed list BELOW Create Account
            if (serialActiveAndFailedTabs.isNotEmpty()) {
                item {
                    SerialProcessingSection(
                        serialTabs = serialActiveAndFailedTabs,
                        showWebViews = uiState.showWebViews,
                        hasProxyConfigured = uiState.hasValidProxyConfigured,
                        homeTabCheckerMode = uiState.homeTabCheckerMode,
                        homeTabSelectedCheckerId = uiState.homeTabSelectedCheckerId,
                        onToggleTabProxy = onToggleTabProxy,
                        onCloseTab = onCloseTab,
                        onOpenWebTab = onOpenWebTab,
                        onToggleHomeCardCheckerMode = onToggleHomeCardCheckerMode,
                        onSelectHomeCardChecker = onSelectHomeCardChecker,
                        getOrCreateWebView = getOrCreateWebView,
                        getOrCreateCheckerWebView = getOrCreateCheckerWebView
                    )
                }
            }

            // 4. Successfully Created Accounts BELOW Create Account (with Save + Live Check + Copy)
            if (uiState.createdAccounts.isNotEmpty()) {
                item {
                    CreatedAccountsSection(
                        createdAccounts = uiState.createdAccounts,
                        savedCUsers = savedCUsers,
                        uploadingPpCUser = uiState.activeBackgroundPpTask?.record?.cUser,
                        runningTwoFaCUser = uiState.activeBackgroundTwoFaTask?.record?.cUser,
                        onClearCreated = onClearCreatedAccounts,
                        onRetryOtp = onRetryOtp,
                        onSaveAccount = onSaveAccount,
                        onLiveCheckAccount = onLiveCheckAccount,
                        onPpAccount = onPpAccount,
                        onPpCategoryAccount = onPpCategoryAccount,
                        onTwoFaAccount = onTwoFaAccount,
                        onCopyValue = { label, value ->
                            clipboard.setText(AnnotatedString(value))
                            onCopyMessage("$label copied")
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun CreatedAccountsSection(
    createdAccounts: List<CreatedAccountRecord>,
    savedCUsers: Set<String>,
    uploadingPpCUser: String?,
    runningTwoFaCUser: String?,
    onClearCreated: () -> Unit,
    onRetryOtp: (String) -> Unit,
    onSaveAccount: (CreatedAccountRecord) -> Unit,
    onLiveCheckAccount: (String) -> Unit,
    onPpAccount: (String) -> Unit,
    onPpCategoryAccount: (String, PpCategory) -> Unit,
    onTwoFaAccount: (String) -> Unit,
    onCopyValue: (label: String, value: String) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 720.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        createdAccounts.forEachIndexed { index, record ->
            CreatedAccountCard(
                record = record,
                headerTitle = "Successfully Created",
                isAlreadySaved = record.cUser in savedCUsers,
                showSaveButton = true,
                showClearButton = index == 0,
                onCopyValue = onCopyValue,
                onRetryOtp = { onRetryOtp(record.cUser) },
                onSaveClick = { onSaveAccount(record) },
                onLiveCheckClick = { onLiveCheckAccount(record.cUser) },
                isPpUploading = uploadingPpCUser == record.cUser,
                isTwoFaRunning = runningTwoFaCUser == record.cUser,
                onPpClick = { onPpAccount(record.cUser) },
                onPpCategorySelect = { cUser, cat -> onPpCategoryAccount(cUser, cat) },
                onTwoFaClick = { onTwoFaAccount(record.cUser) },
                onClearClick = onClearCreated,
                modifier = Modifier.testTag("created_account_card_${record.cUser}")
            )
        }
    }
}

@Composable
private fun SerialProcessingSection(
    serialTabs: List<WebTabSession>,
    showWebViews: Boolean,
    hasProxyConfigured: Boolean,
    homeTabCheckerMode: Map<Int, Boolean>,
    homeTabSelectedCheckerId: Map<Int, Int>,
    onToggleTabProxy: (Int) -> Unit,
    onCloseTab: (Int) -> Unit,
    onOpenWebTab: (Int) -> Unit,
    onToggleHomeCardCheckerMode: (Int) -> Unit,
    onSelectHomeCardChecker: (Int, Int?) -> Unit,
    getOrCreateWebView: (WebTabSession) -> WebView,
    getOrCreateCheckerWebView: (NumberCheckSession) -> WebView
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 720.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        serialTabs.forEachIndexed { idx, tab ->
            val serialNum = idx + 1
            if (tab.accountOutcome == WebAccountOutcome.FAILED) {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("failed_account_card_${tab.tabId}"),
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f)),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.ErrorOutline,
                            contentDescription = "Failed",
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(18.dp)
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = "$serialNum. Failed",
                                fontFamily = JetBrainsMonoFontFamily,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.error,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "Device: ${tab.deviceProfile.displayName} • Android ${tab.deviceProfile.androidVersion}",
                                fontFamily = JetBrainsMonoFontFamily,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.85f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = tab.failureReason?.takeIf { it.isNotBlank() }
                                    ?: tab.errorMessage?.takeIf { it.isNotBlank() }
                                    ?: "Sorry, something went wrong",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                maxLines = 4,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(
                            onClick = { onCloseTab(tab.tabId) },
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = "Dismiss",
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            } else {
                val checkerSummary = if (tab.isCheckingTripleNumbers && tab.numberCheckers.isNotEmpty()) {
                    tab.numberCheckers.joinToString(" | ") { c ->
                        val num = c.allocatedNumber?.let {
                            it.fullNumber.ifBlank { "+${it.noPlusNumber}" }
                        }?.takeIf { it.isNotBlank() }
                        if (num != null) "C${c.checkerIndex}: $num" else "C${c.checkerIndex}: ${c.statusMessage}"
                    }
                } else null
                val directNumber = if (!tab.isCheckingTripleNumbers) {
                    tab.allocatedNumber?.let {
                        it.fullNumber.ifBlank { "+${it.noPlusNumber}" }
                    }?.takeIf { it.isNotBlank() }
                } else null
                val liveDetail = tab.errorMessage?.takeIf { it.isNotBlank() }
                    ?: when {
                        tab.isProxyConnecting -> "Fresh number ready • Turning Proxy ON..."
                        tab.isWaitingPhoneDelay && tab.phoneDelaySecondsLeft > 0 ->
                            "Proxy ON • Final number in ${tab.phoneDelaySecondsLeft}s (${directNumber ?: "..."})"
                        tab.isWaitingPhoneDelay ->
                            "Proxy ON • Preparing final number..."
                        !checkerSummary.isNullOrBlank() -> checkerSummary
                        tab.isPollingOtp && !tab.isCheckingTripleNumbers && directNumber != null ->
                            "Waiting for OTP ($directNumber)..."
                        tab.isPollingOtp && !tab.isCheckingTripleNumbers -> "Waiting for OTP..."
                        tab.isRequestingNumber -> "Requesting number..."
                        directNumber != null -> "Number: $directNumber"
                        else -> null
                    }
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .testTag("processing_account_card_${tab.tabId}"),
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = "$serialNum. Processing...",
                                        fontFamily = JetBrainsMonoFontFamily,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (hasProxyConfigured || tab.isProxyActive || tab.isProxyConnecting) {
                                        Surface(
                                            color = when {
                                                tab.isProxyActive -> MaterialTheme.colorScheme.primaryContainer
                                                tab.isProxyConnecting -> MaterialTheme.colorScheme.secondaryContainer
                                                else -> MaterialTheme.colorScheme.surface
                                            },
                                            shape = RoundedCornerShape(6.dp),
                                            border = BorderStroke(
                                                1.dp,
                                                if (tab.isProxyActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                                            ),
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(6.dp))
                                                .clickable { onToggleTabProxy(tab.tabId) }
                                                .testTag("tab_proxy_toggle_${tab.tabId}")
                                        ) {
                                            Text(
                                                text = when {
                                                    tab.isProxyConnecting -> "Proxy..."
                                                    tab.isProxyActive -> "Proxy ON"
                                                    else -> "Proxy OFF"
                                                },
                                                fontFamily = JetBrainsMonoFontFamily,
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = when {
                                                    tab.isProxyActive -> MaterialTheme.colorScheme.primary
                                                    tab.isProxyConnecting -> MaterialTheme.colorScheme.secondary
                                                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                                                },
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                }
                                Surface(
                                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                                    shape = RoundedCornerShape(7.dp),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                                    modifier = Modifier.testTag("processing_device_${tab.tabId}")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.PhoneAndroid,
                                            contentDescription = "Processing Device",
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(12.dp)
                                        )
                                        Text(
                                            text = "Device: ${tab.deviceProfile.displayName} • Android ${tab.deviceProfile.androidVersion}",
                                            fontFamily = JetBrainsMonoFontFamily,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.primary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                Surface(
                                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.75f),
                                    shape = RoundedCornerShape(7.dp),
                                    border = BorderStroke(
                                        1.dp,
                                        if (!tab.exitIp.isNullOrBlank()) {
                                            MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                                        } else {
                                            MaterialTheme.colorScheme.outlineVariant
                                        }
                                    ),
                                    modifier = Modifier.testTag("processing_ip_country_${tab.tabId}")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Public,
                                            contentDescription = "Connected IP and country",
                                            tint = if (!tab.exitIp.isNullOrBlank()) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            },
                                            modifier = Modifier.size(12.dp)
                                        )
                                        Text(
                                            text = tab.resolvedIpCountrySummary(hasProxyConfigured),
                                            fontFamily = JetBrainsMonoFontFamily,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Medium,
                                            color = if (!tab.exitIp.isNullOrBlank()) {
                                                MaterialTheme.colorScheme.onSurface
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            },
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                if (!liveDetail.isNullOrBlank()) {
                                    Text(
                                        text = liveDetail,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (tab.errorMessage != null) {
                                            MaterialTheme.colorScheme.error
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        maxLines = 3,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            IconButton(
                                onClick = { onCloseTab(tab.tabId) },
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Close,
                                    contentDescription = "Stop",
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }

                        val showProgress = tab.isLoadingPage && tab.progress in 1..99
                        val allocatedText = if (!tab.isCheckingTripleNumbers) {
                            tab.allocatedNumber?.let { it.fullNumber.ifBlank { "+${it.noPlusNumber}" } }
                        } else null
                        if (showProgress || !allocatedText.isNullOrBlank()) {
                            Surface(
                                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("home_web_curtain_${tab.tabId}")
                            ) {
                                Column(
                                    modifier = Modifier.padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    if (showProgress) {
                                        LinearProgressIndicator(
                                            progress = { tab.progress / 100f },
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }

                                    if (!allocatedText.isNullOrBlank()) {
                                        Text(
                                            text = "Number: $allocatedText",
                                            fontFamily = JetBrainsMonoFontFamily,
                                            style = MaterialTheme.typography.labelMedium,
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
        }
    }
}
