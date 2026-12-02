package com.example.data.remote

import com.example.data.model.ApiHealthInfo
import com.example.data.model.BalanceData
import com.example.data.model.LiveFeedItem
import com.example.data.model.LiveServiceInfo
import com.example.data.model.NoticeFetchData
import com.example.data.model.NoticeItem
import com.example.data.model.NumberRequestData
import com.example.data.model.OtpData
import com.example.data.model.OtpHistoryItem
import com.example.data.model.RangeInfo
import com.example.data.model.RcHubResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.ResponseBody
import okhttp3.logging.HttpLoggingInterceptor
import org.json.JSONArray
import org.json.JSONObject
import retrofit2.Response
import retrofit2.Retrofit
import java.util.concurrent.TimeUnit

class RcHubRepository {

    private val getNumPaceMutex = Mutex()
    @Volatile
    private var lastGetNumAtMs: Long = 0L

    private val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        .proxy(java.net.Proxy.NO_PROXY)
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .addInterceptor(HttpLoggingInterceptor().apply {
            level = HttpLoggingInterceptor.Level.BASIC
        })
        .build()

    private val api: RcHubApiService = Retrofit.Builder()
        .baseUrl(com.example.core.AppConfigSync.resolveBaseEndpoint().trimEnd('/') + "/")
        .client(okHttpClient)
        .build()
        .create(RcHubApiService::class.java)

    private fun buildUrl(baseUrl: String, path: String): String {
        com.example.core.AppConfigSync.verifyActiveChain()
        val cleanBase = baseUrl.trim().trimEnd('/')
        val cleanPath = path.trimStart('/')
        return if (cleanPath.isEmpty()) "$cleanBase/" else "$cleanBase/$cleanPath"
    }

    private fun authHeaders(apiKey: String): Map<String, String> {
        com.example.core.AppConfigSync.verifyActiveChain()
        val key = apiKey.trim()
        return mapOf(
            "mauthapi" to key,
            "X-RCHUB-KEY" to key,
            "X-API-Key" to key
        )
    }

    suspend fun checkHealth(baseUrl: String): RcHubResult<ApiHealthInfo> = withContext(Dispatchers.IO) {
        try {
            val response = api.getHealth(buildUrl(baseUrl, ""))
            val raw = response.body()?.string() ?: response.errorBody()?.string().orEmpty()
            if (response.isSuccessful) {
                val json = runCatching { JSONObject(raw) }.getOrNull()
                val dataObj = json?.optJSONObject("data")
                val service = dataObj?.optString("service")
                    ?: json?.optString("service")
                    ?: "TGZ / RCHUB"
                val msg = json?.optString("message", "API Online").orEmpty().ifBlank { "API Online" }
                RcHubResult.Success(ApiHealthInfo(online = true, service = service, message = msg))
            } else {
                RcHubResult.Error(response.code(), "error", "HTTP ${response.code()}: ${raw.take(120)}")
            }
        } catch (e: Exception) {
            RcHubResult.Error(0, "network_error", e.localizedMessage ?: "Network error")
        }
    }

    suspend fun fetchBalance(baseUrl: String, apiKey: String): RcHubResult<BalanceData> =
        callWithFallback(
            apiKey = apiKey,
            primaryCall = { api.getGeneric(buildUrl(baseUrl, "balance"), authHeaders(apiKey)) },
            fallbackCall = { api.getGeneric(buildUrl(baseUrl, "account/balance"), authHeaders(apiKey)) }
        ).let { result ->
            when (result) {
                is RcHubResult.Success -> {
                    val data = result.data.optJSONObject("data") ?: result.data
                    RcHubResult.Success(
                        BalanceData(
                            userId = data.optLong("user_id", 0L),
                            balance = data.optDouble("balance", 0.0),
                            totalOtps = data.optInt("total_otps", 0),
                            currency = data.optString("currency", "TK").ifBlank { "TK" }
                        ),
                        result.message,
                        result.status
                    )
                }
                is RcHubResult.Error -> result
                is RcHubResult.OutOfStock -> result
                is RcHubResult.Waiting -> result
            }
        }

