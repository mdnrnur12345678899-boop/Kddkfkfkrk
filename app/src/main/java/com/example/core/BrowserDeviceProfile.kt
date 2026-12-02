package com.example.core

import java.security.SecureRandom

data class BrowserDeviceProfile(
    val id: String,
    val displayName: String,
    val brand: String,
    val model: String,
    val androidVersion: String,
    val buildId: String,
    val chromeMajor: String,
    val chromeFullVersion: String,
    val screenWidth: Int,
    val screenHeight: Int,
    val devicePixelRatio: Double,
    val hardwareConcurrency: Int,
    val deviceMemory: Int,
    val maxTouchPoints: Int,
    val platform: String,
    val webglVendor: String,
    val webglRenderer: String,
    val fingerprintSeed: Int = 10001
) {
    val userAgent: String
        get() = "Mozilla/5.0 (Linux; Android $androidVersion; $model Build/$buildId; wv) " +
            "AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/$chromeFullVersion Mobile Safari/537.36"
}

object BrowserDevicePool {

    private val secureRandom = SecureRandom()

    private val templates: List<BrowserDeviceProfile> = listOf(
        BrowserDeviceProfile(
            id = "samsung_s23_ultra",
            displayName = "Samsung S23 Ultra",
            brand = "samsung",
            model = "SM-S918B",
            androidVersion = "14",
            buildId = "UP1A.231005.007",
            chromeMajor = "131",
            chromeFullVersion = "131.0.6778.200",
            screenWidth = 412,
            screenHeight = 915,
            devicePixelRatio = 3.5,
            hardwareConcurrency = 8,
            deviceMemory = 12,
            maxTouchPoints = 10,
            platform = "Linux aarch64",
            webglVendor = "Qualcomm",
            webglRenderer = "Adreno (TM) 740"
        ),
        BrowserDeviceProfile(
            id = "samsung_a54",
            displayName = "Samsung A54 5G",
            brand = "samsung",
            model = "SM-A546E",
            androidVersion = "14",
            buildId = "UP1A.231005.007",
            chromeMajor = "130",
            chromeFullVersion = "130.0.6723.107",
            screenWidth = 384,
            screenHeight = 854,
            devicePixelRatio = 2.8125,
            hardwareConcurrency = 8,
            deviceMemory = 8,
            maxTouchPoints = 10,
            platform = "Linux armv8l",
            webglVendor = "ARM",
            webglRenderer = "Mali-G68 MP5"
        ),
        BrowserDeviceProfile(
            id = "samsung_m34",
            displayName = "Samsung M34 5G",
            brand = "samsung",
            model = "SM-M346B",
            androidVersion = "13",
            buildId = "TP1A.220624.014",
            chromeMajor = "129",
            chromeFullVersion = "129.0.6668.100",
            screenWidth = 360,
            screenHeight = 800,
            devicePixelRatio = 3.0,
            hardwareConcurrency = 8,
            deviceMemory = 6,
            maxTouchPoints = 5,
            platform = "Linux armv8l",
            webglVendor = "ARM",
            webglRenderer = "Mali-G68 MC4"
        ),
        BrowserDeviceProfile(
            id = "samsung_s24",
            displayName = "Samsung S24",
            brand = "samsung",
            model = "SM-S921B",
            androidVersion = "15",
            buildId = "AP3A.240905.015.A2",
            chromeMajor = "133",
            chromeFullVersion = "133.0.6943.49",
            screenWidth = 360,
            screenHeight = 780,
            devicePixelRatio = 3.0,
            hardwareConcurrency = 8,
            deviceMemory = 8,
            maxTouchPoints = 10,
            platform = "Linux aarch64",
            webglVendor = "ARM",
            webglRenderer = "Xclipse 940"
        ),
        BrowserDeviceProfile(
            id = "pixel_8_pro",
            displayName = "Pixel 8 Pro",
            brand = "google",
            model = "Pixel 8 Pro",
            androidVersion = "15",
            buildId = "AP4A.241205.013",
            chromeMajor = "132",
            chromeFullVersion = "132.0.6834.163",
            screenWidth = 448,
            screenHeight = 998,
            devicePixelRatio = 3.0,
            hardwareConcurrency = 8,
            deviceMemory = 12,
            maxTouchPoints = 10,
            platform = "Linux aarch64",
            webglVendor = "ARM",
            webglRenderer = "Mali-G715 Immortalis MC10"
        ),
        BrowserDeviceProfile(
            id = "pixel_7a",
            displayName = "Pixel 7a",
            brand = "google",
            model = "Pixel 7a",
            androidVersion = "14",
            buildId = "AP2A.240805.005",
            chromeMajor = "131",
            chromeFullVersion = "131.0.6778.135",
            screenWidth = 412,
            screenHeight = 915,
            devicePixelRatio = 2.625,
            hardwareConcurrency = 8,
            deviceMemory = 8,
            maxTouchPoints = 10,
            platform = "Linux aarch64",
            webglVendor = "ARM",
            webglRenderer = "Mali-G710 MC10"
        ),
        BrowserDeviceProfile(
            id = "redmi_note_13_pro",
            displayName = "Redmi Note 13 Pro",
            brand = "Redmi",
            model = "2312DRA50G",
            androidVersion = "14",
            buildId = "UKQ1.231003.002",
            chromeMajor = "130",
            chromeFullVersion = "130.0.6723.86",
            screenWidth = 393,
            screenHeight = 873,
            devicePixelRatio = 2.75,
            hardwareConcurrency = 8,
            deviceMemory = 8,
            maxTouchPoints = 10,
            platform = "Linux armv8l",
            webglVendor = "Qualcomm",
            webglRenderer = "Adreno (TM) 710"
        ),
        BrowserDeviceProfile(
            id = "redmi_note_12",
            displayName = "Redmi Note 12",
            brand = "Redmi",
            model = "23021RAA2Y",
            androidVersion = "13",
            buildId = "TKQ1.221114.001",
            chromeMajor = "128",
            chromeFullVersion = "128.0.6613.146",
            screenWidth = 393,
            screenHeight = 873,
            devicePixelRatio = 2.75,
            hardwareConcurrency = 8,
            deviceMemory = 6,
            maxTouchPoints = 10,
            platform = "Linux armv8l",
            webglVendor = "Qualcomm",
            webglRenderer = "Adreno (TM) 610"
        ),
        BrowserDeviceProfile(
            id = "poco_x6_pro",
            displayName = "POCO X6 Pro",
            brand = "POCO",
            model = "2311DRK48G",
            androidVersion = "14",
            buildId = "UP1A.230905.011",
            chromeMajor = "131",
            chromeFullVersion = "131.0.6778.104",
            screenWidth = 407,
            screenHeight = 904,
            devicePixelRatio = 3.0,
            hardwareConcurrency = 8,
            deviceMemory = 12,
            maxTouchPoints = 10,
            platform = "Linux aarch64",
            webglVendor = "ARM",
            webglRenderer = "Mali-G615 MC6"
        ),
        BrowserDeviceProfile(
            id = "poco_m5",
            displayName = "POCO M5",
            brand = "POCO",
            model = "22071219CG",
            androidVersion = "13",
            buildId = "TP1A.220624.014",
            chromeMajor = "127",
            chromeFullVersion = "127.0.6533.103",
            screenWidth = 393,
            screenHeight = 876,
            devicePixelRatio = 2.75,
            hardwareConcurrency = 8,
            deviceMemory = 4,
            maxTouchPoints = 5,
            platform = "Linux armv8l",
            webglVendor = "ARM",
            webglRenderer = "Mali-G57 MC2"
        ),
        BrowserDeviceProfile(
            id = "xiaomi_14",
            displayName = "Xiaomi 14",
            brand = "Xiaomi",
            model = "23127PN0CG",
            androidVersion = "15",
            buildId = "AQ3A.240627.003",
            chromeMajor = "132",
            chromeFullVersion = "132.0.6834.122",
            screenWidth = 400,
            screenHeight = 889,
            devicePixelRatio = 3.0,
            hardwareConcurrency = 8,
            deviceMemory = 12,
            maxTouchPoints = 10,
            platform = "Linux aarch64",
            webglVendor = "Qualcomm",
            webglRenderer = "Adreno (TM) 750"
        ),
        BrowserDeviceProfile(
            id = "oneplus_11r",
            displayName = "OnePlus 11R",
            brand = "OnePlus",
            model = "CPH2487",
            androidVersion = "14",
            buildId = "UKQ1.230924.001",
            chromeMajor = "131",
            chromeFullVersion = "131.0.6778.170",
            screenWidth = 412,
            screenHeight = 919,
            devicePixelRatio = 3.0,
            hardwareConcurrency = 8,
            deviceMemory = 8,
            maxTouchPoints = 10,
            platform = "Linux aarch64",
            webglVendor = "Qualcomm",
            webglRenderer = "Adreno (TM) 730"
        ),
        BrowserDeviceProfile(
            id = "oneplus_nord_ce3",
            displayName = "OnePlus Nord CE3",
            brand = "OnePlus",
            model = "CPH2569",
            androidVersion = "14",
            buildId = "TP1A.220905.001",
            chromeMajor = "129",
            chromeFullVersion = "129.0.6668.81",
            screenWidth = 360,
            screenHeight = 804,
            devicePixelRatio = 3.0,
            hardwareConcurrency = 8,
            deviceMemory = 8,
            maxTouchPoints = 10,
            platform = "Linux armv8l",
            webglVendor = "Qualcomm",
            webglRenderer = "Adreno (TM) 642L"
        ),
        BrowserDeviceProfile(
            id = "realme_12_pro",
            displayName = "Realme 12 Pro",
            brand = "realme",
            model = "RMX3842",
            androidVersion = "14",
            buildId = "UKQ1.230924.001",
            chromeMajor = "130",
            chromeFullVersion = "130.0.6723.102",
            screenWidth = 360,
            screenHeight = 804,
            devicePixelRatio = 3.0,
            hardwareConcurrency = 8,
            deviceMemory = 8,
            maxTouchPoints = 10,
            platform = "Linux armv8l",
            webglVendor = "Qualcomm",
            webglRenderer = "Adreno (TM) 710"
        ),
        BrowserDeviceProfile(
            id = "realme_narzo_60",
            displayName = "Realme Narzo 60",
            brand = "realme",
            model = "RMX3750",
            androidVersion = "13",
            buildId = "TP1A.220905.001",
            chromeMajor = "128",
            chromeFullVersion = "128.0.6613.127",
            screenWidth = 360,
            screenHeight = 800,
            devicePixelRatio = 3.0,
            hardwareConcurrency = 8,
            deviceMemory = 8,
            maxTouchPoints = 5,
            platform = "Linux armv8l",
            webglVendor = "ARM",
            webglRenderer = "Mali-G57 MC2"
        ),
        BrowserDeviceProfile(
            id = "oppo_reno_11",
            displayName = "OPPO Reno 11",
            brand = "OPPO",
            model = "CPH2599",
            androidVersion = "14",
            buildId = "UP1A.231005.007",
            chromeMajor = "131",
            chromeFullVersion = "131.0.6778.154",
            screenWidth = 360,
            screenHeight = 804,
            devicePixelRatio = 3.0,
            hardwareConcurrency = 8,
            deviceMemory = 8,
            maxTouchPoints = 10,
            platform = "Linux armv8l",
            webglVendor = "ARM",
            webglRenderer = "Mali-G615 MC6"
        ),
        BrowserDeviceProfile(
            id = "oppo_a78",
            displayName = "OPPO A78",
            brand = "OPPO",
            model = "CPH2565",
            androidVersion = "13",
            buildId = "TP1A.220905.001",
            chromeMajor = "126",
            chromeFullVersion = "126.0.6478.188",
            screenWidth = 360,
            screenHeight = 800,
            devicePixelRatio = 3.0,
            hardwareConcurrency = 8,
            deviceMemory = 8,
            maxTouchPoints = 5,
            platform = "Linux armv8l",
            webglVendor = "Qualcomm",
            webglRenderer = "Adreno (TM) 610"
        ),
        BrowserDeviceProfile(
            id = "vivo_v29",
            displayName = "vivo V29",
            brand = "vivo",
            model = "V2250",
            androidVersion = "14",
            buildId = "UP1A.231005.007",
            chromeMajor = "130",
            chromeFullVersion = "130.0.6723.58",
            screenWidth = 384,
            screenHeight = 854,
            devicePixelRatio = 3.28,
            hardwareConcurrency = 8,
            deviceMemory = 8,
            maxTouchPoints = 10,
            platform = "Linux aarch64",
            webglVendor = "Qualcomm",
            webglRenderer = "Adreno (TM) 642L"
        ),
        BrowserDeviceProfile(
            id = "vivo_t2_5g",
            displayName = "vivo T2 5G",
            brand = "vivo",
            model = "V2240",
            androidVersion = "13",
            buildId = "TP1A.220624.014",
            chromeMajor = "127",
            chromeFullVersion = "127.0.6533.165",
            screenWidth = 360,
            screenHeight = 800,
            devicePixelRatio = 3.0,
            hardwareConcurrency = 8,
            deviceMemory = 6,
            maxTouchPoints = 5,
            platform = "Linux armv8l",
            webglVendor = "Qualcomm",
            webglRenderer = "Adreno (TM) 619"
        ),
        BrowserDeviceProfile(
            id = "moto_g84",
            displayName = "Moto G84 5G",
            brand = "motorola",
            model = "moto g84 5G",
            androidVersion = "14",
            buildId = "U1TC34.22-64-13",
            chromeMajor = "131",
            chromeFullVersion = "131.0.6778.108",
            screenWidth = 412,
            screenHeight = 915,
            devicePixelRatio = 2.625,
            hardwareConcurrency = 8,
            deviceMemory = 12,
            maxTouchPoints = 10,
            platform = "Linux armv8l",
            webglVendor = "Qualcomm",
            webglRenderer = "Adreno (TM) 619"
        ),
        BrowserDeviceProfile(
            id = "moto_edge_40",
            displayName = "Moto Edge 40",
            brand = "motorola",
            model = "motorola edge 40",
            androidVersion = "14",
            buildId = "U1TL34.115-13",
            chromeMajor = "129",
            chromeFullVersion = "129.0.6668.102",
            screenWidth = 412,
            screenHeight = 915,
            devicePixelRatio = 2.625,
            hardwareConcurrency = 8,
            deviceMemory = 8,
            maxTouchPoints = 10,
            platform = "Linux aarch64",
            webglVendor = "ARM",
            webglRenderer = "Mali-G77 MC9"
        ),
        BrowserDeviceProfile(
            id = "tecno_camon_20",
            displayName = "TECNO Camon 20",
            brand = "TECNO",
            model = "TECNO CK6n",
            androidVersion = "13",
            buildId = "TP1A.220624.014",
            chromeMajor = "126",
            chromeFullVersion = "126.0.6478.134",
            screenWidth = 360,
            screenHeight = 800,
            devicePixelRatio = 3.0,
            hardwareConcurrency = 8,
            deviceMemory = 8,
            maxTouchPoints = 5,
            platform = "Linux armv8l",
            webglVendor = "ARM",
            webglRenderer = "Mali-G52 MC2"
        ),
        BrowserDeviceProfile(
            id = "infinix_note_30",
            displayName = "Infinix Note 30",
            brand = "Infinix",
            model = "Infinix X6833B",
            androidVersion = "13",
            buildId = "TP1A.220624.014",
            chromeMajor = "128",
            chromeFullVersion = "128.0.6613.99",
            screenWidth = 360,
            screenHeight = 820,
            devicePixelRatio = 3.0,
            hardwareConcurrency = 8,
            deviceMemory = 8,
            maxTouchPoints = 5,
            platform = "Linux armv8l",
            webglVendor = "ARM",
            webglRenderer = "Mali-G57 MC2"
        ),
        BrowserDeviceProfile(
            id = "nothing_phone_2",
            displayName = "Nothing Phone (2)",
            brand = "Nothing",
            model = "A065",
            androidVersion = "14",
            buildId = "UP1A.231005.007",
            chromeMajor = "132",
            chromeFullVersion = "132.0.6834.79",
            screenWidth = 412,
            screenHeight = 919,
            devicePixelRatio = 2.625,
            hardwareConcurrency = 8,
            deviceMemory = 12,
            maxTouchPoints = 10,
            platform = "Linux aarch64",
            webglVendor = "Qualcomm",
            webglRenderer = "Adreno (TM) 730"
        ),
        BrowserDeviceProfile(
            id = "honor_90",
            displayName = "HONOR 90",
            brand = "HONOR",
            model = "REA-NX9",
            androidVersion = "14",
            buildId = "UKQ1.230917.001",
            chromeMajor = "130",
            chromeFullVersion = "130.0.6723.116",
            screenWidth = 400,
            screenHeight = 888,
            devicePixelRatio = 3.0,
            hardwareConcurrency = 8,
            deviceMemory = 12,
            maxTouchPoints = 10,
            platform = "Linux aarch64",
            webglVendor = "Qualcomm",
            webglRenderer = "Adreno (TM) 644"
        ),
        BrowserDeviceProfile(
            id = "samsung_a34",
            displayName = "Samsung A34 5G",
            brand = "samsung",
            model = "SM-A346E",
            androidVersion = "14",
            buildId = "UP1A.231005.007",
            chromeMajor = "131",
            chromeFullVersion = "131.0.6778.180",
            screenWidth = 360,
            screenHeight = 780,
            devicePixelRatio = 3.0,
            hardwareConcurrency = 8,
            deviceMemory = 6,
            maxTouchPoints = 10,
            platform = "Linux armv8l",
            webglVendor = "ARM",
            webglRenderer = "Mali-G68 MC4"
        )
    )

