package com.example.network

import android.util.Base64
import androidx.webkit.ProxyConfig
import androidx.webkit.ProxyController
import androidx.webkit.WebViewFeature
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.BufferedInputStream
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.Locale
import javax.net.ssl.SSLException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory
import kotlin.coroutines.resume

enum class ProxyProtocol(val label: String) {
    HTTP("HTTP"),
    HTTPS("HTTPS"),
    SOCKS5("SOCKS5");

    companion object {
        fun fromString(raw: String?): ProxyProtocol {
            return when (raw?.trim()?.uppercase(Locale.US)) {
                "HTTPS", "HTTP_TLS" -> HTTPS
                "SOCKS5", "SOCKS" -> SOCKS5
                else -> HTTP
            }
        }
    }
}

data class ProxyEndpoint(
    val type: ProxyProtocol = ProxyProtocol.HTTP,
    val host: String = "",
    val port: Int = 0,
    val username: String = "",
    val password: String = "",
    val countryTag: String = ""
) {
    val isValid: Boolean
        get() = host.isNotBlank() && port in 1..65535

    fun shortLabel(): String {
        if (!isValid) return "Not set"
        return "${type.label} ${host.trim()}:$port"
    }

    fun toSingleLineInput(): String {
        if (!isValid) return ""
        val cleanHost = host.trim()
        return when (type) {
            ProxyProtocol.SOCKS5 -> {
                if (username.isNotBlank()) "socks5://$username:$password@$cleanHost:$port"
                else "socks5://$cleanHost:$port"
            }
            ProxyProtocol.HTTPS -> {
                if (username.isNotBlank()) "https://$username:$password@$cleanHost:$port"
                else "https://$cleanHost:$port"
            }
            ProxyProtocol.HTTP -> {
                if (username.isNotBlank()) "$cleanHost:$port:$username:$password"
                else "$cleanHost:$port"
            }
        }
    }

    fun toFormattedLine(): String = toSingleLineInput()
}

object ProxyParser {

    private fun extractLeadingOrTrailingCountryTag(rawLine: String): Pair<String, String> {
        var text = rawLine.trim()
        var foundTag = ""

        // Trailing #TAG or #CountryName (e.g. "ip:port:user:pass #US" or "socks5://u:p@ip:port#ID")
        val hashIdx = text.lastIndexOf('#')
        if (hashIdx > 4) {
            val maybeAfterHash = text.substring(hashIdx + 1).trim()
            val resolved = com.example.core.CountryPhoneMatcher.countryFromLabel(maybeAfterHash)
            if (resolved != null) {
                foundTag = resolved.code
                text = text.substring(0, hashIdx).trim()
            }
        }

        // Leading [US] or (US) prefix
        val bracketMatch = Regex("^\\s*[\\[\\(]([A-Za-z][A-Za-z\\s']{1,24})[\\]\\)]\\s*(.+)$").find(text)
        if (bracketMatch != null) {
            val resolved = com.example.core.CountryPhoneMatcher.countryFromLabel(bracketMatch.groupValues[1])
            if (resolved != null) {
                if (foundTag.isBlank()) foundTag = resolved.code
                text = bracketMatch.groupValues[2].trim()
            }
        }

        // Leading "US|...", "US - ...", "Indonesia: ..." (only when prefix isn't a proxy scheme or host/IP)
        val prefixMatch = Regex("^([A-Za-z][A-Za-z\\s']{1,24})(?:\\s*\\|\\s*|\\s+-\\s+|\\s*:\\s+)(.+)$").find(text)
        if (prefixMatch != null) {
            val candidateLabel = prefixMatch.groupValues[1].trim()
            val lowerLabel = candidateLabel.lowercase(Locale.US)
            if (lowerLabel !in setOf("http", "https", "socks", "socks5", "socks5h")) {
                val resolved = com.example.core.CountryPhoneMatcher.countryFromLabel(candidateLabel)
                if (resolved != null) {
                    if (foundTag.isBlank()) foundTag = resolved.code
                    text = prefixMatch.groupValues[2].trim()
                }
            }
        }

        // Trailing "|US" or "|Indonesia" when not part of host:port|user|pass
        val lastPipe = text.lastIndexOf('|')
        if (lastPipe > 4) {
            val afterPipe = text.substring(lastPipe + 1).trim()
            val beforePipe = text.substring(0, lastPipe).trim()
            val resolved = com.example.core.CountryPhoneMatcher.countryFromLabel(afterPipe)
            if (resolved != null && (':' in beforePipe && beforePipe.count { it == '|' } == 0 || beforePipe.count { it == '|' } >= 2)) {
                if (foundTag.isBlank()) foundTag = resolved.code
                text = beforePipe
            }
        }

        return text to foundTag
    }

    private fun inferEmbeddedCountryTag(host: String, username: String, password: String): String {
        val combined = "$username $password $host"
        if (combined.contains("{COUNTRY", ignoreCase = true) || combined.contains("{CC", ignoreCase = true)) {
            return ""
        }
        val patterns = listOf(
            Regex("(?:^|[^a-zA-Z0-9])(?:country|cc|region|geo|area|loc)[-_=:.]([a-zA-Z]{2})(?:[^a-zA-Z0-9]|$)", RegexOption.IGNORE_CASE),
            Regex("(?:^|[^a-zA-Z0-9])cr[._-]([a-zA-Z]{2})(?:[^a-zA-Z0-9]|$)", RegexOption.IGNORE_CASE),
            Regex("-([A-Z]{2})-(?:rotate|\\d+)(?=$|[^a-zA-Z0-9])"),
            Regex("^([a-zA-Z]{2})\\.", RegexOption.IGNORE_CASE)
        )
        for (p in patterns) {
            val m = p.find(combined)
            if (m != null) {
                val info = com.example.core.CountryPhoneMatcher.countryFromCode(m.groupValues[1])
                if (info != null) return info.code
            }
        }
        return ""
    }

    /**
     * Parses single-line proxy strings:
     * - socks5://user:pass@host:port
     * - http://user:pass@host:port
     * - https://user:pass@host:port
     * - user:pass@host:port
     * - host:port:user:pass
     * - host:port|user|pass
     * - host:port
     * Supports optional country prefix/suffix labels (e.g. "US|ip:port:user:pass", "ip:port:u:p #ID").
     */
    fun parseLine(raw: String, defaultProtocol: ProxyProtocol = ProxyProtocol.HTTP): ProxyEndpoint? {
        val (stripped, labelCountryTag) = extractLeadingOrTrailingCountryTag(raw)
        var text = stripped.trim()
        if (text.isBlank()) return null

        var protocol = defaultProtocol
        val lower = text.lowercase(Locale.US)
        when {
            lower.startsWith("socks5h://") -> {
                protocol = ProxyProtocol.SOCKS5
                text = text.substring(10)
            }
            lower.startsWith("socks5://") -> {
                protocol = ProxyProtocol.SOCKS5
                text = text.substring(9)
            }
            lower.startsWith("socks://") -> {
                protocol = ProxyProtocol.SOCKS5
                text = text.substring(8)
            }
            lower.startsWith("https://") -> {
                protocol = ProxyProtocol.HTTPS
                text = text.substring(8)
            }
            lower.startsWith("http://") -> {
                protocol = ProxyProtocol.HTTP
                text = text.substring(7)
            }
        }
        text = text.substringBefore('/').trim()
        if (text.isBlank()) return null

        fun buildEndpoint(h: String, p: Int, u: String, pw: String): ProxyEndpoint {
            val tag = labelCountryTag.ifBlank { inferEmbeddedCountryTag(h, u, pw) }
            return ProxyEndpoint(protocol, h, p, u, pw, countryTag = tag)
        }

        // Support pipe-separated format (host:port|user|pass or host|port|user|pass)
        if ('|' in text && '@' !in text) {
            val pipeParts = text.split('|').map { it.trim() }.filter { it.isNotEmpty() }
            if (pipeParts.size == 3 && ':' in pipeParts[0]) {
                val hp = pipeParts[0].split(':')
                val h = hp[0].trim()
                val p = hp.getOrNull(1)?.trim()?.toIntOrNull()
                if (h.isNotBlank() && p != null && p in 1..65535) {
                    return buildEndpoint(h, p, pipeParts[1], pipeParts[2])
                }
            } else if (pipeParts.size >= 4) {
                val h = pipeParts[0]
                val p = pipeParts[1].toIntOrNull()
                if (h.isNotBlank() && p != null && p in 1..65535) {
                    return buildEndpoint(h, p, pipeParts[2], pipeParts.drop(3).joinToString("|"))
                }
            }
        }

        var username = ""
        var password = ""
        var hostPortPart = text

        val atIdx = text.lastIndexOf('@')
        if (atIdx != -1) {
            val authPart = text.substring(0, atIdx)
            hostPortPart = text.substring(atIdx + 1)
            val colonIdx = authPart.indexOf(':')
            if (colonIdx != -1) {
                username = authPart.substring(0, colonIdx).trim()
                password = authPart.substring(colonIdx + 1).trim()
            } else {
                username = authPart.trim()
            }
        }

        // Check IPv6 [host]:port
        if (hostPortPart.startsWith("[")) {
            val closeBracket = hostPortPart.indexOf(']')
            if (closeBracket > 1) {
                val host = hostPortPart.substring(1, closeBracket).trim()
                val rest = hostPortPart.substring(closeBracket + 1).removePrefix(":")
                val parts = rest.split(':')
                val port = parts.firstOrNull()?.toIntOrNull() ?: return null
                if (parts.size >= 3 && username.isBlank()) {
                    username = parts[1].trim()
                    password = parts.drop(2).joinToString(":").trim()
                }
                return if (host.isNotBlank() && port in 1..65535) {
                    buildEndpoint(host, port, username, password)
                } else {
                    null
                }
            }
        }

        val colonParts = hostPortPart.split(':')
        return when {
            colonParts.size == 2 -> {
                val host = colonParts[0].trim()
                val port = colonParts[1].trim().toIntOrNull() ?: return null
                if (host.isBlank() || port !in 1..65535) null
                else buildEndpoint(host, port, username, password)
            }
            colonParts.size >= 4 && atIdx == -1 -> {
                // host:port:user:pass (password may itself contain colons)
                val host = colonParts[0].trim()
                val port = colonParts[1].trim().toIntOrNull() ?: return null
                val user = colonParts[2].trim()
                val pass = colonParts.drop(3).joinToString(":").trim()
                if (host.isBlank() || port !in 1..65535) null
                else buildEndpoint(host, port, user, pass)
            }
            else -> null
        }
    }

