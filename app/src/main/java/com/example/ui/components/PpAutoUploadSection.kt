package com.example.ui.components

import android.graphics.BitmapFactory
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.Face3
import androidx.compose.material.icons.filled.Landscape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import com.example.core.PpCategory
import com.example.core.PreparedPpPhoto

internal enum class AutoPpPhase {
    LOADING_PHOTO,
    SELECTING_ON_PROFILE,
    UPLOADING_PHOTO,
    DONE,
    ERROR
}

internal data class AutoPpUploadState(
    val category: PpCategory,
    val photo: PreparedPpPhoto? = null,
    val phase: AutoPpPhase = AutoPpPhase.LOADING_PHOTO,
    val statusText: String = "",
    val startedAtMs: Long = System.currentTimeMillis(),
    val fileInjectedAtMs: Long = 0L,
    val saveClickedAtMs: Long = 0L,
    val profileTriggerAttempts: Int = 0,
    val menuOptionClicked: Boolean = false,
    val submissionCount: Int = 0
)

@Composable
internal fun PpAutoCategoryBar(
    uploadState: AutoPpUploadState?,
    onSelectCategory: (PpCategory) -> Unit
) {
    val isBusy = uploadState != null && (
        uploadState.phase == AutoPpPhase.LOADING_PHOTO ||
            uploadState.phase == AutoPpPhase.SELECTING_ON_PROFILE ||
            uploadState.phase == AutoPpPhase.UPLOADING_PHOTO
        )

    var showCategoryPopup by remember { mutableStateOf(false) }

    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Auto Upload PP (1,000 Photos / Category)",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Button(
                    onClick = { showCategoryPopup = true },
                    enabled = !isBusy,
                    shape = RoundedCornerShape(8.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = Color.White
                    ),
                    modifier = Modifier.testTag("open_pp_category_popup")
                ) {
                    Text("Select PP Category", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                }
            }

            if (showCategoryPopup) {
                Popup(
                    alignment = Alignment.Center,
                    onDismissRequest = { showCategoryPopup = false }
                ) {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth(0.85f)
                            .padding(16.dp),
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surface,
                        tonalElevation = 8.dp,
                        border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = "Choose Profile Picture Category",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                PpCategoryButton(
                                    category = PpCategory.MALE,
                                    icon = Icons.Filled.Face,
                                    accentColor = Color(0xFF2563EB),
                                    isSelected = uploadState?.category == PpCategory.MALE,
                                    enabled = true,
                                    testTag = "popup_pp_male",
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        showCategoryPopup = false
                                        onSelectCategory(PpCategory.MALE)
                                    }
                                )
                                PpCategoryButton(
                                    category = PpCategory.FEMALE,
                                    icon = Icons.Filled.Face3,
                                    accentColor = Color(0xFFDB2777),
                                    isSelected = uploadState?.category == PpCategory.FEMALE,
                                    enabled = true,
                                    testTag = "popup_pp_female",
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        showCategoryPopup = false
                                        onSelectCategory(PpCategory.FEMALE)
                                    }
                                )
                                PpCategoryButton(
                                    category = PpCategory.NATURE,
                                    icon = Icons.Filled.Landscape,
                                    accentColor = Color(0xFF059669),
                                    isSelected = uploadState?.category == PpCategory.NATURE,
                                    enabled = true,
                                    testTag = "popup_pp_nature",
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        showCategoryPopup = false
                                        onSelectCategory(PpCategory.NATURE)
                                    }
                                )
                            }
                        }
                    }
                }
            }

            if (uploadState != null) {
                PpAutoUploadStatusStrip(uploadState = uploadState)
            }
        }
    }
}