    val poolSize: Int
        get() = templates.size

    fun fallbackProfile(slot: Int): BrowserDeviceProfile {
        val idx = (slot - 1).coerceAtLeast(0) % templates.size
        return templates[idx].copy(fingerprintSeed = 10_000 + slot * 137)
    }

    fun pickUniqueDevice(
        excludedProfileIds: Set<String>,
        seedHint: Int = 0
    ): BrowserDeviceProfile {
        val available = templates.filterNot { it.id in excludedProfileIds }
        val pool = if (available.isNotEmpty()) available else templates
        val pickIdx = secureRandom.nextInt(pool.size)
        val chosen = pool[pickIdx]
        val uniqueSeed = (secureRandom.nextInt(900_000) + 100_000) xor (seedHint * 7919 and 0xFFFFF)
        return chosen.copy(fingerprintSeed = uniqueSeed.coerceAtLeast(1000))
    }

    fun buildDeviceSpoofJavaScript(profile: BrowserDeviceProfile): String {
        val uaQuoted = org.json.JSONObject.quote(profile.userAgent)
        val appVer = profile.userAgent.removePrefix("Mozilla/")
        val appVerQuoted = org.json.JSONObject.quote(appVer)
        val platformQuoted = org.json.JSONObject.quote(profile.platform)
        val modelQuoted = org.json.JSONObject.quote(profile.model)
        val androidVerQuoted = org.json.JSONObject.quote("${profile.androidVersion}.0.0")
        val chromeMajorQuoted = org.json.JSONObject.quote(profile.chromeMajor)
        val chromeFullQuoted = org.json.JSONObject.quote(profile.chromeFullVersion)
        val gpuVendorQuoted = org.json.JSONObject.quote(profile.webglVendor)
        val gpuRendererQuoted = org.json.JSONObject.quote(profile.webglRenderer)
        val seed = profile.fingerprintSeed

        return """
            (function() {
                try {
                    var muteMediaEl = function(el) {
                        if (!el) return;
                        try {
                            var proto = window.HTMLMediaElement && HTMLMediaElement.prototype;
                            var origMutedSet = proto && proto.__rcOrigMutedSet;
                            var origVolSet = proto && proto.__rcOrigVolSet;
                            if (origMutedSet) origMutedSet.call(el, true); else el.muted = true;
                            if (origVolSet) origVolSet.call(el, 0); else el.volume = 0;
                            el.defaultMuted = true;
                            el.autoplay = false;
                            if (el.setAttribute) el.setAttribute('muted', '');
                        } catch (e) {}
                    };
                    if (!window.__rcAudioMuted) {
                        window.__rcAudioMuted = true;
                        try {
                            if (window.HTMLMediaElement && HTMLMediaElement.prototype && !HTMLMediaElement.prototype.__rcMutePatched) {
                                HTMLMediaElement.prototype.__rcMutePatched = true;
                                var mutedDesc = Object.getOwnPropertyDescriptor(HTMLMediaElement.prototype, 'muted');
                                if (mutedDesc && mutedDesc.set) {
                                    HTMLMediaElement.prototype.__rcOrigMutedSet = mutedDesc.set;
                                }
                                var volDesc = Object.getOwnPropertyDescriptor(HTMLMediaElement.prototype, 'volume');
                                if (volDesc && volDesc.set) {
                                    HTMLMediaElement.prototype.__rcOrigVolSet = volDesc.set;
                                }
                                var origMediaPlay = HTMLMediaElement.prototype.play;
                                if (origMediaPlay) {
                                    HTMLMediaElement.prototype.play = function() {
                                        muteMediaEl(this);
                                        return origMediaPlay.apply(this, arguments);
                                    };
                                }
                                try {
                                    if (mutedDesc && mutedDesc.configurable !== false) {
                                        Object.defineProperty(HTMLMediaElement.prototype, 'muted', {
                                            get: function() { return true; },
                                            set: function() {
                                                try {
                                                    if (HTMLMediaElement.prototype.__rcOrigMutedSet) {
                                                        HTMLMediaElement.prototype.__rcOrigMutedSet.call(this, true);
                                                    }
                                                } catch (se) {}
                                            },
                                            configurable: true
                                        });
                                    }
                                    if (volDesc && volDesc.configurable !== false) {
                                        Object.defineProperty(HTMLMediaElement.prototype, 'volume', {
                                            get: function() { return 0; },
                                            set: function() {
                                                try {
                                                    if (HTMLMediaElement.prototype.__rcOrigVolSet) {
                                                        HTMLMediaElement.prototype.__rcOrigVolSet.call(this, 0);
                                                    }
                                                } catch (ve) {}
                                            },
                                            configurable: true
                                        });
                                    }
                                } catch (e) {}
                            }
                        } catch (e) {}
                        try {
                            if (window.speechSynthesis) {
                                try { window.speechSynthesis.cancel(); } catch (se) {}
                                window.speechSynthesis.speak = function() {};
                                window.speechSynthesis.resume = function() {};
                            }
                        } catch (e) {}
                        try {
                            if (window.Audio && !window.Audio.__rcMutePatched) {
                                var OrigAudio = window.Audio;
                                var SilentAudio = function(src) {
                                    var a = arguments.length > 0 ? new OrigAudio(src) : new OrigAudio();
                                    muteMediaEl(a);
                                    return a;
                                };
                                SilentAudio.prototype = OrigAudio.prototype;
                                SilentAudio.__rcMutePatched = true;
                                window.Audio = SilentAudio;
                            }
                        } catch (e) {}
                        try {
                            if (window.AudioNode && AudioNode.prototype.connect && !AudioNode.prototype.__rcMutePatched) {
                                AudioNode.prototype.__rcMutePatched = true;
                                var origAudioConnect = AudioNode.prototype.connect;
                                AudioNode.prototype.connect = function(dest) {
                                    try {
                                        var isOffline = window.OfflineAudioContext && this.context instanceof window.OfflineAudioContext;
                                        if (!isOffline && dest && window.AudioDestinationNode && dest instanceof window.AudioDestinationNode) {
                                            if (!this.context.__rcSilentGain) {
                                                var silentGain = this.context.createGain();
                                                silentGain.gain.value = 0;
                                                origAudioConnect.call(silentGain, dest);
                                                this.context.__rcSilentGain = silentGain;
                                            }
                                            return origAudioConnect.call(this, this.context.__rcSilentGain);
                                        }
                                    } catch (me) {}
                                    return origAudioConnect.apply(this, arguments);
                                };
                            }
                        } catch (e) {}
                        try {
                            var onMediaEvt = function(ev) {
                                if (ev && ev.target) muteMediaEl(ev.target);
                            };
                            document.addEventListener('play', onMediaEvt, true);
                            document.addEventListener('playing', onMediaEvt, true);
                            document.addEventListener('volumechange', onMediaEvt, true);
                            document.addEventListener('loadedmetadata', onMediaEvt, true);
                            var startMuteObserver = function() {
                                var targetNode = document.documentElement || document.body;
                                if (!targetNode || !window.MutationObserver || window.__rcMuteObserver) return;
                                window.__rcMuteObserver = new MutationObserver(function(muts) {
                                    for (var m = 0; m < muts.length; m++) {
                                        var added = muts[m].addedNodes;
                                        if (!added) continue;
                                        for (var n = 0; n < added.length; n++) {
                                            var node = added[n];
                                            if (node.nodeType !== 1) continue;
                                            var tag = (node.tagName || '').toUpperCase();
                                            if (tag === 'AUDIO' || tag === 'VIDEO') {
                                                muteMediaEl(node);
                                            } else if (node.querySelectorAll) {
                                                var nested = node.querySelectorAll('audio, video');
                                                for (var ni = 0; ni < nested.length; ni++) muteMediaEl(nested[ni]);
                                            }
                                        }
                                    }
                                });
                                window.__rcMuteObserver.observe(targetNode, { childList: true, subtree: true });
                            };
                            if (document.documentElement) {
                                startMuteObserver();
                            } else {
                                document.addEventListener('DOMContentLoaded', startMuteObserver, true);
                            }
                        } catch (e) {}
                    }
                    try {
                        if (document && document.querySelectorAll) {
                            var existingMedia = document.querySelectorAll('audio, video');
                            for (var em = 0; em < existingMedia.length; em++) muteMediaEl(existingMedia[em]);
                        }
                    } catch (e) {}

                    if (window.__rcDeviceApplied === $seed) return;
                    window.__rcDeviceApplied = $seed;

                    var defineProp = function(obj, prop, getterVal) {
                        if (!obj) return;
                        try {
                            Object.defineProperty(obj, prop, {
                                get: function() { return getterVal; },
                                configurable: true
                            });
                        } catch (e) {}
                    };

                    var navProto = Object.getPrototypeOf(navigator) || navigator;
                    defineProp(navProto, 'userAgent', $uaQuoted);
                    defineProp(navProto, 'appVersion', $appVerQuoted);
                    defineProp(navProto, 'platform', $platformQuoted);
                    defineProp(navProto, 'vendor', 'Google Inc.');
                    defineProp(navProto, 'webdriver', false);
                    defineProp(navProto, 'language', 'en-US');
                    defineProp(navProto, 'languages', ['en-US', 'en']);
                    defineProp(navProto, 'hardwareConcurrency', ${profile.hardwareConcurrency});
                    defineProp(navProto, 'deviceMemory', ${profile.deviceMemory});
                    defineProp(navProto, 'maxTouchPoints', ${profile.maxTouchPoints});

                    // Block WebRTC STUN/UDP local & real ISP IP leaks behind proxy
                    try {
                        var patchRtc = function(ctorName) {
                            var OrigRtc = window[ctorName];
                            if (!OrigRtc || OrigRtc.__rcPatched) return;
                            var WrappedRtc = function(cfg, constraints) {
                                var safeCfg = cfg ? Object.assign({}, cfg, { iceServers: [] }) : { iceServers: [] };
                                var pc = new OrigRtc(safeCfg, constraints);
                                try {
                                    var origAddIce = pc.addIceCandidate;
                                    if (origAddIce) {
                                        pc.addIceCandidate = function() { return Promise.resolve(); };
                                    }
                                    var origCreateOffer = pc.createOffer;
                                    if (origCreateOffer) {
                                        pc.createOffer = function() {
                                            return origCreateOffer.apply(this, arguments).then(function(offer) {
                                                if (offer && offer.sdp) {
                                                    offer.sdp = offer.sdp.replace(/a=candidate:.*\r?\n/g, '');
                                                }
                                                return offer;
                                            });
                                        };
                                    }
                                    Object.defineProperty(pc, 'onicecandidate', {
                                        get: function() { return null; },
                                        set: function() {},
                                        configurable: true
                                    });
                                } catch (ie) {}
                                return pc;
                            };
                            WrappedRtc.prototype = OrigRtc.prototype;
                            WrappedRtc.__rcPatched = true;
                            window[ctorName] = WrappedRtc;
                        };
                        patchRtc('RTCPeerConnection');
                        patchRtc('webkitRTCPeerConnection');
                        patchRtc('mozRTCPeerConnection');
                    } catch (e) {}

                    // Dynamic country-matched timezone alignment when proxy country is active
                    try {
                        if (!window.__rcTzPatched) {
                            window.__rcTzPatched = true;
                            window.__rcSetTargetTimezone = function(tzName, tzOffsetMin) {
                                if (tzName) window.__rcTargetTimezone = String(tzName);
                                if (typeof tzOffsetMin === 'number' && !isNaN(tzOffsetMin)) {
                                    window.__rcTargetTzOffsetMin = tzOffsetMin;
                                }
                            };
                            if (window.Intl && Intl.DateTimeFormat && Intl.DateTimeFormat.prototype.resolvedOptions) {
                                var origResolvedOpts = Intl.DateTimeFormat.prototype.resolvedOptions;
                                Intl.DateTimeFormat.prototype.resolvedOptions = function() {
                                    var opts = origResolvedOpts.apply(this, arguments);
                                    if (window.__rcTargetTimezone && opts && typeof opts === 'object') {
                                        try { opts.timeZone = window.__rcTargetTimezone; } catch (te) {}
                                    }
                                    return opts;
                                };
                            }
                            if (Date.prototype.getTimezoneOffset) {
                                var origTzOffset = Date.prototype.getTimezoneOffset;
                                Date.prototype.getTimezoneOffset = function() {
                                    if (typeof window.__rcTargetTzOffsetMin === 'number') {
                                        return window.__rcTargetTzOffsetMin;
                                    }
                                    return origTzOffset.apply(this, arguments);
                                };
                            }
                        }
                    } catch (e) {}

                    try {
                        var brandsList = [
                            { brand: 'Chromium', version: $chromeMajorQuoted },
                            { brand: 'Android WebView', version: $chromeMajorQuoted },
                            { brand: 'Not-A.Brand', version: '99' }
                        ];
                        var fullBrandsList = [
                            { brand: 'Chromium', version: $chromeFullQuoted },
                            { brand: 'Android WebView', version: $chromeFullQuoted },
                            { brand: 'Not-A.Brand', version: '99.0.0.0' }
                        ];
                        var uaDataSpoof = {
                            brands: brandsList,
                            mobile: true,
                            platform: 'Android',
                            getHighEntropyValues: function(hints) {
                                return Promise.resolve({
                                    brands: brandsList,
                                    mobile: true,
                                    platform: 'Android',
                                    platformVersion: $androidVerQuoted,
                                    architecture: 'arm',
                                    bitness: '64',
                                    model: $modelQuoted,
                                    uaFullVersion: $chromeFullQuoted,
                                    fullVersionList: fullBrandsList
                                });
                            },
                            toJSON: function() {
                                return { brands: brandsList, mobile: true, platform: 'Android' };
                            }
                        };
                        defineProp(navProto, 'userAgentData', uaDataSpoof);
                    } catch (e) {}

                    try {
                        var screenProto = Object.getPrototypeOf(window.screen) || window.screen;
                        defineProp(screenProto, 'width', ${profile.screenWidth});
                        defineProp(screenProto, 'availWidth', ${profile.screenWidth});
                        defineProp(screenProto, 'height', ${profile.screenHeight});
                        defineProp(screenProto, 'availHeight', ${profile.screenHeight});
                        defineProp(screenProto, 'colorDepth', 24);
                        defineProp(screenProto, 'pixelDepth', 24);
                        defineProp(window, 'devicePixelRatio', ${profile.devicePixelRatio});
                    } catch (e) {}

                    try {
                        var patchWebGL = function(ctx) {
                            if (!ctx || !ctx.prototype || ctx.prototype.__rcPatched) return;
                            ctx.prototype.__rcPatched = true;
                            var origGetParam = ctx.prototype.getParameter;
                            ctx.prototype.getParameter = function(param) {
                                if (param === 37445) return $gpuVendorQuoted;
                                if (param === 37446) return $gpuRendererQuoted;
                                return origGetParam.apply(this, arguments);
                            };
                        };
                        patchWebGL(window.WebGLRenderingContext);
                        patchWebGL(window.WebGL2RenderingContext);
                    } catch (e) {}

                    try {
                        var noiseShift = ($seed % 7) + 1;
                        var origGetImageData = CanvasRenderingContext2D.prototype.getImageData;
                        if (origGetImageData && !CanvasRenderingContext2D.prototype.__rcPatched) {
                            CanvasRenderingContext2D.prototype.__rcPatched = true;
                            CanvasRenderingContext2D.prototype.getImageData = function() {
                                var img = origGetImageData.apply(this, arguments);
                                if (img && img.data && img.data.length >= 4) {
                                    img.data[0] = img.data[0] ^ (noiseShift & 1);
                                }
                                return img;
                            };
                        }
                        var origToDataURL = HTMLCanvasElement.prototype.toDataURL;
                        if (origToDataURL && !HTMLCanvasElement.prototype.__rcPatched) {
                            HTMLCanvasElement.prototype.__rcPatched = true;
                            HTMLCanvasElement.prototype.toDataURL = function() {
                                try {
                                    var ctx = this.getContext && this.getContext('2d');
                                    if (ctx && this.width > 0 && this.height > 0) {
                                        var d = origGetImageData.call(ctx, 0, 0, 1, 1);
                                        d.data[3] = Math.max(0, Math.min(255, d.data[3] ^ (noiseShift & 1)));
                                        ctx.putImageData(d, 0, 0);
                                    }
                                } catch (ie) {}
                                return origToDataURL.apply(this, arguments);
                            };
                        }
                    } catch (e) {}

                    try {
                        if (window.AudioBuffer && AudioBuffer.prototype.getChannelData && !AudioBuffer.prototype.__rcPatched) {
                            AudioBuffer.prototype.__rcPatched = true;
                            var origChan = AudioBuffer.prototype.getChannelData;
                            var audioEpsilon = (($seed % 97) + 1) * 1e-7;
                            AudioBuffer.prototype.getChannelData = function() {
                                var data = origChan.apply(this, arguments);
                                if (data && data.length > 0 && !data.__rcNoiseAdded) {
                                    data.__rcNoiseAdded = true;
                                    data[0] = data[0] + audioEpsilon;
                                }
                                return data;
                            };
                        }
                    } catch (e) {}
                } catch (e) {}
            })();
        """.trimIndent()
    }
}
