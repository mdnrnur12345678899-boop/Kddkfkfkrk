package com.example.ui.components

import android.annotation.SuppressLint
import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.example.core.BrowserDevicePool
import com.example.core.BrowserDeviceProfile
import com.example.data.local.UserPrefs
import org.json.JSONArray
import org.json.JSONObject

private class HiddenLiveCheckBridge(
    private val webView: WebView,
    private val onResult: (liveUids: Set<String>, dieUids: Set<String>, statusText: String) -> Unit
) {
    @JavascriptInterface
    fun reportResults(liveJson: String, dieJson: String, statusText: String) {
        webView.post {
            val liveSet = parseUidArray(liveJson)
            val dieSet = parseUidArray(dieJson)
            onResult(liveSet, dieSet, statusText)
        }
    }

    private fun parseUidArray(json: String): Set<String> {
        return runCatching {
            val arr = JSONArray(json)
            buildSet {
                for (i in 0 until arr.length()) {
                    val v = arr.optString(i).trim()
                    if (v.isNotBlank()) add(v)
                }
            }
        }.getOrDefault(emptySet())
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun HiddenLiveCheckHost(
    targetUids: List<String>,
    isChecking: Boolean,
    deviceProfile: BrowserDeviceProfile = BrowserDevicePool.fallbackProfile(26),
    onResultUpdate: (liveUids: Set<String>, dieUids: Set<String>, statusText: String) -> Unit
) {
    if (!isChecking || targetUids.isEmpty()) return

    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    DisposableEffect(Unit) {
        onDispose {
            destroyWebViewSafely(webViewRef)
            webViewRef = null
        }
    }

    AndroidView(
        modifier = Modifier
            .size(1.dp)
            .alpha(0.01f),
        factory = { ctx ->
            FrameLayout(ctx).apply {
                isSoundEffectsEnabled = false
                layoutParams = FrameLayout.LayoutParams(1, 1)
                visibility = View.VISIBLE
                val wv = WebView(ctx).apply {
                    isSoundEffectsEnabled = false
                    isFocusable = false
                    isFocusableInTouchMode = false
                    if (runCatching { WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE) }.getOrDefault(false)) {
                        runCatching {
                            WebViewCompat.setProfile(this, "rc_live_checker")
                            val prof = WebViewCompat.getProfile(this)
                            prof.cookieManager.setAcceptCookie(true)
                            prof.cookieManager.setAcceptThirdPartyCookies(this, true)
                        }
                    }
                    layoutParams = FrameLayout.LayoutParams(1, 1)
                    visibility = View.VISIBLE
                    setLayerType(View.LAYER_TYPE_SOFTWARE, null)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_BOUND, false)
                    }
                    settings.apply {
                        javaScriptEnabled = true
                        domStorageEnabled = true
                        databaseEnabled = true
                        loadsImagesAutomatically = false
                        blockNetworkImage = true
                        mediaPlaybackRequiresUserGesture = true
                        cacheMode = WebSettings.LOAD_DEFAULT
                    }
                    applyDeviceProfileToWebView(this, deviceProfile)
                    addJavascriptInterface(
                        HiddenLiveCheckBridge(
                            webView = this,
                            onResult = onResultUpdate
                        ),
                        "RchubLiveBridge"
                    )
                    webChromeClient = object : WebChromeClient() {}
                    webViewClient = object : WebViewClient() {
                        @SuppressLint("NewApi")
                        override fun onRenderProcessGone(
                            view: WebView?,
                            detail: RenderProcessGoneDetail?
                        ): Boolean {
                            val crashed = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                                (detail?.didCrash() == true)
                            destroyWebViewSafely(view)
                            if (webViewRef === view) {
                                webViewRef = null
                            }
                            if (crashed) {
                                onResultUpdate(emptySet(), emptySet(), "Live check renderer restarted")
                            }
                            return true
                        }

                        override fun onPageFinished(view: WebView?, url: String?) {
                            if (isWebViewDestroyed(view)) return
                            val uidPayload = targetUids.joinToString("\n")
                            val quotedUids = JSONObject.quote(uidPayload)
                            val quotedTargetArr = JSONObject.quote(JSONArray(targetUids).toString())
                            val js = """
                                (function() {
                                    window._rchubTargetUidText = $quotedUids;
                                    window._rchubTargetList = JSON.parse($quotedTargetArr);
                                    if (window._rchubLiveMasterRunning) return;
                                    window._rchubLiveMasterRunning = true;

                                    var liveSet = {};
                                    var dieSet = {};
                                    var filled = false;
                                    var clicked = false;

                                    function extractUidsFromText(txt) {
                                        if (!txt) return [];
                                        var matches = String(txt).match(/\b\d{5,25}\b/g) || [];
                                        var out = [];
                                        var seen = {};
                                        for (var i = 0; i < matches.length; i++) {
                                            if (!seen[matches[i]]) {
                                                seen[matches[i]] = true;
                                                out.push(matches[i]);
                                            }
                                        }
                                        return out;
                                    }

                                    function reportCurrentState() {
                                        var liveArr = Object.keys(liveSet);
                                        var dieArr = Object.keys(dieSet);
                                        if (window.RchubLiveBridge) {
                                            window.RchubLiveBridge.reportResults(
                                                JSON.stringify(liveArr),
                                                JSON.stringify(dieArr),
                                                "LIVE: " + liveArr.length + "  •  DIE: " + dieArr.length
                                            );
                                        }
                                    }

                                    function runParallelGraphCheck(uids) {
                                        if (window._rchubGraphCheckDone) return;
                                        window._rchubGraphCheckDone = true;
                                        uids.forEach(function(rawUid) {
                                            var cleanUid = String(rawUid).trim().split('|')[0].trim();
                                            if (!cleanUid) return;
                                            var testUrl = "https://graph.facebook.com/" + cleanUid + "/picture?type=normal";
                                            fetch(testUrl, { method: 'GET', mode: 'cors' })
                                                .then(function(res) {
                                                    var isLive = res.ok && /100x100/.test(res.url);
                                                    if (isLive) {
                                                        liveSet[cleanUid] = true;
                                                        delete dieSet[cleanUid];
                                                    } else {
                                                        if (!liveSet[cleanUid]) dieSet[cleanUid] = true;
                                                    }
                                                    reportCurrentState();
                                                })
                                                .catch(function(err) {
                                                    // Network error or bad request indicates dead UID
                                                    if (!liveSet[cleanUid]) {
                                                        dieSet[cleanUid] = true;
                                                        reportCurrentState();
                                                    }
                                                });
                                        });
                                    }

                                    // Launch instant graph verification right away
                                    runParallelGraphCheck(window._rchubTargetList);

                                    function setInputFieldValue(el, val) {
                                        if (!el) return;
                                        try { el.dispatchEvent(new FocusEvent('focus', { bubbles: true })); } catch (e) {}
                                        var setter = Object.getOwnPropertyDescriptor(window.HTMLTextAreaElement.prototype, 'value')?.set ||
                                                     Object.getOwnPropertyDescriptor(window.HTMLInputElement.prototype, 'value')?.set;
                                        if (setter) {
                                            setter.call(el, val);
                                        } else {
                                            el.value = val;
                                        }
                                        el.dispatchEvent(new Event('input', { bubbles: true }));
                                        el.dispatchEvent(new Event('change', { bubbles: true }));
                                        el.dispatchEvent(new KeyboardEvent('keyup', { bubbles: true }));

                                        // Also try updating Vue component state directly
                                        try {
                                            if (el.__vueParentComponent && el.__vueParentComponent.ctx) {
                                                var ctx = el.__vueParentComponent.ctx;
                                                if (ctx.clone) ctx.clone.list_clone_string = val;
                                                ctx.list_clone_string = val;
                                            }
                                        } catch(e) {}
                                    }

                                    function forceClick(el) {
                                        if (!el) return;
                                        try { el.dispatchEvent(new FocusEvent('focus', { bubbles: true })); } catch (e) {}
                                        try { el.dispatchEvent(new PointerEvent('pointerdown', { bubbles: true, cancelable: true, view: window })); } catch(e){}
                                        try { el.dispatchEvent(new MouseEvent('mousedown', { bubbles: true, cancelable: true, view: window })); } catch(e){}
                                        try { el.dispatchEvent(new PointerEvent('pointerup', { bubbles: true, cancelable: true, view: window })); } catch(e){}
                                        try { el.dispatchEvent(new MouseEvent('mouseup', { bubbles: true, cancelable: true, view: window })); } catch(e){}
                                        try { el.dispatchEvent(new MouseEvent('click', { bubbles: true, cancelable: true, view: window })); } catch(e){}
                                        try { el.click(); } catch(e){}
                                        try {
                                            if (window.jQuery && window.jQuery(el).length) {
                                                window.jQuery(el).trigger('click');
                                            }
                                        } catch(e){}
                                    }

                                    function findCloneInput() {
                                        var el = document.querySelector('#list_clone') ||
                                                 document.querySelector('textarea[name="list_clone"]') ||
                                                 document.querySelector('textarea.form-textarea');
                                        if (el) return el;
                                        var areas = document.querySelectorAll('textarea');
                                        return areas.length > 0 ? areas[0] : null;
                                    }

                                    function findCheckLiveButton() {
                                        var direct = document.querySelector('button.btn-checked:not(.btn-filter)') ||
                                                     document.querySelector('button[ref="btnCheck"]');
                                        if (direct) return direct;
                                        var btns = document.querySelectorAll('button, a, input[type="button"], input[type="submit"]');
                                        for (var i = 0; i < btns.length; i++) {
                                            var txt = (btns[i].innerText || btns[i].textContent || btns[i].value || '').trim().toLowerCase();
                                            if (txt === 'check live' || txt.indexOf('check live') !== -1) {
                                                return btns[i];
                                            }
                                        }
                                        return null;
                                    }

                                    var ticks = 0;
                                    var timer = setInterval(function() {
                                        ticks++;

                                        var inp = findCloneInput();
                                        if (inp && window._rchubTargetUidText) {
                                            if ((inp.value || '').trim() !== window._rchubTargetUidText.trim()) {
                                                setInputFieldValue(inp, window._rchubTargetUidText);
                                            }
                                            if ((inp.value || '').trim() === window._rchubTargetUidText.trim()) {
                                                filled = true;
                                            }
                                        }

                                        if (filled && (!clicked || ticks % 4 === 0)) {
                                            var btn = findCheckLiveButton();
                                            if (btn) {
                                                clicked = true;
                                                forceClick(btn);
                                                // Also directly invoke Vue method if mounted
                                                try {
                                                    var p = (inp && inp.__vueParentComponent && inp.__vueParentComponent.ctx) ||
                                                            (btn && btn.__vueParentComponent && btn.__vueParentComponent.ctx);
                                                    if (p && typeof p.check_live === 'function') {
                                                        p.check_live({ target: btn });
                                                    }
                                                } catch(e) {}
                                            }
                                        }

                                        // Read results from dongvanfb result boxes
                                        var liveArea = document.querySelector('#clone_live') || document.querySelector('textarea[name="clone_live"]');
                                        var dieArea = document.querySelector('#clone_die') || document.querySelector('textarea[name="clone_die"]');
                                        if (liveArea) {
                                            extractUidsFromText(liveArea.value || liveArea.innerText || '').forEach(function(u) {
                                                liveSet[u] = true;
                                                delete dieSet[u];
                                            });
                                        }
                                        if (dieArea) {
                                            extractUidsFromText(dieArea.value || dieArea.innerText || '').forEach(function(u) {
                                                if (!liveSet[u]) dieSet[u] = true;
                                            });
                                        }

                                        reportCurrentState();

                                        var allTargetDone = window._rchubTargetList.length > 0 &&
                                                            window._rchubTargetList.every(function(u) { return liveSet[u] || dieSet[u]; });
                                        if (allTargetDone || ticks > 35) {
                                            reportCurrentState();
                                            clearInterval(timer);
                                        }
                                    }, 400);
                                })();
                            """.trimIndent()
                            view?.evaluateJavascript(js, null)
                        }
                    }
                    loadUrl(UserPrefs.TARGET_LIVE_CHECK_URL)
                }
                webViewRef = wv
                addView(wv, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            }
        }
    )
}