    fun parsePool(rawPool: String, defaultProtocol: ProxyProtocol = ProxyProtocol.HTTP): List<ProxyEndpoint> {
        return rawPool.split('\n', ',')
            .flatMap { segment ->
                // Split on ';' only when not inside a country=xx;session=... auth string
                if (';' in segment && !segment.contains("country=", ignoreCase = true) && !segment.contains("session=", ignoreCase = true)) {
                    segment.split(';')
                } else {
                    listOf(segment)
                }
            }
            .mapNotNull { parseLine(it, defaultProtocol) }
            .filter { it.isValid }
            .toList()
    }
}

data class ProxyExitInfo(
    val ip: String = "",
    val countryName: String = "",
    val countryCode: String = "",
    val isDirect: Boolean = false
) {
    fun displayCountry(): String {
        val code = countryCode.trim().uppercase(Locale.US)
        val resolvedName = countryName.trim().ifBlank {
            if (code.length == 2) Locale("", code).getDisplayCountry(Locale.ENGLISH) else ""
        }
        return when {
            resolvedName.isNotBlank() && code.isNotBlank() -> "$resolvedName ($code)"
            resolvedName.isNotBlank() -> resolvedName
            code.isNotBlank() -> code
            else -> ""
        }
    }

    fun formatLabel(): String {
        val cleanIp = ip.trim()
        val country = displayCountry()
        val prefix = if (isDirect) "Direct " else ""
        return when {
            cleanIp.isNotBlank() && country.isNotBlank() -> "$prefix$cleanIp • $country"
            cleanIp.isNotBlank() -> "$prefix$cleanIp"
            country.isNotBlank() -> "$prefix$country"
            else -> ""
        }
    }
}

data class ProxyActivationResult(
    val success: Boolean,
    val errorMessage: String? = null
)

/**
 * Embedded app-local proxy relay + WebView ProxyController coordinator.
 * Runs exclusively inside this application process (127.0.0.1 loopback) with zero VPN usage.
 */
object InAppProxyManager {

    private val lock = Any()
    private val proxyMutationMutex = Mutex()
    private val activeTabs = ConcurrentHashMap<Int, ProxyEndpoint>()
    private val tabCountryCodes = ConcurrentHashMap<Int, String>()
    private val userAgentEndpoints = ConcurrentHashMap<String, ProxyEndpoint>()
    private val directTabUserAgents = ConcurrentHashMap<String, Int>()
    private val tabUserAgents = ConcurrentHashMap<Int, String>()
    private val resolvedHostCache = ConcurrentHashMap<String, Pair<InetAddress, Long>>()
    private val httpsPlainFallbackHosts = ConcurrentHashMap<String, Boolean>()
    private val verifiedEndpointCache = ConcurrentHashMap<String, Long>()
    private val exitGeoCache = ConcurrentHashMap<String, Pair<ProxyExitInfo, Long>>()
    private val ipRotationGeneration = java.util.concurrent.atomic.AtomicLong(1L)
    private val roundRobinEndpointIndex = java.util.concurrent.atomic.AtomicInteger(0)
    private val tabPinnedUntilMs = ConcurrentHashMap<Int, Long>()
    private val relayExecutor: ExecutorService = Executors.newCachedThreadPool { runnable ->
        Thread(runnable, "rc-proxy-relay").apply { isDaemon = true }
    }

    @Volatile
    private var serverSocket: ServerSocket? = null

    @Volatile
    private var localPort: Int = 0

    @Volatile
    private var serverRunning = AtomicBoolean(false)

    @Volatile
    private var currentUpstream: ProxyEndpoint? = null

    @Volatile
    private var pinnedSignUpUpstream: ProxyEndpoint? = null

    @Volatile
    private var pinnedSignUpUntilMs: Long = 0L

    @Volatile
    private var overrideApplied = false

    fun getActiveTabIds(): Set<Int> = activeTabs.keys.toSet()

    fun getActiveTabEndpoint(tabId: Int): ProxyEndpoint? = activeTabs[tabId]

    fun getActiveTabCountry(tabId: Int): String? = tabCountryCodes[tabId]

    fun isTabProxyActive(tabId: Int): Boolean = activeTabs.containsKey(tabId)

    fun isTabProxyActiveAndApplied(tabId: Int): Boolean =
        activeTabs.containsKey(tabId) && overrideApplied && serverRunning.get()

    fun isTabProxyActiveForCountry(tabId: Int, countryCode: String?): Boolean {
        if (!isTabProxyActiveAndApplied(tabId)) return false
        val cleanTarget = countryCode?.trim()?.uppercase(Locale.US).orEmpty()
        if (cleanTarget.isBlank()) return true
        val activeCc = tabCountryCodes[tabId]?.trim()?.uppercase(Locale.US).orEmpty()
        return activeCc == cleanTarget
    }

    fun globalIpSlotForMain(browserSlot: Int): Int =
        (browserSlot - 1).coerceAtLeast(0)

    fun globalIpSlotForChecker(parentSlot: Int, checkerIndex: Int): Int =
        5 + ((parentSlot - 1).coerceAtLeast(0) * 3) + (checkerIndex - 1).coerceAtLeast(0)

    fun bumpIpRotationGeneration(): Long {
        exitGeoCache.remove("direct")
        return ipRotationGeneration.incrementAndGet()
    }

    fun currentIpRotationGeneration(): Long = ipRotationGeneration.get()

    private fun hasDynamicCountryTemplate(endpoint: ProxyEndpoint): Boolean {
        val combined = "${endpoint.host} ${endpoint.username} ${endpoint.password}"
        if (combined.contains("{COUNTRY", ignoreCase = true) || combined.contains("{CC", ignoreCase = true)) {
            return true
        }
        val authCombined = "${endpoint.username} ${endpoint.password}"
        val paramRegex = Regex(
            "(?:^|[^a-zA-Z0-9])(?:country|cc|region|geo|area|loc)[-_=:.][a-zA-Z]{2,20}(?=$|[^a-zA-Z0-9])|" +
                "(?:^|[^a-zA-Z0-9])cr[._-][a-zA-Z]{2}(?=$|[^a-zA-Z0-9])",
            RegexOption.IGNORE_CASE
        )
        if (paramRegex.containsMatchIn(authCombined)) return true

        val wsRotate = Regex("-([A-Z]{2})-rotate(?=$|[^a-zA-Z0-9])").find(authCombined)
        if (wsRotate != null && com.example.core.CountryPhoneMatcher.countryFromCode(wsRotate.groupValues[1]) != null) {
            return true
        }
        return false
    }

