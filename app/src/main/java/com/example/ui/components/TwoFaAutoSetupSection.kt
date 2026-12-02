package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

internal enum class AutoTwoFaPhase {
    RUNNING,
    DONE,
    ERROR
}

internal data class AutoTwoFaState(
    val enabled: Boolean = true,
    val phase: AutoTwoFaPhase = AutoTwoFaPhase.RUNNING,
    val stepIndex: Int = 1,
    val statusText: String = "Opening Accounts Center 2FA...",
    val startedAtMs: Long = System.currentTimeMillis(),
    val lastFilledCode: String = "",
    val codeFilledAtMs: Long = 0L,
    val codeSubmittedAtMs: Long = 0L,
    val fallbackSettingsTried: Boolean = false
)

@Composable
internal fun TwoFaAutoStatusStrip(
    state: AutoTwoFaState,
    hasKey: Boolean,
    onRetryAuto: () -> Unit,
    onToggleEnabled: () -> Unit
) {
    val bgColor = when (state.phase) {
        AutoTwoFaPhase.DONE -> Color(0xFF10B981).copy(alpha = 0.14f)
        AutoTwoFaPhase.ERROR -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.65f)
        AutoTwoFaPhase.RUNNING -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
    }

    val effectiveStep = when {
        state.phase == AutoTwoFaPhase.DONE -> 4
        state.lastFilledCode.length == 6 -> 3
        hasKey -> 2
        else -> state.stepIndex.coerceIn(1, 4)
    }

    Surface(
        color = bgColor,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 7.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                when (state.phase) {
                    AutoTwoFaPhase.DONE -> Icon(
                        imageVector = Icons.Filled.CheckCircle,
                        contentDescription = "2FA Complete",
                        tint = Color(0xFF059669),
                        modifier = Modifier.size(18.dp)
                    )
                    AutoTwoFaPhase.ERROR -> Icon(
                        imageVector = Icons.Filled.ErrorOutline,
                        contentDescription = "2FA Error",
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(18.dp)
                    )
                    AutoTwoFaPhase.RUNNING -> if (state.enabled) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Filled.PlayArrow,
                            contentDescription = "Auto Paused",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(1.dp)
                ) {
                    Text(
                        text = when {
                            state.phase == AutoTwoFaPhase.DONE -> "2FA Enabled & Key Saved"
                            state.phase == AutoTwoFaPhase.ERROR -> "Auto 2FA Needs Attention"
                            state.enabled -> "Auto 2FA • Step $effectiveStep/4"
                            else -> "Auto 2FA Paused"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = state.statusText,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (state.phase == AutoTwoFaPhase.ERROR) {
                    OutlinedButton(
                        onClick = onRetryAuto,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.testTag("retry_auto_two_fa_button")
                    ) {
                        Text("Retry", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                    }
                } else if (state.phase == AutoTwoFaPhase.RUNNING) {
                    OutlinedButton(
                        onClick = onToggleEnabled,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.testTag("toggle_auto_two_fa_button")
                    ) {
                        Text(
                            text = if (state.enabled) "Pause" else "Resume",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            if (state.phase == AutoTwoFaPhase.RUNNING) {
                LinearProgressIndicator(
                    progress = { effectiveStep / 4f },
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant
                )
            }
        }
    }
}

private fun escapeJsSingleQuoted(value: String): String {
    return value
        .replace("\\", "\\\\")
        .replace("'", "\\'")
        .replace("\n", "")
        .replace("\r", "")
}

internal fun buildTwoFaAutoSetupJs(
    accountPassword: String,
    detectedSecret: String,
    totpCode: String?,
    secondsRemaining: Int,
    state: AutoTwoFaState
): String {
    val safePass = escapeJsSingleQuoted(accountPassword)
    val safeSecret = escapeJsSingleQuoted(detectedSecret)
    val safeCode = escapeJsSingleQuoted(totpCode.orEmpty())
    val nowMs = System.currentTimeMillis()
    val elapsedSinceCode = if (state.codeSubmittedAtMs > 0L) (nowMs - state.codeSubmittedAtMs) else -1L
    val elapsedSinceFill = if (state.codeFilledAtMs > 0L) (nowMs - state.codeFilledAtMs) else -1L

    return """
        (function() {
            try {
                var bridge = window.RchubAccountToolBridge;
                if (!bridge) return;
                if (document.readyState === 'loading') return;

                var href = (window.location && window.location.href) ? window.location.href : '';
                var lowerHref = href.toLowerCase();
                var vw = window.innerWidth || document.documentElement.clientWidth || 360;
                var vh = window.innerHeight || document.documentElement.clientHeight || 640;

                if (lowerHref.indexOf('accountscenter') !== -1) {
                    if (!window._rcAcStartTime) window._rcAcStartTime = Date.now();
                    if (Date.now() - window._rcAcStartTime > 7000 && !window._rcFallbackTriggered) {
                        window._rcFallbackTriggered = true;
                        bridge.reportTwoFaStage('fallback_settings', 'Switching to m.facebook.com 2FA Settings...');
                        return;
                    }
                }

                if (lowerHref.indexOf('/checkpoint') !== -1 || lowerHref.indexOf('/login') !== -1) {
                    bridge.reportTwoFaStage('checkpoint_error', 'this account 2fa not available');
                    return;
                }

                function stripInvisible(s) {
                    return String(s || '').replace(/[\u200B-\u200F\u202A-\u202E\u2060-\u206F\uFEFF]/g, '');
                }

                var bodyText = stripInvisible((document.body && (document.body.innerText || document.body.textContent)) || '');
                var bodyRawText = stripInvisible((document.body && document.body.textContent) || '');
                var htmlText = (document.documentElement && document.documentElement.innerHTML) || '';
                var bodyLower = bodyText.toLowerCase();

                function isVisible(el) {
                    if (!el || !el.getBoundingClientRect) return false;
                    var rect = el.getBoundingClientRect();
                    if (rect.width < 6 || rect.height < 6) return false;
                    if (rect.bottom <= 0 || rect.top >= vh || rect.right <= 0 || rect.left >= vw) return false;
                    var st = window.getComputedStyle(el);
                    if (!st || st.display === 'none' || st.visibility === 'hidden' || parseFloat(st.opacity || '1') <= 0.05) {
                        return false;
                    }
                    return true;
                }

                function isNotObscured(el) {
                    if (!isVisible(el)) return false;
                    try {
                        var r = el.getBoundingClientRect();
                        var cx = Math.min(vw - 2, Math.max(2, r.left + r.width * 0.5));
                        var cy = Math.min(vh - 2, Math.max(2, r.top + r.height * 0.5));
                        var topEl = document.elementFromPoint(cx, cy);
                        if (!topEl) return true;
                        if (topEl === el || el.contains(topEl) || topEl.contains(el)) return true;
                        return false;
                    } catch (e) {
                        return true;
                    }
                }

                function isEnabled(el) {
                    if (!el) return false;
                    if (el.disabled) return false;
                    if (el.getAttribute && el.getAttribute('aria-disabled') === 'true') return false;
                    if (el.closest && el.closest('[aria-disabled="true"]')) return false;
                    return true;
                }

                function getRectCenter(el) {
                    var r = el.getBoundingClientRect();
                    return {
                        x: (r.left + r.width * 0.5) / vw,
                        y: (r.top + r.height * 0.5) / vh
                    };
                }

                function getInteractiveElements() {
                    return document.querySelectorAll('button, input[type="submit"], a, label, [role="button"], [role="radio"], [role="link"], [tabindex], [aria-label]');
                }

                function triggerDomClick(el) {
                    if (!el) return;
                    try {
                        var r = el.getBoundingClientRect();
                        var cx = r.left + r.width * 0.5;
                        var cy = r.top + r.height * 0.5;
                        var opts = { bubbles: true, cancelable: true, view: window, clientX: cx, clientY: cy };
                        try { el.dispatchEvent(new PointerEvent('pointerdown', opts)); } catch (e) {}
                        try { el.dispatchEvent(new MouseEvent('mousedown', opts)); } catch (e) {}
                        try { el.dispatchEvent(new PointerEvent('pointerup', opts)); } catch (e) {}
                        try { el.dispatchEvent(new MouseEvent('mouseup', opts)); } catch (e) {}
                        try { el.click(); } catch (e) {}
                    } catch (e) {}
                }

                function setNativeInputValue(input, val) {
                    try {
                        input.setAttribute('inputmode', 'none');
                        input.focus();
                        var lastVal = input.value;
                        var proto = window.HTMLInputElement && window.HTMLInputElement.prototype;
                        var desc = proto ? Object.getOwnPropertyDescriptor(proto, 'value') : null;
                        if (desc && desc.set) {
                            desc.set.call(input, val);
                        } else {
                            input.value = val;
                        }
                        var tracker = input._valueTracker;
                        if (tracker && typeof tracker.setValue === 'function') {
                            tracker.setValue(lastVal);
                        }
                        try {
                            input.dispatchEvent(new InputEvent('input', { bubbles: true, cancelable: true, data: val, inputType: 'insertText' }));
                        } catch (ie) {
                            input.dispatchEvent(new Event('input', { bubbles: true }));
                        }
                        input.dispatchEvent(new Event('change', { bubbles: true }));
                        input.dispatchEvent(new KeyboardEvent('keydown', { bubbles: true }));
                        input.dispatchEvent(new KeyboardEvent('keyup', { bubbles: true }));
                    } catch (e) {}
                }

                function findButtonByRegex(regex, maxLen) {
                    var limit = maxLen || 60;
                    var els = getInteractiveElements();
                    var best = null;
                    var bestArea = 999999999;
                    for (var i = 0; i < els.length; i++) {
                        var el = els[i];
                        if (!isVisible(el) || !isEnabled(el) || !isNotObscured(el)) continue;
                        var label = stripInvisible((el.innerText || el.value || el.getAttribute('aria-label') || '') + '').trim();
                        if (!label || label.length > limit) continue;
                        if (regex.test(label)) {
                            var r = el.getBoundingClientRect();
                            var area = r.width * r.height;
                            if (area < bestArea) {
                                bestArea = area;
                                best = el;
                            }
                        }
                    }
                    if (!best) {
                        var fallbackEls = document.querySelectorAll('span, div, button, a');
                        for (var f = 0; f < fallbackEls.length; f++) {
                            var fel = fallbackEls[f];
                            if (!isVisible(fel) || !isNotObscured(fel)) continue;
                            var fLabel = stripInvisible((fel.innerText || '') + '').trim();
                            if (!fLabel || fLabel.length > limit) continue;
                            if (regex.test(fLabel)) {
                                var host = (fel.closest && fel.closest('button, [role="button"], [role="link"], [tabindex], a')) || fel;
                                if (!isEnabled(host) || !isVisible(host)) continue;
                                var hr = host.getBoundingClientRect();
                                var hArea = hr.width * hr.height;
                                if (hArea < bestArea) {
                                    bestArea = hArea;
                                    best = host;
                                }
                            }
                        }
                    }
                    return best;
                }

                // Check for roadblocks: forced WhatsApp/SMS verification wall or hard rate/page errors (never trigger on "SMS or WhatsApp" radio option)
                var isAuthAppFlow = /authentication app|authenticator|choose how to confirm|choose.*security method|choose a way|help protect your account|scan.*qr|copy.*key|enter.*key|instructions for setup|two-factor authentication/i.test(bodyLower);
                if (/daily limit|rate limit|reached.*limit|limit reached|too many requests|too many attempts|page isn't available|content isn't available/i.test(bodyLower) ||
                    (!isAuthAppFlow && /check your whatsapp|sent.*to your whatsapp|enter the code.*whatsapp|we sent you a code|sent via sms|confirm your account|can't send|unable to send|couldn't send/i.test(bodyLower))) {
                    bridge.reportTwoFaStage('twofa_not_available', 'this account 2fa not available');
                    return;
                }

                // Detect broken/unavailable m.facebook.com 2FA URL and allow switching cleanly to /security/2fac/settings/
                if (/sorry, something went wrong/i.test(bodyLower)) {
                    bridge.reportTwoFaStage('fallback_settings', 'Switching to m.facebook.com 2FA Settings...');
                    return;
                }

                // 0. Accurate 8-part (32-char) Base32 2FA Secret Key extraction
                function isLikelyBase32Secret(raw, isPureBase32Container) {
                    var clean = stripInvisible(raw || '').replace(/[^A-Za-z2-7]/g, '').toUpperCase();
                    if (clean.length < 16 || clean.length > 64) return false;
                    if (/^\d+$/.test(clean)) return false;
                    if (/^[A-Z]+$/.test(clean) && !isPureBase32Container && clean.length !== 32) return false;
                    if (/^(COPY|COPYKEY|SCAN|CODE|ENTER|SETUP|FACEBOOK|AUTHENTICATION|GOOGLE|DUO|MOBILE|DOWNLOAD|INSTRUCTIONS)+$/.test(clean)) return false;
                    return /[2-7]/.test(clean) || (isPureBase32Container && clean.length >= 24) || clean.length === 32;
                }

                var bestSecret = '';
                var bestScore = -1;
                function considerSecret(raw, bonus, isPureBase32Container) {
                    if (!raw) return;
                    var clean = stripInvisible(raw).replace(/[^A-Za-z2-7]/g, '').toUpperCase();
                    if (!isLikelyBase32Secret(clean, isPureBase32Container)) return;
                    var score = clean.length * 10 + (bonus || 0);
                    if (clean.length === 32) score += 3000;
                    else if (clean.length >= 28) score += 900;
                    else if (clean.length >= 24) score += 450;
                    if (/[2-7]/.test(clean) && /[A-Z]/.test(clean)) score += 150;
                    if (score > bestScore) {
                        bestScore = score;
                        bestSecret = clean;
                    }
                }

                function scanTextForSecrets(txt, bonus) {
                    if (!txt) return;
                    var trimmed = stripInvisible(txt).trim();
                    if (!/[a-z]/.test(trimmed) && /^[A-Z2-7\s\u00A0\r\n]+$/.test(trimmed) && /[2-7]/.test(trimmed)) {
                        considerSecret(trimmed, bonus + 400, true);
                    }
                    var cleaned = trimmed
                        .replace(/https?:\/\/\S+/gi, ' ')
                        .replace(/[\u00A0\r\n\t]+/g, ' ');
                    // Highest priority: exact 8-part uppercase Base32 key (e.g., MPPH PXTE V4HC DBF4 2UOC VCUH FVU7 REF5)
                    var eightPartMatches = cleaned.match(/\b[A-Z2-7]{4}(?:\s+[A-Z2-7]{4}){7}\b/g) || [];
                    for (var ep = 0; ep < eightPartMatches.length; ep++) {
                        considerSecret(eightPartMatches[ep], bonus + 1500, true);
                    }
                    var grpMatches = cleaned.match(/\b(?:[A-Z2-7]{4}\s+){3,15}[A-Z2-7]{2,8}\b/g) || [];
                    for (var gm = 0; gm < grpMatches.length; gm++) {
                        considerSecret(grpMatches[gm], bonus + 120, false);
                    }
                    var solidMatches = cleaned.match(/\b[A-Z2-7]{16,64}\b/g) || [];
                    for (var sm = 0; sm < solidMatches.length; sm++) {
                        considerSecret(solidMatches[sm], bonus, false);
                    }
                }

                var isKeySetupPage = /instructions for setup|scan this barcode|copy the key|enter this key|copy key|manual entry|qr code|can't scan|trouble scanning/i.test(bodyLower) || /otpauth:\/\/totp/i.test(htmlText);
                if (isKeySetupPage) {
                    var otpMatch = htmlText.match(/otpauth:\/\/totp\/[^"'<\s]*secret=([A-Za-z2-7=]{16,64})/i);
                    if (otpMatch && otpMatch[1]) {
                        considerSecret(otpMatch[1], 1600, true);
                    }

                // Scan near "Copy key" buttons first (Meta places the 8-part key right beside/above Copy key)
                var copyEls = document.querySelectorAll('button, [role="button"], span, div, a');
                for (var ce = 0; ce < copyEls.length; ce++) {
                    var cEl = copyEls[ce];
                    var cTxt = stripInvisible((cEl.innerText || cEl.textContent || '') + '').trim().toLowerCase();
                    if (cTxt === 'copy key' || cTxt === 'copy setup key' || cTxt === 'copy') {
                        var p = cEl.parentElement;
                        for (var up = 0; up < 3 && p; up++) {
                            var pTxt = stripInvisible((p.innerText || p.textContent || '') + '').trim();
                            if (pTxt.length >= 16 && pTxt.length <= 260) {
                                scanTextForSecrets(pTxt, 700);
                            }
                            p = p.parentElement;
                        }
                        if (cEl.previousElementSibling) {
                            scanTextForSecrets(cEl.previousElementSibling.innerText || cEl.previousElementSibling.textContent || '', 750);
                        }
                    }
                }

                // Scan explicit monospace / ltr / leaf containers
                var keyContainers = document.querySelectorAll('code, pre, input[readonly], textarea[readonly], [dir="ltr"], [style*="monospace"], strong, b, span, div, p');
                for (var kc = 0; kc < keyContainers.length; kc++) {
                    var kEl = keyContainers[kc];
                    var kInner = stripInvisible(((kEl.value || kEl.innerText || '') + '').trim());
                    var kTextContent = stripInvisible(((kEl.value || kEl.textContent || '') + '').trim());
                    if (kInner.length >= 16 && kInner.length <= 240) {
                        var isExplicitTag = /^(CODE|PRE|INPUT|TEXTAREA|STRONG|B)$/.test(kEl.tagName) || kEl.getAttribute('dir') === 'ltr';
                        scanTextForSecrets(kInner, isExplicitTag ? 420 : 250);
                    }
                    if (kTextContent && kTextContent !== kInner && kTextContent.length >= 16 && kTextContent.length <= 240) {
                        scanTextForSecrets(kTextContent, 240);
                    }
                }

                // Targeted slice between "2. Scan this barcode/QR code or copy the key" and "3. Copy and enter 6-digit code"
                function sanitizeKeySlice(rawStr) {
                    return String(rawStr || '')
                        .replace(/^[\s\S]*copy the key/i, '')
                        .replace(/([A-Z2-7]{4})(?=[A-Z][a-z])/g, '$1 ')
                        .replace(/copy(\s+setup)?\s+key/gi, ' ')
                        .replace(/\b[A-Z][a-z]+\b/g, ' ');
                }
                var keySliceRegex = /copy the key([\s\S]{10,800}?)(?:3\.\s*copy|tap enter code|enter code below)/ig;
                var ksMatch;
                while ((ksMatch = keySliceRegex.exec(bodyText)) !== null) {
                    if (ksMatch[1]) {
                        var sliceTail = sanitizeKeySlice(ksMatch[1]);
                        scanTextForSecrets(sliceTail, 1800);
                    }
                }
                if (bodyRawText && bodyRawText !== bodyText) {
                    var rawSliceRegex = /copy the key([\s\S]{10,800}?)(?:3\.\s*copy|tap enter code|enter code below)/ig;
                    var rawSliceMatch;
                    while ((rawSliceMatch = rawSliceRegex.exec(bodyRawText)) !== null) {
                        if (rawSliceMatch[1]) {
                            var rawTail = sanitizeKeySlice(rawSliceMatch[1]);
                            var rawKeyPart = stripInvisible(rawTail).replace(/[^A-Z2-7]/g, '');
                            if (rawKeyPart.length >= 16 && rawKeyPart.length <= 64) {
                                considerSecret(rawKeyPart, 1750, true);
                            }
                            scanTextForSecrets(rawTail, 1700);
                        }
                    }
                }

                    // Scan overall page text (strictly uppercase chunks to avoid catching English prose)
                    scanTextForSecrets(bodyText, 180);
                    if (bodyRawText && bodyRawText !== bodyText) {
                        scanTextForSecrets(bodyRawText, 160);
                    }
                }

                if (bestSecret) {
                    bridge.reportTwoFactorSecret(bestSecret);
                    if (bestSecret !== '$safeSecret' && window._rc2faSyncedSecret !== bestSecret) {
                        window._rc2faSyncedSecret = bestSecret;
                        return;
                    }
                }

                var effectiveSecret = bestSecret.length >= '$safeSecret'.length ? bestSecret : '$safeSecret';
                var hasSecretNow = effectiveSecret.length >= 16;

                // 1. Check completion: "Two-factor authentication is on" / recovery codes
                var isOnBanner = /(two-factor authentication is on|2fa is on|you['’]ve turned on two-factor|authentication app.*is on|recovery codes|backup codes)/i.test(bodyLower);
                if (isOnBanner) {
                    var doneBtn = findButtonByRegex(/^(done|finish|ok|got it|close)$/i, 30);
                    if (!doneBtn && !window._rc2faDoneScrolled) {
                        window._rc2faDoneScrolled = true;
                        scrollSetupContainersDown();
                        return;
                    }
                    if (doneBtn && window._rc2faDoneTapped !== href) {
                        window._rc2faDoneTapped = href;
                        var dc = getRectCenter(doneBtn);
                        bridge.requestNativeTwoFaTap('twofa_done', '2FA Enabled & Key Saved!', dc.x, dc.y);
                        setTimeout(function() { if (document.contains(doneBtn)) triggerDomClick(doneBtn); }, 250);
                        return;
                    }
                    bridge.reportTwoFaStage(
                        (hasSecretNow || ${elapsedSinceCode} >= 0) ? 'twofa_done' : 'twofa_already_created',
                        (hasSecretNow || ${elapsedSinceCode} >= 0) ? '2FA Enabled & Key Saved!' : '2fa arlady created'
                    );
                    return;
                }

                // 2. Password re-auth prompt
                var passInputs = document.querySelectorAll('input[type="password"]');
                for (var pi = 0; pi < passInputs.length; pi++) {
                    var pIn = passInputs[pi];
                    if (!isVisible(pIn) || !isNotObscured(pIn)) continue;
                    var accPass = '$safePass';
                    var passWasSet = false;
                    if (accPass && pIn.value !== accPass) {
                        setNativeInputValue(pIn, accPass);
                        passWasSet = true;
                        bridge.reportTwoFaStage('twofa_step', 'Password auto-filled — submitting...');
                    }
                    if (!passWasSet) {
                        var passBtn = findButtonByRegex(/^(continue|submit|confirm|next|log in|verify)$/i, 40);
                        if (passBtn) {
                            var pc = getRectCenter(passBtn);
                            bridge.requestNativeTwoFaTap('twofa_step', 'Confirming password...', pc.x, pc.y);
                            return;
                        }
                    }
                    return;
                }

                function scrollSetupContainersDown() {
                    var didScroll = false;
                    var divs = document.querySelectorAll('div, main, section');
                    for (var i = 0; i < divs.length; i++) {
                        var d = divs[i];
                        if (d.scrollHeight > d.clientHeight + 20 && d.clientHeight > 120) {
                            var cs = window.getComputedStyle(d);
                            if (cs && (cs.overflowY === 'auto' || cs.overflowY === 'scroll' || cs.overflow === 'auto' || cs.overflow === 'scroll')) {
                                var prev = d.scrollTop;
                                d.scrollTop = Math.min(d.scrollHeight, d.scrollTop + 220);
                                if (d.scrollTop !== prev) didScroll = true;
                            }
                        }
                    }
                    try { window.scrollBy(0, 220); } catch (e) {}
                    return didScroll;
                }

                // 3. 6-digit Confirmation Code input (single input OR 6 single-digit inputs)
                var isSetupInstructions = /instructions for setup|scan this barcode|download an authentication app|copy the key/i.test(bodyLower);
                var enterCodeBtnVisible = !!findButtonByRegex(/^(copy key|copy setup key|enter code|enter the code|enter 6-digit code)$/i, 40);
                var code6 = '$safeCode';
                var singleDigitBoxes = [];
                var codeTextInput = null;
                var allInputs = document.querySelectorAll('input');
                for (var ii = 0; ii < allInputs.length; ii++) {
                    var inp = allInputs[ii];
                    if (!isVisible(inp) || !isEnabled(inp) || !isNotObscured(inp) || inp.readOnly) continue;
                    var itype = (inp.getAttribute('type') || 'text').toLowerCase();
                    if (itype === 'password' || itype === 'hidden' || itype === 'radio' || itype === 'checkbox' || itype === 'submit' || itype === 'button' || itype === 'file' || itype === 'search') continue;
                    var maxLen = parseInt(inp.getAttribute('maxlength') || '0', 10);
                    if (maxLen === 1) {
                        singleDigitBoxes.push(inp);
                        continue;
                    }
                    var hint = (
                        (inp.getAttribute('placeholder') || '') + ' ' +
                        (inp.getAttribute('aria-label') || '') + ' ' +
                        (inp.getAttribute('name') || '') + ' ' +
                        (inp.getAttribute('id') || '') + ' ' +
                        (inp.getAttribute('autocomplete') || '') + ' ' +
                        (inp.getAttribute('inputmode') || '')
                    ).toLowerCase();
                    var explicitCodeHint = /code|otp|digit|confirm|verify|token|auth|numeric|pin|one-time-code/.test(hint) || maxLen === 6 || itype === 'tel' || itype === 'number';
                    if (explicitCodeHint || (!enterCodeBtnVisible && (!isSetupInstructions || hasSecretNow))) {
                        codeTextInput = inp;
                        break;
                    }
                }

                if ((codeTextInput || singleDigitBoxes.length >= 6) && code6.length === 6) {
                    if (${secondsRemaining} <= 3) {
                        bridge.reportTwoFaStage('twofa_step', 'Waiting for fresh 6-digit code...');
                        return;
                    }
                    var changed = false;
                    if (singleDigitBoxes.length >= 6) {
                        for (var d = 0; d < 6; d++) {
                            if (singleDigitBoxes[d].value !== code6.charAt(d)) {
                                setNativeInputValue(singleDigitBoxes[d], code6.charAt(d));
                                changed = true;
                            }
                        }
                    } else if (codeTextInput && codeTextInput.value !== code6) {
                        setNativeInputValue(codeTextInput, code6);
                        changed = true;
                    }
                    if (changed) {
                        bridge.reportTwoFaStage('code_filled', 'Generated & filled 6-digit code: ' + code6);
                        return;
                    }
                    // Give React ~300ms after filling code before tapping Next/Submit so button becomes enabled
                    if (${elapsedSinceFill} < 0 || ${elapsedSinceFill} >= 300) {
                        var verifyBtn = findButtonByRegex(/^(next|continue|submit|confirm|verify|done|turn on|save)$/i, 40);
                        if (verifyBtn) {
                            var vr = verifyBtn.getBoundingClientRect();
                            var vy = vr.top + vr.height * 0.5;
                            if ((vy < 6 || vy > vh - 6) && !window._rc2faVerifyScrolled) {
                                window._rc2faVerifyScrolled = true;
                                try { verifyBtn.scrollIntoView({ behavior: 'auto', block: 'center' }); } catch (e) {}
                                return;
                            }
                            var vc = getRectCenter(verifyBtn);
                            bridge.requestNativeTwoFaTap('code_submitted', 'Verifying code ' + code6 + '...', vc.x, vc.y);
                            setTimeout(function() { if (document.contains(verifyBtn) && isVisible(verifyBtn)) triggerDomClick(verifyBtn); }, 280);
                            return;
                        } else if (${elapsedSinceCode} >= 0 && ${elapsedSinceCode} < 8000) {
                            bridge.reportTwoFaStage('twofa_step', 'Verifying 6-digit code...');
                            return;
                        } else {
                            scrollSetupContainersDown();
                        }
                    }
                    return;
                }

                // 4. Secret key / setup instructions -> MUST collect key (scroll up to 8 ticks for 32-char 8-part key) before clicking Enter code / Next / Continue
                var requiresFull32Key = isSetupInstructions && lowerHref.indexOf('accountscenter') !== -1;
                if (isSetupInstructions && effectiveSecret.length < 32 && (window._rc2faKeyScrollTries || 0) < 8) {
                    window._rc2faKeyScrollTries = (window._rc2faKeyScrollTries || 0) + 1;
                    scrollSetupContainersDown();
                    bridge.reportTwoFaStage('twofa_step', 'Scanning full 8-part 2FA key...');
                    return;
                }

                if (hasSecretNow && (!requiresFull32Key || effectiveSecret.length >= 32)) {
                    var nextKeyBtn = findButtonByRegex(/^(enter code|enter the code|enter 6-digit code|next|continue|confirm|next step|continue »)$/i, 60);
                    if (nextKeyBtn) {
                        var nkr = nextKeyBtn.getBoundingClientRect();
                        var nky = nkr.top + nkr.height * 0.5;
                        if ((nky < 6 || nky > vh - 6) && !window._rc2faEnterCodeScrolled) {
                            window._rc2faEnterCodeScrolled = true;
                            try { nextKeyBtn.scrollIntoView({ behavior: 'auto', block: 'center' }); } catch (e) {}
                            return;
                        }
                        var nkc = getRectCenter(nextKeyBtn);
                        bridge.requestNativeTwoFaTap('twofa_enter_code', 'Key captured — opening code entry...', nkc.x, nkc.y);
                        setTimeout(function() {
                            if (document.contains(nextKeyBtn) && /instructions for setup|scan this barcode/i.test((document.body && document.body.innerText || '').toLowerCase())) {
                                triggerDomClick(nextKeyBtn);
                            }
                        }, 300);
                        return;
                    }
                } else if (isSetupInstructions) {
                    scrollSetupContainersDown();
                    bridge.reportTwoFaStage('twofa_step', 'Collecting 2FA key before Next...');
                    return;
                } else if (/scan.*qr|qr code|can't scan|trouble scanning/i.test(bodyLower)) {
                    var showKeyBtn = findButtonByRegex(/(can't scan|trouble scanning|enter.*key manually|show.*key)/i, 80);
                    if (showKeyBtn) {
                        var skc = getRectCenter(showKeyBtn);
                        bridge.requestNativeTwoFaTap('twofa_step', 'Revealing 2FA setup key...', skc.x, skc.y);
                        return;
                    }
                }

                // 5. Select "Authentication app" option BEFORE clicking Next / Continue
                function getRadioOptionInfo(rad) {
                    var anc = rad;
                    var bestContainer = null;
                    var matchedText = '';
                    for (var depth = 0; depth < 7 && anc; depth++) {
                        var txt = stripInvisible((anc.innerText || (anc.getAttribute && anc.getAttribute('aria-label')) || '') + '').trim();
                        if (txt.length >= 8 && txt.length <= 320) {
                            bestContainer = anc;
                            if (/authentication app|authenticator|third-party|sms or whatsapp|security key/i.test(txt)) {
                                matchedText = txt.toLowerCase();
                                break;
                            }
                        }
                        anc = anc.parentElement;
                    }
                    return { container: bestContainer, text: matchedText };
                }

                var radios = document.querySelectorAll('input[type="radio"]');
                var radioNeedsClick = null;
                var radioAlreadyChecked = false;
                for (var r = 0; r < radios.length; r++) {
                    var rad = radios[r];
                    var info = getRadioOptionInfo(rad);
                    if (/authentication app|authenticator|third-party/.test(info.text)) {
                        if (rad.checked || rad.getAttribute('aria-checked') === 'true') {
                            radioAlreadyChecked = true;
                        } else {
                            var clickEl = isVisible(rad) ? rad : (info.container && isVisible(info.container) ? info.container : null);
                            if (clickEl) radioNeedsClick = clickEl;
                        }
                        break;
                    }
                }

                if (!radioNeedsClick && !radioAlreadyChecked) {
                    var roleRadios = document.querySelectorAll('[role="radio"]');
                    for (var rr = 0; rr < roleRadios.length; rr++) {
                        var rEl = roleRadios[rr];
                        if (!isVisible(rEl)) continue;
                        var rrText = stripInvisible((rEl.innerText || rEl.getAttribute('aria-label') || '') + '').toLowerCase();
                        var rrInfo = rrText.length >= 8 ? { container: rEl, text: rrText } : getRadioOptionInfo(rEl);
                        if (/authentication app|authenticator|third-party/.test(rrInfo.text)) {
                            var innerInput = rEl.querySelector ? rEl.querySelector('input[type="radio"]') : null;
                            if (rEl.getAttribute('aria-checked') === 'true' || (innerInput && innerInput.checked)) {
                                radioAlreadyChecked = true;
                            } else {
                                radioNeedsClick = rrInfo.container || rEl;
                            }
                            break;
                        }
                    }
                }

                if (radioNeedsClick && window._rc2faAuthAppClicked !== href) {
                    window._rc2faAuthAppClicked = href;
                    var rrc = getRectCenter(radioNeedsClick);
                    bridge.requestNativeTwoFaTap('twofa_step', 'Selecting Authentication app...', rrc.x, rrc.y);
                    return;
                }

                if (!radioAlreadyChecked && window._rc2faAuthAppClicked !== href &&
                    /choose how to confirm|choose.*security method|choose a way|help protect your account|select.*method|add extra security/i.test(bodyLower)) {
                    var authOptionBtn = findButtonByRegex(/(use authentication app|authentication app|authenticator app|third-party app)/i, 280);
                    if (authOptionBtn) {
                        window._rc2faAuthAppClicked = href;
                        var aoc = getRectCenter(authOptionBtn);
                        bridge.requestNativeTwoFaTap('twofa_step', 'Opening Authentication app option...', aoc.x, aoc.y);
                        return;
                    }
                }

                // 6. Accounts Center account selection on accountscenter.facebook.com/password_and_security/two_factor
                if (lowerHref.indexOf('accountscenter') !== -1 &&
                    /choose an account|select an account|who is this for|two-factor authentication/i.test(bodyLower) &&
                    !/choose how to confirm|choose.*security method|help protect your account|enter.*code|scan.*qr|copy.*key|recovery codes|backup codes|two-factor authentication is on/i.test(bodyLower)) {
                    var accEls = getInteractiveElements();
                    var fbAccBtn = null;
                    var bestAccArea = 999999999;
                    for (var ai = 0; ai < accEls.length; ai++) {
                        var aEl = accEls[ai];
                        if (!isVisible(aEl) || !isEnabled(aEl) || !isNotObscured(aEl)) continue;
                        var aRect = aEl.getBoundingClientRect();
                        if (aRect.top < 60 || aRect.height < 36) continue;
                        var aTxt = stripInvisible((aEl.innerText || aEl.getAttribute('aria-label') || '') + '').trim();
                        if (!aTxt || aTxt.length > 180) continue;
                        if (/^(back|close|add accounts|add account|meta|learn more|help)$/i.test(aTxt) || /add account/i.test(aTxt)) continue;
                        if (/facebook/i.test(aTxt)) {
                            var aArea = aRect.width * aRect.height;
                            if (aArea < bestAccArea) {
                                bestAccArea = aArea;
                                fbAccBtn = aEl;
                            }
                        }
                    }
                    if (fbAccBtn) {
                        var fac = getRectCenter(fbAccBtn);
                        bridge.requestNativeTwoFaTap('twofa_step', 'Selecting Facebook account...', fac.x, fac.y);
                        return;
                    }
                }

                // 7. Intro / Enter code / Next / Continue / Get started / Turn on / Set up (or scroll down if button center is offscreen)
                var stepBtn = findButtonByRegex(/^(enter code|enter the code|get started|turn on|turn on two-factor authentication|set up|next|continue|confirm|next step|continue »)$/i, 60);
                if (stepBtn) {
                    var sr = stepBtn.getBoundingClientRect();
                    var sky = sr.top + sr.height * 0.5;
                    if ((sky < 6 || sky > vh - 6) && !window._rc2faStepScrolled) {
                        window._rc2faStepScrolled = true;
                        try { stepBtn.scrollIntoView({ behavior: 'auto', block: 'center' }); } catch (e) {}
                        return;
                    }
                    var sc = getRectCenter(stepBtn);
                    bridge.requestNativeTwoFaTap('twofa_step', 'Advancing 2FA setup...', sc.x, sc.y);
                    return;
                } else {
                    scrollSetupContainersDown();
                }
            } catch (e) {}
        })();
    """.trimIndent()
}