@Composable
private fun PpCategoryButton(
    category: PpCategory,
    icon: ImageVector,
    accentColor: Color,
    isSelected: Boolean,
    enabled: Boolean,
    testTag: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(10.dp),
        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 9.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = if (isSelected) accentColor else accentColor.copy(alpha = 0.88f),
            contentColor = Color.White,
            disabledContainerColor = accentColor.copy(alpha = if (isSelected) 0.72f else 0.40f),
            disabledContentColor = Color.White.copy(alpha = 0.9f)
        ),
        modifier = modifier.testTag(testTag)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = category.label,
            modifier = Modifier.size(15.dp)
        )
        Spacer(modifier = Modifier.width(3.dp))
        Text(
            text = category.label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun PpAutoUploadStatusStrip(uploadState: AutoPpUploadState) {
    val previewBitmap = remember(uploadState.photo?.file?.absolutePath) {
        uploadState.photo?.file?.let { file ->
            runCatching { BitmapFactory.decodeFile(file.absolutePath)?.asImageBitmap() }.getOrNull()
        }
    }

    val containerColor = when (uploadState.phase) {
        AutoPpPhase.DONE -> Color(0xFF10B981).copy(alpha = 0.14f)
        AutoPpPhase.ERROR -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f)
        else -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
    }

    Surface(
        color = containerColor,
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (previewBitmap != null) {
                Image(
                    bitmap = previewBitmap,
                    contentDescription = "${uploadState.category.label} preview",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(MaterialTheme.colorScheme.surface)
                )
            } else {
                Box(
                    modifier = Modifier.size(34.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.5.dp
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(1.dp)
            ) {
                val photoInfo = uploadState.photo
                Text(
                    text = if (photoInfo != null) {
                        "${uploadState.category.label} #${photoInfo.slotNumber}/${photoInfo.totalPoolSize} • ${photoInfo.sourceLabel}"
                    } else {
                        "Preparing ${uploadState.category.label} photo..."
                    },
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = uploadState.statusText,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            when (uploadState.phase) {
                AutoPpPhase.DONE -> Icon(
                    imageVector = Icons.Filled.CheckCircle,
                    contentDescription = "Uploaded",
                    tint = Color(0xFF059669),
                    modifier = Modifier.size(20.dp)
                )
                AutoPpPhase.ERROR -> Icon(
                    imageVector = Icons.Filled.ErrorOutline,
                    contentDescription = "Upload Error",
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(20.dp)
                )
                else -> CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp
                )
            }
        }
    }
}

internal fun buildPpAutoUploadJs(
    photo: PreparedPpPhoto,
    state: AutoPpUploadState,
    nowMs: Long
): String {
    val slotKey = "${photo.category.name}_${photo.slotNumber}"
    val escapedBase64 = photo.base64Jpeg
        .replace("\\", "\\\\")
        .replace("'", "\\'")
        .replace("\n", "")
        .replace("\r", "")
    val elapsedSinceFile = if (state.fileInjectedAtMs > 0L) (nowMs - state.fileInjectedAtMs) else -1L
    val elapsedSinceSave = if (state.saveClickedAtMs > 0L) (nowMs - state.saveClickedAtMs) else -1L
    val hasFile = state.fileInjectedAtMs > 0L
    val menuClicked = state.menuOptionClicked
    val attempts = state.profileTriggerAttempts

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

                if (lowerHref.indexOf('/checkpoint/block') !== -1 || lowerHref.indexOf('/checkpoint/disabled') !== -1) {
                    bridge.reportPpStage('checkpoint_error', 'please menual pp and 2fa this account has problem 🥲');
                    return;
                }

                var isMbasic = lowerHref.indexOf('mbasic.facebook.com') !== -1;
                var isMbasicPpPage = isMbasic && (
                    lowerHref.indexOf('profile_picture') !== -1 ||
                    lowerHref.indexOf('pic_upload') !== -1 ||
                    lowerHref.indexOf('edit_profile_picture') !== -1
                );

                if (!isMbasic) {
                    if (!window._rcPpStartTime) window._rcPpStartTime = Date.now();
                    if (Date.now() - window._rcPpStartTime > 4500 && !window._rcMbasicRedirected) {
                        window._rcMbasicRedirected = true;
                        window.location.href = 'https://mbasic.facebook.com/profile_picture';
                        return;
                    }
                }

                var bodyTextFull = ((document.body && document.body.innerText) || '');
                if (/enter the confirmation code|confirm your account|sent via sms|we sent you a code|confirmation code|কোড নিশ্চিত করুন|নিশ্চিতকরণ কোড/i.test(bodyTextFull)) {
                    if (/whatsapp|হোয়াটসঅ্যাপ|limit|লিমিট|unavailable|not available/i.test(bodyTextFull)) {
                        bridge.reportPpStage('pp_not_available', 'this account 2fa not available');
                        return;
                    }
                    bridge.reportPpStage('pp_problem', 'please menual pp and 2fa this account has problem 🥲');
                    return;
                }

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

                function getRectCenter(el) {
                    var r = el.getBoundingClientRect();
                    return {
                        x: (r.left + r.width * 0.5) / vw,
                        y: (r.top + r.height * 0.5) / vh,
                        rect: r
                    };
                }

                function getElLabel(el) {
                    return (
                        (el.getAttribute && (el.getAttribute('aria-label') || el.getAttribute('alt') || el.getAttribute('title'))) || ''
                    ) + ' ' + ((el.innerText || el.value || '') + '');
                }

                function getInteractiveElements() {
                    return document.querySelectorAll('button, input[type="submit"], a, [role="button"], [role="menuitem"], [role="link"], [tabindex="0"], [aria-label]');
                }

                function makeDataTransfer() {
                    var b64 = '$escapedBase64';
                    var bin = atob(b64);
                    var len = bin.length;
                    var bytes = new Uint8Array(len);
                    for (var i = 0; i < len; i++) bytes[i] = bin.charCodeAt(i);
                    var file = new File([bytes], 'profile_pic.jpg', { type: 'image/jpeg' });
                    var dt = new DataTransfer();
                    dt.items.add(file);
                    return dt;
                }

                // 0. If mbasic redirected back to profile after submitting, mark done
                if (${if (hasFile) "true" else "false"} && isMbasic && !isMbasicPpPage && lowerHref.indexOf('profile.php') !== -1) {
                    bridge.reportPpStage('upload_done', 'Profile Uploaded');
                    return;
                }

                // 1. After photo is selected, look for Save / Use / Done / Set as profile picture button
                if (${if (hasFile) "true" else "false"}) {
                    var bodyLower = ((document.body && document.body.innerText) || '').toLowerCase();

                    if (${elapsedSinceSave} >= 1500 && /(add a cover photo|where do you live|current city|hometown|add.*bio|you're all set|view profile)/i.test(bodyLower)) {
                        bridge.reportPpStage('upload_done', 'Profile Uploaded');
                        return;
                    }

                    var saveRegex = /^(save|save changes|use|use photo|use this photo|set as profile picture|make profile picture|done|post|update|upload|confirm|apply|next|continue|সংরক্ষণ|সংরক্ষণ করুন|সেভ করুন|আপলোড)$/i;
                    var candidates = getInteractiveElements();
                    var saveTarget = null;
                    for (var i = 0; i < candidates.length; i++) {
                        var el = candidates[i];
                        if (!isVisible(el)) continue;
                        var txt = ((el.innerText || el.value || el.getAttribute('aria-label') || '') + '').trim();
                        if (!txt || txt.length > 40) continue;
                        if (/cancel|discard|close|back|saved|skip|get started/i.test(txt)) continue;
                        if (saveRegex.test(txt)) {
                            saveTarget = el;
                            break;
                        }
                    }
                    if (saveTarget) {
                        var sc = getRectCenter(saveTarget);
                        bridge.requestNativeTap('save_clicked', 'Saving profile picture...', sc.x, sc.y);
                        return;
                    }

                    var stillUploading = /uploading|saving|processing|please wait/.test(bodyLower);
                    var hasVisibleInput = false;
                    var fileInputsNow = document.querySelectorAll('input[type="file"]');
                    for (var fi = 0; fi < fileInputsNow.length; fi++) {
                        if (isVisible(fileInputsNow[fi])) { hasVisibleInput = true; break; }
                    }
                    if (!stillUploading && !hasVisibleInput) {
                        if (${elapsedSinceSave} >= 2500 || (${elapsedSinceSave} < 0 && ${elapsedSinceFile} >= 6000)) {
                            bridge.reportPpStage('upload_done', 'Profile Uploaded');
                            return;
                        }
                    }
                }

                // 2. If on mbasic upload page OR menu already opened a file input, attach file via DataTransfer
                if (isMbasic || ${if (menuClicked) "true" else "false"}) {
                    var fileInputs = document.querySelectorAll('input[type="file"]');
                    for (var fIdx = 0; fIdx < fileInputs.length; fIdx++) {
                        var input = fileInputs[fIdx];
                        if (!${if (hasFile) "true" else "false"} && input.dataset.rcSlot !== '$slotKey') {
                            var dt = makeDataTransfer();
                            input.files = dt.files;
                            input.dataset.rcSlot = '$slotKey';
                            input.dispatchEvent(new Event('input', { bubbles: true }));
                            input.dispatchEvent(new Event('change', { bubbles: true }));
                            bridge.reportPpStage('file_injected', 'Photo attached — checking Save step...');
                            var form = input.form || input.closest('form');
                            if (form && isMbasic) {
                                var sub = form.querySelector('input[type="submit"], button[type="submit"]');
                                if (sub && isVisible(sub)) {
                                    var fc = getRectCenter(sub);
                                    bridge.requestNativeTap('save_clicked', 'Submitting photo...', fc.x, fc.y);
                                } else {
                                    setTimeout(function() { try { form.submit(); } catch (e) {} }, 300);
                                    bridge.requestNativeTap('save_clicked', 'Submitting photo...');
                                }
                            }
                            return;
                        }
                    }
                }

                // 3. Look for Profile Picture sheet/menu/wizard upload option (NEVER cover/story/avatar)
                var menuRegex = /(select profile picture|choose profile picture|choose new profile picture|upload.*photo|upload.*picture|add profile picture|add a profile picture|add picture|add photo|choose from library|choose from gallery|choose photo|select photo|take or select photo|change profile picture|new profile picture|প্রোফাইল ছবি|ছবি আপলোড)/i;
                var menuReject = /(view profile|see profile|guard|create avatar|add frame|cover|story|skip)/i;
                var allEls = getInteractiveElements();
                var bestMenuEl = null;
                var bestMenuArea = 999999999;

                for (var m = 0; m < allEls.length; m++) {
                    var mel = allEls[m];
                    if (!isVisible(mel)) continue;
                    var mText = getElLabel(mel).trim();
                    if (!mText || mText.length > 70) continue;
                    if (menuReject.test(mText)) continue;
                    if (menuRegex.test(mText)) {
                        var mr = mel.getBoundingClientRect();
                        var area = mr.width * mr.height;
                        if (area < bestMenuArea && area > 350) {
                            bestMenuArea = area;
                            bestMenuEl = mel;
                        }
                    }
                }
                if (bestMenuEl) {
                    var mc = getRectCenter(bestMenuEl);
                    bridge.requestNativeTap('menu_option_clicked', 'Selecting upload photo option...', mc.x, mc.y);
                    return;
                }

                // 3.5 Handle Facebook "Set up your profile" / "Keep setting up your profile" prompt by tapping the top-left X (Close) button
                var bodyTxt = ((document.body && document.body.innerText) || '');
                if (/keep setting up your profile|set up your profile|add a cover photo|where do you live|current city|hometown|workplace|add.*bio/i.test(bodyTxt)) {
                    // If a confirmation dialog asks to discard/leave/skip, confirm it
                    for (var d = 0; d < allEls.length; d++) {
                        var del = allEls[d];
                        if (!isVisible(del)) continue;
                        var dt = ((del.innerText || del.value || del.getAttribute('aria-label') || '') + '').trim();
                        if (/^(discard|leave|leave page|exit|skip|not now|yes)$/i.test(dt)) {
                            var dc = getRectCenter(del);
                            bridge.requestNativeTap('wizard_step_clicked', 'Dismissing profile setup...', dc.x, dc.y);
                            return;
                        }
                    }

                    // Look for explicit Close / X button first
                    var closeBtn = null;
                    var bestCloseScore = 999999;
                    var closeCandidates = document.querySelectorAll('button, a, [role="button"], [tabindex="0"], [aria-label], [title]');
                    for (var c = 0; c < closeCandidates.length; c++) {
                        var cel = closeCandidates[c];
                        if (!isVisible(cel)) continue;
                        var cr = cel.getBoundingClientRect();
                        if (cr.top > 180 || cr.width > 120 || cr.height > 120) continue;
                        var cLabel = ((cel.getAttribute('aria-label') || cel.getAttribute('title') || cel.innerText || cel.value || '') + '').trim();
                        if (/view|menu|search|refresh|reload|help/i.test(cLabel)) continue;
                        if (/^(close|dismiss|cancel|x|✕|✖|×)$/i.test(cLabel) || /close|dismiss/i.test(cLabel)) {
                            var score = cr.left + cr.top;
                            if (score < bestCloseScore) {
                                bestCloseScore = score;
                                closeBtn = cel;
                            }
                        }
                    }

                    // Fallback: top-left icon button (X) next to "Set up your profile" header
                    if (!closeBtn) {
                        var topLeftScore = 999999;
                        for (var tl = 0; tl < closeCandidates.length; tl++) {
                            var tlel = closeCandidates[tl];
                            if (!isVisible(tlel)) continue;
                            var tlr = tlel.getBoundingClientRect();
                            if (tlr.top < 0 || tlr.top > 160 || tlr.left > vw * 0.25) continue;
                            if (tlr.width < 16 || tlr.width > 96 || tlr.height < 16 || tlr.height > 96) continue;
                            var tTxt = ((tlel.innerText || tlel.getAttribute('aria-label') || '') + '').trim();
                            if (tTxt.length > 12) continue;
                            if (tlel.querySelector('svg, i, path, img') || /^[x✕✖×]?$/i.test(tTxt)) {
                                var tlScore = tlr.left + tlr.top;
                                if (tlScore < topLeftScore) {
                                    topLeftScore = tlScore;
                                    closeBtn = tlel;
                                }
                            }
                        }
                    }

                    if (closeBtn) {
                        var xc = getRectCenter(closeBtn);
                        bridge.requestNativeTap('wizard_step_clicked', 'Closing profile setup prompt...', xc.x, xc.y);
                        return;
                    }
                }

                // Edit Profile page: "Profile picture" row with nearby "Add" or "Edit" button
                if (/edit profile/i.test(bodyTxt) && /profile picture/i.test(bodyTxt)) {
                    var headings = document.querySelectorAll('h1, h2, h3, span, div');
                    var ppHeadingRect = null;
                    for (var h = 0; h < headings.length; h++) {
                        var hel = headings[h];
                        if (!isVisible(hel)) continue;
                        var ht = (hel.innerText || '').trim();
                        if (/^profile picture$/i.test(ht)) {
                            ppHeadingRect = hel.getBoundingClientRect();
                            break;
                        }
                    }
                    if (ppHeadingRect) {
                        var rowBtn = null;
                        var bestDist = 95;
                        for (var b = 0; b < allEls.length; b++) {
                            var bel = allEls[b];
                            if (!isVisible(bel)) continue;
                            var bt = ((bel.innerText || bel.getAttribute('aria-label') || '') + '').trim();
                            if (/^(add|edit|change)$/i.test(bt)) {
                                var br = bel.getBoundingClientRect();
                                var dy = Math.abs(br.top - ppHeadingRect.top);
                                if (dy < bestDist) {
                                    bestDist = dy;
                                    rowBtn = bel;
                                }
                            }
                        }
                        if (rowBtn) {
                            var rbc = getRectCenter(rowBtn);
                            bridge.requestNativeTap('menu_option_clicked', 'Opening Profile Picture editor...', rbc.x, rbc.y);
                            return;
                        }
                    }
                }

                // 4. On main m.facebook.com/profile.php: tap the exact Profile Picture camera badge or avatar circle
                var profileTrigger = null;
                var ppLabelRegex = /(profile\s*pic|profile\s*photo|change\s*profile|add\s*profile|edit\s*profile\s*pic|your\s*profile|প্রোফাইল)/i;
                var ppLabelReject = /(cover|story|edit profile|guard|view|menu|search|back)/i;
                for (var p = 0; p < allEls.length; p++) {
                    var pel = allEls[p];
                    if (!isVisible(pel)) continue;
                    var plabel = getElLabel(pel).trim();
                    if (!plabel || plabel.length > 65) continue;
                    if (ppLabelReject.test(plabel)) continue;
                    if (ppLabelRegex.test(plabel)) {
                        var pr = pel.getBoundingClientRect();
                        var pcx = pr.left + pr.width * 0.5;
                        if (pr.top >= 40 && pr.bottom <= vh * 0.80 && pcx >= vw * 0.20 && pcx <= vw * 0.78) {
                            profileTrigger = pel;
                            break;
                        }
                    }
                }

                if (!profileTrigger) {
                    var headerBottomY = vh * 0.78;
                    var editProfileBtn = null;
                    for (var e = 0; e < allEls.length; e++) {
                        var eel = allEls[e];
                        if (!isVisible(eel)) continue;
                        var et = ((eel.innerText || eel.getAttribute('aria-label') || '') + '').trim();
                        if (/^edit profile$/i.test(et)) {
                            editProfileBtn = eel;
                            headerBottomY = eel.getBoundingClientRect().top;
                            break;
                        }
                    }

                    var cameraBadge = null;
                    var avatarCircle = null;
                    var scanList = document.querySelectorAll('[role="button"], button, a, [tabindex="0"], [aria-label]');
                    for (var s = 0; s < scanList.length; s++) {
                        var sel = scanList[s];
                        if (!isVisible(sel)) continue;
                        var sr = sel.getBoundingClientRect();
                        if (sr.top < 46 || sr.bottom > headerBottomY + 8) continue;
                        var scx = sr.left + sr.width * 0.5;
                        var slabel = getElLabel(sel);
                        if (/cover/i.test(slabel)) continue;

                        if (sr.width >= 24 && sr.width <= 68 && sr.height >= 24 && sr.height <= 68 &&
                            Math.abs(sr.width - sr.height) <= 18 && scx >= vw * 0.46 && scx <= vw * 0.74) {
                            if (sel.querySelector('svg, img, i') || (sel.getAttribute && sel.getAttribute('aria-label'))) {
                                cameraBadge = sel;
                            }
                        }

                        if (sr.width >= 84 && sr.width <= 240 && sr.height >= 84 && sr.height <= 240 &&
                            Math.abs(sr.width - sr.height) <= 28 && scx >= vw * 0.35 && scx <= vw * 0.65) {
                            avatarCircle = sel;
                        }
                    }

                    if (${attempts} === 0 && cameraBadge) {
                        profileTrigger = cameraBadge;
                    } else if (${attempts} === 1 && avatarCircle) {
                        profileTrigger = avatarCircle;
                    } else if (${attempts} >= 2 && editProfileBtn) {
                        profileTrigger = editProfileBtn;
                    } else {
                        profileTrigger = cameraBadge || avatarCircle || editProfileBtn;
                    }
                }

                if (profileTrigger) {
                    var ptc = getRectCenter(profileTrigger);
                    bridge.requestNativeTap('profile_trigger_clicked', 'Opening profile picture options...', ptc.x, ptc.y);
                }
            } catch (e) {}
        })();
    """.trimIndent()
}
