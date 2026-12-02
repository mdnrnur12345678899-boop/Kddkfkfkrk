package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Autorenew
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.network.ProxyParser
import com.example.network.ProxyProtocol
import com.example.ui.state.MainUiState
import com.example.ui.state.WebAccountOutcome
import com.example.ui.theme.JetBrainsMonoFontFamily
import java.util.Locale

@Composable
fun ProfileScreen(
    uiState: MainUiState,
    onRefreshBalance: () -> Unit,
    onOpenApiSettings: () -> Unit,
    onSaveProxy: (enabled: Boolean, protocol: ProxyProtocol, rawInput: String) -> Unit,
    onTestProxy: (protocol: ProxyProtocol, rawInput: String) -> Unit,
    onClearProxy: () -> Unit,
    onToggleNumberCheckProxy: (Boolean) -> Unit,
    onToggleAutoCopyOtp: (Boolean) -> Unit,
    onToggleAutoRefresh: (Boolean) -> Unit,
    onSelectCreateQuality: (com.example.ui.state.CreateQuality) -> Unit = {},
    onClearAllCaches: () -> Unit,
    onNavigateBackToHome: () -> Unit,
    onCopyMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler { onNavigateBackToHome() }

    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current

    var proxyEnabledDraft by remember { mutableStateOf(uiState.proxyEnabled) }
    var selectedProtocol by remember { mutableStateOf(uiState.proxyProtocol) }
    var rawProxyInput by remember { mutableStateOf(uiState.effectiveProxyRawInput) }

    LaunchedEffect(uiState.proxyEnabled, uiState.proxyProtocol, uiState.effectiveProxyRawInput) {
        proxyEnabledDraft = uiState.proxyEnabled
        selectedProtocol = uiState.proxyProtocol
        if (rawProxyInput.isBlank() || uiState.effectiveProxyRawInput != rawProxyInput) {
            rawProxyInput = uiState.effectiveProxyRawInput
        }
    }

    val parsedPool = remember(rawProxyInput, selectedProtocol) {
        ProxyParser.parsePool(rawProxyInput, selectedProtocol)
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Account & Workspace Profile Summary Card
        item {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 640.dp),
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Surface(
                                color = MaterialTheme.colorScheme.primaryContainer,
                                shape = CircleShape,
                                modifier = Modifier.size(46.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Filled.Person,
                                        contentDescription = "Profile",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(24.dp)
                                    )
                                }
                            }
                            Column {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = if (uiState.balance != null) {
                                            "ID ${uiState.balance.userId}"
                                        } else {
                                            "RC TOOLS Profile"
                                        },
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                    val isOnline = uiState.apiHealth?.online == true
                                    Surface(
                                        color = if (isOnline) {
                                            MaterialTheme.colorScheme.primaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.surfaceVariant
                                        },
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
                                                    .background(
                                                        if (isOnline) MaterialTheme.colorScheme.primary
                                                        else MaterialTheme.colorScheme.tertiary
                                                    )
                                            )
                                            Text(
                                                text = if (isOnline) "Online" else "Offline",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = if (isOnline) {
                                                    MaterialTheme.colorScheme.onPrimaryContainer
                                                } else {
                                                    MaterialTheme.colorScheme.onSurfaceVariant
                                                }
                                            )
                                        }
                                    }
                                }
                                val balText = uiState.balance?.let {
                                    String.format(Locale.US, "%.2f %s • %d OTPs", it.balance, it.currency, it.totalOtps)
                                } ?: if (uiState.apiKey.isBlank()) {
                                    "Connect API Key in OTP & API"
                                } else {
                                    "Tap refresh to sync balance"
                                }
                                Text(
                                    text = balText,
                                    fontFamily = JetBrainsMonoFontFamily,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        IconButton(
                            onClick = onRefreshBalance,
                            enabled = !uiState.isLoadingBalance,
                            modifier = Modifier.testTag("profile_refresh_balance_button")
                        ) {
                            if (uiState.isLoadingBalance) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(imageVector = Icons.Filled.Refresh, contentDescription = "Refresh balance")
                            }
                        }
                    }

                    // 3 Quick Stat Tiles
                    val activeCount = remember(uiState.webTabs) {
                        uiState.webTabs.count { it.accountOutcome == WebAccountOutcome.IN_PROGRESS }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ProfileStatTile(
                            label = "Saved",
                            value = uiState.savedHistory.size.toString(),
                            modifier = Modifier.weight(1f)
                        )
                        ProfileStatTile(
                            label = "Session",
                            value = uiState.createdAccounts.size.toString(),
                            modifier = Modifier.weight(1f)
                        )
                        ProfileStatTile(
                            label = "Active Tabs",
                            value = activeCount.toString(),
                            modifier = Modifier.weight(1f)
                        )
                    }

                    OutlinedButton(
                        onClick = onOpenApiSettings,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("profile_open_api_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Key,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (uiState.apiKey.isBlank()) "Configure API Key" else "API Key Active • Manage",
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }

        // 2. Unified One-Line In-App Proxy Card (Single Proxy Setup Location)
        item {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 640.dp),
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Surface(
                                color = if (proxyEnabledDraft) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant
                                },
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Security,
                                    contentDescription = "In-App Proxy",
                                    tint = if (proxyEnabledDraft) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    modifier = Modifier.padding(9.dp)
                                )
                            }
                            Column {
                                Text(
                                    text = "In-App Proxy Setup",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "প্রতিটি একাউন্টে কাজ করা Country অনুযায়ী Auto Proxy • c_user আসলে OFF",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        Switch(
                            checked = proxyEnabledDraft,
                            onCheckedChange = { checked ->
                                if (checked && parsedPool.isEmpty()) {
                                    proxyEnabledDraft = true
                                    onCopyMessage("Paste a proxy line below & tap Save")
                                } else {
                                    proxyEnabledDraft = checked
                                    onSaveProxy(checked, selectedProtocol, rawProxyInput)
                                }
                            },
                            modifier = Modifier.testTag("profile_proxy_switch")
                        )
                    }

                    // Protocol Pills
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ProxyProtocol.entries.forEach { proto ->
                            val selected = selectedProtocol == proto
                            Surface(
                                color = if (selected) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant
                                },
                                shape = RoundedCornerShape(11.dp),
                                border = if (selected) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 44.dp)
                                    .clip(RoundedCornerShape(11.dp))
                                    .clickable { selectedProtocol = proto }
                                    .testTag("profile_proxy_protocol_${proto.name.lowercase()}")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = proto.label,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = if (selected) {
                                            MaterialTheme.colorScheme.onPrimary
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        }
                                    )
                                }
                            }
                        }
                    }

                    // Single Unified One-Line Proxy Input (no separate Host/Port/User/Pass boxes)
                    val invalidFormat = rawProxyInput.isNotBlank() && parsedPool.isEmpty()
                    OutlinedTextField(
                        value = rawProxyInput,
                        onValueChange = { rawProxyInput = it },
                        label = { Text("Proxy Line (or 1 per line for tabs)") },
                        placeholder = { Text("ip:port:user:pass  or  socks5://user:pass@ip:port") },
                        isError = invalidFormat,
                        minLines = 1,
                        maxLines = 4,
                        trailingIcon = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(
                                    onClick = {
                                        val clip = clipboard.getText()?.text?.trim().orEmpty()
                                        if (clip.isBlank()) {
                                            onCopyMessage("Clipboard is empty")
                                        } else {
                                            rawProxyInput = clip
                                            val firstParsed = ProxyParser.parsePool(clip, selectedProtocol).firstOrNull()
                                            if (firstParsed != null) {
                                                selectedProtocol = firstParsed.type
                                                onCopyMessage("Proxy pasted (${firstParsed.shortLabel()})")
                                            } else {
                                                onCopyMessage("Pasted clipboard text")
                                            }
                                        }
                                    },
                                    modifier = Modifier.testTag("profile_proxy_paste_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.ContentPaste,
                                        contentDescription = "Paste proxy",
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                }
                                if (rawProxyInput.isNotEmpty()) {
                                    IconButton(
                                        onClick = { rawProxyInput = "" },
                                        modifier = Modifier.testTag("profile_proxy_clear_text_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Close,
                                            contentDescription = "Clear text"
                                        )
                                    }
                                }
                            }
                        },
                        textStyle = MaterialTheme.typography.bodyMedium.copy(
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 13.sp
                        ),
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = MaterialTheme.colorScheme.primary,
                            unfocusedBorderColor = MaterialTheme.colorScheme.outline
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("profile_proxy_single_input")
                    )

                    // Live Parsed Status Hint
                    val hintColor = when {
                        invalidFormat -> MaterialTheme.colorScheme.error
                        parsedPool.isNotEmpty() -> MaterialTheme.colorScheme.primary
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    }
                    val hintText = when {
                        rawProxyInput.isBlank() -> "Format: ip:port:user:pass • Auto country match ({COUNTRY} / multi-line) • 1 per line"
                        invalidFormat -> "Invalid proxy format — check host:port"
                        parsedPool.size == 1 -> {
                            val p = parsedPool.first()
                            val tagSuffix = p.countryTag.takeIf { it.isNotBlank() }?.let { " [$it]" }.orEmpty()
                            "Ready: ${p.shortLabel()}$tagSuffix${if (p.username.isNotBlank()) " (Auth)" else ""}"
                        }
                        else -> "Pool ready: ${parsedPool.size} proxies (Auto country match)"
                    }
                    Text(
                        text = hintText,
                        fontFamily = if (parsedPool.isNotEmpty()) JetBrainsMonoFontFamily else MaterialTheme.typography.labelSmall.fontFamily,
                        style = MaterialTheme.typography.labelSmall,
                        color = hintColor
                    )

                    // Live Test Result Banner
                    AnimatedVisibility(visible = uiState.isTestingProxy || !uiState.proxyTestResult.isNullOrBlank()) {
                        val isOk = uiState.proxyTestSuccess == true
                        val bg = when {
                            uiState.isTestingProxy -> MaterialTheme.colorScheme.surfaceVariant
                            isOk -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
                            else -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f)
                        }
                        val fg = when {
                            uiState.isTestingProxy -> MaterialTheme.colorScheme.onSurfaceVariant
                            isOk -> MaterialTheme.colorScheme.onPrimaryContainer
                            else -> MaterialTheme.colorScheme.onErrorContainer
                        }
                        Surface(
                            color = bg,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(
                                1.dp,
                                when {
                                    uiState.isTestingProxy -> MaterialTheme.colorScheme.outline
                                    isOk -> MaterialTheme.colorScheme.primary
                                    else -> MaterialTheme.colorScheme.error
                                }
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                if (uiState.isTestingProxy) {
                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                } else {
                                    Icon(
                                        imageVector = if (isOk) Icons.Filled.CheckCircle else Icons.Filled.ErrorOutline,
                                        contentDescription = null,
                                        tint = fg,
                                        modifier = Modifier.size(17.dp)
                                    )
                                }
                                Text(
                                    text = uiState.proxyTestResult ?: "Testing proxy...",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = fg
                                )
                            }
                        }
                    }

                    // Test / Clear / Save Actions
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { onTestProxy(selectedProtocol, rawProxyInput) },
                            enabled = !uiState.isTestingProxy && rawProxyInput.isNotBlank(),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("profile_proxy_test_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Speed,
                                contentDescription = "Test proxy",
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            Text("Test")
                        }

                        OutlinedButton(
                            onClick = {
                                rawProxyInput = ""
                                proxyEnabledDraft = false
                                onClearProxy()
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("profile_proxy_clear_button")
                        ) {
                            Text("Clear")
                        }

                        Button(
                            onClick = {
                                val rawChanged = rawProxyInput.trim() != uiState.effectiveProxyRawInput.trim()
                                val nextEnabled = if (parsedPool.isNotEmpty() && (!uiState.hasValidProxyConfigured || rawChanged)) {
                                    true
                                } else {
                                    proxyEnabledDraft && parsedPool.isNotEmpty()
                                }
                                proxyEnabledDraft = nextEnabled
                                onSaveProxy(nextEnabled, selectedProtocol, rawProxyInput)
                            },
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("profile_proxy_save_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Check,
                                contentDescription = "Save proxy",
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            Text("Save", fontWeight = FontWeight.Bold)
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = "Proxy During Number Check",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "নাম্বার চেকিংয়ের সময় প্রক্সি ব্যবহার করবে (ডিফল্ট OFF)",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = uiState.numberCheckProxyEnabled,
                            onCheckedChange = onToggleNumberCheckProxy,
                            modifier = Modifier.testTag("profile_number_check_proxy_switch")
                        )
                    }
                }
            }
        }

        // 3. Automation Preferences & Tools Card
        item {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 640.dp),
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Automation & Tools",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )

                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = "Create Quality",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = uiState.createQuality.shortHint,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Surface(
                                color = MaterialTheme.colorScheme.primaryContainer,
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Text(
                                    text = uiState.createQuality.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            com.example.ui.state.CreateQuality.entries.forEach { quality ->
                                val selected = uiState.createQuality == quality
                                Surface(
                                    color = if (selected) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.surfaceVariant
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    border = if (selected) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable { onSelectCreateQuality(quality) }
                                        .testTag("profile_quality_${quality.name.lowercase()}")
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(
                                            text = quality.label,
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.Bold,
                                            color = if (selected) {
                                                MaterialTheme.colorScheme.onPrimary
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.ContentCopy,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                            Column {
                                Text(
                                    text = "Auto-Copy Arriving OTP",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "Auto-copies OTP only for your finalized numbers",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Switch(
                            checked = uiState.autoCopyOtp,
                            onCheckedChange = onToggleAutoCopyOtp,
                            modifier = Modifier.testTag("profile_auto_copy_otp_switch")
                        )
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Autorenew,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(20.dp)
                            )
                            Column {
                                Text(
                                    text = "All-Time Auto Refresh",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "Live OTP monitor, balance & ranges stay synced",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Switch(
                            checked = uiState.autoRefreshEnabled,
                            onCheckedChange = onToggleAutoRefresh,
                            modifier = Modifier.testTag("profile_auto_refresh_switch")
                        )
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .clickable(onClick = onClearAllCaches)
                            .testTag("profile_clear_caches_button")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.CleaningServices,
                                contentDescription = "Clear session caches",
                                tint = MaterialTheme.colorScheme.tertiary,
                                modifier = Modifier.size(20.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Clear All Session Caches (5 Tabs)",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "Reset isolated cookies & storage for all tabs",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .clickable {
                                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(com.example.core.AppConfigSync.resolveTelegramChannelUrl()))
                                runCatching { context.startActivity(intent) }
                                    .onFailure { onCopyMessage("Open Telegram & join @rciasin") }
                            }
                            .testTag("profile_telegram_button")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Send,
                                contentDescription = "Telegram channel",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Telegram Channel (@rciasin)",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "Updates, proxy tips & new releases",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ProfileStatTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = value,
                fontFamily = JetBrainsMonoFontFamily,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