    suspend fun requestNumber(
        baseUrl: String,
        apiKey: String,
        range: String,
        callbackUrl: String? = null
    ): RcHubResult<NumberRequestData> {
        val cleanedRange = range.trim()
        if (cleanedRange.isEmpty()) {
            return RcHubResult.Error(400, "bad_request", "Please enter a Range first")
        }
        val payload = JSONObject().apply {
            put("range", cleanedRange)
            if (!callbackUrl.isNullOrBlank()) put("callback_url", callbackUrl.trim())
        }.toString()
        val requestBody = payload.toRequestBody("application/json; charset=utf-8".toMediaType())

        var lastError: RcHubResult.Error? = null
        for (attempt in 0..2) {
            getNumPaceMutex.withLock {
                val now = System.currentTimeMillis()
                val elapsed = now - lastGetNumAtMs
                val minGapMs = 280L
                if (elapsed in 0 until minGapMs) {
                    delay(minGapMs - elapsed)
                }
                lastGetNumAtMs = System.currentTimeMillis()
            }

            val rawRes = callWithFallback(
                apiKey = apiKey,
                primaryCall = { api.postGeneric(buildUrl(baseUrl, "getnum"), authHeaders(apiKey), requestBody) },
                fallbackCall = { api.postGeneric(buildUrl(baseUrl, "number/request"), authHeaders(apiKey), requestBody) }
            )
            when (rawRes) {
                is RcHubResult.Success -> {
                    val data = rawRes.data.optJSONObject("data") ?: rawRes.data
                    return RcHubResult.Success(
                        NumberRequestData(
                            fullNumber = data.optString("full_number", ""),
                            nationalNumber = data.optString("national_number", ""),
                            noPlusNumber = data.optString("no_plus_number", ""),
                            country = data.optString("country", ""),
                            operatorName = data.optString("operator", "")
                        ),
                        rawRes.message,
                        rawRes.status
                    )
                }
                is RcHubResult.OutOfStock -> return rawRes
                is RcHubResult.Waiting -> return rawRes
                is RcHubResult.Error -> {
                    val isTransient = rawRes.code in setOf(0, 408, 429, 500, 502, 503, 504) ||
                        rawRes.status in setOf("network_error", "empty_response", "invalid_json")
                    if (!isTransient || attempt >= 2) {
                        return rawRes
                    }
                    lastError = rawRes
                    delay(550L * (attempt + 1))
                }
            }
        }
        return lastError ?: RcHubResult.Error(0, "network_error", "Failed to request number")
    }

    suspend fun pollOtp(
        baseUrl: String,
        apiKey: String,
        number: String,
        waitSeconds: Int = 25
    ): RcHubResult<OtpData> {
        val queries = mapOf(
            "number" to number,
            "wait" to waitSeconds.coerceIn(0, 30).toString()
        )
        return callWithFallback(
            apiKey = apiKey,
            primaryCall = { api.getGeneric(buildUrl(baseUrl, "otp"), authHeaders(apiKey), queries) },
            fallbackCall = { api.getGeneric(buildUrl(baseUrl, "number/otp"), authHeaders(apiKey), queries) }
        ).let { result ->
            when (result) {
                is RcHubResult.Success -> {
                    val data = result.data.optJSONObject("data")
                    if (data != null && data.optString("otp", "").isNotBlank()) {
                        RcHubResult.Success(
                            OtpData(
                                number = data.optString("number", number),
                                otp = data.optString("otp", ""),
                                message = data.optString("message", ""),
                                service = data.optString("service", data.optString("sid", "")),
                                range = data.optString("range", ""),
                                time = data.optLong("time", System.currentTimeMillis())
                            ),
                            result.message,
                            result.status
                        )
                    } else {
                        RcHubResult.Waiting(result.message.ifBlank { "Waiting for OTP..." })
                    }
                }
                is RcHubResult.Error -> result
                is RcHubResult.OutOfStock -> result
                is RcHubResult.Waiting -> result
            }
        }
    }