    fun resolveEndpointSessionTokens(
        endpoint: ProxyEndpoint,
        browserKey: String,
        sessionSeed: Int,
        targetCountry: String? = null
    ): ProxyEndpoint {
        val cleanKey = browserKey.replace(Regex("[^A-Za-z0-9_-]"), "").ifBlank { "b1" }
        val gen = ipRotationGeneration.get()
        val randTag = Integer.toHexString(kotlin.math.abs(sessionSeed)).padStart(4, '0')
        val sessionToken = "rc_${cleanKey}_g${gen}_$randTag"
        val cc = targetCountry?.trim()?.lowercase(Locale.US) ?: ""
        val ccUpper = cc.uppercase(Locale.US)
        val countryNameSlug = com.example.core.CountryPhoneMatcher.countryFromCode(ccUpper)
            ?.name
            ?.replace(" ", "_")
            ?.lowercase(Locale.US)
            ?: cc
        var countryTokenApplied = false

        fun matchCaseCode(existingToken: String): String {
            return if (existingToken.length >= 2 && existingToken.all { it.isUpperCase() }) ccUpper else cc
        }

        fun replaceCountryParam(input: String, prefixRegex: String, emitPrefix: String): String {
            val regex = Regex(prefixRegex, RegexOption.IGNORE_CASE)
            return regex.replace(input) { mr ->
                val leading = mr.groupValues.getOrElse(1) { "" }
                val existingCode = mr.groupValues.getOrElse(2) { "" }
                countryTokenApplied = true
                "$leading$emitPrefix${matchCaseCode(existingCode)}"
            }
        }

        fun replaceExistingSessionParam(input: String): String {
            val sessionRegex = Regex(
                "(^|[^a-zA-Z0-9])(session|sessid|session_id|sess_id)([-_=:])([A-Za-z0-9]{2,48})(?=$|[^a-zA-Z0-9])",
                RegexOption.IGNORE_CASE
            )
            return sessionRegex.replace(input) { mr ->
                val leading = mr.groupValues[1]
                val key = mr.groupValues[2]
                val sep = mr.groupValues[3]
                val existingVal = mr.groupValues[4]
                if (existingVal.startsWith("rc_", ignoreCase = true)) {
                    mr.value
                } else {
                    "$leading$key$sep$sessionToken"
                }
            }
        }

        fun replaceTokens(value: String, isHostField: Boolean): String {
            if (value.isBlank()) return value
            var res = value
                .replace("{SESSION}", sessionToken, ignoreCase = true)
                .replace("{RAND}", "${gen}_$randTag", ignoreCase = true)
                .replace("{ID}", "${cleanKey}_$gen", ignoreCase = true)
                .replace("{SLOT}", cleanKey, ignoreCase = true)
            if (!isHostField) {
                res = replaceExistingSessionParam(res)
            }
            if (cc.isNotBlank()) {
                val beforePlaceholder = res
                res = res
                    .replace("{COUNTRY_UPPER}", ccUpper, ignoreCase = true)
                    .replace("{COUNTRY_LOWER}", cc, ignoreCase = true)
                    .replace("{COUNTRY_NAME}", countryNameSlug, ignoreCase = true)
                    .replace("{COUNTRY_SLUG}", countryNameSlug, ignoreCase = true)
                    .replace("{COUNTRY}", cc, ignoreCase = true)
                    .replace("{CC_UPPER}", ccUpper, ignoreCase = true)
                    .replace("{CC}", cc, ignoreCase = true)
                if (res != beforePlaceholder) {
                    countryTokenApplied = true
                }

                if (!isHostField) {
                    res = replaceCountryParam(res, "(^|[^a-zA-Z0-9])country-([a-zA-Z]{2,20})(?=$|[^a-zA-Z0-9])", "country-")
                    res = replaceCountryParam(res, "(^|[^a-zA-Z0-9])country_([a-zA-Z]{2,20})(?=$|[^a-zA-Z0-9])", "country_")
                    res = replaceCountryParam(res, "(^|[^a-zA-Z0-9])country=([a-zA-Z]{2,20})(?=$|[^a-zA-Z0-9])", "country=")
                    res = replaceCountryParam(res, "(^|[^a-zA-Z0-9])country:([a-zA-Z]{2,20})(?=$|[^a-zA-Z0-9])", "country:")
                    res = replaceCountryParam(res, "(^|[^a-zA-Z0-9])country\\.([a-zA-Z]{2})(?=$|[^a-zA-Z0-9])", "country.")
                    res = replaceCountryParam(res, "(^|[^a-zA-Z0-9])cc-([a-zA-Z]{2})(?=$|[^a-zA-Z0-9])", "cc-")
                    res = replaceCountryParam(res, "(^|[^a-zA-Z0-9])cc_([a-zA-Z]{2})(?=$|[^a-zA-Z0-9])", "cc_")
                    res = replaceCountryParam(res, "(^|[^a-zA-Z0-9])cc=([a-zA-Z]{2})(?=$|[^a-zA-Z0-9])", "cc=")
                    res = replaceCountryParam(res, "(^|[^a-zA-Z0-9])cc:([a-zA-Z]{2})(?=$|[^a-zA-Z0-9])", "cc:")
                    res = replaceCountryParam(res, "(^|[^a-zA-Z0-9])cc\\.([a-zA-Z]{2})(?=$|[^a-zA-Z0-9])", "cc.")
                    res = replaceCountryParam(res, "(^|[^a-zA-Z0-9])cr\\.([a-zA-Z]{2})(?=$|[^a-zA-Z0-9])", "cr.")
                    res = replaceCountryParam(res, "(^|[^a-zA-Z0-9])cr-([a-zA-Z]{2})(?=$|[^a-zA-Z0-9])", "cr-")
                    res = replaceCountryParam(res, "(^|[^a-zA-Z0-9])cr_([a-zA-Z]{2})(?=$|[^a-zA-Z0-9])", "cr_")
                    res = replaceCountryParam(res, "(^|[^a-zA-Z0-9])region-([a-zA-Z]{2,20})(?=$|[^a-zA-Z0-9])", "region-")
                    res = replaceCountryParam(res, "(^|[^a-zA-Z0-9])region_([a-zA-Z]{2,20})(?=$|[^a-zA-Z0-9])", "region_")
                    res = replaceCountryParam(res, "(^|[^a-zA-Z0-9])region=([a-zA-Z]{2,20})(?=$|[^a-zA-Z0-9])", "region=")
                    res = replaceCountryParam(res, "(^|[^a-zA-Z0-9])geo-([a-zA-Z]{2})(?=$|[^a-zA-Z0-9])", "geo-")
                    res = replaceCountryParam(res, "(^|[^a-zA-Z0-9])geo_([a-zA-Z]{2})(?=$|[^a-zA-Z0-9])", "geo_")
                    res = replaceCountryParam(res, "(^|[^a-zA-Z0-9])geo=([a-zA-Z]{2})(?=$|[^a-zA-Z0-9])", "geo=")
                    res = replaceCountryParam(res, "(^|[^a-zA-Z0-9])area-([a-zA-Z]{2})(?=$|[^a-zA-Z0-9])", "area-")
                    res = replaceCountryParam(res, "(^|[^a-zA-Z0-9])area_([a-zA-Z]{2})(?=$|[^a-zA-Z0-9])", "area_")
                    res = replaceCountryParam(res, "(^|[^a-zA-Z0-9])area=([a-zA-Z]{2})(?=$|[^a-zA-Z0-9])", "area=")
                    res = replaceCountryParam(res, "(^|[^a-zA-Z0-9])loc-([a-zA-Z]{2})(?=$|[^a-zA-Z0-9])", "loc-")
                    res = replaceCountryParam(res, "(^|[^a-zA-Z0-9])loc_([a-zA-Z]{2})(?=$|[^a-zA-Z0-9])", "loc_")
                    res = replaceCountryParam(res, "(^|[^a-zA-Z0-9])loc=([a-zA-Z]{2})(?=$|[^a-zA-Z0-9])", "loc=")
                    res = replaceCountryParam(res, "(^|[^a-zA-Z0-9])c-([a-zA-Z]{2})(?=$|[^a-zA-Z0-9])", "c-")
                    res = replaceCountryParam(res, "(^|[^a-zA-Z0-9])c_([a-zA-Z]{2})(?=$|[^a-zA-Z0-9])", "c_")

                    // Webshare format: username-US-rotate or username-US-1
                    val wsRegex = Regex("-([A-Z]{2})-(rotate|\\d+)(?=$|[^a-zA-Z0-9])")
                    if (wsRegex.containsMatchIn(res)) {
                        res = wsRegex.replace(res) { mr ->
                            val existingCode = mr.groupValues[1]
                            val suffix = mr.groupValues[2]
                            if (com.example.core.CountryPhoneMatcher.countryFromCode(existingCode) != null) {
                                countryTokenApplied = true
                                "-$ccUpper-$suffix"
                            } else {
                                mr.value
                            }
                        }
                    }
                }
            }
            return res
        }
        val newHost = replaceTokens(endpoint.host, isHostField = true)
        val newUser = replaceTokens(endpoint.username, isHostField = false)
        val newPass = replaceTokens(endpoint.password, isHostField = false)
        val resolvedTag = when {
            ccUpper.isNotBlank() && countryTokenApplied -> ccUpper
            ccUpper.isNotBlank() && endpoint.countryTag.equals(ccUpper, ignoreCase = true) -> ccUpper
            ccUpper.isNotBlank() && exitGeoCache[endpointCacheKey(endpoint)]?.first?.countryCode.equals(ccUpper, ignoreCase = true) -> ccUpper
            else -> endpoint.countryTag
        }
        return endpoint.copy(
            host = newHost,
            username = newUser,
            password = newPass,
            countryTag = resolvedTag
        )
    }

