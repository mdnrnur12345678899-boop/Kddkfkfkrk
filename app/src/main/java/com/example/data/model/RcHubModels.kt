package com.example.data.model

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

sealed class RcHubResult<out T> {
    data class Success<T>(val data: T, val message: String = "ok", val status: String = "ok") : RcHubResult<T>()
    data class Waiting(val message: String = "Waiting for OTP...") : RcHubResult<Nothing>()
    data class OutOfStock(val message: String = "Out of stock for this range") : RcHubResult<Nothing>()
    data class Error(
        val code: Int,
        val status: String,
        val message: String
    ) : RcHubResult<Nothing>()
}

@JsonClass(generateAdapter = true)
data class BalanceData(
    @Json(name = "user_id") val userId: Long = 0L,
    @Json(name = "balance") val balance: Double = 0.0,
    @Json(name = "total_otps") val totalOtps: Int = 0,
    @Json(name = "currency") val currency: String = "TK"
)

@JsonClass(generateAdapter = true)
data class NumberRequestBody(
    @Json(name = "range") val range: String,
    @Json(name = "callback_url") val callbackUrl: String? = null
)

@JsonClass(generateAdapter = true)
data class NumberRequestData(
    @Json(name = "full_number") val fullNumber: String = "",
    @Json(name = "national_number") val nationalNumber: String = "",
    @Json(name = "no_plus_number") val noPlusNumber: String = "",
    @Json(name = "country") val country: String = "",
    @Json(name = "operator") val operatorName: String = ""
)

@JsonClass(generateAdapter = true)
data class OtpData(
    @Json(name = "number") val number: String = "",
    @Json(name = "otp") val otp: String = "",
    @Json(name = "message") val message: String = "",
    @Json(name = "service") val service: String = "",
    @Json(name = "range") val range: String = "",
    @Json(name = "time") val time: Long = 0L
)

data class OtpHistoryItem(
    val otpId: String = "",
    val number: String = "",
    val message: String = "",
    val time: Long = 0L,
    val otp: String = "",
    val service: String = ""
)

data class RangeInfo(
    val range: String = "",
    val provider: String = "",
    val rate: Double = 0.0,
    val hits: Int = 0,
    val highTraffic: Boolean = false,
    val lastAt: Long = 0L
)

data class LiveServiceInfo(
    val service: String = "",
    val activeRanges: Int = 0,
    val hits: Int = 0,
    val ranges: List<String> = emptyList()
)

data class LiveFeedItem(
    val number: String = "",
    val service: String = "",
    val range: String = "",
    val otpMasked: String = "****",
    val message: String = "",
    val time: Long = 0L
)

data class ApiHealthInfo(
    val online: Boolean = false,
    val service: String = "RCHUB",
    val message: String = ""
)

data class NoticeItem(
    val id: Long = 0L,
    val time: Long = 0L,
    val type: String = "text",
    val text: String = ""
)

data class NoticeFetchData(
    val notices: List<NoticeItem> = emptyList(),
    val latestId: Long = 0L
)