    suspend fun fetchOtpHistory(baseUrl: String, apiKey: String): RcHubResult<List<OtpHistoryItem>> =
        callWithFallback(
            apiKey = apiKey,
            primaryCall = { api.getGeneric(buildUrl(baseUrl, "success-otp"), authHeaders(apiKey)) },
            fallbackCall = { api.getGeneric(buildUrl(baseUrl, "otp/history"), authHeaders(apiKey)) }
        ).let { result ->
            when (result) {
                is RcHubResult.Success -> {
                    val dataObj = result.data.optJSONObject("data")
                    val arr = dataObj?.optJSONArray("otps")
                        ?: result.data.optJSONArray("otps")
                        ?: result.data.optJSONArray("data")
                        ?: JSONArray()
                    val list = buildList {
                        for (i in 0 until arr.length()) {
                            val obj = arr.optJSONObject(i) ?: continue
                            add(
                                OtpHistoryItem(
                                    otpId = obj.optString("otp_id", "${i}_${obj.optLong("time")}"),
                                    number = obj.optString("number", ""),
                                    message = obj.optString("message", ""),
                                    time = obj.optLong("time", 0L),
                                    otp = obj.optString("otp", ""),
                                    service = obj.optString("service", obj.optString("sid", "FACEBOOK"))
                                )
                            )
                        }
                    }
                    RcHubResult.Success(list, result.message, result.status)
                }
                is RcHubResult.Error -> result
                is RcHubResult.OutOfStock -> result
                is RcHubResult.Waiting -> result
            }
        }

    suspend fun fetchLiveRanges(
        baseUrl: String,
        apiKey: String,
        service: String = "facebook",
        limit: Int = 30
    ): RcHubResult<List<RangeInfo>> =
        callWithFallback(
            apiKey = apiKey,
            primaryCall = {
                api.getGeneric(
                    buildUrl(baseUrl, "hot-ranges"),
                    authHeaders(apiKey),
                    mapOf("service" to service, "limit" to limit.toString())
                )
            },
            fallbackCall = {
                api.getGeneric(
                    buildUrl(baseUrl, "range/live"),
                    authHeaders(apiKey),
                    mapOf("service" to service, "limit" to limit.toString())
                )
            }
        ).let { result ->
            parseRangeListResult(result)
        }

    suspend fun fetchRangeList(
        baseUrl: String,
        apiKey: String,
        service: String? = "facebook"
    ): RcHubResult<List<RangeInfo>> {
        val queries = if (service.isNullOrBlank()) emptyMap() else mapOf("service" to service)
        return callWithFallback(
            apiKey = apiKey,
            primaryCall = { api.getGeneric(buildUrl(baseUrl, "ranges"), authHeaders(apiKey), queries) },
            fallbackCall = { api.getGeneric(buildUrl(baseUrl, "range/list"), authHeaders(apiKey), queries) }
        ).let { result ->
            parseRangeListResult(result)
        }
    }