    private fun countryMatchScore(endpoint: ProxyEndpoint, ccLower: String): Int {
        if (ccLower.isBlank()) return 0
        val ccUpper = ccLower.uppercase(Locale.US)
        val cachedGeo = exitGeoCache[endpointCacheKey(endpoint)]?.first?.countryCode?.trim()?.uppercase(Locale.US)
        if (cachedGeo == ccUpper) return 100
        if (endpoint.countryTag.equals(ccUpper, ignoreCase = true)) return 90

        val combined = "${endpoint.host} ${endpoint.username} ${endpoint.password}"
        val explicitParam = Regex(
            "(?:^|[^a-zA-Z0-9])(?:country|cc|region|geo|area|loc)[-_=:.]$ccLower(?=$|[^a-zA-Z0-9])|" +
                "(?:^|[^a-zA-Z0-9])cr[._-]$ccLower(?=$|[^a-zA-Z0-9])|" +
                "-${Regex.escape(ccUpper)}-(?:rotate|\\d+)(?=$|[^a-zA-Z0-9])",
            RegexOption.IGNORE_CASE
        )
        if (explicitParam.containsMatchIn(combined)) return 85

        val hostPrefix = Regex("^${Regex.escape(ccLower)}(?:[.-]|$)", RegexOption.IGNORE_CASE)
        if (hostPrefix.containsMatchIn(endpoint.host.trim())) return 75

        val countryName = com.example.core.CountryPhoneMatcher.countryFromCode(ccUpper)?.name.orEmpty()
        if (countryName.isNotBlank() && combined.contains(countryName, ignoreCase = true)) return 70

        if (hasDynamicCountryTemplate(endpoint)) return 60

        val hostWordToken = Regex("(^|[.-])${Regex.escape(ccLower)}([.-]|$)", RegexOption.IGNORE_CASE)
        if (hostWordToken.containsMatchIn(endpoint.host)) return 30
        val upperUserToken = Regex("(^|[^A-Za-z])${Regex.escape(ccUpper)}([^A-Za-z]|$)")
        if (upperUserToken.containsMatchIn(endpoint.username)) return 25
        return 0
    }

    fun pickEndpointForSlot(
        browserSlot: Int,
        primary: ProxyEndpoint,
        pool: List<ProxyEndpoint>
    ): ProxyEndpoint? {
        val validPool = pool.filter { it.isValid }
        if (validPool.isNotEmpty()) {
            return validPool[(browserSlot - 1).coerceAtLeast(0) % validPool.size]
        }
        return primary.takeIf { it.isValid }
    }

    fun pickEndpointForBrowser(
        ipSlotIndex: Int,
        browserKey: String,
        sessionSeed: Int,
        primary: ProxyEndpoint,
        pool: List<ProxyEndpoint>,
        rotationEpoch: Int = 0,
        targetCountry: String? = null
    ): ProxyEndpoint? {
        val validPool = pool.filter { it.isValid }
        val cc = targetCountry?.trim()?.lowercase(Locale.US).orEmpty()
        val matchedPool = if (cc.isNotBlank() && validPool.isNotEmpty()) {
            val scored = validPool.map { it to countryMatchScore(it, cc) }
            val bestScore = scored.maxOfOrNull { it.second } ?: 0
            if (bestScore > 0) {
                scored.filter { it.second == bestScore }.map { it.first }
            } else {
                validPool
            }
        } else {
            validPool
        }
        val base = if (matchedPool.isNotEmpty()) {
            val rotatedIdx = (ipSlotIndex.coerceAtLeast(0) + rotationEpoch.coerceAtLeast(0)) % matchedPool.size
            matchedPool[rotatedIdx]
        } else {
            primary.takeIf { it.isValid }
        } ?: return null
        return resolveEndpointSessionTokens(base, browserKey, sessionSeed, targetCountry)
    }

    suspend fun resolveEndpointForCountry(
        ipSlotIndex: Int,
        browserKey: String,
        sessionSeed: Int,
        primary: ProxyEndpoint,
        pool: List<ProxyEndpoint>,
        rotationEpoch: Int = 0,
        targetCountry: String?
    ): ProxyEndpoint? {
        val validPool = pool.filter { it.isValid }
        val cc = targetCountry?.trim()?.lowercase(Locale.US).orEmpty()
        if (cc.isNotBlank() && validPool.size > 1) {
            val alreadyMatched = validPool.any { countryMatchScore(it, cc) >= 60 }
            if (!alreadyMatched) {
                val now = System.currentTimeMillis()
                val uncached = validPool.filter { ep ->
                    val cached = exitGeoCache[endpointCacheKey(ep)]
                    cached == null || (now - cached.second >= 300_000L)
                }.take(40)
                if (uncached.isNotEmpty()) {
                    withTimeoutOrNull(6_500L) {
                        coroutineScope {
                            uncached.map { ep ->
                                async(Dispatchers.IO) {
                                    runCatching { lookupExitGeoInfo(ep, forceRefresh = false, maxCacheAgeMs = 300_000L) }
                                }
                            }.awaitAll()
                        }
                    }
                }
            }
        }
        return pickEndpointForBrowser(
            ipSlotIndex = ipSlotIndex,
            browserKey = browserKey,
            sessionSeed = sessionSeed,
            primary = primary,
            pool = pool,
            rotationEpoch = rotationEpoch,
            targetCountry = targetCountry
        )
    }

    private fun endpointCacheKey(endpoint: ProxyEndpoint): String =
        "${endpoint.type.name}:${endpoint.host.trim()}:${endpoint.port}:${endpoint.username}:${endpoint.password.hashCode()}"

    suspend fun verifyUpstreamReady(
        endpoint: ProxyEndpoint,
        forceProbe: Boolean = false
    ): Result<Unit> = withContext(Dispatchers.IO) {
        if (!endpoint.isValid) {
            return@withContext Result.failure(IllegalArgumentException("Invalid proxy configuration"))
        }
        val key = endpointCacheKey(endpoint)
        val now = System.currentTimeMillis()
        val cachedAt = verifiedEndpointCache[key]
        if (!forceProbe && cachedAt != null && now - cachedAt < 30_000L) {
            return@withContext Result.success(Unit)
        }
        var probeSock: Socket? = null
        return@withContext try {
            probeSock = connectThroughUpstream(endpoint, "limited.facebook.com", 443, timeoutMs = 5_500)
            verifiedEndpointCache[key] = System.currentTimeMillis()
            Result.success(Unit)
        } catch (firstErr: Exception) {
            runCatching { probeSock?.close() }
            probeSock = null
            // Single quick retry on transient handshake/network glitch
            try {
                probeSock = connectThroughUpstream(endpoint, "limited.facebook.com", 443, timeoutMs = 5_500)
                verifiedEndpointCache[key] = System.currentTimeMillis()
                Result.success(Unit)
            } catch (secondErr: Exception) {
                verifiedEndpointCache.remove(key)
                Result.failure(secondErr)
            }
        } finally {
            runCatching { probeSock?.close() }
        }
    }