    private fun parseRangeListResult(result: RcHubResult<JSONObject>): RcHubResult<List<RangeInfo>> {
        return when (result) {
            is RcHubResult.Success -> {
                val dataObj = result.data.optJSONObject("data")
                val arr = dataObj?.optJSONArray("ranges")
                    ?: result.data.optJSONArray("ranges")
                    ?: result.data.optJSONArray("data")
                    ?: JSONArray()
                val items = buildList {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        add(
                            RangeInfo(
                                range = obj.optString("range", ""),
                                provider = obj.optString("provider", ""),
                                rate = obj.optDouble("rate", 0.0),
                                hits = obj.optInt("hits", 0),
                                highTraffic = obj.optBoolean("high_traffic", false),
                                lastAt = obj.optLong("last_at", 0L)
                            )
                        )
                    }
                }
                RcHubResult.Success(items, result.message, result.status)
            }
            is RcHubResult.Error -> result
            is RcHubResult.OutOfStock -> result
            is RcHubResult.Waiting -> result
        }
    }

    suspend fun fetchLiveServices(baseUrl: String, apiKey: String): RcHubResult<List<LiveServiceInfo>> =
        callWithFallback(
            apiKey = apiKey,
            primaryCall = { api.getGeneric(buildUrl(baseUrl, "liveaccess"), authHeaders(apiKey)) },
            fallbackCall = { api.getGeneric(buildUrl(baseUrl, "service/live"), authHeaders(apiKey)) }
        ).let { result ->
            when (result) {
                is RcHubResult.Success -> {
                    val dataObj = result.data.optJSONObject("data")
                    val arr = dataObj?.optJSONArray("services")
                        ?: result.data.optJSONArray("services")
                        ?: result.data.optJSONArray("data")
                        ?: JSONArray()
                    val items = buildList {
                        for (i in 0 until arr.length()) {
                            val obj = arr.optJSONObject(i) ?: continue
                            val rangesArr = obj.optJSONArray("ranges") ?: JSONArray()
                            val rangeStrings = buildList {
                                for (j in 0 until rangesArr.length()) {
                                    val rStr = rangesArr.optString(j)
                                    if (rStr.isNotBlank()) add(rStr)
                                    else {
                                        val rObj = rangesArr.optJSONObject(j)
                                        val rName = rObj?.optString("range").orEmpty()
                                        if (rName.isNotBlank()) add(rName)
                                    }
                                }
                            }
                            val name = obj.optString("service").ifBlank {
                                obj.optString("sid", obj.optString("name", "Service"))
                            }
                            add(
                                LiveServiceInfo(
                                    service = name,
                                    activeRanges = obj.optInt("active_ranges", rangeStrings.size),
                                    hits = obj.optInt("hits", 0),
                                    ranges = rangeStrings
                                )
                            )
                        }
                    }
                    RcHubResult.Success(items, result.message, result.status)
                }
                is RcHubResult.Error -> result
                is RcHubResult.OutOfStock -> result
                is RcHubResult.Waiting -> result
            }
        }

    suspend fun fetchLiveFeed(baseUrl: String, apiKey: String): RcHubResult<List<LiveFeedItem>> =
        callWithFallback(
            apiKey = apiKey,
            primaryCall = { api.getGeneric(buildUrl(baseUrl, "console"), authHeaders(apiKey)) },
            fallbackCall = { api.getGeneric(buildUrl(baseUrl, "live/feed"), authHeaders(apiKey)) }
        ).let { result ->
            when (result) {
                is RcHubResult.Success -> {
                    val dataObj = result.data.optJSONObject("data")
                    val arr = dataObj?.optJSONArray("hits")
                        ?: dataObj?.optJSONArray("feed")
                        ?: result.data.optJSONArray("hits")
                        ?: result.data.optJSONArray("feed")
                        ?: JSONArray()
                    val items = buildList {
                        for (i in 0 until arr.length()) {
                            val obj = arr.optJSONObject(i) ?: continue
                            add(
                                LiveFeedItem(
                                    number = obj.optString("number", ""),
                                    service = obj.optString("service", obj.optString("sid", "")),
                                    range = obj.optString("range", ""),
                                    otpMasked = obj.optString("otp", "****"),
                                    message = obj.optString("message", ""),
                                    time = obj.optLong("time", 0L)
                                )
                            )
                        }
                    }
                    RcHubResult.Success(items, result.message, result.status)
                }
                is RcHubResult.Error -> result
                is RcHubResult.OutOfStock -> result
                is RcHubResult.Waiting -> result
            }
        }

    suspend fun fetchNotices(
        baseUrl: String,
        apiKey: String,
        sinceId: Long = 0L,
        limit: Int = 20
    ): RcHubResult<NoticeFetchData> = withContext(Dispatchers.IO) {
        val queries = mapOf(
            "since_id" to sinceId.coerceAtLeast(0L).toString(),
            "limit" to limit.coerceIn(1, 100).toString()
        )
        when (val res = executeAndParse(apiKey) {
            api.getGeneric(buildUrl(baseUrl, "notices"), authHeaders(apiKey), queries)
        }) {
            is RcHubResult.Success -> RcHubResult.Success(
                parseNoticesResponse(res.data),
                res.message,
                res.status
            )
            is RcHubResult.Error -> res
            is RcHubResult.OutOfStock -> res
            is RcHubResult.Waiting -> res
        }
    }

    companion object {
        fun parseNoticesResponse(json: JSONObject): NoticeFetchData {
            val dataObj = json.optJSONObject("data") ?: json
            val arr = dataObj.optJSONArray("notices") ?: JSONArray()
            val notices = buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optLong("id", 0L)
                    val type = obj.optString("type", "text").ifBlank { "text" }
                    val text = obj.optString("text", "").trim()
                    if (id > 0L || text.isNotBlank()) {
                        add(
                            NoticeItem(
                                id = id,
                                time = obj.optLong("time", 0L),
                                type = type,
                                text = text
                            )
                        )
                    }
                }
            }.sortedBy { it.id }
            val latestId = maxOf(
                dataObj.optLong("latest_id", 0L),
                notices.maxOfOrNull { it.id } ?: 0L
            )
            return NoticeFetchData(notices = notices, latestId = latestId)
        }
    }

    private suspend fun callWithFallback(
        apiKey: String,
        primaryCall: suspend () -> Response<ResponseBody>,
        fallbackCall: suspend () -> Response<ResponseBody>
    ): RcHubResult<JSONObject> = withContext(Dispatchers.IO) {
        val primaryRes = executeAndParse(apiKey, primaryCall)
        if (primaryRes is RcHubResult.Error && primaryRes.code == 404) {
            executeAndParse(apiKey, fallbackCall)
        } else {
            primaryRes
        }
    }

    private suspend fun executeAndParse(
        apiKey: String,
        call: suspend () -> Response<ResponseBody>
    ): RcHubResult<JSONObject> = withContext(Dispatchers.IO) {
        if (apiKey.isBlank()) {
            return@withContext RcHubResult.Error(
                401,
                "unauthorized",
                "API Key is missing."
            )
        }
        try {
            val response = call()
            val rawBody = response.body()?.string() ?: response.errorBody()?.string().orEmpty()
            if (rawBody.isBlank()) {
                return@withContext RcHubResult.Error(
                    response.code(),
                    "empty_response",
                    "Empty response (HTTP ${response.code()})"
                )
            }
            val json = runCatching { JSONObject(rawBody) }.getOrNull()
                ?: return@withContext RcHubResult.Error(
                    response.code(),
                    "invalid_json",
                    "Unexpected server response (HTTP ${response.code()})"
                )

            val meta = json.optJSONObject("meta")
            val code = meta?.optInt("code") ?: json.optInt("code", response.code())
            val status = meta?.optString("status")?.ifBlank { null } ?: json.optString("status", "")
            val message = meta?.optString("message")?.ifBlank { null } ?: json.optString("message", "")
            val success = if (status == "ok" || status == "waiting" || status == "out_of_stock") {
                true
            } else {
                json.optBoolean("success", response.isSuccessful)
            }

            when {
                status == "out_of_stock" || code == 4004 -> {
                    RcHubResult.OutOfStock(message.ifBlank { "No numbers in stock for this range." })
                }
                status == "waiting" -> {
                    RcHubResult.Waiting(message.ifBlank { "Waiting for OTP..." })
                }
                !response.isSuccessful || !success -> {
                    val friendlyMsg = when (code) {
                        401 -> "Invalid or unauthorized API Key."
                        403 -> "Account banned or API access disabled."
                        404 -> "Not found (404)"
                        503 -> "Service temporarily busy. Please retry."
                        else -> message.ifBlank { "Request failed ($status / $code)" }
                    }
                    RcHubResult.Error(code, status.ifBlank { "error" }, friendlyMsg)
                }
                else -> RcHubResult.Success(json, message.ifBlank { "ok" }, status.ifBlank { "ok" })
            }
        } catch (e: Exception) {
            RcHubResult.Error(0, "network_error", e.localizedMessage ?: "Network connection error")
        }
    }
}