    suspend fun preWarm(endpoint: ProxyEndpoint) = withContext(Dispatchers.IO) {
        val resolved = resolveEndpointSessionTokens(endpoint, "warm", 1001)
        if (!resolved.isValid) return@withContext
        ensureLocalServerRunning()
        runCatching { resolveAddressCached(resolved.host.trim()) }
        verifyUpstreamReady(resolved, forceProbe = false)
    }

    fun registerBrowserUserAgent(tabId: Int, userAgent: String, endpoint: ProxyEndpoint?) {
        val cleanUa = userAgent.trim()
        if (cleanUa.isBlank()) return
        val prevUa = tabUserAgents.put(tabId, cleanUa)
        if (prevUa != null && prevUa != cleanUa) {
            userAgentEndpoints.remove(prevUa)
            directTabUserAgents.remove(prevUa)
        }
        if (endpoint != null && endpoint.isValid) {
            directTabUserAgents.remove(cleanUa)
            userAgentEndpoints[cleanUa] = endpoint
        } else {
            userAgentEndpoints.remove(cleanUa)
            directTabUserAgents[cleanUa] = tabId
        }
    }

    fun registerDirectBrowserUserAgent(tabId: Int, userAgent: String) {
        registerBrowserUserAgent(tabId = tabId, userAgent = userAgent, endpoint = null)
    }

    suspend fun activateForTab(
        tabId: Int,
        endpoint: ProxyEndpoint,
        userAgent: String? = null
    ): Boolean = activateAndVerifyForTab(tabId, endpoint, userAgent).success

    suspend fun activateTabProxy(
        tabId: Int,
        endpoint: ProxyEndpoint,
        userAgent: String? = null,
        url: String? = null
    ): Boolean = activateForTab(tabId, endpoint, userAgent)

    suspend fun activateAndVerifyForTab(
        tabId: Int,
        endpoint: ProxyEndpoint,
        userAgent: String? = null,
        countryCode: String? = null
    ): ProxyActivationResult =
        proxyMutationMutex.withLock {
            if (!endpoint.isValid) {
                return@withLock ProxyActivationResult(false, "Proxy configuration is invalid")
            }
            val port = ensureLocalServerRunning()
                ?: return@withLock ProxyActivationResult(false, "Failed to start local proxy relay")

            val verifyRes = verifyUpstreamReady(endpoint, forceProbe = false)
            if (verifyRes.isFailure) {
                val msg = verifyRes.exceptionOrNull()?.localizedMessage ?: "Proxy unreachable"
                return@withLock ProxyActivationResult(false, msg)
            }

            activeTabs[tabId] = endpoint
            val cachedGeoCc = exitGeoCache[endpointCacheKey(endpoint)]?.first?.countryCode?.trim()?.uppercase(Locale.US).orEmpty()
            val resolvedCountry = cachedGeoCc
                .ifBlank { endpoint.countryTag.trim().uppercase(Locale.US) }
                .ifBlank { countryCode?.trim()?.uppercase(Locale.US).orEmpty() }
            if (resolvedCountry.isNotBlank()) {
                tabCountryCodes[tabId] = resolvedCountry
            } else {
                tabCountryCodes.remove(tabId)
            }
            currentUpstream = endpoint
            if (!userAgent.isNullOrBlank()) {
                registerBrowserUserAgent(tabId, userAgent, endpoint)
            }

            if (overrideApplied && serverRunning.get()) {
                return@withLock ProxyActivationResult(true)
            }
            val applied = applyWebViewProxyOverride(port)
            if (!applied) {
                activeTabs.remove(tabId)
                tabCountryCodes.remove(tabId)
                tabUserAgents.remove(tabId)?.let { userAgentEndpoints.remove(it) }
                currentUpstream = activeTabs.values.firstOrNull()
                return@withLock ProxyActivationResult(false, "WebView proxy override unsupported or failed")
            }
            return@withLock ProxyActivationResult(true)
        }

    suspend fun pinTabForSignUp(
        tabId: Int,
        endpoint: ProxyEndpoint,
        userAgent: String? = null,
        countryCode: String? = null,
        durationMs: Long = 12_000L
    ): ProxyActivationResult {
        val res = activateAndVerifyForTab(tabId, endpoint, userAgent, countryCode)
        if (res.success) {
            tabPinnedUntilMs[tabId] = System.currentTimeMillis() + durationMs
            pinnedSignUpUpstream = endpoint
            pinnedSignUpUntilMs = System.currentTimeMillis() + durationMs
            currentUpstream = endpoint
        }
        return res
    }

    suspend fun pinExistingTabIfActive(
        tabId: Int,
        durationMs: Long = 12_000L
    ): ProxyEndpoint? {
        val existing = activeTabs[tabId] ?: return null
        if (!overrideApplied || !serverRunning.get()) return null
        tabPinnedUntilMs[tabId] = System.currentTimeMillis() + durationMs
        pinnedSignUpUpstream = existing
        pinnedSignUpUntilMs = System.currentTimeMillis() + durationMs
        currentUpstream = existing
        return existing
    }

    suspend fun deactivateForTab(tabId: Int) = proxyMutationMutex.withLock {
        val removed = activeTabs.remove(tabId)
        tabCountryCodes.remove(tabId)
        tabPinnedUntilMs.remove(tabId)
        tabUserAgents.remove(tabId)?.let { ua ->
            userAgentEndpoints.remove(ua)
            directTabUserAgents[ua] = tabId
        }
        if (removed != null && pinnedSignUpUpstream == removed) {
            pinnedSignUpUpstream = null
            pinnedSignUpUntilMs = 0L
        }
        if (activeTabs.isEmpty()) {
            currentUpstream = null
            pinnedSignUpUpstream = null
            pinnedSignUpUntilMs = 0L
            if (overrideApplied) {
                clearWebViewProxyOverride()
            }
        } else {
            currentUpstream = activeTabs.values.firstOrNull()
        }
    }

    suspend fun deactivateAll() = proxyMutationMutex.withLock {
        activeTabs.clear()
        tabCountryCodes.clear()
        tabPinnedUntilMs.clear()
        userAgentEndpoints.clear()
        directTabUserAgents.clear()
        tabUserAgents.clear()
        currentUpstream = null
        pinnedSignUpUpstream = null
        pinnedSignUpUntilMs = 0L
        if (overrideApplied) {
            clearWebViewProxyOverride()
        }
        stopLocalServer()
    }

    private fun ensureLocalServerRunning(): Int? {
        synchronized(lock) {
            val existing = serverSocket
            if (existing != null && !existing.isClosed && serverRunning.get() && localPort in 1..65535) {
                return localPort
            }
            return runCatching {
                val ss = ServerSocket(0, 64, InetAddress.getByName("127.0.0.1"))
                serverSocket = ss
                localPort = ss.localPort
                serverRunning.set(true)
                val acceptThread = Thread({
                    acceptLoop(ss)
                }, "rc-local-proxy-$localPort").apply {
                    isDaemon = true
                }
                acceptThread.start()
                localPort
            }.getOrNull()
        }
    }

    private fun stopLocalServer() {
        synchronized(lock) {
            serverRunning.set(false)
            runCatching { serverSocket?.close() }
            serverSocket = null
            localPort = 0
        }
    }

    private suspend fun applyWebViewProxyOverride(port: Int): Boolean {
        if (!runCatching { WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE) }.getOrDefault(false)) {
            return false
        }
        return withContext(Dispatchers.Main) {
            withTimeoutOrNull(2500L) {
                suspendCancellableCoroutine { cont ->
                    runCatching {
                        val config = ProxyConfig.Builder()
                            .addProxyRule("http://127.0.0.1:$port")
                            .addBypassRule("127.0.0.1")
                            .addBypassRule("localhost")
                            .addBypassRule("<local>")
                            .addBypassRule("*.zero-bot.org")
                            .addBypassRule("dongvanfb.net")
                            .build()
                        ProxyController.getInstance().setProxyOverride(
                            config,
                            { runnable -> runnable.run() },
                            {
                                overrideApplied = true
                                if (cont.isActive) cont.resume(true)
                            }
                        )
                    }.onFailure {
                        if (cont.isActive) cont.resume(false)
                    }
                }
            } ?: false
        }
    }

    private suspend fun clearWebViewProxyOverride() {
        if (!runCatching { WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE) }.getOrDefault(false)) {
            overrideApplied = false
            return
        }
        withContext(Dispatchers.Main) {
            withTimeoutOrNull(2000L) {
                suspendCancellableCoroutine { cont ->
                    runCatching {
                        ProxyController.getInstance().clearProxyOverride(
                            { runnable -> runnable.run() },
                            {
                                overrideApplied = false
                                if (cont.isActive) cont.resume(Unit)
                            }
                        )
                    }.onFailure {
                        overrideApplied = false
                        if (cont.isActive) cont.resume(Unit)
                    }
                }
            }
            overrideApplied = false
        }
    }

    internal fun parseGeoIpResponse(jsonBody: String, isDirect: Boolean): ProxyExitInfo? {
        val startIdx = jsonBody.indexOf('{')
        val endIdx = jsonBody.lastIndexOf('}')
        if (startIdx == -1 || endIdx <= startIdx) return null
        val slice = jsonBody.substring(startIdx, endIdx + 1)
        return runCatching {
            val obj = org.json.JSONObject(slice)
            val ip = obj.optString("ip").ifBlank { obj.optString("query") }.trim()
            if (ip.isBlank()) return@runCatching null
            val rawCountry = obj.optString("country").trim()
            val rawCode = obj.optString("country_code")
                .ifBlank { obj.optString("countryCode") }
                .trim()
            val countryCode = when {
                rawCode.isNotBlank() -> rawCode.uppercase(Locale.US)
                rawCountry.length == 2 && rawCountry.all { it.isLetter() } -> rawCountry.uppercase(Locale.US)
                else -> ""
            }
            val countryName = when {
                rawCountry.length > 2 -> rawCountry
                countryCode.length == 2 -> Locale("", countryCode).getDisplayCountry(Locale.ENGLISH)
                else -> ""
            }
            ProxyExitInfo(
                ip = ip,
                countryName = countryName,
                countryCode = countryCode,
                isDirect = isDirect
            )
        }.getOrNull()
    }

    private fun fetchHttpsJsonThroughEndpoint(
        endpoint: ProxyEndpoint?,
        host: String,
        path: String
    ): String? {
        var baseSock: Socket? = null
        var sslSock: SSLSocket? = null
        return try {
            baseSock = if (endpoint != null && endpoint.isValid) {
                connectThroughUpstream(endpoint, host, 443, timeoutMs = 4_500)
            } else {
                openConfiguredUpstreamSocket(host, 443, timeoutMs = 4_500)
            }
            sslSock = (SSLSocketFactory.getDefault() as SSLSocketFactory).createSocket(
                baseSock,
                host,
                443,
                true
            ) as SSLSocket
            sslSock.soTimeout = 4_500
            sslSock.startHandshake()

            val req = "GET $path HTTP/1.0\r\n" +
                "Host: $host\r\n" +
                "User-Agent: curl/8.4.0\r\n" +
                "Accept: application/json\r\n" +
                "Connection: close\r\n\r\n"
            val out = sslSock.getOutputStream()
            out.write(req.toByteArray(Charsets.US_ASCII))
            out.flush()

            val rawIn = BufferedInputStream(sslSock.getInputStream(), 8 * 1024)
            readHttpHeaderBlock(rawIn) ?: return null
            val buf = ByteArray(4 * 1024)
            val baos = java.io.ByteArrayOutputStream()
            while (baos.size() < 32_768) {
                val r = rawIn.read(buf)
                if (r <= 0) break
                baos.write(buf, 0, r)
            }
            baos.toString(Charsets.UTF_8.name())
        } catch (_: Exception) {
            null
        } finally {
            runCatching { sslSock?.close() }
            runCatching { baseSock?.close() }
        }
    }

    suspend fun lookupExitGeoInfo(
        endpoint: ProxyEndpoint?,
        forceRefresh: Boolean = false,
        maxCacheAgeMs: Long = 60_000L
    ): ProxyExitInfo? = withContext(Dispatchers.IO) {
        val validEndpoint = endpoint?.takeIf { it.isValid }
        val isDirect = validEndpoint == null
        val cacheKey = if (validEndpoint != null) endpointCacheKey(validEndpoint) else "direct"
        val now = System.currentTimeMillis()
        if (!forceRefresh) {
            val cached = exitGeoCache[cacheKey]
            if (cached != null && now - cached.second < maxCacheAgeMs) {
                return@withContext cached.first
            }
        }

        val result = withTimeoutOrNull(6_000L) {
            val providers = listOf(
                "ipwho.is" to "/",
                "ipinfo.io" to "/json",
                "api.country.is" to "/"
            )
            var found: ProxyExitInfo? = null
            for ((host, path) in providers) {
                val body = fetchHttpsJsonThroughEndpoint(validEndpoint, host, path)
                if (!body.isNullOrBlank()) {
                    val parsed = parseGeoIpResponse(body, isDirect = isDirect)
                    if (parsed != null && parsed.ip.isNotBlank()) {
                        found = parsed
                        break
                    }
                }
            }
            if (found == null && validEndpoint != null) {
                val resolvedIp = runCatching {
                    resolveAddressCached(validEndpoint.host.trim()).hostAddress.orEmpty()
                }.getOrDefault("")
                if (resolvedIp.isNotBlank()) {
                    found = ProxyExitInfo(ip = resolvedIp, isDirect = false)
                }
            }
            found
        }
        if (result != null) {
            exitGeoCache[cacheKey] = result to System.currentTimeMillis()
        }
        result
    }

    suspend fun testProxyConnection(endpoint: ProxyEndpoint): Result<String> = withContext(Dispatchers.IO) {
        val resolved = resolveEndpointSessionTokens(endpoint, "test", 7777)
        if (!resolved.isValid) {
            return@withContext Result.failure(IllegalArgumentException("Enter valid proxy (e.g. ip:port:user:pass)"))
        }
        var upstream: Socket? = null
        try {
            val start = System.currentTimeMillis()
            val cleanHost = resolved.host.trim()
            val cacheKey = "$cleanHost:${resolved.port}"
            upstream = connectThroughUpstream(resolved, "limited.facebook.com", 443, timeoutMs = 8_000)
            val elapsed = (System.currentTimeMillis() - start).coerceAtLeast(1L)
            val transportLabel = if (resolved.type == ProxyProtocol.HTTPS && httpsPlainFallbackHosts[cacheKey] == true) {
                "HTTP Tunnel"
            } else {
                resolved.type.label
            }
            val exitInfo = lookupExitGeoInfo(resolved, forceRefresh = true)
            val geoSuffix = exitInfo?.formatLabel()?.takeIf { it.isNotBlank() }?.let { " • $it" }.orEmpty()
            Result.success("Connected via $transportLabel (${elapsed}ms)$geoSuffix")
        } catch (e: Exception) {
            Result.failure(Exception(e.localizedMessage ?: "Proxy connection failed"))
        } finally {
            runCatching { upstream?.close() }
        }
    }

    private fun resolveAddressCached(host: String): InetAddress {
        val now = System.currentTimeMillis()
        val cached = resolvedHostCache[host]
        if (cached != null && now - cached.second < 60_000L) {
            return cached.first
        }
        val addr = InetAddress.getByName(host)
        resolvedHostCache[host] = addr to now
        return addr
    }

    private fun openConfiguredUpstreamSocket(host: String, port: Int, timeoutMs: Int): Socket {
        val addr = resolveAddressCached(host)
        return Socket().apply {
            receiveBufferSize = 65_536
            sendBufferSize = 65_536
            tcpNoDelay = true
            keepAlive = true
            connect(InetSocketAddress(addr, port), timeoutMs)
            soTimeout = 60_000
        }
    }

    private fun acceptLoop(ss: ServerSocket) {
        while (serverRunning.get() && !ss.isClosed) {
            try {
                val client = ss.accept()
                relayExecutor.execute { handleLocalClient(client) }
            } catch (_: Exception) {
                if (!serverRunning.get() || ss.isClosed) break
            }
        }
    }

    private fun handleLocalClient(client: Socket) {
        var upstream: Socket? = null
        try {
            client.soTimeout = 30_000
            client.tcpNoDelay = true
            client.receiveBufferSize = 65_536
            client.sendBufferSize = 65_536
            val clientIn = BufferedInputStream(client.getInputStream(), 32 * 1024)
            val clientOut = client.getOutputStream()

            val headerBlock = readHttpHeaderBlock(clientIn) ?: return
            val lines = headerBlock.split("\r\n").filter { it.isNotEmpty() }
            if (lines.isEmpty()) return

            val requestLineParts = lines[0].split(' ')
            if (requestLineParts.size < 2) return
            val method = requestLineParts[0].uppercase(Locale.US)
            val targetRaw = requestLineParts[1]
            val userAgentHeader = lines
                .firstOrNull { it.lowercase(Locale.US).startsWith("user-agent:") }
                ?.substringAfter(':')
                ?.trim()

            val endpoint = resolveUpstreamForRequest(userAgentHeader)
            if (method == "CONNECT") {
                val (targetHost, targetPort) = parseHostPort(targetRaw, 443)
                if (targetHost.isBlank()) return
                upstream = if (endpoint != null && endpoint.isValid) {
                    connectThroughUpstream(endpoint, targetHost, targetPort, timeoutMs = 8_000)
                } else {
                    openConfiguredUpstreamSocket(targetHost, targetPort, 8_000)
                }
                clientOut.write("HTTP/1.1 200 Connection Established\r\nProxy-Agent: RC-InApp-Proxy\r\n\r\n".toByteArray(Charsets.US_ASCII))
                clientOut.flush()
                client.soTimeout = 60_000
                relayBidirectional(client, clientIn, clientOut, upstream)
            } else {
                // Plain HTTP request fallback
                val hostHeader = lines.firstOrNull { it.lowercase(Locale.US).startsWith("host:") }
                    ?.substringAfter(':')?.trim().orEmpty()
                val uriHostPort = if (targetRaw.startsWith("http://", ignoreCase = true)) {
                    targetRaw.substring(7).substringBefore('/')
                } else {
                    hostHeader
                }
                val (targetHost, targetPort) = parseHostPort(uriHostPort, 80)
                if (targetHost.isBlank()) return
                val cleanEpHost = endpoint?.host?.trim().orEmpty()
                val usePlainHttpProxy = endpoint != null && endpoint.isValid && (
                    endpoint.type == ProxyProtocol.HTTP ||
                        (endpoint.type == ProxyProtocol.HTTPS && httpsPlainFallbackHosts["$cleanEpHost:${endpoint.port}"] == true)
                    )
                upstream = if (usePlainHttpProxy && endpoint != null) {
                    openConfiguredUpstreamSocket(cleanEpHost, endpoint.port, 8_000).also { up ->
                        val upOut = up.getOutputStream()
                        val modifiedHeaders = buildString {
                            append(lines[0]).append("\r\n")
                            for (i in 1 until lines.size) {
                                val l = lines[i]
                                if (!l.lowercase(Locale.US).startsWith("proxy-connection:") &&
                                    !l.lowercase(Locale.US).startsWith("proxy-authorization:")
                                ) {
                                    append(l).append("\r\n")
                                }
                            }
                            if (endpoint.username.isNotBlank()) {
                                val creds = Base64.encodeToString(
                                    "${endpoint.username}:${endpoint.password}".toByteArray(Charsets.UTF_8),
                                    Base64.NO_WRAP
                                )
                                append("Proxy-Authorization: Basic ").append(creds).append("\r\n")
                            }
                            append("Connection: close\r\n\r\n")
                        }
                        upOut.write(modifiedHeaders.toByteArray(Charsets.US_ASCII))
                        upOut.flush()
                    }
                } else if (endpoint != null && endpoint.isValid) {
                    connectThroughUpstream(endpoint, targetHost, targetPort, timeoutMs = 8_000).also { up ->
                        val path = if (targetRaw.startsWith("http://", ignoreCase = true)) {
                            "/" + targetRaw.substring(7).substringAfter('/', "")
                        } else {
                            targetRaw
                        }
                        val rebuilt = buildString {
                            append("$method $path ${requestLineParts.getOrElse(2) { "HTTP/1.1" }}\r\n")
                            for (i in 1 until lines.size) {
                                val l = lines[i]
                                if (!l.lowercase(Locale.US).startsWith("proxy-")) {
                                    append(l).append("\r\n")
                                }
                            }
                            append("\r\n")
                        }
                        up.getOutputStream().write(rebuilt.toByteArray(Charsets.US_ASCII))
                        up.getOutputStream().flush()
                    }
                } else {
                    openConfiguredUpstreamSocket(targetHost, targetPort, 8_000).also { up ->
                        val rebuilt = "$headerBlock\r\n\r\n"
                        up.getOutputStream().write(rebuilt.toByteArray(Charsets.US_ASCII))
                        up.getOutputStream().flush()
                    }
                }
                client.soTimeout = 60_000
                relayBidirectional(client, clientIn, clientOut, upstream)
            }
        } catch (_: Exception) {
        } finally {
            runCatching { upstream?.close() }
            runCatching { client.close() }
        }
    }

    private fun resolveUpstreamForRequest(userAgentHeader: String?): ProxyEndpoint? {
        if (!userAgentHeader.isNullOrBlank()) {
            userAgentEndpoints[userAgentHeader]?.let { return it }
            val matchedBySubstr = userAgentEndpoints.entries.firstOrNull { (ua, _) ->
                userAgentHeader == ua || ua.contains(userAgentHeader) || userAgentHeader.contains(ua)
            }?.value
            if (matchedBySubstr != null) return matchedBySubstr
            if (directTabUserAgents.containsKey(userAgentHeader) ||
                directTabUserAgents.keys.any { ua ->
                    userAgentHeader == ua || ua.contains(userAgentHeader) || userAgentHeader.contains(ua)
                }
            ) {
                return null
            }
        }
        val now = System.currentTimeMillis()
        val mainCandidates = activeTabs.entries
            .asSequence()
            .filter { it.key > 0 && it.value.isValid }
            .sortedBy { it.key }
            .map { it.value }
            .toList()
        if (mainCandidates.isNotEmpty()) {
            val distinctMain = mainCandidates.distinctBy { endpointCacheKey(it) }
            if (distinctMain.size > 1) {
                val idx = (roundRobinEndpointIndex.getAndIncrement() and 0x7FFFFFFF) % distinctMain.size
                return distinctMain[idx]
            }
            return distinctMain.first()
        }
        val checkerCandidates = activeTabs.entries
            .asSequence()
            .filter { it.value.isValid }
            .sortedBy { it.key }
            .map { it.value }
            .distinctBy { endpointCacheKey(it) }
            .toList()
        if (checkerCandidates.isNotEmpty()) {
            val idx = (roundRobinEndpointIndex.getAndIncrement() and 0x7FFFFFFF) % checkerCandidates.size
            return checkerCandidates[idx]
        }
        val pinned = pinnedSignUpUpstream
        if (pinned != null && now <= pinnedSignUpUntilMs) {
            return pinned
        }
        return currentUpstream
    }

    private fun connectThroughUpstream(
        endpoint: ProxyEndpoint,
        targetHost: String,
        targetPort: Int,
        timeoutMs: Int
    ): Socket {
        val cleanHost = endpoint.host.trim()
        val cacheKey = "$cleanHost:${endpoint.port}"
        return when (endpoint.type) {
            ProxyProtocol.HTTP -> {
                val sock = openConfiguredUpstreamSocket(cleanHost, endpoint.port, timeoutMs)
                try {
                    performHttpConnectHandshake(sock, targetHost, targetPort, endpoint.username, endpoint.password)
                    sock
                } catch (e: Exception) {
                    runCatching { sock.close() }
                    throw e
                }
            }
            ProxyProtocol.HTTPS -> {
                // Most commercial HTTP/HTTPS proxies accept plain HTTP CONNECT on the proxy port to tunnel HTTPS.
                // Try TLS proxy-socket first unless already known to speak plain HTTP CONNECT; fall back automatically on TLS header mismatch.
                if (httpsPlainFallbackHosts[cacheKey] == true) {
                    val plainSock = openConfiguredUpstreamSocket(cleanHost, endpoint.port, timeoutMs)
                    try {
                        performHttpConnectHandshake(plainSock, targetHost, targetPort, endpoint.username, endpoint.password)
                        return plainSock
                    } catch (e: Exception) {
                        runCatching { plainSock.close() }
                        throw e
                    }
                }
                val baseSock = openConfiguredUpstreamSocket(cleanHost, endpoint.port, timeoutMs)
                var sslSock: SSLSocket? = null
                try {
                    sslSock = (SSLSocketFactory.getDefault() as SSLSocketFactory).createSocket(
                        baseSock,
                        cleanHost,
                        endpoint.port,
                        true
                    ) as SSLSocket
                    sslSock.soTimeout = minOf(timeoutMs, 5_000)
                    sslSock.startHandshake()
                    sslSock.soTimeout = 60_000
                    performHttpConnectHandshake(sslSock, targetHost, targetPort, endpoint.username, endpoint.password)
                    sslSock
                } catch (tlsErr: IOException) {
                    runCatching { sslSock?.close() }
                    runCatching { baseSock.close() }
                    val plainSock = openConfiguredUpstreamSocket(cleanHost, endpoint.port, timeoutMs)
                    try {
                        performHttpConnectHandshake(plainSock, targetHost, targetPort, endpoint.username, endpoint.password)
                        httpsPlainFallbackHosts[cacheKey] = true
                        plainSock
                    } catch (plainErr: Exception) {
                        runCatching { plainSock.close() }
                        throw tlsErr
                    }
                } catch (e: Exception) {
                    runCatching { sslSock?.close() }
                    runCatching { baseSock.close() }
                    throw e
                }
            }
            ProxyProtocol.SOCKS5 -> {
                val sock = openConfiguredUpstreamSocket(cleanHost, endpoint.port, timeoutMs)
                try {
                    performSocks5Handshake(sock, targetHost, targetPort, endpoint.username, endpoint.password)
                    sock
                } catch (e: Exception) {
                    runCatching { sock.close() }
                    throw e
                }
            }
        }
    }

    private fun performHttpConnectHandshake(
        sock: Socket,
        targetHost: String,
        targetPort: Int,
        username: String,
        password: String
    ) {
        val out = sock.getOutputStream()
        val req = buildString {
            append("CONNECT $targetHost:$targetPort HTTP/1.1\r\n")
            append("Host: $targetHost:$targetPort\r\n")
            if (username.isNotBlank()) {
                val creds = Base64.encodeToString(
                    "$username:$password".toByteArray(Charsets.UTF_8),
                    Base64.NO_WRAP
                )
                append("Proxy-Authorization: Basic $creds\r\n")
            }
            append("Proxy-Connection: Keep-Alive\r\n\r\n")
        }
        out.write(req.toByteArray(Charsets.US_ASCII))
        out.flush()

        val respHeader = readHttpHeaderBlockRaw(sock.getInputStream())
            ?: throw EOFException("Upstream proxy closed connection")
        val statusLine = respHeader.lineSequence().firstOrNull().orEmpty()
        val statusCode = statusLine.split(' ').getOrNull(1)?.toIntOrNull() ?: 0
        if (statusCode !in 200..299) {
            throw IllegalStateException("Proxy rejected tunnel ($statusLine)")
        }
    }

    private fun performSocks5Handshake(
        sock: Socket,
        targetHost: String,
        targetPort: Int,
        username: String,
        password: String
    ) {
        val input = sock.getInputStream()
        val output = sock.getOutputStream()
        val hasAuth = username.isNotBlank() || password.isNotBlank()

        if (hasAuth) {
            output.write(byteArrayOf(0x05, 0x02, 0x00, 0x02))
        } else {
            output.write(byteArrayOf(0x05, 0x01, 0x00))
        }
        output.flush()

        val methodResp = ByteArray(2)
        readExact(input, methodResp)
        if (methodResp[0].toInt() != 0x05) {
            throw IllegalStateException("Invalid SOCKS5 greeting")
        }
        val chosenMethod = methodResp[1].toInt() and 0xFF
        when (chosenMethod) {
            0x00 -> Unit
            0x02 -> {
                val userBytes = username.toByteArray(Charsets.UTF_8).take(255).toByteArray()
                val passBytes = password.toByteArray(Charsets.UTF_8).take(255).toByteArray()
                val authPkt = ByteArray(3 + userBytes.size + passBytes.size)
                authPkt[0] = 0x01
                authPkt[1] = userBytes.size.toByte()
                System.arraycopy(userBytes, 0, authPkt, 2, userBytes.size)
                authPkt[2 + userBytes.size] = passBytes.size.toByte()
                System.arraycopy(passBytes, 0, authPkt, 3 + userBytes.size, passBytes.size)
                output.write(authPkt)
                output.flush()

                val authResp = ByteArray(2)
                readExact(input, authResp)
                if (authResp[1].toInt() != 0x00) {
                    throw IllegalStateException("SOCKS5 authentication failed")
                }
            }
            else -> throw IllegalStateException("SOCKS5 auth method unsupported (0x${chosenMethod.toString(16)})")
        }

        val hostBytes = targetHost.toByteArray(Charsets.UTF_8)
        if (hostBytes.size > 255) throw IllegalArgumentException("Host name too long")
        val req = ByteArray(7 + hostBytes.size)
        req[0] = 0x05 // VER
        req[1] = 0x01 // CONNECT
        req[2] = 0x00 // RSV
        req[3] = 0x03 // DOMAINNAME
        req[4] = hostBytes.size.toByte()
        System.arraycopy(hostBytes, 0, req, 5, hostBytes.size)
        req[5 + hostBytes.size] = ((targetPort ushr 8) and 0xFF).toByte()
        req[6 + hostBytes.size] = (targetPort and 0xFF).toByte()
        output.write(req)
        output.flush()

        val head = ByteArray(4)
        readExact(input, head)
        if (head[1].toInt() != 0x00) {
            throw IllegalStateException("SOCKS5 CONNECT error code ${head[1].toInt() and 0xFF}")
        }
        when (head[3].toInt() and 0xFF) {
            0x01 -> readExact(input, ByteArray(6)) // IPv4 + port
            0x04 -> readExact(input, ByteArray(18)) // IPv6 + port
            0x03 -> {
                val lenByte = ByteArray(1)
                readExact(input, lenByte)
                val len = lenByte[0].toInt() and 0xFF
                readExact(input, ByteArray(len + 2))
            }
            else -> throw IllegalStateException("Unknown SOCKS5 address type")
        }
    }

    private fun relayBidirectional(
        client: Socket,
        clientIn: InputStream,
        clientOut: OutputStream,
        upstream: Socket
    ) {
        val upIn = upstream.getInputStream()
        val upOut = upstream.getOutputStream()

        val pumpUpToClient = relayExecutor.submit {
            try {
                copyStream(upIn, clientOut)
            } catch (_: Exception) {
            } finally {
                runCatching { client.shutdownOutput() }
            }
        }
        try {
            copyStream(clientIn, upOut)
        } catch (_: Exception) {
        } finally {
            runCatching { upstream.shutdownOutput() }
        }
        runCatching { pumpUpToClient.get() }
    }

    private fun copyStream(input: InputStream, output: OutputStream) {
        val buf = ByteArray(64 * 1024)
        while (true) {
            val read = input.read(buf)
            if (read <= 0) break
            output.write(buf, 0, read)
            output.flush()
        }
    }

    private fun readHttpHeaderBlock(input: BufferedInputStream): String? {
        val sb = StringBuilder()
        var prev3 = 0
        var prev2 = 0
        var prev1 = 0
        while (sb.length < 16_384) {
            val b = input.read()
            if (b == -1) return null
            sb.append(b.toChar())
            if (prev3 == '\r'.code && prev2 == '\n'.code && prev1 == '\r'.code && b == '\n'.code) {
                return sb.toString().dropLast(4)
            }
            prev3 = prev2
            prev2 = prev1
            prev1 = b
        }
        return null
    }

    private fun readHttpHeaderBlockRaw(input: InputStream): String? {
        val sb = StringBuilder()
        var prev3 = 0
        var prev2 = 0
        var prev1 = 0
        while (sb.length < 16_384) {
            val b = input.read()
            if (b == -1) return null
            sb.append(b.toChar())
            if (prev3 == '\r'.code && prev2 == '\n'.code && prev1 == '\r'.code && b == '\n'.code) {
                return sb.toString().dropLast(4)
            }
            prev3 = prev2
            prev2 = prev1
            prev1 = b
        }
        return null
    }

    private fun readExact(input: InputStream, buf: ByteArray) {
        var offset = 0
        while (offset < buf.size) {
            val r = input.read(buf, offset, buf.size - offset)
            if (r < 0) throw EOFException("Unexpected EOF")
            offset += r
        }
    }

    private fun parseHostPort(raw: String, defaultPort: Int): Pair<String, Int> {
        val clean = raw.trim()
        if (clean.startsWith("[")) {
            val end = clean.indexOf(']')
            if (end > 1) {
                val h = clean.substring(1, end)
                val p = clean.substring(end + 1).removePrefix(":").toIntOrNull() ?: defaultPort
                return h to p
            }
        }
        val idx = clean.lastIndexOf(':')
        return if (idx > 0) {
            clean.substring(0, idx).trim() to (clean.substring(idx + 1).trim().toIntOrNull() ?: defaultPort)
        } else {
            clean to defaultPort
        }
    }
}
